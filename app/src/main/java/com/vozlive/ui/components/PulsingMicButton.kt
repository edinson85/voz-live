package com.vozlive.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.vozlive.R
import com.vozlive.audio.LevelAnalyzer
import com.vozlive.ui.theme.AccentCyan
import com.vozlive.ui.theme.AccentViolet
import com.vozlive.ui.theme.SurfaceElevatedDark
import com.vozlive.ui.theme.SurfaceOutlineDark
import com.vozlive.ui.theme.TextSecondary
import kotlinx.coroutines.flow.distinctUntilChanged

private const val ATTACK_MS = 60
private const val RELEASE_MS = 260

/**
 * El botón protagonista: late con el volumen real de la voz. La suavización
 * (ataque rápido / caída lenta) vive en un [Animatable] alimentado desde
 * [LevelAnalyzer.levelState] vía [snapshotFlow]; tanto los anillos como el
 * círculo interior leen ese valor solo dentro de bloques de dibujo
 * (`drawBehind`/`graphicsLayer`), así los ~60fps de la animación solo
 * re-ejecutan las fases de draw/layer y nunca la composición.
 */
@Composable
fun PulsingMicButton(
    isRunning: Boolean,
    isMuted: Boolean,
    levelAnalyzer: LevelAnalyzer?,
    deviceName: String?,
    onTap: () -> Unit,
    onLongPressStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val smoothedLevel = remember { Animatable(0f) }

    LaunchedEffect(levelAnalyzer, isRunning, isMuted) {
        if (levelAnalyzer == null || !isRunning || isMuted) {
            smoothedLevel.animateTo(0f, animationSpec = tween(RELEASE_MS))
            return@LaunchedEffect
        }
        snapshotFlow { levelAnalyzer.levelState.floatValue }
            .distinctUntilChanged()
            .collect { target ->
                val durationMs = if (target > smoothedLevel.value) ATTACK_MS else RELEASE_MS
                smoothedLevel.animateTo(target, animationSpec = tween(durationMs, easing = LinearEasing))
            }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "mic-sweep")
    val sweep by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(3200, easing = LinearEasing)),
        label = "sweep",
    )

    val active = isRunning && !isMuted
    val contentDesc = when {
        active -> stringResource(R.string.mic_active_transmitting, deviceName ?: stringResource(R.string.output_device_none))
        isRunning -> stringResource(R.string.mic_active_muted)
        else -> stringResource(R.string.mic_inactive)
    }

    Box(
        modifier = modifier
            .size(220.dp)
            .drawBehind {
                val level = smoothedLevel.value
                val baseRadius = size.minDimension / 2f * 0.42f
                val maxExtra = size.minDimension / 2f * 0.5f
                val ringGradient = Brush.linearGradient(listOf(AccentCyan, AccentViolet))
                repeat(3) { i ->
                    val phase = i / 3f
                    val progress = (sweep + phase) % 1f
                    val radius = baseRadius + maxExtra * progress * (0.3f + level * 0.7f)
                    val alpha = (1f - progress) * (if (active) 0.35f else 0.06f) * (0.4f + level * 0.6f)
                    if (alpha > 0.01f) {
                        drawCircle(
                            brush = ringGradient,
                            radius = radius,
                            alpha = alpha.coerceIn(0f, 1f),
                            style = Stroke(width = 2.dp.toPx()),
                        )
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(140.dp)
                .graphicsLayer {
                    val scale = 1f + smoothedLevel.value * 0.12f
                    scaleX = scale
                    scaleY = scale
                }
                .clip(CircleShape)
                .background(
                    brush = if (active) {
                        Brush.linearGradient(listOf(AccentCyan, AccentViolet))
                    } else {
                        Brush.linearGradient(listOf(SurfaceElevatedDark, SurfaceElevatedDark))
                    },
                )
                .border(1.dp, SurfaceOutlineDark, CircleShape)
                .combinedClickable(onClick = onTap, onLongClick = onLongPressStop)
                .semantics { contentDescription = contentDesc },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (isRunning && isMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                contentDescription = null,
                tint = if (isRunning) Color.White else TextSecondary,
                modifier = Modifier.size(48.dp),
            )
        }
    }
}

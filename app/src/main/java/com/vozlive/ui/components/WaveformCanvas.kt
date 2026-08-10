package com.vozlive.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.dp
import com.vozlive.audio.LevelAnalyzer
import com.vozlive.ui.theme.AccentCyan
import com.vozlive.ui.theme.AccentViolet

/**
 * Onda en vivo: dibuja el histórico de picos publicado por [LevelAnalyzer], espejado
 * verticalmente. El propio bloque de dibujo lee `waveformVersion`, así el redibujo se
 * dispara por invalidación de Canvas y no por recomposición del árbol de la UI.
 */
@Composable
fun WaveformCanvas(levelAnalyzer: LevelAnalyzer?, isActive: Boolean, modifier: Modifier = Modifier) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(96.dp),
    ) {
        val analyzer = levelAnalyzer ?: return@Canvas
        // Suscribe este bloque de dibujo a los cambios de la onda publicada.
        analyzer.waveformVersion.intValue

        val data = analyzer.publishedWaveform
        if (data.isEmpty()) return@Canvas

        val midY = size.height / 2f
        val stepX = size.width / (data.size - 1).coerceAtLeast(1)
        val gradient = Brush.horizontalGradient(listOf(AccentCyan, AccentViolet))
        val alpha = if (isActive) 1f else 0.25f

        val path = Path()
        data.forEachIndexed { i, v ->
            val x = i * stepX
            val amplitude = v.coerceIn(0f, 1f) * midY * 0.9f
            val y = midY - amplitude
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        for (i in data.indices.reversed()) {
            val x = i * stepX
            val amplitude = data[i].coerceIn(0f, 1f) * midY * 0.9f
            path.lineTo(x, midY + amplitude)
        }
        path.close()

        drawPath(path = path, brush = gradient, alpha = alpha * 0.85f)
        drawLine(
            brush = gradient,
            start = Offset(0f, midY),
            end = Offset(size.width, midY),
            strokeWidth = 1.dp.toPx(),
            alpha = alpha * 0.3f,
        )
    }
}

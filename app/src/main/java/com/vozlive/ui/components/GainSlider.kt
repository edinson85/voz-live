package com.vozlive.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.vozlive.R
import com.vozlive.audio.RouteMode
import com.vozlive.ui.theme.AccentCyan
import com.vozlive.ui.theme.SurfaceElevatedDark
import com.vozlive.ui.theme.TextSecondary
import kotlin.math.roundToInt

@Composable
fun GainSlider(gain: Float, onGainChange: (Float) -> Unit, modifier: Modifier = Modifier) {
    Surface(modifier = modifier.fillMaxWidth(), color = SurfaceElevatedDark, shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(text = stringResource(R.string.gain_label), style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "${(gain * 100).roundToInt()}%",
                    style = MaterialTheme.typography.titleMedium,
                    color = AccentCyan,
                )
            }
            Slider(
                value = gain,
                onValueChange = onGainChange,
                valueRange = 0.5f..4f,
                colors = SliderDefaults.colors(thumbColor = AccentCyan, activeTrackColor = AccentCyan),
            )
        }
    }
}

/** Interruptores de modo de ruta (baja latencia) y cancelación de eco/ruido. */
@Composable
fun ControlsCard(
    routeMode: RouteMode,
    lowLatencySupported: Boolean,
    aecEnabled: Boolean,
    onRouteModeChange: (RouteMode) -> Unit,
    onAecChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(modifier = modifier.fillMaxWidth(), color = SurfaceElevatedDark, shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(vertical = 4.dp)) {
            ToggleRow(
                title = stringResource(R.string.low_latency_mode),
                subtitle = if (lowLatencySupported) {
                    stringResource(R.string.low_latency_mode_desc)
                } else {
                    stringResource(R.string.output_device_no_low_latency)
                },
                checked = routeMode == RouteMode.LOW_LATENCY,
                enabled = lowLatencySupported,
                onCheckedChange = { checked -> onRouteModeChange(if (checked) RouteMode.LOW_LATENCY else RouteMode.A2DP) },
            )
            ToggleRow(
                title = stringResource(R.string.echo_cancellation),
                subtitle = stringResource(R.string.echo_cancellation_desc),
                checked = aecEnabled,
                enabled = true,
                onCheckedChange = onAecChange,
            )
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            Text(text = subtitle, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = AccentCyan,
                checkedTrackColor = AccentCyan.copy(alpha = 0.5f),
            ),
            modifier = Modifier.semantics {
                stateDescription = if (checked) "Activado" else "Desactivado"
            },
        )
    }
}

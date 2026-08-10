package com.vozlive.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.vozlive.R
import com.vozlive.audio.RelayState
import com.vozlive.audio.RouteMode
import com.vozlive.ui.theme.SurfaceElevatedDark
import com.vozlive.ui.theme.TextSecondary
import com.vozlive.ui.theme.WarningAmber

@Composable
fun StatusPanel(relayState: RelayState, modifier: Modifier = Modifier) {
    Surface(modifier = modifier.fillMaxWidth(), color = SurfaceElevatedDark, shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(16.dp)) {
            StatusRow(
                label = stringResource(R.string.status_route),
                value = relayState.engineStatus.actualRouteName ?: relayState.selectedDevice?.displayName ?: "—",
            )
            StatusRow(
                label = stringResource(R.string.status_latency),
                value = latencyLabel(relayState),
            )
            StatusRow(
                label = stringResource(R.string.status_sample_rate),
                value = if (relayState.engineStatus.sampleRateHz > 0) "${relayState.engineStatus.sampleRateHz} Hz" else "—",
            )

            val warning = relayState.engineStatus.warning ?: relayState.engineStatus.errorMessage
            if (warning != null) {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Warning,
                        contentDescription = null,
                        tint = WarningAmber,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = warning,
                        style = MaterialTheme.typography.bodyMedium,
                        color = WarningAmber,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            } else if (relayState.isRunning && relayState.routeMode == RouteMode.A2DP) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.warning_latency_a2dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            }
        }
    }
}

@Composable
private fun StatusRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
        Text(text = value, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun latencyLabel(relayState: RelayState): String = when {
    !relayState.isRunning -> "—"
    relayState.routeMode == RouteMode.LOW_LATENCY -> "~40-80 ms"
    else -> "~150-250 ms"
}

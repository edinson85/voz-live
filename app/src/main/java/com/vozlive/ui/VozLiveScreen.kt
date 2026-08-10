package com.vozlive.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vozlive.R
import com.vozlive.audio.RelayState
import com.vozlive.permissions.PermissionsUiState
import com.vozlive.ui.components.ControlsCard
import com.vozlive.ui.components.DeviceSelectorCard
import com.vozlive.ui.components.DeviceSelectorSheet
import com.vozlive.ui.components.GainSlider
import com.vozlive.ui.components.PulsingMicButton
import com.vozlive.ui.components.StatusPanel
import com.vozlive.ui.components.WaveformCanvas
import com.vozlive.ui.theme.SuccessGreen
import com.vozlive.ui.theme.TextSecondary
import com.vozlive.ui.theme.WarningAmber

@Composable
fun VozLiveScreen(viewModel: MainViewModel, permissionsState: PermissionsUiState) {
    val relayState by viewModel.relayState.collectAsStateWithLifecycle()
    val boundService by viewModel.boundService.collectAsStateWithLifecycle()
    val levelAnalyzer = boundService?.levelAnalyzer

    var showDeviceSheet by remember { mutableStateOf(false) }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(20.dp))
            Header(relayState)
            Spacer(Modifier.height(28.dp))

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                PulsingMicButton(
                    isRunning = relayState.isRunning,
                    isMuted = relayState.isMuted,
                    levelAnalyzer = levelAnalyzer,
                    deviceName = relayState.selectedDevice?.displayName,
                    onTap = {
                        if (!relayState.isRunning) viewModel.startTransmission() else viewModel.toggleMute()
                    },
                    onLongPressStop = { if (relayState.isRunning) viewModel.stopTransmission() },
                )
            }

            Spacer(Modifier.height(20.dp))
            WaveformCanvas(
                levelAnalyzer = levelAnalyzer,
                isActive = relayState.isRunning && !relayState.isMuted,
            )

            Spacer(Modifier.height(24.dp))
            DeviceSelectorCard(
                devices = relayState.devices,
                selected = relayState.selectedDevice,
                onClick = { showDeviceSheet = true },
            )

            if (!permissionsState.bluetoothGranted) {
                InlineWarning(stringResource(R.string.permission_bluetooth_warning))
            }
            if (!permissionsState.notificationsGranted) {
                InlineWarning(stringResource(R.string.permission_notifications_warning))
            }

            Spacer(Modifier.height(16.dp))
            StatusPanel(relayState)

            Spacer(Modifier.height(16.dp))
            GainSlider(gain = relayState.gain, onGainChange = viewModel::setGain)

            Spacer(Modifier.height(12.dp))
            ControlsCard(
                routeMode = relayState.routeMode,
                lowLatencySupported = relayState.selectedDevice?.supportsLowLatency ?: false,
                aecEnabled = relayState.aecEnabled,
                onRouteModeChange = viewModel::setRouteMode,
                onAecChange = viewModel::setAecEnabled,
            )

            Spacer(Modifier.height(32.dp))
        }
    }

    if (showDeviceSheet) {
        DeviceSelectorSheet(
            devices = relayState.devices,
            selectedKey = relayState.selectedDeviceKey,
            onSelect = { device ->
                viewModel.selectDevice(device)
                showDeviceSheet = false
            },
            onUnlink = {
                viewModel.unlinkDevice()
                showDeviceSheet = false
            },
            onDismiss = { showDeviceSheet = false },
        )
    }
}

@Composable
private fun Header(relayState: RelayState) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column {
            Text(text = stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall)
            Text(
                text = stringResource(R.string.tagline),
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
        }
        StatusChip(relayState)
    }
}

@Composable
private fun StatusChip(relayState: RelayState) {
    val (label, color) = when {
        relayState.isRunning && relayState.isMuted -> stringResource(R.string.status_muted) to WarningAmber
        relayState.isRunning -> stringResource(R.string.status_live) to SuccessGreen
        else -> stringResource(R.string.status_idle) to TextSecondary
    }
    Surface(color = color.copy(alpha = 0.15f), shape = RoundedCornerShape(50)) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                color = color,
                shape = RoundedCornerShape(50),
                modifier = Modifier.height(8.dp).width(8.dp),
            ) {}
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = color,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun InlineWarning(text: String) {
    Spacer(Modifier.height(8.dp))
    Surface(color = WarningAmber.copy(alpha = 0.12f), shape = RoundedCornerShape(12.dp)) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = WarningAmber,
            modifier = Modifier.padding(12.dp),
        )
    }
}

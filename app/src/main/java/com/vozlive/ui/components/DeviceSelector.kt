package com.vozlive.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.vozlive.R
import com.vozlive.audio.OutputDevice
import com.vozlive.ui.theme.AccentCyan
import com.vozlive.ui.theme.DangerRed
import com.vozlive.ui.theme.SuccessGreen
import com.vozlive.ui.theme.SurfaceElevatedDark
import com.vozlive.ui.theme.SurfaceOutlineDark
import com.vozlive.ui.theme.TextSecondary

@Composable
fun DeviceSelectorCard(
    devices: List<OutputDevice>,
    selected: OutputDevice?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick),
        color = SurfaceElevatedDark,
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = iconFor(selected),
                contentDescription = null,
                tint = if (selected != null) AccentCyan else TextSecondary,
                modifier = Modifier.size(28.dp),
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.output_device),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                )
                Text(
                    text = selected?.displayName ?: stringResource(R.string.output_device_none),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                )
            }
            if (selected != null) {
                DeviceBadge(selected)
                Spacer(Modifier.width(8.dp))
            }
            Icon(
                imageVector = Icons.Filled.KeyboardArrowRight,
                contentDescription = stringResource(R.string.output_device_choose),
                tint = TextSecondary,
            )
        }
    }
}

@Composable
private fun DeviceBadge(device: OutputDevice) {
    val label = when {
        device.isBluetooth && device.supportsLowLatency -> stringResource(R.string.output_device_badge_sco)
        device.isBluetooth -> stringResource(R.string.output_device_badge_a2dp)
        else -> stringResource(R.string.output_device_badge_wired)
    }
    Surface(color = SurfaceOutlineDark, shape = RoundedCornerShape(50)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceSelectorSheet(
    devices: List<OutputDevice>,
    selectedKey: String?,
    onSelect: (OutputDevice) -> Unit,
    onUnlink: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SurfaceElevatedDark,
    ) {
        Column(Modifier.padding(bottom = 24.dp)) {
            Text(
                text = stringResource(R.string.output_device_choose),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            if (devices.isEmpty()) {
                Text(
                    text = stringResource(R.string.output_device_none),
                    color = TextSecondary,
                    modifier = Modifier.padding(20.dp),
                )
            }
            devices.forEach { device ->
                DeviceRow(device = device, isSelected = device.key == selectedKey, onClick = { onSelect(device) })
            }
            if (selectedKey != null) {
                UnlinkRow(onClick = onUnlink)
            }
        }
    }
}

@Composable
private fun UnlinkRow(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Filled.LinkOff,
            contentDescription = null,
            tint = DangerRed,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.output_device_unlink),
                style = MaterialTheme.typography.titleMedium,
                color = DangerRed,
            )
            Text(
                text = stringResource(R.string.output_device_unlink_desc),
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
            )
        }
    }
}

@Composable
private fun DeviceRow(device: OutputDevice, isSelected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = iconFor(device),
            contentDescription = null,
            tint = if (isSelected) AccentCyan else TextSecondary,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(text = device.displayName, style = MaterialTheme.typography.titleMedium)
            DeviceBadge(device)
        }
        if (isSelected) {
            Icon(imageVector = Icons.Filled.Check, contentDescription = null, tint = SuccessGreen)
        }
    }
}

private fun iconFor(device: OutputDevice?): ImageVector = when {
    device == null -> Icons.Filled.Speaker
    device.isBluetooth -> Icons.Filled.Bluetooth
    else -> Icons.Filled.Headphones
}

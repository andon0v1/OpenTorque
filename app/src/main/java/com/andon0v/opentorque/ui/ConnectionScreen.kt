package com.andon0v.opentorque.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.andon0v.opentorque.transport.BluetoothDeviceInfo
import com.andon0v.opentorque.ui.components.AutomotiveIcons
import com.andon0v.opentorque.ui.theme.AccentAmber
import com.andon0v.opentorque.ui.theme.AccentAmberDim
import com.andon0v.opentorque.ui.theme.AccentCrimson
import com.andon0v.opentorque.ui.theme.AccentCrimsonDim
import com.andon0v.opentorque.ui.theme.AccentCyan
import com.andon0v.opentorque.ui.theme.AccentCyanDim
import com.andon0v.opentorque.ui.theme.AccentEmerald
import com.andon0v.opentorque.ui.theme.AccentEmeraldDim
import com.andon0v.opentorque.ui.theme.CockpitBackground
import com.andon0v.opentorque.ui.theme.CockpitOutline
import com.andon0v.opentorque.ui.theme.CockpitSurface
import com.andon0v.opentorque.ui.theme.CockpitSurfaceHigh
import com.andon0v.opentorque.ui.theme.TextMuted
import com.andon0v.opentorque.ui.theme.TextPrimary
import com.andon0v.opentorque.ui.theme.TextSecondary

@Composable
fun ConnectionScreen(
    uiState: ScannerUiState,
    onSelectTarget: (AdapterTarget) -> Unit,
    onToggleConnection: () -> Unit,
    onCancelReconnect: () -> Unit,
    onAutoReconnectChange: (Boolean) -> Unit,
    onRefreshDevices: () -> Unit,
    onRequestPermissions: () -> Unit,
    onEnableBluetooth: () -> Unit,
    onPairNewAdapter: () -> Unit,
    onToggleBleScan: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ActiveConnectionCard(
                uiState = uiState,
                onToggleConnection = onToggleConnection
            )
        }

        if (uiState.isReconnecting) {
            item {
                ReconnectStatusPill(
                    attempt = uiState.reconnectAttempt,
                    maxAttempts = uiState.reconnectMaxAttempts,
                    delayMs = uiState.reconnectDelayMs,
                    onCancel = onCancelReconnect
                )
            }
        }

        if (uiState.connectionError != null) {
            item {
                ErrorBannerCard(message = uiState.connectionError)
            }
        }

        // Auto-reconnect toggle + saved last adapter info
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = CockpitSurface),
                border = BorderStroke(1.dp, CockpitOutline)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Auto-Reconnect",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        val savedText = uiState.savedAdapter?.let {
                            "Last: ${it.name} (${it.type})"
                        } ?: "Retries 1s, 2s, 4s on unexpected drop"
                        Text(
                            text = savedText,
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary
                        )
                    }
                    Switch(
                        checked = uiState.autoReconnectEnabled,
                        onCheckedChange = onAutoReconnectChange,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = CockpitBackground,
                            checkedTrackColor = AccentCyan,
                            uncheckedThumbColor = TextSecondary,
                            uncheckedTrackColor = CockpitBackground
                        )
                    )
                }
            }
        }

        item {
            Text(
                text = "SIMULATOR",
                style = MaterialTheme.typography.labelMedium,
                color = TextMuted,
                modifier = Modifier.padding(start = 4.dp, top = 4.dp)
            )
        }

        item {
            AdapterOptionCard(
                title = "Mock ECU (Simulator)",
                subtitle = "Built-in ELM327 v1.5 • Live PIDs, Readiness, Freeze Frame & DTCs",
                isSelected = uiState.selectedTarget is AdapterTarget.MockEcu,
                isConnected = uiState.isConnected && uiState.selectedTarget is AdapterTarget.MockEcu,
                icon = AutomotiveIcons.Simulator,
                onClick = { onSelectTarget(AdapterTarget.MockEcu) }
            )
        }

        // BLE 4.0 Scanned Adapters Section
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "BLE 4.0 ADAPTERS",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextMuted
                )

                TextButton(
                    onClick = onToggleBleScan,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    if (uiState.isBleScanning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = AccentAmber
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Stop Scan", style = MaterialTheme.typography.labelLarge, color = AccentAmber)
                    } else {
                        Icon(
                            imageVector = AutomotiveIcons.Scan,
                            contentDescription = null,
                            tint = AccentCyan,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Scan BLE", style = MaterialTheme.typography.labelLarge, color = AccentCyan)
                    }
                }
            }
        }

        if (uiState.bleScanError != null) {
            item { ErrorBannerCard(message = uiState.bleScanError) }
        }

        if (uiState.bleDevices.isEmpty()) {
            item {
                BluetoothNoticeCard(
                    title = if (uiState.isBleScanning) "Scanning for BLE 4.0 Adapters…" else "No BLE Adapters Scanned",
                    description = if (uiState.isBleScanning) {
                        "Listening for nearby ELM327 BLE dongles (FFF0, FFE0/FFE1, 18F0, Nordic UART)…"
                    } else {
                        "Tap Scan BLE to discover BLE 4.0 OBD-II adapters such as Vgate iCar Pro BLE or vLinker."
                    },
                    actionLabel = if (!uiState.isBleScanning && uiState.bluetoothState == BluetoothListState.LOADED) {
                        "Scan BLE"
                    } else null,
                    onActionClick = onToggleBleScan
                )
            }
        } else {
            items(items = uiState.bleDevices, key = { "ble_${it.address}" }) { device ->
                val isSelected =
                    (uiState.selectedTarget as? AdapterTarget.BleDevice)?.info?.address == device.address
                AdapterOptionCard(
                    title = device.name,
                    subtitle = "${device.address} • ${device.rssi} dBm",
                    isSubtitleMonospace = true,
                    isSelected = isSelected,
                    isConnected = uiState.isConnected && isSelected,
                    icon = AutomotiveIcons.Bluetooth,
                    badgeLabel = if (looksLikeObdName(device.name)) "BLE • OBD" else "BLE",
                    onClick = { onSelectTarget(AdapterTarget.BleDevice(device)) }
                )
            }
        }

        // Paired Bluetooth Classic (SPP) Adapters Section
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "PAIRED BLUETOOTH CLASSIC (SPP)",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextMuted
                )

                TextButton(
                    onClick = onRefreshDevices,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Icon(
                        imageVector = AutomotiveIcons.Refresh,
                        contentDescription = null,
                        tint = AccentCyan,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Refresh", style = MaterialTheme.typography.labelLarge, color = AccentCyan)
                }
            }
        }

        when (uiState.bluetoothState) {
            BluetoothListState.NOT_LOADED -> item {
                BluetoothNoticeCard(
                    title = "Load Paired Adapters",
                    description = "Grant Bluetooth permissions to list paired ELM327 Classic adapters or scan BLE 4.0 dongles.",
                    actionLabel = "Grant Permissions & Load",
                    onActionClick = onRequestPermissions
                )
            }

            BluetoothListState.PERMISSION_DENIED -> item {
                BluetoothNoticeCard(
                    title = "Bluetooth Permission Required",
                    description = "Android 12+ requires Nearby Devices permission (BLUETOOTH_CONNECT & BLUETOOTH_SCAN) to access OBD-II adapters.",
                    actionLabel = "Grant Permissions",
                    onActionClick = onRequestPermissions,
                    isWarning = true
                )
            }

            BluetoothListState.BLUETOOTH_UNAVAILABLE -> item {
                BluetoothNoticeCard(
                    title = "Bluetooth Unavailable",
                    description = "This device or emulator does not have Bluetooth hardware. You can continue testing with the Mock ECU simulator."
                )
            }

            BluetoothListState.BLUETOOTH_DISABLED -> item {
                BluetoothNoticeCard(
                    title = "Bluetooth Is Turned Off",
                    description = "Turn on Bluetooth to view paired Classic adapters or scan for BLE 4.0 OBD-II dongles.",
                    actionLabel = "Turn On Bluetooth",
                    onActionClick = onEnableBluetooth,
                    isWarning = true
                )
            }

            BluetoothListState.LOADED -> {
                if (uiState.pairedDevices.isEmpty()) {
                    item {
                        BluetoothNoticeCard(
                            title = "No Paired Classic Devices Found",
                            description = "Tap Pair New ELM327 below to open Android Bluetooth settings. The list refreshes automatically when you return.",
                            actionLabel = "Pair New ELM327",
                            onActionClick = onPairNewAdapter
                        )
                    }
                } else {
                    items(items = uiState.pairedDevices, key = { "spp_${it.address}" }) { device ->
                        val isSelected =
                            (uiState.selectedTarget as? AdapterTarget.BluetoothDevice)?.info?.address == device.address
                        AdapterOptionCard(
                            title = device.name,
                            subtitle = device.address,
                            isSubtitleMonospace = true,
                            isSelected = isSelected,
                            isConnected = uiState.isConnected && isSelected,
                            icon = AutomotiveIcons.Bluetooth,
                            badgeLabel = if (looksLikeObdName(device.name)) "SPP • OBD" else "SPP",
                            onClick = { onSelectTarget(AdapterTarget.BluetoothDevice(device)) }
                        )
                    }
                }
            }
        }

        if (uiState.bluetoothState != BluetoothListState.BLUETOOTH_UNAVAILABLE) {
            item { PairNewAdapterCard(onPairClick = onPairNewAdapter) }
        }

        item { Spacer(modifier = Modifier.height(6.dp)) }
    }
}

@Composable
fun ReconnectStatusPill(
    attempt: Int,
    maxAttempts: Int,
    delayMs: Long,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = AccentAmberDim),
        border = BorderStroke(1.dp, AccentAmber.copy(alpha = 0.55f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = AccentAmber
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Reconnecting ($attempt/$maxAttempts)…",
                    style = MaterialTheme.typography.labelLarge,
                    color = AccentAmber
                )
                Text(
                    text = "Next attempt in ${(delayMs / 1000L).coerceAtLeast(1L)}s",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )
            }
            TextButton(onClick = onCancel) {
                Text("Cancel", color = TextPrimary, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun PairNewAdapterCard(onPairClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = CockpitSurface),
        border = BorderStroke(1.dp, CockpitOutline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = AutomotiveIcons.Bluetooth,
                    contentDescription = null,
                    tint = AccentCyan,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Pair a New Classic ELM327",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
            }
            Text(
                text = "Common PIN: 1234 or 0000. For BLE 4.0 dongles, use Scan BLE above without pairing in system settings. Paired devices refresh automatically on return.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
            OutlinedButton(
                onClick = onPairClick,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.7f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = AccentCyan),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Pair New ELM327", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun ActiveConnectionCard(
    uiState: ScannerUiState,
    onToggleConnection: () -> Unit
) {
    val (dotColor, containerColor, stateLabel) = when (uiState.connectionState) {
        ConnectionState.CONNECTED -> Triple(AccentEmerald, AccentEmeraldDim, "Connected")
        ConnectionState.CONNECTING -> Triple(AccentAmber, CockpitSurfaceHigh, "Initializing ELM327…")
        ConnectionState.ERROR -> Triple(AccentCrimson, AccentCrimsonDim, "Connection Failed")
        ConnectionState.DISCONNECTED -> Triple(TextMuted, CockpitSurfaceHigh, "Disconnected")
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = CockpitSurface),
        border = BorderStroke(
            width = 1.dp,
            color = if (uiState.isConnected) AccentEmerald.copy(alpha = 0.45f) else CockpitOutline
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = uiState.activeTargetName,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    val address = uiState.activeTargetAddress
                    Text(
                        text = when {
                            address == null -> uiState.adapterInfo ?: "Simulated ELM327 v1.5"
                            uiState.adapterInfo != null -> "${uiState.adapterInfo} • $address"
                            else -> address
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(containerColor)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                    Text(
                        text = stateLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (uiState.connectionState == ConnectionState.DISCONNECTED) TextSecondary else dotColor
                    )
                }
            }

            if (uiState.isConnected) {
                OutlinedButton(
                    onClick = onToggleConnection,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, AccentCrimson.copy(alpha = 0.7f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = AccentCrimson),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                ) {
                    Text("Disconnect", style = MaterialTheme.typography.labelLarge)
                }
            } else {
                Button(
                    onClick = onToggleConnection,
                    enabled = !uiState.isBusyConnecting,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AccentCyan,
                        contentColor = CockpitBackground,
                        disabledContainerColor = CockpitSurfaceHigh,
                        disabledContentColor = TextMuted
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                ) {
                    Text(
                        text = if (uiState.isBusyConnecting) "Connecting…" else "Connect to ${uiState.activeTargetName}",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

@Composable
private fun ErrorBannerCard(message: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = AccentCrimsonDim),
        border = BorderStroke(1.dp, AccentCrimson.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = AutomotiveIcons.Warning,
                contentDescription = null,
                tint = AccentCrimson,
                modifier = Modifier.size(20.dp)
            )
            Text(text = message, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
        }
    }
}

@Composable
private fun AdapterOptionCard(
    title: String,
    subtitle: String,
    isSelected: Boolean,
    isConnected: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    isSubtitleMonospace: Boolean = false,
    badgeLabel: String? = null
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) CockpitSurfaceHigh else CockpitSurface
        ),
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = when {
                isConnected -> AccentEmerald.copy(alpha = 0.7f)
                isSelected -> AccentCyan
                else -> CockpitOutline
            }
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isSelected) AccentCyanDim else CockpitSurfaceHigh),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isSelected) AccentCyan else TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(text = title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    if (badgeLabel != null) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(AccentEmeraldDim)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = badgeLabel,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = AccentEmerald
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    fontFamily = if (isSubtitleMonospace) FontFamily.Monospace else FontFamily.Default,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }

            RadioButton(
                selected = isSelected,
                onClick = onClick,
                colors = RadioButtonDefaults.colors(
                    selectedColor = if (isConnected) AccentEmerald else AccentCyan,
                    unselectedColor = TextMuted
                )
            )
        }
    }
}

@Composable
private fun BluetoothNoticeCard(
    title: String,
    description: String,
    actionLabel: String? = null,
    onActionClick: () -> Unit = {},
    isWarning: Boolean = false
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = CockpitSurface),
        border = BorderStroke(1.dp, if (isWarning) AccentAmber.copy(alpha = 0.45f) else CockpitOutline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = if (isWarning) AccentAmber else TextPrimary
            )
            Text(text = description, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            if (actionLabel != null) {
                Spacer(modifier = Modifier.height(2.dp))
                Button(
                    onClick = onActionClick,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AccentCyan,
                        contentColor = CockpitBackground
                    )
                ) {
                    Text(actionLabel, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

private fun looksLikeObdName(name: String): Boolean {
    val upper = name.uppercase()
    return listOf("OBD", "ELM", "VGATE", "VLINKER", "CARISTA", "VEEPEAK", "BAFX", "SCAN", "V-LINK")
        .any { upper.contains(it) }
}

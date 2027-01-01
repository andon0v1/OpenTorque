package com.andon0v.opentorque.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.annotation.StringRes
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.andon0v.opentorque.R
import com.andon0v.opentorque.transport.BleDeviceInfo
import com.andon0v.opentorque.transport.BluetoothDeviceInfo
import com.andon0v.opentorque.transport.UsbBaudRateOption
import com.andon0v.opentorque.transport.UsbSerialDeviceInfo
import com.andon0v.opentorque.transport.WifiTcpTransport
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

private enum class DeviceFilterMode(@param:StringRes val labelRes: Int) {
    ALL(R.string.conn_filter_all),
    FAVORITES(R.string.conn_filter_favorites),
    OBD_LIKELY(R.string.conn_filter_obd_likely)
}

private data class FavoriteAdapterEntry(
    val address: String,
    val title: String,
    val subtitle: String,
    val badge: String,
    val target: AdapterTarget
)

@Composable
fun ConnectionScreen(
    uiState: ScannerUiState,
    onSelectTarget: (AdapterTarget) -> Unit,
    onUpdateWifiEndpoint: (host: String, port: Int, selectNow: Boolean) -> Unit,
    onConnectWifi: (host: String, port: Int) -> Unit,
    onRefreshUsbDevices: () -> Unit,
    onSelectUsbBaudRate: (UsbBaudRateOption) -> Unit,
    onConnectUsbDevice: (UsbSerialDeviceInfo) -> Unit,
    onToggleConnection: () -> Unit,
    onCancelReconnect: () -> Unit,
    onAutoConnectOnLaunchChange: (Boolean) -> Unit,
    onAutoReconnectChange: (Boolean) -> Unit,
    onToggleFavoriteDevice: (String) -> Unit,
    onRefreshDevices: () -> Unit,
    onRequestPermissions: () -> Unit,
    onEnableBluetooth: () -> Unit,
    onPairNewAdapter: () -> Unit,
    onToggleBleScan: () -> Unit,
    modifier: Modifier = Modifier
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var filterMode by rememberSaveable { mutableStateOf(DeviceFilterMode.ALL) }

    val favorites = uiState.favoriteDeviceAddresses
    val trimmedQuery = searchQuery.trim()

    val pinnedFavorites = remember(uiState.pairedDevices, uiState.bleDevices, favorites, uiState.savedAdapter) {
        if (favorites.isEmpty()) {
            emptyList()
        } else {
            val pairedByAddr = uiState.pairedDevices.associateBy { it.address }
            val bleByAddr = uiState.bleDevices.associateBy { it.address }
            favorites.mapNotNull { addr ->
                val spp = pairedByAddr[addr]
                val ble = bleByAddr[addr]
                when {
                    spp != null -> FavoriteAdapterEntry(
                        address = addr,
                        title = spp.name,
                        subtitle = spp.address,
                        badge = "SPP ★",
                        target = AdapterTarget.BluetoothDevice(spp)
                    )
                    ble != null -> FavoriteAdapterEntry(
                        address = addr,
                        title = ble.name,
                        subtitle = "${ble.address} • ${ble.rssi} dBm",
                        badge = "BLE ★",
                        target = AdapterTarget.BleDevice(ble)
                    )
                    uiState.savedAdapter?.address == addr -> {
                        val saved = uiState.savedAdapter
                        val target = if (saved.type == "BLE") {
                            AdapterTarget.BleDevice(BleDeviceInfo(saved.name, addr, 0))
                        } else {
                            AdapterTarget.BluetoothDevice(BluetoothDeviceInfo(saved.name, addr))
                        }
                        FavoriteAdapterEntry(
                            address = addr,
                            title = saved.name,
                            subtitle = addr,
                            badge = "${saved.type} ★",
                            target = target
                        )
                    }
                    else -> null
                }
            }.sortedBy { it.title.lowercase() }
        }
    }

    val filteredBleDevices = remember(uiState.bleDevices, trimmedQuery, filterMode, favorites) {
        uiState.bleDevices.filter { device ->
            matchesSearchAndFilter(
                name = device.name,
                address = device.address,
                query = trimmedQuery,
                mode = filterMode,
                isFavorite = device.address in favorites
            )
        }
    }

    val filteredPairedDevices = remember(uiState.pairedDevices, trimmedQuery, filterMode, favorites) {
        uiState.pairedDevices.filter { device ->
            matchesSearchAndFilter(
                name = device.name,
                address = device.address,
                query = trimmedQuery,
                mode = filterMode,
                isFavorite = device.address in favorites
            )
        }
    }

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

        // Auto-Connect on Startup + Auto-Reconnect toggles
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = CockpitSurface),
                border = BorderStroke(1.dp, CockpitOutline)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.conn_auto_connect_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary
                            )
                            val savedText = uiState.savedAdapter?.let {
                                stringResource(R.string.conn_auto_connect_saved_fmt, it.name, it.type)
                            } ?: stringResource(R.string.conn_auto_connect_default_sub)
                            Text(
                                text = savedText,
                                style = MaterialTheme.typography.labelMedium,
                                color = TextSecondary
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = uiState.autoConnectOnLaunch,
                            onCheckedChange = onAutoConnectOnLaunchChange,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = CockpitBackground,
                                checkedTrackColor = AccentCyan,
                                uncheckedThumbColor = TextSecondary,
                                uncheckedTrackColor = CockpitBackground
                            )
                        )
                    }

                    HorizontalDivider(
                        color = CockpitOutline,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.conn_auto_reconnect_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary
                            )
                            Text(
                                text = stringResource(R.string.conn_auto_reconnect_sub),
                                style = MaterialTheme.typography.labelMedium,
                                color = TextSecondary
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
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
        }

        // Pinned Favorite Adapters Section (shown at top whenever non-empty)
        if (pinnedFavorites.isNotEmpty()) {
            item {
                Text(
                    text = stringResource(R.string.conn_favorite_adapters_header),
                    style = MaterialTheme.typography.labelMedium,
                    color = AccentAmber,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                )
            }

            items(items = pinnedFavorites, key = { "fav_${it.address}" }) { entry ->
                val isSelected = uiState.activeTargetAddress == entry.address
                AdapterOptionCard(
                    title = entry.title,
                    subtitle = entry.subtitle,
                    isSubtitleMonospace = true,
                    isSelected = isSelected,
                    isConnected = uiState.isConnected && isSelected,
                    icon = AutomotiveIcons.Bluetooth,
                    badgeLabel = entry.badge,
                    isFavorite = true,
                    onToggleFavorite = { onToggleFavoriteDevice(entry.address) },
                    onClick = { onSelectTarget(entry.target) }
                )
            }
        }

        // Search filter input + filter chips
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = {
                        Text(
                            text = stringResource(R.string.conn_search_placeholder),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextMuted
                        )
                    },
                    singleLine = true,
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            TextButton(onClick = { searchQuery = "" }) {
                                Text(
                                    text = stringResource(R.string.action_clear),
                                    color = AccentCyan,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AccentCyan,
                        unfocusedBorderColor = CockpitOutline,
                        focusedContainerColor = CockpitSurface,
                        unfocusedContainerColor = CockpitSurface,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        cursorColor = AccentCyan
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DeviceFilterMode.entries.forEach { mode ->
                        val selected = filterMode == mode
                        FilterChip(
                            selected = selected,
                            onClick = { filterMode = mode },
                            label = {
                                Text(
                                    text = stringResource(mode.labelRes),
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = CockpitSurfaceHigh,
                                selectedLabelColor = if (mode == DeviceFilterMode.FAVORITES) AccentAmber else AccentCyan,
                                containerColor = CockpitSurface,
                                labelColor = TextSecondary
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = CockpitOutline,
                                selectedBorderColor = if (mode == DeviceFilterMode.FAVORITES) {
                                    AccentAmber.copy(alpha = 0.7f)
                                } else {
                                    AccentCyan.copy(alpha = 0.7f)
                                }
                            )
                        )
                    }
                }
            }
        }

        item {
            TransportSectionHeader(
                title = stringResource(R.string.conn_section_simulator),
                icon = AutomotiveIcons.Simulator,
                modifier = Modifier.padding(start = 4.dp, top = 4.dp)
            )
        }

        item {
            AdapterOptionCard(
                title = stringResource(R.string.conn_mock_ecu_title),
                subtitle = stringResource(R.string.conn_mock_ecu_sub),
                isSelected = uiState.selectedTarget is AdapterTarget.MockEcu,
                isConnected = uiState.isConnected && uiState.selectedTarget is AdapterTarget.MockEcu,
                icon = AutomotiveIcons.Simulator,
                onClick = { onSelectTarget(AdapterTarget.MockEcu) }
            )
        }

        // Wi-Fi / TCP ELM327 Adapter Section
        item {
            TransportSectionHeader(
                title = stringResource(R.string.conn_section_wifi),
                icon = AutomotiveIcons.Wifi,
                modifier = Modifier.padding(start = 4.dp, top = 6.dp)
            )
        }

        item {
            WifiTcpAdapterCard(
                uiState = uiState,
                onUpdateEndpoint = onUpdateWifiEndpoint,
                onConnectWifi = onConnectWifi
            )
        }

        // USB Serial (OTG) Adapter Section
        item {
            TransportSectionHeader(
                title = stringResource(R.string.conn_section_usb),
                icon = AutomotiveIcons.Usb,
                modifier = Modifier.padding(start = 4.dp, top = 6.dp)
            )
        }

        item {
            UsbSerialAdapterCard(
                uiState = uiState,
                onRefreshUsbDevices = onRefreshUsbDevices,
                onSelectBaudRate = onSelectUsbBaudRate,
                onSelectUsbDevice = { onSelectTarget(AdapterTarget.UsbSerial(it)) },
                onConnectUsbDevice = onConnectUsbDevice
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
                TransportSectionHeader(
                    title = stringResource(R.string.conn_section_ble),
                    icon = AutomotiveIcons.Bluetooth,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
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
                        Text(
                            text = stringResource(R.string.conn_ble_stop_scan),
                            style = MaterialTheme.typography.labelLarge,
                            color = AccentAmber,
                            maxLines = 1,
                            softWrap = false
                        )
                    } else {
                        Icon(
                            imageVector = AutomotiveIcons.Scan,
                            contentDescription = null,
                            tint = AccentCyan,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.conn_ble_scan),
                            style = MaterialTheme.typography.labelLarge,
                            color = AccentCyan,
                            maxLines = 1,
                            softWrap = false
                        )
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
                    title = stringResource(
                        if (uiState.isBleScanning) R.string.conn_ble_scanning_title else R.string.conn_ble_empty_title
                    ),
                    description = stringResource(
                        if (uiState.isBleScanning) R.string.conn_ble_scanning_desc else R.string.conn_ble_empty_desc
                    ),
                    actionLabel = if (!uiState.isBleScanning && uiState.bluetoothState == BluetoothListState.LOADED) {
                        stringResource(R.string.conn_ble_scan)
                    } else null,
                    onActionClick = onToggleBleScan
                )
            }
        } else if (filteredBleDevices.isEmpty()) {
            item {
                BluetoothNoticeCard(
                    title = stringResource(R.string.conn_ble_no_match_title),
                    description = stringResource(R.string.conn_ble_no_match_desc_fmt, uiState.bleDevices.size)
                )
            }
        } else {
            items(items = filteredBleDevices, key = { "ble_${it.address}" }) { device ->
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
                    isFavorite = device.address in favorites,
                    onToggleFavorite = { onToggleFavoriteDevice(device.address) },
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
                TransportSectionHeader(
                    title = stringResource(R.string.conn_section_spp),
                    icon = AutomotiveIcons.Bluetooth,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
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
                    Text(
                        text = stringResource(R.string.action_refresh),
                        style = MaterialTheme.typography.labelLarge,
                        color = AccentCyan,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        when (uiState.bluetoothState) {
            BluetoothListState.NOT_LOADED -> item {
                BluetoothNoticeCard(
                    title = stringResource(R.string.conn_bt_not_loaded_title),
                    description = stringResource(R.string.conn_bt_not_loaded_desc),
                    actionLabel = stringResource(R.string.conn_bt_grant_and_load),
                    onActionClick = onRequestPermissions
                )
            }

            BluetoothListState.PERMISSION_DENIED -> item {
                BluetoothNoticeCard(
                    title = stringResource(R.string.conn_bt_perm_denied_title),
                    description = stringResource(R.string.conn_bt_perm_denied_desc),
                    actionLabel = stringResource(R.string.conn_bt_grant_btn),
                    onActionClick = onRequestPermissions,
                    isWarning = true
                )
            }

            BluetoothListState.BLUETOOTH_UNAVAILABLE -> item {
                BluetoothNoticeCard(
                    title = stringResource(R.string.conn_bt_unavailable_title),
                    description = stringResource(R.string.conn_bt_unavailable_desc)
                )
            }

            BluetoothListState.BLUETOOTH_DISABLED -> item {
                BluetoothNoticeCard(
                    title = stringResource(R.string.conn_bt_disabled_title),
                    description = stringResource(R.string.conn_bt_disabled_desc),
                    actionLabel = stringResource(R.string.conn_bt_turn_on),
                    onActionClick = onEnableBluetooth,
                    isWarning = true
                )
            }

            BluetoothListState.LOADED -> {
                if (uiState.pairedDevices.isEmpty()) {
                    item {
                        BluetoothNoticeCard(
                            title = stringResource(R.string.conn_bt_no_paired_title),
                            description = stringResource(R.string.conn_bt_no_paired_desc),
                            actionLabel = stringResource(R.string.conn_bt_pair_new_btn),
                            onActionClick = onPairNewAdapter
                        )
                    }
                } else if (filteredPairedDevices.isEmpty()) {
                    item {
                        BluetoothNoticeCard(
                            title = stringResource(R.string.conn_bt_no_match_title),
                            description = stringResource(R.string.conn_bt_no_match_desc_fmt, uiState.pairedDevices.size)
                        )
                    }
                } else {
                    items(items = filteredPairedDevices, key = { "spp_${it.address}" }) { device ->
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
                            isFavorite = device.address in favorites,
                            onToggleFavorite = { onToggleFavoriteDevice(device.address) },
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
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp)
            ) {
                Text(
                    text = stringResource(R.string.status_reconnecting_fmt, attempt, maxAttempts),
                    style = MaterialTheme.typography.labelLarge,
                    color = AccentAmber
                )
                Text(
                    text = stringResource(
                        R.string.conn_reconnect_next_fmt,
                        (delayMs / 1000L).coerceAtLeast(1L)
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )
            }
            TextButton(onClick = onCancel) {
                Text(
                    text = stringResource(R.string.action_cancel),
                    color = TextPrimary,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    softWrap = false
                )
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
                    text = stringResource(R.string.conn_pair_card_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
            }
            Text(
                text = stringResource(R.string.conn_pair_card_desc),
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
                Text(stringResource(R.string.conn_bt_pair_new_btn), style = MaterialTheme.typography.labelLarge)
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
        ConnectionState.CONNECTED -> Triple(AccentEmerald, AccentEmeraldDim, stringResource(R.string.state_connected))
        ConnectionState.CONNECTING -> Triple(AccentAmber, CockpitSurfaceHigh, stringResource(R.string.dashboard_initializing_elm))
        ConnectionState.ERROR -> Triple(AccentCrimson, AccentCrimsonDim, stringResource(R.string.conn_state_failed))
        ConnectionState.DISCONNECTED -> Triple(TextMuted, CockpitSurfaceHigh, stringResource(R.string.state_disconnected))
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
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                ) {
                    Text(
                        text = uiState.activeTargetName,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    val address = uiState.activeTargetAddress
                    Text(
                        text = when {
                            address == null -> uiState.adapterInfo ?: stringResource(R.string.conn_simulated_elm)
                            uiState.adapterInfo != null -> "${uiState.adapterInfo} • $address"
                            else -> address
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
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
                        color = if (uiState.connectionState == ConnectionState.DISCONNECTED) TextSecondary else dotColor,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            if (uiState.isConnected) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(CockpitBackground)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.conn_pids_count_fmt, uiState.supportedPids.size),
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.labelMedium,
                        color = AccentEmerald
                    )
                    Text(
                        text = stringResource(R.string.conn_atz_ready),
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.labelMedium,
                        color = AccentCyan
                    )
                }
            }

            Button(
                onClick = onToggleConnection,
                enabled = !uiState.isBusyConnecting,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (uiState.isConnected) CockpitSurfaceHigh else AccentCyan,
                    contentColor = if (uiState.isConnected) AccentCrimson else CockpitBackground,
                    disabledContainerColor = CockpitOutline,
                    disabledContentColor = TextMuted
                ),
                border = if (uiState.isConnected) BorderStroke(1.dp, AccentCrimson.copy(alpha = 0.6f)) else null,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (uiState.isBusyConnecting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = AccentAmber
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.dashboard_initializing_elm), style = MaterialTheme.typography.labelLarge)
                } else {
                    Text(
                        text = stringResource(if (uiState.isConnected) R.string.action_disconnect else R.string.action_connect),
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
        border = BorderStroke(1.dp, AccentCrimson.copy(alpha = 0.55f))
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
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary
            )
        }
    }
}

@Composable
private fun AdapterOptionCard(
    title: String,
    subtitle: String,
    isSelected: Boolean,
    isConnected: Boolean,
    icon: ImageVector,
    onClick: () -> Unit,
    isSubtitleMonospace: Boolean = false,
    badgeLabel: String? = null,
    isFavorite: Boolean? = null,
    onToggleFavorite: (() -> Unit)? = null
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
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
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
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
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
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (isFavorite != null && onToggleFavorite != null) {
                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier.size(36.dp)
                ) {
                    Text(
                        text = if (isFavorite) "★" else "☆",
                        fontSize = 20.sp,
                        color = if (isFavorite) AccentAmber else TextMuted
                    )
                }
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

private fun matchesSearchAndFilter(
    name: String,
    address: String,
    query: String,
    mode: DeviceFilterMode,
    isFavorite: Boolean
): Boolean {
    if (query.isNotEmpty()) {
        val matchesText = name.contains(query, ignoreCase = true) ||
            address.contains(query, ignoreCase = true)
        if (!matchesText) return false
    }
    return when (mode) {
        DeviceFilterMode.ALL -> true
        DeviceFilterMode.FAVORITES -> isFavorite
        DeviceFilterMode.OBD_LIKELY -> looksLikeObdName(name)
    }
}

private fun looksLikeObdName(name: String): Boolean {
    val upper = name.uppercase()
    return listOf("OBD", "ELM", "VGATE", "VLINKER", "CARISTA", "VEEPEAK", "BAFX", "SCAN", "V-LINK")
        .any { upper.contains(it) }
}

@Composable
private fun TransportSectionHeader(
    title: String,
    icon: ImageVector,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = TextMuted,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = TextMuted
        )
    }
}

@Composable
private fun WifiTcpAdapterCard(
    uiState: ScannerUiState,
    onUpdateEndpoint: (host: String, port: Int, selectNow: Boolean) -> Unit,
    onConnectWifi: (host: String, port: Int) -> Unit
) {
    var hostInput by remember(uiState.wifiHost) { mutableStateOf(uiState.wifiHost) }
    var portInput by remember(uiState.wifiPort) { mutableStateOf(uiState.wifiPort.toString()) }

    val parsedPort = portInput.toIntOrNull()?.takeIf { it in 1..65535 }
    val isValid = hostInput.trim().isNotEmpty() && parsedPort != null
    val isSelected = uiState.selectedTarget is AdapterTarget.WifiTcp
    val isConnected = uiState.isConnected && isSelected

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = CockpitSurface),
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = when {
                isConnected -> AccentEmerald
                isSelected -> AccentCyan
                else -> CockpitOutline
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSelected) AccentCyanDim else CockpitSurfaceHigh),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = AutomotiveIcons.Wifi,
                            contentDescription = null,
                            tint = if (isSelected) AccentCyan else TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.conn_wifi_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = stringResource(R.string.conn_wifi_sub),
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary
                        )
                    }
                }

                if (isConnected || isSelected) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (isConnected) AccentEmeraldDim else AccentCyanDim)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = stringResource(if (isConnected) R.string.state_connected_caps else R.string.state_selected),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (isConnected) AccentEmerald else AccentCyan,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            // Quick endpoint preset chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WifiTcpTransport.PRESETS.forEach { preset ->
                    val matches = hostInput.trim() == preset.host && portInput.trim() == preset.port.toString()
                    FilterChip(
                        selected = matches,
                        onClick = {
                            hostInput = preset.host
                            portInput = preset.port.toString()
                            onUpdateEndpoint(preset.host, preset.port, true)
                        },
                        label = {
                            Text(
                                text = preset.label,
                                fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                softWrap = false
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AccentCyanDim,
                            selectedLabelColor = AccentCyan,
                            containerColor = CockpitBackground,
                            labelColor = TextSecondary
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = matches,
                            borderColor = CockpitOutline,
                            selectedBorderColor = AccentCyan.copy(alpha = 0.7f)
                        )
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = hostInput,
                    onValueChange = { hostInput = it },
                    label = { Text(stringResource(R.string.conn_wifi_host_label), style = MaterialTheme.typography.labelMedium) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AccentCyan,
                        unfocusedBorderColor = CockpitOutline,
                        focusedContainerColor = CockpitBackground,
                        unfocusedContainerColor = CockpitBackground,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedLabelColor = AccentCyan,
                        unfocusedLabelColor = TextMuted,
                        cursorColor = AccentCyan
                    ),
                    modifier = Modifier.weight(1.6f)
                )

                OutlinedTextField(
                    value = portInput,
                    onValueChange = { next ->
                        portInput = next.filter { it.isDigit() }.take(5)
                    },
                    label = { Text(stringResource(R.string.conn_wifi_port_label), style = MaterialTheme.typography.labelMedium) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AccentCyan,
                        unfocusedBorderColor = CockpitOutline,
                        focusedContainerColor = CockpitBackground,
                        unfocusedContainerColor = CockpitBackground,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedLabelColor = AccentCyan,
                        unfocusedLabelColor = TextMuted,
                        cursorColor = AccentCyan
                    ),
                    modifier = Modifier.weight(0.9f)
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        val port = parsedPort ?: WifiTcpTransport.DEFAULT_PORT
                        onUpdateEndpoint(hostInput.trim(), port, true)
                    },
                    enabled = isValid,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, CockpitOutline),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    Text(
                        text = stringResource(R.string.action_select),
                        color = if (isValid) AccentCyan else TextMuted,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                Button(
                    onClick = {
                        val port = parsedPort ?: WifiTcpTransport.DEFAULT_PORT
                        onConnectWifi(hostInput.trim(), port)
                    },
                    enabled = isValid && !uiState.isBusyConnecting,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AccentCyan,
                        contentColor = CockpitBackground,
                        disabledContainerColor = CockpitSurfaceHigh,
                        disabledContentColor = TextMuted
                    ),
                    modifier = Modifier
                        .weight(1.4f)
                        .fillMaxHeight()
                ) {
                    Text(
                        text = stringResource(if (isConnected) R.string.state_connected else R.string.conn_wifi_connect_btn),
                        style = MaterialTheme.typography.labelLarge,
                        lineHeight = 16.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        softWrap = true,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun UsbSerialAdapterCard(
    uiState: ScannerUiState,
    onRefreshUsbDevices: () -> Unit,
    onSelectBaudRate: (UsbBaudRateOption) -> Unit,
    onSelectUsbDevice: (UsbSerialDeviceInfo) -> Unit,
    onConnectUsbDevice: (UsbSerialDeviceInfo) -> Unit
) {
    val selectedUsb = (uiState.selectedTarget as? AdapterTarget.UsbSerial)?.info

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = CockpitSurface),
        border = BorderStroke(
            width = if (selectedUsb != null) 1.5.dp else 1.dp,
            color = when {
                uiState.isConnected && selectedUsb != null -> AccentEmerald
                selectedUsb != null -> AccentCyan
                else -> CockpitOutline
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selectedUsb != null) AccentCyanDim else CockpitSurfaceHigh),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = AutomotiveIcons.Usb,
                            contentDescription = null,
                            tint = if (selectedUsb != null) AccentCyan else TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.conn_usb_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = stringResource(R.string.conn_usb_sub),
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary
                        )
                    }
                }

                TextButton(
                    onClick = onRefreshUsbDevices,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Icon(
                        imageVector = AutomotiveIcons.Refresh,
                        contentDescription = null,
                        tint = AccentCyan,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.conn_usb_refresh),
                        style = MaterialTheme.typography.labelMedium,
                        color = AccentCyan,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            // Selectable baud rate chips
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.conn_usb_baud_header),
                    style = MaterialTheme.typography.labelMedium,
                    color = TextMuted
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    UsbBaudRateOption.entries.forEach { option ->
                        val selected = uiState.usbBaudRateOption == option
                        val optionText = if (option == UsbBaudRateOption.AUTO) {
                            stringResource(R.string.conn_usb_baud_auto)
                        } else {
                            option.label
                        }
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectBaudRate(option) },
                            label = {
                                Text(
                                    text = optionText,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AccentCyanDim,
                                selectedLabelColor = AccentCyan,
                                containerColor = CockpitBackground,
                                labelColor = TextSecondary
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = CockpitOutline,
                                selectedBorderColor = AccentCyan.copy(alpha = 0.7f)
                            )
                        )
                    }
                }
            }

            HorizontalDivider(color = CockpitOutline)

            if (!uiState.isUsbHostSupported) {
                Text(
                    text = stringResource(R.string.conn_usb_unsupported),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted
                )
            } else if (uiState.usbDevices.isEmpty()) {
                Text(
                    text = stringResource(R.string.conn_usb_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    uiState.usbDevices.forEach { dev ->
                        val isRowSelected = selectedUsb?.deviceId == dev.deviceId
                        val isRowConnected = uiState.isConnected && isRowSelected
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectUsbDevice(dev) },
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = CockpitSurfaceHigh),
                            border = BorderStroke(
                                1.dp,
                                when {
                                    isRowConnected -> AccentEmerald
                                    isRowSelected -> AccentCyan
                                    else -> CockpitOutline
                                }
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = dev.displayName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = stringResource(
                                            if (dev.hasPermission) R.string.conn_usb_dev_ready_fmt else R.string.conn_usb_dev_needs_perm_fmt,
                                            dev.vidPidHex,
                                            dev.driverName
                                        ),
                                        fontFamily = FontFamily.Monospace,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (dev.hasPermission) AccentEmerald else TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Button(
                                    onClick = { onConnectUsbDevice(dev) },
                                    enabled = !uiState.isBusyConnecting,
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (isRowConnected) AccentEmerald else AccentCyan,
                                        contentColor = CockpitBackground
                                    ),
                                    modifier = Modifier.height(34.dp)
                                ) {
                                    Text(
                                        text = stringResource(if (isRowConnected) R.string.state_live else R.string.action_connect),
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}


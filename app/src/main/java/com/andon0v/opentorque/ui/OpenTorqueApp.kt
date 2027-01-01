package com.andon0v.opentorque.ui

import android.app.Activity
import android.content.res.Configuration
import android.net.Uri
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.annotation.StringRes
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.andon0v.opentorque.R
import com.andon0v.opentorque.logging.TripFileInfo
import com.andon0v.opentorque.obd.DisplayUnits
import com.andon0v.opentorque.obd.PollingMode
import com.andon0v.opentorque.obd.TelemetryThresholds
import com.andon0v.opentorque.obd.TripSummary
import com.andon0v.opentorque.obd.VehicleProfile
import com.andon0v.opentorque.transport.UsbBaudRateOption
import com.andon0v.opentorque.transport.UsbSerialDeviceInfo
import com.andon0v.opentorque.ui.components.AutomotiveIcons
import com.andon0v.opentorque.ui.components.NightHudOverlay
import com.andon0v.opentorque.ui.theme.AccentAmber
import com.andon0v.opentorque.ui.theme.AccentCrimson
import com.andon0v.opentorque.ui.theme.AccentCyan
import com.andon0v.opentorque.ui.theme.AccentCyanDim
import com.andon0v.opentorque.ui.theme.AccentEmerald
import com.andon0v.opentorque.ui.theme.CockpitBackground
import com.andon0v.opentorque.ui.theme.CockpitOutline
import com.andon0v.opentorque.ui.theme.CockpitSurface
import com.andon0v.opentorque.ui.theme.TextMuted
import com.andon0v.opentorque.ui.theme.TextPrimary
import com.andon0v.opentorque.ui.theme.TextSecondary

private enum class AppTab(
    @param:StringRes val labelRes: Int,
    @param:StringRes val railLabelRes: Int
) {
    DASHBOARD(R.string.nav_dashboard, R.string.nav_rail_dashboard),
    FAULTS(R.string.nav_fault_codes, R.string.nav_rail_faults),
    CONNECTION(R.string.nav_connection, R.string.nav_rail_connection),
    SETTINGS(R.string.nav_settings, R.string.nav_rail_settings)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OpenTorqueApp(
    uiState: ScannerUiState,
    appVersionName: String,
    onToggleConnection: () -> Unit,
    onCancelReconnect: () -> Unit,
    onAutoConnectOnLaunchChange: (Boolean) -> Unit,
    onAutoReconnectChange: (Boolean) -> Unit,
    onKeepConnectedInBackgroundChange: (Boolean) -> Unit,
    onAutoRecordCsvChange: (Boolean) -> Unit,
    onPollingModeChange: (PollingMode) -> Unit,
    onPollingIntervalChange: (Long) -> Unit,
    onToggleFavoriteDevice: (String) -> Unit,
    onSelectTarget: (AdapterTarget) -> Unit,
    onUpdateWifiEndpoint: (host: String, port: Int, selectNow: Boolean) -> Unit,
    onConnectWifi: (host: String, port: Int) -> Unit,
    onRefreshUsbDevices: () -> Unit,
    onSelectUsbBaudRate: (UsbBaudRateOption) -> Unit,
    onConnectUsbDevice: (UsbSerialDeviceInfo) -> Unit,
    onRefreshDevices: () -> Unit,
    onRequestPermissions: () -> Unit,
    onEnableBluetooth: () -> Unit,
    onPairNewAdapter: () -> Unit,
    onToggleBleScan: () -> Unit,
    onToggleChartPause: () -> Unit,
    onSelectPreset: (CockpitPreset) -> Unit,
    onToggleGaugeVisibility: (GaugeId) -> Unit,
    onResetPeaks: () -> Unit,
    onResetPerformanceTimers: () -> Unit,
    onNightHudChange: (Boolean) -> Unit,
    onUpdateVehicleProfile: (VehicleProfile) -> Unit,
    onUpdateDisplayUnits: (DisplayUnits) -> Unit,
    onUpdateThresholds: (TelemetryThresholds) -> Unit,
    onShiftLightEnabledChange: (Boolean) -> Unit,
    onShiftRpmThresholdChange: (Int) -> Unit,
    onHapticAlertsChange: (Boolean) -> Unit,
    onScanDtcs: () -> Unit,
    onClearDtcs: () -> Unit,
    onLoadReadiness: () -> Unit,
    onLoadFreezeFrame: () -> Unit,
    onRefreshVehicleInfo: () -> Unit,
    onExportSessionBundle: () -> Unit,
    onResetMockFaults: () -> Unit,
    onToggleTripRecording: () -> Unit,
    onRefreshSavedTrips: () -> Unit,
    onAnalyzeTripFile: suspend (TripFileInfo) -> TripSummary,
    onDeleteTrip: (TripFileInfo) -> Unit,
    onClearAllTrips: () -> Unit,
    onGetTripShareUri: (TripFileInfo) -> Uri?,
    onAcceptDisclaimer: () -> Unit,
    onKeepScreenAwakeChange: (Boolean) -> Unit,
    onHideUnsupportedSensorsChange: (Boolean) -> Unit,
    onExportCustomPidsJson: () -> String,
    onImportCustomPidsJson: (String) -> Result<Int>,
    onExportRawLogs: () -> String,
    onClearRawLogs: () -> Unit,
    onDisconnectAndExit: () -> Unit
) {
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    var selectedTab by rememberSaveable { mutableStateOf(AppTab.DASHBOARD) }
    var showRawConsole by remember { mutableStateOf(false) }
    var showCustomPids by remember { mutableStateOf(false) }
    var showThresholdEditor by remember { mutableStateOf(false) }
    var showTripViewer by remember { mutableStateOf(false) }
    var showManualDisclaimer by remember { mutableStateOf(false) }
    var showExitConfirmDialog by remember { mutableStateOf(false) }

    // Swipe-back / Back button navigation hierarchy:
    // 1) Close overlays/HUD first
    // 2) Navigate from non-Dashboard tabs back to Dashboard
    // 3) From Dashboard, show Exit OpenTorque confirmation dialog
    BackHandler(enabled = uiState.hasAcceptedDisclaimer) {
        when {
            uiState.isNightHudEnabled -> onNightHudChange(false)
            showTripViewer -> showTripViewer = false
            showRawConsole -> showRawConsole = false
            showCustomPids -> showCustomPids = false
            showThresholdEditor -> showThresholdEditor = false
            showManualDisclaimer -> showManualDisclaimer = false
            showExitConfirmDialog -> showExitConfirmDialog = false
            selectedTab != AppTab.DASHBOARD -> selectedTab = AppTab.DASHBOARD
            else -> showExitConfirmDialog = true
        }
    }

    // Subtle haptic pulse when a warning/critical threshold is newly breached.
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(uiState.alertPulseToken) {
        if (uiState.alertPulseToken > 0L && uiState.hapticAlertsEnabled) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    val view = LocalView.current
    val keepScreenOn = uiState.shouldKeepScreenOn
    DisposableEffect(view, keepScreenOn) {
        view.keepScreenOn = keepScreenOn
        val window = (view.context as? Activity)?.window
        if (keepScreenOn) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            view.keepScreenOn = false
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    if (uiState.isNightHudEnabled) {
        NightHudOverlay(
            uiState = uiState,
            onExit = { onNightHudChange(false) }
        )
        return
    }

    if (!uiState.hasAcceptedDisclaimer) {
        SafetyDisclaimerDialog(onAccept = onAcceptDisclaimer, dismissible = false)
    } else if (showManualDisclaimer) {
        SafetyDisclaimerDialog(onAccept = { showManualDisclaimer = false }, dismissible = true)
    }

    if (showExitConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showExitConfirmDialog = false },
            containerColor = CockpitSurface,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
            title = { Text(stringResource(R.string.exit_dialog_title)) },
            text = {
                Text(
                    text = stringResource(
                        if (uiState.isConnected || uiState.isRecordingTrip) {
                            R.string.exit_dialog_body_active
                        } else {
                            R.string.exit_dialog_body_idle
                        }
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showExitConfirmDialog = false
                        onDisconnectAndExit()
                    },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AccentCrimson,
                        contentColor = TextPrimary
                    )
                ) {
                    Text(
                        text = stringResource(
                            if (uiState.isConnected || uiState.isRecordingTrip) {
                                R.string.action_disconnect_and_exit
                            } else {
                                R.string.action_exit
                            }
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showExitConfirmDialog = false }) {
                    Text(
                        text = stringResource(R.string.action_stay),
                        color = AccentCyan,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        )
    }

    if (showTripViewer) {
        TripViewerDialog(
            trips = uiState.savedTrips,
            displayUnits = uiState.displayUnits,
            onAnalyzeTrip = onAnalyzeTripFile,
            onDeleteTrip = onDeleteTrip,
            onGetTripShareUri = onGetTripShareUri,
            onDismiss = { showTripViewer = false }
        )
    }

    if (showThresholdEditor) {
        ThresholdEditorDialog(
            initialThresholds = uiState.thresholds,
            onSave = onUpdateThresholds,
            onDismiss = { showThresholdEditor = false }
        )
    }

    if (showCustomPids) {
        CustomPidsDialog(
            initialJson = onExportCustomPidsJson(),
            onImportJson = onImportCustomPidsJson,
            onDismiss = { showCustomPids = false }
        )
    }

    if (showRawConsole) {
        RawConsoleDialog(
            logs = uiState.rawLogs,
            onExportText = onExportRawLogs,
            onClear = onClearRawLogs,
            onDismiss = { showRawConsole = false }
        )
    }

    val statusDotColor by animateColorAsState(
        targetValue = when {
            uiState.isReconnecting -> AccentAmber
            uiState.connectionState == ConnectionState.CONNECTED -> AccentEmerald
            uiState.connectionState == ConnectionState.CONNECTING -> AccentAmber
            uiState.connectionState == ConnectionState.ERROR -> AccentCrimson
            else -> TextMuted
        },
        label = "status_dot_color"
    )

    val openTripsAction: () -> Unit = {
        onRefreshSavedTrips()
        showTripViewer = true
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = CockpitBackground,
        topBar = {
            Column {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = CockpitSurface,
                        titleContentColor = TextPrimary
                    ),
                    title = {
                        Column {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(statusDotColor)
                                )
                                Text(
                                    text = when {
                                        uiState.isReconnecting -> stringResource(
                                            R.string.status_reconnecting_fmt,
                                            uiState.reconnectAttempt,
                                            uiState.reconnectMaxAttempts
                                        )
                                        uiState.connectionState == ConnectionState.CONNECTED -> stringResource(
                                            R.string.status_connected_target_fmt,
                                            uiState.activeTargetName
                                        )
                                        uiState.connectionState == ConnectionState.CONNECTING -> stringResource(
                                            R.string.state_connecting
                                        )
                                        uiState.connectionState == ConnectionState.ERROR -> stringResource(
                                            R.string.state_error
                                        )
                                        else -> stringResource(
                                            R.string.status_disconnected_target_fmt,
                                            uiState.activeTargetName
                                        )
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    },
                    actions = {
                        Button(
                            onClick = onToggleConnection,
                            enabled = !uiState.isBusyConnecting,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            border = if (uiState.isConnected) BorderStroke(1.dp, AccentCrimson.copy(alpha = 0.6f)) else null,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (uiState.isConnected) CockpitBackground else AccentCyan,
                                contentColor = if (uiState.isConnected) AccentCrimson else CockpitBackground,
                                disabledContainerColor = CockpitOutline,
                                disabledContentColor = TextMuted
                            ),
                            modifier = Modifier
                                .padding(end = 12.dp)
                                .height(36.dp)
                        ) {
                            Text(
                                text = stringResource(
                                    when {
                                        uiState.isBusyConnecting -> R.string.state_busy_ellipsis
                                        uiState.isConnected -> R.string.action_disconnect
                                        else -> R.string.action_connect
                                    }
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                )
                HorizontalDivider(thickness = 1.dp, color = CockpitOutline)
            }
        },
        bottomBar = {
            if (!isLandscape) {
                Column {
                    HorizontalDivider(thickness = 1.dp, color = CockpitOutline)
                    NavigationBar(containerColor = CockpitSurface, tonalElevation = 0.dp) {
                        val navColors = NavigationBarItemDefaults.colors(
                            selectedIconColor = AccentCyan,
                            selectedTextColor = AccentCyan,
                            indicatorColor = AccentCyanDim,
                            unselectedIconColor = TextSecondary,
                            unselectedTextColor = TextSecondary
                        )

                        NavigationBarItem(
                            selected = selectedTab == AppTab.DASHBOARD,
                            onClick = { selectedTab = AppTab.DASHBOARD },
                            icon = {
                                Icon(
                                    AutomotiveIcons.Dashboard,
                                    stringResource(AppTab.DASHBOARD.labelRes),
                                    Modifier.size(22.dp)
                                )
                            },
                            label = {
                                Text(
                                    stringResource(AppTab.DASHBOARD.labelRes),
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            colors = navColors
                        )

                        NavigationBarItem(
                            selected = selectedTab == AppTab.FAULTS,
                            onClick = { selectedTab = AppTab.FAULTS },
                            icon = { FaultsTabIcon(dtcCount = uiState.dtcs.size) },
                            label = {
                                Text(
                                    stringResource(AppTab.FAULTS.labelRes),
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            colors = navColors
                        )

                        NavigationBarItem(
                            selected = selectedTab == AppTab.CONNECTION,
                            onClick = { selectedTab = AppTab.CONNECTION },
                            icon = {
                                Icon(
                                    AutomotiveIcons.ConnectionHub,
                                    stringResource(AppTab.CONNECTION.labelRes),
                                    Modifier.size(22.dp)
                                )
                            },
                            label = {
                                Text(
                                    stringResource(AppTab.CONNECTION.labelRes),
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            colors = navColors
                        )

                        NavigationBarItem(
                            selected = selectedTab == AppTab.SETTINGS,
                            onClick = { selectedTab = AppTab.SETTINGS },
                            icon = {
                                Icon(
                                    AutomotiveIcons.Settings,
                                    stringResource(AppTab.SETTINGS.labelRes),
                                    Modifier.size(22.dp)
                                )
                            },
                            label = {
                                Text(
                                    stringResource(AppTab.SETTINGS.labelRes),
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            colors = navColors
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (isLandscape) {
                val railColors = NavigationRailItemDefaults.colors(
                    selectedIconColor = AccentCyan,
                    selectedTextColor = AccentCyan,
                    indicatorColor = AccentCyanDim,
                    unselectedIconColor = TextSecondary,
                    unselectedTextColor = TextSecondary
                )
                NavigationRail(
                    containerColor = CockpitSurface,
                    modifier = Modifier.fillMaxHeight()
                ) {
                    NavigationRailItem(
                        selected = selectedTab == AppTab.DASHBOARD,
                        onClick = { selectedTab = AppTab.DASHBOARD },
                        icon = {
                            Icon(
                                AutomotiveIcons.Dashboard,
                                stringResource(AppTab.DASHBOARD.labelRes),
                                Modifier.size(22.dp)
                            )
                        },
                        label = {
                            Text(
                                stringResource(AppTab.DASHBOARD.railLabelRes),
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        colors = railColors
                    )
                    NavigationRailItem(
                        selected = selectedTab == AppTab.FAULTS,
                        onClick = { selectedTab = AppTab.FAULTS },
                        icon = { FaultsTabIcon(dtcCount = uiState.dtcs.size) },
                        label = {
                            Text(
                                stringResource(AppTab.FAULTS.railLabelRes),
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        colors = railColors
                    )
                    NavigationRailItem(
                        selected = selectedTab == AppTab.CONNECTION,
                        onClick = { selectedTab = AppTab.CONNECTION },
                        icon = {
                            Icon(
                                AutomotiveIcons.ConnectionHub,
                                stringResource(AppTab.CONNECTION.labelRes),
                                Modifier.size(22.dp)
                            )
                        },
                        label = {
                            Text(
                                stringResource(AppTab.CONNECTION.railLabelRes),
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        colors = railColors
                    )
                    NavigationRailItem(
                        selected = selectedTab == AppTab.SETTINGS,
                        onClick = { selectedTab = AppTab.SETTINGS },
                        icon = {
                            Icon(
                                AutomotiveIcons.Settings,
                                stringResource(AppTab.SETTINGS.labelRes),
                                Modifier.size(22.dp)
                            )
                        },
                        label = {
                            Text(
                                stringResource(AppTab.SETTINGS.railLabelRes),
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        colors = railColors
                    )
                }
                VerticalDivider(thickness = 1.dp, color = CockpitOutline)
            }

            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                when (selectedTab) {
                    AppTab.DASHBOARD -> DashboardScreen(
                        uiState = uiState,
                        onConnectClick = onToggleConnection,
                        onCancelReconnect = onCancelReconnect,
                        onSelectPreset = onSelectPreset,
                        onOpenNightHud = { onNightHudChange(true) },
                        onResetPeaks = onResetPeaks,
                        onResetPerformanceTimers = onResetPerformanceTimers,
                        onToggleTripRecording = onToggleTripRecording,
                        onOpenTripsViewer = openTripsAction,
                        onToggleChartPause = onToggleChartPause
                    )

                    AppTab.FAULTS -> FaultScannerScreen(
                        uiState = uiState,
                        onScanClick = onScanDtcs,
                        onClearClick = onClearDtcs,
                        onLoadReadinessClick = onLoadReadiness,
                        onLoadFreezeFrameClick = onLoadFreezeFrame,
                        onRefreshVehicleInfoClick = onRefreshVehicleInfo,
                        onExportSessionBundle = onExportSessionBundle,
                        onResetMockFaultsClick = onResetMockFaults
                    )

                    AppTab.CONNECTION -> ConnectionScreen(
                        uiState = uiState,
                        onSelectTarget = onSelectTarget,
                        onUpdateWifiEndpoint = onUpdateWifiEndpoint,
                        onConnectWifi = onConnectWifi,
                        onRefreshUsbDevices = onRefreshUsbDevices,
                        onSelectUsbBaudRate = onSelectUsbBaudRate,
                        onConnectUsbDevice = onConnectUsbDevice,
                        onToggleConnection = onToggleConnection,
                        onCancelReconnect = onCancelReconnect,
                        onAutoConnectOnLaunchChange = onAutoConnectOnLaunchChange,
                        onAutoReconnectChange = onAutoReconnectChange,
                        onToggleFavoriteDevice = onToggleFavoriteDevice,
                        onRefreshDevices = onRefreshDevices,
                        onRequestPermissions = onRequestPermissions,
                        onEnableBluetooth = onEnableBluetooth,
                        onPairNewAdapter = onPairNewAdapter,
                        onToggleBleScan = onToggleBleScan
                    )

                    AppTab.SETTINGS -> SettingsScreen(
                        uiState = uiState,
                        appVersionName = appVersionName,
                        onUpdateVehicleProfile = onUpdateVehicleProfile,
                        onUpdateDisplayUnits = onUpdateDisplayUnits,
                        onKeepScreenAwakeChange = onKeepScreenAwakeChange,
                        onHideUnsupportedSensorsChange = onHideUnsupportedSensorsChange,
                        onToggleGaugeVisibility = onToggleGaugeVisibility,
                        onPollingModeChange = onPollingModeChange,
                        onPollingIntervalChange = onPollingIntervalChange,
                        onKeepConnectedInBackgroundChange = onKeepConnectedInBackgroundChange,
                        onAutoConnectOnLaunchChange = onAutoConnectOnLaunchChange,
                        onAutoReconnectChange = onAutoReconnectChange,
                        onHapticAlertsChange = onHapticAlertsChange,
                        onShiftLightEnabledChange = onShiftLightEnabledChange,
                        onShiftRpmThresholdChange = onShiftRpmThresholdChange,
                        onOpenThresholdEditor = { showThresholdEditor = true },
                        onAutoRecordCsvChange = onAutoRecordCsvChange,
                        onOpenTripsViewer = openTripsAction,
                        onGetTripShareUri = onGetTripShareUri,
                        onClearAllTrips = onClearAllTrips,
                        onOpenCustomPids = { showCustomPids = true },
                        onOpenRawConsole = { showRawConsole = true },
                        onExportSessionBundle = onExportSessionBundle,
                        onShowDisclaimer = { showManualDisclaimer = true }
                    )
                }
            }
        }
    }
}

@Composable
private fun FaultsTabIcon(dtcCount: Int) {
    BadgedBox(
        badge = {
            if (dtcCount > 0) {
                Badge(containerColor = AccentCrimson, contentColor = TextPrimary) {
                    Text(dtcCount.toString())
                }
            }
        }
    ) {
        Icon(AutomotiveIcons.Warning, stringResource(AppTab.FAULTS.labelRes), Modifier.size(22.dp))
    }
}

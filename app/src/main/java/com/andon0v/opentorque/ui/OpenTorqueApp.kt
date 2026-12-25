package com.andon0v.opentorque.ui

import android.app.Activity
import android.net.Uri
import android.view.WindowManager
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.andon0v.opentorque.logging.TripFileInfo
import com.andon0v.opentorque.ui.components.AutomotiveIcons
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

private enum class AppTab(val label: String) {
    DASHBOARD("Dashboard"),
    FAULTS("Fault Codes"),
    CONNECTION("Connection")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OpenTorqueApp(
    uiState: ScannerUiState,
    appVersionName: String,
    onToggleConnection: () -> Unit,
    onSelectTarget: (AdapterTarget) -> Unit,
    onRefreshDevices: () -> Unit,
    onRequestPermissions: () -> Unit,
    onEnableBluetooth: () -> Unit,
    onPairNewAdapter: () -> Unit,
    onToggleBleScan: () -> Unit,
    onToggleChartPause: () -> Unit,
    onScanDtcs: () -> Unit,
    onClearDtcs: () -> Unit,
    onLoadFreezeFrame: () -> Unit,
    onResetMockFaults: () -> Unit,
    onToggleTripRecording: () -> Unit,
    onRefreshSavedTrips: () -> Unit,
    onDeleteTrip: (TripFileInfo) -> Unit,
    onGetTripShareUri: (TripFileInfo) -> Uri?,
    onAcceptDisclaimer: () -> Unit,
    onKeepScreenAwakeChange: (Boolean) -> Unit,
    onUnitSystemChange: (UnitSystem) -> Unit,
    onExportRawLogs: () -> String,
    onClearRawLogs: () -> Unit
) {
    var selectedTab by rememberSaveable { mutableStateOf(AppTab.DASHBOARD) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showRawConsole by remember { mutableStateOf(false) }
    var showManualDisclaimer by remember { mutableStateOf(false) }

    val view = LocalView.current
    val keepScreenOn = uiState.shouldKeepScreenOn
    DisposableEffect(view, keepScreenOn) {
        val window = (view.context as? Activity)?.window
        if (keepScreenOn) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    if (!uiState.hasAcceptedDisclaimer) {
        SafetyDisclaimerDialog(
            onAccept = onAcceptDisclaimer,
            dismissible = false
        )
    } else if (showManualDisclaimer) {
        SafetyDisclaimerDialog(
            onAccept = { showManualDisclaimer = false },
            dismissible = true
        )
    }

    if (showSettingsSheet) {
        SettingsSheet(
            uiState = uiState,
            appVersionName = appVersionName,
            onDismiss = { showSettingsSheet = false },
            onKeepScreenAwakeChange = onKeepScreenAwakeChange,
            onUnitSystemChange = onUnitSystemChange,
            onOpenRawConsole = {
                showSettingsSheet = false
                showRawConsole = true
            },
            onShowDisclaimer = {
                showSettingsSheet = false
                showManualDisclaimer = true
            }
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
        targetValue = when (uiState.connectionState) {
            ConnectionState.CONNECTED -> AccentEmerald
            ConnectionState.CONNECTING -> AccentAmber
            ConnectionState.ERROR -> AccentCrimson
            ConnectionState.DISCONNECTED -> TextMuted
        },
        label = "status_dot_color"
    )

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
                                text = "OpenTorque",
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
                                    text = when (uiState.connectionState) {
                                        ConnectionState.CONNECTED -> "Connected • ${uiState.activeTargetName}"
                                        ConnectionState.CONNECTING -> "Connecting…"
                                        ConnectionState.ERROR -> "Error"
                                        ConnectionState.DISCONNECTED -> "Disconnected • ${uiState.activeTargetName}"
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
                        IconButton(onClick = { showSettingsSheet = true }) {
                            Icon(
                                imageVector = AutomotiveIcons.Settings,
                                contentDescription = "Settings & Diagnostics",
                                tint = TextSecondary,
                                modifier = Modifier.size(21.dp)
                            )
                        }

                        Button(
                            onClick = onToggleConnection,
                            enabled = !uiState.isBusyConnecting,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            border = if (uiState.isConnected) {
                                BorderStroke(1.dp, AccentCrimson.copy(alpha = 0.6f))
                            } else {
                                null
                            },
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
                                text = when {
                                    uiState.isBusyConnecting -> "…"
                                    uiState.isConnected -> "Disconnect"
                                    else -> "Connect"
                                },
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                )
                HorizontalDivider(thickness = 1.dp, color = CockpitOutline)
            }
        },
        bottomBar = {
            Column {
                HorizontalDivider(thickness = 1.dp, color = CockpitOutline)
                NavigationBar(
                    containerColor = CockpitSurface,
                    tonalElevation = 0.dp
                ) {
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
                                imageVector = AutomotiveIcons.Dashboard,
                                contentDescription = AppTab.DASHBOARD.label,
                                modifier = Modifier.size(22.dp)
                            )
                        },
                        label = {
                            Text(
                                text = AppTab.DASHBOARD.label,
                                style = MaterialTheme.typography.labelMedium
                            )
                        },
                        colors = navColors
                    )

                    NavigationBarItem(
                        selected = selectedTab == AppTab.FAULTS,
                        onClick = { selectedTab = AppTab.FAULTS },
                        icon = {
                            BadgedBox(
                                badge = {
                                    if (uiState.dtcs.isNotEmpty()) {
                                        Badge(
                                            containerColor = AccentCrimson,
                                            contentColor = TextPrimary
                                        ) {
                                            Text(text = uiState.dtcs.size.toString())
                                        }
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = AutomotiveIcons.Warning,
                                    contentDescription = AppTab.FAULTS.label,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        },
                        label = {
                            Text(
                                text = AppTab.FAULTS.label,
                                style = MaterialTheme.typography.labelMedium
                            )
                        },
                        colors = navColors
                    )

                    NavigationBarItem(
                        selected = selectedTab == AppTab.CONNECTION,
                        onClick = { selectedTab = AppTab.CONNECTION },
                        icon = {
                            Icon(
                                imageVector = AutomotiveIcons.Bluetooth,
                                contentDescription = AppTab.CONNECTION.label,
                                modifier = Modifier.size(22.dp)
                            )
                        },
                        label = {
                            Text(
                                text = AppTab.CONNECTION.label,
                                style = MaterialTheme.typography.labelMedium
                            )
                        },
                        colors = navColors
                    )
                }
            }
        }
    ) { innerPadding ->
        when (selectedTab) {
            AppTab.DASHBOARD -> DashboardScreen(
                uiState = uiState,
                onConnectClick = onToggleConnection,
                onToggleTripRecording = onToggleTripRecording,
                onRefreshSavedTrips = onRefreshSavedTrips,
                onDeleteTrip = onDeleteTrip,
                onGetTripShareUri = onGetTripShareUri,
                onToggleChartPause = onToggleChartPause,
                modifier = Modifier.padding(innerPadding)
            )

            AppTab.FAULTS -> FaultScannerScreen(
                uiState = uiState,
                onScanClick = onScanDtcs,
                onClearClick = onClearDtcs,
                onLoadFreezeFrameClick = onLoadFreezeFrame,
                onResetMockFaultsClick = onResetMockFaults,
                modifier = Modifier.padding(innerPadding)
            )

            AppTab.CONNECTION -> ConnectionScreen(
                uiState = uiState,
                onSelectTarget = onSelectTarget,
                onToggleConnection = onToggleConnection,
                onRefreshDevices = onRefreshDevices,
                onRequestPermissions = onRequestPermissions,
                onEnableBluetooth = onEnableBluetooth,
                onPairNewAdapter = onPairNewAdapter,
                onToggleBleScan = onToggleBleScan,
                modifier = Modifier.padding(innerPadding)
            )
        }
    }
}

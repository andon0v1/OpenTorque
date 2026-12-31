package com.andon0v.opentorque

import android.Manifest
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import com.andon0v.opentorque.service.TelemetrySessionCoordinator
import com.andon0v.opentorque.ui.OpenTorqueApp
import com.andon0v.opentorque.ui.ScannerViewModel
import com.andon0v.opentorque.ui.theme.OpenTorqueTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Deterministic Jetpack Compose UI smoke test suite verifying tab navigation,
 * Wi-Fi/USB connection sections, Mock ECU live telemetry connection,
 * Offline DTC Lookup search/close, and swipe-back Exit confirmation dialog.
 */
@RunWith(AndroidJUnit4::class)
class OpenTorqueUiSmokeTest {

    @get:Rule(order = 0)
    val notificationPermissionRule: GrantPermissionRule =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            GrantPermissionRule.grant()
        }

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val hasLazyListScrollAction =
        SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollToIndex)

    private fun launchOpenTorque(): ScannerViewModel {
        val coordinator = TelemetrySessionCoordinator()
        val viewModel = ScannerViewModel(coordinator = coordinator)
        composeRule.setContent {
            val uiState by viewModel.uiState.collectAsState()
            OpenTorqueTheme {
                OpenTorqueApp(
                    uiState = uiState,
                    appVersionName = "0.9.0",
                    onToggleConnection = viewModel::toggleConnection,
                    onCancelReconnect = viewModel::cancelReconnect,
                    onAutoConnectOnLaunchChange = viewModel::setAutoConnectOnLaunch,
                    onAutoReconnectChange = viewModel::setAutoReconnect,
                    onKeepConnectedInBackgroundChange = viewModel::setKeepConnectedInBackground,
                    onAutoRecordCsvChange = viewModel::setAutoRecordCsvOnConnect,
                    onPollingModeChange = viewModel::setPollingMode,
                    onPollingIntervalChange = viewModel::setPollingIntervalMs,
                    onToggleFavoriteDevice = viewModel::toggleFavoriteDevice,
                    onSelectTarget = viewModel::selectTarget,
                    onUpdateWifiEndpoint = { host, port, selectNow ->
                        viewModel.updateWifiEndpoint(host, port, selectNow)
                    },
                    onConnectWifi = { host, port ->
                        viewModel.updateWifiEndpoint(host, port, selectImmediately = true)
                    },
                    onRefreshUsbDevices = {},
                    onSelectUsbBaudRate = viewModel::setUsbBaudRateOption,
                    onConnectUsbDevice = {},
                    onRefreshDevices = {},
                    onRequestPermissions = {},
                    onEnableBluetooth = {},
                    onPairNewAdapter = {},
                    onToggleBleScan = {},
                    onToggleChartPause = viewModel::toggleChartPaused,
                    onSelectPreset = viewModel::setPreset,
                    onToggleGaugeVisibility = viewModel::toggleGaugeVisibility,
                    onResetPeaks = viewModel::resetPeaks,
                    onResetPerformanceTimers = viewModel::resetPerformanceTimers,
                    onNightHudChange = viewModel::setNightHudEnabled,
                    onUpdateVehicleProfile = viewModel::updateVehicleProfile,
                    onUpdateDisplayUnits = viewModel::updateDisplayUnits,
                    onUpdateThresholds = viewModel::updateThresholds,
                    onShiftLightEnabledChange = viewModel::setShiftLightEnabled,
                    onShiftRpmThresholdChange = viewModel::setShiftRpmThreshold,
                    onHapticAlertsChange = viewModel::setHapticAlertsEnabled,
                    onScanDtcs = viewModel::scanDtcs,
                    onClearDtcs = viewModel::clearDtcs,
                    onLoadReadiness = viewModel::loadReadiness,
                    onLoadFreezeFrame = viewModel::loadFreezeFrame,
                    onRefreshVehicleInfo = viewModel::refreshVehicleEcuInfo,
                    onExportSessionBundle = {},
                    onResetMockFaults = viewModel::resetMockFaults,
                    onToggleTripRecording = viewModel::toggleTripRecording,
                    onRefreshSavedTrips = viewModel::refreshSavedTrips,
                    onAnalyzeTripFile = viewModel::analyzeTripFile,
                    onDeleteTrip = viewModel::deleteTrip,
                    onClearAllTrips = viewModel::clearAllTrips,
                    onGetTripShareUri = viewModel::getTripShareUri,
                    onAcceptDisclaimer = viewModel::acceptDisclaimer,
                    onKeepScreenAwakeChange = viewModel::setKeepScreenAwake,
                    onHideUnsupportedSensorsChange = viewModel::setHideUnsupportedSensors,
                    onExportCustomPidsJson = viewModel::exportCustomPidsJson,
                    onImportCustomPidsJson = viewModel::importCustomPidsJson,
                    onExportRawLogs = viewModel::exportRawLogsText,
                    onClearRawLogs = viewModel::clearRawLogs,
                    onDisconnectAndExit = { viewModel.disconnect() }
                )
            }
        }
        return viewModel
    }

    @Test
    fun navigateAllFourTabs_andVerifyWifiAndUsbSectionsOnConnection() {
        launchOpenTorque()

        // 1. Dashboard is initial tab
        composeRule.onNodeWithText("ENGINE SPEED").assertIsDisplayed()

        // 2. Fault Codes tab
        composeRule.onNodeWithText("Fault Codes").performClick()
        composeRule.onAllNodes(hasLazyListScrollAction).onFirst()
            .performScrollToNode(hasText("Offline DTC Lookup"))
        composeRule.onNodeWithText("Offline DTC Lookup").assertIsDisplayed()

        // 3. Connection tab — verify Wi-Fi TCP and USB Serial (OTG) sections render
        composeRule.onNodeWithText("Connection").performClick()
        val connectionList = composeRule.onAllNodes(hasLazyListScrollAction).onFirst()
        connectionList.performScrollToNode(hasText("Wi-Fi / TCP ELM327"))
        composeRule.onNodeWithText("Wi-Fi / TCP ELM327").assertIsDisplayed()
        connectionList.performScrollToNode(hasText("USB Serial (OTG)"))
        composeRule.onNodeWithText("USB Serial (OTG)").assertIsDisplayed()

        // 4. Settings tab
        composeRule.onNodeWithText("Settings").performClick()
        composeRule.onNodeWithText("VEHICLE PROFILE", substring = true).assertIsDisplayed()

        // Navigate back to Dashboard
        composeRule.onNodeWithText("Dashboard").performClick()
        composeRule.onNodeWithText("ENGINE SPEED").assertIsDisplayed()
    }

    @Test
    fun connectMockEcu_showsConnectedStateAndLiveGaugesOnDashboard() {
        val viewModel = launchOpenTorque()
        try {
            composeRule.onNodeWithText("Connection").performClick()
            val connectionList = composeRule.onAllNodes(hasLazyListScrollAction).onFirst()
            connectionList.performScrollToNode(hasText("Mock ECU (OBD-II Simulator)"))
            composeRule.onNodeWithText("Mock ECU (OBD-II Simulator)").performClick()

            // Trigger connection via top-bar Connect button
            composeRule.onAllNodesWithText("Connect").onFirst().performClick()

            composeRule.waitUntil(timeoutMillis = 5_000L) {
                viewModel.uiState.value.isConnected && viewModel.uiState.value.rpm != null
            }

            // Scroll back to ActiveConnectionCard at index 0 to assert Connected badge
            connectionList.performScrollToIndex(0)
            composeRule.onNodeWithText("Connected").assertIsDisplayed()

            composeRule.onNodeWithText("Dashboard").performClick()
            composeRule.onNodeWithText("ENGINE SPEED").assertIsDisplayed()
            composeRule.onAllNodesWithText("RPM").onFirst().assertIsDisplayed()
        } finally {
            viewModel.disconnect()
        }
    }

    @Test
    fun offlineDtcLookup_searchesP0171_showsTitle_andClosesCleanly() {
        launchOpenTorque()

        composeRule.onNodeWithText("Fault Codes").performClick()
        composeRule.onAllNodes(hasLazyListScrollAction).onFirst()
            .performScrollToNode(hasText("Offline DTC Lookup"))
        composeRule.onNodeWithText("Offline DTC Lookup").performClick()

        composeRule.onNodeWithText("Offline DTC Dictionary").assertIsDisplayed()
        composeRule.onNode(hasSetTextAction()).performTextInput("P0171")
        composeRule.onNodeWithText("System Too Lean (Bank 1)", substring = true).assertIsDisplayed()

        composeRule.onNodeWithText("Close").performClick()
        composeRule.onNodeWithText("Offline DTC Dictionary").assertDoesNotExist()
    }

    @Test
    fun systemBackOnDashboard_showsExitDialog_andStayDismissesCleanly() {
        launchOpenTorque()

        composeRule.onNodeWithText("ENGINE SPEED").assertIsDisplayed()
        composeRule.activityRule.scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.onBackPressed()
        }

        composeRule.onNodeWithText("Exit OpenTorque?").assertIsDisplayed()
        composeRule.onNodeWithText("Stay").performClick()
        composeRule.onNodeWithText("Exit OpenTorque?").assertDoesNotExist()
    }
}

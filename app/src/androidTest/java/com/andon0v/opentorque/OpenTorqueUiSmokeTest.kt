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
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import com.andon0v.opentorque.obd.DtcDictionary
import com.andon0v.opentorque.service.TelemetrySessionCoordinator
import com.andon0v.opentorque.ui.LanguageManager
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
 *
 * All label assertions resolve localized string resources via Instrumentation targetContext
 * so the suite passes cleanly under any device or per-app locale (e.g., `en`, `bg`).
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

    private fun resString(id: Int): String =
        InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

    private fun activeLanguageCode(): String {
        val cfgLang = InstrumentationRegistry.getInstrumentation()
            .targetContext.resources.configuration.locales[0]?.language
        return LanguageManager.resolveEffectiveLanguageCode(cfgLang)
    }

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

        val engineSpeedTitle = resString(R.string.sensor_engine_speed).uppercase()
        val navDashboard = resString(R.string.nav_dashboard)
        val navFaults = resString(R.string.nav_fault_codes)
        val navConnection = resString(R.string.nav_connection)
        val navSettings = resString(R.string.nav_settings)
        val offlineLookupLabel = resString(R.string.dtc_offline_lookup_btn)
        val wifiTitle = resString(R.string.conn_wifi_title)
        val usbTitle = resString(R.string.conn_usb_title)
        val settingsLanguageTitle = resString(R.string.settings_language_title)
        val settingsVehicleBadge = resString(R.string.settings_sec1_badge)

        // 1. Dashboard is initial tab
        composeRule.onNodeWithText(engineSpeedTitle).assertIsDisplayed()

        // 2. Fault Codes tab
        composeRule.onNodeWithText(navFaults).performClick()
        composeRule.onAllNodes(hasLazyListScrollAction).onFirst()
            .performScrollToNode(hasText(offlineLookupLabel))
        composeRule.onNodeWithText(offlineLookupLabel).assertIsDisplayed()

        // 3. Connection tab — verify Wi-Fi TCP and USB Serial (OTG) sections render
        composeRule.onNodeWithText(navConnection).performClick()
        val connectionList = composeRule.onAllNodes(hasLazyListScrollAction).onFirst()
        connectionList.performScrollToNode(hasText(wifiTitle))
        composeRule.onNodeWithText(wifiTitle).assertIsDisplayed()
        connectionList.performScrollToNode(hasText(usbTitle))
        composeRule.onNodeWithText(usbTitle).assertIsDisplayed()

        // 4. Settings tab — verify Language picker & Vehicle Profile cards render
        composeRule.onNodeWithText(navSettings).performClick()
        composeRule.onNodeWithText(settingsLanguageTitle).assertIsDisplayed()
        composeRule.onNodeWithText(settingsVehicleBadge, substring = true).assertIsDisplayed()

        // Navigate back to Dashboard
        composeRule.onNodeWithText(navDashboard).performClick()
        composeRule.onNodeWithText(engineSpeedTitle).assertIsDisplayed()
    }

    @Test
    fun connectMockEcu_showsConnectedStateAndLiveGaugesOnDashboard() {
        val viewModel = launchOpenTorque()
        val navConnection = resString(R.string.nav_connection)
        val navDashboard = resString(R.string.nav_dashboard)
        val mockEcuTitle = resString(R.string.conn_mock_ecu_title)
        val connectLabel = resString(R.string.action_connect)
        val connectedState = resString(R.string.state_connected)
        val engineSpeedTitle = resString(R.string.sensor_engine_speed).uppercase()
        val rpmShort = resString(R.string.sensor_rpm_short)

        try {
            composeRule.onNodeWithText(navConnection).performClick()
            val connectionList = composeRule.onAllNodes(hasLazyListScrollAction).onFirst()
            connectionList.performScrollToNode(hasText(mockEcuTitle))
            composeRule.onNodeWithText(mockEcuTitle).performClick()

            // Trigger connection via top-bar Connect button
            composeRule.onAllNodesWithText(connectLabel).onFirst().performClick()

            composeRule.waitUntil(timeoutMillis = 5_000L) {
                viewModel.uiState.value.isConnected && viewModel.uiState.value.rpm != null
            }

            // Scroll back to ActiveConnectionCard at index 0 to assert Connected badge
            connectionList.performScrollToIndex(0)
            composeRule.onNodeWithText(connectedState).assertIsDisplayed()

            composeRule.onNodeWithText(navDashboard).performClick()
            composeRule.onNodeWithText(engineSpeedTitle).assertIsDisplayed()
            composeRule.onAllNodesWithText(rpmShort).onFirst().assertIsDisplayed()
        } finally {
            viewModel.disconnect()
        }
    }

    @Test
    fun offlineDtcLookup_searchesP0171_showsTitle_andClosesCleanly() {
        launchOpenTorque()

        val navFaults = resString(R.string.nav_fault_codes)
        val offlineLookupLabel = resString(R.string.dtc_offline_lookup_btn)
        val dictTitle = resString(R.string.dtc_dict_title)
        val closeLabel = resString(R.string.action_close)
        val expectedP0171Title = DtcDictionary.lookup("P0171", activeLanguageCode()).title

        composeRule.onNodeWithText(navFaults).performClick()
        composeRule.onAllNodes(hasLazyListScrollAction).onFirst()
            .performScrollToNode(hasText(offlineLookupLabel))
        composeRule.onNodeWithText(offlineLookupLabel).performClick()

        composeRule.onNodeWithText(dictTitle).assertIsDisplayed()
        composeRule.onNode(hasSetTextAction()).performTextInput("P0171")
        composeRule.onNodeWithText(expectedP0171Title, substring = true).assertIsDisplayed()

        composeRule.onNodeWithText(closeLabel).performClick()
        composeRule.onNodeWithText(dictTitle).assertDoesNotExist()
    }

    @Test
    fun systemBackOnDashboard_showsExitDialog_andStayDismissesCleanly() {
        launchOpenTorque()

        val engineSpeedTitle = resString(R.string.sensor_engine_speed).uppercase()
        val exitDialogTitle = resString(R.string.exit_dialog_title)
        val stayLabel = resString(R.string.action_stay)

        composeRule.onNodeWithText(engineSpeedTitle).assertIsDisplayed()
        composeRule.activityRule.scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.onBackPressed()
        }

        composeRule.onNodeWithText(exitDialogTitle).assertIsDisplayed()
        composeRule.onNodeWithText(stayLabel).performClick()
        composeRule.onNodeWithText(exitDialogTitle).assertDoesNotExist()
    }
}

package com.andon0v.opentorque

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import com.andon0v.opentorque.logging.SessionBundleExporter
import com.andon0v.opentorque.logging.TripCsvLogger
import com.andon0v.opentorque.transport.BleScanStartResult
import com.andon0v.opentorque.transport.BleScannerHelper
import com.andon0v.opentorque.transport.BleTransport
import com.andon0v.opentorque.transport.BluetoothClassicTransport
import com.andon0v.opentorque.transport.BluetoothPermissions
import com.andon0v.opentorque.transport.BluetoothStateHelper
import com.andon0v.opentorque.transport.MockEcuTransport
import com.andon0v.opentorque.transport.getPairedBluetoothDevices
import com.andon0v.opentorque.ui.AdapterTarget
import com.andon0v.opentorque.ui.AppPreferences
import com.andon0v.opentorque.ui.OpenTorqueApp
import com.andon0v.opentorque.ui.ScannerViewModel
import com.andon0v.opentorque.ui.theme.OpenTorqueTheme
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private var pendingConnectAfterPermission = false
    private var pendingEnableBluetoothAfterPermission = false
    private var pendingBleScanAfterPermission = false

    private lateinit var bleScanner: BleScannerHelper

    private val appVersionName: String by lazy {
        runCatching {
            packageManager.getPackageInfo(packageName, 0).versionName
        }.getOrNull() ?: "0.7.0"
    }

    private val viewModel: ScannerViewModel by viewModels {
        val appContext = applicationContext
        val prefs = AppPreferences(appContext)
        val tripLogger = TripCsvLogger(appContext)
        val bundleExporter = SessionBundleExporter(appContext)
        val version = appVersionName
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                val mockTransport = MockEcuTransport()
                return ScannerViewModel(
                    mockTransport = mockTransport,
                    transportFactory = { target, onLog ->
                        when (target) {
                            AdapterTarget.MockEcu -> mockTransport
                            is AdapterTarget.BluetoothDevice -> BluetoothClassicTransport(
                                context = appContext,
                                deviceAddress = target.info.address,
                                onLog = onLog
                            )
                            is AdapterTarget.BleDevice -> BleTransport(
                                context = appContext,
                                deviceAddress = target.info.address,
                                onLog = onLog
                            )
                        }
                    },
                    appPreferences = prefs,
                    tripCsvLogger = tripLogger,
                    sessionBundleExporter = bundleExporter,
                    appVersionName = version
                ) as T
            }
        }
    }

    private val bluetoothPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val allGranted = grants.values.all { it } &&
            BluetoothPermissions.hasAllRequiredPermissions(this)
        val shouldConnect = pendingConnectAfterPermission
        val shouldEnableBt = pendingEnableBluetoothAfterPermission
        val shouldBleScan = pendingBleScanAfterPermission
        pendingConnectAfterPermission = false
        pendingEnableBluetoothAfterPermission = false
        pendingBleScanAfterPermission = false

        if (allGranted) {
            refreshPairedDevices(requestIfMissing = false)
            when {
                shouldEnableBt && !BluetoothStateHelper.isBluetoothEnabled(this) -> launchEnableBluetoothPrompt()
                shouldBleScan -> startBleScanInternal()
                shouldConnect -> {
                    bleScanner.stopScan()
                    viewModel.connect()
                }
            }
        } else {
            viewModel.onBluetoothPermissionDenied()
        }
    }

    private val enableBluetoothLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (BluetoothPermissions.hasAllRequiredPermissions(this)) {
            refreshPairedDevices(requestIfMissing = false)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        val carbonBarColor = 0xFF0D1117.toInt()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(carbonBarColor),
            navigationBarStyle = SystemBarStyle.dark(carbonBarColor)
        )

        bleScanner = BleScannerHelper(applicationContext)
        lifecycleScope.launch {
            combine(
                bleScanner.isScanning,
                bleScanner.devices,
                bleScanner.scanError
            ) { scanning, devices, error -> Triple(scanning, devices, error) }
                .collect { (scanning, devices, error) ->
                    viewModel.updateBleScanState(isScanning = scanning, devices = devices, error = error)
                }
        }

        if (BluetoothPermissions.hasAllRequiredPermissions(this)) {
            refreshPairedDevices(requestIfMissing = false)
        }

        viewModel.attemptStartupAutoConnectIfEligible(
            hasConnectPermission = BluetoothPermissions.hasConnectPermission(this),
            isBluetoothEnabled = BluetoothStateHelper.isBluetoothEnabled(this)
        )

        setContent {
            val uiState by viewModel.uiState.collectAsState()
            OpenTorqueTheme {
                OpenTorqueApp(
                    uiState = uiState,
                    appVersionName = appVersionName,
                    onToggleConnection = ::handleToggleConnection,
                    onCancelReconnect = viewModel::cancelReconnect,
                    onAutoConnectOnLaunchChange = viewModel::setAutoConnectOnLaunch,
                    onAutoReconnectChange = viewModel::setAutoReconnect,
                    onAutoRecordCsvChange = viewModel::setAutoRecordCsvOnConnect,
                    onPollingIntervalChange = viewModel::setPollingIntervalMs,
                    onToggleFavoriteDevice = viewModel::toggleFavoriteDevice,
                    onSelectTarget = viewModel::selectTarget,
                    onRefreshDevices = { refreshPairedDevices(requestIfMissing = true) },
                    onRequestPermissions = {
                        requestBluetoothPermissions(connectAfter = false, enableBtAfter = false, bleScanAfter = false)
                    },
                    onEnableBluetooth = ::handleEnableBluetooth,
                    onPairNewAdapter = ::handlePairNewAdapter,
                    onToggleBleScan = ::handleToggleBleScan,
                    onToggleChartPause = viewModel::toggleChartPaused,
                    onSelectPreset = viewModel::setPreset,
                    onToggleGaugeVisibility = viewModel::toggleGaugeVisibility,
                    onNightHudChange = viewModel::setNightHudEnabled,
                    onUpdateVehicleProfile = viewModel::updateVehicleProfile,
                    onUpdateDisplayUnits = viewModel::updateDisplayUnits,
                    onUpdateThresholds = viewModel::updateThresholds,
                    onHapticAlertsChange = viewModel::setHapticAlertsEnabled,
                    onScanDtcs = viewModel::scanDtcs,
                    onClearDtcs = viewModel::clearDtcs,
                    onLoadReadiness = viewModel::loadReadiness,
                    onLoadFreezeFrame = viewModel::loadFreezeFrame,
                    onExportSessionBundle = ::handleExportSessionBundle,
                    onResetMockFaults = viewModel::resetMockFaults,
                    onToggleTripRecording = viewModel::toggleTripRecording,
                    onRefreshSavedTrips = viewModel::refreshSavedTrips,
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
                    onDisconnectAndExit = {
                        bleScanner.stopScan()
                        viewModel.disconnectAndPrepareForExit {
                            finishAndRemoveTask()
                        }
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (BluetoothPermissions.hasAllRequiredPermissions(this)) {
            refreshPairedDevices(requestIfMissing = false)
        }
    }

    override fun onDestroy() {
        if (::bleScanner.isInitialized) {
            bleScanner.stopScan()
        }
        super.onDestroy()
    }

    private fun handleExportSessionBundle() {
        lifecycleScope.launch {
            val uri = viewModel.exportSessionBundleUri() ?: return@launch
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/zip"
                putExtra(Intent.EXTRA_SUBJECT, "OpenTorque Diagnostic Session Bundle")
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(shareIntent, "Export Session Bundle"))
        }
    }

    private fun handleToggleConnection() {
        val state = viewModel.uiState.value
        val needsBluetoothPermission = !state.isConnected &&
            state.selectedTarget !is AdapterTarget.MockEcu &&
            !BluetoothPermissions.hasConnectPermission(this)

        if (needsBluetoothPermission) {
            requestBluetoothPermissions(connectAfter = true, enableBtAfter = false, bleScanAfter = false)
        } else {
            if (!state.isConnected) bleScanner.stopScan()
            viewModel.toggleConnection()
        }
    }

    private fun handleToggleBleScan() {
        if (bleScanner.isScanning.value) {
            bleScanner.stopScan()
            return
        }
        if (!BluetoothPermissions.hasAllRequiredPermissions(this)) {
            requestBluetoothPermissions(connectAfter = false, enableBtAfter = false, bleScanAfter = true)
            return
        }
        startBleScanInternal()
    }

    private fun startBleScanInternal() {
        when (val result = bleScanner.startScan()) {
            BleScanStartResult.Started -> Unit
            BleScanStartResult.PermissionDenied -> viewModel.onBluetoothPermissionDenied()
            BleScanStartResult.BluetoothUnavailable -> refreshPairedDevices(requestIfMissing = false)
            BleScanStartResult.BluetoothDisabled -> {
                refreshPairedDevices(requestIfMissing = false)
                handleEnableBluetooth()
            }
            is BleScanStartResult.Failed -> viewModel.updateBleScanState(isScanning = false, error = result.reason)
        }
    }

    private fun handleEnableBluetooth() {
        if (!BluetoothStateHelper.isBluetoothSupported(this)) {
            refreshPairedDevices(requestIfMissing = false)
            return
        }
        if (!BluetoothPermissions.hasConnectPermission(this)) {
            requestBluetoothPermissions(connectAfter = false, enableBtAfter = true, bleScanAfter = false)
            return
        }
        if (BluetoothStateHelper.isBluetoothEnabled(this)) {
            refreshPairedDevices(requestIfMissing = false)
        } else {
            launchEnableBluetoothPrompt()
        }
    }

    private fun launchEnableBluetoothPrompt() {
        runCatching {
            enableBluetoothLauncher.launch(BluetoothStateHelper.createEnableBluetoothIntent())
        }.onFailure {
            handlePairNewAdapter()
        }
    }

    private fun handlePairNewAdapter() {
        runCatching {
            startActivity(BluetoothStateHelper.createBluetoothSettingsIntent())
        }
    }

    private fun refreshPairedDevices(requestIfMissing: Boolean) {
        if (BluetoothPermissions.hasAllRequiredPermissions(this)) {
            viewModel.updatePairedDevices(getPairedBluetoothDevices(this))
        } else if (requestIfMissing) {
            requestBluetoothPermissions(connectAfter = false, enableBtAfter = false, bleScanAfter = false)
        } else {
            viewModel.onBluetoothPermissionDenied()
        }
    }

    private fun requestBluetoothPermissions(
        connectAfter: Boolean,
        enableBtAfter: Boolean,
        bleScanAfter: Boolean
    ) {
        val permissions = BluetoothPermissions.requiredPermissions
        if (permissions.isEmpty() || BluetoothPermissions.hasAllRequiredPermissions(this)) {
            refreshPairedDevices(requestIfMissing = false)
            when {
                enableBtAfter && !BluetoothStateHelper.isBluetoothEnabled(this) -> launchEnableBluetoothPrompt()
                bleScanAfter -> startBleScanInternal()
                connectAfter -> {
                    bleScanner.stopScan()
                    viewModel.connect()
                }
            }
            return
        }
        pendingConnectAfterPermission = connectAfter
        pendingEnableBluetoothAfterPermission = enableBtAfter
        pendingBleScanAfterPermission = bleScanAfter
        bluetoothPermissionLauncher.launch(permissions)
    }
}

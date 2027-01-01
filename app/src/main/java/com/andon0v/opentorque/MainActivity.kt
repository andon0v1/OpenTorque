package com.andon0v.opentorque

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import com.andon0v.opentorque.service.TelemetryForegroundService
import com.andon0v.opentorque.service.TelemetrySessionCoordinator
import com.andon0v.opentorque.transport.BleScanStartResult
import com.andon0v.opentorque.transport.BleScannerHelper
import com.andon0v.opentorque.transport.BluetoothPermissions
import com.andon0v.opentorque.transport.BluetoothStateHelper
import com.andon0v.opentorque.transport.UsbSerialDeviceInfo
import com.andon0v.opentorque.transport.UsbSerialHelper
import com.andon0v.opentorque.transport.getPairedBluetoothDevices
import com.andon0v.opentorque.ui.AdapterTarget
import com.andon0v.opentorque.ui.OpenTorqueApp
import com.andon0v.opentorque.ui.ScannerViewModel
import com.andon0v.opentorque.ui.theme.OpenTorqueTheme
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private var pendingConnectAfterPermission = false
    private var pendingEnableBluetoothAfterPermission = false
    private var pendingBleScanAfterPermission = false

    private lateinit var bleScanner: BleScannerHelper

    private val appVersionName: String by lazy {
        runCatching {
            packageManager.getPackageInfo(packageName, 0).versionName
        }.getOrNull() ?: "0.9.0"
    }

    private val viewModel: ScannerViewModel by viewModels {
        val coordinator = TelemetrySessionCoordinator.getInstance(applicationContext)
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return ScannerViewModel(coordinator = coordinator) as T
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

    // Non-blocking Android 13+ notification permission launcher for the live foreground service banner.
    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        // No-op: if denied, telemetry & CSV recording continue uninterrupted without a visible banner.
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

        TelemetryForegroundService.ensureNotificationChannel(applicationContext)
        requestNotificationsNonBlockingIfNeeded()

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
        refreshUsbDevices()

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
                        if (!viewModel.uiState.value.isConnected) {
                            bleScanner.stopScan()
                            viewModel.connect()
                        }
                    },
                    onRefreshUsbDevices = ::refreshUsbDevices,
                    onSelectUsbBaudRate = viewModel::setUsbBaudRateOption,
                    onConnectUsbDevice = ::handleConnectUsbDevice,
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
                    onExportSessionBundle = ::handleExportSessionBundle,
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
                    onDisconnectAndExit = {
                        bleScanner.stopScan()
                        TelemetryForegroundService.stop(applicationContext)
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
        refreshUsbDevices()
    }

    override fun onDestroy() {
        if (::bleScanner.isInitialized) {
            bleScanner.stopScan()
        }
        super.onDestroy()
    }

    private fun requestNotificationsNonBlockingIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !TelemetryForegroundService.hasPostNotificationsPermission(this)
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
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
            startActivity(
                Intent.createChooser(shareIntent, getString(R.string.share_session_bundle_chooser))
            )
        }
    }

    private fun refreshUsbDevices() {
        val supported = UsbSerialHelper.isUsbHostSupported(this)
        val devices = if (supported) UsbSerialHelper.discoverDevices(this) else emptyList()
        viewModel.updateUsbDevices(devices = devices, isSupported = supported)
    }

    private fun handleConnectUsbDevice(info: UsbSerialDeviceInfo) {
        viewModel.selectTarget(AdapterTarget.UsbSerial(info))
        if (UsbSerialHelper.hasPermission(this, info)) {
            bleScanner.stopScan()
            viewModel.connect()
        } else {
            UsbSerialHelper.requestPermission(this, info) { granted ->
                runOnUiThread {
                    refreshUsbDevices()
                    if (granted) {
                        bleScanner.stopScan()
                        viewModel.connect()
                    } else {
                        viewModel.onUsbPermissionDenied(info.displayName)
                    }
                }
            }
        }
    }

    private fun handleToggleConnection() {
        val state = viewModel.uiState.value
        if (state.isConnected || state.isBusyConnecting) {
            viewModel.toggleConnection()
            return
        }

        when (val target = state.selectedTarget) {
            is AdapterTarget.UsbSerial -> {
                if (UsbSerialHelper.hasPermission(this, target.info)) {
                    bleScanner.stopScan()
                    viewModel.toggleConnection()
                } else {
                    UsbSerialHelper.requestPermission(this, target.info) { granted ->
                        runOnUiThread {
                            refreshUsbDevices()
                            if (granted) {
                                bleScanner.stopScan()
                                viewModel.connect()
                            } else {
                                viewModel.onUsbPermissionDenied(target.info.displayName)
                            }
                        }
                    }
                }
            }

            is AdapterTarget.BluetoothDevice, is AdapterTarget.BleDevice -> {
                if (!BluetoothPermissions.hasConnectPermission(this)) {
                    requestBluetoothPermissions(connectAfter = true, enableBtAfter = false, bleScanAfter = false)
                } else {
                    bleScanner.stopScan()
                    viewModel.toggleConnection()
                }
            }

            AdapterTarget.MockEcu, is AdapterTarget.WifiTcp -> {
                bleScanner.stopScan()
                viewModel.toggleConnection()
            }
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

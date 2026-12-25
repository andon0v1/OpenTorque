package com.andon0v.opentorque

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
import com.andon0v.opentorque.logging.TripCsvLogger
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

class MainActivity : ComponentActivity() {

    private var pendingConnectAfterPermission = false
    private var pendingEnableBluetoothAfterPermission = false

    private val appVersionName: String by lazy {
        runCatching {
            packageManager.getPackageInfo(packageName, 0).versionName
        }.getOrNull() ?: "1.0"
    }

    private val viewModel: ScannerViewModel by viewModels {
        val appContext = applicationContext
        val prefs = AppPreferences(appContext)
        val tripLogger = TripCsvLogger(appContext)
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
                        }
                    },
                    appPreferences = prefs,
                    tripCsvLogger = tripLogger,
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
        pendingConnectAfterPermission = false
        pendingEnableBluetoothAfterPermission = false

        if (allGranted) {
            refreshPairedDevices(requestIfMissing = false)
            if (shouldEnableBt && !BluetoothStateHelper.isBluetoothEnabled(this)) {
                launchEnableBluetoothPrompt()
            } else if (shouldConnect) {
                viewModel.connect()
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

        if (BluetoothPermissions.hasAllRequiredPermissions(this)) {
            refreshPairedDevices(requestIfMissing = false)
        }

        setContent {
            val uiState by viewModel.uiState.collectAsState()
            OpenTorqueTheme {
                OpenTorqueApp(
                    uiState = uiState,
                    appVersionName = appVersionName,
                    onToggleConnection = ::handleToggleConnection,
                    onSelectTarget = viewModel::selectTarget,
                    onRefreshDevices = { refreshPairedDevices(requestIfMissing = true) },
                    onRequestPermissions = {
                        requestBluetoothPermissions(connectAfter = false, enableBtAfter = false)
                    },
                    onEnableBluetooth = ::handleEnableBluetooth,
                    onPairNewAdapter = ::handlePairNewAdapter,
                    onScanDtcs = viewModel::scanDtcs,
                    onClearDtcs = viewModel::clearDtcs,
                    onLoadFreezeFrame = viewModel::loadFreezeFrame,
                    onResetMockFaults = viewModel::resetMockFaults,
                    onToggleTripRecording = viewModel::toggleTripRecording,
                    onRefreshSavedTrips = viewModel::refreshSavedTrips,
                    onDeleteTrip = viewModel::deleteTrip,
                    onGetTripShareUri = viewModel::getTripShareUri,
                    onAcceptDisclaimer = viewModel::acceptDisclaimer,
                    onKeepScreenAwakeChange = viewModel::setKeepScreenAwake,
                    onUnitSystemChange = viewModel::setUnitSystem,
                    onExportRawLogs = viewModel::exportRawLogsText,
                    onClearRawLogs = viewModel::clearRawLogs
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Auto-refresh paired adapters when returning from Bluetooth settings or enable dialog.
        if (BluetoothPermissions.hasAllRequiredPermissions(this)) {
            refreshPairedDevices(requestIfMissing = false)
        }
    }

    private fun handleToggleConnection() {
        val state = viewModel.uiState.value
        val needsBluetoothPermission = !state.isConnected &&
            state.selectedTarget is AdapterTarget.BluetoothDevice &&
            !BluetoothPermissions.hasConnectPermission(this)

        if (needsBluetoothPermission) {
            requestBluetoothPermissions(connectAfter = true, enableBtAfter = false)
        } else {
            viewModel.toggleConnection()
        }
    }

    private fun handleEnableBluetooth() {
        if (!BluetoothStateHelper.isBluetoothSupported(this)) {
            refreshPairedDevices(requestIfMissing = false)
            return
        }
        if (!BluetoothPermissions.hasConnectPermission(this)) {
            requestBluetoothPermissions(connectAfter = false, enableBtAfter = true)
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
            requestBluetoothPermissions(connectAfter = false, enableBtAfter = false)
        } else {
            viewModel.onBluetoothPermissionDenied()
        }
    }

    private fun requestBluetoothPermissions(
        connectAfter: Boolean,
        enableBtAfter: Boolean
    ) {
        val permissions = BluetoothPermissions.requiredPermissions
        if (permissions.isEmpty() || BluetoothPermissions.hasAllRequiredPermissions(this)) {
            refreshPairedDevices(requestIfMissing = false)
            if (enableBtAfter && !BluetoothStateHelper.isBluetoothEnabled(this)) {
                launchEnableBluetoothPrompt()
            } else if (connectAfter) {
                viewModel.connect()
            }
            return
        }
        pendingConnectAfterPermission = connectAfter
        pendingEnableBluetoothAfterPermission = enableBtAfter
        bluetoothPermissionLauncher.launch(permissions)
    }
}

package com.andon0v.opentorque.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import com.andon0v.opentorque.logging.SessionBundleExporter
import com.andon0v.opentorque.logging.SessionBundlePayload
import com.andon0v.opentorque.logging.TripCsvLogger
import com.andon0v.opentorque.logging.TripFileInfo
import com.andon0v.opentorque.logging.TripSample
import com.andon0v.opentorque.obd.AlertLevel
import com.andon0v.opentorque.obd.CustomPidDefinition
import com.andon0v.opentorque.obd.CustomPidJsonCodec
import com.andon0v.opentorque.obd.DtcCode
import com.andon0v.opentorque.obd.DtcStatus
import com.andon0v.opentorque.obd.ElmLogBuffer
import com.andon0v.opentorque.obd.ElmLogDirection
import com.andon0v.opentorque.obd.ElmLogEntry
import com.andon0v.opentorque.obd.ElmProtocol
import com.andon0v.opentorque.obd.FreezeFrameSnapshot
import com.andon0v.opentorque.obd.PidDecoder
import com.andon0v.opentorque.obd.ReadinessStatus
import com.andon0v.opentorque.obd.ReconnectBackoff
import com.andon0v.opentorque.obd.TelemetryThresholds
import com.andon0v.opentorque.obd.ThresholdEvaluator
import com.andon0v.opentorque.transport.BleDeviceInfo
import com.andon0v.opentorque.transport.BluetoothDeviceInfo
import com.andon0v.opentorque.transport.MockEcuTransport
import com.andon0v.opentorque.transport.ObdTransport
import com.andon0v.opentorque.transport.PairedDevicesResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.milliseconds

enum class ConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    ERROR
}

sealed interface AdapterTarget {
    data object MockEcu : AdapterTarget
    data class BluetoothDevice(val info: BluetoothDeviceInfo) : AdapterTarget
    data class BleDevice(val info: BleDeviceInfo) : AdapterTarget
}

enum class BluetoothListState {
    NOT_LOADED,
    LOADED,
    PERMISSION_DENIED,
    BLUETOOTH_DISABLED,
    BLUETOOTH_UNAVAILABLE
}

data class MetricRange(
    val min: Double? = null,
    val max: Double? = null
) {
    fun record(value: Double?): MetricRange {
        if (value == null) return this
        val newMin = if (min == null || value < min) value else min
        val newMax = if (max == null || value > max) value else max
        return MetricRange(newMin, newMax)
    }
}

data class TelemetryPeaks(
    val rpm: MetricRange = MetricRange(),
    val speedKmh: MetricRange = MetricRange(),
    val coolantTempC: MetricRange = MetricRange(),
    val voltageV: MetricRange = MetricRange(),
    val engineLoadPct: MetricRange = MetricRange(),
    val throttlePct: MetricRange = MetricRange(),
    val intakeTempC: MetricRange = MetricRange(),
    val stftBank1Pct: MetricRange = MetricRange(),
    val ltftBank1Pct: MetricRange = MetricRange(),
    val mafGs: MetricRange = MetricRange()
)

data class ScannerUiState(
    val connectionState: ConnectionState = ConnectionState.DISCONNECTED,
    val selectedTarget: AdapterTarget = AdapterTarget.MockEcu,
    val savedAdapter: SavedAdapterConfig? = null,
    val autoReconnectEnabled: Boolean = true,
    val isReconnecting: Boolean = false,
    val reconnectAttempt: Int = 0,
    val reconnectMaxAttempts: Int = ReconnectBackoff.DEFAULT_MAX_RETRIES,
    val reconnectDelayMs: Long = 0L,
    val statusMessage: String = "Mock ECU ready",
    val connectionError: String? = null,
    val adapterInfo: String? = null,
    val supportedPids: Set<Int> = emptySet(),
    // Live telemetry
    val voltageV: Double? = null,
    val rpm: Double? = null,
    val speedKmh: Int? = null,
    val coolantTempC: Int? = null,
    val intakeTempC: Int? = null,
    val engineLoadPct: Double? = null,
    val throttlePct: Double? = null,
    val stftBank1Pct: Double? = null,
    val ltftBank1Pct: Double? = null,
    val mafGs: Double? = null,
    val peaks: TelemetryPeaks = TelemetryPeaks(),
    // Threshold warnings & haptics
    val thresholds: TelemetryThresholds = TelemetryThresholds(),
    val hapticAlertsEnabled: Boolean = true,
    val alertPulseToken: Long = 0L,
    // Scrolling chart history
    val chartHistory: TelemetryChartHistory = TelemetryChartHistory(),
    val isChartPaused: Boolean = false,
    // Cockpit presets, visibility & HUD
    val activePreset: CockpitPreset = CockpitPreset.DIAGNOSTICS,
    val hiddenGauges: Set<GaugeId> = emptySet(),
    val isNightHudEnabled: Boolean = false,
    // Custom PIDs
    val customPids: List<CustomPidDefinition> = emptyList(),
    // DTCs, Readiness & Freeze Frame
    val dtcs: List<DtcCode> = emptyList(),
    val hasScannedDtcs: Boolean = false,
    val isScanningDtcs: Boolean = false,
    val isClearingDtcs: Boolean = false,
    val dtcFeedbackMessage: String? = null,
    val readinessStatus: ReadinessStatus? = null,
    val isLoadingReadiness: Boolean = false,
    val readinessMessage: String? = null,
    val freezeFrame: FreezeFrameSnapshot? = null,
    val isLoadingFreezeFrame: Boolean = false,
    val freezeFrameMessage: String? = null,
    // Trip CSV logging
    val isRecordingTrip: Boolean = false,
    val tripElapsedMs: Long = 0L,
    val tripSampleCount: Int = 0,
    val savedTrips: List<TripFileInfo> = emptyList(),
    val tripStatusMessage: String? = null,
    // Bluetooth Classic & BLE
    val pairedDevices: List<BluetoothDeviceInfo> = emptyList(),
    val bluetoothState: BluetoothListState = BluetoothListState.NOT_LOADED,
    val bleDevices: List<BleDeviceInfo> = emptyList(),
    val isBleScanning: Boolean = false,
    val bleScanError: String? = null,
    // Preferences & raw console
    val mockHasFaults: Boolean = true,
    val hasAcceptedDisclaimer: Boolean = true,
    val keepScreenAwake: Boolean = true,
    val unitSystem: UnitSystem = UnitSystem.METRIC,
    val rawLogs: List<ElmLogEntry> = emptyList()
) {
    val isConnected: Boolean
        get() = connectionState == ConnectionState.CONNECTED

    val isBusyConnecting: Boolean
        get() = connectionState == ConnectionState.CONNECTING

    val isMockTransport: Boolean
        get() = selectedTarget is AdapterTarget.MockEcu

    val activeTargetName: String
        get() = when (val target = selectedTarget) {
            AdapterTarget.MockEcu -> "Mock ECU"
            is AdapterTarget.BluetoothDevice -> target.info.name
            is AdapterTarget.BleDevice -> target.info.name
        }

    val activeTargetAddress: String?
        get() = when (val target = selectedTarget) {
            AdapterTarget.MockEcu -> null
            is AdapterTarget.BluetoothDevice -> target.info.address
            is AdapterTarget.BleDevice -> target.info.address
        }

    val shouldKeepScreenOn: Boolean
        get() = (keepScreenAwake && isConnected) || isNightHudEnabled

    fun isPidSupported(pid: Int): Boolean = supportedPids.isEmpty() || supportedPids.contains(pid)

    fun isGaugeVisible(id: GaugeId): Boolean = id !in hiddenGauges
}

class ScannerViewModel(
    private val mockTransport: MockEcuTransport = MockEcuTransport(),
    private val transportFactory: (AdapterTarget, (ElmLogDirection, String) -> Unit) -> ObdTransport =
        { target, _ ->
            when (target) {
                AdapterTarget.MockEcu -> mockTransport
                is AdapterTarget.BluetoothDevice -> throw IllegalStateException(
                    "Bluetooth Classic transport factory not configured for ${target.info.name}."
                )
                is AdapterTarget.BleDevice -> throw IllegalStateException(
                    "BLE transport factory not configured for ${target.info.name}."
                )
            }
        },
    private val appPreferences: AppPreferences? = null,
    private val tripCsvLogger: TripCsvLogger? = null,
    private val sessionBundleExporter: SessionBundleExporter? = null,
    private val backoff: ReconnectBackoff = ReconnectBackoff(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val appVersionName: String = "1.0"
) : ViewModel() {

    private val vmScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var pollingJob: Job? = null
    private var reconnectJob: Job? = null
    private var userInitiatedDisconnect = false

    private val logBuffer = ElmLogBuffer(maxEntries = ElmLogBuffer.DEFAULT_MAX_ENTRIES)
    private val logCallback: (ElmLogDirection, String) -> Unit = { direction, message ->
        appendLog(direction, message)
    }

    private val rpmBuffer = TelemetryRingBuffer()
    private val speedBuffer = TelemetryRingBuffer()
    private val coolantBuffer = TelemetryRingBuffer()
    private val throttleBuffer = TelemetryRingBuffer()
    private val voltageBuffer = TelemetryRingBuffer()
    private val loadBuffer = TelemetryRingBuffer()

    // Previous alert states to pulse haptics only on upward transitions.
    private var lastCoolantAlert = AlertLevel.NORMAL
    private var lastVoltageAlert = AlertLevel.NORMAL
    private var lastLoadAlert = AlertLevel.NORMAL
    private var lastStftAlert = AlertLevel.NORMAL
    private var lastLtftAlert = AlertLevel.NORMAL

    private var activeTransport: ObdTransport = mockTransport
    private var activeProtocol: ElmProtocol = ElmProtocol(activeTransport, onLog = logCallback)

    private val _uiState: MutableStateFlow<ScannerUiState>

    init {
        val restoredTarget = restoreTargetFromPrefs(appPreferences?.savedAdapter)
        val initialCustomPids = appPreferences?.customPidsJson
            ?.let { CustomPidJsonCodec.import(it).getOrNull() }
            .orEmpty()

        _uiState = MutableStateFlow(
            ScannerUiState(
                selectedTarget = restoredTarget,
                savedAdapter = appPreferences?.savedAdapter,
                autoReconnectEnabled = appPreferences?.autoReconnect ?: true,
                reconnectMaxAttempts = backoff.maxRetries,
                thresholds = appPreferences?.thresholds ?: TelemetryThresholds(),
                hapticAlertsEnabled = appPreferences?.hapticAlertsEnabled ?: true,
                activePreset = appPreferences?.activePreset ?: CockpitPreset.DIAGNOSTICS,
                hiddenGauges = appPreferences?.hiddenGauges ?: emptySet(),
                customPids = initialCustomPids,
                mockHasFaults = mockTransport.hasStoredFaults,
                hasAcceptedDisclaimer = appPreferences?.hasAcceptedDisclaimer ?: true,
                keepScreenAwake = appPreferences?.keepScreenAwake ?: true,
                unitSystem = appPreferences?.unitSystem ?: UnitSystem.METRIC,
                savedTrips = tripCsvLogger?.listTrips().orEmpty()
            )
        )
    }

    val uiState: StateFlow<ScannerUiState> = _uiState.asStateFlow()

    private fun restoreTargetFromPrefs(saved: SavedAdapterConfig?): AdapterTarget {
        if (saved == null) return AdapterTarget.MockEcu
        return when (saved.type) {
            "SPP" -> saved.address?.let {
                AdapterTarget.BluetoothDevice(BluetoothDeviceInfo(name = saved.name, address = it))
            } ?: AdapterTarget.MockEcu

            "BLE" -> saved.address?.let {
                AdapterTarget.BleDevice(BleDeviceInfo(name = saved.name, address = it, rssi = 0))
            } ?: AdapterTarget.MockEcu

            else -> AdapterTarget.MockEcu
        }
    }

    private fun persistTarget(target: AdapterTarget, adapterBanner: String?) {
        val saved = when (target) {
            AdapterTarget.MockEcu -> SavedAdapterConfig(type = "MOCK", name = "Mock ECU", address = null)
            is AdapterTarget.BluetoothDevice -> SavedAdapterConfig(
                type = "SPP",
                name = target.info.name,
                address = target.info.address,
                profileHint = "SPP"
            )
            is AdapterTarget.BleDevice -> SavedAdapterConfig(
                type = "BLE",
                name = target.info.name,
                address = target.info.address,
                profileHint = adapterBanner
            )
        }
        appPreferences?.savedAdapter = saved
        _uiState.update { it.copy(savedAdapter = saved) }
    }

    // --- Preferences, Presets, Thresholds & HUD ---

    fun acceptDisclaimer() {
        appPreferences?.hasAcceptedDisclaimer = true
        _uiState.update { it.copy(hasAcceptedDisclaimer = true) }
    }

    fun setKeepScreenAwake(enabled: Boolean) {
        appPreferences?.keepScreenAwake = enabled
        _uiState.update { it.copy(keepScreenAwake = enabled) }
    }

    fun setAutoReconnect(enabled: Boolean) {
        appPreferences?.autoReconnect = enabled
        if (!enabled) cancelReconnect()
        _uiState.update { it.copy(autoReconnectEnabled = enabled) }
    }

    fun setHapticAlertsEnabled(enabled: Boolean) {
        appPreferences?.hapticAlertsEnabled = enabled
        _uiState.update { it.copy(hapticAlertsEnabled = enabled) }
    }

    fun updateThresholds(thresholds: TelemetryThresholds) {
        appPreferences?.thresholds = thresholds
        _uiState.update { it.copy(thresholds = thresholds) }
    }

    fun setUnitSystem(unitSystem: UnitSystem) {
        appPreferences?.unitSystem = unitSystem
        _uiState.update { it.copy(unitSystem = unitSystem) }
    }

    fun setPreset(preset: CockpitPreset) {
        appPreferences?.activePreset = preset
        appPreferences?.hiddenGauges = preset.hiddenGauges
        _uiState.update {
            it.copy(
                activePreset = preset,
                hiddenGauges = preset.hiddenGauges
            )
        }
    }

    fun toggleGaugeVisibility(gaugeId: GaugeId) {
        val current = _uiState.value.hiddenGauges
        val updated = if (gaugeId in current) current - gaugeId else current + gaugeId
        appPreferences?.hiddenGauges = updated
        _uiState.update { it.copy(hiddenGauges = updated) }
    }

    fun setNightHudEnabled(enabled: Boolean) {
        _uiState.update { it.copy(isNightHudEnabled = enabled) }
    }

    fun toggleChartPaused() {
        _uiState.update { it.copy(isChartPaused = !it.isChartPaused) }
    }

    // --- Custom PIDs JSON ---

    fun exportCustomPidsJson(): String {
        return CustomPidJsonCodec.export(_uiState.value.customPids)
    }

    fun importCustomPidsJson(json: String): Result<Int> {
        return CustomPidJsonCodec.import(json).map { defs ->
            val normalized = CustomPidJsonCodec.export(defs)
            appPreferences?.customPidsJson = normalized
            _uiState.update { it.copy(customPids = defs) }
            defs.size
        }
    }

    // --- Session Bundle Export ---

    suspend fun exportSessionBundleUri(): Uri? {
        val exporter = sessionBundleExporter ?: return null
        val state = _uiState.value
        val latestTrip = tripCsvLogger?.listTrips()?.firstOrNull()?.file
        return withContext(ioDispatcher) {
            runCatching {
                exporter.createBundle(
                    SessionBundlePayload(
                        appVersion = appVersionName,
                        targetLabel = state.activeTargetName,
                        targetAddress = state.activeTargetAddress,
                        adapterInfo = state.adapterInfo,
                        supportedPids = state.supportedPids,
                        unitSystemLabel = state.unitSystem.label,
                        rawConsoleLog = exportRawLogsText(),
                        dtcs = state.dtcs,
                        readiness = state.readinessStatus,
                        freezeFrame = state.freezeFrame,
                        latestTripFile = latestTrip
                    )
                )
            }.getOrNull()
        }
    }

    // --- Raw Console Logging ---

    fun clearRawLogs() {
        val cleared = logBuffer.clear()
        _uiState.update { it.copy(rawLogs = cleared) }
    }

    fun exportRawLogsText(): String {
        val state = _uiState.value
        val header = buildString {
            appendLine("OpenTorque v$appVersionName — ELM327 Raw Console Log")
            appendLine("Target: ${state.activeTargetName}")
            appendLine("Adapter: ${state.adapterInfo ?: "Unknown"}")
            appendLine("Supported PIDs: ${state.supportedPids.size}")
            append("Units: ${state.unitSystem.label}")
        }
        return logBuffer.formatExport(header = header)
    }

    private fun appendLog(direction: ElmLogDirection, message: String) {
        val snapshot = logBuffer.append(direction, message)
        _uiState.update { it.copy(rawLogs = snapshot) }
    }

    private fun clearChartBuffers(): TelemetryChartHistory {
        rpmBuffer.clear()
        speedBuffer.clear()
        coolantBuffer.clear()
        throttleBuffer.clear()
        voltageBuffer.clear()
        loadBuffer.clear()
        return TelemetryChartHistory()
    }

    private fun resetAlertStates() {
        lastCoolantAlert = AlertLevel.NORMAL
        lastVoltageAlert = AlertLevel.NORMAL
        lastLoadAlert = AlertLevel.NORMAL
        lastStftAlert = AlertLevel.NORMAL
        lastLtftAlert = AlertLevel.NORMAL
    }

    // --- BLE Scan State ---

    fun updateBleScanState(
        isScanning: Boolean = _uiState.value.isBleScanning,
        devices: List<BleDeviceInfo> = _uiState.value.bleDevices,
        error: String? = _uiState.value.bleScanError
    ) {
        _uiState.update {
            it.copy(
                isBleScanning = isScanning,
                bleDevices = devices,
                bleScanError = error
            )
        }
    }

    // --- Trip CSV Recording ---

    fun toggleTripRecording() {
        val logger = tripCsvLogger ?: return
        if (logger.isRecording) {
            stopTripRecording()
        } else {
            if (!_uiState.value.isConnected) {
                _uiState.update {
                    it.copy(tripStatusMessage = "Connect to an ECU before recording a trip.")
                }
                return
            }
            vmScope.launch {
                val info = withContext(ioDispatcher) { logger.startTrip() }
                appendLog(ElmLogDirection.INFO, "Started CSV trip log: ${info.fileName}")
                _uiState.update {
                    it.copy(
                        isRecordingTrip = true,
                        tripElapsedMs = 0L,
                        tripSampleCount = 0,
                        tripStatusMessage = "Recording ${info.fileName}",
                        savedTrips = withContext(ioDispatcher) { logger.listTrips() }
                    )
                }
            }
        }
    }

    private fun stopTripRecording() {
        val logger = tripCsvLogger ?: return
        if (!logger.isRecording) return
        vmScope.launch {
            val saved = withContext(ioDispatcher) {
                logger.stopTrip() to logger.listTrips()
            }
            val finishedFile = saved.first
            if (finishedFile != null) {
                appendLog(ElmLogDirection.INFO, "Saved CSV trip log: ${finishedFile.fileName}")
            }
            _uiState.update {
                it.copy(
                    isRecordingTrip = false,
                    tripElapsedMs = 0L,
                    tripSampleCount = 0,
                    savedTrips = saved.second,
                    tripStatusMessage = finishedFile?.let { f -> "Saved ${f.fileName}" }
                )
            }
        }
    }

    fun refreshSavedTrips() {
        val logger = tripCsvLogger ?: return
        vmScope.launch {
            val list = withContext(ioDispatcher) { logger.listTrips() }
            _uiState.update { it.copy(savedTrips = list) }
        }
    }

    fun deleteTrip(trip: TripFileInfo) {
        val logger = tripCsvLogger ?: return
        vmScope.launch {
            val updated = withContext(ioDispatcher) {
                logger.deleteTrip(trip.file)
                logger.listTrips()
            }
            _uiState.update {
                it.copy(
                    savedTrips = updated,
                    tripStatusMessage = "Deleted ${trip.fileName}"
                )
            }
        }
    }

    fun getTripShareUri(trip: TripFileInfo): Uri? {
        return runCatching { tripCsvLogger?.getShareUri(trip.file) }.getOrNull()
    }

    // --- Target & Permissions ---

    fun selectTarget(target: AdapterTarget) {
        if (_uiState.value.selectedTarget == target) return

        cancelReconnect()
        val wasActive = _uiState.value.isConnected || _uiState.value.isBusyConnecting
        if (wasActive) {
            disconnect()
        }

        val label = when (target) {
            AdapterTarget.MockEcu -> "Mock ECU"
            is AdapterTarget.BluetoothDevice -> "SPP: ${target.info.name} (${target.info.address})"
            is AdapterTarget.BleDevice -> "BLE: ${target.info.name} (${target.info.address})"
        }
        appendLog(ElmLogDirection.INFO, "Selected target: $label")

        _uiState.update {
            it.copy(
                selectedTarget = target,
                connectionState = ConnectionState.DISCONNECTED,
                connectionError = null,
                adapterInfo = null,
                supportedPids = emptySet(),
                voltageV = null,
                rpm = null,
                speedKmh = null,
                coolantTempC = null,
                intakeTempC = null,
                engineLoadPct = null,
                throttlePct = null,
                stftBank1Pct = null,
                ltftBank1Pct = null,
                mafGs = null,
                peaks = TelemetryPeaks(),
                chartHistory = clearChartBuffers(),
                dtcs = emptyList(),
                hasScannedDtcs = false,
                dtcFeedbackMessage = null,
                readinessStatus = null,
                readinessMessage = null,
                freezeFrame = null,
                freezeFrameMessage = null,
                statusMessage = when (target) {
                    AdapterTarget.MockEcu -> "Mock ECU ready"
                    is AdapterTarget.BluetoothDevice -> "${target.info.name} selected"
                    is AdapterTarget.BleDevice -> "${target.info.name} (BLE) selected"
                },
                mockHasFaults = mockTransport.hasStoredFaults
            )
        }
    }

    fun updatePairedDevices(result: PairedDevicesResult) {
        _uiState.update { state ->
            when (result) {
                is PairedDevicesResult.Success -> state.copy(
                    pairedDevices = result.devices,
                    bluetoothState = BluetoothListState.LOADED
                )

                PairedDevicesResult.PermissionDenied -> {
                    cancelReconnect()
                    state.copy(
                        pairedDevices = emptyList(),
                        bluetoothState = BluetoothListState.PERMISSION_DENIED
                    )
                }

                PairedDevicesResult.BluetoothDisabled -> {
                    cancelReconnect()
                    state.copy(
                        pairedDevices = emptyList(),
                        bluetoothState = BluetoothListState.BLUETOOTH_DISABLED
                    )
                }

                PairedDevicesResult.BluetoothUnavailable -> {
                    cancelReconnect()
                    state.copy(
                        pairedDevices = emptyList(),
                        bluetoothState = BluetoothListState.BLUETOOTH_UNAVAILABLE
                    )
                }
            }
        }
    }

    fun onBluetoothPermissionDenied() {
        cancelReconnect()
        appendLog(ElmLogDirection.ERROR, "Bluetooth permissions denied by user")
        _uiState.update {
            it.copy(
                bluetoothState = BluetoothListState.PERMISSION_DENIED,
                isBleScanning = false,
                connectionError = if (it.selectedTarget !is AdapterTarget.MockEcu) {
                    "Bluetooth permissions are required to connect to an ELM327 adapter."
                } else {
                    it.connectionError
                }
            )
        }
    }

    // --- Connection Lifecycle & Auto-Reconnect ---

    fun toggleConnection() {
        when (_uiState.value.connectionState) {
            ConnectionState.CONNECTED -> disconnect()
            ConnectionState.CONNECTING -> cancelReconnect()
            ConnectionState.DISCONNECTED, ConnectionState.ERROR -> connect()
        }
    }

    fun cancelReconnect() {
        reconnectJob?.cancel()
        reconnectJob = null
        _uiState.update {
            if (it.isReconnecting) {
                it.copy(
                    isReconnecting = false,
                    reconnectAttempt = 0,
                    reconnectDelayMs = 0L
                )
            } else {
                it
            }
        }
    }

    fun connect(isReconnectAttempt: Boolean = false) {
        if (!isReconnectAttempt) {
            cancelReconnect()
            userInitiatedDisconnect = false
        }

        if (_uiState.value.connectionState == ConnectionState.CONNECTING ||
            _uiState.value.connectionState == ConnectionState.CONNECTED
        ) {
            return
        }

        val target = _uiState.value.selectedTarget
        _uiState.update {
            it.copy(
                connectionState = ConnectionState.CONNECTING,
                statusMessage = if (isReconnectAttempt) "Reconnecting…" else "Initializing ELM327…",
                connectionError = if (isReconnectAttempt) it.connectionError else null,
                dtcFeedbackMessage = if (isReconnectAttempt) it.dtcFeedbackMessage else null,
                peaks = if (isReconnectAttempt) it.peaks else TelemetryPeaks(),
                chartHistory = if (isReconnectAttempt) it.chartHistory else clearChartBuffers()
            )
        }
        appendLog(ElmLogDirection.INFO, "Connecting to ${_uiState.value.activeTargetName}…")

        vmScope.launch {
            val transport = try {
                transportFactory(target, logCallback)
            } catch (e: Exception) {
                val message = e.message ?: "Unable to initialize transport."
                appendLog(ElmLogDirection.ERROR, message)
                _uiState.update {
                    it.copy(
                        connectionState = ConnectionState.ERROR,
                        isReconnecting = false,
                        statusMessage = "Connection failed",
                        connectionError = message
                    )
                }
                return@launch
            }

            val protocol = ElmProtocol(transport, onLog = logCallback)
            activeTransport = transport
            activeProtocol = protocol

            try {
                val (adapterBanner, discoveredPids, initialVoltage) = withContext(ioDispatcher) {
                    transport.connect()
                    val banner = if (transport.initializesOnConnect) {
                        transport.adapterInfo ?: "ELM327"
                    } else {
                        val initResponses = protocol.initialize()
                        initResponses.firstOrNull()?.ifBlank { "ELM327" } ?: "ELM327"
                    }
                    val pids = protocol.readSupportedPids()
                    val voltage = protocol.readBatteryVoltage()
                    Triple(banner, pids, voltage)
                }

                persistTarget(target, adapterBanner)
                resetAlertStates()
                reconnectJob?.cancel()
                reconnectJob = null

                appendLog(
                    ElmLogDirection.INFO,
                    "Connected ($adapterBanner) • ${discoveredPids.size} Mode 01 PIDs discovered"
                )
                val initialHistory = if (initialVoltage != null) {
                    TelemetryChartHistory(voltageV = voltageBuffer.push(initialVoltage.toFloat()))
                } else {
                    _uiState.value.chartHistory
                }
                _uiState.update {
                    it.copy(
                        connectionState = ConnectionState.CONNECTED,
                        isReconnecting = false,
                        reconnectAttempt = 0,
                        reconnectDelayMs = 0L,
                        statusMessage = it.activeTargetName,
                        connectionError = null,
                        adapterInfo = adapterBanner,
                        supportedPids = discoveredPids,
                        voltageV = initialVoltage,
                        peaks = it.peaks.copy(voltageV = it.peaks.voltageV.record(initialVoltage)),
                        chartHistory = initialHistory,
                        mockHasFaults = mockTransport.hasStoredFaults
                    )
                }
                startPolling(discoveredPids)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                try {
                    withContext(ioDispatcher) { transport.disconnect() }
                } catch (_: Exception) {
                }
                val message = e.message ?: "Connection failed"
                appendLog(ElmLogDirection.ERROR, message)
                _uiState.update {
                    it.copy(
                        connectionState = ConnectionState.ERROR,
                        statusMessage = "Error",
                        connectionError = message,
                        adapterInfo = null,
                        supportedPids = emptySet(),
                        voltageV = null,
                        rpm = null,
                        speedKmh = null,
                        coolantTempC = null,
                        intakeTempC = null,
                        engineLoadPct = null,
                        throttlePct = null,
                        stftBank1Pct = null,
                        ltftBank1Pct = null,
                        mafGs = null
                    )
                }
                if (isReconnectAttempt && shouldAutoReconnect(e)) {
                    scheduleReconnect(_uiState.value.reconnectAttempt + 1)
                }
            }
        }
    }

    private fun shouldAutoReconnect(error: Throwable): Boolean {
        val state = _uiState.value
        if (userInitiatedDisconnect) return false
        if (!state.autoReconnectEnabled) return false
        if (error is SecurityException) return false
        if (state.selectedTarget !is AdapterTarget.MockEcu) {
            if (state.bluetoothState == BluetoothListState.BLUETOOTH_DISABLED ||
                state.bluetoothState == BluetoothListState.PERMISSION_DENIED ||
                state.bluetoothState == BluetoothListState.BLUETOOTH_UNAVAILABLE
            ) {
                return false
            }
        }
        return true
    }

    private fun scheduleReconnect(attempt: Int) {
        val delayMs = backoff.nextDelayMs(attempt)
        if (delayMs == null) {
            appendLog(ElmLogDirection.INFO, "Auto-reconnect stopped after ${backoff.maxRetries} attempts.")
            cancelReconnect()
            return
        }

        reconnectJob?.cancel()
        _uiState.update {
            it.copy(
                isReconnecting = true,
                reconnectAttempt = attempt,
                reconnectDelayMs = delayMs
            )
        }
        appendLog(ElmLogDirection.INFO, "Reconnecting in ${delayMs / 1000}s (attempt $attempt/${backoff.maxRetries})…")

        reconnectJob = vmScope.launch {
            delay(delayMs.milliseconds)
            if (!isActive || userInitiatedDisconnect || !_uiState.value.autoReconnectEnabled) {
                cancelReconnect()
                return@launch
            }
            connect(isReconnectAttempt = true)
        }
    }

    fun disconnect() {
        userInitiatedDisconnect = true
        cancelReconnect()
        pollingJob?.cancel()
        pollingJob = null

        stopTripRecording()

        val transportToClose = activeTransport
        vmScope.launch {
            try {
                withContext(ioDispatcher) { transportToClose.disconnect() }
                appendLog(ElmLogDirection.INFO, "Disconnected")
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
            } finally {
                resetAlertStates()
                _uiState.update {
                    it.copy(
                        connectionState = ConnectionState.DISCONNECTED,
                        statusMessage = if (it.isMockTransport) "Mock ECU ready" else "Disconnected",
                        adapterInfo = null,
                        supportedPids = emptySet(),
                        voltageV = null,
                        rpm = null,
                        speedKmh = null,
                        coolantTempC = null,
                        intakeTempC = null,
                        engineLoadPct = null,
                        throttlePct = null,
                        stftBank1Pct = null,
                        ltftBank1Pct = null,
                        mafGs = null,
                        chartHistory = clearChartBuffers(),
                        isScanningDtcs = false,
                        isClearingDtcs = false,
                        isLoadingReadiness = false,
                        isLoadingFreezeFrame = false
                    )
                }
            }
        }
    }

    // --- DTC Scanning, Readiness & Mode 02 Freeze Frame ---

    fun scanDtcs() {
        if (!_uiState.value.isConnected || _uiState.value.isScanningDtcs || _uiState.value.isClearingDtcs) return
        _uiState.update { it.copy(isScanningDtcs = true, dtcFeedbackMessage = null) }

        val protocol = activeProtocol
        vmScope.launch {
            try {
                val codes = withContext(ioDispatcher) { protocol.readAllDtcs() }
                val storedCount = codes.count { it.status == DtcStatus.STORED }
                val pendingCount = codes.count { it.status == DtcStatus.PENDING }
                val permanentCount = codes.count { it.status == DtcStatus.PERMANENT }
                val summary = if (codes.isEmpty()) {
                    "Modes 03/07/0A complete — no trouble codes found."
                } else {
                    "Scan complete — $storedCount stored, $pendingCount pending, $permanentCount permanent."
                }
                _uiState.update {
                    it.copy(
                        dtcs = codes,
                        hasScannedDtcs = true,
                        isScanningDtcs = false,
                        dtcFeedbackMessage = summary,
                        mockHasFaults = mockTransport.hasStoredFaults
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isScanningDtcs = false,
                        dtcFeedbackMessage = "Scan failed: ${e.message ?: "Unknown error"}"
                    )
                }
            }
        }
    }

    fun clearDtcs() {
        if (!_uiState.value.isConnected || _uiState.value.isClearingDtcs || _uiState.value.isScanningDtcs) return
        _uiState.update { it.copy(isClearingDtcs = true, dtcFeedbackMessage = null) }

        val protocol = activeProtocol
        vmScope.launch {
            try {
                val (cleared, remainingPermanent) = withContext(ioDispatcher) {
                    val ok = protocol.clearDtcs()
                    val perm = if (ok) protocol.readPermanentDtcs() else emptyList()
                    ok to perm
                }
                _uiState.update {
                    it.copy(
                        dtcs = if (cleared) remainingPermanent else it.dtcs,
                        hasScannedDtcs = if (cleared) true else it.hasScannedDtcs,
                        freezeFrame = if (cleared) null else it.freezeFrame,
                        freezeFrameMessage = if (cleared) null else it.freezeFrameMessage,
                        isClearingDtcs = false,
                        dtcFeedbackMessage = if (cleared) {
                            if (remainingPermanent.isEmpty()) {
                                "Fault codes cleared (Mode 04 acknowledged)."
                            } else {
                                "Stored & pending cleared. ${remainingPermanent.size} permanent code(s) remain until drive cycle."
                            }
                        } else {
                            "ECU did not acknowledge Mode 04 clear request."
                        },
                        mockHasFaults = mockTransport.hasStoredFaults
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isClearingDtcs = false,
                        dtcFeedbackMessage = "Clear failed: ${e.message ?: "Unknown error"}"
                    )
                }
            }
        }
    }

    fun loadReadiness() {
        if (!_uiState.value.isConnected || _uiState.value.isLoadingReadiness) return
        _uiState.update { it.copy(isLoadingReadiness = true, readinessMessage = null) }

        val protocol = activeProtocol
        vmScope.launch {
            try {
                val status = withContext(ioDispatcher) { protocol.readReadiness() }
                _uiState.update {
                    it.copy(
                        readinessStatus = status,
                        isLoadingReadiness = false,
                        readinessMessage = if (status == null) "Mode 0101 returned no readiness data." else null
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoadingReadiness = false,
                        readinessMessage = "Readiness failed: ${e.message ?: "Unknown error"}"
                    )
                }
            }
        }
    }

    fun loadFreezeFrame() {
        if (!_uiState.value.isConnected || _uiState.value.isLoadingFreezeFrame) return
        _uiState.update { it.copy(isLoadingFreezeFrame = true, freezeFrameMessage = null) }

        val protocol = activeProtocol
        vmScope.launch {
            try {
                val snapshot = withContext(ioDispatcher) { protocol.readFreezeFrame() }
                _uiState.update {
                    it.copy(
                        freezeFrame = if (snapshot.hasData) snapshot else null,
                        isLoadingFreezeFrame = false,
                        freezeFrameMessage = if (snapshot.hasData) {
                            "Mode 02 Frame 00 snapshot loaded."
                        } else {
                            "No Mode 02 Freeze Frame data stored by the ECU."
                        }
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoadingFreezeFrame = false,
                        freezeFrameMessage = "Freeze frame failed: ${e.message ?: "Unknown error"}"
                    )
                }
            }
        }
    }

    fun resetMockFaults() {
        if (!_uiState.value.isMockTransport) return
        mockTransport.resetFaults()
        appendLog(ElmLogDirection.INFO, "Simulated faults restored (Stored: P0300/P0420, Pending: P0171)")
        _uiState.update {
            it.copy(
                mockHasFaults = true,
                dtcFeedbackMessage = "Simulated faults restored. Tap Scan Codes or View Freeze Frame."
            )
        }
    }

    // --- Adaptive Polling Loop ---

    private fun startPolling(discoveredPids: Set<Int>) {
        pollingJob?.cancel()
        val protocol = activeProtocol
        var cycle = 0

        pollingJob = vmScope.launch {
            while (isActive && _uiState.value.isConnected) {
                try {
                    val sample = withContext(ioDispatcher) {
                        val voltage = if (cycle % 4 == 0) protocol.readBatteryVoltage() else null
                        val rpm = if (PidDecoder.PID_ENGINE_RPM in discoveredPids) protocol.readRpm() else null
                        val speed = if (PidDecoder.PID_VEHICLE_SPEED in discoveredPids) protocol.readSpeedKmh() else null
                        val coolant = if (PidDecoder.PID_COOLANT_TEMP in discoveredPids) protocol.readCoolantTempC() else null
                        val load = if (PidDecoder.PID_ENGINE_LOAD in discoveredPids) protocol.readEngineLoadPct() else null
                        val throttle = if (PidDecoder.PID_THROTTLE_POS in discoveredPids) protocol.readThrottlePct() else null
                        val intake = if (PidDecoder.PID_INTAKE_AIR_TEMP in discoveredPids) protocol.readIntakeAirTempC() else null
                        val stft = if (PidDecoder.PID_STFT_BANK_1 in discoveredPids) protocol.readStftBank1Pct() else null
                        val ltft = if (PidDecoder.PID_LTFT_BANK_1 in discoveredPids) protocol.readLtftBank1Pct() else null
                        val maf = if (PidDecoder.PID_MAF_RATE in discoveredPids) protocol.readMafGramsPerSec() else null

                        PollSnapshot(
                            voltageV = voltage,
                            rpm = rpm,
                            speedKmh = speed,
                            coolantTempC = coolant,
                            engineLoadPct = load,
                            throttlePct = throttle,
                            intakeTempC = intake,
                            stftBank1Pct = stft,
                            ltftBank1Pct = ltft,
                            mafGs = maf
                        )
                    }

                    cycle++

                    val logger = tripCsvLogger
                    _uiState.update { state ->
                        if (!state.isConnected) return@update state
                        val nextVoltage = sample.voltageV ?: state.voltageV
                        val nextRpm = sample.rpm ?: state.rpm
                        val nextSpeed = sample.speedKmh ?: state.speedKmh
                        val nextCoolant = sample.coolantTempC ?: state.coolantTempC
                        val nextLoad = sample.engineLoadPct ?: state.engineLoadPct
                        val nextThrottle = sample.throttlePct ?: state.throttlePct
                        val nextIntake = sample.intakeTempC ?: state.intakeTempC
                        val nextStft = sample.stftBank1Pct ?: state.stftBank1Pct
                        val nextLtft = sample.ltftBank1Pct ?: state.ltftBank1Pct
                        val nextMaf = sample.mafGs ?: state.mafGs

                        val cAlert = ThresholdEvaluator.evaluateCoolant(nextCoolant, state.thresholds)
                        val vAlert = ThresholdEvaluator.evaluateVoltage(nextVoltage, state.thresholds)
                        val lAlert = ThresholdEvaluator.evaluateEngineLoad(nextLoad, state.thresholds)
                        val sAlert = ThresholdEvaluator.evaluateFuelTrim(nextStft, state.thresholds)
                        val ltAlert = ThresholdEvaluator.evaluateFuelTrim(nextLtft, state.thresholds)

                        val escalated = cAlert.ordinal > lastCoolantAlert.ordinal ||
                            vAlert.ordinal > lastVoltageAlert.ordinal ||
                            lAlert.ordinal > lastLoadAlert.ordinal ||
                            sAlert.ordinal > lastStftAlert.ordinal ||
                            ltAlert.ordinal > lastLtftAlert.ordinal

                        lastCoolantAlert = cAlert
                        lastVoltageAlert = vAlert
                        lastLoadAlert = lAlert
                        lastStftAlert = sAlert
                        lastLtftAlert = ltAlert

                        val nextChartHistory = if (state.isChartPaused) {
                            state.chartHistory
                        } else {
                            TelemetryChartHistory(
                                rpm = nextRpm?.let { rpmBuffer.push(it.toFloat()) } ?: rpmBuffer.snapshot(),
                                speedKmh = nextSpeed?.let { speedBuffer.push(it.toFloat()) } ?: speedBuffer.snapshot(),
                                coolantC = nextCoolant?.let { coolantBuffer.push(it.toFloat()) } ?: coolantBuffer.snapshot(),
                                throttlePct = nextThrottle?.let { throttleBuffer.push(it.toFloat()) } ?: throttleBuffer.snapshot(),
                                voltageV = nextVoltage?.let { voltageBuffer.push(it.toFloat()) } ?: voltageBuffer.snapshot(),
                                engineLoadPct = nextLoad?.let { loadBuffer.push(it.toFloat()) } ?: loadBuffer.snapshot()
                            )
                        }

                        state.copy(
                            voltageV = nextVoltage,
                            rpm = nextRpm,
                            speedKmh = nextSpeed,
                            coolantTempC = nextCoolant,
                            engineLoadPct = nextLoad,
                            throttlePct = nextThrottle,
                            intakeTempC = nextIntake,
                            stftBank1Pct = nextStft,
                            ltftBank1Pct = nextLtft,
                            mafGs = nextMaf,
                            alertPulseToken = if (escalated && state.hapticAlertsEnabled) {
                                state.alertPulseToken + 1L
                            } else {
                                state.alertPulseToken
                            },
                            chartHistory = nextChartHistory,
                            peaks = state.peaks.copy(
                                voltageV = state.peaks.voltageV.record(nextVoltage),
                                rpm = state.peaks.rpm.record(nextRpm),
                                speedKmh = state.peaks.speedKmh.record(nextSpeed?.toDouble()),
                                coolantTempC = state.peaks.coolantTempC.record(nextCoolant?.toDouble()),
                                engineLoadPct = state.peaks.engineLoadPct.record(nextLoad),
                                throttlePct = state.peaks.throttlePct.record(nextThrottle),
                                intakeTempC = state.peaks.intakeTempC.record(nextIntake?.toDouble()),
                                stftBank1Pct = state.peaks.stftBank1Pct.record(nextStft),
                                ltftBank1Pct = state.peaks.ltftBank1Pct.record(nextLtft),
                                mafGs = state.peaks.mafGs.record(nextMaf)
                            )
                        )
                    }

                    if (logger != null && logger.isRecording) {
                        val current = _uiState.value
                        val now = System.currentTimeMillis()
                        val updatedElapsed = (now - logger.currentStartMillis).coerceAtLeast(0L)
                        val updatedCount = withContext(ioDispatcher) {
                            logger.recordSample(
                                TripSample(
                                    timestampIso = TripCsvLogger.formatIsoTimestamp(now),
                                    elapsedMs = updatedElapsed,
                                    voltageV = current.voltageV,
                                    rpm = current.rpm,
                                    speedKmh = current.speedKmh,
                                    coolantC = current.coolantTempC,
                                    intakeC = current.intakeTempC,
                                    engineLoadPct = current.engineLoadPct,
                                    throttlePct = current.throttlePct,
                                    stftB1Pct = current.stftBank1Pct,
                                    ltftB1Pct = current.ltftBank1Pct,
                                    mafGs = current.mafGs
                                )
                            )
                        }
                        _uiState.update {
                            if (it.isRecordingTrip) {
                                it.copy(
                                    tripElapsedMs = updatedElapsed,
                                    tripSampleCount = updatedCount
                                )
                            } else {
                                it
                            }
                        }
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    appendLog(ElmLogDirection.ERROR, e.message ?: "Telemetry stream interrupted")
                    stopTripRecording()
                    _uiState.update {
                        it.copy(
                            connectionState = ConnectionState.ERROR,
                            statusMessage = "Error",
                            connectionError = e.message ?: "Telemetry stream interrupted."
                        )
                    }
                    if (shouldAutoReconnect(e)) {
                        scheduleReconnect(1)
                    }
                    break
                }
                delay(POLL_INTERVAL_MS.milliseconds)
            }
        }
    }

    override fun onCleared() {
        userInitiatedDisconnect = true
        reconnectJob?.cancel()
        pollingJob?.cancel()
        val logger = tripCsvLogger
        val transportToClose = activeTransport
        val scopeToCancel = vmScope
        scopeToCancel.launch(ioDispatcher) {
            try {
                logger?.stopTrip()
                transportToClose.disconnect()
            } catch (_: Exception) {
            } finally {
                scopeToCancel.cancel()
            }
        }
        super.onCleared()
    }

    private data class PollSnapshot(
        val voltageV: Double?,
        val rpm: Double?,
        val speedKmh: Int?,
        val coolantTempC: Int?,
        val engineLoadPct: Double?,
        val throttlePct: Double?,
        val intakeTempC: Int?,
        val stftBank1Pct: Double?,
        val ltftBank1Pct: Double?,
        val mafGs: Double?
    )

    companion object {
        private const val POLL_INTERVAL_MS = 260L
    }
}

package com.andon0v.opentorque.service

import android.content.Context
import android.net.Uri
import com.andon0v.opentorque.logging.SessionBundleExporter
import com.andon0v.opentorque.logging.SessionBundlePayload
import com.andon0v.opentorque.logging.TripCsvLogger
import com.andon0v.opentorque.logging.TripFileInfo
import com.andon0v.opentorque.logging.TripSample
import com.andon0v.opentorque.obd.AlertLevel
import com.andon0v.opentorque.obd.CustomPidJsonCodec
import com.andon0v.opentorque.obd.DerivedTelemetryCalculator
import com.andon0v.opentorque.obd.DerivedTelemetrySnapshot
import com.andon0v.opentorque.obd.DisplayUnits
import com.andon0v.opentorque.obd.DtcStatus
import com.andon0v.opentorque.obd.ElmLogBuffer
import com.andon0v.opentorque.obd.ElmLogDirection
import com.andon0v.opentorque.obd.ElmProtocol
import com.andon0v.opentorque.obd.O2NarrowbandReading
import com.andon0v.opentorque.obd.PerformanceTimerEngine
import com.andon0v.opentorque.obd.PidDecoder
import com.andon0v.opentorque.obd.PollingMode
import com.andon0v.opentorque.obd.PollingScheduler
import com.andon0v.opentorque.obd.PollingSensor
import com.andon0v.opentorque.obd.ReconnectBackoff
import com.andon0v.opentorque.obd.SpeedUnit
import com.andon0v.opentorque.obd.TelemetryThresholds
import com.andon0v.opentorque.obd.TelemetryTickInput
import com.andon0v.opentorque.obd.TempUnit
import com.andon0v.opentorque.obd.ThresholdEvaluator
import com.andon0v.opentorque.obd.TripCsvAnalyzer
import com.andon0v.opentorque.obd.TripSummary
import com.andon0v.opentorque.obd.VehicleEcuInfo
import com.andon0v.opentorque.obd.VehicleProfile
import com.andon0v.opentorque.obd.WidebandO2Reading
import com.andon0v.opentorque.transport.BleDeviceInfo
import com.andon0v.opentorque.transport.BleTransport
import com.andon0v.opentorque.transport.BluetoothClassicTransport
import com.andon0v.opentorque.transport.BluetoothDeviceInfo
import com.andon0v.opentorque.transport.MockEcuTransport
import com.andon0v.opentorque.transport.ObdTransport
import com.andon0v.opentorque.transport.PairedDevicesResult
import com.andon0v.opentorque.transport.UsbBaudRateOption
import com.andon0v.opentorque.transport.UsbSerialDeviceInfo
import com.andon0v.opentorque.transport.UsbSerialTransport
import com.andon0v.opentorque.transport.WifiTcpTransport
import com.andon0v.opentorque.ui.AdapterTarget
import com.andon0v.opentorque.ui.AppPreferences
import com.andon0v.opentorque.ui.BluetoothListState
import com.andon0v.opentorque.ui.CockpitPreset
import com.andon0v.opentorque.ui.ConnectionState
import com.andon0v.opentorque.ui.GaugeId
import com.andon0v.opentorque.ui.PollingIntervalPreset
import com.andon0v.opentorque.ui.SavedAdapterConfig
import com.andon0v.opentorque.ui.ScannerUiState
import com.andon0v.opentorque.ui.TelemetryChartHistory
import com.andon0v.opentorque.ui.TelemetryPeaks
import com.andon0v.opentorque.ui.TelemetryRingBuffer
import com.andon0v.opentorque.ui.UnitSystem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.milliseconds

/**
 * Application-scoped singleton coordinator owning the live ELM327 connection, two-tier adaptive
 * [PollingScheduler], Mode 09 vehicle info query, threshold alerts, and buffered CSV trip logger.
 *
 * Observed simultaneously by [com.andon0v.opentorque.ui.ScannerViewModel] and
 * [TelemetryForegroundService] so backgrounding the Activity keeps telemetry & CSV logging alive.
 */
class TelemetrySessionCoordinator(
    private val mockTransport: MockEcuTransport = MockEcuTransport(),
    private val transportFactory: (AdapterTarget, UsbBaudRateOption, () -> Unit, (ElmLogDirection, String) -> Unit) -> ObdTransport =
        { target, _, _, onLog ->
            when (target) {
                AdapterTarget.MockEcu -> mockTransport
                is AdapterTarget.WifiTcp -> WifiTcpTransport(
                    host = target.host,
                    port = target.port,
                    onLog = onLog
                )
                is AdapterTarget.BluetoothDevice -> throw IllegalStateException(
                    "Bluetooth Classic transport factory not configured for ${target.info.name}."
                )
                is AdapterTarget.BleDevice -> throw IllegalStateException(
                    "BLE transport factory not configured for ${target.info.name}."
                )
                is AdapterTarget.UsbSerial -> throw IllegalStateException(
                    "USB Serial transport factory not configured for ${target.info.displayName}."
                )
            }
        },
    private val appPreferences: AppPreferences? = null,
    private val tripCsvLogger: TripCsvLogger? = null,
    private val sessionBundleExporter: SessionBundleExporter? = null,
    private val backoff: ReconnectBackoff = ReconnectBackoff(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val appVersionName: String = "0.9.0",
    private val onStartForegroundService: ((requiresBluetoothPermission: Boolean) -> Unit)? = null,
    private val onStopForegroundService: (() -> Unit)? = null
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val connectionMutex = Mutex()
    private var pollingJob: Job? = null
    private var reconnectJob: Job? = null
    private var mode09Job: Job? = null
    private var userInitiatedDisconnect = false
    private var startupAutoConnectAttempted = false

    private val logBuffer = ElmLogBuffer(maxEntries = ElmLogBuffer.DEFAULT_MAX_ENTRIES)
    private val logCallback: (ElmLogDirection, String) -> Unit = { direction, message ->
        appendLog(direction, message)
    }

    private val pollingScheduler = PollingScheduler(
        mode = appPreferences?.pollingMode ?: PollingMode.ADAPTIVE_TWO_TIER
    )

    private val derivedCalculator = DerivedTelemetryCalculator(
        appPreferences?.vehicleProfile ?: VehicleProfile.DEFAULT
    )

    private val performanceTimerEngine = PerformanceTimerEngine(
        initialSpeedUnit = appPreferences?.displayUnits?.speed ?: SpeedUnit.KMH
    )

    private val rpmBuffer = TelemetryRingBuffer()
    private val boostBuffer = TelemetryRingBuffer()
    private val afrBuffer = TelemetryRingBuffer()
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
        val initialWifiHost = appPreferences?.wifiHost ?: WifiTcpTransport.DEFAULT_HOST
        val initialWifiPort = appPreferences?.wifiPort ?: WifiTcpTransport.DEFAULT_PORT
        val restoredTarget = restoreTargetFromPrefs(appPreferences?.savedAdapter, initialWifiHost, initialWifiPort)
        val initialCustomPids = appPreferences?.customPidsJson
            ?.let { CustomPidJsonCodec.import(it).getOrNull() }
            .orEmpty()
        val initialPreset = appPreferences?.activePreset ?: CockpitPreset.DRIVE
        val initialUnits = appPreferences?.displayUnits ?: DisplayUnits()
        val initialProfile = appPreferences?.vehicleProfile ?: VehicleProfile.DEFAULT

        _uiState = MutableStateFlow(
            ScannerUiState(
                selectedTarget = restoredTarget,
                savedAdapter = appPreferences?.savedAdapter,
                autoConnectOnLaunch = appPreferences?.autoConnectOnLaunch ?: true,
                autoReconnectEnabled = appPreferences?.autoReconnect ?: true,
                autoRecordCsvOnConnect = appPreferences?.autoRecordCsvOnConnect ?: false,
                pollingIntervalMs = appPreferences?.pollingIntervalMs ?: PollingIntervalPreset.BALANCED.intervalMs,
                pollingMode = appPreferences?.pollingMode ?: PollingMode.ADAPTIVE_TWO_TIER,
                keepConnectedInBackground = appPreferences?.keepConnectedInBackground ?: true,
                reconnectMaxAttempts = backoff.maxRetries,
                vehicleProfile = initialProfile,
                performanceTimers = performanceTimerEngine.snapshot(),
                thresholds = appPreferences?.thresholds ?: TelemetryThresholds(),
                shiftLightEnabled = appPreferences?.shiftLightEnabled ?: false,
                shiftRpmThreshold = appPreferences?.shiftRpmThreshold ?: AppPreferences.DEFAULT_SHIFT_RPM_THRESHOLD,
                hapticAlertsEnabled = appPreferences?.hapticAlertsEnabled ?: true,
                activePreset = initialPreset,
                hiddenGauges = appPreferences?.hiddenGauges ?: initialPreset.hiddenGauges,
                pinnedGauges = appPreferences?.pinnedGauges ?: emptySet(),
                hideUnsupportedSensors = appPreferences?.hideUnsupportedSensors ?: true,
                customPids = initialCustomPids,
                favoriteDeviceAddresses = appPreferences?.favoriteDeviceAddresses ?: emptySet(),
                wifiHost = initialWifiHost,
                wifiPort = initialWifiPort,
                usbBaudRateOption = appPreferences?.usbBaudRateOption ?: UsbBaudRateOption.AUTO,
                mockHasFaults = mockTransport.hasStoredFaults,
                hasAcceptedDisclaimer = appPreferences?.hasAcceptedDisclaimer ?: true,
                keepScreenAwake = appPreferences?.keepScreenAwake ?: true,
                displayUnits = initialUnits,
                unitSystem = appPreferences?.unitSystem ?: UnitSystem.METRIC,
                savedTrips = tripCsvLogger?.listTrips().orEmpty()
            )
        )
    }

    val uiState: StateFlow<ScannerUiState> = _uiState.asStateFlow()

    private fun restoreTargetFromPrefs(
        saved: SavedAdapterConfig?,
        fallbackWifiHost: String,
        fallbackWifiPort: Int
    ): AdapterTarget {
        if (saved == null) return AdapterTarget.MockEcu
        return when (saved.type) {
            "SPP" -> saved.address?.let {
                AdapterTarget.BluetoothDevice(BluetoothDeviceInfo(name = saved.name, address = it))
            } ?: AdapterTarget.MockEcu

            "BLE" -> saved.address?.let {
                AdapterTarget.BleDevice(BleDeviceInfo(name = saved.name, address = it, rssi = 0))
            } ?: AdapterTarget.MockEcu

            "WIFI_TCP" -> {
                val parts = saved.address?.split(":")
                val host = parts?.firstOrNull()?.takeIf { it.isNotBlank() } ?: fallbackWifiHost
                val port = parts?.getOrNull(1)?.toIntOrNull()?.coerceIn(1, 65535) ?: fallbackWifiPort
                AdapterTarget.WifiTcp(host = host, port = port)
            }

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
            is AdapterTarget.WifiTcp -> SavedAdapterConfig(
                type = "WIFI_TCP",
                name = "Wi-Fi ${target.host}:${target.port}",
                address = "${target.host}:${target.port}",
                profileHint = "WIFI_TCP"
            )
            is AdapterTarget.UsbSerial -> SavedAdapterConfig(
                type = "USB_SERIAL",
                name = target.info.displayName,
                address = target.info.stableId,
                profileHint = target.info.driverName
            )
        }
        appPreferences?.savedAdapter = saved
        _uiState.update { it.copy(savedAdapter = saved) }
    }

    // --- Startup Auto-Connect ---

    fun attemptStartupAutoConnectIfEligible(
        hasConnectPermission: Boolean,
        isBluetoothEnabled: Boolean
    ) {
        if (startupAutoConnectAttempted) return
        startupAutoConnectAttempted = true

        val state = _uiState.value
        if (!state.autoConnectOnLaunch) return
        if (userInitiatedDisconnect) return
        if (state.connectionState != ConnectionState.DISCONNECTED) return

        val savedAddress = state.savedAdapter?.address
        if (savedAddress.isNullOrBlank()) return
        when (state.selectedTarget) {
            AdapterTarget.MockEcu -> return
            is AdapterTarget.WifiTcp -> {
                // Wi-Fi TCP does not require Bluetooth permission or radio.
            }
            is AdapterTarget.UsbSerial -> {
                // USB OTG requires physical attachment + explicit USB permission.
                if (!state.selectedTarget.info.hasPermission) return
            }
            is AdapterTarget.BluetoothDevice, is AdapterTarget.BleDevice -> {
                if (!hasConnectPermission || !isBluetoothEnabled) return
            }
        }

        appendLog(ElmLogDirection.INFO, "Startup auto-connect triggered for ${state.activeTargetName} ($savedAddress)")
        connect(isReconnectAttempt = false)
    }

    // --- Preferences, Polling Mode, Background Keep-Alive & Vehicle Profile ---

    fun acceptDisclaimer() {
        appPreferences?.hasAcceptedDisclaimer = true
        _uiState.update { it.copy(hasAcceptedDisclaimer = true) }
    }

    fun setKeepScreenAwake(enabled: Boolean) {
        appPreferences?.keepScreenAwake = enabled
        _uiState.update { it.copy(keepScreenAwake = enabled) }
    }

    fun setAutoConnectOnLaunch(enabled: Boolean) {
        appPreferences?.autoConnectOnLaunch = enabled
        _uiState.update { it.copy(autoConnectOnLaunch = enabled) }
    }

    fun setAutoReconnect(enabled: Boolean) {
        appPreferences?.autoReconnect = enabled
        if (!enabled) cancelReconnect()
        _uiState.update { it.copy(autoReconnectEnabled = enabled) }
    }

    fun setKeepConnectedInBackground(enabled: Boolean) {
        appPreferences?.keepConnectedInBackground = enabled
        _uiState.update { it.copy(keepConnectedInBackground = enabled) }
        if (enabled && _uiState.value.isConnected) {
            onStartForegroundService?.invoke(_uiState.value.requiresBluetoothPermission)
        } else if (!enabled) {
            onStopForegroundService?.invoke()
        }
    }

    fun setAutoRecordCsvOnConnect(enabled: Boolean) {
        appPreferences?.autoRecordCsvOnConnect = enabled
        _uiState.update { it.copy(autoRecordCsvOnConnect = enabled) }
    }

    fun setPollingIntervalMs(intervalMs: Long) {
        val clamped = intervalMs.coerceIn(100L, 1_000L)
        appPreferences?.pollingIntervalMs = clamped
        _uiState.update { it.copy(pollingIntervalMs = clamped) }
    }

    fun setPollingMode(mode: PollingMode) {
        appPreferences?.pollingMode = mode
        pollingScheduler.mode = mode
        _uiState.update { it.copy(pollingMode = mode) }
    }

    fun setHapticAlertsEnabled(enabled: Boolean) {
        appPreferences?.hapticAlertsEnabled = enabled
        _uiState.update { it.copy(hapticAlertsEnabled = enabled) }
    }

    fun setShiftLightEnabled(enabled: Boolean) {
        appPreferences?.shiftLightEnabled = enabled
        _uiState.update { it.copy(shiftLightEnabled = enabled) }
    }

    fun setShiftRpmThreshold(rpm: Int) {
        val clamped = rpm.coerceIn(
            AppPreferences.MIN_SHIFT_RPM_THRESHOLD,
            AppPreferences.MAX_SHIFT_RPM_THRESHOLD
        )
        appPreferences?.shiftRpmThreshold = clamped
        _uiState.update { it.copy(shiftRpmThreshold = clamped) }
    }

    fun resetPeaks() {
        _uiState.update { it.copy(peaks = TelemetryPeaks()) }
    }

    fun resetPerformanceTimers() {
        val snapshot = performanceTimerEngine.reset()
        _uiState.update { it.copy(performanceTimers = snapshot) }
    }

    fun updateWifiEndpoint(host: String, port: Int, selectImmediately: Boolean = false) {
        val cleanHost = host.trim().ifEmpty { WifiTcpTransport.DEFAULT_HOST }
        val cleanPort = port.coerceIn(1, 65535)
        appPreferences?.wifiHost = cleanHost
        appPreferences?.wifiPort = cleanPort
        _uiState.update { state ->
            val updatedTarget = if (selectImmediately || state.selectedTarget is AdapterTarget.WifiTcp) {
                AdapterTarget.WifiTcp(cleanHost, cleanPort)
            } else {
                state.selectedTarget
            }
            state.copy(
                wifiHost = cleanHost,
                wifiPort = cleanPort,
                selectedTarget = updatedTarget,
                statusMessage = if (updatedTarget is AdapterTarget.WifiTcp && !state.isConnected) {
                    "Wi-Fi $cleanHost:$cleanPort selected"
                } else {
                    state.statusMessage
                }
            )
        }
    }

    fun setUsbBaudRateOption(option: UsbBaudRateOption) {
        appPreferences?.usbBaudRateOption = option
        _uiState.update { it.copy(usbBaudRateOption = option) }
    }

    fun updateUsbDevices(devices: List<UsbSerialDeviceInfo>, isSupported: Boolean = true) {
        _uiState.update { state ->
            val currentTarget = state.selectedTarget
            val updatedTarget = if (currentTarget is AdapterTarget.UsbSerial) {
                val refreshed = devices.firstOrNull { it.deviceId == currentTarget.info.deviceId }
                    ?: devices.firstOrNull {
                        it.vendorId == currentTarget.info.vendorId &&
                            it.productId == currentTarget.info.productId
                    }
                if (refreshed != null) AdapterTarget.UsbSerial(refreshed) else currentTarget
            } else {
                currentTarget
            }
            state.copy(
                usbDevices = devices,
                isUsbHostSupported = isSupported,
                selectedTarget = updatedTarget
            )
        }
    }

    fun onUsbPermissionDenied(deviceName: String) {
        appendLog(ElmLogDirection.ERROR, "USB permission denied for $deviceName")
        _uiState.update {
            it.copy(
                connectionError = "USB OTG permission was denied for $deviceName."
            )
        }
    }

    fun toggleFavoriteDevice(address: String) {
        val normalized = address.trim()
        if (normalized.isEmpty()) return
        val current = _uiState.value.favoriteDeviceAddresses
        val updated = if (normalized in current) current - normalized else current + normalized
        appPreferences?.favoriteDeviceAddresses = updated
        _uiState.update { it.copy(favoriteDeviceAddresses = updated) }
    }

    fun updateThresholds(thresholds: TelemetryThresholds) {
        appPreferences?.thresholds = thresholds
        _uiState.update { it.copy(thresholds = thresholds) }
    }

    fun updateVehicleProfile(profile: VehicleProfile) {
        derivedCalculator.updateProfile(profile)
        val normalized = derivedCalculator.currentProfile()
        appPreferences?.vehicleProfile = normalized
        _uiState.update { it.copy(vehicleProfile = normalized) }
    }

    fun updateDisplayUnits(units: DisplayUnits) {
        appPreferences?.displayUnits = units
        val nextTimers = performanceTimerEngine.setSpeedUnit(units.speed)
        val legacySystem = if (units.speed == SpeedUnit.MPH && units.temp == TempUnit.FAHRENHEIT) {
            UnitSystem.IMPERIAL
        } else {
            UnitSystem.METRIC
        }
        _uiState.update {
            it.copy(
                displayUnits = units,
                unitSystem = legacySystem,
                performanceTimers = nextTimers
            )
        }
    }

    fun setUnitSystem(unitSystem: UnitSystem) {
        val updatedUnits = _uiState.value.displayUnits.copy(
            speed = if (unitSystem == UnitSystem.IMPERIAL) SpeedUnit.MPH else SpeedUnit.KMH,
            temp = if (unitSystem == UnitSystem.IMPERIAL) TempUnit.FAHRENHEIT else TempUnit.CELSIUS
        )
        appPreferences?.unitSystem = unitSystem
        appPreferences?.displayUnits = updatedUnits
        val nextTimers = performanceTimerEngine.setSpeedUnit(updatedUnits.speed)
        _uiState.update {
            it.copy(
                unitSystem = unitSystem,
                displayUnits = updatedUnits,
                performanceTimers = nextTimers
            )
        }
    }

    fun setHideUnsupportedSensors(enabled: Boolean) {
        appPreferences?.hideUnsupportedSensors = enabled
        _uiState.update { it.copy(hideUnsupportedSensors = enabled) }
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
        val state = _uiState.value
        val wasHidden = gaugeId in state.hiddenGauges
        val updatedHidden = if (wasHidden) state.hiddenGauges - gaugeId else state.hiddenGauges + gaugeId
        val updatedPinned = if (wasHidden) state.pinnedGauges + gaugeId else state.pinnedGauges - gaugeId
        appPreferences?.hiddenGauges = updatedHidden
        appPreferences?.pinnedGauges = updatedPinned
        _uiState.update {
            it.copy(
                hiddenGauges = updatedHidden,
                pinnedGauges = updatedPinned
            )
        }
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

    // --- Saved Trip Analysis ---

    suspend fun analyzeTripFile(trip: TripFileInfo): TripSummary {
        return withContext(ioDispatcher) {
            val content = runCatching { trip.file.readText(Charsets.UTF_8) }.getOrDefault("")
            TripCsvAnalyzer.analyze(content)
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
                        unitSystemLabel = state.displayUnits.summaryLabel,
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
            appendLine("Vehicle: ${state.vehicleProfile.name} (${state.vehicleProfile.displacementLiters}L, ${state.vehicleProfile.vehicleMassKg.toInt()}kg)")
            state.vehicleEcuInfo.vin?.let { appendLine("VIN (0902): $it") }
            state.vehicleEcuInfo.calibrationId?.let { appendLine("Calibration ID (0904): $it") }
            appendLine("Target: ${state.activeTargetName}")
            appendLine("Adapter: ${state.adapterInfo ?: "Unknown"}")
            appendLine("Supported PIDs: ${state.supportedPids.size}")
            append("Units: ${state.displayUnits.summaryLabel}")
        }
        return logBuffer.formatExport(header = header)
    }

    private fun appendLog(direction: ElmLogDirection, message: String) {
        val snapshot = logBuffer.append(direction, message)
        _uiState.update { it.copy(rawLogs = snapshot) }
    }

    private fun clearChartBuffers(): TelemetryChartHistory {
        rpmBuffer.clear()
        boostBuffer.clear()
        afrBuffer.clear()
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
            startTripRecordingInternal(logger)
        }
    }

    private fun startTripRecordingInternal(logger: TripCsvLogger) {
        if (logger.isRecording) return
        scope.launch {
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

    private fun stopTripRecording() {
        val logger = tripCsvLogger ?: return
        if (!logger.isRecording) return
        scope.launch {
            stopTripRecordingSuspend(logger)
        }
    }

    private suspend fun stopTripRecordingSuspend(logger: TripCsvLogger) {
        if (!logger.isRecording) return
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

    fun refreshSavedTrips() {
        val logger = tripCsvLogger ?: return
        scope.launch {
            val list = withContext(ioDispatcher) { logger.listTrips() }
            _uiState.update { it.copy(savedTrips = list) }
        }
    }

    fun deleteTrip(trip: TripFileInfo) {
        val logger = tripCsvLogger ?: return
        scope.launch {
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

    fun clearAllTrips() {
        val logger = tripCsvLogger ?: return
        scope.launch {
            val deleted = withContext(ioDispatcher) { logger.clearAllTrips() }
            val updated = withContext(ioDispatcher) { logger.listTrips() }
            _uiState.update {
                it.copy(
                    isRecordingTrip = false,
                    tripElapsedMs = 0L,
                    tripSampleCount = 0,
                    savedTrips = updated,
                    tripStatusMessage = if (deleted > 0) "Cleared $deleted trip log(s)" else "No trip logs to clear"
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
            is AdapterTarget.WifiTcp -> "Wi-Fi TCP: ${target.host}:${target.port}"
            is AdapterTarget.UsbSerial -> "USB OTG: ${target.info.displayName} (${target.info.vidPidHex})"
        }
        appendLog(ElmLogDirection.INFO, "Selected target: $label")
        derivedCalculator.reset()
        pollingScheduler.reset()
        val resetTimers = performanceTimerEngine.reset()

        _uiState.update {
            clearTelemetryFields(it).copy(
                selectedTarget = target,
                connectionState = ConnectionState.DISCONNECTED,
                connectionError = null,
                adapterInfo = null,
                supportedPids = emptySet(),
                vehicleEcuInfo = VehicleEcuInfo(),
                peaks = TelemetryPeaks(),
                performanceTimers = resetTimers,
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
                    is AdapterTarget.WifiTcp -> "Wi-Fi ${target.host}:${target.port} selected"
                    is AdapterTarget.UsbSerial -> "${target.info.displayName} (USB) selected"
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

    // --- Connection Lifecycle & Auto-Reconnect (Mutex-guarded) ---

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

        scope.launch {
            connectionMutex.withLock {
                if (_uiState.value.connectionState == ConnectionState.CONNECTING ||
                    _uiState.value.connectionState == ConnectionState.CONNECTED
                ) {
                    return@withLock
                }

                val target = _uiState.value.selectedTarget
                if (!isReconnectAttempt) {
                    derivedCalculator.reset()
                    performanceTimerEngine.reset()
                }
                pollingScheduler.reset()
                pollingScheduler.mode = _uiState.value.pollingMode

                _uiState.update {
                    it.copy(
                        connectionState = ConnectionState.CONNECTING,
                        statusMessage = if (isReconnectAttempt) "Reconnecting…" else "Initializing ELM327…",
                        connectionError = if (isReconnectAttempt) it.connectionError else null,
                        dtcFeedbackMessage = if (isReconnectAttempt) it.dtcFeedbackMessage else null,
                        peaks = if (isReconnectAttempt) it.peaks else TelemetryPeaks(),
                        performanceTimers = if (isReconnectAttempt) it.performanceTimers else performanceTimerEngine.snapshot(),
                        chartHistory = if (isReconnectAttempt) it.chartHistory else clearChartBuffers(),
                        derived = if (isReconnectAttempt) it.derived else DerivedTelemetrySnapshot(),
                        vehicleEcuInfo = if (isReconnectAttempt) it.vehicleEcuInfo else VehicleEcuInfo(),
                        refreshRateHz = 0.0
                    )
                }
                appendLog(ElmLogDirection.INFO, "Connecting to ${_uiState.value.activeTargetName}…")

                val transport = try {
                    transportFactory(
                        target,
                        _uiState.value.usbBaudRateOption,
                        { disconnect() },
                        logCallback
                    )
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
                    return@withLock
                }

                val protocol = ElmProtocol(transport, onLog = logCallback)
                activeTransport = transport
                activeProtocol = protocol

                try {
                    val (adapterBanner, discoveredPids, initialVoltage) = withContext(ioDispatcher) {
                        transport.connect()
                        val rawBanner = if (transport.initializesOnConnect) {
                            transport.adapterInfo ?: "ELM327"
                        } else {
                            val initResponses = protocol.initialize()
                            initResponses.firstOrNull().orEmpty()
                        }
                        val banner = ElmProtocol.sanitizeAdapterBanner(rawBanner, fallback = "ELM327")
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

                    if (_uiState.value.keepConnectedInBackground) {
                        onStartForegroundService?.invoke(_uiState.value.requiresBluetoothPermission)
                    }

                    val logger = tripCsvLogger
                    if (_uiState.value.autoRecordCsvOnConnect && logger != null && !logger.isRecording) {
                        startTripRecordingInternal(logger)
                    }

                    // Non-blocking Mode 09 VIN & Calibration ID query once after connect
                    fetchVehicleEcuInfoAsync(protocol)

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
                        clearTelemetryFields(it).copy(
                            connectionState = ConnectionState.ERROR,
                            statusMessage = "Error",
                            connectionError = message,
                            adapterInfo = null,
                            supportedPids = emptySet()
                        )
                    }
                    if (isReconnectAttempt && shouldAutoReconnect(e)) {
                        scheduleReconnect(_uiState.value.reconnectAttempt + 1)
                    } else {
                        onStopForegroundService?.invoke()
                    }
                }
            }
        }
    }

    private fun fetchVehicleEcuInfoAsync(protocol: ElmProtocol) {
        mode09Job?.cancel()
        mode09Job = scope.launch {
            _uiState.update { it.copy(isLoadingVehicleInfo = true) }
            val info = withContext(ioDispatcher) {
                runCatching { protocol.readVehicleEcuInfo() }.getOrDefault(VehicleEcuInfo())
            }
            if (info.hasData) {
                val summary = listOfNotNull(
                    info.vin?.let { "VIN $it" },
                    info.calibrationId?.let { "CALID $it" }
                ).joinToString(" • ")
                appendLog(ElmLogDirection.INFO, "Mode 09 ECU Info: $summary")
            }
            _uiState.update {
                if (it.isConnected) {
                    it.copy(vehicleEcuInfo = info, isLoadingVehicleInfo = false)
                } else {
                    it.copy(isLoadingVehicleInfo = false)
                }
            }
        }
    }

    fun refreshVehicleEcuInfo() {
        if (!_uiState.value.isConnected || _uiState.value.isLoadingVehicleInfo) return
        fetchVehicleEcuInfoAsync(activeProtocol)
    }

    private fun shouldAutoReconnect(error: Throwable): Boolean {
        val state = _uiState.value
        if (userInitiatedDisconnect) return false
        if (!state.autoReconnectEnabled) return false
        if (error is SecurityException) return false
        if (state.requiresBluetoothPermission) {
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
            onStopForegroundService?.invoke()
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

        reconnectJob = scope.launch {
            delay(delayMs.milliseconds)
            if (!isActive || userInitiatedDisconnect || !_uiState.value.autoReconnectEnabled) {
                cancelReconnect()
                onStopForegroundService?.invoke()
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
        mode09Job?.cancel()
        mode09Job = null

        scope.launch {
            disconnectLockedInternal()
        }
    }

    fun disconnectAndPrepareForExit(onFinished: () -> Unit) {
        userInitiatedDisconnect = true
        cancelReconnect()
        pollingJob?.cancel()
        pollingJob = null
        mode09Job?.cancel()
        mode09Job = null

        scope.launch {
            try {
                disconnectLockedInternal()
            } finally {
                onFinished()
            }
        }
    }

    private suspend fun disconnectLockedInternal() {
        connectionMutex.withLock {
            onStopForegroundService?.invoke()
            tripCsvLogger?.let { stopTripRecordingSuspend(it) }
            val transportToClose = activeTransport
            try {
                withContext(ioDispatcher) { transportToClose.disconnect() }
                appendLog(ElmLogDirection.INFO, "Disconnected")
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
            } finally {
                resetAlertStates()
                derivedCalculator.reset()
                pollingScheduler.reset()
                _uiState.update {
                    clearTelemetryFields(it).copy(
                        connectionState = ConnectionState.DISCONNECTED,
                        statusMessage = if (it.isMockTransport) "Mock ECU ready" else "Disconnected",
                        adapterInfo = null,
                        supportedPids = emptySet(),
                        vehicleEcuInfo = VehicleEcuInfo(),
                        isLoadingVehicleInfo = false,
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

    private fun clearTelemetryFields(state: ScannerUiState): ScannerUiState = state.copy(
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
        mapKpa = null,
        barometricKpa = null,
        timingAdvanceDeg = null,
        o2B1S1NarrowbandVoltageV = null,
        o2B1S1NarrowbandStftPct = null,
        o2B1S2VoltageV = null,
        o2B1S2StftPct = null,
        widebandLambda = null,
        widebandVoltageV = null,
        refreshRateHz = 0.0,
        derived = DerivedTelemetrySnapshot()
    )

    // --- DTC Scanning, Readiness & Mode 02 Freeze Frame ---

    fun scanDtcs() {
        if (!_uiState.value.isConnected || _uiState.value.isScanningDtcs || _uiState.value.isClearingDtcs) return
        _uiState.update { it.copy(isScanningDtcs = true, dtcFeedbackMessage = null) }

        val protocol = activeProtocol
        scope.launch {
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
        scope.launch {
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
        scope.launch {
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
        scope.launch {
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

    // --- Adaptive Two-Tier Interleaved Polling Loop ---

    private fun startPolling(discoveredPids: Set<Int>) {
        pollingJob?.cancel()
        val protocol = activeProtocol

        pollingJob = scope.launch {
            while (isActive && _uiState.value.isConnected) {
                try {
                    pollingScheduler.mode = _uiState.value.pollingMode
                    val plan = pollingScheduler.nextCycle(
                        supportedPids = discoveredPids,
                        customPids = _uiState.value.customPids
                    )

                    val sample = withContext(ioDispatcher) {
                        var voltage: Double? = null
                        var rpm: Double? = null
                        var speed: Int? = null
                        var coolant: Int? = null
                        var load: Double? = null
                        var mapKpa: Int? = null
                        var baroKpa: Int? = null
                        var timing: Double? = null
                        var throttle: Double? = null
                        var intake: Int? = null
                        var stft: Double? = null
                        var ltft: Double? = null
                        var maf: Double? = null
                        var o2B1S1Nb: O2NarrowbandReading? = null
                        var o2B1S2: O2NarrowbandReading? = null
                        var wideband: WidebandO2Reading? = null

                        val plannedSensors = plan.fastSensors + plan.slowSensors
                        for (sensor in plannedSensors) {
                            when (sensor) {
                                PollingSensor.RPM -> rpm = protocol.readRpm()
                                PollingSensor.SPEED -> speed = protocol.readSpeedKmh()
                                PollingSensor.MAP -> mapKpa = protocol.readIntakeMapKpa()
                                PollingSensor.THROTTLE -> throttle = protocol.readThrottlePct()
                                PollingSensor.MAF -> maf = protocol.readMafGramsPerSec()
                                PollingSensor.TIMING_ADVANCE -> timing = protocol.readTimingAdvanceDeg()
                                PollingSensor.WIDEBAND_O2 -> wideband = protocol.readWidebandO2B1S1()
                                PollingSensor.COOLANT -> coolant = protocol.readCoolantTempC()
                                PollingSensor.INTAKE_TEMP -> intake = protocol.readIntakeAirTempC()
                                PollingSensor.ENGINE_LOAD -> load = protocol.readEngineLoadPct()
                                PollingSensor.STFT_B1 -> stft = protocol.readStftBank1Pct()
                                PollingSensor.LTFT_B1 -> ltft = protocol.readLtftBank1Pct()
                                PollingSensor.O2_B1S1_NB -> o2B1S1Nb = protocol.readO2B1S1Narrowband()
                                PollingSensor.O2_B1S2_NB -> o2B1S2 = protocol.readO2B1S2()
                                PollingSensor.BARO -> baroKpa = protocol.readBarometricPressureKpa()
                                PollingSensor.BATTERY_VOLTAGE -> voltage = protocol.readBatteryVoltage()
                            }
                        }

                        PollSnapshot(
                            voltageV = voltage,
                            rpm = rpm,
                            speedKmh = speed,
                            coolantTempC = coolant,
                            engineLoadPct = load,
                            mapKpa = mapKpa,
                            barometricKpa = baroKpa,
                            timingAdvanceDeg = timing,
                            throttlePct = throttle,
                            intakeTempC = intake,
                            stftBank1Pct = stft,
                            ltftBank1Pct = ltft,
                            mafGs = maf,
                            o2B1S1Nb = o2B1S1Nb,
                            o2B1S2 = o2B1S2,
                            wideband = wideband
                        )
                    }

                    val refreshHz = pollingScheduler.recordCycleCompleted()

                    val logger = tripCsvLogger
                    _uiState.update { state ->
                        if (!state.isConnected) return@update state
                        val nextVoltage = sample.voltageV ?: state.voltageV
                        val nextRpm = sample.rpm ?: state.rpm
                        val nextSpeed = sample.speedKmh ?: state.speedKmh
                        val nextCoolant = sample.coolantTempC ?: state.coolantTempC
                        val nextLoad = sample.engineLoadPct ?: state.engineLoadPct
                        val nextMap = sample.mapKpa ?: state.mapKpa
                        val nextBaro = sample.barometricKpa ?: state.barometricKpa
                        val nextTiming = sample.timingAdvanceDeg ?: state.timingAdvanceDeg
                        val nextThrottle = sample.throttlePct ?: state.throttlePct
                        val nextIntake = sample.intakeTempC ?: state.intakeTempC
                        val nextStft = sample.stftBank1Pct ?: state.stftBank1Pct
                        val nextLtft = sample.ltftBank1Pct ?: state.ltftBank1Pct
                        val nextMaf = sample.mafGs ?: state.mafGs
                        val nextO2B1S1NbV = sample.o2B1S1Nb?.voltageV ?: state.o2B1S1NarrowbandVoltageV
                        val nextO2B1S1NbTrim = sample.o2B1S1Nb?.shortTermTrimPct ?: state.o2B1S1NarrowbandStftPct
                        val nextO2B1S2V = sample.o2B1S2?.voltageV ?: state.o2B1S2VoltageV
                        val nextO2B1S2Trim = sample.o2B1S2?.shortTermTrimPct ?: state.o2B1S2StftPct
                        val nextLambda = sample.wideband?.equivalenceRatioLambda ?: state.widebandLambda
                        val nextWidebandV = sample.wideband?.voltageV ?: state.widebandVoltageV

                        val nextDerived = derivedCalculator.compute(
                            TelemetryTickInput(
                                rpm = nextRpm,
                                speedKmh = nextSpeed,
                                mapKpa = nextMap,
                                barometricKpa = nextBaro,
                                intakeTempC = nextIntake,
                                mafGs = nextMaf,
                                engineLoadPct = nextLoad,
                                widebandLambda = nextLambda
                            )
                        )

                        val nextTimers = performanceTimerEngine.update(
                            elapsedMs = System.nanoTime() / 1_000_000L,
                            speedKmh = nextSpeed?.toDouble(),
                            rpm = nextRpm,
                            boostBar = nextDerived.boostBar
                        )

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
                                boostBar = nextDerived.boostBar?.let { boostBuffer.push(it.toFloat()) } ?: boostBuffer.snapshot(),
                                measuredAfr = nextDerived.measuredAfr?.let { afrBuffer.push(it.toFloat()) } ?: afrBuffer.snapshot(),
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
                            mapKpa = nextMap,
                            barometricKpa = nextBaro,
                            timingAdvanceDeg = nextTiming,
                            throttlePct = nextThrottle,
                            intakeTempC = nextIntake,
                            stftBank1Pct = nextStft,
                            ltftBank1Pct = nextLtft,
                            mafGs = nextMaf,
                            o2B1S1NarrowbandVoltageV = nextO2B1S1NbV,
                            o2B1S1NarrowbandStftPct = nextO2B1S1NbTrim,
                            o2B1S2VoltageV = nextO2B1S2V,
                            o2B1S2StftPct = nextO2B1S2Trim,
                            widebandLambda = nextLambda,
                            widebandVoltageV = nextWidebandV,
                            refreshRateHz = refreshHz,
                            derived = nextDerived,
                            performanceTimers = nextTimers,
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
                                mafGs = state.peaks.mafGs.record(nextMaf),
                                mapKpa = state.peaks.mapKpa.record(nextMap?.toDouble()),
                                boostBar = state.peaks.boostBar.record(nextDerived.boostBar),
                                timingAdvanceDeg = state.peaks.timingAdvanceDeg.record(nextTiming),
                                o2B1S2V = state.peaks.o2B1S2V.record(nextO2B1S2V),
                                widebandLambda = state.peaks.widebandLambda.record(nextLambda),
                                widebandVoltageV = state.peaks.widebandVoltageV.record(nextWidebandV),
                                measuredAfr = state.peaks.measuredAfr.record(nextDerived.measuredAfr),
                                volumetricEfficiencyPct = state.peaks.volumetricEfficiencyPct.record(nextDerived.volumetricEfficiencyPct),
                                wheelPowerKw = state.peaks.wheelPowerKw.record(nextDerived.wheelPowerKw)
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
                                    mafGs = current.mafGs,
                                    mapKpa = current.mapKpa,
                                    baroKpa = current.barometricKpa,
                                    timingAdvanceDeg = current.timingAdvanceDeg,
                                    o2B1S1NbV = current.o2B1S1NarrowbandVoltageV,
                                    o2B1S2V = current.o2B1S2VoltageV,
                                    o2B1S1Lambda = current.widebandLambda,
                                    o2B1S1V = current.widebandVoltageV,
                                    boostBar = current.derived.boostBar,
                                    measuredAfr = current.derived.measuredAfr,
                                    volumetricEfficiencyPct = current.derived.volumetricEfficiencyPct,
                                    instantFuelEconomyLPer100Km = current.derived.instantFuelEconomyLPer100Km,
                                    averageFuelEconomyLPer100Km = current.derived.averageFuelEconomyLPer100Km,
                                    wheelPowerKw = current.derived.wheelPowerKw,
                                    engineTorqueNm = current.derived.engineTorqueNm,
                                    movingTimeMs = current.derived.movingTimeMs,
                                    stationaryTimeMs = current.derived.stationaryTimeMs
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
                    } else {
                        onStopForegroundService?.invoke()
                    }
                    break
                }
                delay(_uiState.value.pollingIntervalMs.milliseconds)
            }
        }
    }

    private data class PollSnapshot(
        val voltageV: Double?,
        val rpm: Double?,
        val speedKmh: Int?,
        val coolantTempC: Int?,
        val engineLoadPct: Double?,
        val mapKpa: Int?,
        val barometricKpa: Int?,
        val timingAdvanceDeg: Double?,
        val throttlePct: Double?,
        val intakeTempC: Int?,
        val stftBank1Pct: Double?,
        val ltftBank1Pct: Double?,
        val mafGs: Double?,
        val o2B1S1Nb: O2NarrowbandReading?,
        val o2B1S2: O2NarrowbandReading?,
        val wideband: WidebandO2Reading?
    )

    companion object {
        @Volatile
        private var instance: TelemetrySessionCoordinator? = null

        fun getInstance(context: Context): TelemetrySessionCoordinator {
            return instance ?: synchronized(this) {
                instance ?: createAppCoordinator(context.applicationContext).also { instance = it }
            }
        }

        private fun createAppCoordinator(appContext: Context): TelemetrySessionCoordinator {
            val prefs = AppPreferences(appContext)
            val tripLogger = TripCsvLogger(appContext)
            val bundleExporter = SessionBundleExporter(appContext)
            val mockTransport = MockEcuTransport()
            val version = runCatching {
                appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName
            }.getOrNull() ?: "0.9.0"

            return TelemetrySessionCoordinator(
                mockTransport = mockTransport,
                transportFactory = { target, usbBaudRate, onUsbDetached, onLog ->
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
                        is AdapterTarget.WifiTcp -> WifiTcpTransport(
                            host = target.host,
                            port = target.port,
                            onLog = onLog
                        )
                        is AdapterTarget.UsbSerial -> UsbSerialTransport(
                            context = appContext,
                            deviceInfo = target.info,
                            baudRateOption = usbBaudRate,
                            onDeviceDetached = onUsbDetached,
                            onLog = onLog
                        )
                    }
                },
                appPreferences = prefs,
                tripCsvLogger = tripLogger,
                sessionBundleExporter = bundleExporter,
                appVersionName = version,
                onStartForegroundService = { requiresBt ->
                    TelemetryForegroundService.startIfAllowed(appContext, requiresBt)
                },
                onStopForegroundService = { TelemetryForegroundService.stop(appContext) }
            )
        }
    }
}

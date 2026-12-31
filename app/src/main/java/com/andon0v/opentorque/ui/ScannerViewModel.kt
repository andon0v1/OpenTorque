package com.andon0v.opentorque.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import com.andon0v.opentorque.logging.TripFileInfo
import com.andon0v.opentorque.obd.CustomPidDefinition
import com.andon0v.opentorque.obd.DerivedTelemetrySnapshot
import com.andon0v.opentorque.obd.DisplayUnits
import com.andon0v.opentorque.obd.DtcCode
import com.andon0v.opentorque.obd.ElmLogEntry
import com.andon0v.opentorque.obd.FreezeFrameSnapshot
import com.andon0v.opentorque.obd.PerformanceTimerSnapshot
import com.andon0v.opentorque.obd.PollingMode
import com.andon0v.opentorque.obd.ReadinessStatus
import com.andon0v.opentorque.obd.ReconnectBackoff
import com.andon0v.opentorque.obd.TelemetryThresholds
import com.andon0v.opentorque.obd.TripSummary
import com.andon0v.opentorque.obd.VehicleEcuInfo
import com.andon0v.opentorque.obd.VehicleProfile
import com.andon0v.opentorque.service.TelemetrySessionCoordinator
import com.andon0v.opentorque.transport.BleDeviceInfo
import com.andon0v.opentorque.transport.BluetoothDeviceInfo
import com.andon0v.opentorque.transport.PairedDevicesResult
import com.andon0v.opentorque.transport.UsbBaudRateOption
import com.andon0v.opentorque.transport.UsbSerialDeviceInfo
import com.andon0v.opentorque.transport.WifiTcpTransport
import kotlinx.coroutines.flow.StateFlow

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
    data class WifiTcp(val host: String, val port: Int) : AdapterTarget
    data class UsbSerial(val info: UsbSerialDeviceInfo) : AdapterTarget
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
    val mafGs: MetricRange = MetricRange(),
    val mapKpa: MetricRange = MetricRange(),
    val boostBar: MetricRange = MetricRange(),
    val timingAdvanceDeg: MetricRange = MetricRange(),
    val o2B1S2V: MetricRange = MetricRange(),
    val widebandLambda: MetricRange = MetricRange(),
    val widebandVoltageV: MetricRange = MetricRange(),
    val measuredAfr: MetricRange = MetricRange(),
    val volumetricEfficiencyPct: MetricRange = MetricRange(),
    val wheelPowerKw: MetricRange = MetricRange()
)

data class ScannerUiState(
    val connectionState: ConnectionState = ConnectionState.DISCONNECTED,
    val selectedTarget: AdapterTarget = AdapterTarget.MockEcu,
    val savedAdapter: SavedAdapterConfig? = null,
    val autoConnectOnLaunch: Boolean = true,
    val autoReconnectEnabled: Boolean = true,
    val keepConnectedInBackground: Boolean = true,
    val autoRecordCsvOnConnect: Boolean = false,
    val pollingIntervalMs: Long = PollingIntervalPreset.BALANCED.intervalMs,
    val pollingMode: PollingMode = PollingMode.ADAPTIVE_TWO_TIER,
    val refreshRateHz: Double = 0.0,
    val isReconnecting: Boolean = false,
    val reconnectAttempt: Int = 0,
    val reconnectMaxAttempts: Int = ReconnectBackoff.DEFAULT_MAX_RETRIES,
    val reconnectDelayMs: Long = 0L,
    val statusMessage: String = "Mock ECU ready",
    val connectionError: String? = null,
    val adapterInfo: String? = null,
    val supportedPids: Set<Int> = emptySet(),
    // Mode 09 Vehicle Identification
    val vehicleEcuInfo: VehicleEcuInfo = VehicleEcuInfo(),
    val isLoadingVehicleInfo: Boolean = false,
    // Live native telemetry (canonical SAE units)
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
    val mapKpa: Int? = null,
    val barometricKpa: Int? = null,
    val timingAdvanceDeg: Double? = null,
    val o2B1S1NarrowbandVoltageV: Double? = null,
    val o2B1S1NarrowbandStftPct: Double? = null,
    val o2B1S2VoltageV: Double? = null,
    val o2B1S2StftPct: Double? = null,
    val widebandLambda: Double? = null,
    val widebandVoltageV: Double? = null,
    // Derived / virtual telemetry (zero extra OBD requests)
    val derived: DerivedTelemetrySnapshot = DerivedTelemetrySnapshot(),
    val performanceTimers: PerformanceTimerSnapshot = PerformanceTimerSnapshot(),
    val vehicleProfile: VehicleProfile = VehicleProfile.DEFAULT,
    val peaks: TelemetryPeaks = TelemetryPeaks(),
    // Threshold warnings, shift light & haptics
    val thresholds: TelemetryThresholds = TelemetryThresholds(),
    val shiftLightEnabled: Boolean = false,
    val shiftRpmThreshold: Int = AppPreferences.DEFAULT_SHIFT_RPM_THRESHOLD,
    val hapticAlertsEnabled: Boolean = true,
    val alertPulseToken: Long = 0L,
    // Scrolling chart history
    val chartHistory: TelemetryChartHistory = TelemetryChartHistory(),
    val isChartPaused: Boolean = false,
    // Cockpit presets, visibility & HUD
    val activePreset: CockpitPreset = CockpitPreset.DRIVE,
    val hiddenGauges: Set<GaugeId> = CockpitPreset.DRIVE.hiddenGauges,
    val pinnedGauges: Set<GaugeId> = emptySet(),
    val hideUnsupportedSensors: Boolean = true,
    val isNightHudEnabled: Boolean = false,
    // Custom PIDs
    val customPids: List<CustomPidDefinition> = emptyList(),
    // Faults, Readiness & Freeze Frame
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
    // Bluetooth Classic & BLE + Favorites + Wi-Fi TCP + USB Serial (OTG)
    val pairedDevices: List<BluetoothDeviceInfo> = emptyList(),
    val bluetoothState: BluetoothListState = BluetoothListState.NOT_LOADED,
    val bleDevices: List<BleDeviceInfo> = emptyList(),
    val isBleScanning: Boolean = false,
    val bleScanError: String? = null,
    val favoriteDeviceAddresses: Set<String> = emptySet(),
    val wifiHost: String = WifiTcpTransport.DEFAULT_HOST,
    val wifiPort: Int = WifiTcpTransport.DEFAULT_PORT,
    val usbDevices: List<UsbSerialDeviceInfo> = emptyList(),
    val usbBaudRateOption: UsbBaudRateOption = UsbBaudRateOption.AUTO,
    val isUsbHostSupported: Boolean = true,
    // Preferences & raw console
    val mockHasFaults: Boolean = true,
    val hasAcceptedDisclaimer: Boolean = true,
    val keepScreenAwake: Boolean = true,
    val displayUnits: DisplayUnits = DisplayUnits(),
    val unitSystem: UnitSystem = UnitSystem.METRIC,
    val rawLogs: List<ElmLogEntry> = emptyList()
) {
    val isConnected: Boolean
        get() = connectionState == ConnectionState.CONNECTED

    val isBusyConnecting: Boolean
        get() = connectionState == ConnectionState.CONNECTING

    val isMockTransport: Boolean
        get() = selectedTarget is AdapterTarget.MockEcu

    val requiresBluetoothPermission: Boolean
        get() = selectedTarget is AdapterTarget.BluetoothDevice || selectedTarget is AdapterTarget.BleDevice

    val activeTargetName: String
        get() = when (val target = selectedTarget) {
            AdapterTarget.MockEcu -> "Mock ECU"
            is AdapterTarget.BluetoothDevice -> target.info.name
            is AdapterTarget.BleDevice -> target.info.name
            is AdapterTarget.WifiTcp -> "Wi-Fi ${target.host}:${target.port}"
            is AdapterTarget.UsbSerial -> target.info.displayName
        }

    val activeTargetAddress: String?
        get() = when (val target = selectedTarget) {
            AdapterTarget.MockEcu -> null
            is AdapterTarget.BluetoothDevice -> target.info.address
            is AdapterTarget.BleDevice -> target.info.address
            is AdapterTarget.WifiTcp -> "${target.host}:${target.port}"
            is AdapterTarget.UsbSerial -> target.info.stableId
        }

    val shouldKeepScreenOn: Boolean
        get() = (keepScreenAwake && isConnected) || isNightHudEnabled

    fun isPidSupported(pid: Int): Boolean = supportedPids.isEmpty() || supportedPids.contains(pid)

    fun isGaugeVisible(id: GaugeId): Boolean = id !in hiddenGauges

    fun shouldDisplayGauge(id: GaugeId, requiredPid: Int? = null): Boolean {
        if (id in hiddenGauges) return false
        if (requiredPid != null &&
            hideUnsupportedSensors &&
            isConnected &&
            !isPidSupported(requiredPid) &&
            id !in pinnedGauges
        ) {
            return false
        }
        return true
    }
}

/**
 * UI-facing ViewModel delegating session state and OBD operations to the app-scoped
 * [TelemetrySessionCoordinator] so backgrounding the Activity preserves live telemetry & CSV logging.
 */
class ScannerViewModel(
    private val coordinator: TelemetrySessionCoordinator = TelemetrySessionCoordinator()
) : ViewModel() {

    val uiState: StateFlow<ScannerUiState> = coordinator.uiState

    fun attemptStartupAutoConnectIfEligible(hasConnectPermission: Boolean, isBluetoothEnabled: Boolean) =
        coordinator.attemptStartupAutoConnectIfEligible(hasConnectPermission, isBluetoothEnabled)

    fun acceptDisclaimer() = coordinator.acceptDisclaimer()
    fun setKeepScreenAwake(enabled: Boolean) = coordinator.setKeepScreenAwake(enabled)
    fun setAutoConnectOnLaunch(enabled: Boolean) = coordinator.setAutoConnectOnLaunch(enabled)
    fun setAutoReconnect(enabled: Boolean) = coordinator.setAutoReconnect(enabled)
    fun setKeepConnectedInBackground(enabled: Boolean) = coordinator.setKeepConnectedInBackground(enabled)
    fun setAutoRecordCsvOnConnect(enabled: Boolean) = coordinator.setAutoRecordCsvOnConnect(enabled)
    fun setPollingIntervalMs(intervalMs: Long) = coordinator.setPollingIntervalMs(intervalMs)
    fun setPollingMode(mode: PollingMode) = coordinator.setPollingMode(mode)
    fun setHapticAlertsEnabled(enabled: Boolean) = coordinator.setHapticAlertsEnabled(enabled)
    fun setShiftLightEnabled(enabled: Boolean) = coordinator.setShiftLightEnabled(enabled)
    fun setShiftRpmThreshold(rpm: Int) = coordinator.setShiftRpmThreshold(rpm)
    fun resetPeaks() = coordinator.resetPeaks()
    fun resetPerformanceTimers() = coordinator.resetPerformanceTimers()
    fun toggleFavoriteDevice(address: String) = coordinator.toggleFavoriteDevice(address)
    fun updateWifiEndpoint(host: String, port: Int, selectImmediately: Boolean = false) =
        coordinator.updateWifiEndpoint(host, port, selectImmediately)
    fun setUsbBaudRateOption(option: UsbBaudRateOption) = coordinator.setUsbBaudRateOption(option)
    fun updateUsbDevices(devices: List<UsbSerialDeviceInfo>, isSupported: Boolean = true) =
        coordinator.updateUsbDevices(devices, isSupported)
    fun onUsbPermissionDenied(deviceName: String) = coordinator.onUsbPermissionDenied(deviceName)
    fun updateThresholds(thresholds: TelemetryThresholds) = coordinator.updateThresholds(thresholds)
    fun updateVehicleProfile(profile: VehicleProfile) = coordinator.updateVehicleProfile(profile)
    fun updateDisplayUnits(units: DisplayUnits) = coordinator.updateDisplayUnits(units)
    fun setHideUnsupportedSensors(enabled: Boolean) = coordinator.setHideUnsupportedSensors(enabled)
    fun setPreset(preset: CockpitPreset) = coordinator.setPreset(preset)
    fun toggleGaugeVisibility(gaugeId: GaugeId) = coordinator.toggleGaugeVisibility(gaugeId)
    fun setNightHudEnabled(enabled: Boolean) = coordinator.setNightHudEnabled(enabled)
    fun toggleChartPaused() = coordinator.toggleChartPaused()

    fun exportCustomPidsJson(): String = coordinator.exportCustomPidsJson()
    fun importCustomPidsJson(json: String): Result<Int> = coordinator.importCustomPidsJson(json)
    suspend fun analyzeTripFile(trip: TripFileInfo): TripSummary = coordinator.analyzeTripFile(trip)
    suspend fun exportSessionBundleUri(): Uri? = coordinator.exportSessionBundleUri()

    fun clearRawLogs() = coordinator.clearRawLogs()
    fun exportRawLogsText(): String = coordinator.exportRawLogsText()

    fun updateBleScanState(
        isScanning: Boolean = uiState.value.isBleScanning,
        devices: List<BleDeviceInfo> = uiState.value.bleDevices,
        error: String? = uiState.value.bleScanError
    ) = coordinator.updateBleScanState(isScanning, devices, error)

    fun toggleTripRecording() = coordinator.toggleTripRecording()
    fun refreshSavedTrips() = coordinator.refreshSavedTrips()
    fun deleteTrip(trip: TripFileInfo) = coordinator.deleteTrip(trip)
    fun clearAllTrips() = coordinator.clearAllTrips()
    fun getTripShareUri(trip: TripFileInfo): Uri? = coordinator.getTripShareUri(trip)

    fun selectTarget(target: AdapterTarget) = coordinator.selectTarget(target)
    fun updatePairedDevices(result: PairedDevicesResult) = coordinator.updatePairedDevices(result)
    fun onBluetoothPermissionDenied() = coordinator.onBluetoothPermissionDenied()

    fun toggleConnection() = coordinator.toggleConnection()
    fun cancelReconnect() = coordinator.cancelReconnect()
    fun connect(isReconnectAttempt: Boolean = false) = coordinator.connect(isReconnectAttempt)
    fun disconnect() = coordinator.disconnect()
    fun disconnectAndPrepareForExit(onFinished: () -> Unit) = coordinator.disconnectAndPrepareForExit(onFinished)

    fun scanDtcs() = coordinator.scanDtcs()
    fun clearDtcs() = coordinator.clearDtcs()
    fun loadReadiness() = coordinator.loadReadiness()
    fun loadFreezeFrame() = coordinator.loadFreezeFrame()
    fun refreshVehicleEcuInfo() = coordinator.refreshVehicleEcuInfo()
    fun resetMockFaults() = coordinator.resetMockFaults()

    override fun onCleared() {
        // Keep the active transport & CSV recorder alive when keepConnectedInBackground is enabled.
        // If disabled, tear down cleanly when the Activity/ViewModel is destroyed.
        if (!uiState.value.keepConnectedInBackground && uiState.value.isConnected) {
            coordinator.disconnect()
        }
        super.onCleared()
    }
}

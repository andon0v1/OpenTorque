package com.andon0v.opentorque.ui

import androidx.lifecycle.ViewModel
import com.andon0v.opentorque.obd.DtcCode
import com.andon0v.opentorque.obd.ElmProtocol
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
}

enum class BluetoothListState {
    NOT_LOADED,
    LOADED,
    PERMISSION_DENIED,
    BLUETOOTH_DISABLED,
    BLUETOOTH_UNAVAILABLE
}

data class ScannerUiState(
    val connectionState: ConnectionState = ConnectionState.DISCONNECTED,
    val selectedTarget: AdapterTarget = AdapterTarget.MockEcu,
    val statusMessage: String = "Mock ECU ready",
    val connectionError: String? = null,
    val adapterInfo: String? = null,
    val rpm: Double? = null,
    val speedKmh: Int? = null,
    val coolantTempC: Int? = null,
    val dtcs: List<DtcCode> = emptyList(),
    val hasScannedDtcs: Boolean = false,
    val isScanningDtcs: Boolean = false,
    val isClearingDtcs: Boolean = false,
    val dtcFeedbackMessage: String? = null,
    val pairedDevices: List<BluetoothDeviceInfo> = emptyList(),
    val bluetoothState: BluetoothListState = BluetoothListState.NOT_LOADED,
    val mockHasFaults: Boolean = true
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
        }
}

class ScannerViewModel(
    private val mockTransport: MockEcuTransport = MockEcuTransport(),
    private val transportFactory: (AdapterTarget) -> ObdTransport = { target ->
        when (target) {
            AdapterTarget.MockEcu -> mockTransport
            is AdapterTarget.BluetoothDevice -> throw IllegalStateException(
                "Bluetooth transport factory not configured for ${target.info.name}."
            )
        }
    },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : ViewModel() {

    private val vmScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var pollingJob: Job? = null

    private var activeTransport: ObdTransport = mockTransport
    private var activeProtocol: ElmProtocol = ElmProtocol(activeTransport)

    private val _uiState = MutableStateFlow(
        ScannerUiState(mockHasFaults = mockTransport.hasStoredFaults)
    )
    val uiState: StateFlow<ScannerUiState> = _uiState.asStateFlow()

    fun selectTarget(target: AdapterTarget) {
        if (_uiState.value.selectedTarget == target) return

        val wasActive = _uiState.value.isConnected || _uiState.value.isBusyConnecting
        if (wasActive) {
            disconnect()
        }

        _uiState.update {
            it.copy(
                selectedTarget = target,
                connectionState = ConnectionState.DISCONNECTED,
                connectionError = null,
                adapterInfo = null,
                rpm = null,
                speedKmh = null,
                coolantTempC = null,
                dtcs = emptyList(),
                hasScannedDtcs = false,
                dtcFeedbackMessage = null,
                statusMessage = when (target) {
                    AdapterTarget.MockEcu -> "Mock ECU ready"
                    is AdapterTarget.BluetoothDevice -> "${target.info.name} selected"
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

                PairedDevicesResult.PermissionDenied -> state.copy(
                    pairedDevices = emptyList(),
                    bluetoothState = BluetoothListState.PERMISSION_DENIED
                )

                PairedDevicesResult.BluetoothDisabled -> state.copy(
                    pairedDevices = emptyList(),
                    bluetoothState = BluetoothListState.BLUETOOTH_DISABLED
                )

                PairedDevicesResult.BluetoothUnavailable -> state.copy(
                    pairedDevices = emptyList(),
                    bluetoothState = BluetoothListState.BLUETOOTH_UNAVAILABLE
                )
            }
        }
    }

    fun onBluetoothPermissionDenied() {
        _uiState.update {
            it.copy(
                bluetoothState = BluetoothListState.PERMISSION_DENIED,
                connectionError = if (it.selectedTarget is AdapterTarget.BluetoothDevice) {
                    "Bluetooth permissions are required to connect to a paired ELM327 adapter."
                } else {
                    it.connectionError
                }
            )
        }
    }

    fun toggleConnection() {
        when (_uiState.value.connectionState) {
            ConnectionState.CONNECTED -> disconnect()
            ConnectionState.CONNECTING -> Unit
            ConnectionState.DISCONNECTED, ConnectionState.ERROR -> connect()
        }
    }

    fun connect() {
        if (_uiState.value.connectionState == ConnectionState.CONNECTING ||
            _uiState.value.connectionState == ConnectionState.CONNECTED
        ) {
            return
        }

        val target = _uiState.value.selectedTarget
        _uiState.update {
            it.copy(
                connectionState = ConnectionState.CONNECTING,
                statusMessage = "Initializing ELM327…",
                connectionError = null,
                dtcFeedbackMessage = null
            )
        }

        vmScope.launch {
            val transport = try {
                transportFactory(target)
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        connectionState = ConnectionState.ERROR,
                        statusMessage = "Connection failed",
                        connectionError = e.message ?: "Unable to initialize transport."
                    )
                }
                return@launch
            }

            val protocol = ElmProtocol(transport)
            activeTransport = transport
            activeProtocol = protocol

            try {
                val adapterBanner = withContext(ioDispatcher) {
                    transport.connect()
                    if (transport.initializesOnConnect) {
                        transport.adapterInfo ?: "ELM327"
                    } else {
                        val initResponses = protocol.initialize()
                        initResponses.firstOrNull()?.ifBlank { "ELM327" } ?: "ELM327"
                    }
                }
                _uiState.update {
                    it.copy(
                        connectionState = ConnectionState.CONNECTED,
                        statusMessage = it.activeTargetName,
                        connectionError = null,
                        adapterInfo = adapterBanner,
                        mockHasFaults = mockTransport.hasStoredFaults
                    )
                }
                startPolling()
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                try {
                    withContext(ioDispatcher) { transport.disconnect() }
                } catch (_: Exception) {
                }
                val message = e.message ?: "Connection failed"
                _uiState.update {
                    it.copy(
                        connectionState = ConnectionState.ERROR,
                        statusMessage = "Error",
                        connectionError = message,
                        adapterInfo = null,
                        rpm = null,
                        speedKmh = null,
                        coolantTempC = null
                    )
                }
            }
        }
    }

    fun disconnect() {
        pollingJob?.cancel()
        pollingJob = null

        val transportToClose = activeTransport
        vmScope.launch {
            try {
                withContext(ioDispatcher) {
                    transportToClose.disconnect()
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                // Ensure UI transitions cleanly even if closing the socket throws.
            } finally {
                _uiState.update {
                    it.copy(
                        connectionState = ConnectionState.DISCONNECTED,
                        statusMessage = if (it.isMockTransport) "Mock ECU ready" else "Disconnected",
                        adapterInfo = null,
                        rpm = null,
                        speedKmh = null,
                        coolantTempC = null,
                        isScanningDtcs = false,
                        isClearingDtcs = false
                    )
                }
            }
        }
    }

    fun scanDtcs() {
        if (!_uiState.value.isConnected || _uiState.value.isScanningDtcs || _uiState.value.isClearingDtcs) {
            return
        }

        _uiState.update {
            it.copy(isScanningDtcs = true, dtcFeedbackMessage = null)
        }

        val protocol = activeProtocol
        vmScope.launch {
            try {
                val codes = withContext(ioDispatcher) {
                    protocol.readDtcs()
                }
                val summary = when (codes.size) {
                    0 -> "Mode 03 complete — no stored fault codes found."
                    1 -> "Mode 03 complete — 1 stored fault code found."
                    else -> "Mode 03 complete — ${codes.size} stored fault codes found."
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
        if (!_uiState.value.isConnected || _uiState.value.isClearingDtcs || _uiState.value.isScanningDtcs) {
            return
        }

        _uiState.update {
            it.copy(isClearingDtcs = true, dtcFeedbackMessage = null)
        }

        val protocol = activeProtocol
        vmScope.launch {
            try {
                val cleared = withContext(ioDispatcher) {
                    protocol.clearDtcs()
                }
                _uiState.update {
                    it.copy(
                        dtcs = if (cleared) emptyList() else it.dtcs,
                        hasScannedDtcs = if (cleared) true else it.hasScannedDtcs,
                        isClearingDtcs = false,
                        dtcFeedbackMessage = if (cleared) {
                            "Fault codes cleared (Mode 04 acknowledged)."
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

    fun resetMockFaults() {
        if (!_uiState.value.isMockTransport) return
        mockTransport.resetFaults()
        _uiState.update {
            it.copy(
                mockHasFaults = true,
                dtcFeedbackMessage = "Simulated faults restored (P0300, P0420). Tap Scan Codes to read."
            )
        }
    }

    private fun startPolling() {
        pollingJob?.cancel()
        val protocol = activeProtocol
        pollingJob = vmScope.launch {
            while (isActive && _uiState.value.isConnected) {
                try {
                    val (rpm, speed, coolant) = withContext(ioDispatcher) {
                        val r = protocol.readRpm()
                        val s = protocol.readSpeedKmh()
                        val c = protocol.readCoolantTempC()
                        Triple(r, s, c)
                    }
                    _uiState.update {
                        if (!it.isConnected) it
                        else it.copy(
                            rpm = rpm ?: it.rpm,
                            speedKmh = speed ?: it.speedKmh,
                            coolantTempC = coolant ?: it.coolantTempC
                        )
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    _uiState.update {
                        it.copy(
                            connectionState = ConnectionState.ERROR,
                            statusMessage = "Error",
                            connectionError = e.message ?: "Telemetry stream interrupted."
                        )
                    }
                    break
                }
                delay(POLL_INTERVAL_MS.milliseconds)
            }
        }
    }

    override fun onCleared() {
        pollingJob?.cancel()
        val transportToClose = activeTransport
        val scopeToCancel = vmScope
        scopeToCancel.launch(ioDispatcher) {
            try {
                transportToClose.disconnect()
            } catch (_: Exception) {
            } finally {
                scopeToCancel.cancel()
            }
        }
        super.onCleared()
    }

    companion object {
        private const val POLL_INTERVAL_MS = 220L
    }
}

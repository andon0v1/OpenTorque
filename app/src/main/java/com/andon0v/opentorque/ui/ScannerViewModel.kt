package com.andon0v.opentorque.ui

import androidx.lifecycle.ViewModel
import com.andon0v.opentorque.obd.DtcCode
import com.andon0v.opentorque.obd.ElmProtocol
import com.andon0v.opentorque.transport.MockEcuTransport
import com.andon0v.opentorque.transport.ObdTransport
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

data class ScannerUiState(
    val connectionState: ConnectionState = ConnectionState.DISCONNECTED,
    val statusMessage: String = "Mock ECU ready",
    val adapterInfo: String? = null,
    val rpm: Double? = null,
    val speedKmh: Int? = null,
    val coolantTempC: Int? = null,
    val dtcs: List<DtcCode> = emptyList(),
    val hasScannedDtcs: Boolean = false,
    val isScanningDtcs: Boolean = false,
    val isClearingDtcs: Boolean = false,
    val dtcFeedbackMessage: String? = null,
    val isMockTransport: Boolean = true,
    val mockHasFaults: Boolean = true
) {
    val isConnected: Boolean
        get() = connectionState == ConnectionState.CONNECTED

    val isBusyConnecting: Boolean
        get() = connectionState == ConnectionState.CONNECTING
}

class ScannerViewModel(
    private val transport: ObdTransport = MockEcuTransport(),
    private val protocol: ElmProtocol = ElmProtocol(transport),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : ViewModel() {

    private val vmScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var pollingJob: Job? = null

    private val _uiState = MutableStateFlow(
        ScannerUiState(
            isMockTransport = transport is MockEcuTransport,
            mockHasFaults = (transport as? MockEcuTransport)?.hasStoredFaults ?: false
        )
    )
    val uiState: StateFlow<ScannerUiState> = _uiState.asStateFlow()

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

        _uiState.update {
            it.copy(
                connectionState = ConnectionState.CONNECTING,
                statusMessage = "Initializing ELM327…",
                dtcFeedbackMessage = null
            )
        }

        vmScope.launch {
            try {
                val initResponses = withContext(ioDispatcher) {
                    transport.connect()
                    protocol.initialize()
                }
                val adapterBanner = initResponses.firstOrNull()?.ifBlank { "ELM327" } ?: "ELM327"
                _uiState.update {
                    it.copy(
                        connectionState = ConnectionState.CONNECTED,
                        statusMessage = if (it.isMockTransport) "Mock ECU" else adapterBanner,
                        adapterInfo = adapterBanner,
                        mockHasFaults = (transport as? MockEcuTransport)?.hasStoredFaults ?: false
                    )
                }
                startPolling()
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        connectionState = ConnectionState.ERROR,
                        statusMessage = e.message ?: "Connection failed",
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

        vmScope.launch {
            try {
                withContext(ioDispatcher) {
                    transport.disconnect()
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                // Ensure UI transitions cleanly to disconnected even if close throws.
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
                        mockHasFaults = (transport as? MockEcuTransport)?.hasStoredFaults ?: false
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
                        mockHasFaults = (transport as? MockEcuTransport)?.hasStoredFaults ?: false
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
        val mock = transport as? MockEcuTransport ?: return
        mock.resetFaults()
        _uiState.update {
            it.copy(
                mockHasFaults = true,
                dtcFeedbackMessage = "Simulated faults restored (P0300, P0420). Tap Scan Codes to read."
            )
        }
    }

    private fun startPolling() {
        pollingJob?.cancel()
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
                            statusMessage = e.message ?: "Telemetry error"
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
        val scopeToCancel = vmScope
        scopeToCancel.launch(ioDispatcher) {
            try {
                transport.disconnect()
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

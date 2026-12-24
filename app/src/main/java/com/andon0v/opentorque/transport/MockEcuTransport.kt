package com.andon0v.opentorque.transport

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Locale
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Simulated ELM327 + vehicle ECU transport for desk testing without a car.
 *
 * Supports:
 * - Standard ELM327 initialization (`ATZ`, `ATE0`, `ATL0`, `ATS0`, `ATH0`, `ATSP0`)
 * - Smoothly fluctuating Mode 01 live PIDs: RPM (`010C`), Speed (`010D`), Coolant Temp (`0105`)
 * - Mode 03 stored DTCs (defaults to `P0300` and `P0420`)
 * - Mode 04 clear DTCs (persists until [resetFaults] is called)
 *
 * Every response terminates with the ELM327 `>` prompt character, and all commands are
 * serialized with a [Mutex] to mirror half-duplex hardware behavior.
 */
class MockEcuTransport(
    private val simulatedDelayMs: Long = 20L,
    private val connectDelayMs: Long = 350L
) : ObdTransport {

    private val commandMutex = Mutex()

    @Volatile
    override var isConnected: Boolean = false
        private set

    private var echoEnabled: Boolean = true
    private var linefeedsEnabled: Boolean = true
    private var spacesEnabled: Boolean = true
    private var headersEnabled: Boolean = true
    private var protocol: String = "0"

    private var phase: Double = 0.0
    private var warmupStep: Int = 0

    @Volatile
    private var storedDtcHexPairs: List<Pair<Int, Int>> = DEFAULT_DTCS

    val hasStoredFaults: Boolean
        get() = storedDtcHexPairs.isNotEmpty()

    override suspend fun connect() {
        commandMutex.withLock {
            if (isConnected) return
            if (connectDelayMs > 0L) {
                delay(connectDelayMs)
            }
            resetAdapterState()
            isConnected = true
        }
    }

    override suspend fun sendCommand(command: String): String = commandMutex.withLock {
        check(isConnected) { "MockEcuTransport is not connected" }

        val normalized = command.trim().uppercase(Locale.US).replace(" ", "")
        if (simulatedDelayMs > 0L) {
            delay(simulatedDelayMs)
        }

        val echoBefore = echoEnabled
        val body = when {
            normalized == "ATZ" -> {
                resetAdapterState()
                if (simulatedDelayMs > 0L) {
                    delay(simulatedDelayMs * 3)
                }
                "\r\nELM327 v1.5\r\n"
            }

            normalized == "ATE0" -> {
                echoEnabled = false
                "OK"
            }

            normalized == "ATE1" -> {
                echoEnabled = true
                "OK"
            }

            normalized == "ATL0" -> {
                linefeedsEnabled = false
                "OK"
            }

            normalized == "ATL1" -> {
                linefeedsEnabled = true
                "OK"
            }

            normalized == "ATS0" -> {
                spacesEnabled = false
                "OK"
            }

            normalized == "ATS1" -> {
                spacesEnabled = true
                "OK"
            }

            normalized == "ATH0" -> {
                headersEnabled = false
                "OK"
            }

            normalized == "ATH1" -> {
                headersEnabled = true
                "OK"
            }

            normalized.startsWith("ATSP") && normalized.length == 5 -> {
                protocol = normalized.substring(4)
                "OK"
            }

            normalized == "010C" -> {
                advanceTelemetry()
                val raw = (currentRpm() * 4.0).roundToInt().coerceIn(0, 0xFFFF)
                val a = (raw shr 8) and 0xFF
                val b = raw and 0xFF
                formatBytes(0x41, 0x0C, a, b)
            }

            normalized == "010D" -> {
                advanceTelemetry(stepScale = 0.2)
                val speed = currentSpeedKmh().coerceIn(0, 0xFF)
                formatBytes(0x41, 0x0D, speed)
            }

            normalized == "0105" -> {
                advanceTelemetry(stepScale = 0.1)
                val rawTemp = (currentCoolantTempC() + 40).coerceIn(0, 0xFF)
                formatBytes(0x41, 0x05, rawTemp)
            }

            normalized == "03" -> {
                val faults = storedDtcHexPairs
                if (faults.isEmpty()) {
                    formatBytes(0x43, 0x00)
                } else {
                    val bytes = mutableListOf(0x43, faults.size)
                    for ((b1, b2) in faults) {
                        bytes.add(b1)
                        bytes.add(b2)
                    }
                    formatBytes(*bytes.toIntArray())
                }
            }

            normalized == "04" -> {
                storedDtcHexPairs = emptyList()
                formatBytes(0x44)
            }

            normalized.startsWith("01") || normalized.startsWith("09") -> "NO DATA"

            else -> "?"
        }

        val lineEnding = if (linefeedsEnabled) "\r\n" else "\r"
        return buildString {
            if (echoBefore && normalized != "ATZ") {
                append(command.trim())
                append(lineEnding)
            }
            append(body)
            append(lineEnding)
            append('>')
        }
    }

    override suspend fun disconnect() {
        commandMutex.withLock {
            isConnected = false
            resetAdapterState()
        }
    }

    /**
     * Restores the default simulated fault codes (`P0300` and `P0420`) after a Mode 04 clear.
     */
    fun resetFaults() {
        storedDtcHexPairs = DEFAULT_DTCS
    }

    private fun resetAdapterState() {
        echoEnabled = true
        linefeedsEnabled = true
        spacesEnabled = true
        headersEnabled = true
        protocol = "0"
    }

    private fun advanceTelemetry(stepScale: Double = 1.0) {
        phase = (phase + 0.16 * stepScale) % (20.0 * PI)
        if (warmupStep < 120) {
            warmupStep++
        }
    }

    private fun currentWave(): Double {
        // Smooth virtual driving profile oscillating between idle/cruising and brisk acceleration
        val primary = (sin(phase) + 1.0) / 2.0
        val harmonic = sin(phase * 2.3) * 0.12
        return (primary + harmonic).coerceIn(0.0, 1.0)
    }

    private fun currentRpm(): Double {
        val wave = currentWave()
        val jitter = sin(phase * 7.5) * 45.0
        return (800.0 + wave * 3400.0 + jitter).coerceIn(720.0, 6500.0)
    }

    private fun currentSpeedKmh(): Int {
        val wave = currentWave()
        return (wave * 118.0).roundToInt().coerceIn(0, 140)
    }

    private fun currentCoolantTempC(): Int {
        // Gradually warms from 74C toward normal operating range ~91C with slight thermostat ripple
        val warmupProgress = min(warmupStep / 60.0, 1.0)
        val baseTemp = 74.0 + warmupProgress * 17.0
        val thermostatRipple = sin(phase * 0.5) * 2.5
        return (baseTemp + thermostatRipple).roundToInt().coerceIn(65, 108)
    }

    private fun formatBytes(vararg bytes: Int): String {
        val separator = if (spacesEnabled) " " else ""
        return bytes.joinToString(separator) { "%02X".format(Locale.US, it and 0xFF) }
    }

    companion object {
        // P0300 (03 00) and P0420 (04 20)
        val DEFAULT_DTCS: List<Pair<Int, Int>> = listOf(
            0x03 to 0x00,
            0x04 to 0x20
        )
    }
}

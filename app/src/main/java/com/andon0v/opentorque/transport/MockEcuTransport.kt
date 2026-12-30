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
 * - Supported-PID bitmask discovery (`0100` -> `41 00 BE 3F A8 13`)
 * - Battery voltage (`ATRV`)
 * - Live fluctuating Mode `01` PIDs: `0104`, `0105`, `0106`, `0107`, `010C`, `010D`, `010F`, `0110`, `0111`
 * - Mode `03` Stored DTCs (`P0300`, `P0420`), Mode `07` Pending (`P0171`), Mode `0A` Permanent (`P0420`)
 * - Mode `02` Freeze Frame `00` snapshot (`020200`, `020400`, `020500`, `020600`, `020700`, `020C00`, `020D00`)
 * - Mode `04` clear DTCs (clears stored & pending faults until [resetFaults] is called)
 */
class MockEcuTransport(
    private val simulatedDelayMs: Long = 12L,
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
    private var storedDtcHexPairs: List<Pair<Int, Int>> = DEFAULT_STORED_DTCS

    @Volatile
    private var pendingDtcHexPairs: List<Pair<Int, Int>> = DEFAULT_PENDING_DTCS

    @Volatile
    private var permanentDtcHexPairs: List<Pair<Int, Int>> = DEFAULT_PERMANENT_DTCS

    val hasStoredFaults: Boolean
        get() = storedDtcHexPairs.isNotEmpty() || pendingDtcHexPairs.isNotEmpty()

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

            normalized == "ATRV" -> {
                val voltage = (13.2 + sin(phase * 0.4) * 0.25).coerceIn(12.8, 14.1)
                "%.1fV".format(Locale.US, voltage)
            }

            normalized == "ATI" -> "ELM327 v2.1"

            normalized.startsWith("ATSP") && normalized.length == 5 -> {
                protocol = normalized.substring(4)
                "OK"
            }

            // Supported PIDs bitmask 01-20: BE 3F B8 13 (includes 0114, 0115; bit 0 = 1 indicates 0120)
            normalized == "0100" -> formatBytes(0x41, 0x00, 0xBE, 0x3F, 0xB8, 0x13)

            // Supported PIDs bitmask 21-40: 90 05 A0 10 (includes PID 0x24 Wideband O2 & PID 0x33 Baro)
            normalized == "0120" -> formatBytes(0x41, 0x20, 0x90, 0x05, 0xA0, 0x10)

            // Mode 0101 Readiness Monitors (Spark ignition; MIL ON + DTC count when stored faults exist)
            normalized == "0101" -> {
                val count = storedDtcHexPairs.size.coerceIn(0, 0x7F)
                val byteA = if (count > 0) (0x80 or count) else 0x00
                // Spark (bit 3=0), Misfire/Fuel/Components supported & complete (0x07)
                val byteB = 0x07
                // Catalyst, EVAP, O2 Sensor, O2 Heater, EGR supported (0xE5)
                val byteC = 0xE5
                // EVAP incomplete when faults present, all ready when cleared
                val byteD = if (count > 0) 0x04 else 0x00
                formatBytes(0x41, 0x01, byteA, byteB, byteC, byteD)
            }

            // Calculated Engine Load (%)
            normalized == "0104" -> {
                val loadByte = (currentEngineLoadPct() * 255.0 / 100.0).roundToInt().coerceIn(0, 0xFF)
                formatBytes(0x41, 0x04, loadByte)
            }

            // Coolant Temp (°C)
            normalized == "0105" -> {
                advanceTelemetry(stepScale = 0.08)
                val rawTemp = (currentCoolantTempC() + 40).coerceIn(0, 0xFF)
                formatBytes(0x41, 0x05, rawTemp)
            }

            // Short Term Fuel Trim Bank 1 (%)
            normalized == "0106" -> {
                val stftPct = (sin(phase * 1.9) * 6.5).coerceIn(-15.0, 15.0)
                val a = (stftPct * 128.0 / 100.0 + 128.0).roundToInt().coerceIn(0, 0xFF)
                formatBytes(0x41, 0x06, a)
            }

            // Long Term Fuel Trim Bank 1 (%)
            normalized == "0107" -> {
                val ltftPct = (2.3 + sin(phase * 0.35) * 1.2).coerceIn(-10.0, 10.0)
                val a = (ltftPct * 128.0 / 100.0 + 128.0).roundToInt().coerceIn(0, 0xFF)
                formatBytes(0x41, 0x07, a)
            }

            // Intake Manifold Absolute Pressure (kPa): 41 kPa idle -> ~155 kPa under boost
            normalized == "010B" -> {
                val mapKpa = (41.0 + currentWave() * 114.0).roundToInt().coerceIn(28, 185)
                formatBytes(0x41, 0x0B, mapKpa)
            }

            // Engine RPM
            normalized == "010C" -> {
                advanceTelemetry()
                val raw = (currentRpm() * 4.0).roundToInt().coerceIn(0, 0xFFFF)
                formatBytes(0x41, 0x0C, (raw shr 8) and 0xFF, raw and 0xFF)
            }

            // Vehicle Speed (km/h)
            normalized == "010D" -> {
                advanceTelemetry(stepScale = 0.12)
                formatBytes(0x41, 0x0D, currentSpeedKmh().coerceIn(0, 0xFF))
            }

            // Timing Advance (°): 5.0° idle -> climbs under cruise/load
            normalized == "010E" -> {
                val timingDeg = (5.0 + currentWave() * 22.0).coerceIn(-10.0, 42.0)
                val a = ((timingDeg + 64.0) * 2.0).roundToInt().coerceIn(0, 0xFF)
                formatBytes(0x41, 0x0E, a)
            }

            // Intake Air Temp (°C)
            normalized == "010F" -> {
                val intakeC = (24.0 + sin(phase * 0.25) * 4.0).roundToInt()
                formatBytes(0x41, 0x0F, (intakeC + 40).coerceIn(0, 0xFF))
            }

            // MAF Air Flow Rate (g/s): 3.50 g/s idle -> scales up under load
            normalized == "0110" -> {
                val mafGs = (3.50 + currentWave() * 38.0 + sin(phase * 3.1) * 0.6).coerceIn(2.5, 130.0)
                val raw = (mafGs * 100.0).roundToInt().coerceIn(0, 0xFFFF)
                formatBytes(0x41, 0x10, (raw shr 8) and 0xFF, raw and 0xFF)
            }

            // Throttle Position (%)
            normalized == "0111" -> {
                val throttlePct = (11.0 + currentWave() * 54.0).coerceIn(0.0, 100.0)
                val a = (throttlePct * 255.0 / 100.0).roundToInt().coerceIn(0, 0xFF)
                formatBytes(0x41, 0x11, a)
            }

            // O2 Bank 1 Sensor 1 Narrowband Voltage (oscillating ~0.15–0.85 V + STFT)
            normalized == "0114" -> {
                val voltage = (0.48 + sin(phase * 3.3) * 0.32).coerceIn(0.10, 0.90)
                val stftPct = (sin(phase * 1.9) * 4.0).coerceIn(-12.0, 12.0)
                val a = (voltage * 200.0).roundToInt().coerceIn(0, 0xFF)
                val b = (stftPct * 128.0 / 100.0 + 128.0).roundToInt().coerceIn(0, 0xFE)
                formatBytes(0x41, 0x14, a, b)
            }

            // O2 Bank 1 Sensor 2 Narrowband Voltage (~0.74 V post-cat, B=0xFF unused trim)
            normalized == "0115" -> {
                val voltage = (0.74 + sin(phase * 1.4) * 0.04).coerceIn(0.10, 0.92)
                val a = (voltage * 200.0).roundToInt().coerceIn(0, 0xFF)
                formatBytes(0x41, 0x15, a, 0xFF)
            }

            // O2 Bank 1 Sensor 1 Wideband (1.0033 λ & 4.01 V at idle, richens slightly under load)
            normalized == "0124" -> {
                val wave = currentWave()
                val lambda = (1.0033 - wave * 0.08 + sin(phase * 1.1) * 0.005).coerceIn(0.82, 1.12)
                val voltage = (4.0133 - wave * 0.22 + sin(phase * 1.1) * 0.02).coerceIn(1.50, 4.90)
                val ab = (lambda * 65536.0 / 2.0).roundToInt().coerceIn(0, 0xFFFF)
                val cd = (voltage * 65536.0 / 8.0).roundToInt().coerceIn(0, 0xFFFF)
                formatBytes(
                    0x41,
                    0x24,
                    (ab shr 8) and 0xFF,
                    ab and 0xFF,
                    (cd shr 8) and 0xFF,
                    cd and 0xFF
                )
            }

            // Absolute Barometric Pressure (101 kPa sea-level ambient)
            normalized == "0133" -> formatBytes(0x41, 0x33, 101)

            // Mode 03 Stored DTCs
            normalized == "03" -> encodeDtcResponse(0x43, storedDtcHexPairs)

            // Mode 07 Pending DTCs
            normalized == "07" -> encodeDtcResponse(0x47, pendingDtcHexPairs)

            // Mode 0A Permanent DTCs (cleared only by drive cycle in real cars; kept in mock unless reset)
            normalized == "0A" -> encodeDtcResponse(0x4A, permanentDtcHexPairs)

            // Mode 04 Clear DTCs (clears Stored & Pending)
            normalized == "04" -> {
                storedDtcHexPairs = emptyList()
                pendingDtcHexPairs = emptyList()
                formatBytes(0x44)
            }

            // Mode 02 Freeze Frame 00 snapshot captured when P0300 triggered
            normalized == "020200" -> {
                val trigger = storedDtcHexPairs.firstOrNull()
                if (trigger == null) "NO DATA" else formatBytes(0x42, 0x02, 0x00, trigger.first, trigger.second)
            }

            normalized == "020400" -> {
                if (storedDtcHexPairs.isEmpty()) "NO DATA" else formatBytes(0x42, 0x04, 0x00, 0x9E) // ~62.0%
            }

            normalized == "020500" -> {
                if (storedDtcHexPairs.isEmpty()) "NO DATA" else formatBytes(0x42, 0x05, 0x00, 0x84) // 92°C
            }

            normalized == "020600" -> {
                if (storedDtcHexPairs.isEmpty()) "NO DATA" else formatBytes(0x42, 0x06, 0x00, 0x8B) // +8.6%
            }

            normalized == "020700" -> {
                if (storedDtcHexPairs.isEmpty()) "NO DATA" else formatBytes(0x42, 0x07, 0x00, 0x85) // +3.9%
            }

            normalized == "020C00" -> {
                if (storedDtcHexPairs.isEmpty()) "NO DATA" else formatBytes(0x42, 0x0C, 0x00, 0x2F, 0xA8) // 3050 RPM
            }

            normalized == "020D00" -> {
                if (storedDtcHexPairs.isEmpty()) "NO DATA" else formatBytes(0x42, 0x0D, 0x00, 0x58) // 88 km/h
            }

            // Mode 0900 Supported Vehicle Info PIDs (0x02 VIN + 0x04 Calibration ID)
            normalized == "0900" -> formatBytes(0x49, 0x00, 0x50, 0x00, 0x00, 0x00)

            // Mode 0902 VIN (1HGCM82633A004352) in ISO 15765-4 CAN multi-frame format
            normalized == "0902" -> {
                val eol = if (linefeedsEnabled) "\r\n" else "\r"
                listOf(
                    "014",
                    "0: ${formatBytes(0x49, 0x02, 0x01, 0x31, 0x48, 0x47)}",
                    "1: ${formatBytes(0x43, 0x4D, 0x38, 0x32, 0x36, 0x33, 0x33)}",
                    "2: ${formatBytes(0x41, 0x30, 0x30, 0x34, 0x33, 0x35, 0x32)}"
                ).joinToString(eol)
            }

            // Mode 0904 Calibration ID ("OTQ-ECU-0800")
            normalized == "0904" -> {
                val eol = if (linefeedsEnabled) "\r\n" else "\r"
                listOf(
                    "013",
                    "0: ${formatBytes(0x49, 0x04, 0x01, 0x4F, 0x54, 0x51)}",
                    "1: ${formatBytes(0x2D, 0x45, 0x43, 0x55, 0x2D, 0x30, 0x38)}",
                    "2: ${formatBytes(0x30, 0x30, 0x00, 0x00, 0x00, 0x00, 0x00)}"
                ).joinToString(eol)
            }

            normalized.startsWith("01") || normalized.startsWith("02") || normalized.startsWith("09") -> "NO DATA"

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
     * Restores the default simulated fault codes across Modes `03`, `07`, and `0A`.
     */
    fun resetFaults() {
        storedDtcHexPairs = DEFAULT_STORED_DTCS
        pendingDtcHexPairs = DEFAULT_PENDING_DTCS
        permanentDtcHexPairs = DEFAULT_PERMANENT_DTCS
    }

    private fun encodeDtcResponse(serviceByte: Int, faults: List<Pair<Int, Int>>): String {
        return if (faults.isEmpty()) {
            formatBytes(serviceByte, 0x00)
        } else {
            val bytes = mutableListOf(serviceByte, faults.size)
            for ((b1, b2) in faults) {
                bytes.add(b1)
                bytes.add(b2)
            }
            formatBytes(*bytes.toIntArray())
        }
    }

    private fun resetAdapterState() {
        echoEnabled = true
        linefeedsEnabled = true
        spacesEnabled = true
        headersEnabled = true
        protocol = "0"
    }

    private fun advanceTelemetry(stepScale: Double = 1.0) {
        phase = (phase + 0.14 * stepScale) % (20.0 * PI)
        if (warmupStep < 120) {
            warmupStep++
        }
    }

    private fun currentWave(): Double {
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

    private fun currentEngineLoadPct(): Double {
        val wave = currentWave()
        return (16.0 + wave * 62.0 + sin(phase * 4.1) * 3.0).coerceIn(12.0, 95.0)
    }

    private fun currentCoolantTempC(): Int {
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
        // Stored: P0300 (03 00), P0420 (04 20)
        val DEFAULT_STORED_DTCS: List<Pair<Int, Int>> = listOf(
            0x03 to 0x00,
            0x04 to 0x20
        )

        // Pending: P0171 (01 71)
        val DEFAULT_PENDING_DTCS: List<Pair<Int, Int>> = listOf(
            0x01 to 0x71
        )

        // Permanent: P0420 (04 20)
        val DEFAULT_PERMANENT_DTCS: List<Pair<Int, Int>> = listOf(
            0x04 to 0x20
        )
    }
}

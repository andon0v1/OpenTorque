package com.andon0v.opentorque.obd

import java.util.Locale

/**
 * Pure Kotlin decoder for standard SAE J1979 Mode 01 PIDs, Mode 02 Freeze Frame PIDs,
 * `0100` supported-PID bitmasks, and ELM327 `ATRV` adapter voltage readings.
 *
 * Zero Android framework dependencies.
 */
object PidDecoder {

    const val SERVICE_CURRENT_DATA_RESPONSE = 0x41
    const val SERVICE_FREEZE_FRAME_RESPONSE = 0x42

    const val PID_SUPPORTED_01_20 = 0x00
    const val PID_FREEZE_FRAME_DTC = 0x02
    const val PID_ENGINE_LOAD = 0x04
    const val PID_COOLANT_TEMP = 0x05
    const val PID_STFT_BANK_1 = 0x06
    const val PID_LTFT_BANK_1 = 0x07
    const val PID_ENGINE_RPM = 0x0C
    const val PID_VEHICLE_SPEED = 0x0D
    const val PID_INTAKE_AIR_TEMP = 0x0F
    const val PID_MAF_RATE = 0x10
    const val PID_THROTTLE_POS = 0x11

    val CORE_FALLBACK_PIDS: Set<Int> = setOf(
        PID_ENGINE_RPM,
        PID_VEHICLE_SPEED,
        PID_COOLANT_TEMP
    )

    val MONITORED_MODE_01_PIDS: List<Int> = listOf(
        PID_ENGINE_RPM,
        PID_VEHICLE_SPEED,
        PID_COOLANT_TEMP,
        PID_ENGINE_LOAD,
        PID_THROTTLE_POS,
        PID_INTAKE_AIR_TEMP,
        PID_STFT_BANK_1,
        PID_LTFT_BANK_1,
        PID_MAF_RATE
    )

    private val NON_HEX_DATA_TOKENS = listOf(
        "NO DATA",
        "UNABLE TO CONNECT",
        "STOPPED",
        "ERROR",
        "BUS INIT",
        "CAN ERROR",
        "?"
    )

    private val VOLTAGE_REGEX = Regex("""(\d+(?:\.\d+)?)\s*V?""", RegexOption.IGNORE_CASE)

    /**
     * Parses a 32-bit supported-PID bitmask from `0100` (e.g., `41 00 BE 3F A8 13`).
     * Supports arbitrary [basePid] (`0x00`, `0x20`, `0x40`, ...) for future expansion.
     *
     * Returns an empty set if the response is missing, malformed, or `NO DATA`.
     */
    fun decodeSupportedPids(rawResponse: String, basePid: Int = PID_SUPPORTED_01_20): Set<Int> {
        val bytes = extractPidBytes(
            rawResponse = rawResponse,
            expectedService = SERVICE_CURRENT_DATA_RESPONSE,
            expectedPid = basePid,
            byteCount = 4
        ) ?: return emptySet()

        val supported = LinkedHashSet<Int>()
        for (bitIndex in 0 until 32) {
            val byteIndex = bitIndex / 8
            val mask = 1 shl (7 - (bitIndex % 8))
            if ((bytes[byteIndex] and mask) != 0) {
                supported.add(basePid + bitIndex + 1)
            }
        }
        return supported
    }

    /**
     * Parses ELM327 `ATRV` battery voltage response (e.g., `14.1V`, `12.4 V`, `ATRV\r13.8V\r>`).
     */
    fun decodeBatteryVoltage(rawResponse: String): Double? {
        val lines = normalizeLines(rawResponse)
        for (line in lines) {
            if (isErrorLine(line)) return null
            if (line == "ATRV") continue
            val match = VOLTAGE_REGEX.matchEntire(line.trim()) ?: continue
            val parsed = match.groupValues[1].toDoubleOrNull() ?: continue
            if (parsed >= 0.0) return parsed
        }
        return null
    }

    /** Calculated Engine Load (`0104`): `A * 100.0 / 255.0` % */
    fun decodeEngineLoadPct(rawResponse: String): Double? {
        val bytes = extractPidBytes(rawResponse, SERVICE_CURRENT_DATA_RESPONSE, PID_ENGINE_LOAD, 1)
            ?: return null
        return percentFromByte(bytes[0])
    }

    /** Engine Coolant Temperature (`0105`): `A - 40` °C */
    fun decodeCoolantTempC(rawResponse: String): Int? {
        val bytes = extractPidBytes(rawResponse, SERVICE_CURRENT_DATA_RESPONSE, PID_COOLANT_TEMP, 1)
            ?: return null
        return tempFromByte(bytes[0])
    }

    /** Short Term Fuel Trim Bank 1 (`0106`): `(A - 128) * 100.0 / 128.0` % */
    fun decodeStftBank1Pct(rawResponse: String): Double? {
        val bytes = extractPidBytes(rawResponse, SERVICE_CURRENT_DATA_RESPONSE, PID_STFT_BANK_1, 1)
            ?: return null
        return fuelTrimFromByte(bytes[0])
    }

    /** Long Term Fuel Trim Bank 1 (`0107`): `(A - 128) * 100.0 / 128.0` % */
    fun decodeLtftBank1Pct(rawResponse: String): Double? {
        val bytes = extractPidBytes(rawResponse, SERVICE_CURRENT_DATA_RESPONSE, PID_LTFT_BANK_1, 1)
            ?: return null
        return fuelTrimFromByte(bytes[0])
    }

    /** Engine RPM (`010C`): `((A * 256) + B) / 4.0` rpm */
    fun decodeRpm(rawResponse: String): Double? {
        val bytes = extractPidBytes(rawResponse, SERVICE_CURRENT_DATA_RESPONSE, PID_ENGINE_RPM, 2)
            ?: return null
        return rpmFromBytes(bytes[0], bytes[1])
    }

    /** Vehicle Speed (`010D`): `A` km/h */
    fun decodeSpeedKmh(rawResponse: String): Int? {
        val bytes = extractPidBytes(rawResponse, SERVICE_CURRENT_DATA_RESPONSE, PID_VEHICLE_SPEED, 1)
            ?: return null
        return bytes[0]
    }

    /** Intake Air Temperature (`010F`): `A - 40` °C */
    fun decodeIntakeAirTempC(rawResponse: String): Int? {
        val bytes = extractPidBytes(rawResponse, SERVICE_CURRENT_DATA_RESPONSE, PID_INTAKE_AIR_TEMP, 1)
            ?: return null
        return tempFromByte(bytes[0])
    }

    /** MAF Air Flow Rate (`0110`): `((A * 256) + B) / 100.0` g/s */
    fun decodeMafGramsPerSec(rawResponse: String): Double? {
        val bytes = extractPidBytes(rawResponse, SERVICE_CURRENT_DATA_RESPONSE, PID_MAF_RATE, 2)
            ?: return null
        return mafFromBytes(bytes[0], bytes[1])
    }

    /** Throttle Position (`0111`): `A * 100.0 / 255.0` % */
    fun decodeThrottlePct(rawResponse: String): Double? {
        val bytes = extractPidBytes(rawResponse, SERVICE_CURRENT_DATA_RESPONSE, PID_THROTTLE_POS, 1)
            ?: return null
        return percentFromByte(bytes[0])
    }

    // --- Pure shared SAE J1979 conversion math (used by Mode 01 & Mode 02) ---

    internal fun percentFromByte(a: Int): Double = (a and 0xFF) * 100.0 / 255.0

    internal fun tempFromByte(a: Int): Int = (a and 0xFF) - 40

    internal fun fuelTrimFromByte(a: Int): Double = ((a and 0xFF) - 128) * 100.0 / 128.0

    internal fun rpmFromBytes(a: Int, b: Int): Double = (((a and 0xFF) * 256) + (b and 0xFF)) / 4.0

    internal fun mafFromBytes(a: Int, b: Int): Double = (((a and 0xFF) * 256) + (b and 0xFF)) / 100.0

    // --- Display Formatting Helpers ---

    fun formatPercent(value: Double?): String =
        value?.let { "%.1f".format(Locale.US, it) } ?: "—"

    fun formatFuelTrim(value: Double?): String =
        value?.let { "%+.1f".format(Locale.US, it) } ?: "—"

    fun formatVoltage(value: Double?): String =
        value?.let { "%.1f".format(Locale.US, it) } ?: "—"

    fun formatMaf(value: Double?): String =
        value?.let { "%.2f".format(Locale.US, it) } ?: "—"

    /**
     * Extracts [byteCount] payload bytes following [expectedService] and [expectedPid].
     * Returns `null` if the response indicates an error/no data or does not contain a valid frame.
     */
    fun extractPidBytes(
        rawResponse: String,
        expectedService: Int,
        expectedPid: Int,
        byteCount: Int
    ): List<Int>? {
        val headerHex = "%02X%02X".format(
            Locale.US,
            expectedService and 0xFF,
            expectedPid and 0xFF
        )
        return extractBytesByHeader(rawResponse, headerHex, byteCount)
    }

    /**
     * Extracts [byteCount] payload bytes from a Mode 02 Freeze Frame response (`42 <PID> <FRAME> ...`).
     */
    fun extractFreezeFrameBytes(
        rawResponse: String,
        expectedPid: Int,
        byteCount: Int,
        frame: Int = 0x00
    ): List<Int>? {
        val headerHex = "%02X%02X%02X".format(
            Locale.US,
            SERVICE_FREEZE_FRAME_RESPONSE,
            expectedPid and 0xFF,
            frame and 0xFF
        )
        return extractBytesByHeader(rawResponse, headerHex, byteCount)
    }

    private fun extractBytesByHeader(
        rawResponse: String,
        headerHex: String,
        byteCount: Int
    ): List<Int>? {
        val lines = normalizeLines(rawResponse)
        for (line in lines) {
            if (isErrorLine(line)) return null
            val compactHex = line.replace(" ", "")
            if (!compactHex.startsWith(headerHex)) continue
            if (!isValidHex(compactHex)) continue
            if (compactHex.length % 2 != 0) continue

            val payloadStartIndex = headerHex.length
            val requiredLength = payloadStartIndex + byteCount * 2
            if (compactHex.length < requiredLength) return null

            return (0 until byteCount).map { i ->
                val idx = payloadStartIndex + i * 2
                compactHex.substring(idx, idx + 2).toInt(16)
            }
        }
        return null
    }

    internal fun normalizeLines(rawResponse: String): List<String> {
        return rawResponse
            .replace(">", "")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .lineSequence()
            .map { it.trim().uppercase(Locale.US) }
            .filter { it.isNotEmpty() && !it.startsWith("SEARCHING") }
            .toList()
    }

    internal fun isErrorLine(normalizedLine: String): Boolean {
        return NON_HEX_DATA_TOKENS.any { token ->
            if (token == "?") normalizedLine == "?" else normalizedLine.contains(token)
        }
    }

    internal fun isValidHex(text: String): Boolean {
        return text.isNotEmpty() && text.all { ch ->
            ch in '0'..'9' || ch in 'A'..'F'
        }
    }
}

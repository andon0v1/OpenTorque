package com.andon0v.opentorque.obd

import java.util.Locale

/**
 * Pure Kotlin decoder for standard OBD-II Mode 01 PID responses.
 *
 * Accepts both spaced (`41 0C 1A F8`) and compact (`410C1AF8`) ELM327 responses,
 * optionally containing echoes, `SEARCHING...`, line endings, and the `>` prompt.
 */
object PidDecoder {

    const val SERVICE_CURRENT_DATA_RESPONSE = 0x41
    const val PID_COOLANT_TEMP = 0x05
    const val PID_ENGINE_RPM = 0x0C
    const val PID_VEHICLE_SPEED = 0x0D

    private val NON_HEX_DATA_TOKENS = listOf(
        "NO DATA",
        "UNABLE TO CONNECT",
        "STOPPED",
        "ERROR",
        "BUS INIT",
        "CAN ERROR",
        "?"
    )

    /**
     * Decodes Engine RPM from PID `010C`.
     * Formula: `((A * 256) + B) / 4.0`
     */
    fun decodeRpm(rawResponse: String): Double? {
        val bytes = extractPidBytes(
            rawResponse = rawResponse,
            expectedService = SERVICE_CURRENT_DATA_RESPONSE,
            expectedPid = PID_ENGINE_RPM,
            byteCount = 2
        ) ?: return null
        val a = bytes[0]
        val b = bytes[1]
        return ((a * 256) + b) / 4.0
    }

    /**
     * Decodes Vehicle Speed (km/h) from PID `010D`.
     * Formula: `A`
     */
    fun decodeSpeedKmh(rawResponse: String): Int? {
        val bytes = extractPidBytes(
            rawResponse = rawResponse,
            expectedService = SERVICE_CURRENT_DATA_RESPONSE,
            expectedPid = PID_VEHICLE_SPEED,
            byteCount = 1
        ) ?: return null
        return bytes[0]
    }

    /**
     * Decodes Engine Coolant Temperature (°C) from PID `0105`.
     * Formula: `A - 40`
     */
    fun decodeCoolantTempC(rawResponse: String): Int? {
        val bytes = extractPidBytes(
            rawResponse = rawResponse,
            expectedService = SERVICE_CURRENT_DATA_RESPONSE,
            expectedPid = PID_COOLANT_TEMP,
            byteCount = 1
        ) ?: return null
        return bytes[0] - 40
    }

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

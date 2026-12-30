package com.andon0v.opentorque.obd

import java.util.Locale

/**
 * Vehicle identification metadata decoded from OBD-II Mode `09` (`0902` VIN & `0904` Calibration ID).
 */
data class VehicleEcuInfo(
    val vin: String? = null,
    val calibrationId: String? = null
) {
    val hasData: Boolean
        get() = !vin.isNullOrBlank() || !calibrationId.isNullOrBlank()
}

/**
 * Pure Kotlin decoder for OBD-II Mode `09` (Request Vehicle Information):
 * - PID `02`: 17-character ASCII VIN across both ISO 15765-4 CAN multi-frame responses
 *   (e.g., `014\n0: 49 02 01 ...`) and legacy ISO 9141 / KWP2000 `49 02 01..05` responses.
 * - PID `04`: Calibration ID ASCII string.
 *
 * Zero Android framework dependencies.
 */
object Mode09Decoder {

    private val FRAME_PREFIX_REGEX = Regex("^[0-9A-F]:\\s*")
    private val VALID_VIN_REGEX = Regex("^[A-HJ-NPR-Z0-9]{17}$")
    private val ALPHANUMERIC_VIN_REGEX = Regex("^[A-Z0-9]{17}$")

    /**
     * Decodes a 17-character ASCII VIN from a Mode `0902` response, returning `null` if unavailable
     * or malformed.
     */
    fun decodeVin(rawResponse: String): String? {
        val payloadBytes = extractMode09PayloadBytes(rawResponse, expectedPid = 0x02) ?: return null
        val ascii = payloadBytes
            .filter { it in 0x21..0x7E }
            .map { it.toChar().uppercaseChar() }
            .joinToString("")
            .trim()

        if (ascii.length < 17) return null
        val candidate = if (ascii.length == 17) ascii else ascii.takeLast(17)
        return when {
            VALID_VIN_REGEX.matches(candidate) -> candidate
            ALPHANUMERIC_VIN_REGEX.matches(candidate) -> candidate
            else -> null
        }
    }

    /**
     * Decodes an ASCII Calibration ID from a Mode `0904` response, stripping null/control padding.
     */
    fun decodeCalibrationId(rawResponse: String): String? {
        val payloadBytes = extractMode09PayloadBytes(rawResponse, expectedPid = 0x04) ?: return null
        val cleaned = payloadBytes
            .filter { it in 0x20..0x7E }
            .map { it.toChar() }
            .joinToString("")
            .trim()
        return cleaned.takeIf { it.length >= 2 }
    }

    /**
     * Extracts payload bytes for Mode `09` [expectedPid] (`0x02` VIN, `0x04` Calibration ID),
     * handling both ISO 15765-4 CAN multi-frame payloads and legacy ISO 9141 / KWP2000 repeated
     * `49 <PID> <FRAME_IDX>` multi-line payloads.
     */
    internal fun extractMode09PayloadBytes(rawResponse: String, expectedPid: Int): List<Int>? {
        val lines = PidDecoder.normalizeLines(rawResponse)
        if (lines.isEmpty()) return null
        if (lines.any { PidDecoder.isErrorLine(it) }) return null

        val pidHex = "%02X".format(Locale.US, expectedPid and 0xFF)
        val headerHex = "49$pidHex"
        val commandEcho = "09$pidHex"

        // Strip echoed command lines and normalize optional CAN line prefixes ("0:", "1:", "2:").
        val dataLines = lines
            .filterNot { it.replace(" ", "") == commandEcho }
            .map { line -> line.replace(FRAME_PREFIX_REGEX, "").replace(" ", "") }
            .filter { it.isNotEmpty() }

        if (dataLines.isEmpty()) return null

        // Case 1: Legacy ISO 9141 / KWP2000 repeated header frames ("490201...", "490202...", ...)
        val legacyFrames = dataLines.filter {
            it.startsWith(headerHex) && PidDecoder.isValidHex(it) && it.length >= 8 && it.length % 2 == 0
        }
        if (legacyFrames.size > 1) {
            val orderedFrames = legacyFrames
                .map { frame ->
                    val frameIndex = frame.substring(4, 6).toInt(16)
                    val bytes = frame.substring(6).chunked(2).map { it.toInt(16) }
                    frameIndex to bytes
                }
                .sortedBy { it.first }

            val assembled = mutableListOf<Int>()
            for ((_, bytes) in orderedFrames) {
                assembled.addAll(bytes)
            }
            return assembled.takeIf { it.isNotEmpty() }
        }

        // Case 2: ISO 15765-4 CAN multi-frame (optional 3-hex-digit byte-count header like "014")
        val hexChunks = dataLines
            .filter { PidDecoder.isValidHex(it) }
            .filterNot { it.length == 3 } // skip CAN multi-frame length header (e.g., 014, 013)

        val concatenated = hexChunks.joinToString("")
        val headerIndex = concatenated.indexOf(headerHex)
        if (headerIndex < 0) return null

        val afterHeader = concatenated.substring(headerIndex + headerHex.length)
        if (afterHeader.length < 2) return null

        val evenHex = if (afterHeader.length % 2 == 0) afterHeader else afterHeader.dropLast(1)
        val rawBytes = evenHex.chunked(2).map { it.toInt(16) }
        if (rawBytes.isEmpty()) return null

        // In ISO 15765-4 Mode 09, the byte immediately after `49 <PID>` is the message item count
        // (typically 0x01 for VIN or 0x01..0x04 for Calibration IDs).
        return if (rawBytes.first() in 0x01..0x0F && rawBytes.size > 1) {
            rawBytes.drop(1)
        } else {
            rawBytes
        }
    }
}

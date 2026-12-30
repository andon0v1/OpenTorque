package com.andon0v.opentorque.obd

import java.util.Locale

enum class DtcCategory(val prefix: Char, val label: String) {
    POWERTRAIN('P', "Powertrain"),
    CHASSIS('C', "Chassis"),
    BODY('B', "Body"),
    NETWORK('U', "Network");

    companion object {
        fun fromTwoBits(bits: Int): DtcCategory = when (bits and 0x03) {
            0 -> POWERTRAIN
            1 -> CHASSIS
            2 -> BODY
            else -> NETWORK
        }
    }
}

enum class DtcStatus(
    val label: String,
    val modeCommand: String,
    val responseHeader: String
) {
    STORED("Stored", "03", "43"),
    PENDING("Pending", "07", "47"),
    PERMANENT("Permanent", "0A", "4A")
}

data class DtcCode(
    val code: String,
    val category: DtcCategory,
    val description: String,
    val isKnown: Boolean,
    val status: DtcStatus = DtcStatus.STORED
)

/**
 * Snapshot of Mode 02 Freeze Frame `00` captured by the ECU when a fault triggered.
 */
data class FreezeFrameSnapshot(
    val triggerDtc: DtcCode? = null,
    val engineLoadPct: Double? = null,
    val coolantTempC: Int? = null,
    val stftBank1Pct: Double? = null,
    val ltftBank1Pct: Double? = null,
    val rpm: Double? = null,
    val speedKmh: Int? = null
) {
    val hasData: Boolean
        get() = triggerDtc != null ||
            engineLoadPct != null ||
            coolantTempC != null ||
            stftBank1Pct != null ||
            ltftBank1Pct != null ||
            rpm != null ||
            speedKmh != null
}

/**
 * Pure Kotlin decoder for OBD-II DTC modes (`03` Stored, `07` Pending, `0A` Permanent)
 * and Mode `02` Freeze Frame responses (SAE J2012 / SAE J1979).
 */
object DtcDecoder {

    private val COMMON_DTC_DESCRIPTIONS: Map<String, String> = mapOf(
        // Fuel & Air Metering
        "P0100" to "Mass or Volume Air Flow Circuit Malfunction",
        "P0101" to "Mass or Volume Air Flow Circuit Range/Performance",
        "P0102" to "Mass or Volume Air Flow Circuit Low Input",
        "P0106" to "Manifold Absolute Pressure/Barometric Pressure Circuit Range/Performance",
        "P0113" to "Intake Air Temperature Sensor 1 Circuit High",
        "P0115" to "Engine Coolant Temperature Circuit Malfunction",
        "P0118" to "Engine Coolant Temperature Circuit High",
        "P0120" to "Throttle/Pedal Position Sensor/Switch A Circuit",
        "P0128" to "Coolant Thermostat (Coolant Temperature Below Thermostat Regulating Temperature)",
        "P0130" to "O2 Sensor Circuit (Bank 1 Sensor 1)",
        "P0131" to "O2 Sensor Circuit Low Voltage (Bank 1 Sensor 1)",
        "P0133" to "O2 Sensor Circuit Slow Response (Bank 1 Sensor 1)",
        "P0135" to "O2 Sensor Heater Circuit (Bank 1 Sensor 1)",
        "P0171" to "System Too Lean (Bank 1)",
        "P0172" to "System Too Rich (Bank 1)",
        "P0174" to "System Too Lean (Bank 2)",
        "P0175" to "System Too Rich (Bank 2)",
        // Ignition / Misfire
        "P0300" to "Random/Multiple Cylinder Misfire Detected",
        "P0301" to "Cylinder 1 Misfire Detected",
        "P0302" to "Cylinder 2 Misfire Detected",
        "P0303" to "Cylinder 3 Misfire Detected",
        "P0304" to "Cylinder 4 Misfire Detected",
        "P0305" to "Cylinder 5 Misfire Detected",
        "P0306" to "Cylinder 6 Misfire Detected",
        "P0325" to "Knock Sensor 1 Circuit (Bank 1 or Single Sensor)",
        "P0335" to "Crankshaft Position Sensor A Circuit",
        "P0340" to "Camshaft Position Sensor A Circuit (Bank 1 or Single Sensor)",
        // Auxiliary Emission Controls
        "P0401" to "Exhaust Gas Recirculation Flow Insufficient Detected",
        "P0420" to "Catalyst System Efficiency Below Threshold (Bank 1)",
        "P0430" to "Catalyst System Efficiency Below Threshold (Bank 2)",
        "P0440" to "Evaporative Emission System",
        "P0441" to "Evaporative Emission System Incorrect Purge Flow",
        "P0442" to "Evaporative Emission System Leak Detected (Small Leak)",
        "P0455" to "Evaporative Emission System Leak Detected (Large Leak)",
        "P0456" to "Evaporative Emission System Leak Detected (Very Small Leak)",
        // Speed / Idle / System Voltage
        "P0500" to "Vehicle Speed Sensor A",
        "P0505" to "Idle Air Control System",
        "P0507" to "Idle Air Control System RPM Higher Than Expected",
        "P0562" to "System Voltage Low",
        // Transmission
        "P0700" to "Transmission Control System (MIL Request)",
        "P0715" to "Input/Turbine Speed Sensor A Circuit",
        "P0730" to "Incorrect Gear Ratio",
        // Chassis / Body / Network examples
        "C0035" to "Left Front Wheel Speed Sensor Circuit",
        "C0040" to "Right Front Wheel Speed Sensor Circuit",
        "B0001" to "Driver Frontal Stage 1 Deployment Control",
        "U0100" to "Lost Communication with ECM/PCM A",
        "U0101" to "Lost Communication with TCM",
        "U0121" to "Lost Communication with Anti-Lock Brake System (ABS) Control Module"
    )

    /**
     * Decodes a raw Mode `03`/`07`/`0A` ELM327 response into a deduplicated list of [DtcCode] entries.
     */
    fun decodeResponse(
        rawResponse: String,
        status: DtcStatus = DtcStatus.STORED
    ): List<DtcCode> {
        val lines = PidDecoder.normalizeLines(rawResponse)
        val result = LinkedHashMap<String, DtcCode>()
        val header = status.responseHeader

        for (line in lines) {
            if (PidDecoder.isErrorLine(line)) continue
            val compactHex = line.replace(" ", "")
            if (!compactHex.startsWith(header)) continue
            if (!PidDecoder.isValidHex(compactHex)) continue
            if (compactHex.length % 2 != 0) continue

            val payloadHex = compactHex.substring(header.length)
            if (payloadHex.isEmpty()) continue

            val payloadBytes = payloadHex.chunked(2).map { it.toInt(16) }
            val dtcBytes = extractDtcPairsBytes(payloadBytes)

            var i = 0
            while (i + 1 < dtcBytes.size) {
                val decoded = decodePair(dtcBytes[i], dtcBytes[i + 1], status = status)
                if (decoded != null) {
                    result[decoded.code] = decoded
                }
                i += 2
            }
        }

        return result.values.toList()
    }

    /**
     * Decodes the Mode `02` Freeze Frame trigger DTC from `020200` (response `42 02 00 XX YY`).
     */
    fun decodeFreezeFrameDtc(rawResponse: String, frame: Int = 0x00): DtcCode? {
        val bytes = PidDecoder.extractFreezeFrameBytes(
            rawResponse = rawResponse,
            expectedPid = PidDecoder.PID_FREEZE_FRAME_DTC,
            byteCount = 2,
            frame = frame
        ) ?: return null
        return decodePair(bytes[0], bytes[1], status = DtcStatus.STORED)
    }

    fun decodeFreezeFrameLoadPct(rawResponse: String, frame: Int = 0x00): Double? {
        val bytes = PidDecoder.extractFreezeFrameBytes(rawResponse, PidDecoder.PID_ENGINE_LOAD, 1, frame)
            ?: return null
        return PidDecoder.percentFromByte(bytes[0])
    }

    fun decodeFreezeFrameCoolantTempC(rawResponse: String, frame: Int = 0x00): Int? {
        val bytes = PidDecoder.extractFreezeFrameBytes(rawResponse, PidDecoder.PID_COOLANT_TEMP, 1, frame)
            ?: return null
        return PidDecoder.tempFromByte(bytes[0])
    }

    fun decodeFreezeFrameStftBank1Pct(rawResponse: String, frame: Int = 0x00): Double? {
        val bytes = PidDecoder.extractFreezeFrameBytes(rawResponse, PidDecoder.PID_STFT_BANK_1, 1, frame)
            ?: return null
        return PidDecoder.fuelTrimFromByte(bytes[0])
    }

    fun decodeFreezeFrameLtftBank1Pct(rawResponse: String, frame: Int = 0x00): Double? {
        val bytes = PidDecoder.extractFreezeFrameBytes(rawResponse, PidDecoder.PID_LTFT_BANK_1, 1, frame)
            ?: return null
        return PidDecoder.fuelTrimFromByte(bytes[0])
    }

    fun decodeFreezeFrameRpm(rawResponse: String, frame: Int = 0x00): Double? {
        val bytes = PidDecoder.extractFreezeFrameBytes(rawResponse, PidDecoder.PID_ENGINE_RPM, 2, frame)
            ?: return null
        return PidDecoder.rpmFromBytes(bytes[0], bytes[1])
    }

    fun decodeFreezeFrameSpeedKmh(rawResponse: String, frame: Int = 0x00): Int? {
        val bytes = PidDecoder.extractFreezeFrameBytes(rawResponse, PidDecoder.PID_VEHICLE_SPEED, 1, frame)
            ?: return null
        return bytes[0]
    }

    /**
     * Decodes a single 2-byte OBD-II DTC pair according to SAE J2012.
     * Returns `null` for `00 00` padding bytes.
     */
    fun decodePair(
        byte1: Int,
        byte2: Int,
        status: DtcStatus = DtcStatus.STORED
    ): DtcCode? {
        val b1 = byte1 and 0xFF
        val b2 = byte2 and 0xFF
        if (b1 == 0 && b2 == 0) return null

        val category = DtcCategory.fromTwoBits(b1 shr 6)
        val digit1 = (b1 shr 4) and 0x03
        val digit2 = b1 and 0x0F
        val digit3 = (b2 shr 4) and 0x0F
        val digit4 = b2 and 0x0F

        val code = "%c%d%X%X%X".format(Locale.US, category.prefix, digit1, digit2, digit3, digit4)
        val knownDescription = lookupDescription(code)
        return DtcCode(
            code = code,
            category = category,
            description = knownDescription ?: "Unknown ${category.label} Trouble Code",
            isKnown = knownDescription != null,
            status = status
        )
    }

    fun lookupDescription(code: String): String? {
        return DtcDictionary.lookupExactDescription(code)
            ?: COMMON_DTC_DESCRIPTIONS[code.trim().uppercase(Locale.US)]
    }

    private fun extractDtcPairsBytes(payloadBytes: List<Int>): List<Int> {
        return when {
            payloadBytes.size == 1 -> emptyList()
            payloadBytes.size % 2 == 1 -> {
                val expectedCount = payloadBytes[0]
                if (expectedCount == 0) {
                    emptyList()
                } else {
                    val availableBytes = payloadBytes.drop(1)
                    val takeBytes = (expectedCount * 2).coerceAtMost(availableBytes.size)
                    availableBytes.take(takeBytes)
                }
            }
            else -> payloadBytes
        }
    }
}

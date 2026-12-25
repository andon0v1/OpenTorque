package com.andon0v.opentorque.obd

enum class IgnitionType(val label: String) {
    SPARK("Spark / Gasoline"),
    COMPRESSION("Compression / Diesel")
}

data class ReadinessMonitor(
    val name: String,
    val supported: Boolean,
    val complete: Boolean
)

data class ReadinessStatus(
    val milOn: Boolean,
    val dtcCount: Int,
    val ignitionType: IgnitionType,
    val monitors: List<ReadinessMonitor>
) {
    val supportedCount: Int
        get() = monitors.count { it.supported }

    val incompleteCount: Int
        get() = monitors.count { it.supported && !it.complete }
}

/**
 * Pure Kotlin decoder for SAE J1979 Mode `0101` (Monitor Status Since DTCs Cleared).
 * Zero Android framework imports.
 *
 * Response format: `41 01 A B C D`
 * - Byte A: bit 7 = MIL on, bits 6..0 = stored DTC count
 * - Byte B: bit 3 = 0 for Spark ignition, 1 for Compression ignition;
 *           bits 0..2 = continuous monitor support, bits 4..6 = continuous monitor incomplete flags
 * - Byte C: non-continuous monitor support bits
 * - Byte D: non-continuous monitor incomplete bits (0 = complete/ready, 1 = incomplete/not ready)
 */
object ReadinessDecoder {

    const val PID_READINESS_STATUS = 0x01

    fun decode(rawResponse: String): ReadinessStatus? {
        val bytes = PidDecoder.extractPidBytes(
            rawResponse = rawResponse,
            expectedService = PidDecoder.SERVICE_CURRENT_DATA_RESPONSE,
            expectedPid = PID_READINESS_STATUS,
            byteCount = 4
        ) ?: return null

        val byteA = bytes[0]
        val byteB = bytes[1]
        val byteC = bytes[2]
        val byteD = bytes[3]

        val milOn = (byteA and 0x80) != 0
        val dtcCount = byteA and 0x7F
        val ignitionType = if ((byteB and 0x08) != 0) {
            IgnitionType.COMPRESSION
        } else {
            IgnitionType.SPARK
        }

        val monitors = mutableListOf(
            decodeBit("Misfire", byteB, supportBit = 0, incompleteBit = 4),
            decodeBit("Fuel System", byteB, supportBit = 1, incompleteBit = 5),
            decodeBit("Components", byteB, supportBit = 2, incompleteBit = 6)
        )

        val nonContinuousSpecs = when (ignitionType) {
            IgnitionType.SPARK -> listOf(
                "Catalyst" to 0,
                "Heated Catalyst" to 1,
                "EVAP System" to 2,
                "Secondary Air" to 3,
                "O2 Sensor" to 5,
                "O2 Heater" to 6,
                "EGR / VVT" to 7
            )

            IgnitionType.COMPRESSION -> listOf(
                "NMHC Catalyst" to 0,
                "NOx / SCR" to 1,
                "Boost Pressure" to 3,
                "Exhaust Gas Sensor" to 5,
                "PM Filter" to 6,
                "EGR / VVT" to 7
            )
        }

        for ((name, bit) in nonContinuousSpecs) {
            val supported = (byteC and (1 shl bit)) != 0
            val incomplete = (byteD and (1 shl bit)) != 0
            monitors.add(
                ReadinessMonitor(
                    name = name,
                    supported = supported,
                    complete = supported && !incomplete
                )
            )
        }

        return ReadinessStatus(
            milOn = milOn,
            dtcCount = dtcCount,
            ignitionType = ignitionType,
            monitors = monitors
        )
    }

    private fun decodeBit(
        name: String,
        byteValue: Int,
        supportBit: Int,
        incompleteBit: Int
    ): ReadinessMonitor {
        val supported = (byteValue and (1 shl supportBit)) != 0
        val incomplete = (byteValue and (1 shl incompleteBit)) != 0
        return ReadinessMonitor(
            name = name,
            supported = supported,
            complete = supported && !incomplete
        )
    }
}

package com.andon0v.opentorque.obd

/**
 * Selectable OBD-II polling cadence mode.
 */
enum class PollingMode(val label: String) {
    ADAPTIVE_TWO_TIER("Adaptive Two-Tier (Recommended)"),
    UNIFORM_ALL("Uniform All-PIDs")
}

/**
 * Built-in OBD-II / ELM327 sensors classified into Fast Tier vs Slow Tier.
 */
enum class PollingSensor(
    val pid: Int?,
    val isFastTier: Boolean
) {
    // Fast Tier — polled every cycle when supported & active
    RPM(PidDecoder.PID_ENGINE_RPM, isFastTier = true),
    SPEED(PidDecoder.PID_VEHICLE_SPEED, isFastTier = true),
    MAP(PidDecoder.PID_INTAKE_MAP, isFastTier = true),
    THROTTLE(PidDecoder.PID_THROTTLE_POS, isFastTier = true),
    MAF(PidDecoder.PID_MAF_RATE, isFastTier = true),
    TIMING_ADVANCE(PidDecoder.PID_TIMING_ADVANCE, isFastTier = true),
    WIDEBAND_O2(PidDecoder.PID_O2_B1S1_WIDEBAND, isFastTier = true),

    // Slow Tier — thermal, fuel trims, narrowband O2, ambient baro & adapter voltage
    COOLANT(PidDecoder.PID_COOLANT_TEMP, isFastTier = false),
    INTAKE_TEMP(PidDecoder.PID_INTAKE_AIR_TEMP, isFastTier = false),
    ENGINE_LOAD(PidDecoder.PID_ENGINE_LOAD, isFastTier = false),
    STFT_B1(PidDecoder.PID_STFT_BANK_1, isFastTier = false),
    LTFT_B1(PidDecoder.PID_LTFT_BANK_1, isFastTier = false),
    O2_B1S1_NB(PidDecoder.PID_O2_B1S1_NARROWBAND, isFastTier = false),
    O2_B1S2_NB(PidDecoder.PID_O2_B1S2_NARROWBAND, isFastTier = false),
    BARO(PidDecoder.PID_BAROMETRIC_PRESSURE, isFastTier = false),
    BATTERY_VOLTAGE(null, isFastTier = false);

    companion object {
        val FAST_TIER: List<PollingSensor> = entries.filter { it.isFastTier }
        val SLOW_TIER: List<PollingSensor> = entries.filter { !it.isFastTier }
    }
}

/**
 * Planned sensor set for a single polling cycle.
 */
data class PollCyclePlan(
    val fastSensors: List<PollingSensor>,
    val slowSensors: List<PollingSensor>,
    val fastCustomPids: List<CustomPidDefinition> = emptyList(),
    val isSeedPass: Boolean = false
)

/**
 * Pure Kotlin two-tier interleaved PID scheduler with zero Android framework dependencies.
 *
 * - On the initial seed pass after connect, schedules all active Fast + Slow sensors once so every
 *   dashboard card populates immediately.
 * - Thereafter in [PollingMode.ADAPTIVE_TWO_TIER], schedules all active Fast-Tier PIDs (and fast
 *   custom PIDs) every cycle plus at most **1 rotating Slow-Tier sensor per cycle** (round-robin).
 * - In [PollingMode.UNIFORM_ALL], schedules all active Fast + Slow sensors every cycle.
 */
class PollingScheduler(
    var mode: PollingMode = PollingMode.ADAPTIVE_TWO_TIER
) {
    private var hasCompletedSeedPass: Boolean = false
    private var slowCursor: Int = 0

    // Smoothed effective Fast-tier refresh rate (Hz)
    private var lastCycleTimestampMs: Long? = null
    private var smoothedHz: Double = 0.0

    val currentRefreshHz: Double
        get() = smoothedHz

    fun reset() {
        hasCompletedSeedPass = false
        slowCursor = 0
        lastCycleTimestampMs = null
        smoothedHz = 0.0
    }

    /**
     * Records completion of a polling cycle at monotonic [nowMs] and returns the smoothed
     * effective Fast-tier refresh rate in Hz.
     */
    fun recordCycleCompleted(nowMs: Long = System.nanoTime() / NANOS_PER_MS): Double {
        val prev = lastCycleTimestampMs
        lastCycleTimestampMs = nowMs
        if (prev != null) {
            val dtMs = (nowMs - prev).coerceAtLeast(1L)
            val instantHz = (1_000.0 / dtMs.toDouble()).coerceIn(0.1, 60.0)
            smoothedHz = if (smoothedHz <= 0.0) {
                instantHz
            } else {
                smoothedHz * 0.7 + instantHz * 0.3
            }
        }
        return smoothedHz
    }

    fun nextCycle(
        supportedPids: Set<Int>,
        customPids: List<CustomPidDefinition> = emptyList(),
        activeFilter: Set<PollingSensor>? = null
    ): PollCyclePlan {
        val activeFast = PollingSensor.FAST_TIER.filter { sensor ->
            isSensorEligible(sensor, supportedPids, activeFilter)
        }
        val activeSlow = PollingSensor.SLOW_TIER.filter { sensor ->
            isSensorEligible(sensor, supportedPids, activeFilter)
        }

        if (!hasCompletedSeedPass) {
            hasCompletedSeedPass = true
            return PollCyclePlan(
                fastSensors = activeFast,
                slowSensors = activeSlow,
                fastCustomPids = customPids,
                isSeedPass = true
            )
        }

        return when (mode) {
            PollingMode.UNIFORM_ALL -> PollCyclePlan(
                fastSensors = activeFast,
                slowSensors = activeSlow,
                fastCustomPids = customPids,
                isSeedPass = false
            )

            PollingMode.ADAPTIVE_TWO_TIER -> {
                val slowForTick = if (activeSlow.isNotEmpty()) {
                    val idx = slowCursor % activeSlow.size
                    slowCursor = (idx + 1) % activeSlow.size
                    listOf(activeSlow[idx])
                } else {
                    emptyList()
                }
                PollCyclePlan(
                    fastSensors = activeFast,
                    slowSensors = slowForTick,
                    fastCustomPids = customPids,
                    isSeedPass = false
                )
            }
        }
    }

    private fun isSensorEligible(
        sensor: PollingSensor,
        supportedPids: Set<Int>,
        activeFilter: Set<PollingSensor>?
    ): Boolean {
        if (activeFilter != null && sensor !in activeFilter) return false
        val pid = sensor.pid ?: return true // ATRV is always available on ELM327
        return supportedPids.isEmpty() || pid in supportedPids
    }

    companion object {
        private const val NANOS_PER_MS = 1_000_000L
    }
}

package com.andon0v.opentorque.obd

/**
 * Execution state for a performance acceleration or roll-on timer.
 */
enum class TimerState(val label: String) {
    IDLE("Waiting"),
    READY("Ready"),
    RUNNING("Running"),
    COMPLETED("Done"),
    ABORTED("Aborted")
}

/**
 * Result of a completed 0–100 km/h (or 0–60 mph) acceleration run.
 */
data class ZeroToTargetResult(
    val label: String,
    val targetKmh: Double,
    val elapsedSeconds: Double,
    val split60KmhSeconds: Double?,
    val peakRpm: Double?,
    val peakBoostBar: Double?
)

/**
 * Result of a completed 80–120 km/h (or 50–75 mph) roll-on acceleration run.
 */
data class RollOnResult(
    val label: String,
    val startKmh: Double,
    val targetKmh: Double,
    val elapsedSeconds: Double,
    val peakRpm: Double?,
    val peakBoostBar: Double?
)

/**
 * Immutable UI snapshot emitted by [PerformanceTimerEngine] on each telemetry tick.
 */
data class PerformanceTimerSnapshot(
    val speedUnit: SpeedUnit = SpeedUnit.KMH,
    val zeroToTargetLabel: String = "0–100 km/h",
    val zeroToTargetState: TimerState = TimerState.IDLE,
    val zeroToTargetElapsedSeconds: Double = 0.0,
    val zeroToTargetSplitSeconds: Double? = null,
    val lastZeroToTarget: ZeroToTargetResult? = null,
    val bestZeroToTarget: ZeroToTargetResult? = null,
    val zeroToTargetHint: String = "Come to a full stop (1.0s) to arm",
    val rollOnLabel: String = "80–120 km/h",
    val rollOnState: TimerState = TimerState.IDLE,
    val rollOnElapsedSeconds: Double = 0.0,
    val lastRollOn: RollOnResult? = null,
    val bestRollOn: RollOnResult? = null,
    val rollOnHint: String = "Drop below 78 km/h to arm"
)

/**
 * Pure-Kotlin acceleration performance timer engine with zero Android framework dependencies.
 *
 * Driven by monotonic [elapsedMs] and canonical SAE `speedKmh`:
 * - **0–100 km/h (or 0–60 mph = 96.56 km/h when [SpeedUnit.MPH])**:
 *   - Arms to [TimerState.READY] after remaining stationary (`<= 0.5 km/h`) for >= 1000ms.
 *   - Starts on upward motion (`> 1.0 km/h`) using linear timestamp interpolation across start,
 *     `60 km/h` split, and target speed crossings.
 *   - Aborts on significant deceleration or elapsed time > 35s.
 * - **80–120 km/h (or 50–75 mph = 80.47–120.70 km/h when [SpeedUnit.MPH]) Roll-On Timer**:
 *   - Arms below `78.0 km/h`.
 *   - Starts interpolated clock crossing `startKmh` upward and finishes at `targetKmh`.
 *   - Aborts if speed drops `< 78.0 km/h` or exceeds 25s.
 */
class PerformanceTimerEngine(
    initialSpeedUnit: SpeedUnit = SpeedUnit.KMH
) {
    private var speedUnit: SpeedUnit = initialSpeedUnit

    // Previous sample for linear crossing interpolation
    private var prevElapsedMs: Long? = null
    private var prevSpeedKmh: Double? = null

    // 0-100 / 0-60 state
    private var zeroState: TimerState = TimerState.IDLE
    private var stationarySinceMs: Long? = null
    private var zeroStartMs: Double = 0.0
    private var zeroElapsedSec: Double = 0.0
    private var zeroSplit60Sec: Double? = null
    private var zeroPeakSpeedKmh: Double = 0.0
    private var zeroPeakRpm: Double? = null
    private var zeroPeakBoostBar: Double? = null
    private var zeroHint: String = DEFAULT_ZERO_HINT
    private var lastZeroResult: ZeroToTargetResult? = null
    private var bestZeroResult: ZeroToTargetResult? = null

    // 80-120 / 50-75 roll-on state
    private var rollState: TimerState = TimerState.IDLE
    private var rollStartMs: Double = 0.0
    private var rollElapsedSec: Double = 0.0
    private var rollPeakRpm: Double? = null
    private var rollPeakBoostBar: Double? = null
    private var rollHint: String = defaultRollHint(initialSpeedUnit)
    private var lastRollResult: RollOnResult? = null
    private var bestRollResult: RollOnResult? = null

    fun setSpeedUnit(unit: SpeedUnit): PerformanceTimerSnapshot {
        if (speedUnit != unit) {
            speedUnit = unit
            reset()
        }
        return snapshot()
    }

    fun reset(): PerformanceTimerSnapshot {
        prevElapsedMs = null
        prevSpeedKmh = null

        zeroState = TimerState.IDLE
        stationarySinceMs = null
        zeroStartMs = 0.0
        zeroElapsedSec = 0.0
        zeroSplit60Sec = null
        zeroPeakSpeedKmh = 0.0
        zeroPeakRpm = null
        zeroPeakBoostBar = null
        zeroHint = DEFAULT_ZERO_HINT
        lastZeroResult = null
        bestZeroResult = null

        rollState = TimerState.IDLE
        rollStartMs = 0.0
        rollElapsedSec = 0.0
        rollPeakRpm = null
        rollPeakBoostBar = null
        rollHint = defaultRollHint(speedUnit)
        lastRollResult = null
        bestRollResult = null

        return snapshot()
    }

    fun update(
        elapsedMs: Long,
        speedKmh: Double?,
        rpm: Double? = null,
        boostBar: Double? = null
    ): PerformanceTimerSnapshot {
        if (speedKmh == null || speedKmh.isNaN() || speedKmh < 0.0) {
            return snapshot()
        }
        val prevTime = prevElapsedMs
        if (prevTime != null && elapsedMs < prevTime) {
            // Ignore non-monotonic timestamps cleanly.
            return snapshot()
        }

        updateZeroToTarget(elapsedMs, speedKmh, rpm, boostBar)
        updateRollOn(elapsedMs, speedKmh, rpm, boostBar)

        prevElapsedMs = elapsedMs
        prevSpeedKmh = speedKmh

        return snapshot()
    }

    fun snapshot(): PerformanceTimerSnapshot = PerformanceTimerSnapshot(
        speedUnit = speedUnit,
        zeroToTargetLabel = zeroLabel(speedUnit),
        zeroToTargetState = zeroState,
        zeroToTargetElapsedSeconds = zeroElapsedSec,
        zeroToTargetSplitSeconds = zeroSplit60Sec,
        lastZeroToTarget = lastZeroResult,
        bestZeroToTarget = bestZeroResult,
        zeroToTargetHint = zeroHint,
        rollOnLabel = rollOnLabel(speedUnit),
        rollOnState = rollState,
        rollOnElapsedSeconds = rollElapsedSec,
        lastRollOn = lastRollResult,
        bestRollOn = bestRollResult,
        rollOnHint = rollHint
    )

    private fun updateZeroToTarget(
        elapsedMs: Long,
        speedKmh: Double,
        rpm: Double?,
        boostBar: Double?
    ) {
        val targetKmh = zeroTargetKmh(speedUnit)
        val label = zeroLabel(speedUnit)

        when (zeroState) {
            TimerState.IDLE, TimerState.COMPLETED, TimerState.ABORTED -> {
                if (speedKmh <= STATIONARY_THRESHOLD_KMH) {
                    val since = stationarySinceMs ?: elapsedMs.also { stationarySinceMs = it }
                    val heldMs = elapsedMs - since
                    if (heldMs >= ARM_STATIONARY_DURATION_MS) {
                        zeroState = TimerState.READY
                        zeroElapsedSec = 0.0
                        zeroSplit60Sec = null
                        zeroHint = "Armed — launch to start $label"
                    } else {
                        val remainingSec = (ARM_STATIONARY_DURATION_MS - heldMs) / 1000.0
                        zeroHint = "Hold stop (${"%.1f".format(remainingSec)}s) to arm"
                    }
                } else {
                    stationarySinceMs = null
                    if (zeroState == TimerState.IDLE) {
                        zeroHint = DEFAULT_ZERO_HINT
                    }
                }
            }

            TimerState.READY -> {
                if (speedKmh > LAUNCH_TRIGGER_KMH) {
                    val pTime = prevElapsedMs
                    val pSpeed = prevSpeedKmh
                    zeroStartMs = if (pTime != null && pSpeed != null && pSpeed <= LAUNCH_TRIGGER_KMH) {
                        interpolateCrossingMs(pTime, pSpeed, elapsedMs, speedKmh, LAUNCH_TRIGGER_KMH)
                    } else {
                        elapsedMs.toDouble()
                    }
                    zeroState = TimerState.RUNNING
                    zeroElapsedSec = ((elapsedMs - zeroStartMs) / 1000.0).coerceAtLeast(0.0)
                    zeroSplit60Sec = null
                    zeroPeakSpeedKmh = speedKmh
                    zeroPeakRpm = rpm
                    zeroPeakBoostBar = boostBar
                    zeroHint = "Accelerating to $label…"

                    evaluateZeroRunningProgress(
                        elapsedMs = elapsedMs,
                        speedKmh = speedKmh,
                        targetKmh = targetKmh,
                        label = label
                    )
                } else {
                    zeroHint = "Armed — launch to start $label"
                }
            }

            TimerState.RUNNING -> {
                zeroPeakRpm = maxNullable(zeroPeakRpm, rpm)
                zeroPeakBoostBar = maxNullable(zeroPeakBoostBar, boostBar)
                evaluateZeroRunningProgress(
                    elapsedMs = elapsedMs,
                    speedKmh = speedKmh,
                    targetKmh = targetKmh,
                    label = label
                )
            }
        }
    }

    private fun evaluateZeroRunningProgress(
        elapsedMs: Long,
        speedKmh: Double,
        targetKmh: Double,
        label: String
    ) {
        val pTime = prevElapsedMs
        val pSpeed = prevSpeedKmh

        // Record 60 km/h intermediate split once crossed.
        if (zeroSplit60Sec == null && speedKmh >= SPLIT_60_KMH) {
            val splitCrossingMs = if (pTime != null && pSpeed != null && pSpeed < SPLIT_60_KMH) {
                interpolateCrossingMs(pTime, pSpeed, elapsedMs, speedKmh, SPLIT_60_KMH)
            } else {
                elapsedMs.toDouble()
            }
            zeroSplit60Sec = ((splitCrossingMs - zeroStartMs) / 1000.0).coerceAtLeast(0.0)
        }

        // Check target finish crossing before timeout/deceleration checks.
        if (speedKmh >= targetKmh) {
            val finishMs = if (pTime != null && pSpeed != null && pSpeed < targetKmh) {
                interpolateCrossingMs(pTime, pSpeed, elapsedMs, speedKmh, targetKmh)
            } else {
                elapsedMs.toDouble()
            }
            val totalSec = ((finishMs - zeroStartMs) / 1000.0).coerceAtLeast(0.0)
            if (totalSec > ZERO_MAX_DURATION_SECONDS) {
                abortZeroRun("Aborted (> ${ZERO_MAX_DURATION_SECONDS.toInt()}s)")
            } else {
                val result = ZeroToTargetResult(
                    label = label,
                    targetKmh = targetKmh,
                    elapsedSeconds = totalSec,
                    split60KmhSeconds = zeroSplit60Sec,
                    peakRpm = zeroPeakRpm,
                    peakBoostBar = zeroPeakBoostBar
                )
                zeroState = TimerState.COMPLETED
                zeroElapsedSec = totalSec
                lastZeroResult = result
                val currentBest = bestZeroResult
                if (currentBest == null || result.elapsedSeconds < currentBest.elapsedSeconds) {
                    bestZeroResult = result
                }
                stationarySinceMs = null
                zeroHint = "Completed in ${"%.2f".format(totalSec)}s — stop to re-arm"
            }
            return
        }

        val currentElapsedSec = ((elapsedMs - zeroStartMs) / 1000.0).coerceAtLeast(0.0)
        zeroElapsedSec = currentElapsedSec

        // Abort on timeout (> 35s).
        if (currentElapsedSec > ZERO_MAX_DURATION_SECONDS) {
            abortZeroRun("Aborted (> ${ZERO_MAX_DURATION_SECONDS.toInt()}s)")
            return
        }

        // Abort on significant deceleration or coming back to a stop.
        if (speedKmh <= STATIONARY_THRESHOLD_KMH || speedKmh < zeroPeakSpeedKmh - ZERO_DECEL_ABORT_KMH) {
            abortZeroRun("Aborted (deceleration)")
            if (speedKmh <= STATIONARY_THRESHOLD_KMH) {
                stationarySinceMs = elapsedMs
            }
            return
        }

        if (speedKmh > zeroPeakSpeedKmh) {
            zeroPeakSpeedKmh = speedKmh
        }
    }

    private fun abortZeroRun(reason: String) {
        zeroState = TimerState.ABORTED
        stationarySinceMs = null
        zeroHint = "$reason — stop to re-arm"
    }

    private fun updateRollOn(
        elapsedMs: Long,
        speedKmh: Double,
        rpm: Double?,
        boostBar: Double?
    ) {
        val startKmh = rollOnStartKmh(speedUnit)
        val targetKmh = rollOnTargetKmh(speedUnit)
        val label = rollOnLabel(speedUnit)
        val pTime = prevElapsedMs
        val pSpeed = prevSpeedKmh

        when (rollState) {
            TimerState.IDLE, TimerState.COMPLETED, TimerState.ABORTED -> {
                if (speedKmh < ROLL_ARM_BELOW_KMH) {
                    rollState = TimerState.READY
                    rollElapsedSec = 0.0
                    rollHint = "Armed — accelerate past ${rollStartDisplay(speedUnit)}"
                } else if (rollState == TimerState.IDLE) {
                    rollHint = defaultRollHint(speedUnit)
                }
            }

            TimerState.READY -> {
                if (speedKmh >= startKmh) {
                    rollStartMs = if (pTime != null && pSpeed != null && pSpeed < startKmh) {
                        interpolateCrossingMs(pTime, pSpeed, elapsedMs, speedKmh, startKmh)
                    } else {
                        elapsedMs.toDouble()
                    }
                    rollState = TimerState.RUNNING
                    rollElapsedSec = ((elapsedMs - rollStartMs) / 1000.0).coerceAtLeast(0.0)
                    rollPeakRpm = rpm
                    rollPeakBoostBar = boostBar
                    rollHint = "Timing $label…"

                    evaluateRollOnProgress(
                        elapsedMs = elapsedMs,
                        speedKmh = speedKmh,
                        startKmh = startKmh,
                        targetKmh = targetKmh,
                        label = label
                    )
                } else {
                    rollHint = "Armed — accelerate past ${rollStartDisplay(speedUnit)}"
                }
            }

            TimerState.RUNNING -> {
                rollPeakRpm = maxNullable(rollPeakRpm, rpm)
                rollPeakBoostBar = maxNullable(rollPeakBoostBar, boostBar)
                evaluateRollOnProgress(
                    elapsedMs = elapsedMs,
                    speedKmh = speedKmh,
                    startKmh = startKmh,
                    targetKmh = targetKmh,
                    label = label
                )
            }
        }
    }

    private fun evaluateRollOnProgress(
        elapsedMs: Long,
        speedKmh: Double,
        startKmh: Double,
        targetKmh: Double,
        label: String
    ) {
        val pTime = prevElapsedMs
        val pSpeed = prevSpeedKmh

        if (speedKmh >= targetKmh) {
            val finishMs = if (pTime != null && pSpeed != null && pSpeed < targetKmh) {
                interpolateCrossingMs(pTime, pSpeed, elapsedMs, speedKmh, targetKmh)
            } else {
                elapsedMs.toDouble()
            }
            val totalSec = ((finishMs - rollStartMs) / 1000.0).coerceAtLeast(0.0)
            if (totalSec > ROLL_MAX_DURATION_SECONDS) {
                rollState = TimerState.ABORTED
                rollHint = "Aborted (> ${ROLL_MAX_DURATION_SECONDS.toInt()}s)"
            } else {
                val result = RollOnResult(
                    label = label,
                    startKmh = startKmh,
                    targetKmh = targetKmh,
                    elapsedSeconds = totalSec,
                    peakRpm = rollPeakRpm,
                    peakBoostBar = rollPeakBoostBar
                )
                rollState = TimerState.COMPLETED
                rollElapsedSec = totalSec
                lastRollResult = result
                val currentBest = bestRollResult
                if (currentBest == null || result.elapsedSeconds < currentBest.elapsedSeconds) {
                    bestRollResult = result
                }
                rollHint = "Completed in ${"%.2f".format(totalSec)}s — drop below 78 km/h to re-arm"
            }
            return
        }

        val currentElapsedSec = ((elapsedMs - rollStartMs) / 1000.0).coerceAtLeast(0.0)
        rollElapsedSec = currentElapsedSec

        if (speedKmh < ROLL_ARM_BELOW_KMH) {
            rollState = TimerState.ABORTED
            rollHint = "Aborted (< 78 km/h)"
            return
        }

        if (currentElapsedSec > ROLL_MAX_DURATION_SECONDS) {
            rollState = TimerState.ABORTED
            rollHint = "Aborted (> ${ROLL_MAX_DURATION_SECONDS.toInt()}s)"
        }
    }

    companion object {
        const val STATIONARY_THRESHOLD_KMH = 0.5
        const val ARM_STATIONARY_DURATION_MS = 1_000L
        const val LAUNCH_TRIGGER_KMH = 1.0
        const val SPLIT_60_KMH = 60.0
        const val ZERO_TARGET_KMH = 100.0
        const val ZERO_TARGET_MPH_IN_KMH = 96.56
        const val ZERO_DECEL_ABORT_KMH = 5.0
        const val ZERO_MAX_DURATION_SECONDS = 35.0

        const val ROLL_ARM_BELOW_KMH = 78.0
        const val ROLL_START_KMH = 80.0
        const val ROLL_TARGET_KMH = 120.0
        const val ROLL_START_MPH_IN_KMH = 80.4672 // 50 mph
        const val ROLL_TARGET_MPH_IN_KMH = 120.7008 // 75 mph
        const val ROLL_MAX_DURATION_SECONDS = 25.0

        private const val DEFAULT_ZERO_HINT = "Come to a full stop (1.0s) to arm"

        fun zeroTargetKmh(unit: SpeedUnit): Double =
            if (unit == SpeedUnit.MPH) ZERO_TARGET_MPH_IN_KMH else ZERO_TARGET_KMH

        fun zeroLabel(unit: SpeedUnit): String =
            if (unit == SpeedUnit.MPH) "0–60 mph" else "0–100 km/h"

        fun rollOnStartKmh(unit: SpeedUnit): Double =
            if (unit == SpeedUnit.MPH) ROLL_START_MPH_IN_KMH else ROLL_START_KMH

        fun rollOnTargetKmh(unit: SpeedUnit): Double =
            if (unit == SpeedUnit.MPH) ROLL_TARGET_MPH_IN_KMH else ROLL_TARGET_KMH

        fun rollOnLabel(unit: SpeedUnit): String =
            if (unit == SpeedUnit.MPH) "50–75 mph" else "80–120 km/h"

        private fun rollStartDisplay(unit: SpeedUnit): String =
            if (unit == SpeedUnit.MPH) "50 mph" else "80 km/h"

        private fun defaultRollHint(unit: SpeedUnit): String =
            if (unit == SpeedUnit.MPH) "Drop below 48 mph (78 km/h) to arm" else "Drop below 78 km/h to arm"

        /**
         * Linearly interpolates the exact millisecond timestamp at which speed crossed [targetSpeed]
         * between `(t0, v0)` and `(t1, v1)`.
         */
        fun interpolateCrossingMs(
            t0: Long,
            v0: Double,
            t1: Long,
            v1: Double,
            targetSpeed: Double
        ): Double {
            if (t1 <= t0 || v1 <= v0) return t1.toDouble()
            val fraction = ((targetSpeed - v0) / (v1 - v0)).coerceIn(0.0, 1.0)
            return t0 + fraction * (t1 - t0)
        }

        private fun maxNullable(a: Double?, b: Double?): Double? = when {
            a == null -> b
            b == null -> a
            else -> maxOf(a, b)
        }
    }
}

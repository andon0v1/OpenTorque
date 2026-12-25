package com.andon0v.opentorque.obd

import kotlin.math.abs

enum class AlertLevel {
    NORMAL,
    WARNING,
    CRITICAL
}

data class TelemetryThresholds(
    val coolantWarnC: Int = 95,
    val coolantCriticalC: Int = 102,
    val voltageLowWarnV: Double = 12.2,
    val voltageLowCriticalV: Double = 11.6,
    val voltageHighWarnV: Double = 14.8,
    val voltageHighCriticalV: Double = 15.2,
    val engineLoadWarnPct: Double = 75.0,
    val engineLoadCriticalPct: Double = 90.0,
    val fuelTrimAbsWarnPct: Double = 10.0,
    val fuelTrimAbsCriticalPct: Double = 18.0
)

/**
 * Pure Kotlin evaluator classifying live telemetry readings against configurable thresholds.
 */
object ThresholdEvaluator {

    fun evaluateCoolant(tempC: Int?, thresholds: TelemetryThresholds): AlertLevel {
        if (tempC == null) return AlertLevel.NORMAL
        return when {
            tempC >= thresholds.coolantCriticalC -> AlertLevel.CRITICAL
            tempC >= thresholds.coolantWarnC -> AlertLevel.WARNING
            else -> AlertLevel.NORMAL
        }
    }

    fun evaluateVoltage(voltageV: Double?, thresholds: TelemetryThresholds): AlertLevel {
        if (voltageV == null) return AlertLevel.NORMAL
        return when {
            voltageV <= thresholds.voltageLowCriticalV || voltageV >= thresholds.voltageHighCriticalV -> AlertLevel.CRITICAL
            voltageV <= thresholds.voltageLowWarnV || voltageV >= thresholds.voltageHighWarnV -> AlertLevel.WARNING
            else -> AlertLevel.NORMAL
        }
    }

    fun evaluateEngineLoad(loadPct: Double?, thresholds: TelemetryThresholds): AlertLevel {
        if (loadPct == null) return AlertLevel.NORMAL
        return when {
            loadPct >= thresholds.engineLoadCriticalPct -> AlertLevel.CRITICAL
            loadPct >= thresholds.engineLoadWarnPct -> AlertLevel.WARNING
            else -> AlertLevel.NORMAL
        }
    }

    fun evaluateFuelTrim(trimPct: Double?, thresholds: TelemetryThresholds): AlertLevel {
        if (trimPct == null) return AlertLevel.NORMAL
        val mag = abs(trimPct)
        return when {
            mag >= thresholds.fuelTrimAbsCriticalPct -> AlertLevel.CRITICAL
            mag >= thresholds.fuelTrimAbsWarnPct -> AlertLevel.WARNING
            else -> AlertLevel.NORMAL
        }
    }

    fun maxLevel(vararg levels: AlertLevel): AlertLevel {
        return when {
            levels.any { it == AlertLevel.CRITICAL } -> AlertLevel.CRITICAL
            levels.any { it == AlertLevel.WARNING } -> AlertLevel.WARNING
            else -> AlertLevel.NORMAL
        }
    }
}

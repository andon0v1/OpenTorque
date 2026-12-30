package com.andon0v.opentorque.obd

import kotlin.math.roundToInt

/**
 * Downsampled telemetry series for in-app trip replay charts.
 */
data class TripReplaySeries(
    val speedKmh: List<Float> = emptyList(),
    val rpm: List<Float> = emptyList(),
    val coolantC: List<Float> = emptyList(),
    val boostBar: List<Float> = emptyList(),
    val measuredAfr: List<Float> = emptyList()
)

/**
 * Aggregated metrics and downsampled replay curves parsed from an OpenTorque trip CSV file.
 */
data class TripSummary(
    val startTimestampIso: String? = null,
    val durationMs: Long = 0L,
    val movingTimeMs: Long = 0L,
    val stationaryTimeMs: Long = 0L,
    val distanceKm: Double = 0.0,
    val averageSpeedKmh: Double = 0.0,
    val maxSpeedKmh: Int? = null,
    val maxRpm: Double? = null,
    val maxCoolantC: Int? = null,
    val maxBoostBar: Double? = null,
    val minVacuumBar: Double? = null,
    val minBatteryVoltageV: Double? = null,
    val averageFuelEconomyLPer100Km: Double? = null,
    val sampleCount: Int = 0,
    val series: TripReplaySeries = TripReplaySeries()
)

/**
 * Pure Kotlin CSV analyzer for saved OpenTorque trip logs.
 * Handles both current v0.7/v0.8 schemas and legacy 12-column CSV logs with zero Android imports.
 */
object TripCsvAnalyzer {

    const val DEFAULT_MAX_CHART_POINTS = 150
    private const val MAX_DELTA_MS = 30_000L

    fun analyze(
        csvContent: String,
        maxChartPoints: Int = DEFAULT_MAX_CHART_POINTS
    ): TripSummary {
        val lines = csvContent
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()

        if (lines.size < 2) {
            return TripSummary()
        }

        val headerColumns = lines.first().split(",").mapIndexed { index, col ->
            col.trim().lowercase() to index
        }.toMap()

        val idxTimestamp = headerColumns["timestamp_iso"] ?: 0
        val idxElapsed = headerColumns["elapsed_ms"] ?: 1
        val idxVoltage = headerColumns["voltage_v"]
        val idxRpm = headerColumns["rpm"]
        val idxSpeed = headerColumns["speed_kmh"]
        val idxCoolant = headerColumns["coolant_c"]
        val idxBoost = headerColumns["boost_vacuum_bar"] ?: headerColumns["boost_bar"]
        val idxAfr = headerColumns["measured_afr"]
        val idxInstFuel = headerColumns["inst_fuel_l100km"]
        val idxAvgFuel = headerColumns["avg_fuel_l100km"]
        val idxMoving = headerColumns["moving_time_ms"]
        val idxStationary = headerColumns["stationary_time_ms"]

        var startIso: String? = null
        var firstElapsedMs: Long? = null
        var lastElapsedMs: Long? = null
        var prevElapsedMs: Long? = null

        var integratedMovingMs = 0L
        var integratedStationaryMs = 0L
        var csvMaxMovingMs: Long? = null
        var csvMaxStationaryMs: Long? = null
        var distanceKm = 0.0

        var speedSum = 0.0
        var speedCount = 0
        var maxSpeed: Int? = null
        var maxRpm: Double? = null
        var maxCoolant: Int? = null
        var maxBoost: Double? = null
        var minVacuum: Double? = null
        var minVoltage: Double? = null

        var lastNonZeroAvgFuel: Double? = null
        var instFuelSum = 0.0
        var instFuelCount = 0

        val rawSpeed = ArrayList<Float>(lines.size)
        val rawRpm = ArrayList<Float>(lines.size)
        val rawCoolant = ArrayList<Float>(lines.size)
        val rawBoost = ArrayList<Float>(lines.size)
        val rawAfr = ArrayList<Float>(lines.size)

        var sampleCount = 0

        for (i in 1 until lines.size) {
            val cols = lines[i].split(",")
            if (cols.size < 2) continue
            sampleCount++

            val ts = cols.getOrNull(idxTimestamp)?.trim()?.takeIf { it.isNotEmpty() }
            if (startIso == null && ts != null) startIso = ts

            val elapsedMs = cols.getOrNull(idxElapsed)?.trim()?.toLongOrNull()
            if (elapsedMs != null) {
                if (firstElapsedMs == null) firstElapsedMs = elapsedMs
                lastElapsedMs = elapsedMs
            }

            val dtMs = if (elapsedMs != null && prevElapsedMs != null) {
                (elapsedMs - prevElapsedMs).coerceIn(0L, MAX_DELTA_MS)
            } else {
                0L
            }
            if (elapsedMs != null) prevElapsedMs = elapsedMs

            val speedKmh = idxSpeed?.let { cols.getOrNull(it)?.trim()?.toIntOrNull() }
            if (speedKmh != null) {
                speedSum += speedKmh
                speedCount++
                if (maxSpeed == null || speedKmh > maxSpeed) maxSpeed = speedKmh
                rawSpeed.add(speedKmh.toFloat())

                if (dtMs > 0L) {
                    if (speedKmh > 0) {
                        integratedMovingMs += dtMs
                        distanceKm += (speedKmh / 3600.0) * (dtMs / 1000.0)
                    } else {
                        integratedStationaryMs += dtMs
                    }
                }
            }

            val rpm = idxRpm?.let { cols.getOrNull(it)?.trim()?.toDoubleOrNull() }
            if (rpm != null) {
                if (maxRpm == null || rpm > maxRpm) maxRpm = rpm
                rawRpm.add(rpm.toFloat())
            }

            val coolant = idxCoolant?.let { cols.getOrNull(it)?.trim()?.toIntOrNull() }
            if (coolant != null) {
                if (maxCoolant == null || coolant > maxCoolant) maxCoolant = coolant
                rawCoolant.add(coolant.toFloat())
            }

            val voltage = idxVoltage?.let { cols.getOrNull(it)?.trim()?.toDoubleOrNull() }
            if (voltage != null && voltage > 0.0) {
                if (minVoltage == null || voltage < minVoltage) minVoltage = voltage
            }

            val boost = idxBoost?.let { cols.getOrNull(it)?.trim()?.toDoubleOrNull() }
            if (boost != null) {
                if (maxBoost == null || boost > maxBoost) maxBoost = boost
                if (minVacuum == null || boost < minVacuum) minVacuum = boost
                rawBoost.add(boost.toFloat())
            }

            val afr = idxAfr?.let { cols.getOrNull(it)?.trim()?.toDoubleOrNull() }
            if (afr != null) {
                rawAfr.add(afr.toFloat())
            }

            val avgFuel = idxAvgFuel?.let { cols.getOrNull(it)?.trim()?.toDoubleOrNull() }
            if (avgFuel != null && avgFuel > 0.0) {
                lastNonZeroAvgFuel = avgFuel
            }

            val instFuel = idxInstFuel?.let { cols.getOrNull(it)?.trim()?.toDoubleOrNull() }
            if (instFuel != null && instFuel > 0.0) {
                instFuelSum += instFuel
                instFuelCount++
            }

            val movingCsv = idxMoving?.let { cols.getOrNull(it)?.trim()?.toLongOrNull() }
            if (movingCsv != null) {
                csvMaxMovingMs = maxOf(csvMaxMovingMs ?: 0L, movingCsv)
            }
            val stationaryCsv = idxStationary?.let { cols.getOrNull(it)?.trim()?.toLongOrNull() }
            if (stationaryCsv != null) {
                csvMaxStationaryMs = maxOf(csvMaxStationaryMs ?: 0L, stationaryCsv)
            }
        }

        val durationMs = if (firstElapsedMs != null && lastElapsedMs != null && lastElapsedMs >= firstElapsedMs) {
            lastElapsedMs - firstElapsedMs
        } else {
            0L
        }

        val finalMovingMs = if (csvMaxMovingMs != null && (csvMaxMovingMs > 0L || (csvMaxStationaryMs ?: 0L) > 0L)) {
            csvMaxMovingMs
        } else {
            integratedMovingMs
        }
        val finalStationaryMs = if (csvMaxStationaryMs != null && (csvMaxStationaryMs > 0L || (csvMaxMovingMs ?: 0L) > 0L)) {
            csvMaxStationaryMs
        } else {
            integratedStationaryMs
        }

        val avgSpeedKmh = when {
            durationMs > 0L && distanceKm > 0.0 -> distanceKm / (durationMs / 3_600_000.0)
            speedCount > 0 -> speedSum / speedCount
            else -> 0.0
        }

        val avgFuelEconomy = lastNonZeroAvgFuel
            ?: if (instFuelCount > 0) instFuelSum / instFuelCount else null

        val cap = maxChartPoints.coerceAtLeast(2)
        return TripSummary(
            startTimestampIso = startIso,
            durationMs = durationMs,
            movingTimeMs = finalMovingMs,
            stationaryTimeMs = finalStationaryMs,
            distanceKm = distanceKm,
            averageSpeedKmh = avgSpeedKmh,
            maxSpeedKmh = maxSpeed,
            maxRpm = maxRpm,
            maxCoolantC = maxCoolant,
            maxBoostBar = maxBoost,
            minVacuumBar = minVacuum,
            minBatteryVoltageV = minVoltage,
            averageFuelEconomyLPer100Km = avgFuelEconomy,
            sampleCount = sampleCount,
            series = TripReplaySeries(
                speedKmh = downsample(rawSpeed, cap),
                rpm = downsample(rawRpm, cap),
                coolantC = downsample(rawCoolant, cap),
                boostBar = downsample(rawBoost, cap),
                measuredAfr = downsample(rawAfr, cap)
            )
        )
    }

    internal fun downsample(values: List<Float>, maxPoints: Int): List<Float> {
        if (values.size <= maxPoints || maxPoints < 2) return values
        val result = ArrayList<Float>(maxPoints)
        val step = (values.size - 1).toDouble() / (maxPoints - 1).toDouble()
        for (i in 0 until maxPoints) {
            if (i == 0) {
                result.add(values.first())
            } else if (i == maxPoints - 1) {
                result.add(values.last())
            } else {
                val start = ((i - 0.5) * step).roundToInt().coerceIn(0, values.lastIndex)
                val end = ((i + 0.5) * step).roundToInt().coerceIn(start, values.lastIndex)
                var sum = 0f
                var count = 0
                for (j in start..end) {
                    sum += values[j]
                    count++
                }
                result.add(if (count > 0) sum / count else values[start])
            }
        }
        return result
    }
}

package com.andon0v.opentorque.ui

/**
 * Pure Kotlin bounded ring buffer storing recent numeric telemetry samples for scrolling charts.
 */
class TelemetryRingBuffer(
    val capacity: Int = DEFAULT_CAPACITY
) {
    private val lock = Any()
    private val values = ArrayDeque<Float>(capacity.coerceAtLeast(1))

    init {
        require(capacity > 0) { "capacity must be positive" }
    }

    fun push(value: Float): List<Float> = synchronized(lock) {
        if (values.size >= capacity) {
            values.removeFirst()
        }
        values.addLast(value)
        values.toList()
    }

    fun snapshot(): List<Float> = synchronized(lock) {
        values.toList()
    }

    fun size(): Int = synchronized(lock) { values.size }

    fun clear(): List<Float> = synchronized(lock) {
        values.clear()
        emptyList()
    }

    companion object {
        const val DEFAULT_CAPACITY = 90
    }
}

enum class ChartMetric(val label: String, val unitMetric: String, val unitImperial: String) {
    RPM("RPM", "rpm", "rpm"),
    BOOST("Boost / Vacuum", "bar", "psi"),
    AFR("AFR", ":1", ":1"),
    SPEED("Speed", "km/h", "mph"),
    COOLANT("Coolant", "°C", "°F"),
    THROTTLE("Throttle", "%", "%"),
    VOLTAGE("Voltage", "V", "V"),
    LOAD("Load", "%", "%")
}

data class TelemetryChartHistory(
    val rpm: List<Float> = emptyList(),
    val boostBar: List<Float> = emptyList(),
    val measuredAfr: List<Float> = emptyList(),
    val speedKmh: List<Float> = emptyList(),
    val coolantC: List<Float> = emptyList(),
    val throttlePct: List<Float> = emptyList(),
    val voltageV: List<Float> = emptyList(),
    val engineLoadPct: List<Float> = emptyList()
)

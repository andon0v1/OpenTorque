package com.andon0v.opentorque.obd

import java.time.Instant
import java.time.ZoneId
import java.util.Locale

enum class ElmLogDirection(val label: String) {
    TX("TX"),
    RX("RX"),
    INFO("INFO"),
    ERROR("ERR")
}

data class ElmLogEntry(
    val timestampMillis: Long,
    val direction: ElmLogDirection,
    val message: String
) {
    fun formatLine(zoneId: ZoneId = ZoneId.systemDefault()): String {
        val localTime = Instant.ofEpochMilli(timestampMillis).atZone(zoneId).toLocalTime()
        val time = "%02d:%02d:%02d.%03d".format(
            Locale.US,
            localTime.hour,
            localTime.minute,
            localTime.second,
            localTime.nano / 1_000_000
        )
        val singleLineMessage = message.replace("\r", "\\r").replace("\n", " | ")
        val arrow = when (direction) {
            ElmLogDirection.TX -> ">>"
            ElmLogDirection.RX -> "<<"
            ElmLogDirection.INFO -> "--"
            ElmLogDirection.ERROR -> "!!"
        }
        return "[$time] ${direction.label} $arrow $singleLineMessage"
    }
}

/**
 * Thread-safe rolling ring buffer retaining the most recent [maxEntries] ELM327 console lines.
 * Pure Kotlin with zero Android framework dependencies.
 */
class ElmLogBuffer(
    val maxEntries: Int = DEFAULT_MAX_ENTRIES
) {
    private val lock = Any()
    private val entries = ArrayDeque<ElmLogEntry>(maxEntries.coerceAtLeast(1))

    init {
        require(maxEntries > 0) { "maxEntries must be positive" }
    }

    fun append(
        direction: ElmLogDirection,
        message: String,
        timestampMillis: Long = System.currentTimeMillis()
    ): List<ElmLogEntry> = synchronized(lock) {
        if (entries.size >= maxEntries) {
            entries.removeFirst()
        }
        entries.addLast(
            ElmLogEntry(
                timestampMillis = timestampMillis,
                direction = direction,
                message = message
            )
        )
        entries.toList()
    }

    fun snapshot(): List<ElmLogEntry> = synchronized(lock) {
        entries.toList()
    }

    fun clear(): List<ElmLogEntry> = synchronized(lock) {
        entries.clear()
        emptyList()
    }

    fun formatExport(header: String? = null): String = synchronized(lock) {
        buildString {
            if (!header.isNullOrBlank()) {
                appendLine(header.trim())
                appendLine("----------------------------------------")
            }
            if (entries.isEmpty()) {
                append("(no ELM327 log entries recorded)")
            } else {
                entries.forEachIndexed { index, entry ->
                    if (index > 0) append('\n')
                    append(entry.formatLine())
                }
            }
        }
    }

    companion object {
        const val DEFAULT_MAX_ENTRIES = 200
    }
}

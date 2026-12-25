package com.andon0v.opentorque.obd

/**
 * Pure Kotlin bounded exponential-backoff scheduler for unexpected disconnect recovery.
 *
 * Default schedule for [maxRetries] = 3:
 * - Attempt 1: 1,000 ms
 * - Attempt 2: 2,000 ms
 * - Attempt 3: 4,000 ms
 * (Capped at [maxDelayMs] = 8,000 ms; returns `null` beyond [maxRetries].)
 */
class ReconnectBackoff(
    val baseDelayMs: Long = DEFAULT_BASE_DELAY_MS,
    val maxDelayMs: Long = DEFAULT_MAX_DELAY_MS,
    val maxRetries: Int = DEFAULT_MAX_RETRIES
) {
    init {
        require(baseDelayMs > 0L) { "baseDelayMs must be positive" }
        require(maxDelayMs >= baseDelayMs) { "maxDelayMs must be >= baseDelayMs" }
        require(maxRetries >= 0) { "maxRetries must be non-negative" }
    }

    /**
     * Returns the backoff delay in milliseconds for a 1-based [attempt],
     * or `null` when retries are exhausted or [attempt] < 1.
     */
    fun nextDelayMs(attempt: Int): Long? {
        if (attempt < 1 || attempt > maxRetries) return null
        var delay = baseDelayMs
        repeat(attempt - 1) {
            delay = if (delay > maxDelayMs / 2L) maxDelayMs else (delay * 2L).coerceAtMost(maxDelayMs)
        }
        return delay
    }

    companion object {
        const val DEFAULT_BASE_DELAY_MS = 1_000L
        const val DEFAULT_MAX_DELAY_MS = 8_000L
        const val DEFAULT_MAX_RETRIES = 3
    }
}

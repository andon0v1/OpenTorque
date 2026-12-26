package com.andon0v.opentorque.transport

/**
 * Abstraction over a physical (e.g., Bluetooth Classic SPP) or simulated ELM327 transport.
 *
 * ELM327 adapters are half-duplex: callers must wait for the `>` prompt terminator before
 * issuing the next command. Implementations must serialize [sendCommand] invocations.
 */
interface ObdTransport {
    val isConnected: Boolean

    /**
     * Optional adapter banner captured during ELM327 initialization (e.g., `ELM327 v1.5`).
     */
    val adapterInfo: String?
        get() = null

    /**
     * Whether [sendCommand] returns raw adapter output still containing the `>` prompt delimiter.
     * Transports that already frame and sanitize responses return `false`.
     */
    val preservesPromptDelimiter: Boolean
        get() = true

    /**
     * Whether [connect] already performs the ELM327 initialization sequence (`ATZ`..`ATSP0`).
     */
    val initializesOnConnect: Boolean
        get() = false

    suspend fun connect()

    suspend fun sendCommand(command: String): String

    /**
     * Sends [command] using a custom per-command [timeoutMs] (e.g., 10s for initial `0100`/`0120`
     * ECU bus-init queries vs 2.5s for steady-state PID polling).
     */
    suspend fun sendCommand(command: String, timeoutMs: Long): String = sendCommand(command)

    suspend fun disconnect()
}

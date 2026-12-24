package com.andon0v.opentorque.transport

/**
 * Abstraction over a physical (e.g., Bluetooth Classic SPP) or simulated ELM327 transport.
 *
 * ELM327 adapters are half-duplex: callers must wait for the `>` prompt terminator before
 * issuing the next command. Implementations should serialize [sendCommand] invocations.
 */
interface ObdTransport {
    val isConnected: Boolean

    suspend fun connect()

    suspend fun sendCommand(command: String): String

    suspend fun disconnect()
}

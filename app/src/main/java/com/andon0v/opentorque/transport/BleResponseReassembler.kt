package com.andon0v.opentorque.transport

import com.andon0v.opentorque.obd.ElmProtocol

/**
 * Pure Kotlin chunk reassembler for fragmented BLE GATT notifications.
 *
 * BLE adapters frequently split ELM327 responses across multiple 20-byte packets.
 * This buffer appends incoming ASCII chunks and emits a complete raw response as soon
 * as the `>` prompt delimiter is encountered, resetting immediately for the next command.
 */
class BleResponseReassembler(
    private val maxBufferBytes: Int = DEFAULT_MAX_BUFFER_BYTES
) {
    private val lock = Any()
    private val buffer = StringBuilder()

    fun appendChunk(bytes: ByteArray): String? {
        if (bytes.isEmpty()) return null
        return appendChunk(String(bytes, Charsets.US_ASCII))
    }

    fun appendChunk(chunk: String): String? = synchronized(lock) {
        if (chunk.isEmpty()) return null

        if (buffer.length + chunk.length > maxBufferBytes) {
            buffer.clear()
            throw IllegalStateException(
                "BLE response exceeded maximum buffer size ($maxBufferBytes bytes) without '>' prompt."
            )
        }

        buffer.append(chunk)
        val promptIndex = buffer.indexOf(ElmProtocol.PROMPT_CHAR)
        if (promptIndex >= 0) {
            val complete = buffer.substring(0, promptIndex + 1)
            buffer.clear()
            complete
        } else {
            null
        }
    }

    fun currentBufferedLength(): Int = synchronized(lock) { buffer.length }

    fun reset() = synchronized(lock) {
        buffer.clear()
    }

    companion object {
        const val DEFAULT_MAX_BUFFER_BYTES = 16_384
    }
}

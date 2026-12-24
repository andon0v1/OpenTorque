package com.andon0v.opentorque.obd

import com.andon0v.opentorque.transport.ObdTransport
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Locale

/**
 * Pure Kotlin ELM327 protocol handler with zero Android framework dependencies.
 *
 * Enforces ELM327 half-duplex safety by serializing every command through a [Mutex]
 * and verifying the `>` prompt terminator when the transport preserves raw delimiters.
 */
class ElmProtocol(
    private val transport: ObdTransport,
    private val onLog: ((ElmLogDirection, String) -> Unit)? = null
) {
    private val commandMutex = Mutex()

    /**
     * Runs the standard ELM327 initialization sequence (`ATZ`, `ATE0`, `ATL0`, `ATS0`, `ATH0`, `ATSP0`).
     * Returns the cleaned response for each command in order.
     */
    suspend fun initialize(): List<String> {
        return INIT_COMMANDS.map { command ->
            sendRawCommand(command)
        }
    }

    /**
     * Sends a single AT or OBD-II command under the half-duplex mutex, validates the `>` prompt
     * if preserved by the transport, and strips prompt, line endings, `SEARCHING...`, and echo text.
     */
    suspend fun sendRawCommand(command: String): String = commandMutex.withLock {
        val trimmedCommand = command.trim()
        require(trimmedCommand.isNotEmpty()) { "Command must not be blank" }

        onLog?.invoke(ElmLogDirection.TX, trimmedCommand)
        val rawResponse = try {
            transport.sendCommand(trimmedCommand)
        } catch (e: Exception) {
            onLog?.invoke(ElmLogDirection.ERROR, e.message ?: "Transport error for '$trimmedCommand'")
            throw e
        }

        if (transport.preservesPromptDelimiter && !rawResponse.contains(PROMPT_CHAR)) {
            val message = "Missing ELM327 prompt '>' in response for '$trimmedCommand': '$rawResponse'"
            onLog?.invoke(ElmLogDirection.ERROR, message)
            throw ElmProtocolException(message)
        }

        val cleaned = sanitizeResponse(rawResponse = rawResponse, command = trimmedCommand)
        onLog?.invoke(ElmLogDirection.RX, cleaned.ifEmpty { "(empty)" })
        cleaned
    }

    suspend fun readRpm(): Double? {
        val response = sendRawCommand(CMD_RPM)
        return PidDecoder.decodeRpm(response)
    }

    suspend fun readSpeedKmh(): Int? {
        val response = sendRawCommand(CMD_SPEED)
        return PidDecoder.decodeSpeedKmh(response)
    }

    suspend fun readCoolantTempC(): Int? {
        val response = sendRawCommand(CMD_COOLANT_TEMP)
        return PidDecoder.decodeCoolantTempC(response)
    }

    suspend fun readDtcs(): List<DtcCode> {
        val response = sendRawCommand(CMD_READ_DTCS)
        return DtcDecoder.decodeResponse(response)
    }

    /**
     * Sends Mode `04` to clear stored diagnostic trouble codes.
     * Returns `true` when the ECU acknowledges with service response `44`.
     */
    suspend fun clearDtcs(): Boolean {
        val response = sendRawCommand(CMD_CLEAR_DTCS)
        val lines = PidDecoder.normalizeLines(response)
        return lines.any { line ->
            !PidDecoder.isErrorLine(line) && line.replace(" ", "").startsWith("44")
        }
    }

    companion object {
        const val PROMPT_CHAR = '>'

        val INIT_COMMANDS: List<String> = listOf(
            "ATZ",
            "ATE0",
            "ATL0",
            "ATS0",
            "ATH0",
            "ATSP0"
        )

        const val CMD_RPM = "010C"
        const val CMD_SPEED = "010D"
        const val CMD_COOLANT_TEMP = "0105"
        const val CMD_READ_DTCS = "03"
        const val CMD_CLEAR_DTCS = "04"

        /**
         * Strips the `>` prompt delimiter (and anything after it), `\r`/`\n` wrappers,
         * `SEARCHING...` status lines, and an optional echoed [command] line.
         *
         * Preserves `\n` between distinct payload lines so multi-ECU Mode `03` frames remain
         * individually parseable. Single-line responses contain no `\r`, `\n`, or `>`.
         */
        fun sanitizeResponse(rawResponse: String, command: String = ""): String {
            val normalizedCmd = command.trim().uppercase(Locale.US).replace(" ", "")
            val upToPrompt = rawResponse.substringBefore(PROMPT_CHAR)
            return upToPrompt
                .replace("\r\n", "\n")
                .replace('\r', '\n')
                .lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .filterNot { line -> line.uppercase(Locale.US).startsWith("SEARCHING") }
                .filterNot { line ->
                    normalizedCmd.isNotEmpty() &&
                        line.uppercase(Locale.US).replace(" ", "") == normalizedCmd
                }
                .joinToString("\n")
        }
    }
}

class ElmProtocolException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

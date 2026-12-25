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

    /**
     * Queries `0100` to discover supported Mode 01 PIDs (0x01–0x20).
     * Falls back to [PidDecoder.CORE_FALLBACK_PIDS] when `0100` returns `NO DATA` or empty.
     */
    suspend fun readSupportedPids(): Set<Int> {
        val response = sendRawCommand(CMD_SUPPORTED_PIDS_01_20)
        val discovered = PidDecoder.decodeSupportedPids(response)
        return discovered.ifEmpty { PidDecoder.CORE_FALLBACK_PIDS }
    }

    /** Queries Mode `0101` MIL status, DTC count, and emission readiness monitors. */
    suspend fun readReadiness(): ReadinessStatus? {
        val response = sendRawCommand(CMD_READINESS)
        return ReadinessDecoder.decode(response)
    }

    suspend fun readBatteryVoltage(): Double? {
        val response = sendRawCommand(CMD_VOLTAGE)
        return PidDecoder.decodeBatteryVoltage(response)
    }

    suspend fun readEngineLoadPct(): Double? {
        val response = sendRawCommand(CMD_ENGINE_LOAD)
        return PidDecoder.decodeEngineLoadPct(response)
    }

    suspend fun readCoolantTempC(): Int? {
        val response = sendRawCommand(CMD_COOLANT_TEMP)
        return PidDecoder.decodeCoolantTempC(response)
    }

    suspend fun readStftBank1Pct(): Double? {
        val response = sendRawCommand(CMD_STFT_BANK_1)
        return PidDecoder.decodeStftBank1Pct(response)
    }

    suspend fun readLtftBank1Pct(): Double? {
        val response = sendRawCommand(CMD_LTFT_BANK_1)
        return PidDecoder.decodeLtftBank1Pct(response)
    }

    suspend fun readRpm(): Double? {
        val response = sendRawCommand(CMD_RPM)
        return PidDecoder.decodeRpm(response)
    }

    suspend fun readSpeedKmh(): Int? {
        val response = sendRawCommand(CMD_SPEED)
        return PidDecoder.decodeSpeedKmh(response)
    }

    suspend fun readIntakeAirTempC(): Int? {
        val response = sendRawCommand(CMD_INTAKE_AIR_TEMP)
        return PidDecoder.decodeIntakeAirTempC(response)
    }

    suspend fun readMafGramsPerSec(): Double? {
        val response = sendRawCommand(CMD_MAF_RATE)
        return PidDecoder.decodeMafGramsPerSec(response)
    }

    suspend fun readThrottlePct(): Double? {
        val response = sendRawCommand(CMD_THROTTLE_POS)
        return PidDecoder.decodeThrottlePct(response)
    }

    /** Reads Mode `03` Stored DTCs. */
    suspend fun readDtcs(): List<DtcCode> = readDtcsByStatus(DtcStatus.STORED)

    /** Reads Mode `07` Pending DTCs. */
    suspend fun readPendingDtcs(): List<DtcCode> = readDtcsByStatus(DtcStatus.PENDING)

    /** Reads Mode `0A` Permanent DTCs. */
    suspend fun readPermanentDtcs(): List<DtcCode> = readDtcsByStatus(DtcStatus.PERMANENT)

    suspend fun readDtcsByStatus(status: DtcStatus): List<DtcCode> {
        val response = sendRawCommand(status.modeCommand)
        return DtcDecoder.decodeResponse(response, status = status)
    }

    /**
     * Scans Mode `03` (Stored), Mode `07` (Pending), and Mode `0A` (Permanent) DTCs.
     */
    suspend fun readAllDtcs(): List<DtcCode> {
        val stored = readDtcs()
        val pending = readPendingDtcs()
        val permanent = readPermanentDtcs()
        return stored + pending + permanent
    }

    /**
     * Reads Mode `02` Freeze Frame `00` snapshot (trigger DTC + Load, Coolant, STFT1, LTFT1, RPM, Speed).
     */
    suspend fun readFreezeFrame(): FreezeFrameSnapshot {
        val triggerDtc = DtcDecoder.decodeFreezeFrameDtc(sendRawCommand(CMD_FF_DTC))
        val loadPct = DtcDecoder.decodeFreezeFrameLoadPct(sendRawCommand(CMD_FF_ENGINE_LOAD))
        val coolantC = DtcDecoder.decodeFreezeFrameCoolantTempC(sendRawCommand(CMD_FF_COOLANT_TEMP))
        val stftPct = DtcDecoder.decodeFreezeFrameStftBank1Pct(sendRawCommand(CMD_FF_STFT_BANK_1))
        val ltftPct = DtcDecoder.decodeFreezeFrameLtftBank1Pct(sendRawCommand(CMD_FF_LTFT_BANK_1))
        val rpm = DtcDecoder.decodeFreezeFrameRpm(sendRawCommand(CMD_FF_RPM))
        val speedKmh = DtcDecoder.decodeFreezeFrameSpeedKmh(sendRawCommand(CMD_FF_SPEED))
        return FreezeFrameSnapshot(
            triggerDtc = triggerDtc,
            engineLoadPct = loadPct,
            coolantTempC = coolantC,
            stftBank1Pct = stftPct,
            ltftBank1Pct = ltftPct,
            rpm = rpm,
            speedKmh = speedKmh
        )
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

        const val CMD_VOLTAGE = "ATRV"
        const val CMD_SUPPORTED_PIDS_01_20 = "0100"
        const val CMD_READINESS = "0101"
        const val CMD_ENGINE_LOAD = "0104"
        const val CMD_COOLANT_TEMP = "0105"
        const val CMD_STFT_BANK_1 = "0106"
        const val CMD_LTFT_BANK_1 = "0107"
        const val CMD_RPM = "010C"
        const val CMD_SPEED = "010D"
        const val CMD_INTAKE_AIR_TEMP = "010F"
        const val CMD_MAF_RATE = "0110"
        const val CMD_THROTTLE_POS = "0111"

        const val CMD_READ_DTCS = "03"
        const val CMD_READ_PENDING_DTCS = "07"
        const val CMD_READ_PERMANENT_DTCS = "0A"
        const val CMD_CLEAR_DTCS = "04"

        const val CMD_FF_DTC = "020200"
        const val CMD_FF_ENGINE_LOAD = "020400"
        const val CMD_FF_COOLANT_TEMP = "020500"
        const val CMD_FF_STFT_BANK_1 = "020600"
        const val CMD_FF_LTFT_BANK_1 = "020700"
        const val CMD_FF_RPM = "020C00"
        const val CMD_FF_SPEED = "020D00"

        /**
         * Strips the `>` prompt delimiter (and anything after it), `\r`/`\n` wrappers,
         * `SEARCHING...` status lines, and an optional echoed [command] line.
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

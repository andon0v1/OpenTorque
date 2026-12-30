package com.andon0v.opentorque.obd

import com.andon0v.opentorque.transport.ObdTransport
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Locale
import kotlin.time.Duration.Companion.milliseconds

/**
 * Pure Kotlin ELM327 protocol handler with zero Android framework dependencies.
 *
 * Enforces ELM327 half-duplex safety by serializing every command through a [Mutex]
 * and verifying the `>` prompt terminator when the transport preserves raw delimiters.
 */
class ElmProtocol(
    private val transport: ObdTransport,
    private val busInitRetryDelayMs: Long = BUS_INIT_RETRY_DELAY_MS,
    private val atzSettleDelayMs: Long = 0L,
    private val onLog: ((ElmLogDirection, String) -> Unit)? = null
) {
    private val commandMutex = Mutex()

    /**
     * Runs the standard ELM327 initialization sequence (`ATZ`, `ATE0`, `ATL0`, `ATS0`, `ATH0`, `ATSP0`).
     * Returns the cleaned response for each command in order.
     */
    suspend fun initialize(): List<String> {
        return INIT_COMMANDS.map { command ->
            val response = sendRawCommand(command)
            if (command == "ATZ" && atzSettleDelayMs > 0L) {
                delay(atzSettleDelayMs.milliseconds)
            }
            response
        }
    }

    /**
     * Sends a single AT or OBD-II command under the half-duplex mutex, validates the `>` prompt
     * if preserved by the transport, and strips non-printable garbage, prompt, line endings,
     * `SEARCHING...`, and echo text.
     */
    suspend fun sendRawCommand(command: String, timeoutMs: Long? = null): String = commandMutex.withLock {
        val trimmedCommand = command.trim()
        require(trimmedCommand.isNotEmpty()) { "Command must not be blank" }

        onLog?.invoke(ElmLogDirection.TX, trimmedCommand)
        val rawResponse = try {
            if (timeoutMs != null) {
                transport.sendCommand(trimmedCommand, timeoutMs)
            } else {
                transport.sendCommand(trimmedCommand)
            }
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
     * Sends an initial ECU bus-init query (`0100` or `0120`) with a 10s timeout (`BUS_INIT_TIMEOUT_MS`)
     * so `ATSP0` protocol `SEARCHING...` has time to settle, retrying once after [busInitRetryDelayMs]
     * on timeout or transient `BUS INIT` / `UNABLE TO CONNECT` responses.
     */
    suspend fun sendBusInitCommandWithRetry(command: String): String {
        var firstError: ElmProtocolException? = null
        val firstResponse = try {
            sendRawCommand(command, timeoutMs = BUS_INIT_TIMEOUT_MS)
        } catch (e: ElmProtocolException) {
            firstError = e
            null
        }

        if (firstResponse != null && !isRetryableBusInitResponse(firstResponse)) {
            return firstResponse
        }

        val reason = firstError?.message ?: firstResponse ?: "transient bus init error"
        onLog?.invoke(
            ElmLogDirection.INFO,
            "Bus-init query '$command' retrying once after ${busInitRetryDelayMs}ms ($reason)"
        )
        if (busInitRetryDelayMs > 0L) {
            delay(busInitRetryDelayMs)
        }
        return sendRawCommand(command, timeoutMs = BUS_INIT_TIMEOUT_MS)
    }

    /**
     * Queries `0100` to discover supported Mode 01 PIDs (0x01–0x20), and chains to `0120`
     * when bit 0 (`0x20`) indicates PIDs `0x21–0x40` (such as `0124` Wideband O2) are supported.
     * Falls back to [PidDecoder.CORE_FALLBACK_PIDS] when `0100` returns `NO DATA` or empty.
     */
    suspend fun readSupportedPids(): Set<Int> {
        val response01_20 = sendBusInitCommandWithRetry(CMD_SUPPORTED_PIDS_01_20)
        val discovered = LinkedHashSet(
            PidDecoder.decodeSupportedPids(response01_20, PidDecoder.PID_SUPPORTED_01_20)
        )
        if (PidDecoder.PID_SUPPORTED_21_40 in discovered) {
            val response21_40 = runCatching {
                sendBusInitCommandWithRetry(CMD_SUPPORTED_PIDS_21_40)
            }.getOrNull()
            if (response21_40 != null) {
                discovered.addAll(
                    PidDecoder.decodeSupportedPids(response21_40, PidDecoder.PID_SUPPORTED_21_40)
                )
            }
        }
        return discovered.ifEmpty { PidDecoder.CORE_FALLBACK_PIDS }
    }

    /** Queries Mode `0101` MIL status, DTC count, and emission readiness monitors. */
    suspend fun readReadiness(): ReadinessStatus? {
        val response = sendRawCommand(CMD_READINESS, timeoutMs = POLLING_TIMEOUT_MS)
        return ReadinessDecoder.decode(response)
    }

    suspend fun readBatteryVoltage(): Double? {
        val response = sendRawCommand(CMD_VOLTAGE, timeoutMs = POLLING_TIMEOUT_MS)
        return PidDecoder.decodeBatteryVoltage(response)
    }

    suspend fun readEngineLoadPct(): Double? {
        val response = sendRawCommand(CMD_ENGINE_LOAD, timeoutMs = POLLING_TIMEOUT_MS)
        return PidDecoder.decodeEngineLoadPct(response)
    }

    suspend fun readCoolantTempC(): Int? {
        val response = sendRawCommand(CMD_COOLANT_TEMP, timeoutMs = POLLING_TIMEOUT_MS)
        return PidDecoder.decodeCoolantTempC(response)
    }

    suspend fun readStftBank1Pct(): Double? {
        val response = sendRawCommand(CMD_STFT_BANK_1, timeoutMs = POLLING_TIMEOUT_MS)
        return PidDecoder.decodeStftBank1Pct(response)
    }

    suspend fun readLtftBank1Pct(): Double? {
        val response = sendRawCommand(CMD_LTFT_BANK_1, timeoutMs = POLLING_TIMEOUT_MS)
        return PidDecoder.decodeLtftBank1Pct(response)
    }

    suspend fun readIntakeMapKpa(): Int? {
        val response = sendRawCommand(CMD_INTAKE_MAP, timeoutMs = POLLING_TIMEOUT_MS)
        return PidDecoder.decodeIntakeMapKpa(response)
    }

    suspend fun readRpm(): Double? {
        val response = sendRawCommand(CMD_RPM, timeoutMs = POLLING_TIMEOUT_MS)
        return PidDecoder.decodeRpm(response)
    }

    suspend fun readSpeedKmh(): Int? {
        val response = sendRawCommand(CMD_SPEED, timeoutMs = POLLING_TIMEOUT_MS)
        return PidDecoder.decodeSpeedKmh(response)
    }

    suspend fun readTimingAdvanceDeg(): Double? {
        val response = sendRawCommand(CMD_TIMING_ADVANCE, timeoutMs = POLLING_TIMEOUT_MS)
        return PidDecoder.decodeTimingAdvanceDeg(response)
    }

    suspend fun readIntakeAirTempC(): Int? {
        val response = sendRawCommand(CMD_INTAKE_AIR_TEMP, timeoutMs = POLLING_TIMEOUT_MS)
        return PidDecoder.decodeIntakeAirTempC(response)
    }

    suspend fun readMafGramsPerSec(): Double? {
        val response = sendRawCommand(CMD_MAF_RATE, timeoutMs = POLLING_TIMEOUT_MS)
        return PidDecoder.decodeMafGramsPerSec(response)
    }

    suspend fun readThrottlePct(): Double? {
        val response = sendRawCommand(CMD_THROTTLE_POS, timeoutMs = POLLING_TIMEOUT_MS)
        return PidDecoder.decodeThrottlePct(response)
    }

    suspend fun readO2B1S1Narrowband(): O2NarrowbandReading? {
        val response = sendRawCommand(CMD_O2_B1S1_NARROWBAND, timeoutMs = POLLING_TIMEOUT_MS)
        return PidDecoder.decodeO2B1S1Narrowband(response)
    }

    suspend fun readO2B1S2(): O2NarrowbandReading? {
        val response = sendRawCommand(CMD_O2_B1S2, timeoutMs = POLLING_TIMEOUT_MS)
        return PidDecoder.decodeO2B1S2(response)
    }

    /**
     * Polls Mode `0124` ONCE and decodes both Wideband Equivalence Ratio (λ) and Voltage (V).
     */
    suspend fun readWidebandO2B1S1(): WidebandO2Reading? {
        val response = sendRawCommand(CMD_O2_B1S1_WIDEBAND, timeoutMs = POLLING_TIMEOUT_MS)
        return PidDecoder.decodeWidebandO2B1S1(response)
    }

    /** Polls Mode `0133` Absolute Barometric Pressure (kPa). */
    suspend fun readBarometricPressureKpa(): Int? {
        val response = sendRawCommand(CMD_BAROMETRIC_PRESSURE, timeoutMs = POLLING_TIMEOUT_MS)
        return PidDecoder.decodeBarometricPressureKpa(response)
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
     * Queries Mode `0902` (17-character ASCII VIN). Returns `null` cleanly if unsupported or `NO DATA`.
     */
    suspend fun readVin(): String? {
        val response = runCatching {
            sendRawCommand(CMD_MODE09_VIN, timeoutMs = DEFAULT_MODE09_TIMEOUT_MS)
        }.getOrNull() ?: return null
        return Mode09Decoder.decodeVin(response)
    }

    /**
     * Queries Mode `0904` (Calibration ID). Returns `null` cleanly if unsupported or `NO DATA`.
     */
    suspend fun readCalibrationId(): String? {
        val response = runCatching {
            sendRawCommand(CMD_MODE09_CAL_ID, timeoutMs = DEFAULT_MODE09_TIMEOUT_MS)
        }.getOrNull() ?: return null
        return Mode09Decoder.decodeCalibrationId(response)
    }

    /**
     * Non-blocking best-effort query of Mode `0902` (VIN) and `0904` (Calibration ID).
     */
    suspend fun readVehicleEcuInfo(): VehicleEcuInfo {
        val vin = readVin()
        val calId = readCalibrationId()
        return VehicleEcuInfo(vin = vin, calibrationId = calId)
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

        /** Extended timeout for initial ECU protocol negotiation (`0100` / `0120` under `ATSP0`). */
        const val BUS_INIT_TIMEOUT_MS = 10_000L

        /** Fast timeout for steady-state Mode 01 PID polling once the ECU bus is initialized. */
        const val POLLING_TIMEOUT_MS = 2_500L

        /** Settle delay before retrying a failed/timed-out `0100` or `0120` bus-init query. */
        const val BUS_INIT_RETRY_DELAY_MS = 600L

        /** Settle delay after `ATZ` reset and after socket teardown before reconnecting. */
        const val ATZ_SETTLE_DELAY_MS = 800L
        const val SOCKET_COOLDOWN_MS = 800L

        private val NON_PRINTABLE_ASCII_REGEX = Regex("[^\\x20-\\x7E]")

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
        const val CMD_SUPPORTED_PIDS_21_40 = "0120"
        const val CMD_READINESS = "0101"
        const val CMD_ENGINE_LOAD = "0104"
        const val CMD_COOLANT_TEMP = "0105"
        const val CMD_STFT_BANK_1 = "0106"
        const val CMD_LTFT_BANK_1 = "0107"
        const val CMD_INTAKE_MAP = "010B"
        const val CMD_RPM = "010C"
        const val CMD_SPEED = "010D"
        const val CMD_TIMING_ADVANCE = "010E"
        const val CMD_INTAKE_AIR_TEMP = "010F"
        const val CMD_MAF_RATE = "0110"
        const val CMD_THROTTLE_POS = "0111"
        const val CMD_O2_B1S1_NARROWBAND = "0114"
        const val CMD_O2_B1S2 = "0115"
        const val CMD_O2_B1S1_WIDEBAND = "0124"
        const val CMD_BAROMETRIC_PRESSURE = "0133"

        const val CMD_READ_DTCS = "03"
        const val CMD_READ_PENDING_DTCS = "07"
        const val CMD_READ_PERMANENT_DTCS = "0A"
        const val CMD_CLEAR_DTCS = "04"

        /** Timeout for Mode 09 multi-frame vehicle identification queries (`0902`, `0904`). */
        const val DEFAULT_MODE09_TIMEOUT_MS = 4_000L

        const val CMD_FF_DTC = "020200"
        const val CMD_FF_ENGINE_LOAD = "020400"
        const val CMD_FF_COOLANT_TEMP = "020500"
        const val CMD_FF_STFT_BANK_1 = "020600"
        const val CMD_FF_LTFT_BANK_1 = "020700"
        const val CMD_FF_RPM = "020C00"
        const val CMD_FF_SPEED = "020D00"

        const val CMD_MODE09_SUPPORTED = "0900"
        const val CMD_MODE09_VIN = "0902"
        const val CMD_MODE09_CAL_ID = "0904"

        fun isRetryableBusInitResponse(response: String): Boolean {
            val upper = response.uppercase(Locale.US)
            return upper.contains("BUS INIT") || upper.contains("UNABLE TO CONNECT")
        }

        /**
         * Strips non-printable / non-ASCII garbage (`[^\x20-\x7E]`, including `\uFFFD`) from
         * `ATI`/`ATZ` adapter banners so e.g. `\uFFFD ELM327 v2.1` renders cleanly as `ELM327 v2.1`.
         */
        fun sanitizeAdapterBanner(raw: String, fallback: String = "ELM327"): String {
            val cleaned = sanitizeResponse(rawResponse = raw, command = "ATZ")
                .lineSequence()
                .map { it.replace(NON_PRINTABLE_ASCII_REGEX, "").trim() }
                .firstOrNull { it.isNotEmpty() && !it.equals("OK", ignoreCase = true) }
            return cleaned?.ifBlank { fallback } ?: fallback
        }

        /**
         * Strips the `>` prompt delimiter (and anything after it), non-printable/non-ASCII bytes
         * (`[^\x20-\x7E]`, including `\uFFFD`), `\r`/`\n` wrappers, `SEARCHING...` status lines,
         * and an optional echoed [command] line.
         */
        fun sanitizeResponse(rawResponse: String, command: String = ""): String {
            val normalizedCmd = command.trim().uppercase(Locale.US).replace(" ", "")
            val upToPrompt = rawResponse.substringBefore(PROMPT_CHAR)
            return upToPrompt
                .replace("\r\n", "\n")
                .replace('\r', '\n')
                .lineSequence()
                .map { line -> line.replace(NON_PRINTABLE_ASCII_REGEX, "").trim() }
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

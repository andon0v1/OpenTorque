package com.andon0v.opentorque.transport

import com.andon0v.opentorque.obd.ElmLogDirection
import com.andon0v.opentorque.obd.ElmProtocol
import com.andon0v.opentorque.obd.ElmProtocolException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.SocketTimeoutException
import kotlin.time.Duration.Companion.milliseconds

/**
 * Common Wi-Fi ELM327 TCP adapter host/port presets.
 */
data class WifiEndpointPreset(
    val label: String,
    val host: String,
    val port: Int
)

/**
 * Real ELM327 transport over Wi-Fi TCP sockets (e.g., `192.168.0.10:35000`).
 *
 * Guarantees:
 * - Connects on [ioDispatcher] with a 4-second TCP connect timeout and `tcpNoDelay = true`
 * - Serializes every command via a Kotlin [Mutex] (ELM327 is half-duplex)
 * - Enforces an 800ms settle cooldown after socket teardown before opening a new socket
 * - Drains stale buffered input bytes before running `ATZ`..`ATSP0` initialization
 * - Honors per-command [timeoutMs] via `Socket.soTimeout`
 */
class WifiTcpTransport(
    val host: String = DEFAULT_HOST,
    val port: Int = DEFAULT_PORT,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val connectTimeoutMs: Int = DEFAULT_CONNECT_TIMEOUT_MS,
    private val commandTimeoutMs: Long = DEFAULT_COMMAND_TIMEOUT_MS,
    private val closeCooldownMs: Long = DEFAULT_CLOSE_COOLDOWN_MS,
    private val atzSettleDelayMs: Long = ElmProtocol.ATZ_SETTLE_DELAY_MS,
    private val preHandshakeDrainDelayMs: Long = PRE_HANDSHAKE_DRAIN_MS,
    private val onLog: ((ElmLogDirection, String) -> Unit)? = null
) : ObdTransport {

    private val commandMutex = Mutex()

    private var socket: Socket? = null
    private var inputStream: InputStream? = null
    private var outputStream: OutputStream? = null
    private var lastClosedAtNanos: Long = 0L

    @Volatile
    override var isConnected: Boolean = false
        private set

    @Volatile
    override var adapterInfo: String? = null
        private set

    override val preservesPromptDelimiter: Boolean = false

    override val initializesOnConnect: Boolean = true

    override suspend fun connect() = withContext(ioDispatcher) {
        commandMutex.withLock {
            if (isConnected) return@withLock

            val cleanHost = host.trim()
            require(cleanHost.isNotEmpty()) { "Wi-Fi ELM327 host must not be blank." }
            require(port in 1..65535) { "Wi-Fi ELM327 port must be between 1 and 65535." }

            var openedSocket: Socket? = null
            try {
                awaitCloseCooldown()
                onLog?.invoke(ElmLogDirection.INFO, "Opening Wi-Fi TCP socket to $cleanHost:$port")

                val targetPort = this@WifiTcpTransport.port
                openedSocket = Socket(Proxy.NO_PROXY).apply {
                    connect(InetSocketAddress(cleanHost, targetPort), connectTimeoutMs)
                    tcpNoDelay = true
                    soTimeout = commandTimeoutMs.coerceIn(200L, Int.MAX_VALUE.toLong()).toInt()
                }

                socket = openedSocket
                inputStream = openedSocket.getInputStream()
                outputStream = openedSocket.getOutputStream()
                isConnected = true

                // Drain any stale bytes already queued on the TCP stream before ATZ handshake.
                drainInputBuffer(openedSocket.getInputStream())
                if (preHandshakeDrainDelayMs > 0L) {
                    delay(preHandshakeDrainDelayMs.milliseconds)
                    drainInputBuffer(openedSocket.getInputStream())
                }

                val initResponses = ElmProtocol.INIT_COMMANDS.map { command ->
                    val resp = sendCommandLocked(command, logTraffic = true, timeoutMs = commandTimeoutMs)
                    if (command == "ATZ" && atzSettleDelayMs > 0L) {
                        delay(atzSettleDelayMs.milliseconds)
                        drainInputBuffer(openedSocket.getInputStream())
                    }
                    resp
                }

                adapterInfo = ElmProtocol.sanitizeAdapterBanner(
                    raw = initResponses.firstOrNull().orEmpty(),
                    fallback = "ELM327 Wi-Fi"
                )
                onLog?.invoke(ElmLogDirection.INFO, "Initialized Wi-Fi adapter: $adapterInfo")
            } catch (e: Exception) {
                closeResourcesLocked(fallbackSocket = openedSocket)
                throw when (e) {
                    is SocketTimeoutException -> IOException(
                        "Timed out connecting to Wi-Fi ELM327 at $cleanHost:$port (${connectTimeoutMs}ms).",
                        e
                    )
                    is IOException -> IOException(
                        "Failed to connect to Wi-Fi ELM327 ($cleanHost:$port): ${e.message ?: "I/O error"}",
                        e
                    )
                    else -> e
                }
            }
        }
    }

    override suspend fun sendCommand(command: String): String = withContext(ioDispatcher) {
        commandMutex.withLock {
            sendCommandLocked(command, logTraffic = false, timeoutMs = commandTimeoutMs)
        }
    }

    override suspend fun sendCommand(command: String, timeoutMs: Long): String = withContext(ioDispatcher) {
        commandMutex.withLock {
            sendCommandLocked(command, logTraffic = false, timeoutMs = timeoutMs.coerceAtLeast(100L))
        }
    }

    override suspend fun disconnect() = withContext(ioDispatcher) {
        commandMutex.withLock {
            if (isConnected) {
                onLog?.invoke(ElmLogDirection.INFO, "Closing Wi-Fi TCP socket ($host:$port)")
            }
            closeResourcesLocked()
        }
    }

    private fun sendCommandLocked(
        command: String,
        logTraffic: Boolean,
        timeoutMs: Long
    ): String {
        val activeSocket = socket
        val input = inputStream
        val output = outputStream
        check(isConnected && activeSocket != null && input != null && output != null) {
            "WifiTcpTransport is not connected"
        }

        val trimmedCommand = command.trim()
        require(trimmedCommand.isNotEmpty()) { "Command must not be blank" }

        if (logTraffic) {
            onLog?.invoke(ElmLogDirection.TX, trimmedCommand)
        }

        try {
            val payload = "$trimmedCommand\r".toByteArray(Charsets.US_ASCII)
            output.write(payload)
            output.flush()
        } catch (e: IOException) {
            closeResourcesLocked()
            val message = "Lost Wi-Fi TCP connection while sending '$trimmedCommand'"
            if (logTraffic) onLog?.invoke(ElmLogDirection.ERROR, message)
            throw IOException(message, e)
        }

        val raw = try {
            readUntilPrompt(activeSocket, input, trimmedCommand, timeoutMs)
        } catch (e: Exception) {
            if (logTraffic) onLog?.invoke(ElmLogDirection.ERROR, e.message ?: "Read failed for '$trimmedCommand'")
            throw e
        }

        val cleaned = ElmProtocol.sanitizeResponse(rawResponse = raw, command = trimmedCommand)
        if (logTraffic) {
            onLog?.invoke(ElmLogDirection.RX, cleaned.ifEmpty { "(empty)" })
        }
        return cleaned
    }

    private fun readUntilPrompt(
        activeSocket: Socket,
        input: InputStream,
        command: String,
        timeoutMs: Long
    ): String {
        val buffer = ByteArray(READ_BUFFER_SIZE)
        val collected = StringBuilder()
        val deadlineNanos = System.nanoTime() + timeoutMs * NANOS_PER_MS

        while (true) {
            val remainingMs = ((deadlineNanos - System.nanoTime()) / NANOS_PER_MS)
            if (remainingMs <= 0L) {
                throw ElmProtocolException(
                    "Timed out waiting for ELM327 '>' prompt for '$command' after ${timeoutMs}ms"
                )
            }

            try {
                activeSocket.soTimeout = remainingMs.coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
                val readCount = input.read(buffer)
                if (readCount == -1) {
                    closeResourcesLocked()
                    throw IOException("Wi-Fi TCP stream closed unexpectedly for '$command'")
                }
                if (readCount > 0) {
                    val chunk = String(buffer, 0, readCount, Charsets.US_ASCII)
                    collected.append(chunk)
                    if (chunk.indexOf(ElmProtocol.PROMPT_CHAR) >= 0) {
                        return collected.toString()
                    }
                }
            } catch (_: SocketTimeoutException) {
                if (System.nanoTime() >= deadlineNanos) {
                    throw ElmProtocolException(
                        "Timed out waiting for ELM327 '>' prompt for '$command' after ${timeoutMs}ms"
                    )
                }
            } catch (e: IOException) {
                closeResourcesLocked()
                throw IOException("Lost Wi-Fi TCP connection while reading '$command'", e)
            }
        }
    }

    private fun drainInputBuffer(input: InputStream) {
        val buffer = ByteArray(READ_BUFFER_SIZE)
        try {
            while (input.available() > 0) {
                val read = input.read(buffer, 0, minOf(input.available(), buffer.size))
                if (read <= 0) break
            }
        } catch (_: IOException) {
            // Ignore drain errors; subsequent commands will surface real socket errors.
        }
    }

    private suspend fun awaitCloseCooldown() {
        if (closeCooldownMs <= 0L) return
        val closedAt = maxOf(lastClosedAtNanos, globalLastClosedAtNanos)
        if (closedAt == 0L) return
        val elapsedMs = (System.nanoTime() - closedAt) / NANOS_PER_MS
        val remainingMs = closeCooldownMs - elapsedMs
        if (remainingMs > 0L) {
            onLog?.invoke(ElmLogDirection.INFO, "Waiting ${remainingMs}ms for Wi-Fi TCP socket cooldown…")
            delay(remainingMs.milliseconds)
        }
    }

    private fun closeResourcesLocked(fallbackSocket: Socket? = null) {
        val hadSocket = socket != null || fallbackSocket != null || isConnected
        isConnected = false
        adapterInfo = null

        try {
            inputStream?.close()
        } catch (_: IOException) {
        } finally {
            inputStream = null
        }

        try {
            outputStream?.close()
        } catch (_: IOException) {
        } finally {
            outputStream = null
        }

        val targetSocket = socket ?: fallbackSocket
        try {
            targetSocket?.close()
        } catch (_: IOException) {
        } finally {
            socket = null
        }

        if (hadSocket) {
            val now = System.nanoTime()
            lastClosedAtNanos = now
            globalLastClosedAtNanos = now
        }
    }

    companion object {
        const val DEFAULT_HOST = "192.168.0.10"
        const val DEFAULT_PORT = 35000
        const val DEFAULT_CONNECT_TIMEOUT_MS = 4_000
        const val DEFAULT_COMMAND_TIMEOUT_MS = 4_000L
        const val DEFAULT_CLOSE_COOLDOWN_MS = 800L
        private const val PRE_HANDSHAKE_DRAIN_MS = 100L
        private const val READ_BUFFER_SIZE = 256
        private const val NANOS_PER_MS = 1_000_000L

        val PRESETS: List<WifiEndpointPreset> = listOf(
            WifiEndpointPreset(label = "192.168.0.10:35000", host = "192.168.0.10", port = 35000),
            WifiEndpointPreset(label = "192.168.0.123:35000", host = "192.168.0.123", port = 35000),
            WifiEndpointPreset(label = "192.168.1.10:35000", host = "192.168.1.10", port = 35000)
        )

        @Volatile
        private var globalLastClosedAtNanos: Long = 0L
    }
}

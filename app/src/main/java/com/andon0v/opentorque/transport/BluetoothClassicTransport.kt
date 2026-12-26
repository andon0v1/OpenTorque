package com.andon0v.opentorque.transport

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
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
import java.util.UUID
import kotlin.time.Duration.Companion.milliseconds

/**
 * Real ELM327 transport over Bluetooth Classic RFCOMM (SPP).
 *
 * Hardware safety guarantees:
 * - Connects on [ioDispatcher] using standard SPP UUID `00001101-0000-1000-8000-00805F9B34FB`
 * - Cancels active Bluetooth discovery before `socket.connect()`
 * - Serializes every command with a Kotlin [Mutex] (ELM327 is half-duplex)
 * - Writes `<cmd>\r` and reads bytes until the `>` prompt character with a 4-second timeout
 * - Strips `\r`, `\n`, `>`, `SEARCHING...`, and command echoes via [ElmProtocol.sanitizeResponse]
 * - Runs `ATZ`, `ATE0`, `ATL0`, `ATS0`, `ATH0`, `ATSP0` during [connect]
 */
class BluetoothClassicTransport(
    private val context: Context,
    val deviceAddress: String,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val commandTimeoutMs: Long = DEFAULT_COMMAND_TIMEOUT_MS,
    private val onLog: ((ElmLogDirection, String) -> Unit)? = null
) : ObdTransport {

    private val commandMutex = Mutex()

    private var socket: BluetoothSocket? = null
    private var inputStream: InputStream? = null
    private var outputStream: OutputStream? = null

    @Volatile
    override var isConnected: Boolean = false
        private set

    @Volatile
    override var adapterInfo: String? = null
        private set

    override val preservesPromptDelimiter: Boolean = false

    override val initializesOnConnect: Boolean = true

    @SuppressLint("MissingPermission")
    override suspend fun connect() = withContext(ioDispatcher) {
        commandMutex.withLock {
            if (isConnected) return@withLock

            if (!BluetoothPermissions.hasConnectPermission(context)) {
                throw SecurityException(
                    "Bluetooth permission (BLUETOOTH_CONNECT) is required to connect."
                )
            }

            val bluetoothManager = context.getSystemService(BluetoothManager::class.java)
            val adapter = bluetoothManager?.adapter
                ?: throw IllegalStateException("Bluetooth adapter is unavailable on this device.")

            if (!adapter.isEnabled) {
                throw IllegalStateException("Bluetooth is turned off. Enable Bluetooth and try again.")
            }

            val device = try {
                adapter.getRemoteDevice(deviceAddress)
            } catch (e: IllegalArgumentException) {
                throw IllegalArgumentException("Invalid Bluetooth MAC address: $deviceAddress", e)
            }

            // Canceling active discovery prevents connection drops and slow handshakes on Classic BT.
            if (BluetoothPermissions.hasScanPermission(context)) {
                try {
                    if (adapter.isDiscovering) {
                        adapter.cancelDiscovery()
                    }
                } catch (_: SecurityException) {
                    // Proceed if scan permission was revoked between check and call.
                }
            }

            var openedSocket: BluetoothSocket? = null
            try {
                awaitSocketCooldown()
                onLog?.invoke(ElmLogDirection.INFO, "Opening RFCOMM SPP socket to $deviceAddress")
                openedSocket = device.createRfcommSocketToServiceRecord(SPP_UUID)
                openedSocket.connect()

                socket = openedSocket
                inputStream = openedSocket.inputStream
                outputStream = openedSocket.outputStream
                isConnected = true

                // Drain any stale buffered bytes left by the adapter (e.g. V-LINK rapid reconnect).
                drainInputBuffer(openedSocket.inputStream)
                delay(PRE_HANDSHAKE_DRAIN_MS.milliseconds)
                drainInputBuffer(openedSocket.inputStream)

                val initResponses = ElmProtocol.INIT_COMMANDS.map { command ->
                    val resp = sendCommandLocked(command, logTraffic = true, timeoutMs = commandTimeoutMs)
                    if (command == "ATZ") {
                        delay(ElmProtocol.ATZ_SETTLE_DELAY_MS.milliseconds)
                        drainInputBuffer(openedSocket.inputStream)
                    }
                    resp
                }
                adapterInfo = ElmProtocol.sanitizeAdapterBanner(
                    raw = initResponses.firstOrNull().orEmpty(),
                    fallback = "ELM327"
                )
                onLog?.invoke(ElmLogDirection.INFO, "Initialized adapter: $adapterInfo")
            } catch (e: Exception) {
                closeResourcesLocked(fallbackSocket = openedSocket)
                throw when (e) {
                    is IOException -> IOException(
                        "Failed to connect to ELM327 adapter ($deviceAddress): ${e.message ?: "I/O error"}",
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
            sendCommandLocked(command, logTraffic = false, timeoutMs = timeoutMs.coerceAtLeast(500L))
        }
    }

    override suspend fun disconnect() = withContext(ioDispatcher) {
        commandMutex.withLock {
            if (isConnected) {
                onLog?.invoke(ElmLogDirection.INFO, "Closing Bluetooth socket ($deviceAddress)")
            }
            closeResourcesLocked()
        }
    }

    private suspend fun sendCommandLocked(
        command: String,
        logTraffic: Boolean,
        timeoutMs: Long
    ): String = withContext(ioDispatcher) {
        val input = inputStream
        val output = outputStream
        check(isConnected && input != null && output != null) {
            "BluetoothClassicTransport is not connected"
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
            val message = "Lost Bluetooth connection while sending '$trimmedCommand'"
            if (logTraffic) onLog?.invoke(ElmLogDirection.ERROR, message)
            throw IOException(message, e)
        }

        val raw = try {
            readUntilPrompt(input, trimmedCommand, timeoutMs)
        } catch (e: Exception) {
            if (logTraffic) onLog?.invoke(ElmLogDirection.ERROR, e.message ?: "Read failed for '$trimmedCommand'")
            throw e
        }
        val cleaned = ElmProtocol.sanitizeResponse(rawResponse = raw, command = trimmedCommand)
        if (logTraffic) {
            onLog?.invoke(ElmLogDirection.RX, cleaned.ifEmpty { "(empty)" })
        }
        cleaned
    }

    private suspend fun readUntilPrompt(
        input: InputStream,
        command: String,
        timeoutMs: Long
    ): String {
        val buffer = ByteArray(READ_BUFFER_SIZE)
        val collected = StringBuilder()
        val deadlineNanos = System.nanoTime() + timeoutMs * NANOS_PER_MS

        while (true) {
            val available = try {
                input.available()
            } catch (e: IOException) {
                closeResourcesLocked()
                throw IOException("Lost Bluetooth connection while reading '$command'", e)
            }

            if (available > 0) {
                val readCount = try {
                    input.read(buffer, 0, minOf(available, buffer.size))
                } catch (e: IOException) {
                    closeResourcesLocked()
                    throw IOException("Lost Bluetooth connection while reading '$command'", e)
                }

                if (readCount == -1) {
                    closeResourcesLocked()
                    throw IOException("Bluetooth stream closed unexpectedly for '$command'")
                }

                if (readCount > 0) {
                    val chunk = String(buffer, 0, readCount, Charsets.US_ASCII)
                    collected.append(chunk)
                    if (chunk.indexOf(ElmProtocol.PROMPT_CHAR) >= 0) {
                        return collected.toString()
                    }
                }
            } else {
                if (System.nanoTime() >= deadlineNanos) {
                    throw ElmProtocolException(
                        "Timed out waiting for ELM327 '>' prompt for '$command' after ${timeoutMs}ms"
                    )
                }
                delay(POLL_SLEEP_MS.milliseconds)
            }
        }
    }

    private fun drainInputBuffer(input: InputStream) {
        val buffer = ByteArray(READ_BUFFER_SIZE)
        try {
            while (input.available() > 0) {
                val read = input.read(buffer)
                if (read <= 0) break
            }
        } catch (_: IOException) {
            // Ignore drain errors; subsequent init commands will surface real socket issues.
        }
    }

    private suspend fun awaitSocketCooldown() {
        val lastClosed = lastClosedMonotonicMs
        if (lastClosed <= 0L) return
        val elapsedMs = (System.nanoTime() / NANOS_PER_MS) - lastClosed
        val remainingMs = ElmProtocol.SOCKET_COOLDOWN_MS - elapsedMs
        if (remainingMs > 0L) {
            onLog?.invoke(ElmLogDirection.INFO, "Waiting ${remainingMs}ms RFCOMM cooldown before reconnect")
            delay(remainingMs.milliseconds)
        }
    }

    private fun closeResourcesLocked(fallbackSocket: BluetoothSocket? = null) {
        val hadOpenSocket = socket != null || fallbackSocket != null || isConnected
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

        val activeSocket = socket ?: fallbackSocket
        try {
            activeSocket?.close()
        } catch (_: IOException) {
        } finally {
            socket = null
        }

        if (hadOpenSocket) {
            lastClosedMonotonicMs = System.nanoTime() / NANOS_PER_MS
        }
    }

    companion object {
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        const val DEFAULT_COMMAND_TIMEOUT_MS = 4_000L
        private const val PRE_HANDSHAKE_DRAIN_MS = 80L
        private const val READ_BUFFER_SIZE = 256
        private const val POLL_SLEEP_MS = 10L
        private const val NANOS_PER_MS = 1_000_000L

        @Volatile
        private var lastClosedMonotonicMs: Long = 0L
    }
}

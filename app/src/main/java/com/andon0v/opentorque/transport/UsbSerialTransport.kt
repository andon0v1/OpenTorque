package com.andon0v.opentorque.transport

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.andon0v.opentorque.obd.ElmLogDirection
import com.andon0v.opentorque.obd.ElmProtocol
import com.andon0v.opentorque.obd.ElmProtocolException
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.Locale
import kotlin.time.Duration.Companion.milliseconds

/**
 * Selectable baud-rate configurations for USB Serial (OTG) ELM327 cables.
 */
enum class UsbBaudRateOption(
    val label: String,
    val fixedBaudRate: Int?
) {
    AUTO("Auto (115200 → 38400)", null),
    BAUD_115200("115200", 115_200),
    BAUD_38400("38400", 38_400),
    BAUD_500000("500000", 500_000);

    companion object {
        fun fromName(name: String?): UsbBaudRateOption =
            entries.firstOrNull { it.name == name } ?: AUTO
    }
}

/**
 * Summary of an attached USB-to-Serial converter recognized by `usb-serial-for-android`.
 */
data class UsbSerialDeviceInfo(
    val deviceId: Int,
    val deviceName: String,
    val vendorId: Int,
    val productId: Int,
    val displayName: String,
    val driverName: String,
    val hasPermission: Boolean
) {
    val vidPidHex: String
        get() = "%04X:%04X".format(Locale.US, vendorId, productId)

    val stableId: String
        get() = "USB:$vidPidHex"
}

/**
 * Pure byte-level serial port abstraction allowing unit tests to verify framing,
 * auto-baud fallback, timeouts, and teardown without Android `UsbManager` mocks.
 */
interface SerialBytePort {
    fun open()
    fun setParameters(baudRate: Int, dataBits: Int, stopBits: Int, parity: Int)
    fun setDtr(value: Boolean)
    fun setRts(value: Boolean)
    fun write(data: ByteArray, timeoutMs: Int)
    fun read(dest: ByteArray, timeoutMs: Int): Int
    fun purgeBuffers()
    fun close()

    companion object {
        const val DATA_BITS_8 = 8
        const val STOP_BITS_1 = 1
        const val PARITY_NONE = 0
    }
}

/**
 * Pure serial ELM327 session implementing [ObdTransport] over any [SerialBytePort].
 *
 * - Configures 8N1 (`8` data bits, `1` stop bit, `PARITY_NONE`) and asserts `DTR = true`, `RTS = true`
 * - Supports `Auto (115200 -> 38400)` baud probing with 1200ms fallback
 * - Serializes every command with a Kotlin [Mutex] and waits for the `>` prompt delimiter
 */
class SerialElmSession(
    private val portFactory: () -> SerialBytePort,
    private val baudRateOption: UsbBaudRateOption = UsbBaudRateOption.AUTO,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val commandTimeoutMs: Long = DEFAULT_COMMAND_TIMEOUT_MS,
    private val autoBaudProbeTimeoutMs: Long = AUTO_BAUD_PROBE_TIMEOUT_MS,
    private val atzSettleDelayMs: Long = ElmProtocol.ATZ_SETTLE_DELAY_MS,
    private val onLog: ((ElmLogDirection, String) -> Unit)? = null
) : ObdTransport {

    private val commandMutex = Mutex()
    private var activePort: SerialBytePort? = null

    @Volatile
    override var isConnected: Boolean = false
        private set

    @Volatile
    override var adapterInfo: String? = null
        private set

    @Volatile
    var negotiatedBaudRate: Int? = null
        private set

    override val preservesPromptDelimiter: Boolean = false

    override val initializesOnConnect: Boolean = true

    override suspend fun connect() = withContext(ioDispatcher) {
        commandMutex.withLock {
            if (isConnected) return@withLock

            var openedPort: SerialBytePort? = null
            try {
                openedPort = portFactory()
                openedPort.open()
                activePort = openedPort

                val selectedBaud = negotiateBaudRateLocked(openedPort)
                negotiatedBaudRate = selectedBaud
                isConnected = true

                // Drain stale bytes before ATZ..ATSP0 handshake.
                drainPortBuffer(openedPort)

                val initResponses = ElmProtocol.INIT_COMMANDS.map { command ->
                    val resp = sendCommandLocked(command, logTraffic = true, timeoutMs = commandTimeoutMs)
                    if (command == "ATZ" && atzSettleDelayMs > 0L) {
                        delay(atzSettleDelayMs.milliseconds)
                        drainPortBuffer(openedPort)
                    }
                    resp
                }

                val banner = ElmProtocol.sanitizeAdapterBanner(
                    raw = initResponses.firstOrNull().orEmpty(),
                    fallback = "ELM327 USB"
                )
                adapterInfo = "$banner @ ${selectedBaud}bps"
                onLog?.invoke(ElmLogDirection.INFO, "Initialized USB adapter: $adapterInfo")
            } catch (e: Exception) {
                closeResourcesLocked(fallbackPort = openedPort)
                throw when (e) {
                    is IOException -> IOException(
                        "USB Serial ELM327 connection failed: ${e.message ?: "I/O error"}",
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
                onLog?.invoke(ElmLogDirection.INFO, "Closing USB Serial port")
            }
            closeResourcesLocked()
        }
    }

    /**
     * Immediately tears down the underlying serial port (e.g., when USB OTG cable is detached).
     */
    fun forceCloseOnDetach() {
        isConnected = false
        adapterInfo = null
        negotiatedBaudRate = null
        val port = activePort
        activePort = null
        runCatching { port?.close() }
    }

    private fun configurePortLocked(port: SerialBytePort, baudRate: Int) {
        port.setParameters(
            baudRate = baudRate,
            dataBits = SerialBytePort.DATA_BITS_8,
            stopBits = SerialBytePort.STOP_BITS_1,
            parity = SerialBytePort.PARITY_NONE
        )
        runCatching { port.setDtr(true) }
        runCatching { port.setRts(true) }
        runCatching { port.purgeBuffers() }
    }

    private fun negotiateBaudRateLocked(port: SerialBytePort): Int {
        val fixed = baudRateOption.fixedBaudRate
        if (fixed != null) {
            onLog?.invoke(ElmLogDirection.INFO, "Configuring USB Serial at fixed $fixed baud (8N1, DTR/RTS)")
            configurePortLocked(port, fixed)
            return fixed
        }

        // Auto mode: probe 115200 first; fall back to 38400 if no valid '>' prompt arrives within 1200ms.
        onLog?.invoke(ElmLogDirection.INFO, "Probing USB Serial at 115200 baud…")
        configurePortLocked(port, PRIMARY_AUTO_BAUD)
        drainPortBuffer(port)

        if (probeBaudLocked(port, PRIMARY_AUTO_BAUD)) {
            onLog?.invoke(ElmLogDirection.INFO, "USB Serial auto-baud locked at 115200 bps")
            return PRIMARY_AUTO_BAUD
        }

        onLog?.invoke(ElmLogDirection.INFO, "No prompt at 115200 bps — falling back to 38400 bps")
        configurePortLocked(port, FALLBACK_AUTO_BAUD)
        drainPortBuffer(port)
        return FALLBACK_AUTO_BAUD
    }

    private fun probeBaudLocked(port: SerialBytePort, baudRate: Int): Boolean {
        return try {
            val probeCmd = "ATI"
            port.write("$probeCmd\r".toByteArray(Charsets.US_ASCII), WRITE_TIMEOUT_MS)
            val raw = readUntilPromptLocked(port, probeCmd, autoBaudProbeTimeoutMs)
            val cleaned = ElmProtocol.sanitizeResponse(rawResponse = raw, command = probeCmd)
            val validPrompt = raw.indexOf(ElmProtocol.PROMPT_CHAR) >= 0 &&
                (cleaned.isEmpty() || cleaned.any { it in '\u0020'..'\u007E' })
            if (validPrompt) {
                onLog?.invoke(ElmLogDirection.INFO, "Probe at $baudRate bps succeeded (${cleaned.ifBlank { "prompt OK" }})")
            }
            validPrompt
        } catch (_: Exception) {
            false
        }
    }

    private fun sendCommandLocked(
        command: String,
        logTraffic: Boolean,
        timeoutMs: Long
    ): String {
        val port = activePort
        check(isConnected && port != null) {
            "UsbSerialTransport is not connected"
        }

        val trimmedCommand = command.trim()
        require(trimmedCommand.isNotEmpty()) { "Command must not be blank" }

        if (logTraffic) {
            onLog?.invoke(ElmLogDirection.TX, trimmedCommand)
        }

        try {
            val payload = "$trimmedCommand\r".toByteArray(Charsets.US_ASCII)
            port.write(payload, WRITE_TIMEOUT_MS)
        } catch (e: IOException) {
            closeResourcesLocked()
            val message = "Lost USB Serial connection while sending '$trimmedCommand'"
            if (logTraffic) onLog?.invoke(ElmLogDirection.ERROR, message)
            throw IOException(message, e)
        }

        val raw = try {
            readUntilPromptLocked(port, trimmedCommand, timeoutMs)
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

    private fun readUntilPromptLocked(
        port: SerialBytePort,
        command: String,
        timeoutMs: Long
    ): String {
        val buffer = ByteArray(READ_BUFFER_SIZE)
        val collected = StringBuilder()
        val deadlineNanos = System.nanoTime() + timeoutMs * NANOS_PER_MS

        while (true) {
            val remainingMs = (deadlineNanos - System.nanoTime()) / NANOS_PER_MS
            if (remainingMs <= 0L) {
                throw ElmProtocolException(
                    "Timed out waiting for USB ELM327 '>' prompt for '$command' after ${timeoutMs}ms"
                )
            }

            val sliceTimeout = remainingMs.coerceIn(1L, READ_SLICE_TIMEOUT_MS).toInt()
            val readCount = try {
                port.read(buffer, sliceTimeout)
            } catch (e: IOException) {
                closeResourcesLocked()
                throw IOException("Lost USB Serial connection while reading '$command'", e)
            }

            if (readCount > 0) {
                val chunk = String(buffer, 0, readCount, Charsets.US_ASCII)
                collected.append(chunk)
                if (chunk.indexOf(ElmProtocol.PROMPT_CHAR) >= 0) {
                    return collected.toString()
                }
            }
        }
    }

    private fun drainPortBuffer(port: SerialBytePort) {
        val buffer = ByteArray(READ_BUFFER_SIZE)
        runCatching { port.purgeBuffers() }
        try {
            repeat(MAX_DRAIN_READS) {
                val count = port.read(buffer, DRAIN_READ_TIMEOUT_MS)
                if (count <= 0) return
            }
        } catch (_: IOException) {
            // Ignore drain errors; real failures surface during handshake.
        }
    }

    private fun closeResourcesLocked(fallbackPort: SerialBytePort? = null) {
        isConnected = false
        adapterInfo = null
        negotiatedBaudRate = null

        val target = activePort ?: fallbackPort
        activePort = null
        runCatching { target?.close() }
    }

    companion object {
        const val PRIMARY_AUTO_BAUD = 115_200
        const val FALLBACK_AUTO_BAUD = 38_400
        const val DEFAULT_COMMAND_TIMEOUT_MS = 4_000L
        const val AUTO_BAUD_PROBE_TIMEOUT_MS = 1_200L
        private const val WRITE_TIMEOUT_MS = 1_500
        private const val READ_SLICE_TIMEOUT_MS = 200L
        private const val DRAIN_READ_TIMEOUT_MS = 40
        private const val MAX_DRAIN_READS = 8
        private const val READ_BUFFER_SIZE = 256
        private const val NANOS_PER_MS = 1_000_000L
    }
}

/**
 * Android USB Host OTG ELM327 transport backed by `usb-serial-for-android`.
 *
 * Listens for [UsbManager.ACTION_USB_DEVICE_DETACHED] with [ContextCompat.RECEIVER_NOT_EXPORTED]
 * to tear down the transport immediately if the OTG cable is unplugged.
 */
class UsbSerialTransport(
    private val context: Context,
    val deviceInfo: UsbSerialDeviceInfo,
    private val baudRateOption: UsbBaudRateOption = UsbBaudRateOption.AUTO,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val onDeviceDetached: (() -> Unit)? = null,
    private val onLog: ((ElmLogDirection, String) -> Unit)? = null
) : ObdTransport {

    private val appContext = context.applicationContext
    private var detachReceiver: BroadcastReceiver? = null

    private val session = SerialElmSession(
        portFactory = { openAndroidUsbPort() },
        baudRateOption = baudRateOption,
        ioDispatcher = ioDispatcher,
        onLog = onLog
    )

    override val isConnected: Boolean
        get() = session.isConnected

    override val adapterInfo: String?
        get() = session.adapterInfo

    override val preservesPromptDelimiter: Boolean
        get() = session.preservesPromptDelimiter

    override val initializesOnConnect: Boolean
        get() = session.initializesOnConnect

    override suspend fun connect() {
        registerDetachReceiver()
        try {
            session.connect()
        } catch (e: Exception) {
            unregisterDetachReceiver()
            throw e
        }
    }

    override suspend fun sendCommand(command: String): String = session.sendCommand(command)

    override suspend fun sendCommand(command: String, timeoutMs: Long): String =
        session.sendCommand(command, timeoutMs)

    override suspend fun disconnect() {
        unregisterDetachReceiver()
        session.disconnect()
    }

    private fun openAndroidUsbPort(): SerialBytePort {
        val usbManager = appContext.getSystemService(Context.USB_SERVICE) as? UsbManager
            ?: throw IllegalStateException("USB Host service is unavailable on this device.")

        val drivers = UsbSerialProber.getDefaultProber().findAllDrivers(usbManager)
        val matchedDriver = drivers.firstOrNull { it.device.deviceId == deviceInfo.deviceId }
            ?: drivers.firstOrNull {
                it.device.vendorId == deviceInfo.vendorId && it.device.productId == deviceInfo.productId
            }
            ?: throw IOException(
                "USB Serial adapter ${deviceInfo.displayName} (${deviceInfo.vidPidHex}) is not attached."
            )

        val usbDevice = matchedDriver.device
        if (!usbManager.hasPermission(usbDevice)) {
            throw SecurityException(
                "USB permission is required for ${deviceInfo.displayName}. Tap Connect again to grant access."
            )
        }

        val connection = usbManager.openDevice(usbDevice)
            ?: throw IOException("Unable to open USB device connection for ${deviceInfo.displayName}.")

        val usbPort = matchedDriver.ports.firstOrNull()
            ?: run {
                connection.close()
                throw IOException("No serial ports exposed by ${deviceInfo.displayName}.")
            }

        return AndroidUsbSerialPortAdapter(usbPort = usbPort, connection = connection)
    }

    private fun registerDetachReceiver() {
        if (detachReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action != UsbManager.ACTION_USB_DEVICE_DETACHED) return
                val detached = extractUsbDevice(intent) ?: return
                val matches = detached.deviceId == deviceInfo.deviceId ||
                    (detached.vendorId == deviceInfo.vendorId && detached.productId == deviceInfo.productId)
                if (matches) {
                    onLog?.invoke(
                        ElmLogDirection.ERROR,
                        "USB OTG cable detached (${deviceInfo.displayName}) — disconnecting"
                    )
                    session.forceCloseOnDetach()
                    unregisterDetachReceiver()
                    onDeviceDetached?.invoke()
                }
            }
        }
        val filter = IntentFilter(UsbManager.ACTION_USB_DEVICE_DETACHED)
        ContextCompat.registerReceiver(appContext, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        detachReceiver = receiver
    }

    private fun unregisterDetachReceiver() {
        val receiver = detachReceiver ?: return
        detachReceiver = null
        runCatching { appContext.unregisterReceiver(receiver) }
    }
}

private class AndroidUsbSerialPortAdapter(
    private val usbPort: UsbSerialPort,
    private val connection: UsbDeviceConnection
) : SerialBytePort {

    override fun open() {
        usbPort.open(connection)
    }

    override fun setParameters(baudRate: Int, dataBits: Int, stopBits: Int, parity: Int) {
        val mappedStopBits = when (stopBits) {
            SerialBytePort.STOP_BITS_1 -> UsbSerialPort.STOPBITS_1
            else -> UsbSerialPort.STOPBITS_1
        }
        val mappedParity = when (parity) {
            SerialBytePort.PARITY_NONE -> UsbSerialPort.PARITY_NONE
            else -> UsbSerialPort.PARITY_NONE
        }
        usbPort.setParameters(baudRate, dataBits, mappedStopBits, mappedParity)
    }

    override fun setDtr(value: Boolean) {
        usbPort.dtr = value
    }

    override fun setRts(value: Boolean) {
        usbPort.rts = value
    }

    override fun write(data: ByteArray, timeoutMs: Int) {
        usbPort.write(data, timeoutMs)
    }

    override fun read(dest: ByteArray, timeoutMs: Int): Int {
        return usbPort.read(dest, timeoutMs)
    }

    override fun purgeBuffers() {
        runCatching { usbPort.purgeHwBuffers(true, true) }
    }

    override fun close() {
        runCatching { usbPort.close() }
        runCatching { connection.close() }
    }
}

/**
 * Helper for discovering attached USB-to-Serial ELM327 cables and requesting runtime USB permission
 * cleanly using Android 14+ compliant explicit package-scoped intents and `RECEIVER_NOT_EXPORTED`.
 */
object UsbSerialHelper {
    const val ACTION_USB_PERMISSION = "com.andon0v.opentorque.action.USB_SERIAL_PERMISSION"

    fun isUsbHostSupported(context: Context): Boolean {
        val usbManager = context.applicationContext.getSystemService(Context.USB_SERVICE) as? UsbManager
        return usbManager != null
    }

    fun discoverDevices(context: Context): List<UsbSerialDeviceInfo> {
        val usbManager = context.applicationContext.getSystemService(Context.USB_SERVICE) as? UsbManager
            ?: return emptyList()
        val drivers = runCatching {
            UsbSerialProber.getDefaultProber().findAllDrivers(usbManager)
        }.getOrDefault(emptyList())

        return drivers.map { driver ->
            val dev = driver.device
            val driverChip = friendlyDriverName(driver.javaClass.simpleName)
            val product = dev.productName?.trim().takeIf { !it.isNullOrBlank() }
            val manufacturer = dev.manufacturerName?.trim().takeIf { !it.isNullOrBlank() }
            val label = when {
                product != null && manufacturer != null && !product.contains(manufacturer, ignoreCase = true) ->
                    "$manufacturer $product"
                product != null -> product
                manufacturer != null -> "$manufacturer ($driverChip)"
                else -> "USB Serial ($driverChip)"
            }
            UsbSerialDeviceInfo(
                deviceId = dev.deviceId,
                deviceName = dev.deviceName,
                vendorId = dev.vendorId,
                productId = dev.productId,
                displayName = label,
                driverName = driverChip,
                hasPermission = usbManager.hasPermission(dev)
            )
        }
    }

    fun hasPermission(context: Context, info: UsbSerialDeviceInfo): Boolean {
        val usbManager = context.applicationContext.getSystemService(Context.USB_SERVICE) as? UsbManager
            ?: return false
        val device = findDevice(usbManager, info) ?: return false
        return usbManager.hasPermission(device)
    }

    /**
     * Requests runtime USB permission for [info] if not already granted.
     * Uses an explicit package-scoped [Intent] with [PendingIntent.FLAG_MUTABLE] and
     * [ContextCompat.RECEIVER_NOT_EXPORTED] for Android 14+ (API 34+) compliance.
     */
    fun requestPermission(
        context: Context,
        info: UsbSerialDeviceInfo,
        onResult: (granted: Boolean) -> Unit
    ) {
        val appCtx = context.applicationContext
        val usbManager = appCtx.getSystemService(Context.USB_SERVICE) as? UsbManager
        if (usbManager == null) {
            onResult(false)
            return
        }

        val device = findDevice(usbManager, info)
        if (device == null) {
            onResult(false)
            return
        }

        if (usbManager.hasPermission(device)) {
            onResult(true)
            return
        }

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action != ACTION_USB_PERMISSION) return
                val grantedDevice = extractUsbDevice(intent)
                val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false) &&
                    (grantedDevice == null || grantedDevice.deviceId == device.deviceId)
                runCatching { appCtx.unregisterReceiver(this) }
                onResult(granted)
            }
        }

        val filter = IntentFilter(ACTION_USB_PERMISSION)
        ContextCompat.registerReceiver(appCtx, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)

        val permissionIntent = Intent(ACTION_USB_PERMISSION).setPackage(appCtx.packageName)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        val pendingIntent = PendingIntent.getBroadcast(appCtx, device.deviceId, permissionIntent, flags)
        usbManager.requestPermission(device, pendingIntent)
    }

    private fun findDevice(usbManager: UsbManager, info: UsbSerialDeviceInfo): UsbDevice? {
        val devices = usbManager.deviceList.values
        return devices.firstOrNull { it.deviceId == info.deviceId }
            ?: devices.firstOrNull { it.vendorId == info.vendorId && it.productId == info.productId }
    }

    private fun friendlyDriverName(simpleName: String): String = when {
        simpleName.contains("Ftdi", ignoreCase = true) -> "FTDI"
        simpleName.contains("Cp21", ignoreCase = true) -> "CP210x"
        simpleName.contains("Ch34", ignoreCase = true) -> "CH340/CH341"
        simpleName.contains("Prolific", ignoreCase = true) -> "PL2303"
        simpleName.contains("CdcAcm", ignoreCase = true) -> "CDC/ACM"
        else -> simpleName.removeSuffix("SerialDriver").ifBlank { "USB Serial" }
    }
}

private fun extractUsbDevice(intent: Intent): UsbDevice? {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
    } else {
        @Suppress("DEPRECATION")
        intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
    }
}

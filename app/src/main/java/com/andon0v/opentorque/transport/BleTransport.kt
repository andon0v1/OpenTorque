package com.andon0v.opentorque.transport

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import com.andon0v.opentorque.obd.ElmLogDirection
import com.andon0v.opentorque.obd.ElmProtocol
import com.andon0v.opentorque.obd.ElmProtocolException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.IOException
import kotlin.time.Duration.Companion.milliseconds

/**
 * BLE 4.0 GATT ELM327 transport implementing [ObdTransport].
 *
 * Guarantees:
 * - Serializes every GATT operation & OBD command with coroutine mutexes and timeouts
 * - Uses API 33+ `ByteArray` GATT callback/write overloads with pre-API-33 fallbacks
 * - Reassembles fragmented notifications via [BleResponseReassembler] until `>` prompt
 * - Discovers known ELM327 profiles (`FFF0`, `FFE0/FFE1`, `18F0`, Nordic UART) with dynamic fallback
 * - Runs `ATZ`, `ATE0`, `ATL0`, `ATS0`, `ATH0`, `ATSP0` during [connect]
 * - Always disconnects, closes, and nulls [BluetoothGatt] on disconnect or error
 */
class BleTransport(
    private val context: Context,
    val deviceAddress: String,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val commandTimeoutMs: Long = DEFAULT_COMMAND_TIMEOUT_MS,
    private val connectTimeoutMs: Long = DEFAULT_CONNECT_TIMEOUT_MS,
    private val onLog: ((ElmLogDirection, String) -> Unit)? = null
) : ObdTransport {

    private val commandMutex = Mutex()
    private val gattOpMutex = Mutex()
    private val reassembler = BleResponseReassembler()

    @Volatile
    override var isConnected: Boolean = false
        private set

    @Volatile
    override var adapterInfo: String? = null
        private set

    override val preservesPromptDelimiter: Boolean = false
    override val initializesOnConnect: Boolean = true

    private var bluetoothGatt: BluetoothGatt? = null
    private var notifyCharacteristic: BluetoothGattCharacteristic? = null
    private var writeCharacteristic: BluetoothGattCharacteristic? = null
    private var activeProfile: BleGattProfile? = null

    @Volatile
    private var connectDeferred: CompletableDeferred<Unit>? = null

    @Volatile
    private var servicesDeferred: CompletableDeferred<List<DiscoveredService>>? = null

    @Volatile
    private var mtuDeferred: CompletableDeferred<Int>? = null

    @Volatile
    private var descriptorWriteDeferred: CompletableDeferred<Unit>? = null

    @Volatile
    private var characteristicWriteDeferred: CompletableDeferred<Unit>? = null

    @Volatile
    private var responseDeferred: CompletableDeferred<String>? = null

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            when {
                status != BluetoothGatt.GATT_SUCCESS -> {
                    val error = IOException("BLE GATT error (status $status) while connecting to $deviceAddress.")
                    connectDeferred?.completeExceptionally(error)
                    failPendingOperations(error)
                    closeGattStateOnly(gatt)
                }

                newState == BluetoothProfile.STATE_CONNECTED -> {
                    connectDeferred?.complete(Unit)
                }

                newState == BluetoothProfile.STATE_DISCONNECTED -> {
                    val error = IOException("BLE adapter disconnected ($deviceAddress).")
                    connectDeferred?.completeExceptionally(error)
                    failPendingOperations(error)
                    closeGattStateOnly(gatt)
                }
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                servicesDeferred?.completeExceptionally(
                    IOException("BLE service discovery failed (status $status).")
                )
                return
            }
            val mapped = gatt.services.map { service ->
                DiscoveredService(
                    uuid = service.uuid,
                    characteristics = service.characteristics.map { ch ->
                        val props = ch.properties
                        val canNotify = (props and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0 ||
                            (props and BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0
                        val canWrite = (props and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0 ||
                            (props and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
                        DiscoveredCharacteristic(
                            uuid = ch.uuid,
                            canNotifyOrIndicate = canNotify,
                            canWrite = canWrite
                        )
                    }
                )
            }
            servicesDeferred?.complete(mapped)
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            mtuDeferred?.complete(mtu)
        }

        override fun onDescriptorWrite(
            gatt: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int
        ) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                descriptorWriteDeferred?.complete(Unit)
            } else {
                descriptorWriteDeferred?.completeExceptionally(
                    IOException("Failed to enable BLE notifications (CCCD status $status).")
                )
            }
        }

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int
        ) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                characteristicWriteDeferred?.complete(Unit)
            } else {
                characteristicWriteDeferred?.completeExceptionally(
                    IOException("BLE characteristic write failed (status $status).")
                )
            }
        }

        // API 33+ (TIRAMISU) non-deprecated callback
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            handleNotificationBytes(characteristic, value)
        }

        // Pre-API 33 fallback callback
        @Suppress("DEPRECATION")
        @Deprecated("Deprecated in Java")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            val bytes = characteristic.value ?: return
            handleNotificationBytes(characteristic, bytes)
        }
    }

    private fun handleNotificationBytes(
        characteristic: BluetoothGattCharacteristic,
        value: ByteArray
    ) {
        if (notifyCharacteristic?.uuid != null && characteristic.uuid != notifyCharacteristic?.uuid) {
            return
        }
        try {
            val complete = reassembler.appendChunk(value)
            if (complete != null) {
                responseDeferred?.complete(complete)
            }
        } catch (e: Exception) {
            responseDeferred?.completeExceptionally(e)
        }
    }

    @SuppressLint("MissingPermission")
    override suspend fun connect() = withContext(ioDispatcher) {
        commandMutex.withLock {
            if (isConnected) return@withLock

            if (!BluetoothPermissions.hasConnectPermission(context)) {
                throw SecurityException(
                    "Bluetooth permission (BLUETOOTH_CONNECT) is required for BLE connections."
                )
            }

            val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
                ?: throw IllegalStateException("Bluetooth adapter is unavailable on this device.")

            if (!adapter.isEnabled) {
                throw IllegalStateException("Bluetooth is turned off. Enable Bluetooth and try again.")
            }

            val device = try {
                adapter.getRemoteDevice(deviceAddress)
            } catch (e: IllegalArgumentException) {
                throw IllegalArgumentException("Invalid BLE MAC address: $deviceAddress", e)
            }

            onLog?.invoke(ElmLogDirection.INFO, "Connecting BLE GATT to $deviceAddress…")

            try {
                awaitGattCooldown()
                val gatt = gattOpMutex.withLock {
                    val deferred = CompletableDeferred<Unit>()
                    connectDeferred = deferred
                    val opened = device.connectGatt(
                        context,
                        false,
                        gattCallback,
                        BluetoothDevice.TRANSPORT_LE
                    ) ?: throw IOException("connectGatt returned null for $deviceAddress.")
                    bluetoothGatt = opened
                    withTimeout(connectTimeoutMs) { deferred.await() }
                    opened
                }

                // Best-effort MTU negotiation for fewer fragmented ELM327 responses.
                gattOpMutex.withLock {
                    val deferred = CompletableDeferred<Int>()
                    mtuDeferred = deferred
                    if (gatt.requestMtu(PREFERRED_MTU)) {
                        runCatching { withTimeout(GATT_MTU_TIMEOUT_MS) { deferred.await() } }
                    }
                    mtuDeferred = null
                }

                val discoveredServices = gattOpMutex.withLock {
                    val deferred = CompletableDeferred<List<DiscoveredService>>()
                    servicesDeferred = deferred
                    if (!gatt.discoverServices()) {
                        throw IOException("Failed to start BLE service discovery.")
                    }
                    withTimeout(connectTimeoutMs) { deferred.await() }
                }

                val profile = BleGattProfiles.selectProfile(discoveredServices)
                    ?: throw IOException(
                        "No compatible ELM327 BLE GATT service found (expected FFF0, FFE0/FFE1, 18F0, or Nordic UART)."
                    )

                val service = gatt.getService(profile.serviceUuid)
                    ?: throw IOException("Discovered BLE service ${profile.serviceUuid} disappeared.")
                val notifyChar = service.getCharacteristic(profile.notifyUuid)
                    ?: throw IOException("BLE notify characteristic ${profile.notifyUuid} not found.")
                val writeChar = service.getCharacteristic(profile.writeUuid)
                    ?: throw IOException("BLE write characteristic ${profile.writeUuid} not found.")

                activeProfile = profile
                notifyCharacteristic = notifyChar
                writeCharacteristic = writeChar
                onLog?.invoke(ElmLogDirection.INFO, "Matched BLE profile: ${profile.name}")

                enableNotificationsLocked(gatt, notifyChar)

                reassembler.reset()
                isConnected = true

                val initResponses = ElmProtocol.INIT_COMMANDS.map { cmd ->
                    val resp = sendCommandLocked(cmd, logTraffic = true, timeoutMs = commandTimeoutMs)
                    if (cmd == "ATZ") {
                        delay(ElmProtocol.ATZ_SETTLE_DELAY_MS.milliseconds)
                        reassembler.reset()
                    }
                    resp
                }
                val banner = ElmProtocol.sanitizeAdapterBanner(
                    raw = initResponses.firstOrNull().orEmpty(),
                    fallback = "ELM327 BLE"
                )
                adapterInfo = "$banner (${profile.name})"
                onLog?.invoke(ElmLogDirection.INFO, "Initialized BLE adapter: $adapterInfo")
            } catch (e: Exception) {
                onLog?.invoke(ElmLogDirection.ERROR, e.message ?: "BLE connection failed")
                closeResourcesLocked()
                throw e
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun enableNotificationsLocked(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic
    ) = gattOpMutex.withLock {
        if (!gatt.setCharacteristicNotification(characteristic, true)) {
            throw IOException("setCharacteristicNotification failed for ${characteristic.uuid}.")
        }

        val cccd = characteristic.getDescriptor(BleGattProfiles.CLIENT_CHARACTERISTIC_CONFIG_UUID)
            ?: return@withLock // Some BLE clones stream notifications without an explicit CCCD.

        val value = if ((characteristic.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0) {
            BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        } else {
            BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
        }

        val deferred = CompletableDeferred<Unit>()
        descriptorWriteDeferred = deferred

        val started = writeDescriptorCompat(gatt, cccd, value)
        if (!started) {
            descriptorWriteDeferred = null
            throw IOException("Failed to initiate CCCD descriptor write for ${characteristic.uuid}.")
        }
        withTimeout(commandTimeoutMs) { deferred.await() }
        descriptorWriteDeferred = null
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

    @SuppressLint("MissingPermission")
    private suspend fun sendCommandLocked(
        command: String,
        logTraffic: Boolean,
        timeoutMs: Long
    ): String {
        val gatt = bluetoothGatt
        val writeChar = writeCharacteristic
        check(isConnected && gatt != null && writeChar != null) {
            "BleTransport is not connected"
        }

        val trimmed = command.trim()
        require(trimmed.isNotEmpty()) { "Command must not be blank" }

        if (logTraffic) onLog?.invoke(ElmLogDirection.TX, trimmed)

        val payload = "$trimmed\r".toByteArray(Charsets.US_ASCII)
        val respDeferred = CompletableDeferred<String>()
        reassembler.reset()
        responseDeferred = respDeferred

        try {
            gattOpMutex.withLock {
                val writeDef = CompletableDeferred<Unit>()
                characteristicWriteDeferred = writeDef
                val writeType = if ((writeChar.properties and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0) {
                    BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                } else {
                    BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                }
                val started = writeCharacteristicCompat(gatt, writeChar, payload, writeType)
                if (!started) {
                    characteristicWriteDeferred = null
                    throw IOException("Failed to initiate BLE write for '$trimmed'.")
                }
                withTimeout(timeoutMs) { writeDef.await() }
                characteristicWriteDeferred = null
            }

            val raw = withTimeout(timeoutMs) { respDeferred.await() }
            val cleaned = ElmProtocol.sanitizeResponse(rawResponse = raw, command = trimmed)
            if (logTraffic) onLog?.invoke(ElmLogDirection.RX, cleaned.ifEmpty { "(empty)" })
            return cleaned
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            val timeoutErr = ElmProtocolException(
                "BLE timeout waiting for ELM327 '>' prompt for '$trimmed' after ${timeoutMs}ms",
                e
            )
            if (logTraffic) onLog?.invoke(ElmLogDirection.ERROR, timeoutErr.message.orEmpty())
            throw timeoutErr
        } catch (e: Exception) {
            if (logTraffic) onLog?.invoke(ElmLogDirection.ERROR, e.message ?: "BLE error for '$trimmed'")
            throw e
        } finally {
            responseDeferred = null
            reassembler.reset()
        }
    }

    override suspend fun disconnect() = withContext(ioDispatcher) {
        commandMutex.withLock {
            if (bluetoothGatt != null) {
                onLog?.invoke(ElmLogDirection.INFO, "Closing BLE GATT connection ($deviceAddress)")
            }
            closeResourcesLocked()
        }
    }

    @SuppressLint("MissingPermission")
    private fun writeCharacteristicCompat(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        payload: ByteArray,
        writeType: Int
    ): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeCharacteristic(characteristic, payload, writeType) == BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            run {
                characteristic.writeType = writeType
                characteristic.value = payload
                gatt.writeCharacteristic(characteristic)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun writeDescriptorCompat(
        gatt: BluetoothGatt,
        descriptor: BluetoothGattDescriptor,
        value: ByteArray
    ): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeDescriptor(descriptor, value) == BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            run {
                descriptor.value = value
                gatt.writeDescriptor(descriptor)
            }
        }
    }

    private fun failPendingOperations(error: Throwable) {
        servicesDeferred?.completeExceptionally(error)
        mtuDeferred?.completeExceptionally(error)
        descriptorWriteDeferred?.completeExceptionally(error)
        characteristicWriteDeferred?.completeExceptionally(error)
        responseDeferred?.completeExceptionally(error)
    }

    private suspend fun awaitGattCooldown() {
        val lastClosed = lastClosedMonotonicMs
        if (lastClosed <= 0L) return
        val elapsedMs = (System.nanoTime() / NANOS_PER_MS) - lastClosed
        val remainingMs = ElmProtocol.SOCKET_COOLDOWN_MS - elapsedMs
        if (remainingMs > 0L) {
            onLog?.invoke(ElmLogDirection.INFO, "Waiting ${remainingMs}ms BLE cooldown before reconnect")
            delay(remainingMs.milliseconds)
        }
    }

    @SuppressLint("MissingPermission")
    private fun closeGattStateOnly(gatt: BluetoothGatt) {
        isConnected = false
        adapterInfo = null
        activeProfile = null
        notifyCharacteristic = null
        writeCharacteristic = null
        reassembler.reset()
        if (bluetoothGatt === gatt) {
            runCatching { gatt.close() }
            bluetoothGatt = null
            lastClosedMonotonicMs = System.nanoTime() / NANOS_PER_MS
        }
    }

    @SuppressLint("MissingPermission")
    private fun closeResourcesLocked() {
        val hadGatt = bluetoothGatt != null || isConnected
        isConnected = false
        adapterInfo = null
        activeProfile = null
        notifyCharacteristic = null
        writeCharacteristic = null
        reassembler.reset()
        failPendingOperations(IOException("BLE connection closed."))

        val gatt = bluetoothGatt
        bluetoothGatt = null
        if (gatt != null) {
            runCatching { gatt.disconnect() }
            runCatching { gatt.close() }
        }
        if (hadGatt) {
            lastClosedMonotonicMs = System.nanoTime() / NANOS_PER_MS
        }
    }

    companion object {
        const val DEFAULT_COMMAND_TIMEOUT_MS = 4_000L
        const val DEFAULT_CONNECT_TIMEOUT_MS = 10_000L
        private const val GATT_MTU_TIMEOUT_MS = 2_000L
        private const val PREFERRED_MTU = 185
        private const val NANOS_PER_MS = 1_000_000L

        @Volatile
        private var lastClosedMonotonicMs: Long = 0L
    }
}

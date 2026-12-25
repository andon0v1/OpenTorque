package com.andon0v.opentorque.transport

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

/**
 * Lightweight descriptor for a discovered BLE 4.0 ELM327 adapter.
 */
data class BleDeviceInfo(
    val name: String,
    val address: String,
    val rssi: Int
)

sealed interface BleScanStartResult {
    data object Started : BleScanStartResult
    data object PermissionDenied : BleScanStartResult
    data object BluetoothUnavailable : BleScanStartResult
    data object BluetoothDisabled : BleScanStartResult
    data class Failed(val reason: String) : BleScanStartResult
}

/**
 * Permission-guarded BLE scanner for discovering nearby ELM327 4.0 adapters.
 * Automatically stops scanning after [scanTimeoutMs] to conserve battery.
 */
class BleScannerHelper(
    private val context: Context,
    private val scanTimeoutMs: Long = DEFAULT_SCAN_TIMEOUT_MS
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var autoStopJob: Job? = null

    private val discoveredMap = LinkedHashMap<String, BleDeviceInfo>()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _devices = MutableStateFlow<List<BleDeviceInfo>>(emptyList())
    val devices: StateFlow<List<BleDeviceInfo>> = _devices.asStateFlow()

    private val _scanError = MutableStateFlow<String?>(null)
    val scanError: StateFlow<String?> = _scanError.asStateFlow()

    private val scanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            if (!BluetoothPermissions.hasConnectPermission(context)) return
            val device = result.device ?: return
            val address = device.address ?: return
            val rawName = try {
                device.name ?: result.scanRecord?.deviceName
            } catch (_: SecurityException) {
                result.scanRecord?.deviceName
            }
            val safeName = rawName?.trim().takeUnless { it.isNullOrEmpty() } ?: return
            val info = BleDeviceInfo(
                name = safeName,
                address = address,
                rssi = result.rssi
            )
            synchronized(discoveredMap) {
                discoveredMap[address] = info
                _devices.value = sortDevices(discoveredMap.values.toList())
            }
        }

        override fun onScanFailed(errorCode: Int) {
            _isScanning.value = false
            autoStopJob?.cancel()
            _scanError.value = "BLE scan failed (error code $errorCode)."
        }
    }

    @SuppressLint("MissingPermission")
    fun startScan(): BleScanStartResult {
        if (_isScanning.value) return BleScanStartResult.Started

        if (!BluetoothPermissions.hasScanPermission(context) ||
            !BluetoothPermissions.hasConnectPermission(context)
        ) {
            return BleScanStartResult.PermissionDenied
        }

        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
            ?: return BleScanStartResult.BluetoothUnavailable

        if (!adapter.isEnabled) {
            return BleScanStartResult.BluetoothDisabled
        }

        val scanner = adapter.bluetoothLeScanner
            ?: return BleScanStartResult.Failed("BLE scanner unavailable on this device.")

        synchronized(discoveredMap) {
            discoveredMap.clear()
            _devices.value = emptyList()
        }
        _scanError.value = null

        return try {
            val settings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .build()
            scanner.startScan(null, settings, scanCallback)
            _isScanning.value = true

            autoStopJob?.cancel()
            autoStopJob = scope.launch {
                delay(scanTimeoutMs.milliseconds)
                stopScan()
            }
            BleScanStartResult.Started
        } catch (e: SecurityException) {
            _scanError.value = e.message ?: "Bluetooth scan permission denied."
            BleScanStartResult.PermissionDenied
        } catch (e: Exception) {
            val message = e.message ?: "Unable to start BLE scan."
            _scanError.value = message
            BleScanStartResult.Failed(message)
        }
    }

    @SuppressLint("MissingPermission")
    fun stopScan() {
        autoStopJob?.cancel()
        autoStopJob = null

        if (!_isScanning.value) return
        _isScanning.value = false

        if (!BluetoothPermissions.hasScanPermission(context)) return
        try {
            val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
            adapter?.bluetoothLeScanner?.stopScan(scanCallback)
        } catch (_: Exception) {
            // Safe cleanup if Bluetooth was disabled while scanning.
        }
    }

    private fun sortDevices(list: List<BleDeviceInfo>): List<BleDeviceInfo> {
        val hints = listOf("OBD", "ELM", "VGATE", "VLINKER", "CARISTA", "VEEPEAK", "IOS-VLINK", "V-LINK", "BLE")
        return list.sortedWith(
            compareByDescending<BleDeviceInfo> { info ->
                val upper = info.name.uppercase()
                hints.any { upper.contains(it) }
            }.thenByDescending { it.rssi }
                .thenBy { it.name.lowercase() }
        )
    }

    companion object {
        const val DEFAULT_SCAN_TIMEOUT_MS = 12_000L
    }
}

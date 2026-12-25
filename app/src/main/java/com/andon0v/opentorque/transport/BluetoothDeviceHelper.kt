package com.andon0v.opentorque.transport

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat

/**
 * Lightweight descriptor for a paired Classic Bluetooth adapter.
 */
data class BluetoothDeviceInfo(
    val name: String,
    val address: String
)

/**
 * Result of querying paired Bluetooth devices from the system adapter.
 */
sealed interface PairedDevicesResult {
    data class Success(val devices: List<BluetoothDeviceInfo>) : PairedDevicesResult
    data object PermissionDenied : PairedDevicesResult
    data object BluetoothUnavailable : PairedDevicesResult
    data object BluetoothDisabled : PairedDevicesResult
}

object BluetoothPermissions {

    /**
     * Runtime permissions required before querying paired devices or opening SPP sockets.
     *
     * On Android 12 (API 31+) both `BLUETOOTH_CONNECT` and `BLUETOOTH_SCAN` are requested.
     * On Android 8–11 (API 26–30) `BLUETOOTH` and `BLUETOOTH_ADMIN` are install-time normal
     * permissions and no runtime prompt is needed for paired devices.
     */
    val requiredPermissions: Array<String>
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_SCAN
            )
        } else {
            emptyArray()
        }

    fun hasConnectPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun hasScanPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_SCAN
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun hasAllRequiredPermissions(context: Context): Boolean {
        return requiredPermissions.all { permission ->
            ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
        }
    }
}

/**
 * Helpers for checking adapter availability/state and creating system Bluetooth intents.
 */
object BluetoothStateHelper {

    fun isBluetoothSupported(context: Context): Boolean {
        val manager = context.getSystemService(BluetoothManager::class.java)
        return manager?.adapter != null
    }

    fun isBluetoothEnabled(context: Context): Boolean {
        val manager = context.getSystemService(BluetoothManager::class.java)
        return manager?.adapter?.isEnabled == true
    }

    fun createEnableBluetoothIntent(): Intent {
        return Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)
    }

    fun createBluetoothSettingsIntent(): Intent {
        return Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
    }
}

/**
 * Queries bonded (paired) Classic Bluetooth devices safely.
 *
 * Explicitly checks Android 12+ `BLUETOOTH_CONNECT` runtime permission before accessing
 * [BluetoothAdapter.getBondedDevices]. Likely OBD-II adapters (e.g., names
 * containing `OBD`, `ELM`, `VGATE`, `CARISTA`, `VLINKER`) are sorted first.
 */
@SuppressLint("MissingPermission")
fun getPairedBluetoothDevices(context: Context): PairedDevicesResult {
    if (!BluetoothPermissions.hasConnectPermission(context)) {
        return PairedDevicesResult.PermissionDenied
    }

    val bluetoothManager = context.getSystemService(BluetoothManager::class.java)
    val adapter = bluetoothManager?.adapter ?: return PairedDevicesResult.BluetoothUnavailable

    if (!adapter.isEnabled) {
        return PairedDevicesResult.BluetoothDisabled
    }

    val bonded = try {
        adapter.bondedDevices.orEmpty()
    } catch (_: SecurityException) {
        return PairedDevicesResult.PermissionDenied
    }

    val obdHints = listOf("OBD", "ELM", "VGATE", "VLINKER", "CARISTA", "VEEPEAK", "BAFX", "SCAN")
    val mapped = bonded.map { device ->
        val safeName = device.name?.trim().takeUnless { it.isNullOrEmpty() } ?: "Unknown Device"
        BluetoothDeviceInfo(name = safeName, address = device.address)
    }.sortedWith(
        compareByDescending<BluetoothDeviceInfo> { info ->
            val upper = info.name.uppercase()
            obdHints.any { hint -> upper.contains(hint) }
        }.thenBy { it.name.lowercase() }
            .thenBy { it.address }
    )

    return PairedDevicesResult.Success(mapped)
}

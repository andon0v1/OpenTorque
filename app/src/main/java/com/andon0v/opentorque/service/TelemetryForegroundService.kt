package com.andon0v.opentorque.service

import android.Manifest
import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.andon0v.opentorque.MainActivity
import com.andon0v.opentorque.R
import com.andon0v.opentorque.obd.PidDecoder
import com.andon0v.opentorque.obd.UnitConverter as ObdUnitConverter
import com.andon0v.opentorque.transport.BluetoothPermissions
import com.andon0v.opentorque.ui.ScannerUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Foreground `connectedDevice` telemetry service keeping the active ELM327 Bluetooth socket,
 * polling loop, threshold alerts, and CSV trip recorder alive when OpenTorque is backgrounded
 * (e.g., behind Google Maps or Waze).
 *
 * Android 14+ (API 34+) safety:
 * - Verifies `BLUETOOTH_CONNECT` (API 31+) before starting with `FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE`
 * - Handles `ForegroundServiceStartNotAllowedException` and `SecurityException` gracefully
 * - Guards `NotificationManagerCompat.notify` with `POST_NOTIFICATIONS` check on API 33+
 */
class TelemetryForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observerJob: Job? = null
    private var lastNotificationUpdateMs: Long = 0L
    private var isInForeground: Boolean = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val coordinator = TelemetrySessionCoordinator.getInstance(applicationContext)

        when (intent?.action) {
            ACTION_DISCONNECT -> {
                coordinator.disconnect()
                stopForegroundAndSelf()
                return START_NOT_STICKY
            }

            ACTION_TOGGLE_RECORDING -> {
                coordinator.toggleTripRecording()
                if (isInForeground) {
                    notifyIfPermitted(buildNotification(coordinator.uiState.value))
                }
                return START_STICKY
            }

            ACTION_STOP -> {
                stopForegroundAndSelf()
                return START_NOT_STICKY
            }
        }

        val currentState = coordinator.uiState.value
        if (!currentState.keepConnectedInBackground ||
            (!currentState.isConnected && !currentState.isBusyConnecting && !currentState.isReconnecting)
        ) {
            stopForegroundAndSelf()
            return START_NOT_STICKY
        }

        if (!startForegroundSafely(currentState)) {
            stopSelf()
            return START_NOT_STICKY
        }

        startObservingSession(coordinator)
        return START_STICKY
    }

    private fun startObservingSession(coordinator: TelemetrySessionCoordinator) {
        if (observerJob?.isActive == true) return
        observerJob = serviceScope.launch {
            coordinator.uiState.collectLatest { state ->
                val shouldStayAlive = state.keepConnectedInBackground &&
                    (state.isConnected || state.isBusyConnecting || state.isReconnecting)
                if (!shouldStayAlive) {
                    stopForegroundAndSelf()
                    return@collectLatest
                }

                val nowMs = System.nanoTime() / NANOS_PER_MS
                if (nowMs - lastNotificationUpdateMs >= NOTIFICATION_THROTTLE_MS) {
                    lastNotificationUpdateMs = nowMs
                    notifyIfPermitted(buildNotification(state))
                }
            }
        }
    }

    private fun startForegroundSafely(state: ScannerUiState): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            state.requiresBluetoothPermission &&
            !BluetoothPermissions.hasConnectPermission(this)
        ) {
            return false
        }

        val notification = buildNotification(state)

        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            isInForeground = true
            lastNotificationUpdateMs = System.nanoTime() / NANOS_PER_MS
            true
        } catch (_: SecurityException) {
            false
        } catch (e: IllegalStateException) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                e is ForegroundServiceStartNotAllowedException
            ) {
                false
            } else {
                false
            }
        }
    }

    private fun notifyIfPermitted(notification: Notification) {
        if (!hasPostNotificationsPermission(this)) return
        try {
            NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Permission revoked concurrently; keep telemetry session running silently.
        }
    }

    private fun buildNotification(state: ScannerUiState): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            REQ_OPEN_APP,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val disconnectIntent = Intent(this, TelemetryForegroundService::class.java).apply {
            action = ACTION_DISCONNECT
        }
        val disconnectPendingIntent = PendingIntent.getService(
            this,
            REQ_DISCONNECT,
            disconnectIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleRecIntent = Intent(this, TelemetryForegroundService::class.java).apply {
            action = ACTION_TOGGLE_RECORDING
        }
        val toggleRecPendingIntent = PendingIntent.getService(
            this,
            REQ_TOGGLE_RECORDING,
            toggleRecIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val rpmText = state.rpm?.roundToInt()?.let { "%,d RPM".format(Locale.US, it) } ?: "— RPM"
        val coolantText = state.coolantTempC?.let { tempC ->
            val converted = ObdUnitConverter.convertTemp(tempC, state.displayUnits.temp)
            "$converted${state.displayUnits.temp.symbol}"
        } ?: "—"
        val voltText = "${PidDecoder.formatVoltage(state.voltageV)}V"
        val recText = if (state.isRecordingTrip) {
            getString(R.string.notif_rec_fmt, state.tripSampleCount)
        } else {
            getString(R.string.state_live)
        }

        val title = when {
            state.isReconnecting -> getString(
                R.string.notif_title_reconnecting_fmt,
                state.reconnectAttempt,
                state.reconnectMaxAttempts
            )
            state.isBusyConnecting -> getString(R.string.notif_title_connecting_fmt, state.activeTargetName)
            else -> getString(R.string.notif_title_active_fmt, state.activeTargetName)
        }
        val body = "$rpmText • $coolantText • $voltText • $recText"

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(contentPendingIntent)
            .addAction(
                0,
                getString(
                    if (state.isRecordingTrip) R.string.notif_action_stop_trip else R.string.notif_action_start_trip
                ),
                toggleRecPendingIntent
            )
            .addAction(
                0,
                getString(R.string.action_disconnect),
                disconnectPendingIntent
            )
            .build()
    }

    private fun stopForegroundAndSelf() {
        observerJob?.cancel()
        observerJob = null
        if (isInForeground) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            isInForeground = false
        }
        stopSelf()
    }

    override fun onDestroy() {
        observerJob?.cancel()
        serviceScope.cancel()
        isInForeground = false
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "opentorque_live_telemetry"
        const val NOTIFICATION_ID = 1008

        const val ACTION_START = "com.andon0v.opentorque.action.START_TELEMETRY_SERVICE"
        const val ACTION_STOP = "com.andon0v.opentorque.action.STOP_TELEMETRY_SERVICE"
        const val ACTION_DISCONNECT = "com.andon0v.opentorque.action.DISCONNECT"
        const val ACTION_TOGGLE_RECORDING = "com.andon0v.opentorque.action.TOGGLE_RECORDING"

        private const val REQ_OPEN_APP = 101
        private const val REQ_DISCONNECT = 102
        private const val REQ_TOGGLE_RECORDING = 103
        private const val NOTIFICATION_THROTTLE_MS = 900L
        private const val NANOS_PER_MS = 1_000_000L

        fun hasPostNotificationsPermission(context: Context): Boolean {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        }

        fun ensureNotificationChannel(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            val existing = manager.getNotificationChannel(CHANNEL_ID)
            if (existing != null) return
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.notif_channel_desc)
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }

        /**
         * Starts [TelemetryForegroundService] safely when background keep-alive is enabled.
         * Checks `BLUETOOTH_CONNECT` on Android 14+ only when [requiresBluetoothPermission] is true
         * (SPP/BLE), allowing Wi-Fi TCP, USB Serial, and Mock sessions to start cleanly, and catches
         * [SecurityException] / [ForegroundServiceStartNotAllowedException] without crashing.
         */
        fun startIfAllowed(
            context: Context,
            requiresBluetoothPermission: Boolean = false
        ) {
            val appCtx = context.applicationContext
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                requiresBluetoothPermission &&
                !BluetoothPermissions.hasConnectPermission(appCtx)
            ) {
                return
            }

            ensureNotificationChannel(appCtx)
            val intent = Intent(appCtx, TelemetryForegroundService::class.java).apply {
                action = ACTION_START
            }
            try {
                ContextCompat.startForegroundService(appCtx, intent)
            } catch (_: SecurityException) {
                // Missing connectedDevice runtime grant; session continues in-process.
            } catch (_: IllegalStateException) {
                // Handles ForegroundServiceStartNotAllowedException on API 31+ gracefully.
            }
        }

        fun stop(context: Context) {
            val appCtx = context.applicationContext
            runCatching {
                appCtx.stopService(Intent(appCtx, TelemetryForegroundService::class.java))
            }
        }
    }
}

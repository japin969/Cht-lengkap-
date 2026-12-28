package com.jayra.app.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.jayra.app.MainActivity
import com.jayra.app.R
import com.jayra.app.security.JayraSignalManager

/**
 * Persistent foreground service that keeps the app reachable for incoming
 * Signal/FCM data messages and runs periodic reconciliation (pull new messages,
 * retry queued sends) while the process is alive but the UI is not.
 *
 * Android 14+ (targetSdk 34) requires a declared foreground service type. This
 * app uses [FOREGROUND_SERVICE_DATA_SYNC] (chat sync) and falls back to
 * [FOREGROUND_SERVICE_SPECIAL_USE] on devices/API levels where the dataSync type
 * is unavailable, both declared in the manifest with the matching permission.
 *
 * The notification is IMPORTANCE_LOW: it is a status indicator, not a chat
 * notification, and must not create heads-up interruptions.
 */
class ChatSyncForegroundService : android.app.Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannels()
        startForegroundCompat()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                ensureChannels()
                startForegroundCompat()
                // Kick a reconciliation pass when the service is started
                // (boot, notification action, or reconnect).
                SyncWorkerRunner.reconcile(this)
            }
        }
        return START_STICKY
    }

    private fun ensureChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(android.app.NotificationManager::class.java)
            val channel = NotificationChannel(
                SERVICE_CHANNEL_ID_LOW,
                "Sinkronisasi latar",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Menyinkronkan pesan saat aplikasi di latar."
                setShowBadge(false)
                setSound(null, null)
            }
            manager.createNotificationChannel(channel)
        }
    }

    val serviceChannel = NotificationChannel(
                ChatSyncForegroundService.SERVICE_CHANNEL_ID_LOW,
                "Sinkronisasi latar",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Koneksi realtime dan sinkronisasi pesan."
                setShowBadge(false)
            }
            manager.createNotificationChannel(serviceChannel)
        }
    }

    private fun startForegroundCompat() {
        val notification = buildNotification()
        val foregroundType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notification, foregroundType)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            // If the OS rejects the dataSync type (e.g. no qualifying data
            // sync task at this exact moment), fall back to a normal start:
            // the service must never crash-loop just to display its status.
            Log.w(TAG, "startForeground(dataSync) ditolak, turun ke normal: ${e.message}")
            try {
                startForeground(NOTIFICATION_ID, notification)
            } catch (e2: Exception) {
                Log.e(TAG, "Tidak bisa start foreground, hentikan service", e2)
                stopSelf()
            }
        }
    }

    private fun buildNotification(): Notification {
        val openApp = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPending = PendingIntent.getActivity(
            this,
            1,
            openApp,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, SERVICE_CHANNEL_ID_LOW)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Jayra — sinkronisasi")
            .setContentText("Menerima pesan saat aplikasi di latar")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(contentPending)
            .build()
    }

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    companion object {
        private const val TAG = "JayraSyncService"
        const val SERVICE_CHANNEL_ID_LOW = "jayra_service_low_channel"
        private const val NOTIFICATION_ID = 8801
        const val ACTION_STOP = "com.jayra.app.action.STOP_SYNC_SERVICE"

        fun start(context: Context) {
            val intent = Intent(context, ChatSyncForegroundService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(context, intent)
            } else {
                @Suppress("DEPRECATION")
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, ChatSyncForegroundService::class.java)
                .setAction(ACTION_STOP)
            context.startService(intent)
        }

        /**
         * True when the POST_NOTIFICATIONS permission is granted, which is
         * required before a foreground service notification can be shown on
         * Android 13+ (otherwise the system shows nothing for the service).
         */
        fun canShowNotification(context: Context): Boolean =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED

        /** Creates the low-importance foreground service channel (idempotent). */
        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val manager = context.getSystemService(android.app.NotificationManager::class.java)
                val channel = NotificationChannel(
                    SERVICE_CHANNEL_ID_LOW,
                    "Sinkronisasi latar",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Koneksi realtime dan sinkronisasi pesan."
                    setShowBadge(false)
                    setSound(null, null)
                }
                manager.createNotificationChannel(channel)
            }
        }

        /** Re-applies the foreground notification after a process restart. */
        fun reattach(context: Context) {
            if (canShowNotification(context)) start(context)
        }
    }
}
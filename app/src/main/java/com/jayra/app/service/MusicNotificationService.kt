package com.jayra.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.view.View
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import com.jayra.app.MainActivity
import com.jayra.app.R

class MusicNotificationService : Service() {

    companion object {
        const val CHANNEL_ID = "jayra_music_ios"
        const val NOTIF_ID = 2026
        const val ACTION_UPDATE = "com.jayra.app.ACTION_MUSIC_UPDATE"
        const val ACTION_PLAY_PAUSE = "com.jayra.app.ACTION_MUSIC_PLAY_PAUSE"
        const val ACTION_NEXT = "com.jayra.app.ACTION_MUSIC_NEXT"
        const val ACTION_PREV = "com.jayra.app.ACTION_MUSIC_PREV"
        const val ACTION_STOP = "com.jayra.app.ACTION_MUSIC_STOP"

        var onPlayPauseClick: (() -> Unit)? = null
        var onNextClick: (() -> Unit)? = null
        var onPrevClick: (() -> Unit)? = null

        private var lastLyricLine: String = ""

        fun updateNotification(
            context: Context,
            title: String,
            artist: String,
            isPlaying: Boolean,
            lyricLine: String = ""
        ) {
            val intent = Intent(context, MusicNotificationService::class.java).apply {
                action = ACTION_UPDATE
                putExtra("title", title)
                putExtra("artist", artist)
                putExtra("isPlaying", isPlaying)
                putExtra("lyric", lyricLine)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, MusicNotificationService::class.java))
            lastLyricLine = ""
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY_PAUSE -> {
                onPlayPauseClick?.invoke()
                return START_NOT_STICKY
            }
            ACTION_NEXT -> {
                onNextClick?.invoke()
                return START_NOT_STICKY
            }
            ACTION_PREV -> {
                onPrevClick?.invoke()
                return START_NOT_STICKY
            }
            ACTION_STOP -> {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_UPDATE -> {
                val title = intent.getStringExtra("title").orEmpty().ifBlank { "Music" }
                val artist = intent.getStringExtra("artist").orEmpty()
                val isPlaying = intent.getBooleanExtra("isPlaying", false)
                val lyric = intent.getStringExtra("lyric").orEmpty().trim()
                lastLyricLine = lyric
                val notif = buildNotification(title, artist, isPlaying, lyric)
                startForeground(NOTIF_ID, notif)
            }
        }
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun buildNotification(
        title: String,
        artist: String,
        isPlaying: Boolean,
        lyric: String
    ): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val views = RemoteViews(packageName, R.layout.notification_music_ios).apply {
            setTextViewText(R.id.notif_title, title)
            setTextViewText(R.id.notif_artist, artist)
            setImageViewResource(
                R.id.notif_play_pause,
                if (isPlaying) R.drawable.ic_ios_pause else R.drawable.ic_ios_play
            )
            if (lyric.isNotBlank()) {
                setViewVisibility(R.id.notif_lyric, View.VISIBLE)
                setTextViewText(R.id.notif_lyric, lyric)
            } else {
                setViewVisibility(R.id.notif_lyric, View.GONE)
            }
            setOnClickPendingIntent(R.id.notif_play_pause, actionPendingIntent(ACTION_PLAY_PAUSE, 1))
            setOnClickPendingIntent(R.id.notif_next, actionPendingIntent(ACTION_NEXT, 2))
            setOnClickPendingIntent(R.id.notif_prev, actionPendingIntent(ACTION_PREV, 3))
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_ios_play)
            .setCustomContentView(views)
            .setCustomBigContentView(views)
            .setContentIntent(openIntent)
            .setOngoing(isPlaying)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun actionPendingIntent(action: String, code: Int): PendingIntent {
        val i = Intent(this, MusicNotificationService::class.java).setAction(action)
        return PendingIntent.getService(
            this, code, i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Music",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
    }
}

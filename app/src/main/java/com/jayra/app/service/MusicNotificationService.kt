package com.jayra.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import java.net.URL
import kotlin.concurrent.thread
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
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
        var onSeekTo: ((Long) -> Unit)? = null

        private var lastLyricLine: String = ""
        private var cachedCoverUrl: String = ""
        private var cachedArtwork: Bitmap? = null

        fun updateNotification(
            context: Context,
            title: String,
            artist: String,
            isPlaying: Boolean,
            lyricLine: String = "",
            positionMs: Long = 0L,
            durationMs: Long = 0L,
            coverUrl: String = ""
        ) {
            val intent = Intent(context, MusicNotificationService::class.java).apply {
                action = ACTION_UPDATE
                putExtra("title", title)
                putExtra("artist", artist)
                putExtra("isPlaying", isPlaying)
                putExtra("lyric", lyricLine)
                putExtra("positionMs", positionMs)
                putExtra("durationMs", durationMs)
                putExtra("coverUrl", coverUrl)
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

    private var mediaSession: MediaSession? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        mediaSession = MediaSession(this, "JayraMusicSession").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() { onPlayPauseClick?.invoke() }
                override fun onPause() { onPlayPauseClick?.invoke() }
                override fun onSkipToNext() { onNextClick?.invoke() }
                override fun onSkipToPrevious() { onPrevClick?.invoke() }
                override fun onSeekTo(pos: Long) { onSeekTo?.invoke(pos) }
            })
            isActive = true
        }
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
                val positionMs = intent.getLongExtra("positionMs", 0L).coerceAtLeast(0L)
                val durationMs = intent.getLongExtra("durationMs", 0L).coerceAtLeast(0L)
                val coverUrl = intent.getStringExtra("coverUrl").orEmpty()
                lastLyricLine = lyric
                val notif = buildNotification(title, artist, isPlaying, lyric, positionMs, durationMs)
                startForeground(NOTIF_ID, notif)
                if (coverUrl.isNotBlank() && coverUrl != cachedCoverUrl) {
                    cachedCoverUrl = coverUrl
                    thread(isDaemon = true) {
                        runCatching {
                            val bmp = URL(coverUrl).openStream().use { BitmapFactory.decodeStream(it) }
                            if (bmp != null) {
                                cachedArtwork = roundArtwork(bmp)
                                val updated = buildNotification(title, artist, isPlaying, lyric, positionMs, durationMs)
                                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                                nm.notify(NOTIF_ID, updated)
                            }
                        }
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        mediaSession?.release()
        mediaSession = null
        super.onDestroy()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Jayra Music",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                setShowBadge(false)
                setSound(null, null)
            }
            nm.createNotificationChannel(ch)
        }
    }

    private fun buildNotification(
        title: String,
        artist: String,
        isPlaying: Boolean,
        lyric: String,
        positionMs: Long,
        durationMs: Long
    ): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val displaySubtitle = if (lyric.isNotBlank()) lyric else artist
        val session = mediaSession
        if (session != null) {
            val metadata = MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, artist)
                .putString(MediaMetadata.METADATA_KEY_ALBUM, if (lyric.isNotBlank()) lyric else "")
                .putLong(MediaMetadata.METADATA_KEY_DURATION, durationMs)
                .apply { cachedArtwork?.let { putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, it) } }
                .build()
            session.setMetadata(metadata)

            val actions = PlaybackState.ACTION_PLAY_PAUSE or
                PlaybackState.ACTION_PLAY or
                PlaybackState.ACTION_PAUSE or
                PlaybackState.ACTION_SKIP_TO_NEXT or
                PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                PlaybackState.ACTION_SEEK_TO
            val state = if (isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED
            val playbackState = PlaybackState.Builder()
                .setActions(actions)
                .setState(state, positionMs, if (isPlaying) 1.0f else 0.0f)
                .build()
            session.setPlaybackState(playbackState)
        }

        val prevAction = Notification.Action.Builder(
            android.R.drawable.ic_media_previous,
            "Prev",
            actionPendingIntent(ACTION_PREV, 3)
        ).build()
        val playPauseAction = Notification.Action.Builder(
            if (isPlaying) R.drawable.ic_ios_pause else R.drawable.ic_ios_play,
            if (isPlaying) "Pause" else "Play",
            actionPendingIntent(ACTION_PLAY_PAUSE, 1)
        ).build()
        val nextAction = Notification.Action.Builder(
            android.R.drawable.ic_media_next,
            "Next",
            actionPendingIntent(ACTION_NEXT, 2)
        ).build()

        val mediaStyle = Notification.MediaStyle()
            .setShowActionsInCompactView(0, 1, 2)
        if (session != null) {
            mediaStyle.setMediaSession(session.sessionToken)
        }

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        return builder
            .setSmallIcon(R.drawable.ic_music)
            .setContentTitle(title)
            .setContentText(displaySubtitle)
            .setSubText(if (lyric.isNotBlank()) artist else null)
            .setContentIntent(openIntent)
            .setOngoing(isPlaying)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(prevAction)
            .addAction(playPauseAction)
            .addAction(nextAction)
            .setStyle(mediaStyle)
            .apply {
                cachedArtwork?.let { setLargeIcon(it) }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    setColorized(true)
                    setColor(Color.parseColor("#1C1C1E"))
                }
                if (durationMs > 0L) {
                    val maxSec = (durationMs / 1000L).toInt().coerceAtLeast(1)
                    val curSec = (positionMs / 1000L).toInt().coerceIn(0, maxSec)
                    setProgress(maxSec, curSec, false)
                }
            }
            .build()
    }

    private fun actionPendingIntent(action: String, code: Int): PendingIntent {
        val i = Intent(this, MusicNotificationService::class.java).setAction(action)
        return PendingIntent.getService(
            this, code, i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun roundArtwork(src: Bitmap): Bitmap {
        val size = minOf(src.width, src.height).coerceAtLeast(1)
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(out)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        val rect = android.graphics.RectF(0f, 0f, size.toFloat(), size.toFloat())
        val radius = size * 0.16f
        canvas.drawRoundRect(rect, radius, radius, paint)
        paint.xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_IN)
        val left = (src.width - size) / 2
        val top = (src.height - size) / 2
        canvas.drawBitmap(src, android.graphics.Rect(left, top, left + size, top + size), rect, paint)
        return out
    }
}

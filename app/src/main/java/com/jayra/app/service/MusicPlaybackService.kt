package com.jayra.app.service

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaButtonReceiver
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionCommandGroup
import androidx.media3.session.SessionResult
import com.jayra.app.R
import com.jayra.app.data.YtMusicClient
import com.jayra.app.data.NetworkClient
import com.jayra.app.ui.component.JayraPlaybackBridge
import com.jayra.app.ui.music.MusicViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.Executors

@OptIn(UnstableApi::class)
class MusicPlaybackService : MediaSessionService() {

    companion object {
        private const val TAG = "MusicPlaybackService"
        const val PLAYBACK_TAG = "MusicPlayback"
        const val ACTION_PLAY_SONG = "com.jayra.app.ACTION_PLAY_SONG"
        const val EXTRA_VIDEO_ID = "video_id"
        const val EXTRA_TITLE = "title"
        const val EXTRA_ARTIST = "artist"
        const val EXTRA_COVER_URL = "cover_url"
        const val EXTRA_DURATION = "duration"

        @Volatile
        private var sessionToken: androidx.media3.session.MediaSession.Token? = null

        fun getSessionToken(context: Context): androidx.media3.session.MediaSession.Token? {
            return sessionToken
        }

        private fun setSessionToken(token: androidx.media3.session.MediaSession.Token) {
            sessionToken = token
        }
    }

    private var exoPlayer: ExoPlayer? = null
    private var mediaSession: MediaSession? = null
    private var mediaController: MediaController? = null
    private var currentVideoId: String = ""
    private var currentTitle: String = ""
    private var currentArtist: String = ""
    private var currentCoverUrl: String = ""
    private var playbackJob: Job? = null
    private val coroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var playerHttpClient: OkHttpClient? = null

    override fun onCreate() {
        super.onCreate()
        Log.d(PLAYBACK_TAG, "MusicPlaybackService onCreate")
        initPlayer()
        initMediaSession()
        initPlayerHttpClient()
    }

    private fun initPlayerHttpClient() {
        playerHttpClient = NetworkClient.videoOkHttpClient.newBuilder()
            .addInterceptor { chain ->
                val reqBuilder = chain.request().newBuilder()
                chain.proceed(reqBuilder.build())
            }
            .build()
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    private fun initPlayer() {
        val okHttpDataSourceFactory = androidx.media3.datasource.okhttp.OkHttpDataSource.Factory(
            playerHttpClient ?: NetworkClient.videoOkHttpClient
        )

        val audioAttributes = androidx.media3.common.AudioAttributes.Builder()
            .setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MUSIC)
            .setUsage(androidx.media3.common.C.USAGE_MEDIA)
            .build()

        exoPlayer = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(okHttpDataSourceFactory))
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(androidx.media3.common.C.WAKE_MODE_NETWORK)
            .build()
            .apply {
                setAudioAttributes(audioAttributes, true)
                addListener(object : Player.Listener {
                    override fun onIsPlayingChanged(playing: Boolean) {
                        Log.d(PLAYBACK_TAG, "Service onIsPlayingChanged: playing=$playing videoId=$currentVideoId")
                        updatePlaybackState(playing)
                    }

                    override fun onPlaybackStateChanged(playbackState: Int) {
                        val stateName = when (playbackState) {
                            Player.STATE_IDLE -> "IDLE"
                            Player.STATE_BUFFERING -> "BUFFERING"
                            Player.STATE_READY -> "READY"
                            Player.STATE_ENDED -> "ENDED"
                            else -> "UNKNOWN($playbackState)"
                        }
                        Log.d(PLAYBACK_TAG, "Service onPlaybackStateChanged: $stateName videoId=$currentVideoId")
                        if (playbackState == Player.STATE_READY) {
                            updateMetadata()
                        }
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        Log.e(PLAYBACK_TAG, "Service onPlayerError: ${error.errorCodeName} - ${error.message} videoId=$currentVideoId", error)
                    }
                })
            }
        Log.d(PLAYBACK_TAG, "Service ExoPlayer created")
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    private fun initMediaSession() {
        val sessionBuilder = MediaSession.Builder(this, exoPlayer!!)
            .setId("MusicPlaybackSession")
            .setSessionCommandGroup(
                SessionCommandGroup.DEFAULT.add(
                    SessionCommand(SessionCommand.COMMAND_CODE_SESSION_SET_MEDIA_ITEMS)
                ).add(
                    SessionCommand(SessionCommand.COMMAND_CODE_SESSION_SET_REPEAT_MODE)
                ).add(
                    SessionCommand(SessionCommand.COMMAND_CODE_SESSION_SET_SHUFFLE_MODE)
                )
            )

        mediaSession = sessionBuilder.build()
        setSessionToken(mediaSession!!.sessionToken)
        mediaController = MediaController.Builder(this, mediaSession!!.sessionToken).build()
        MediaButtonReceiver.buildMediaButtonPendingIntent(this, mediaSession!!.sessionToken)
        Log.d(PLAYBACK_TAG, "Service MediaSession created")
    }

    override fun onGetSession(controllerInfo: MediaController.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_PLAY_SONG) {
            val videoId = intent.getStringExtra(EXTRA_VIDEO_ID) ?: ""
            val title = intent.getStringExtra(EXTRA_TITLE) ?: ""
            val artist = intent.getStringExtra(EXTRA_ARTIST) ?: ""
            val coverUrl = intent.getStringExtra(EXTRA_COVER_URL) ?: ""
            val duration = intent.getStringExtra(EXTRA_DURATION) ?: "0:00"
            if (videoId.isNotBlank()) {
                Log.d(PLAYBACK_TAG, "Service onStartCommand: playSong videoId=$videoId title=$title")
                playSong(videoId, title, artist, coverUrl, duration)
            }
        }
        return START_STICKY
    }

    private fun playSong(videoId: String, title: String, artist: String, coverUrl: String, duration: String) {
        currentVideoId = videoId
        currentTitle = title
        currentArtist = artist
        currentCoverUrl = coverUrl

        JayraPlaybackBridge.currentTitle = title
        JayraPlaybackBridge.currentArtist = artist
        JayraPlaybackBridge.lyricPrev = ""
        JayraPlaybackBridge.lyricCurrent = ""
        JayraPlaybackBridge.lyricNext = ""

        playbackJob?.cancel()
        playbackJob = coroutineScope.launch {
            val (candidates, reason) = YtMusicClient.resolveStreamCandidates(videoId)
            if (candidates.isNotEmpty()) {
                playCandidate(candidates[0])
            } else {
                Log.e(PLAYBACK_TAG, "Service: Failed to resolve stream for $videoId: $reason")
            }
        }
    }

    private fun playCandidate(result: YtMusicClient.StreamResult) {
        Log.d(PLAYBACK_TAG, "Service playCandidate: client=${result.clientName} url=${result.url} sessionId=")
        exoPlayer?.let { player ->
            player.stop()

            val itemBuilder = MediaItem.Builder().setUri(result.url)
            when {
                result.isHls || result.url.contains(".m3u8", ignoreCase = true) ||
                    result.url.contains("/hls_variant/", ignoreCase = true) -> {
                    itemBuilder.setMimeType(androidx.media3.common.MimeTypes.APPLICATION_M3U8)
                }
                !result.mimeType.isNullOrBlank() -> {
                    itemBuilder.setMimeType(result.mimeType)
                }
            }

            val mediaItem = itemBuilder
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setMediaId(currentVideoId)
                        .setTitle(currentTitle)
                        .setArtist(currentArtist)
                        .setArtworkUri(currentCoverUrl)
                        .build()
                )
                .build()

            player.setMediaItem(mediaItem)
            player.prepare()
            player.playWhenReady = true
            Log.d(PLAYBACK_TAG, "Service: playback started for $currentVideoId")
        }
    }

    private fun updatePlaybackState(isPlaying: Boolean) {
        JayraPlaybackBridge.isPlaying = isPlaying
        if (isPlaying) {
            startForeground()
        } else {
            stopForegroundService()
        }
    }

    private fun updateMetadata() {
        exoPlayer?.let { player ->
            val duration = player.duration
            if (duration > 0) {
                JayraPlaybackBridge.durationMs = duration
            }
            val position = player.currentPosition
            if (position > 0) {
                JayraPlaybackBridge.positionMs = position
            }
        }
        mediaController?.setPlaybackSpeed(1.0f)
    }

    private fun startForeground() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                1001,
                createNotification(),
                android.app.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(1001, createNotification())
        }
    }

    private fun stopForegroundService() {
        stopForeground(true)
    }

    private fun createNotification(): android.app.Notification {
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, com.jayra.app.MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
        )

        val playPauseAction = MediaButtonReceiver.buildMediaButtonPendingIntent(
            this,
            mediaSession!!.sessionToken,
            androidx.media3.common.util.Util.createIntentForMediaButton(
                this,
                android.media.session.PlaybackStateCompat.ACTION_PLAY_PAUSE
            )
        )

        val prevAction = MediaButtonReceiver.buildMediaButtonPendingIntent(
            this,
            mediaSession!!.sessionToken,
            androidx.media3.common.util.Util.createIntentForMediaButton(
                this,
                android.media.session.PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS
            )
        )

        val nextAction = MediaButtonReceiver.buildMediaButtonPendingIntent(
            this,
            mediaSession!!.sessionToken,
            androidx.media3.common.util.Util.createIntentForMediaButton(
                this,
                android.media.session.PlaybackStateCompat.ACTION_SKIP_TO_NEXT
            )
        )

        return android.app.Notification.Builder(this, "media_playback")
            .setSmallIcon(R.drawable.ic_music)
            .setContentTitle(currentTitle)
            .setContentText(currentArtist)
            .setLargeIcon(
                android.graphics.BitmapFactory.decodeResource(resources, R.mipmap.ic_launcher)
            )
            .setContentIntent(pendingIntent)
            .addAction(android.R.drawable.ic_media_previous, "Previous", prevAction)
            .addAction(android.R.drawable.ic_media_pause, "Pause", playPauseAction)
            .addAction(android.R.drawable.ic_media_next, "Next", nextAction)
            .setStyle(androidx.media.app.NotificationCompat.MediaStyle()
                .setMediaSession(mediaSession!!.sessionToken)
                .setShowActionsInCompactView(0, 1, 2))
            .setPriority(android.app.Notification.PRIORITY_LOW)
            .setCategory(android.app.Notification.CATEGORY_TRANSPORT)
            .setVisibility(android.app.Notification.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        Log.d(PLAYBACK_TAG, "MusicPlaybackService onDestroy")
        playbackJob?.cancel()
        coroutineScope.coroutineContext.cancelChildren()
        exoPlayer?.stop()
        exoPlayer?.release()
        exoPlayer = null
        mediaSession?.release()
        mediaSession = null
        mediaController?.release()
        mediaController = null
        stopForegroundService()
        super.onDestroy()
    }
}
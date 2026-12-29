package com.jayra.app.ui.chatroom

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import android.util.Log
import com.jayra.app.ui.ios.IosActivityIndicator
import com.jayra.app.ui.ios.IosUiColors
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jayra.app.model.VoiceTrimmerStrings
import com.jayra.app.security.EncryptedMediaHelper
import com.jayra.app.security.EncryptedMediaPayload
import com.jayra.app.ui.ios.IosColors
import com.jayra.app.ui.ios.IosIcon
import com.jayra.app.ui.ios.IosSymbols
import com.jayra.app.ui.ios.IosText
import com.jayra.app.ui.theme.JayraBubbleInDark
import com.jayra.app.ui.theme.JayraBubbleOutLight
import com.jayra.app.ui.theme.JayraDarkChatBg
import com.jayra.app.ui.theme.JayraLightChatBg
import com.jayra.app.ui.theme.JayraTheme
import com.jayra.app.ui.theme.iosBounceClickable
import com.jayra.app.util.AudioWaveTrimmer
import java.io.File
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun VoiceNoteBubble(
    messageId: String,
    durationMillis: Long,
    waveform: List<Float>,
    filePath: String? = null,
    mediaPayload: EncryptedMediaPayload? = null,
    strings: VoiceTrimmerStrings = VoiceTrimmerStrings(),
    modifier: Modifier = Modifier
) {
    val isDark = IosColors.isDark
    val accentBlue = IosColors.blue
    val safeDuration = durationMillis.coerceAtLeast(1_000L)
    val bars = remember(waveform, messageId) {
        if (waveform.isNotEmpty()) {
            waveform.take(32)
        } else {
            List(28) { idx ->
                (0.22f + 0.72f * abs(sin((idx + 1) * 0.49))).toFloat().coerceIn(0.18f, 1.0f)
            }
        }
    }

    var isPlaying by remember(messageId) { mutableStateOf(false) }
    var progressFraction by remember(messageId) { mutableFloatStateOf(0f) }
    var elapsedMillis by remember(messageId) { mutableLongStateOf(0L) }
    var playbackSpeed by remember(messageId) { mutableFloatStateOf(1f) }
    var canvasWidthPx by remember { mutableFloatStateOf(1f) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var resolvedFilePath by remember(messageId, filePath) { mutableStateOf(filePath) }
    var isDownloading by remember(messageId) { mutableStateOf(false) }
    var isPreparing by remember(messageId) { mutableStateOf(false) }
    var playbackError by remember(messageId) { mutableStateOf<String?>(null) }
    var mediaPlayerRef by remember(messageId) { mutableStateOf<MediaPlayer?>(null) }
    var lastAppliedSpeed by remember(messageId) { mutableFloatStateOf(1f) }

    fun applySpeed(player: MediaPlayer?, speed: Float) {
        if (player == null) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            if (speed == 1f && lastAppliedSpeed == 1f) return
            runCatching {
                player.playbackParams = PlaybackParams().setSpeed(speed)
                lastAppliedSpeed = speed
            }.onFailure { err ->
                Log.w("VoiceNoteBubble", "setPlaybackParams failed id=$messageId", err)
            }
        }
    }

    fun releasePlayer() {
        runCatching { mediaPlayerRef?.stop() }
        runCatching { mediaPlayerRef?.release() }
        mediaPlayerRef = null
        lastAppliedSpeed = 1f
    }

    suspend fun prepareAndStart(localFile: File): Result<Unit> = runCatching {
        val mp = mediaPlayerRef ?: withContext(Dispatchers.IO) {
            MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setVolume(1f, 1f)
                setDataSource(localFile.absolutePath)
                prepare()
            }
        }.also { created ->
            created.setOnCompletionListener {
                isPlaying = false
                progressFraction = 0f
                elapsedMillis = 0L
            }
            created.setOnErrorListener { _, what, extra ->
                Log.w("VoiceNoteBubble", "MediaPlayer error id=$messageId what=$what extra=$extra")
                releasePlayer()
                isPlaying = false
                playbackError = "Gagal putar ($what/$extra)"
                true
            }
            mediaPlayerRef = created
        }
        val dur = runCatching { mp.duration }.getOrDefault(0)
        if (dur > 0 && progressFraction > 0f && progressFraction < 0.99f) {
            runCatching { mp.seekTo((progressFraction * dur).toInt().coerceIn(0, dur)) }
        }
        mp.start()
        if (playbackSpeed != 1f || lastAppliedSpeed != playbackSpeed) {
            applySpeed(mp, playbackSpeed)
        }
        playbackError = null
        isPlaying = true
    }.onFailure { err ->
        Log.w("VoiceNoteBubble", "startLocalPlayback failed id=$messageId path=${localFile.absolutePath}", err)
        releasePlayer()
        isPlaying = false
    }

    fun seekToFraction(rawFraction: Float) {
        val clamped = rawFraction.coerceIn(0f, 1f)
        progressFraction = clamped
        val targetMs = (clamped * safeDuration).toLong()
        elapsedMillis = targetMs
        val mp = mediaPlayerRef
        if (mp != null) {
            runCatching {
                val dur = mp.duration.takeIf { it > 0 } ?: safeDuration.toInt()
                mp.seekTo((clamped * dur).toInt().coerceIn(0, dur))
            }
        }
    }

    val latestSeek by rememberUpdatedState(::seekToFraction)

    DisposableEffect(messageId) {
        onDispose {
            runCatching { mediaPlayerRef?.stop() }
            runCatching { mediaPlayerRef?.release() }
            mediaPlayerRef = null
        }
    }

    LaunchedEffect(playbackSpeed, isPlaying) {
        if (isPlaying && playbackSpeed != lastAppliedSpeed) {
            applySpeed(mediaPlayerRef, playbackSpeed)
        }
    }

    LaunchedEffect(isPlaying, resolvedFilePath, safeDuration) {
        if (!isPlaying) return@LaunchedEffect
        val player = mediaPlayerRef ?: run {
            isPlaying = false
            return@LaunchedEffect
        }
        var idleTicks = 0
        while (isPlaying) {
            val active = runCatching { player.isPlaying }.getOrDefault(false)
            if (!active) {
                idleTicks++
                if (idleTicks >= 6) {
                    isPlaying = false
                    break
                }
                delay(40L)
                continue
            }
            idleTicks = 0
            val pos = runCatching { player.currentPosition.toLong() }.getOrDefault(0L)
            val dur = runCatching { player.duration.toLong().coerceAtLeast(safeDuration) }.getOrDefault(safeDuration)
            elapsedMillis = pos.coerceAtMost(dur)
            progressFraction = (pos.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
            delay(40L)
        }
    }

    val buttonBg by animateColorAsState(
        targetValue = if (isPlaying) accentBlue.copy(alpha = 0.88f) else accentBlue,
        animationSpec = tween(durationMillis = 180),
        label = "voice_play_btn_bg"
    )
    val unplayedBarColor = if (isDark) Color.White.copy(alpha = 0.25f) else Color.Black.copy(alpha = 0.18f)
    val speedPillBg = if (isDark) Color.White.copy(alpha = 0.14f) else accentBlue.copy(alpha = 0.12f)
    val speedLabel = when (playbackSpeed) {
        1.5f -> "1.5×"
        2f -> "2×"
        else -> "1×"
    }

    Row(
        modifier = modifier
            .widthIn(min = 216.dp, max = 278.dp)
            .padding(vertical = 4.dp)
            .testTag("voice_note_bubble_$messageId"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(buttonBg)
                .iosBounceClickable(scaleDown = 0.89f) {
                    if (isDownloading || isPreparing) return@iosBounceClickable
                    if (isPlaying) {
                        runCatching { mediaPlayerRef?.pause() }
                        isPlaying = false
                    } else {
                        scope.launch {
                            playbackError = null
                            val existingFile = resolvedFilePath?.let { File(it) }
                            if (existingFile != null && existingFile.exists() && existingFile.length() > 44L) {
                                isPreparing = true
                                val res = prepareAndStart(existingFile)
                                isPreparing = false
                                if (res.isSuccess) return@launch
                                val isCached = runCatching {
                                    existingFile.canonicalPath.startsWith(context.cacheDir.canonicalPath)
                                }.getOrDefault(false)
                                if (isCached && mediaPayload != null) {
                                    runCatching { existingFile.delete() }
                                } else {
                                    val reason = res.exceptionOrNull()?.javaClass?.simpleName?.take(18) ?: "error"
                                    playbackError = "Gagal putar ($reason)"
                                    return@launch
                                }
                            }
                            if (mediaPayload != null) {
                                isDownloading = true
                                val dlResult = runCatching {
                                    EncryptedMediaHelper.downloadAndDecrypt(context, mediaPayload)
                                }
                                isDownloading = false
                                val decFile = dlResult.getOrNull()
                                if (decFile != null && decFile.exists() && decFile.length() > 44L) {
                                    resolvedFilePath = decFile.absolutePath
                                    isPreparing = true
                                    val playRes = prepareAndStart(decFile)
                                    isPreparing = false
                                    if (playRes.isFailure) {
                                        val reason = playRes.exceptionOrNull()?.javaClass?.simpleName?.take(18) ?: "error"
                                        playbackError = "Gagal putar ($reason)"
                                    }
                                } else {
                                    val err = dlResult.exceptionOrNull()
                                    if (err != null) {
                                        Log.w("VoiceNoteBubble", "download failed id=$messageId", err)
                                        playbackError = "Unduh gagal (${err.javaClass.simpleName.take(16)})"
                                    } else {
                                        playbackError = "Unduh gagal (TLS/kosong)"
                                    }
                                }
                            } else {
                                playbackError = "Audio tidak tersedia"
                            }
                        }
                    }
                }
                .testTag("voice_note_play_button_$messageId"),
            contentAlignment = Alignment.Center
        ) {
            if (isDownloading || isPreparing) {
                IosActivityIndicator(
                    color = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            } else {
                IosIcon(
                    imageVector = if (isPlaying) IosSymbols.PauseFill else IosSymbols.PlayFill,
                    contentDescription = if (isPlaying) strings.previewPauseLabel else strings.previewPlayLabel,
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(10.dp))

        Column(modifier = Modifier.weight(1f)) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(30.dp)
                    .onSizeChanged { canvasWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                    .pointerInput(messageId, safeDuration) {
                        detectTapGestures { offset ->
                            latestSeek(offset.x / canvasWidthPx)
                        }
                    }
                    .pointerInput(messageId, safeDuration) {
                        detectHorizontalDragGestures { change, _ ->
                            change.consume()
                            latestSeek(change.position.x / canvasWidthPx)
                        }
                    }
            ) {
                val count = bars.size.coerceAtLeast(1)
                val gapPx = 2.4.dp.toPx()
                val totalGap = gapPx * (count - 1)
                val barWidth = ((size.width - totalGap) / count).coerceAtLeast(2.dp.toPx())
                val cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)

                bars.forEachIndexed { index, amplitude ->
                    val fraction = (index + 0.5f) / count.toFloat()
                    val isPlayed = fraction <= progressFraction
                    val barHeight = (size.height * amplitude.coerceIn(0.18f, 0.96f))
                        .coerceAtLeast(4.dp.toPx())
                    val topY = (size.height - barHeight) / 2f
                    val leftX = index * (barWidth + gapPx)

                    drawRoundRect(
                        color = if (isPlayed) accentBlue else unplayedBarColor,
                        topLeft = Offset(leftX, topY),
                        size = Size(barWidth, barHeight),
                        cornerRadius = cornerRadius
                    )
                }

                if (progressFraction > 0.01f) {
                    val dotX = (size.width * progressFraction).coerceIn(4.dp.toPx(), size.width - 4.dp.toPx())
                    drawCircle(
                        color = accentBlue,
                        radius = 4.2.dp.toPx(),
                        center = Offset(dotX, size.height / 2f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(3.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val shownMillis = if (isPlaying || elapsedMillis > 0L) elapsedMillis else safeDuration
                IosText(
                    text = AudioWaveTrimmer.formatCompactDurationMillis(shownMillis),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = accentBlue,
                    tabular = true
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(speedPillBg)
                            .iosBounceClickable(scaleDown = 0.88f, haptic = false) {
                                playbackSpeed = when (playbackSpeed) {
                                    1f -> 1.5f
                                    1.5f -> 2f
                                    else -> 1f
                                }
                            }
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        IosText(
                            text = speedLabel,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = accentBlue,
                            tabular = true
                        )
                    }
                    val errText = playbackError
                    IosText(
                        text = when {
                            errText != null -> errText
                            isDownloading -> "Mengunduh…"
                            else -> strings.voiceBubbleLabel
                        },
                        fontSize = 11.sp,
                        color = if (errText != null) IosUiColors.red(isDark) else IosColors.secondaryLabel
                    )
                }
            }
        }
    }
}

@Preview(name = "Voice Note Bubble Light", showBackground = true)
@Composable
private fun VoiceNoteBubbleLightPreview() {
    JayraTheme(darkTheme = false) {
        Box(
            modifier = Modifier
                .background(JayraLightChatBg)
                .padding(16.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(JayraBubbleOutLight)
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            VoiceNoteBubble(
                messageId = "vn_light_1",
                durationMillis = 6_400L,
                waveform = listOf(
                    0.25f, 0.42f, 0.78f, 0.92f, 0.55f, 0.34f, 0.68f,
                    0.85f, 0.96f, 0.60f, 0.30f, 0.48f, 0.74f, 0.52f,
                    0.38f, 0.66f, 0.88f, 0.44f, 0.28f, 0.62f, 0.79f, 0.36f
                )
            )
        }
    }
}

@Preview(name = "Voice Note Bubble Dark", showBackground = true)
@Composable
private fun VoiceNoteBubbleDarkPreview() {
    JayraTheme(darkTheme = true) {
        Box(
            modifier = Modifier
                .background(JayraDarkChatBg)
                .padding(16.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(JayraBubbleInDark)
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            VoiceNoteBubble(
                messageId = "vn_dark_1",
                durationMillis = 4_800L,
                waveform = listOf(
                    0.30f, 0.56f, 0.84f, 0.45f, 0.67f, 0.91f, 0.73f,
                    0.39f, 0.52f, 0.88f, 0.95f, 0.61f, 0.33f, 0.49f,
                    0.76f, 0.58f, 0.41f, 0.69f, 0.82f, 0.47f, 0.31f, 0.55f
                )
            )
        }
    }
}

package com.jayra.app.ui.music

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.jayra.app.data.Song
import com.jayra.app.ui.theme.JayraAccent
import com.jayra.app.ui.theme.JayraBackground
import com.jayra.app.ui.theme.JayraOutline
import com.jayra.app.ui.theme.JayraPill
import com.jayra.app.ui.theme.JayraSurface
import com.jayra.app.ui.theme.JayraTextPrimary
import com.jayra.app.ui.theme.JayraTextSecondary
import com.jayra.app.ui.theme.SFProFontFamily

@Composable
fun MusicPlayerScreen(
    viewModel: MusicViewModel,
    onDismiss: () -> Unit
) {
    val song by viewModel.currentSong.collectAsState()
    val isPlaying by viewModel.isPlaying.collectAsState()
    val isBuffering by viewModel.isBuffering.collectAsState()
    val playbackError by viewModel.playbackError.collectAsState()
    val position by viewModel.currentPosition.collectAsState()
    val duration by viewModel.duration.collectAsState()
    val isShuffle by viewModel.isShuffle.collectAsState()
    val repeatMode by viewModel.repeatMode.collectAsState()
    val lyrics by viewModel.lyrics.collectAsState()
    val isLyricsLoading by viewModel.isLyricsLoading.collectAsState()
    val queue by viewModel.queue.collectAsState()

    var showLyrics by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }

    val artScale by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0.92f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "artScale"
    )

    val currentSong = song ?: return

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(JayraBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(10.dp))

            // Top Drag Handle
            Box(
                modifier = Modifier
                    .width(36.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.25f))
                    .clickable { onDismiss() }
            )

            Spacer(Modifier.height(10.dp))

            // Top Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(JayraSurface)
                        .border(0.5.dp, Color.White.copy(alpha = 0.10f), CircleShape)
                        .clickable { onDismiss() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "Tutup",
                        tint = JayraTextPrimary,
                        modifier = Modifier.size(26.dp)
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "SEDANG DIPUTAR",
                        fontFamily = SFProFontFamily,
                        color = JayraAccent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp
                    )
                    Text(
                        text = currentSong.artist,
                        fontFamily = SFProFontFamily,
                        color = JayraTextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(if (showLyrics) JayraAccent else JayraSurface)
                        .border(
                            0.5.dp,
                            if (showLyrics) JayraAccent else Color.White.copy(alpha = 0.10f),
                            CircleShape
                        )
                        .clickable { showLyrics = !showLyrics },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lyrics,
                        contentDescription = "Lirik",
                        tint = JayraTextPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(Modifier.height(22.dp))

            // Cover Art / Synced Lyrics
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                if (showLyrics) {
                    val lines = lyrics?.lines.orEmpty()
                    val isSynced = remember(lines) { lines.any { it.startMs > 0L } }
                    val activeIndex = remember(position, duration, lines, isSynced) {
                        when {
                            lines.isEmpty() -> -1
                            isSynced -> lines.indexOfLast { it.startMs <= position }.coerceAtLeast(0)
                            duration > 0L -> ((position.toFloat() / duration.toFloat()) * (lines.size - 1))
                                .toInt()
                                .coerceIn(0, lines.size - 1)
                            else -> 0
                        }
                    }
                    val listState = rememberLazyListState()
                    LaunchedEffect(activeIndex, lines.size, showLyrics) {
                        if (showLyrics && lines.isNotEmpty() && activeIndex >= 0) {
                            listState.animateScrollToItem((activeIndex - 2).coerceAtLeast(0))
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(24.dp))
                            .background(JayraSurface)
                            
                            .padding(horizontal = 20.dp)
                    ) {
                        when {
                            isLyricsLoading -> {
                                CircularProgressIndicator(
                                    color = JayraAccent,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier
                                        .size(30.dp)
                                        .align(Alignment.Center)
                                )
                            }
                            lines.isEmpty() -> {
                                Text(
                                    text = "Lirik tidak tersedia untuk lagu ini",
                                    fontFamily = SFProFontFamily,
                                    color = JayraTextSecondary,
                                    fontSize = 16.sp,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.align(Alignment.Center)
                                )
                            }
                            else -> {
                                LazyColumn(
                                    state = listState,
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(vertical = 24.dp)
                                ) {
                                    itemsIndexed(lines) { index, line ->
                                        val isActive = index == activeIndex
                                        Text(
                                            text = line.text,
                                            fontFamily = SFProFontFamily,
                                            color = if (isActive) JayraAccent else JayraTextSecondary.copy(alpha = 0.6f),
                                            fontSize = if (isActive) 24.sp else 19.sp,
                                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
                                            lineHeight = if (isActive) 32.sp else 26.sp,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { viewModel.onSeekTo(line.startMs) }
                                                .padding(vertical = 8.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    val hdCoverUrl = remember(currentSong.coverUrl) {
                        currentSong.coverUrl
                            .replace(Regex("""\{w\}x\{h\}bb\.\{f\}""", RegexOption.IGNORE_CASE), "1200x1200bb.jpg")
                            .replace(Regex("""/\d+x\d+bb""", RegexOption.IGNORE_CASE), "/1200x1200bb")
                            .replace(Regex("""/\d+x\d+w""", RegexOption.IGNORE_CASE), "/1200x1200w")
                            .replace(Regex("""/\d+x\d+bf""", RegexOption.IGNORE_CASE), "/1200x1200bf")
                            .replace(Regex("""=w\d+-h\d+"""), "=w1200-h1200")
                    }
                    AsyncImage(
                        model = hdCoverUrl,
                        contentDescription = currentSong.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .padding(vertical = 8.dp)
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .scale(artScale)
                            .clip(RoundedCornerShape(24.dp))
                            .background(JayraSurface)
                            
                    )
                }
            }

            if (!playbackError.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 14.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(JayraSurface)
                        .border(1.dp, JayraAccent.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = playbackError ?: "",
                        fontFamily = SFProFontFamily,
                        color = JayraTextPrimary,
                        fontSize = 12.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(10.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(JayraAccent)
                            .clickable { viewModel.retryPlayback() }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "Coba Lagi",
                            fontFamily = SFProFontFamily,
                            color = JayraTextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Spacer(Modifier.height(24.dp))

            // Title & Artist
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = currentSong.title,
                        fontFamily = SFProFontFamily,
                        color = JayraTextPrimary,
                        fontSize = 23.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.4).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = currentSong.artist,
                        fontFamily = SFProFontFamily,
                        color = JayraTextSecondary,
                        fontSize = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(JayraPill)
                        .border(0.5.dp, Color.White.copy(alpha = 0.10f), CircleShape)
                        .clickable { showLyrics = !showLyrics },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreHoriz,
                        contentDescription = null,
                        tint = JayraTextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(Modifier.height(22.dp))

            // Jayra Progress Bar (#38383A track, #FA2D48 fill, White thumb)
            val progress = if (duration > 0L) (position.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(24.dp)
                    .pointerInput(duration) {
                        detectTapGestures { offset ->
                            if (duration > 0L && size.width > 0) {
                                val fraction = (offset.x / size.width).coerceIn(0f, 1f)
                                viewModel.onSeekTo((fraction * duration).toLong())
                            }
                        }
                    }
                    .pointerInput(duration) {
                        detectHorizontalDragGestures { change, _ ->
                            if (duration > 0L && size.width > 0) {
                                val fraction = (change.position.x / size.width).coerceIn(0f, 1f)
                                viewModel.onSeekTo((fraction * duration).toLong())
                            }
                        }
                    },
                contentAlignment = Alignment.CenterStart
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(JayraOutline)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(3.dp))
                            .background(JayraAccent)
                    )
                }
                Box(
                    modifier = Modifier
                        .offset(x = (maxWidth * progress) - 6.dp)
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(JayraTextPrimary)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = formatTime(position),
                    fontFamily = SFProFontFamily,
                    color = JayraTextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = if (duration > 0L) "-${formatTime((duration - position).coerceAtLeast(0L))}" else "--:--",
                    fontFamily = SFProFontFamily,
                    color = JayraTextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            Spacer(Modifier.height(22.dp))

            // Main Controls — Apple/Jayra Red Play/Pause circle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { viewModel.onPrev() },
                    modifier = Modifier.size(56.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipPrevious,
                        contentDescription = "Sebelumnya",
                        tint = JayraTextPrimary,
                        modifier = Modifier.size(38.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(JayraAccent)
                        .clickable {
                            if (!playbackError.isNullOrBlank()) viewModel.retryPlayback()
                            else viewModel.onPlayPauseClick()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (isBuffering) {
                        CircularProgressIndicator(
                            color = JayraTextPrimary,
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(30.dp)
                        )
                    } else {
                        Icon(
                            imageVector = when {
                                !playbackError.isNullOrBlank() -> Icons.Rounded.Refresh
                                isPlaying -> Icons.Rounded.Pause
                                else -> Icons.Rounded.PlayArrow
                            },
                            contentDescription = "Play/Pause",
                            tint = JayraTextPrimary,
                            modifier = Modifier.size(40.dp)
                        )
                    }
                }

                IconButton(
                    onClick = { viewModel.onNext() },
                    modifier = Modifier.size(56.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = "Berikutnya",
                        tint = JayraTextPrimary,
                        modifier = Modifier.size(38.dp)
                    )
                }
            }

            Spacer(Modifier.height(24.dp))

            // Bottom Pill Toolbar (#1C1C1E, no blur)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 18.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(JayraSurface)
                    
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { showLyrics = !showLyrics }) {
                    Icon(
                        imageVector = Icons.Rounded.ChatBubbleOutline,
                        contentDescription = "Lirik",
                        tint = if (showLyrics) JayraAccent else JayraTextSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                }
                IconButton(onClick = { viewModel.onShuffleToggle() }) {
                    Icon(
                        imageVector = Icons.Rounded.Shuffle,
                        contentDescription = "Acak",
                        tint = if (isShuffle) JayraAccent else JayraTextSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                }
                IconButton(onClick = { viewModel.onRepeatToggle() }) {
                    val (icon, isActive) = when (repeatMode) {
                        MusicViewModel.RepeatMode.OFF -> Icons.Rounded.Repeat to false
                        MusicViewModel.RepeatMode.ALL -> Icons.Rounded.Repeat to true
                        MusicViewModel.RepeatMode.ONE -> Icons.Rounded.RepeatOne to true
                    }
                    Icon(
                        imageVector = icon,
                        contentDescription = "Ulang: ${repeatMode.name}",
                        tint = if (isActive) JayraAccent else JayraTextSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                }
                IconButton(onClick = { showQueue = true }) {
                    Icon(
                        imageVector = Icons.Rounded.QueueMusic,
                        contentDescription = "Antrian",
                        tint = JayraTextSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
    
    // Queue Bottom Sheet
    if (showQueue && queue.isNotEmpty()) {
        QueueBottomSheet(
            queue = queue,
            currentSongId = currentSong.id,
            onDismiss = { showQueue = false },
            onSongClick = { song ->
                viewModel.selectAndPlaySong(song)
                showQueue = false
            }
        )
    }
}

private fun formatTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "%d:%02d".format(min, sec)
}

@Composable
private fun QueueBottomSheet(
    queue: List<Song>,
    currentSongId: String,
    onDismiss: () -> Unit,
    onSongClick: (Song) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.5f))
            .clickable { onDismiss() }
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(JayraBackground)
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .padding(bottom = 16.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(48.dp)
                    .height(5.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(JayraOutline)
                    .align(Alignment.CenterHorizontally)
                    .padding(top = 12.dp, bottom = 8.dp)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "ANTRIAN PUTAR (${queue.size})",
                    fontFamily = SFProFontFamily,
                    color = JayraTextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(JayraSurface)
                        .border(0.5.dp, Color.White.copy(alpha = 0.10f), CircleShape)
                        .clickable { onDismiss() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Tutup",
                        tint = JayraTextPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                itemsIndexed(queue) { index, song ->
                    val isCurrent = song.id == currentSongId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (isCurrent) JayraSurface else Color.Transparent)
                            .clickable { onSongClick(song) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AsyncImage(
                            model = song.coverUrl,
                            contentDescription = song.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(52.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(JayraSurface)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = song.title,
                                fontFamily = SFProFontFamily,
                                color = if (isCurrent) JayraAccent else JayraTextPrimary,
                                fontSize = 15.sp,
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = song.artist,
                                fontFamily = SFProFontFamily,
                                color = JayraTextSecondary,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (isCurrent) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = "Sedang diputar",
                                tint = JayraAccent,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

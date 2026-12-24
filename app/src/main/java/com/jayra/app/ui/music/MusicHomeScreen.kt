package com.jayra.app.ui.music

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.jayra.app.data.Song
import com.jayra.app.ui.theme.AuralysAccent
import com.jayra.app.ui.theme.AuralysBackground
import com.jayra.app.ui.theme.AuralysOutline
import com.jayra.app.ui.theme.AuralysPill
import com.jayra.app.ui.theme.AuralysSurface
import com.jayra.app.ui.theme.AuralysTextPrimary
import com.jayra.app.ui.theme.AuralysTextSecondary
import com.jayra.app.ui.theme.SFProFontFamily

@Composable
fun MusicHomeScreen(
    viewModel: MusicViewModel,
    onOpenPlayer: () -> Unit,
    modifier: Modifier = Modifier
) {
        val trendingCharts by viewModel.trendingCharts.collectAsState()
    val topArtists by viewModel.topArtists.collectAsState()
    androidx.compose.runtime.LaunchedEffect(Unit) { viewModel.loadCatalogHome() }

    val uiState by viewModel.uiState.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val currentSong by viewModel.currentSong.collectAsState()
    val isPlaying by viewModel.isPlaying.collectAsState()
    val isBuffering by viewModel.isBuffering.collectAsState()
    val playbackError by viewModel.playbackError.collectAsState()
    val quickPicks by viewModel.quickPicks.collectAsState()
    val isQuickPicksLoading by viewModel.isQuickPicksLoading.collectAsState()
    val quickPicksError by viewModel.quickPicksError.collectAsState()
    val searchHistory by viewModel.searchHistory.collectAsState()
    val currentPosition by viewModel.currentPosition.collectAsState()
    val duration by viewModel.duration.collectAsState()

    val focusManager = LocalFocusManager.current

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(AuralysBackground)
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(top = 8.dp),
            contentPadding = PaddingValues(bottom = if (currentSong != null) 182.dp else 108.dp)
        ) {
            // Header — iOS / Auralys large title
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "AURALYS MUSIC",
                            fontFamily = SFProFontFamily,
                            color = AuralysAccent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.1.sp
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "Dengarkan",
                            fontFamily = SFProFontFamily,
                            color = AuralysTextPrimary,
                            fontSize = 32.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.6).sp
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(AuralysSurface)
                            .border(1.dp, AuralysOutline, CircleShape)
                            .clickable { viewModel.onRetry() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Muat Ulang",
                            tint = AuralysTextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Search Pill (#2C2C2E) + Auralys Red Action Button (#FA2D48)
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(AuralysPill)
                            .border(0.75.dp, AuralysOutline, RoundedCornerShape(24.dp))
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = AuralysTextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = "Cari lagu, artis, atau lirik...",
                                    fontFamily = SFProFontFamily,
                                    color = AuralysTextSecondary,
                                    fontSize = 15.sp
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { viewModel.onSearchQueryChange(it) },
                                singleLine = true,
                                textStyle = TextStyle(
                                    fontFamily = SFProFontFamily,
                                    color = AuralysTextPrimary,
                                    fontSize = 15.sp
                                ),
                                cursorBrush = SolidColor(AuralysAccent),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(
                                    onSearch = {
                                        viewModel.searchNow()
                                        focusManager.clearFocus()
                                    }
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (searchQuery.isNotEmpty()) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Hapus",
                                tint = AuralysTextSecondary,
                                modifier = Modifier
                                    .size(18.dp)
                                    .clickable { viewModel.onSearchQueryChange("") }
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(AuralysAccent)
                            .clickable {
                                viewModel.searchNow()
                                focusManager.clearFocus()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = "Cari",
                            tint = AuralysTextPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            when (val state = uiState) {
                is MusicUiState.Loading -> {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 64.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                color = AuralysAccent,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }
                }

                is MusicUiState.Error -> {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 48.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = state.message,
                                fontFamily = SFProFontFamily,
                                color = AuralysTextSecondary,
                                fontSize = 14.sp,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(14.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(AuralysAccent)
                                    .clickable { viewModel.onRetry() }
                                    .padding(horizontal = 22.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = "Coba Lagi",
                                    fontFamily = SFProFontFamily,
                                    color = AuralysTextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                is MusicUiState.Success -> {
                    item {
                        AuralysSectionHeader(title = "Hasil Pencarian", action = "${state.songs.size} lagu")
                    }
                    items(state.songs, key = { it.id }) { song ->
                        AuralysSongRow(
                            song = song,
                            isCurrent = currentSong?.id == song.id,
                            isPlaying = isPlaying && currentSong?.id == song.id,
                            onClick = {
                                viewModel.onSongClick(song)
                                onOpenPlayer()
                            }
                        )
                    }
                }

                is MusicUiState.Empty -> {
                    if (searchHistory.isNotEmpty()) {
                        item {
                            AuralysSectionHeader(
                                title = "Terakhir Dicari",
                                action = "Hapus",
                                onActionClick = { viewModel.onClearHistory() }
                            )
                        }
                        item {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(searchHistory) { q ->
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(20.dp))
                                            .background(AuralysPill)
                                            .border(0.75.dp, AuralysOutline, RoundedCornerShape(20.dp))
                                            .clickable { viewModel.onHistoryClick(q) }
                                            .padding(horizontal = 14.dp, vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = q,
                                            fontFamily = SFProFontFamily,
                                            color = AuralysTextPrimary,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (quickPicks.isNotEmpty()) {
                        item {
                            AuralysSectionHeader(title = "Pilihan Teratas", action = "${quickPicks.size} lagu")
                        }
                        item {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                items(quickPicks.take(8).distinctBy { it.id }, key = { "rel_${it.id}" }) { song ->
                                    AuralysAlbumCard(
                                        song = song,
                                        isCurrent = currentSong?.id == song.id,
                                        onClick = {
                                            viewModel.onSongClick(song)
                                            onOpenPlayer()
                                        }
                                    )
                                }
                            }
                        }

                        item {
                            AuralysSectionHeader(title = "Untukmu", action = "Putar")
                        }
                        items(quickPicks.distinctBy { it.id }, key = { "pick_${it.id}" }) { song ->
                            AuralysSongRow(
                                song = song,
                                isCurrent = currentSong?.id == song.id,
                                isPlaying = isPlaying && currentSong?.id == song.id,
                                onClick = {
                                    viewModel.onSongClick(song)
                                    onOpenPlayer()
                                }
                            )
                        }
                    } else if (isQuickPicksLoading) {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 80.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                CircularProgressIndicator(
                                    color = AuralysAccent,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(30.dp)
                                )
                                Spacer(Modifier.height(14.dp))
                                Text(
                                    text = "Memuat katalog musik...",
                                    fontFamily = SFProFontFamily,
                                    color = AuralysTextSecondary,
                                    fontSize = 14.sp
                                )
                            }
                        }
                    } else {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 72.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MusicNote,
                                    contentDescription = null,
                                    tint = AuralysTextSecondary,
                                    modifier = Modifier.size(36.dp)
                                )
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    text = quickPicksError ?: "Belum ada daftar musik",
                                    fontFamily = SFProFontFamily,
                                    color = AuralysTextSecondary,
                                    fontSize = 14.sp,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(16.dp))
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(AuralysAccent)
                                        .clickable { viewModel.loadQuickPicks() }
                                        .padding(horizontal = 22.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        text = "Coba Lagi",
                                        fontFamily = SFProFontFamily,
                                        color = AuralysTextPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Auralys / Apple Music Flat Mini-Player (NO blur)
        currentSong?.let { song ->
            val progress = if (duration > 0L) (currentPosition.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 14.dp, vertical = 88.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(AuralysSurface.copy(alpha = 0.96f))
                    .border(1.dp, AuralysOutline, RoundedCornerShape(20.dp))
                    .clickable { onOpenPlayer() }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AsyncImage(
                        model = song.coverUrl,
                        contentDescription = song.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(AuralysPill)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = song.title,
                            fontFamily = SFProFontFamily,
                            color = AuralysTextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = when {
                                !playbackError.isNullOrBlank() -> "Gagal memutar — ketuk coba lagi"
                                isBuffering -> "Memuat stream..."
                                else -> song.artist
                            },
                            fontFamily = SFProFontFamily,
                            color = if (!playbackError.isNullOrBlank()) AuralysAccent else AuralysTextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = { viewModel.onPrev() }, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.SkipPrevious,
                            contentDescription = "Sebelumnya",
                            tint = AuralysTextPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(AuralysAccent)
                            .clickable {
                                if (!playbackError.isNullOrBlank()) viewModel.retryPlayback()
                                else viewModel.onPlayPauseClick()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (isBuffering) {
                            CircularProgressIndicator(
                                color = AuralysTextPrimary,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                        } else {
                            Icon(
                                imageVector = when {
                                    !playbackError.isNullOrBlank() -> Icons.Rounded.Refresh
                                    isPlaying -> Icons.Rounded.Pause
                                    else -> Icons.Rounded.PlayArrow
                                },
                                contentDescription = "Play/Pause",
                                tint = AuralysTextPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    IconButton(onClick = { viewModel.onNext() }, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = "Berikutnya",
                            tint = AuralysTextPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(AuralysPill)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress)
                            .height(3.dp)
                            .background(AuralysAccent)
                    )
                }
            }
        }
    }
}

@Composable
private fun AuralysSectionHeader(
    title: String,
    action: String? = null,
    onActionClick: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            fontFamily = SFProFontFamily,
            color = AuralysTextPrimary,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.3).sp
        )
        if (!action.isNullOrBlank()) {
            Text(
                text = action,
                fontFamily = SFProFontFamily,
                color = AuralysAccent,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = if (onActionClick != null) Modifier.clickable(onClick = onActionClick) else Modifier
            )
        }
    }
}

@Composable
private fun AuralysAlbumCard(
    song: Song,
    isCurrent: Boolean,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(142.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
    ) {
        Box {
            AsyncImage(
                model = song.coverUrl,
                contentDescription = song.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(142.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(AuralysSurface)
                    .border(
                        width = if (isCurrent) 1.5.dp else 0.75.dp,
                        color = if (isCurrent) AuralysAccent else AuralysOutline,
                        shape = RoundedCornerShape(18.dp)
                    )
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(10.dp)
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(AuralysAccent),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = AuralysTextPrimary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = song.title,
            fontFamily = SFProFontFamily,
            color = if (isCurrent) AuralysAccent else AuralysTextPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = song.artist,
            fontFamily = SFProFontFamily,
            color = AuralysTextSecondary,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun AuralysSongRow(
    song: Song,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 3.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (isCurrent) AuralysSurface else Color.Transparent)
            .border(
                width = if (isCurrent) 0.75.dp else 0.dp,
                color = if (isCurrent) AuralysOutline else Color.Transparent,
                shape = RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onClick)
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
                .background(AuralysSurface)
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                fontFamily = SFProFontFamily,
                color = if (isCurrent) AuralysAccent else AuralysTextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "${song.artist} • ${song.duration}",
                fontFamily = SFProFontFamily,
                color = AuralysTextSecondary,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (isCurrent) {
            Icon(
                imageVector = if (isPlaying) Icons.Rounded.GraphicEq else Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = AuralysAccent,
                modifier = Modifier.size(22.dp)
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.MoreHoriz,
                contentDescription = null,
                tint = AuralysTextSecondary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

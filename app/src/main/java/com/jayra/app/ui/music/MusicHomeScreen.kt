package com.jayra.app.ui.music

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.jayra.app.data.ytmusic.MusicUiState
import com.jayra.app.data.ytmusic.YtMusicSection
import com.jayra.app.data.ytmusic.YtMusicSong
import com.jayra.app.ui.theme.IOSBlue
import com.jayra.app.ui.theme.IOSBlueDark
import com.jayra.app.ui.theme.IOSGray5
import com.jayra.app.ui.theme.IOSGray5Dark
import com.jayra.app.ui.theme.IOSGray6
import com.jayra.app.ui.theme.IOSGray6Dark
import com.jayra.app.ui.theme.IOSLabel
import com.jayra.app.ui.theme.IOSLabelDark
import com.jayra.app.ui.theme.IOSRed
import com.jayra.app.ui.theme.IOSSecondaryLabel
import com.jayra.app.ui.theme.IOSSecondaryLabelDark
import com.jayra.app.ui.theme.IOSSystemGroupedBackground
import com.jayra.app.ui.theme.IOSSystemGroupedBackgroundDark
import com.jayra.app.ui.theme.JayraTheme

@Composable
fun MusicHomeScreen(
    onBack: (() -> Unit)? = null,
    onSongClick: (YtMusicSong) -> Unit,
    viewModel: MusicViewModel = viewModel()
) {
    if (onBack != null) {
        BackHandler { onBack() }
    }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isDark = com.jayra.app.ui.theme.LocalJayraDarkTheme.current

    MaterialTheme {
        Scaffold(
            containerColor = if (isDark) com.jayra.app.ui.theme.IOSSystemGroupedBackgroundDark
            else com.jayra.app.ui.theme.IOSSystemGroupedBackground,
            topBar = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { onBack?.invoke() },
                        modifier = Modifier
                            .size(44.dp)
                            .testTag("music_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Kembali",
                            tint = if (isDark) IOSBlueDark else IOSBlue
                        )
                    }

                    Text(
                        text = "Musik",
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isDark) IOSLabelDark else IOSLabel,
                        modifier = Modifier.weight(1f)
                    )

                    IconButton(
                        onClick = {},
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "Menu Lainnya",
                            tint = if (isDark) IOSBlueDark else IOSBlue
                        )
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(if (isDark) com.jayra.app.ui.theme.IOSSystemGroupedBackgroundDark
                    else com.jayra.app.ui.theme.IOSSystemGroupedBackground)
                    .padding(innerPadding)
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    val state = uiState
                    when (state) {
                        is MusicUiState.Loading -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(200.dp)
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(if (isDark) IOSGray6Dark else IOSGray6),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("Memuat musik...", color = if (isDark) IOSLabelDark else IOSLabel)
                            }
                        }
                        is MusicUiState.Empty -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(200.dp)
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(if (isDark) IOSGray6Dark else IOSGray6),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("Putar Musik Full Track", color = if (isDark) IOSLabelDark else IOSLabel, textAlign = TextAlign.Center)
                            }
                        }
                        is MusicUiState.Error -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(200.dp)
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(if (isDark) IOSGray6Dark else IOSGray6),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("Gagal memuat musik", color = if (isDark) IOSLabelDark else IOSLabel, textAlign = TextAlign.Center)
                            }
                        }
                        is MusicUiState.Success -> {
                            if (state.songs.isEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(200.dp)
                                        .clip(RoundedCornerShape(24.dp))
                                        .background(if (isDark) IOSGray6Dark else IOSGray6),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("Lagu tidak ditemukan", color = if (isDark) IOSLabelDark else IOSLabel, textAlign = TextAlign.Center)
                                }
                            } else {
                                LazyColumn(
                                    modifier = Modifier
                                        .fillMaxSize(),
                                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 88.dp),
                                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)
                                ) {
                                    items(
                                        items = state.songs,
                                        key = { it.id },
                                        contentType = { "song_item" }
                                    ) { song ->
                                        MusicSongItemSimple(
                                            song = song,
                                            isCurrentSong = null,
                                            isPlaying = false,
                                            isBuffering = false,
                                            isDark = isDark,
                                            onClick = onSongClick
                                        )
                                    }
                                }
                            }
                        }
                        is MusicUiState.HomeSuccess -> {
                            if (state.sections.isEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(200.dp)
                                        .clip(RoundedCornerShape(24.dp))
                                        .background(if (isDark) IOSGray6Dark else IOSGray6),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("Lagu tidak ditemukan", color = if (isDark) IOSLabelDark else IOSLabel, textAlign = TextAlign.Center)
                                }
                            } else {
                                LazyColumn(
                                    modifier = Modifier
                                        .fillMaxSize(),
                                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 88.dp),
                                    verticalArrangement = Arrangement.spacedBy(20.dp)
                                ) {
                                    items(
                                        items = state.sections,
                                        key = { it.id }
                                    ) { section ->
                                        MusicSectionSimple(
                                            section = section,
                                            isDark = isDark,
                                            onSongClick = onSongClick
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MusicSectionSimple(
    section: YtMusicSection,
    isDark: Boolean,
    onSongClick: (YtMusicSong) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = section.title,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = if (isDark) IOSLabelDark else IOSLabel
            )
            Text(
                text = "Lihat Semua",
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = if (isDark) IOSBlueDark else IOSBlue
            )
        }
        Spacer(modifier = Modifier.height(8.dp))

        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(
                items = section.songs,
                key = { it.id }
            ) { song ->
                MusicCardItemSimple(
                    song = song,
                    isDark = isDark,
                    onClick = onSongClick
                )
            }
        }
    }
}

@Composable
fun MusicCardItemSimple(
    song: YtMusicSong,
    isDark: Boolean,
    onClick: (YtMusicSong) -> Unit
) {
    val cardColor = if (isDark) IOSGray5Dark else IOSGray5
    val textColor = if (isDark) IOSLabelDark else IOSLabel
    val subTextColor = if (isDark) IOSSecondaryLabelDark else IOSSecondaryLabel

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(16.dp)),
        elevation = CardDefaults.cardElevation(),
        colors = CardDefaults.cardColors(
            containerColor = cardColor
        )
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(cardColor)
            ) {
                if (song.coverUrl.isNotBlank()) {
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current)
                            .data(song.coverUrl)
                            .crossfade(true)
                            .build(),
                        contentDescription = song.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = "Cover",
                        tint = subTextColor,
                        modifier = Modifier.size(48.dp).padding(16.dp)
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = song.title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = textColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = song.artist,
                    fontSize = 12.sp,
                    color = subTextColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun MusicSongItemSimple(
    song: YtMusicSong,
    isCurrentSong: Boolean? = null,
    isPlaying: Boolean = false,
    isBuffering: Boolean = false,
    isDark: Boolean = true,
    onClick: (YtMusicSong) -> Unit
) {
    val titleColor = if (isCurrentSong == true) IOSBlue else IOSLabel

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .clickable(onClick = { onClick(song) })
            .testTag("song_item_${song.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(if (isDark) IOSGray6Dark else IOSGray6)
        ) {
            if (song.coverUrl.isNotBlank()) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(song.coverUrl)
                        .crossfade(true)
                        .build(),
                    contentDescription = song.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = "Cover",
                    tint = IOSSecondaryLabel,
                    modifier = Modifier.size(26.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = song.title,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (song.isExplicit) {
                    Spacer(Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(IOSRed.copy(alpha = 0.16f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "E",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = IOSRed
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = song.artist,
                fontSize = 14.sp,
                color = IOSSecondaryLabel,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = song.duration,
                fontSize = 12.sp,
                color = IOSSecondaryLabel
            )
        }

        Spacer(modifier = Modifier.width(4.dp))

        Box(
            modifier = Modifier.size(44.dp),
            contentAlignment = Alignment.Center
        ) {
            IconButton(
                onClick = { onClick(song) },
                modifier = Modifier.size(44.dp)
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (isPlaying) "Jeda" else "Putar",
                    tint = IOSBlue,
                    modifier = Modifier.size(26.dp)
                )
            }
        }
    }
}

@Composable
private fun MusicEmptyState(
    isDark: Boolean,
    accentBlue: Color,
    modifier: Modifier = Modifier
) {
    val label = if (isDark) IOSLabelDark else IOSLabel
    val sub = if (isDark) IOSSecondaryLabelDark else IOSSecondaryLabel
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(accentBlue.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = "Music",
                tint = accentBlue,
                modifier = Modifier.size(36.dp)
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "Putar Musik Full Track",
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            color = label,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Ketik judul lagu atau nama artis di kolom pencarian",
            fontSize = 14.sp,
            color = sub,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun MusicErrorState(
    message: String,
    accentBlue: Color,
    labelColor: Color,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Rounded.Warning,
            contentDescription = "Warning",
            tint = IOSRed,
            modifier = Modifier.size(44.dp)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = message.ifBlank { "Gagal memuat musik" },
            fontSize = 16.sp,
            color = labelColor,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(14.dp))
        Button(
            onClick = onRetry,
            colors = ButtonDefaults.buttonColors(containerColor = accentBlue),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text(
                text = "Coba Lagi",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White
            )
        }
    }
}
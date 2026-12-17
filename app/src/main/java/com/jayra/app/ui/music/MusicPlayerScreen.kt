package com.jayra.app.ui.music

import androidx.activity.compose.BackHandler
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.jayra.app.data.ytmusic.YtMusicPlayerResponse
import com.jayra.app.data.ytmusic.YtMusicSong
import com.jayra.app.ui.theme.IOSBlue
import com.jayra.app.ui.theme.IOSBlueDark
import com.jayra.app.ui.theme.IOSGray5
import com.jayra.app.ui.theme.IOSGray5Dark
import com.jayra.app.ui.theme.IOSGray6
import com.jayra.app.ui.theme.IOSGray6Dark
import com.jayra.app.ui.theme.IOSLabel
import com.jayra.app.ui.theme.IOSLabelDark
import com.jayra.app.ui.theme.IOSSecondaryLabel
import com.jayra.app.ui.theme.IOSSecondaryLabelDark
import com.jayra.app.ui.theme.IOSSystemBackground
import com.jayra.app.ui.theme.IOSSecondaryLabel
import com.jayra.app.ui.theme.IOSSecondaryLabelDark
import com.jayra.app.ui.theme.IOSSystemBackground
import com.jayra.app.ui.theme.IOSSystemGroupedBackground
import com.jayra.app.ui.theme.IOSSystemGroupedBackgroundDark
import com.jayra.app.ui.theme.JayraTheme

@Composable
fun MusicPlayerScreen(
    viewModel: MusicViewModel = viewModel(),
    isPlaying: Boolean = false,
    currentSong: YtMusicSong? = null,
    onBack: (() -> Unit)? = null
) {
    if (onBack != null) {
        BackHandler { onBack() }
    }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isDark = com.jayra.app.ui.theme.LocalJayraDarkTheme.current

    MaterialTheme {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    if (isDark) com.jayra.app.ui.theme.IOSSystemGroupedBackgroundDark
                    else com.jayra.app.ui.theme.IOSSystemGroupedBackground
                )
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { onBack?.invoke() },
                        modifier = Modifier.size(44.dp).testTag("music_back_button")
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
                        modifier = Modifier.padding(start = 16.dp)
                    )
                }

                // Content area
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (currentSong != null) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(240.dp)
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(if (isDark) IOSGray6Dark else IOSGray6),
                                contentAlignment = Alignment.Center
                            ) {
                                if (currentSong.coverUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = ImageRequest.Builder(LocalContext.current)
                                            .data(currentSong.coverUrl)
                                            .crossfade(true)
                                            .build(),
                                        contentDescription = currentSong.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.MusicNote,
                                        contentDescription = "Cover",
                                        tint = IOSSecondaryLabel,
                                        modifier = Modifier.size(120.dp)
                                    )
                                }
                            }

                            Text(
                                text = currentSong.title,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isDark) IOSLabelDark else IOSLabel,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )

                            Text(
                                text = currentSong.artist,
                                fontSize = 16.sp,
                                color = if (isDark) IOSSecondaryLabelDark else IOSSecondaryLabel,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )

                            Text(
                                text = currentSong.duration,
                                fontSize = 14.sp,
                                color = if (isDark) IOSGray6 else IOSGray6
                            )

                            IconButton(
                                onClick = {
                                    viewModel.onPlayPauseClick()
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .padding(top = 12.dp)
                                    .testTag("music_play_pause_button")
                            ) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (isPlaying) "Jeda" else "Putar",
                                    tint = if (isPlaying) IOSBlueDark else IOSBlue,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                    } else {
                        Text(
                            text = "Cari lagu, artis, atau album...",
                            fontSize = 16.sp,
                            color = if (isDark) IOSSecondaryLabelDark else IOSSecondaryLabel,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}
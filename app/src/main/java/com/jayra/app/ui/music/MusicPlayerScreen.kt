package com.jayra.app.ui.music

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconDefaults
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.TextUnit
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
import com.jayra.app.ui.theme.IOSSystemGroupedBackground
import com.jayra.app.ui.theme.IOSSystemGroupedBackgroundDark
import com.jayra.app.ui.theme.IOSSystemBackground
import com.jayra.app.ui.theme.IOSSystemBackgroundDark
import com.jayra.app.ui.theme.JayraTheme
import com.jayra.app.util.GlassEffectPrefs
import com.jayra.app.util.glassSurfaceV2
import com.jayra.app.util.glassSurfaceV2.glassSurfaceV2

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
                        .padding(horizontal = 16.dp, vertical = 16.dp)
                        .glassSurfaceV2(
                            glassSpec = remember(GlassEffectPrefs.enabledState.value) {
                                LiquidGlassSpecV2.forTier(
                                    GlassEffectPrefs.resolveTier(),
                                    isDark
                                ).surface
                            },
                            solidColor = if (isDark) com.jayra.app.ui.theme.IOSGray6Dark
                            else com.jayra.app.ui.theme.IOSGray6,
                            cornerRadius = 24.dp
                        ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag(\"music_back_button\")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Kembali",
                            tint = if (isDark) com.jayra.app.ui.theme.IOSBlueDark else com.jayra.app.ui.theme.IOSBlue
                        )
                    }

                    Text(
                        text = "Musik",
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isDark) com.jayra.app.ui.theme.IOSLabelDark else com.jayra.app.ui.theme.IOSLabel,
                        modifier = Modifier.padding(start = 16.dp)
                    )
                }

                // Content
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                        .glassSurfaceV2(
                            glassSpec = remember(GlassEffectPrefs.enabledState.value) {
                                LiquidGlassSpecV2.forTier(
                                    GlassEffectPrefs.resolveTier(),
                                    isDark
                                ).surface
                            },
                            solidColor = if (isDark) com.jayra.app.ui.theme.IOSGray6Dark
                            else com.jayra.app.ui.theme.IOSGray6,
                            cornerRadius = 24.dp
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (currentSong != null) {
                        // Album art
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(240.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .glassSurfaceV2(
                                    glassSpec = remember(GlassEffectPrefs.enabledState.value) {
                                        LiquidGlassSpecV2.forTier(
                                            GlassEffectPrefs.resolveTier(),
                                            isDark
                                        ).surface
                                    },
                                    solidColor = if (isDark) com.jayra.app.ui.theme.IOSGray6Dark
                                    else com.jayra.app.ui.theme.IOSGray6,
                                    cornerRadius = 24.dp
                                ),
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
                                    tint = if (isDark) com.jayra.app.ui.theme.IOSGray6Dark
                                    else com.jayra.app.ui.theme.IOSGray6,
                                    modifier = Modifier
                                        .size(120.dp)
                                        .padding(16.dp)
                                )
                            }
                        }

                        // Song info
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp)
                                .glassSurfaceV2(
                                    glassSpec = remember(GlassEffectPrefs.enabledState.value) {
                                        LiquidGlassSpecV2.forTier(
                                            GlassEffectPrefs.resolveTier(),
                                            isDark
                                        ).surface
                                    },
                                    solidColor = if (isDark) com.jayra.app.ui.theme.IOSGray5Dark
                                    else com.jayra.app.ui.theme.IOSGray5,
                                    cornerRadius = 18.dp
                                ),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = currentSong.title,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isDark) com.jayra.app.ui.theme.IOSLabelDark
                                else com.jayra.app.ui.theme.IOSLabel,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = currentSong.artist,
                                fontSize = 16.sp,
                                color = if (isDark) com.jayra.app.ui.theme.IOSSecondaryLabelDark
                                else com.jayra.app.ui.theme.IOSSecondaryLabel,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = currentSong.duration,
                                fontSize = 14.sp,
                                color = if (isDark) com.jayra.app.ui.theme.IOSGray6
                                else com.jayra.app.ui.theme.IOSGray6,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .glassSurfaceV2(
                                    glassSpec = remember(GlassEffectPrefs.enabledState.value) {
                                        LiquidGlassSpecV2.forTier(
                                            GlassEffectPrefs.resolveTier(),
                                            isDark
                                        ).surface
                                    },
                                    solidColor = if (isDark) com.jayra.app.ui.theme.IOSGray6Dark
                                    else com.jayra.app.ui.theme.IOSGray6,
                                    cornerRadius = 24.dp
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Cari lagu, artis, atau album...",
                                fontSize = 16.sp,
                                color = if (isDark) com.jayra.app.ui.theme.IOSSecondaryLabelDark
                                else com.jayra.app.ui.theme.IOSSecondaryLabel,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(16.dp)
                            )
                        }
                    }

                    // Play controls
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                            .glassSurfaceV2(
                                glassSpec = remember(GlassEffectPrefs.enabledState.value) {
                                    LiquidGlassSpecV2.forTier(
                                        GlassEffectPrefs.resolveTier(),
                                        isDark
                                    ).surface
                                },
                                solidColor = if (isDark) com.jayra.app.ui.theme.IOSGray5Dark
                                else com.jayra.app.ui.theme.IOSGray5,
                                cornerRadius = 24.dp
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        IconButton(
                            onClick = {
                                if (isPlaying) {
                                    viewModel.onPlayPauseClick()
                                } else {
                                    viewModel.onPlayPauseClick()
                                }
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag(\"music_play_pause_button\")
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause
                                else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlaying) "Jeda" else "Putar",
                                tint = if (isPlaying) com.jayra.app.ui.theme.IOSGray6
                                else com.jayra.app.ui.theme.IOSBlue,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
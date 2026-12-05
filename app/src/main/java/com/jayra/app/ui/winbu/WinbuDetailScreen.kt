package com.jayra.app.ui.winbu

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalContext
import android.content.Context
import android.content.ClipboardManager
import android.content.ClipData
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jayra.app.data.WinbuGenreItem
import com.jayra.app.data.StreamErrorRecord
import com.jayra.app.data.WinbuItem
import com.jayra.app.ui.anime.JayraCustomExoPlayer
import com.jayra.app.ui.theme.SFProFontFamily
import com.jayra.app.util.JayraPipManager

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WinbuDetailScreen(
    viewModel: WinbuViewModel,
    onBack: () -> Unit,
    onOpenGenre: (WinbuGenreItem) -> Unit,
    onOpenItem: (WinbuItem) -> Unit,
    onPlayEpisode: (episodeId: String, title: String, isDirectFilm: Boolean) -> Unit
) {
    val state by viewModel.detailState.collectAsStateWithLifecycle()
    val detail = state.detail
    var synopsisExpanded by rememberSaveable(state.itemId) { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(WinbuColors.Background)
    ) {
        when {
            state.isLoading && detail == null -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    WinbuVidioShimmerBox(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(340.dp)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    WinbuVidioShimmerBox(
                        modifier = Modifier
                            .padding(horizontal = 16.dp)
                            .fillMaxWidth(0.75f)
                            .height(26.dp)
                            .clip(RoundedCornerShape(14.dp))
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    WinbuVidioShimmerBox(
                        modifier = Modifier
                            .padding(horizontal = 16.dp)
                            .fillMaxWidth()
                            .height(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                    )
                }
            }

            state.error != null && detail == null -> {
                WinbuStateMessageBox(
                    message = state.error ?: "Detail gagal dimuat.",
                    actionLabel = "Coba Lagi",
                    onAction = { viewModel.loadDetail(state.itemId, state.kindHint) }
                )
            }

            detail != null -> {
                val episodes = detail.episodes.orEmpty().distinctBy { it.resolvedId.ifBlank { it.displayTitle } }
                val hasDirectFilm = !detail.streamOptions.isNullOrEmpty() || !detail.downloads.isNullOrEmpty()
                val currentAsItem = WinbuItem(
                    title = detail.displayTitle,
                    id = state.itemId,
                    type = detail.info?.type ?: state.kindHint,
                    image = detail.bestImage,
                    rating = detail.info?.rating
                )

                LazyColumn(
                    contentPadding = PaddingValues(bottom = 32.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    item(key = "header") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(0.92f)
                        ) {
                            WinbuPosterImage(
                                url = detail.bestImage,
                                contentDescription = detail.displayTitle,
                                isHero = true,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            0f to Color(0x660A0E17),
                                            0.45f to Color(0x330A0E17),
                                            0.82f to Color(0xE60A0E17),
                                            1f to WinbuColors.Background
                                        )
                                    )
                            )
                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                            ) {
                                Text(
                                    text = detail.displayTitle,
                                    fontFamily = SFProFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 23.sp,
                                    lineHeight = 28.sp,
                                    color = WinbuColors.TextPrimary
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    detail.info?.rating?.takeIf { it.isNotBlank() && it != "N/A" }?.let { r ->
                                        item(key = "meta_rating") { WinbuMetaPill(text = r, isGold = true) }
                                    }
                                    detail.info?.type?.takeIf { it.isNotBlank() }?.let { v -> item(key = "meta_type") { WinbuMetaPill(v) } }
                                    detail.info?.status?.takeIf { it.isNotBlank() }?.let { v -> item(key = "meta_status") { WinbuMetaPill(v) } }
                                    detail.info?.duration?.takeIf { it.isNotBlank() }?.let { v -> item(key = "meta_dur") { WinbuMetaPill(v) } }
                                    detail.info?.season?.takeIf { it.isNotBlank() }?.let { v -> item(key = "meta_season") { WinbuMetaPill(v) } }
                                }
                            }
                        }
                    }

                    item(key = "actions") {
                        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                val firstEp = episodes.firstOrNull { it.resolvedId.isNotBlank() }
                                val canPlay = firstEp != null || hasDirectFilm
                                Surface(
                                    color = if (canPlay) WinbuColors.VidioRed else WinbuColors.SurfaceElevated,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .winbuSpringClickable(enabled = canPlay) {
                                            if (firstEp != null) {
                                                onPlayEpisode(firstEp.resolvedId, firstEp.displayTitle, false)
                                            } else if (hasDirectFilm) {
                                                onPlayEpisode(state.itemId, detail.displayTitle, true)
                                            }
                                        }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center,
                                        modifier = Modifier.fillMaxSize()
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.PlayArrow,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = when {
                                                firstEp != null -> "Tonton ${firstEp.displayTitle}"
                                                hasDirectFilm -> "Putar Film"
                                                else -> "Belum Tersedia"
                                            },
                                            fontFamily = SFProFontFamily,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 15.sp,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(14.dp))

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .winbuGlassSurface(cornerRadius = 16.dp, fillColor = WinbuColors.Surface)
                                    .animateContentSize(spring(stiffness = Spring.StiffnessMediumLow))
                                    .winbuSpringClickable(pressedScale = 0.99f) {
                                        synopsisExpanded = !synopsisExpanded
                                    }
                                    .padding(14.dp)
                            ) {
                                Text(
                                    text = "Sinopsis",
                                    fontFamily = SFProFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                    color = WinbuColors.TextPrimary
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = detail.displaySynopsis,
                                    fontFamily = SFProFontFamily,
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp,
                                    color = WinbuColors.TextSecondary,
                                    maxLines = if (synopsisExpanded) 30 else 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            val genres = detail.info?.genres.orEmpty()
                            if (genres.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(12.dp))
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    itemsIndexed(genres, key = { idx, genre -> "genre_${idx}_${genre.resolvedSlug}" }) { _, genre ->
                                        WinbuFilterChip(
                                            label = genre.displayName,
                                            selected = false,
                                            onClick = { onOpenGenre(genre) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (episodes.isNotEmpty()) {
                        item(key = "ep_title") {
                            Spacer(modifier = Modifier.height(18.dp))
                            WinbuSectionHeader(
                                title = "Daftar Episode (${episodes.size})",
                                actionLabel = null
                            )
                        }
                        itemsIndexed(
                            items = episodes,
                            key = { idx, ep -> "ep_${idx}_${ep.resolvedId}" }
                        ) { _, ep ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 4.dp)
                                    .winbuGlassSurface(cornerRadius = 14.dp, fillColor = WinbuColors.SurfaceElevated)
                                    .winbuSpringClickable(enabled = ep.resolvedId.isNotBlank(), pressedScale = 0.97f) {
                                        if (ep.resolvedId.isNotBlank()) {
                                            onPlayEpisode(ep.resolvedId, ep.displayTitle, false)
                                        }
                                    }
                                    .padding(horizontal = 14.dp, vertical = 12.dp)
                            ) {
                                Text(
                                    text = ep.displayTitle,
                                    fontFamily = SFProFontFamily,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 14.sp,
                                    color = WinbuColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(WinbuColors.VidioRed.copy(alpha = 0.18f))
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PlayArrow,
                                        contentDescription = "Putar",
                                        tint = WinbuColors.VidioRed,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    val recs = detail.recommendations.orEmpty().distinctBy { it.resolvedId.ifBlank { it.displayTitle } }
                    if (recs.isNotEmpty()) {
                        item(key = "recs") {
                            Spacer(modifier = Modifier.height(18.dp))
                            WinbuSectionHeader(title = "Rekomendasi Serupa", actionLabel = null)
                            Spacer(modifier = Modifier.height(6.dp))
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                itemsIndexed(recs, key = { idx, rec -> "rec_${idx}_${rec.resolvedId}" }) { _, rec ->
                                    WinbuVidioPosterCard(item = rec, onClick = { onOpenItem(rec) })
                                }
                            }
                        }
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .winbuGlassSurface(cornerRadius = 22.dp, fillColor = Color(0xB80B0F17))
                            .winbuSpringClickable(onClick = onBack)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Kembali",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .winbuGlassSurface(cornerRadius = 22.dp, fillColor = Color(0xB80B0F17))
                            .winbuSpringClickable { viewModel.toggleBookmark(currentAsItem) }
                    ) {
                        Icon(
                            imageVector = if (state.isBookmarked) Icons.Rounded.Bookmark else Icons.Outlined.BookmarkBorder,
                            contentDescription = "Simpan",
                            tint = if (state.isBookmarked) WinbuColors.VidioRed else Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WinbuMetaPill(text: String, isGold: Boolean = false) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (isGold) WinbuColors.VidioGold.copy(alpha = 0.18f) else WinbuColors.SurfaceElevated)
            .border(
                width = 0.6.dp,
                color = if (isGold) WinbuColors.VidioGold.copy(alpha = 0.5f) else WinbuColors.GlassBorderDim,
                shape = RoundedCornerShape(14.dp)
            )
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        if (isGold) {
            Icon(
                imageVector = Icons.Rounded.Star,
                contentDescription = null,
                tint = WinbuColors.VidioGold,
                modifier = Modifier.size(12.dp)
            )
            Spacer(modifier = Modifier.width(3.dp))
        }
        Text(
            text = text,
            fontFamily = SFProFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 11.sp,
            color = if (isGold) WinbuColors.VidioGold else WinbuColors.TextSecondary
        )
    }
}

@Composable
fun WinbuPlayerScreen(
    viewModel: WinbuViewModel,
    onBack: () -> Unit,
    onSwitchEpisode: (episodeId: String, title: String) -> Unit,
    parentId: String = ""
) {
    val state by viewModel.playerState.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current
    val activeStream = state.activeStream
    val isInPip = JayraPipManager.isInSystemPip

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WinbuColors.BackgroundDeep)
            .then(if (isInPip) Modifier else Modifier.statusBarsPadding().navigationBarsPadding())
    ) {
        Box(
            modifier = if (isInPip) {
                Modifier.fillMaxSize().background(Color.Black)
            } else {
                Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black)
            }
        ) {
            when {
                state.isLoading || state.isResolvingServer -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        CircularProgressIndicator(
                            color = WinbuColors.VidioRed,
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(34.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = if (state.isLoading) "Memuat episode..." else "Menyiapkan stream video...",
                            fontFamily = SFProFontFamily,
                            fontSize = 13.sp,
                            color = WinbuColors.TextSecondary
                        )
                    }
                }

                activeStream != null && activeStream.url.isNotBlank() -> {
                    val srcName = listOf(activeStream.name, activeStream.quality)
                        .filterNotNull().joinToString(" ").ifBlank { "Stream" }
                    JayraCustomExoPlayer(
                        videoUrl = activeStream.url,
                        title = state.title,
                        streamHeaders = activeStream.headers,
                        sourceLabel = srcName,
                        onStreamError = { record -> viewModel.reportStreamError(record) },
                        onAutoFallbackNext = { viewModel.autoFallbackNextServer() },
                        onEnterInAppPip = { pos ->
                            JayraPipManager.startInAppPip(activeStream.url, state.title, pos)
                            onBack()
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }

                else -> {
                    val errLog = buildString {
                        if (!state.error.isNullOrBlank()) appendLine(state.error)
                        state.streamErrors.forEach { r ->
                            appendLine("[${r.sourceName}] (${r.errorCode}): ${r.exceptionText}")
                        }
                        if (state.fallbackEmbedUrl != null) appendLine("Fallback: ${state.fallbackEmbedUrl}")
                    }.trim().ifBlank { "Stream belum tersedia untuk judul ini." }
                    val ctx = LocalContext.current
                    var copied by remember(errLog) { mutableStateOf(false) }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp)
                    ) {
                        Text(
                            text = errLog,
                            fontFamily = SFProFontFamily,
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            color = WinbuColors.TextSecondary,
                            textAlign = TextAlign.Center,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(WinbuColors.VidioRed)
                                    .winbuSpringClickable { viewModel.autoFallbackNextServer() }
                                    .padding(horizontal = 14.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = "Coba Server Lain",
                                    fontFamily = SFProFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                    color = Color.White
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(WinbuColors.SurfaceElevated)
                                    .winbuSpringClickable {
                                        val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                                        cm?.setPrimaryClip(android.content.ClipData.newPlainText("WinbuError", errLog))
                                        copied = true
                                    }
                                    .padding(horizontal = 14.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = if (copied) "Tersalin" else "Salin Error",
                                    fontFamily = SFProFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                    color = WinbuColors.TextPrimary
                                )
                            }
                        }
                    }
                }
            }

            if (!isInPip) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color(0x99000000))
                        .winbuSpringClickable(onClick = onBack)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Kembali",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        if (!isInPip) LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(WinbuColors.Background)
        ) {
            if (state.streamErrors.isNotEmpty()) {
                item(key = "stream_error_panel") {
                    var expanded by remember { mutableStateOf(true) }
                    val clipboard = LocalContext.current.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    val allText = state.streamErrors.joinToString("\n") { "[${it.sourceName}] ${it.exceptionText}" }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xDD1A1A1A), RoundedCornerShape(16.dp))
                            .border(0.5.dp, Color(0x33FF6B60), RoundedCornerShape(16.dp))
                            .padding(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Detail Error (${state.streamErrors.size} sumber gagal)",
                                color = Color(0xFFFF6B60),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0x33FFFFFF))
                                    .winbuSpringClickable { expanded = !expanded }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = if (expanded) "Tutup" else "Lihat",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        if (expanded) {
                            Spacer(modifier = Modifier.height(8.dp))
                            state.streamErrors.forEachIndexed { idx, rec ->
                                Text(
                                    text = "${idx + 1}. [${rec.sourceName}] ${rec.exceptionText}",
                                    color = Color(0xFFFFD0CB),
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.padding(vertical = 2.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0x33FFFFFF))
                                    .winbuSpringClickable {
                                        clipboard.setPrimaryClip(ClipData.newPlainText("stream_errors", allText))
                                    }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = "Salin Semua Error",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
            item(key = "player_title") {
                Text(
                    text = state.title.ifBlank { "Winbu Player" },
                    fontFamily = SFProFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = WinbuColors.TextPrimary
                )
                val nav = state.episodeData?.navigation
                val prevId = nav?.prev?.validId
                val nextId = nav?.next?.validId
                if (prevId != null || nextId != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (prevId != null) {
                            WinbuNavEpisodeChip(
                                label = "Episode Sebelumnya",
                                isNext = false,
                                modifier = Modifier.weight(1f),
                                onClick = { onSwitchEpisode(prevId, "Episode Sebelumnya") }
                            )
                        }
                        if (nextId != null) {
                            WinbuNavEpisodeChip(
                                label = "Episode Berikutnya",
                                isNext = true,
                                modifier = Modifier.weight(1f),
                                onClick = { onSwitchEpisode(nextId, "Episode Berikutnya") }
                            )
                        }
                    }
                }
            }

            if (false && state.serverOptions.isNotEmpty()) {
                item(key = "servers") {
                    Text(
                        text = "Pilih Server & Kualitas",
                        fontFamily = SFProFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        color = WinbuColors.TextSecondary
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(state.serverOptions, key = { idx, opt -> "srv_${idx}_${opt.id}" }) { _, opt ->
                            WinbuFilterChip(
                                label = opt.label,
                                selected = state.selectedOptionId == opt.id,
                                onClick = { viewModel.selectServerOption(opt) }
                            )
                        }
                    }
                }
            }

            if (false && state.resolvedStreams.size > 1) {
                item(key = "substreams") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(state.resolvedStreams, key = { idx, srv -> "sub_${idx}_${srv.url}" }) { idx, srv ->
                            WinbuFilterChip(
                                label = "${srv.name} ${srv.quality.orEmpty()}".trim(),
                                selected = state.activeStreamIndex == idx,
                                accentColor = WinbuColors.VidioCyan,
                                onClick = { viewModel.switchActiveStream(idx) }
                            )
                        }
                    }
                }
            }

            val allEps = state.episodeData?.allEpisodes.orEmpty()
            if (allEps.isNotEmpty()) {
                item(key = "all_eps_header") {
                    Text(
                        text = "Semua Episode",
                        fontFamily = SFProFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        color = WinbuColors.TextSecondary
                    )
                }
                itemsIndexed(allEps, key = { idx, ep -> "allep_${idx}_${ep.resolvedId}" }) { _, ep ->
                    val isCurrent = ep.active == true || ep.resolvedId == state.episodeId
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .winbuGlassSurface(
                                cornerRadius = 12.dp,
                                fillColor = if (isCurrent) WinbuColors.VidioRed.copy(alpha = 0.18f) else WinbuColors.SurfaceElevated
                            )
                            .winbuSpringClickable(enabled = !isCurrent && ep.resolvedId.isNotBlank()) {
                                if (ep.resolvedId.isNotBlank()) {
                                    onSwitchEpisode(ep.resolvedId, ep.displayTitle)
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 11.dp)
                    ) {
                        Text(
                            text = ep.displayTitle,
                            fontFamily = SFProFontFamily,
                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 14.sp,
                            color = if (isCurrent) WinbuColors.VidioRed else WinbuColors.TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        if (isCurrent) {
                            Text(
                                text = "Diputar",
                                fontFamily = SFProFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp,
                                color = WinbuColors.VidioRed
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WinbuNavEpisodeChip(
    label: String,
    isNext: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .height(42.dp)
            .winbuGlassSurface(cornerRadius = 12.dp, fillColor = WinbuColors.SurfaceElevated)
            .winbuSpringClickable(onClick = onClick)
            .padding(horizontal = 10.dp)
    ) {
        if (!isNext) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                contentDescription = null,
                tint = WinbuColors.TextPrimary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
        }
        Text(
            text = label,
            fontFamily = SFProFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
            color = WinbuColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (isNext) {
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = WinbuColors.TextPrimary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

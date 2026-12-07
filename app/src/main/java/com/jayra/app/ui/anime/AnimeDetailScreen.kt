package com.jayra.app.ui.anime

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.delay

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Comment
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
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
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.jayra.app.data.AnimeCardItem
import com.jayra.app.data.StreamErrorRecord
import com.jayra.app.data.AnimeEpisodeItem
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.okhttp.OkHttpDataSource
import com.jayra.app.data.NetworkClient
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import com.jayra.app.ui.theme.SFProFontFamily
import android.graphics.Rect as AndroidRect
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.PictureInPicture
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import com.jayra.app.util.JayraPipManager

@Composable
fun AnimeDetailScreen(
    animeSlug: String,
    viewModel: AnimeViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    val detail = state.detailData
    val context = LocalContext.current

    LaunchedEffect(animeSlug) {
        if (detail == null || detail.slug != animeSlug) {
            viewModel.loadDetail(animeSlug)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NetflixColors.Black)
    ) {
        when {
            state.isDetailLoading && detail == null -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = NetflixColors.Red)
                }
            }
            state.detailError != null && detail == null -> {
                Column(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = state.detailError ?: "Gagal memuat detail.",
                        fontFamily = SFProFontFamily,
                        color = NetflixColors.TextSecondary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(NetflixColors.Red)
                            .iosSpringClickable { viewModel.loadDetail(animeSlug) }
                            .padding(horizontal = 24.dp, vertical = 12.dp)
                    ) {
                        Text(
                            text = "Muat Ulang",
                            fontFamily = SFProFontFamily,
                            fontWeight = FontWeight.Bold,
                            color = NetflixColors.TextPrimary
                        )
                    }
                }
            }
            detail != null -> {
                val detailImageLoader = remember(context) { NetworkClient.imageLoader(context) }
                val heroRequest = remember(context, detail.bestBackdrop) {
                    ImageRequest.Builder(context)
                        .data(detail.bestBackdrop)
                        .size(900, 1200)
                        .crossfade(160)
                        .build()
                }
                val episodes = detail.episodes.orEmpty()
                val firstEpisode = episodes.lastOrNull() ?: episodes.firstOrNull()
                val inMyList = viewModel.isInMyList(animeSlug)
                var expandSynopsis by remember { mutableStateOf(false) }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 36.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    item(key = "detail_hero") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(420.dp)
                        ) {
                            AsyncImage(
                                imageLoader = detailImageLoader,
                                model = heroRequest,
                                contentDescription = detail.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            0.0f to Color(0x99000000),
                                            0.35f to Color(0x22000000),
                                            0.78f to Color(0xDD000000),
                                            1.0f to NetflixColors.Black
                                        )
                                    )
                            )

                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    NetflixMonogramBadge(modifier = Modifier.size(18.dp))
                                    Text(
                                        text = (detail.type ?: "SERIES").uppercase(),
                                        fontFamily = SFProFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                        letterSpacing = 1.5.sp,
                                        color = NetflixColors.TextSecondary
                                    )
                                }

                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = detail.title ?: "Serial Anime",
                                    fontFamily = SFProFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 24.sp,
                                    lineHeight = 29.sp,
                                    color = NetflixColors.TextPrimary
                                )

                                detail.alternativeTitle?.takeIf { it.isNotBlank() }?.let { alt ->
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = alt,
                                        fontFamily = SFProFontFamily,
                                        fontSize = 12.sp,
                                        color = NetflixColors.TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Spacer(modifier = Modifier.height(10.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    detail.rating?.takeIf { it.isNotBlank() }?.let { r ->
                                        Text(
                                            text = "Skor $r",
                                            fontFamily = SFProFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            color = NetflixColors.MatchGreen
                                        )
                                    }
                                    detail.released?.takeIf { it.isNotBlank() }?.let { rel ->
                                        Text(
                                            text = rel,
                                            fontFamily = SFProFontFamily,
                                            fontSize = 13.sp,
                                            color = NetflixColors.TextSecondary
                                        )
                                    }
                                    detail.status?.takeIf { it.isNotBlank() }?.let { st ->
                                        Box(
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(NetflixColors.SurfaceElevated)
                                                .border(0.5.dp, NetflixColors.HairlineBorder, CircleShape)
                                                .padding(horizontal = 10.dp, vertical = 3.dp)
                                        ) {
                                            Text(
                                                text = st,
                                                fontFamily = SFProFontFamily,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 11.sp,
                                                color = NetflixColors.TextPrimary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item(key = "detail_actions") {
                        Column(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (firstEpisode != null) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(if (NetflixColors.isDarkTheme) Color.White else Color(0xFF111113))
                                        .iosSpringClickable(pressedScale = 0.96f) {
                                            viewModel.playEpisode(
                                                episode = firstEpisode,
                                                animeSlug = animeSlug,
                                                animeTitle = detail.title.orEmpty()
                                            )
                                        }
                                ) {
                                    val playFg = if (NetflixColors.isDarkTheme) Color.Black else Color.White
                                    Icon(
                                        imageVector = Icons.Rounded.PlayArrow,
                                        contentDescription = null,
                                        tint = playFg,
                                        modifier = Modifier.size(24.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Putar ${firstEpisode.displayTitle}",
                                        fontFamily = SFProFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        color = playFg
                                    )
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(46.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(NetflixColors.SurfaceElevated)
                                    .border(0.5.dp, NetflixColors.HairlineBorder, RoundedCornerShape(14.dp))
                                    .iosSpringClickable(pressedScale = 0.96f) {
                                        viewModel.toggleMyList(
                                            AnimeCardItem(
                                                title = detail.title,
                                                slug = animeSlug,
                                                poster = detail.bestBackdrop,
                                                rating = detail.rating,
                                                type = detail.type
                                            )
                                        )
                                    }
                            ) {
                                Icon(
                                    imageVector = if (inMyList) Icons.Rounded.Check else Icons.Rounded.Add,
                                    contentDescription = null,
                                    tint = NetflixColors.TextPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (inMyList) "Tersimpan di Daftar Saya" else "Tambahkan ke Daftar Saya",
                                    fontFamily = SFProFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                    color = NetflixColors.TextPrimary
                                )
                            }
                        }
                    }

                    detail.synopsis?.takeIf { it.isNotBlank() }?.let { syn ->
                        item(key = "detail_synopsis") {
                            Column(
                                modifier = Modifier
                                    .padding(horizontal = 16.dp)
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(NetflixColors.Surface)
                                    .border(0.5.dp, NetflixColors.HairlineBorder, RoundedCornerShape(16.dp))
                                    .iosSpringClickable(pressedScale = 0.98f) { expandSynopsis = !expandSynopsis }
                                    .padding(14.dp)
                            ) {
                                Text(
                                    text = syn,
                                    fontFamily = SFProFontFamily,
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp,
                                    color = NetflixColors.TextPrimary,
                                    maxLines = if (expandSynopsis) 20 else 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = if (expandSynopsis) "Sembunyikan" else "Selengkapnya",
                                    fontFamily = SFProFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                    color = NetflixColors.TextSecondary
                                )
                            }
                        }
                    }

                    item(key = "detail_taxonomies") {
                        Column(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val genres = detail.genres.orEmpty()
                            if (genres.isNotEmpty()) {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    itemsIndexed(genres, key = { idx, g -> "dg_${idx}_${g.resolvedSlug}" }) { _, g ->
                                        Box(
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(NetflixColors.SurfaceElevated)
                                                .border(0.5.dp, NetflixColors.HairlineBorder, CircleShape)
                                                .iosSpringClickable(pressedScale = 0.92f) {
                                                    viewModel.openCatalog("Genre: ${g.displayName}", "genre", g.resolvedSlug)
                                                }
                                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                        ) {
                                            Text(
                                                text = g.displayName,
                                                fontFamily = SFProFontFamily,
                                                fontSize = 12.sp,
                                                color = NetflixColors.TextPrimary
                                            )
                                        }
                                    }
                                }
                            }

                            val metaItems = listOfNotNull(
                                detail.studio?.takeIf { it.isNotBlank() }?.let { "Studio: $it" },
                                detail.season?.takeIf { it.isNotBlank() }?.let { "Musim: $it" },
                                detail.duration?.takeIf { it.isNotBlank() }?.let { "Durasi: $it" },
                                detail.totalEpisodes?.takeIf { it.isNotBlank() }?.let { "Total: $it Ep" }
                            )
                            if (metaItems.isNotEmpty()) {
                                Text(
                                    text = metaItems.joinToString("  •  "),
                                    fontFamily = SFProFontFamily,
                                    fontSize = 12.sp,
                                    color = NetflixColors.TextSecondary
                                )
                            }
                        }
                    }

                    item(key = "episodes_header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Daftar Episode (${episodes.size})",
                                fontFamily = SFProFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                color = NetflixColors.TextPrimary
                            )
                        }
                    }

                    itemsIndexed(episodes, key = { idx, ep -> "ep_${idx}_${ep.resolvedSlug}" }) { _, ep ->
                        NetflixEpisodeRowItem(
                            episode = ep,
                            backdropUrl = detail.bestBackdrop,
                            onClick = {
                                viewModel.playEpisode(
                                    episode = ep,
                                    animeSlug = animeSlug,
                                    animeTitle = detail.title.orEmpty()
                                )
                            },
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                    }

                    val related = detail.recommendations.orEmpty().ifEmpty { detail.related.orEmpty() }
                    if (related.isNotEmpty()) {
                        item(key = "detail_related") {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = "Serial Serupa",
                                    fontFamily = SFProFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 17.sp,
                                    color = NetflixColors.TextPrimary,
                                    modifier = Modifier.padding(horizontal = 16.dp)
                                )
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    itemsIndexed(related, key = { idx, r -> "rel_${idx}_${r.resolvedSlug}" }) { _, item ->
                                        NetflixPosterTile(
                                            anime = item,
                                            onClick = { viewModel.openDetail(item.resolvedSlug) },
                                            onQuickInfo = { viewModel.openTooltip(item.resolvedSlug) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Floating iOS Back Pill
        Box(
            modifier = Modifier
                .statusBarsPadding()
                .padding(14.dp)
                .size(40.dp)
                .clip(CircleShape)
                .background(Color(0x99000000))
                .border(0.6.dp, NetflixColors.HairlineBorder, CircleShape)
                .iosSpringClickable(pressedScale = 0.88f, onClick = onBack),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Kembali",
                tint = NetflixColors.TextPrimary,
                modifier = Modifier.size(19.dp)
            )
        }
    }
}

@Composable
private fun NetflixEpisodeRowItem(
    episode: AnimeEpisodeItem,
    backdropUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val imageLoader = remember(context) { NetworkClient.imageLoader(context) }
    val thumbnailRequest = remember(context, backdropUrl) {
        ImageRequest.Builder(context)
            .data(backdropUrl)
            .size(360, 220)
            .crossfade(100)
            .build()
    }
    val rowShape = RoundedCornerShape(16.dp)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(rowShape)
            .background(NetflixColors.Surface)
            .border(0.5.dp, NetflixColors.HairlineBorder, rowShape)
            .iosSpringClickable(pressedScale = 0.96f, onClick = onClick)
            .padding(10.dp)
    ) {
        Box(
            modifier = Modifier
                .width(118.dp)
                .height(68.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(NetflixColors.SurfaceElevated)
        ) {
            AsyncImage(
                imageLoader = imageLoader,
                model = thumbnailRequest,
                contentDescription = episode.displayTitle,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color(0xAA000000))
                    .border(1.2.dp, Color.White, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = "Putar",
                    tint = NetflixColors.TextPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = episode.displayTitle,
                fontFamily = SFProFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                color = NetflixColors.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            episode.date?.takeIf { it.isNotBlank() }?.let { d ->
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = d,
                    fontFamily = SFProFontFamily,
                    fontSize = 11.sp,
                    color = NetflixColors.TextSecondary
                )
            }
        }
    }
}

// ==================== NATIVE EXOPLAYER SCREEN (100% ZERO WEBVIEW) ====================

@Composable
fun AnimeNativePlayerScreen(
    episodeSlug: String,
    animeSlug: String,
    animeTitle: String,
    viewModel: AnimeViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    val epData = state.episodeStreamData
    val isInPip = JayraPipManager.isInSystemPip

    LaunchedEffect(episodeSlug) {
        if (epData == null || state.activeStreamUrl == null) {
            viewModel.loadEpisodePlayer(episodeSlug, animeSlug, animeTitle)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NetflixColors.Black)
            .then(if (isInPip) Modifier else Modifier.statusBarsPadding())
    ) {
        // Top Player Header Bar
        if (!isInPip) Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(NetflixColors.SurfaceElevated)
                    .border(0.5.dp, NetflixColors.HairlineBorder, CircleShape)
                    .iosSpringClickable(pressedScale = 0.88f, onClick = onBack),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Kembali",
                    tint = NetflixColors.TextPrimary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = epData?.animeTitle ?: animeTitle.ifBlank { "Pemutar Native" },
                    fontFamily = SFProFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = NetflixColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = epData?.title ?: episodeSlug,
                    fontFamily = SFProFontFamily,
                    fontSize = 12.sp,
                    color = NetflixColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Native ExoPlayer Viewport + Danmaku Ticker Overlay
        Box(
            modifier = (if (isInPip) Modifier.fillMaxSize() else Modifier.fillMaxWidth().aspectRatio(16f / 9f))
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            when {
                state.isPlayerLoading -> {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = NetflixColors.Red)
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Menyiapkan stream video native...",
                            fontFamily = SFProFontFamily,
                            fontSize = 12.sp,
                            color = NetflixColors.TextSecondary
                        )
                    }
                }
                state.activeStreamUrl != null -> {
                    val activeUrl = state.activeStreamUrl.orEmpty()
                    val activeServer = state.resolvedServers.firstOrNull { it.url == activeUrl }
                        ?: state.resolvedServers.firstOrNull()
                    val failedUrls = remember(episodeSlug) { mutableStateListOf<String>() }
                    val sourceName = activeServer?.let { srv ->
                        listOf(srv.name, srv.quality).filterNotNull().joinToString(" ").ifBlank { "Stream" }
                    } ?: "Stream"
                    JayraCustomExoPlayer(
                        videoUrl = activeUrl,
                        title = epData?.title ?: animeTitle,
                        streamHeaders = activeServer?.headers.orEmpty(),
                        sourceLabel = sourceName,
                        onStreamError = { record -> viewModel.reportStreamError(record) },
                        onEnterInAppPip = { pos ->
                            JayraPipManager.startInAppPip(activeUrl, epData?.title ?: animeTitle, pos)
                            onBack()
                        },
                        onAutoFallbackNext = {
                            if (activeUrl.isNotBlank() && !failedUrls.contains(activeUrl)) {
                                failedUrls.add(activeUrl)
                            }
                            val nextServer = state.resolvedServers.firstOrNull { srv ->
                                srv.url != activeUrl && !failedUrls.contains(srv.url)
                            }
                            if (nextServer != null) {
                                viewModel.selectStreamServer(nextServer.url)
                                true
                            } else {
                                false
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )

                    if (!JayraPipManager.isInSystemPip && state.danmakuEnabled && state.danmakuList.isNotEmpty()) {
                        LazyRow(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .fillMaxWidth()
                                .padding(8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            itemsIndexed(state.danmakuList.take(12), key = { idx, _ -> "dmk_$idx" }) { _, dmk ->
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(Color(0x88000000))
                                        .border(0.5.dp, NetflixColors.HairlineBorder, CircleShape)
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = dmk.resolvedText,
                                        fontFamily = SFProFontFamily,
                                        fontSize = 11.sp,
                                        color = NetflixColors.TextPrimary,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
                else -> {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = state.playerError ?: "Stream video tidak tersedia.",
                            fontFamily = SFProFontFamily,
                            fontSize = 13.sp,
                            color = NetflixColors.TextSecondary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(NetflixColors.Red)
                                .iosSpringClickable { viewModel.loadEpisodePlayer(episodeSlug, animeSlug, animeTitle) }
                                .padding(horizontal = 18.dp, vertical = 9.dp)
                        ) {
                            Text(
                                text = "Coba Lagi",
                                fontFamily = SFProFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = NetflixColors.TextPrimary
                            )
                        }
                    }
                }
            }
        }

        // Panel agregat: SEMUA error per sumber (selalu tampil jika ada kegagalan tercatat).
        if (!isInPip && !state.isPlayerLoading && state.streamErrors.isNotEmpty() && (state.playerError != null || state.activeStreamUrl.isNullOrBlank())) {
            var expanded by remember(episodeSlug) { mutableStateOf(true) }
            val clipboard = LocalContext.current.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val allText = state.streamErrors.joinToString("\n") { "[${it.sourceName}] ${it.exceptionText}" }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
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
                            .iosSpringClickable(pressedScale = 0.94f) { expanded = !expanded }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = if (expanded) "Tutup" else "Lihat",
                            color = NetflixColors.TextPrimary,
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
                            .iosSpringClickable(pressedScale = 0.94f) {
                                clipboard.setPrimaryClip(ClipData.newPlainText("stream_errors", allText))
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = "Salin Semua Error",
                            color = NetflixColors.TextPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // Controls, Servers, Prev/Next Episode, Reactions & Comments
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Prev / Next Episode Navigation Bar
            val prevEp = epData?.prevEpisode
            val nextEp = epData?.nextEpisode
            if (prevEp != null || nextEp != null) {
                item(key = "ep_prev_next") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (prevEp != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(NetflixColors.SurfaceElevated)
                                    .border(0.5.dp, NetflixColors.HairlineBorder, RoundedCornerShape(14.dp))
                                    .iosSpringClickable(pressedScale = 0.95f) {
                                        viewModel.loadEpisodePlayer(prevEp.trimEnd('/').substringAfterLast('/'), animeSlug, animeTitle)
                                    }
                            ) {
                                Icon(Icons.Rounded.SkipPrevious, contentDescription = null, tint = NetflixColors.TextPrimary)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Sebelumnya",
                                    fontFamily = SFProFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    color = NetflixColors.TextPrimary
                                )
                            }
                        }
                        if (nextEp != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color.White)
                                    .iosSpringClickable(pressedScale = 0.95f) {
                                        viewModel.loadEpisodePlayer(nextEp.trimEnd('/').substringAfterLast('/'), animeSlug, animeTitle)
                                    }
                            ) {
                                Text(
                                    text = "Berikutnya",
                                    fontFamily = SFProFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = Color.Black
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(Icons.Rounded.SkipNext, contentDescription = null, tint = Color.Black)
                            }
                        }
                    }
                }
            }

            // Direct Stream Server & Resolution Selector
            if (false && state.resolvedServers.isNotEmpty()) {
                item(key = "server_selector") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Kualitas & Server Native",
                            fontFamily = SFProFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = NetflixColors.TextPrimary
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            itemsIndexed(state.resolvedServers, key = { idx, s -> "srv_${idx}_${s.url}" }) { _, srv ->
                                val active = srv.url == state.activeStreamUrl
                                val bg by animateColorAsState(
                                    targetValue = if (active) NetflixColors.Red else NetflixColors.SurfaceElevated,
                                    animationSpec = spring(stiffness = Spring.StiffnessMedium),
                                    label = "srv_bg"
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(bg)
                                        .border(0.5.dp, NetflixColors.HairlineBorder, CircleShape)
                                        .iosSpringClickable(pressedScale = 0.92f) {
                                            viewModel.selectStreamServer(srv.url)
                                        }
                                        .padding(horizontal = 14.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = "${srv.name} • ${srv.quality}",
                                        fontFamily = SFProFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.sp,
                                        color = NetflixColors.TextPrimary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Reactions & Danmaku Bar
            item(key = "reactions_bar") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val liked = state.localReactionChoice == "like"
                    val disliked = state.localReactionChoice == "dislike"

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (liked) NetflixColors.Red else NetflixColors.SurfaceElevated)
                            .border(0.5.dp, NetflixColors.HairlineBorder, CircleShape)
                            .iosSpringClickable(pressedScale = 0.92f) { viewModel.reactToEpisode("like") }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = if (liked) Icons.Rounded.ThumbUp else Icons.Outlined.ThumbUp,
                            contentDescription = "Suka",
                            tint = NetflixColors.TextPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "${state.reactionsData.likes}",
                            fontFamily = SFProFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = NetflixColors.TextPrimary
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (disliked) NetflixColors.SurfaceHighlight else NetflixColors.SurfaceElevated)
                            .border(0.5.dp, NetflixColors.HairlineBorder, CircleShape)
                            .iosSpringClickable(pressedScale = 0.92f) { viewModel.reactToEpisode("dislike") }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = if (disliked) Icons.Rounded.ThumbDown else Icons.Outlined.ThumbDown,
                            contentDescription = "Tidak Suka",
                            tint = NetflixColors.TextPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "${state.reactionsData.dislikes}",
                            fontFamily = SFProFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = NetflixColors.TextPrimary
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (state.danmakuEnabled) NetflixColors.SurfaceHighlight else NetflixColors.SurfaceElevated)
                            .border(0.5.dp, NetflixColors.HairlineBorder, CircleShape)
                            .iosSpringClickable(pressedScale = 0.92f) { viewModel.toggleDanmaku() }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Subtitles,
                            contentDescription = "Danmaku",
                            tint = NetflixColors.TextPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (state.danmakuEnabled) "Danmaku Aktif" else "Danmaku Mati",
                            fontFamily = SFProFontFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.sp,
                            color = NetflixColors.TextPrimary
                        )
                    }
                }
            }

            // Episode Comments Section
            item(key = "comments_header") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Comment,
                        contentDescription = null,
                        tint = NetflixColors.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Komentar Penonton (${state.commentsList.size})",
                        fontFamily = SFProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = NetflixColors.TextPrimary
                    )
                }
            }

            item(key = "comment_input") {
                var commentDraft by remember(episodeSlug) { mutableStateOf("") }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(NetflixColors.Surface)
                        .border(0.6.dp, NetflixColors.HairlineBorder, RoundedCornerShape(22.dp))
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    androidx.compose.foundation.text.BasicTextField(
                        value = commentDraft,
                        onValueChange = { commentDraft = it },
                        singleLine = false,
                        maxLines = 3,
                        textStyle = androidx.compose.ui.text.TextStyle(
                            fontFamily = SFProFontFamily,
                            fontSize = 13.sp,
                            color = NetflixColors.TextPrimary
                        ),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(NetflixColors.Red),
                        modifier = Modifier.weight(1f).padding(vertical = 6.dp),
                        decorationBox = { inner ->
                            if (commentDraft.isEmpty()) {
                                Text(
                                    text = "Tulis komentar...",
                                    fontFamily = SFProFontFamily,
                                    fontSize = 13.sp,
                                    color = NetflixColors.TextMuted
                                )
                            }
                            inner()
                        }
                    )
                    val canSend = commentDraft.isNotBlank()
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(if (canSend) NetflixColors.Red else NetflixColors.SurfaceElevated)
                            .iosSpringClickable(enabled = canSend, pressedScale = 0.88f) {
                                viewModel.postEpisodeComment(episodeSlug, commentDraft)
                                commentDraft = ""
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "Kirim",
                            tint = if (canSend) Color.White else NetflixColors.TextMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            if (state.commentsList.isEmpty()) {
                item(key = "comments_empty") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(NetflixColors.Surface)
                            .border(0.5.dp, NetflixColors.HairlineBorder, RoundedCornerShape(16.dp))
                            .padding(16.dp)
                    ) {
                        Text(
                            text = "Belum ada komentar pada episode ini.",
                            fontFamily = SFProFontFamily,
                            fontSize = 13.sp,
                            color = NetflixColors.TextSecondary
                        )
                    }
                }
            } else {
                itemsIndexed(state.commentsList, key = { idx, _ -> "cmt_$idx" }) { _, cmt ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(NetflixColors.Surface)
                            .border(0.5.dp, NetflixColors.HairlineBorder, RoundedCornerShape(16.dp))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = cmt.resolvedAuthor,
                                fontFamily = SFProFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                color = NetflixColors.TextPrimary
                            )
                            cmt.createdAt?.takeIf { it.isNotBlank() }?.let { dt ->
                                Text(
                                    text = dt,
                                    fontFamily = SFProFontFamily,
                                    fontSize = 11.sp,
                                    color = NetflixColors.TextMuted
                                )
                            }
                        }
                        Text(
                            text = cmt.resolvedContent,
                            fontFamily = SFProFontFamily,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            color = NetflixColors.TextSecondary
                        )
                    }
                }
            }
        }
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun JayraCustomExoPlayer(
    videoUrl: String,
    title: String,
    onAutoFallbackNext: (() -> Boolean)? = null,
    modifier: Modifier = Modifier,
    initialPositionMs: Long = 0L,
    streamHeaders: Map<String, String> = emptyMap(),
    onEnterInAppPip: ((Long) -> Unit)? = null,
    sourceLabel: String = "Stream",
    onStreamError: (StreamErrorRecord) -> Unit = {}
) {
    val context = LocalContext.current
    val isInPip = JayraPipManager.isInSystemPip
    var isBuffering by remember(videoUrl) { mutableStateOf(true) }
    var isAutoSwitching by remember(videoUrl) { mutableStateOf(false) }
    var autoRetried by remember(videoUrl) { mutableStateOf(false) }
    var pendingAutoRetry by remember(videoUrl) { mutableStateOf(false) }
    var playerErrorMsg by remember(videoUrl) { mutableStateOf<String?>(null) }
    var playerErrorDetail by remember(videoUrl) { mutableStateOf<String?>(null) }
    var playbackSpeed by remember(videoUrl) { mutableStateOf(1.0f) }
    var speedMenuExpanded by remember { mutableStateOf(false) }
    var isZoomFill by remember { mutableStateOf(false) }
    var playerBounds by remember { mutableStateOf<AndroidRect?>(null) }
    var showControls by remember(videoUrl) { mutableStateOf(true) }
    var isPlayingNow by remember(videoUrl) { mutableStateOf(false) }
    var posMs by remember(videoUrl) { mutableStateOf(0L) }
    var durMs by remember(videoUrl) { mutableStateOf(0L) }
    val currentOnAutoFallback by rememberUpdatedState(onAutoFallbackNext)
    val currentOnStreamError by rememberUpdatedState(onStreamError)
    val currentSourceLabel by rememberUpdatedState(sourceLabel)

    // Laporan error LENGKAP ke listener + UI. Tidak ada detail yang dipotong.
    fun reportStreamError(code: String, cause: Throwable?) {
        val sb = StringBuilder()
        sb.append(code)
        val msg = cause?.localizedMessage ?: cause?.message
        if (!msg.isNullOrBlank()) sb.append(": ").append(msg)
        val root = cause?.cause
        if (root != null) {
            val rootMsg = root.localizedMessage ?: root.message
            if (!rootMsg.isNullOrBlank()) sb.append(" <- ").append(root.javaClass.simpleName).append(": ").append(rootMsg)
        }
        val full = sb.toString()
        // playerErrorMsg set only after all fallbacks exhaust
        currentOnStreamError(
            StreamErrorRecord(
                sourceName = currentSourceLabel,
                errorCode = code,
                exceptionText = full
            )
        )
    }

    val exoPlayer = remember(videoUrl, streamHeaders) {
        runCatching {
            val headers = mutableMapOf<String, String>()
            val lower = videoUrl.lowercase()
            when {
                lower.contains("vkuser.net") || lower.contains("okcdn.ru") || lower.contains("ok.ru") -> {
                    headers["Referer"] = "https://ok.ru/"
                }
                lower.contains("rumble.com") || lower.contains("rmbl.ws") || lower.contains("1a-1791") -> {
                    headers["Referer"] = "https://rumble.com/"
                }
                lower.contains("mecdn") -> {
                    headers["Referer"] = "https://vip69.mecdn.website/"
                }
                lower.contains("pixeldrain.com") -> {
                    headers["Referer"] = "https://pixeldrain.com/"
                }
            }
            streamHeaders.forEach { (k, v) ->
                if (k.isNotBlank() && v.isNotBlank()) headers[k] = v
            }

            val httpFactory = OkHttpDataSource.Factory(NetworkClient.videoOkHttpClient)
                .setUserAgent(NetworkClient.BROWSER_UA)
                .apply {
                    if (headers.isNotEmpty()) {
                        setDefaultRequestProperties(headers)
                    }
                }

            val loadControl = DefaultLoadControl.Builder()
                .setBufferDurationsMs(8_000, 24_000, 750, 1_500)
                .setTargetBufferBytes(16 * 1024 * 1024)
                .setPrioritizeTimeOverSizeThresholds(true)
                .build()

            ExoPlayer.Builder(context)
                .setLoadControl(loadControl)
                .setMediaSourceFactory(
                    DefaultMediaSourceFactory(
                        if (lower.startsWith("mega://")) {
                            androidx.media3.datasource.DataSource.Factory {
                                com.jayra.app.data.MegaDataSource(NetworkClient.videoOkHttpClient)
                            }
                        } else {
                            httpFactory
                        }
                    )
                )
                .build()
                .apply {
                    addListener(object : Player.Listener {
                        override fun onPlaybackStateChanged(playbackState: Int) {
                            isBuffering = playbackState == Player.STATE_BUFFERING || playbackState == Player.STATE_IDLE
                            if (playbackState == Player.STATE_READY) {
                                playerErrorMsg = null
                                playerErrorDetail = null
                                isAutoSwitching = false
                            }
                        }

                        override fun onIsPlayingChanged(isPlaying: Boolean) {
                            isPlayingNow = isPlaying
                            JayraPipManager.updateAutoPipParams(context, isPlaying, playerBounds)
                        }

                        override fun onPlayerError(error: PlaybackException) {
                            JayraPipManager.updateAutoPipParams(context, false, playerBounds)
                            // WAJIB: laporkan SETIAP kegagalan sumber secara lengkap (kode + exception asli).
                            reportStreamError(error.errorCodeName, error.cause ?: error)
                            val switched = currentOnAutoFallback?.invoke() == true
                            if (switched) {
                                isAutoSwitching = true
                                isBuffering = true
                                playerErrorMsg = null
                                playerErrorDetail = null
                            } else if (!autoRetried) {
                                autoRetried = true
                                isBuffering = true
                                playerErrorMsg = null
                                playerErrorDetail = null
                                pendingAutoRetry = true
                            } else {
                                isAutoSwitching = false
                                isBuffering = false
                                playerErrorMsg = "$sourceLabel gagal (${error.errorCodeName}). Lihat detail."
                                playerErrorDetail = (error.cause ?: error).localizedMessage
                            }
                        }
                    })
                    val mediaBuilder = MediaItem.Builder().setUri(videoUrl)
                    val lowerUrl = videoUrl.lowercase()
                    if (lowerUrl.contains(".m3u8") || lowerUrl.contains("master.txt") || lowerUrl.contains("ondemandhls")) {
                        mediaBuilder.setMimeType(androidx.media3.common.MimeTypes.APPLICATION_M3U8)
                    } else if (lowerUrl.contains(".mpd")) {
                        mediaBuilder.setMimeType(androidx.media3.common.MimeTypes.APPLICATION_MPD)
                    }
                    setMediaItem(mediaBuilder.build())
                    if (initialPositionMs > 0L) {
                        seekTo(initialPositionMs)
                    }
                    prepare()
                    playWhenReady = true
                }
        }.getOrNull()
    }

    LaunchedEffect(videoUrl, exoPlayer) {
        if (exoPlayer == null) {
            isBuffering = true
            val switched = currentOnAutoFallback?.invoke() == true
            if (switched) {
                isAutoSwitching = true
            } else {
                isBuffering = false
                reportStreamError("PLAYER_INIT_FAILED", null)
                playerErrorMsg = "$sourceLabel gagal (PLAYER_INIT_FAILED). Lihat detail."
                playerErrorDetail = "Player tidak dapat dibuat untuk URL: $videoUrl"
            }
        }
    }

    LaunchedEffect(pendingAutoRetry, exoPlayer) {
        if (pendingAutoRetry && exoPlayer != null) {
            pendingAutoRetry = false
            delay(550L)
            runCatching {
                exoPlayer.prepare()
                exoPlayer.playWhenReady = true
            }.onFailure {
                isBuffering = false
                reportStreamError("RETRY_FAILED", it)
                playerErrorMsg = "$sourceLabel gagal (RETRY_FAILED). Lihat detail."
                playerErrorDetail = (it.localizedMessage ?: it.message) ?: "Retry prepare() gagal."
            }
        }
    }

    LaunchedEffect(exoPlayer, showControls, isPlayingNow) {
        while (exoPlayer != null) {
            posMs = runCatching { exoPlayer.currentPosition.coerceAtLeast(0L) }.getOrDefault(0L)
            durMs = runCatching { exoPlayer.duration.coerceAtLeast(0L) }.getOrDefault(0L)
            delay(500L)
        }
    }

    LaunchedEffect(showControls, isPlayingNow, speedMenuExpanded) {
        if (showControls && isPlayingNow && !speedMenuExpanded) {
            delay(3_500L)
            showControls = false
        }
    }

    LaunchedEffect(isInPip) {
        if (isInPip) {
            speedMenuExpanded = false
        }
    }

    DisposableEffect(exoPlayer) {
        onDispose {
            JayraPipManager.updateAutoPipParams(context, false, null)
            runCatching { exoPlayer?.release() }
        }
    }

    Box(
        modifier = modifier
            .background(Color.Black)
            .clickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null
            ) {
                if (!isInPip) showControls = !showControls
            }
            .onGloballyPositioned { coords ->
                if (!coords.isAttached) return@onGloballyPositioned
                runCatching {
                    val b = coords.boundsInWindow()
                    if (b.width > 0f && b.height > 0f) {
                        val rect = AndroidRect(
                            b.left.toInt(),
                            b.top.toInt(),
                            b.right.toInt(),
                            b.bottom.toInt()
                        )
                        playerBounds = rect
                        JayraPipManager.videoBoundsRect = rect
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        if (exoPlayer != null) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        player = exoPlayer
                        useController = false
                        keepScreenOn = true
                        setKeepContentOnPlayerReset(true)
                        setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                        contentDescription = title
                    }
                },
                update = { view ->
                    if (view.player !== exoPlayer) {
                        view.player = exoPlayer
                    }
                    view.useController = false
                    view.resizeMode = if (isZoomFill) androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM else androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
                },
                modifier = Modifier.fillMaxSize()
            )
        }


        AnimatedVisibility(
            visible = !isInPip && showControls && exoPlayer != null && playerErrorMsg == null && !isBuffering,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(220)),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color(0x66000000),
                            0.35f to Color(0x22000000),
                            0.7f to Color(0x22000000),
                            1.0f to Color(0xAA000000)
                        )
                    )
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0x99000000))
                        .border(0.6.dp, Color(0x44FFFFFF), RoundedCornerShape(12.dp))
                        .iosSpringClickable { isZoomFill = !isZoomFill }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = if (isZoomFill) "Fill" else "Fit",
                        fontFamily = SFProFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        color = Color.White
                    )
                }
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalArrangement = Arrangement.spacedBy(26.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(Color(0x88000000))
                            .border(0.6.dp, Color(0x44FFFFFF), CircleShape)
                            .iosSpringClickable(pressedScale = 0.88f) {
                                exoPlayer?.let { p -> p.seekTo((p.currentPosition - 10_000L).coerceAtLeast(0L)) }
                            }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Replay10,
                            contentDescription = "Mundur 10 detik",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(58.dp)
                            .clip(CircleShape)
                            .background(Color(0xB8000000))
                            .border(0.8.dp, Color(0x66FFFFFF), CircleShape)
                            .iosSpringClickable(pressedScale = 0.88f) {
                                exoPlayer?.let { p ->
                                    if (p.isPlaying) p.pause() else p.play()
                                }
                            }
                    ) {
                        Icon(
                            imageVector = if (isPlayingNow) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlayingNow) "Jeda" else "Putar",
                            tint = Color.White,
                            modifier = Modifier.size(30.dp)
                        )
                    }

                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(Color(0x88000000))
                            .border(0.6.dp, Color(0x44FFFFFF), CircleShape)
                            .iosSpringClickable(pressedScale = 0.88f) {
                                exoPlayer?.let { p ->
                                    val maxPos = p.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
                                    p.seekTo((p.currentPosition + 10_000L).coerceAtMost(maxPos))
                                }
                            }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Forward10,
                            contentDescription = "Maju 10 detik",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                if (durMs > 0L) {
                    fun fmtTime(ms: Long): String {
                        val totalSec = (ms / 1000L).coerceAtLeast(0L)
                        val m = totalSec / 60L
                        val sec = totalSec % 60L
                        return String.format("%02d:%02d", m, sec)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = fmtTime(posMs),
                            fontFamily = SFProFontFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.White
                        )
                        Slider(
                            value = (posMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f),
                            onValueChange = { frac ->
                                val target = (frac * durMs).toLong()
                                posMs = target
                                exoPlayer?.seekTo(target)
                            },
                            colors = SliderDefaults.colors(
                                thumbColor = Color.White,
                                activeTrackColor = Color(0xFFE50914),
                                inactiveTrackColor = Color(0x44FFFFFF)
                            ),
                            modifier = Modifier.weight(1f).height(24.dp)
                        )
                        Text(
                            text = fmtTime(durMs),
                            fontFamily = SFProFontFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                    }
                }
            }
        }

        if (!isInPip && exoPlayer != null && playerErrorMsg == null && showControls) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
            ) {
                Box {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .height(34.dp)
                            .clip(RoundedCornerShape(17.dp))
                            .background(Color(0x99000000))
                            .border(0.5.dp, Color(0x44FFFFFF), RoundedCornerShape(17.dp))
                            .iosSpringClickable(pressedScale = 0.92f) {
                                speedMenuExpanded = true
                            }
                            .padding(horizontal = 10.dp)
                    ) {
                        Text(
                            text = "${playbackSpeed}x",
                            fontFamily = SFProFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = Color.White
                        )
                    }
                    DropdownMenu(
                        expanded = speedMenuExpanded,
                        onDismissRequest = { speedMenuExpanded = false }
                    ) {
                        listOf(0.5f, 1.0f, 1.5f, 2.0f).forEach { speed ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "${speed}x",
                                        fontFamily = SFProFontFamily,
                                        fontWeight = if (playbackSpeed == speed) FontWeight.Bold else FontWeight.Normal,
                                        color = if (playbackSpeed == speed) Color(0xFFE50914) else Color.Unspecified
                                    )
                                },
                                onClick = {
                                    playbackSpeed = speed
                                    speedMenuExpanded = false
                                    runCatching { exoPlayer.setPlaybackSpeed(speed) }
                                }
                            )
                        }
                    }
                }

                if (onEnterInAppPip != null) {
                    IconButton(
                        onClick = {
                            speedMenuExpanded = false
                            val pos = runCatching { exoPlayer.currentPosition }.getOrDefault(0L)
                            onEnterInAppPip(pos)
                        },
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color(0x99000000))
                            .border(0.5.dp, Color(0x44FFFFFF), CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Mini Player Dalam Aplikasi",
                            tint = Color.White,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }

                IconButton(
                    onClick = {
                        speedMenuExpanded = false
                        val started = JayraPipManager.enterSystemPip(context, playerBounds)
                        if (!started) {
                            val pos = runCatching { exoPlayer.currentPosition }.getOrDefault(0L)
                            JayraPipManager.startInAppPip(videoUrl, title, pos)
                            onEnterInAppPip?.invoke(pos)
                        }
                    },
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color(0x99000000))
                        .border(0.5.dp, Color(0x44FFFFFF), CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PictureInPicture,
                        contentDescription = "Mode Picture-in-Picture",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = !isInPip && (isBuffering || isAutoSwitching) && playerErrorMsg == null,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180))
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(
                    color = Color(0xFFE50914),
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(36.dp)
                )
                if (isAutoSwitching) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Beralih server...",
                        fontFamily = SFProFontFamily,
                        fontSize = 11.sp,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                }
            }
        }

        if (!isInPip) {
            playerErrorMsg?.let { msg ->
                var showDetail by remember(videoUrl) { mutableStateOf(false) }
                val clipboard = LocalContext.current.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .padding(horizontal = 24.dp)
                        .background(Color(0xDD141416), RoundedCornerShape(14.dp))
                        .border(0.5.dp, Color(0x33FFFFFF), RoundedCornerShape(14.dp))
                        .padding(16.dp)
                ) {
                    Text(
                        text = msg,
                        color = Color.White,
                        fontSize = 13.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                    if (playerErrorDetail != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color(0x33FFFFFF))
                                .iosSpringClickable(pressedScale = 0.94f) { showDetail = !showDetail }
                                .padding(horizontal = 14.dp, vertical = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (showDetail) "Sembunyikan Detail Error" else "Lihat Detail Error",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    if (showDetail && playerErrorDetail != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = playerErrorDetail ?: "",
                            color = Color(0xFFFFB4AB),
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0x99000000))
                                .padding(10.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color(0x33FFFFFF))
                                .iosSpringClickable(pressedScale = 0.94f) {
                                    clipboard.setPrimaryClip(ClipData.newPlainText("stream_error", playerErrorDetail))
                                }
                                .padding(horizontal = 14.dp, vertical = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Salin Detail Error",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFFE50914))
                            .iosSpringClickable(pressedScale = 0.94f) {
                                if (exoPlayer != null) {
                                    playerErrorMsg = null
                                    isBuffering = true
                                    runCatching {
                                        exoPlayer.prepare()
                                        exoPlayer.playWhenReady = true
                                    }
                                } else {
                                    onAutoFallbackNext?.invoke()
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Muat Ulang Stream",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

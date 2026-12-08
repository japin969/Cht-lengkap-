package com.jayra.app.ui.komik

import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.PlayArrow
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.jayra.app.data.KomikItem
import com.jayra.app.data.NetworkClient
import com.jayra.app.ui.component.IosDynamicIsland
import com.jayra.app.ui.theme.SFProFontFamily

private val DetailWebtoonGreen = Color(0xFF00DC64)

@Composable
fun KomikDetailScreen(
    slug: String,
    viewModel: KomikViewModel = viewModel(),
    onChapterClick: (String) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val isDark = isSystemInDarkTheme()

    val bg = if (isDark) Color(0xFF0A0A0C) else Color(0xFFF6F7F9)
    val surface = if (isDark) Color(0xFF141418) else Color(0xFFFFFFFF)
    val elevated = if (isDark) Color(0xFF1E1E24) else Color(0xFFEBEDF0)
    val label = if (isDark) Color(0xFFF5F5F7) else Color(0xFF111114)
    val subLabel = if (isDark) Color(0xFFA1A1AA) else Color(0xFF6B7280)
    val border = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.07f)

    LaunchedEffect(slug) {
        viewModel.loadDetail(slug)
    }

    val detail = state.detail
    val isFav = remember(state.favorites, slug) { viewModel.isFavorite(slug) }

    Box(modifier = Modifier.fillMaxSize().background(bg)) {
        when {
            state.isDetailLoading -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = DetailWebtoonGreen)
                }
            }
            !state.detailError.isNullOrBlank() && detail == null -> {
                Column(modifier = Modifier.fillMaxSize().statusBarsPadding().padding(top = 64.dp)) {
                    WebtoonRawErrorCard(
                        title = "Error Detail Komik",
                        rawError = state.detailError.orEmpty(),
                        isDark = isDark,
                        onRetry = { viewModel.loadDetail(slug) }
                    )
                }
            }
            detail != null -> {
                val ctx = LocalContext.current
                val coverReq = remember(detail.cover) {
                    ImageRequest.Builder(ctx)
                        .data(detail.cover)
                        .size(720, 960)
                        .crossfade(160)
                        .addHeader("Referer", "https://komiku.org/")
                        .addHeader("User-Agent", NetworkClient.BROWSER_UA)
                        .build()
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 80.dp)
                ) {
                    item(key = "detail_hero") {
                        Box(modifier = Modifier.fillMaxWidth().height(320.dp)) {
                            AsyncImage(
                                model = coverReq,
                                contentDescription = detail.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(Color.Black.copy(alpha = 0.45f), Color.Transparent, bg)
                                        )
                                    )
                            )
                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(horizontal = 16.dp, vertical = 14.dp)
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (detail.type.isNotBlank()) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(DetailWebtoonGreen)
                                                .padding(horizontal = 8.dp, vertical = 3.dp)
                                        ) {
                                            Text(detail.type.uppercase(), fontSize = 10.sp, fontWeight = FontWeight.Black, color = Color.Black)
                                        }
                                    }
                                    if (detail.status.isNotBlank()) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(Color.Black.copy(alpha = 0.65f))
                                                .padding(horizontal = 8.dp, vertical = 3.dp)
                                        ) {
                                            Text(detail.status, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                                        }
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = detail.title,
                                    fontFamily = SFProFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 22.sp,
                                    color = label,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (detail.author.isNotBlank()) {
                                    Text(detail.author, fontFamily = SFProFontFamily, fontSize = 12.sp, color = subLabel)
                                }
                            }
                        }
                    }

                    // WEBTOON CTA Bar
                    item(key = "detail_actions") {
                        val firstCh = detail.chapters.lastOrNull() ?: detail.chapters.firstOrNull()
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (firstCh != null) DetailWebtoonGreen else elevated)
                                    .clickable(enabled = firstCh != null) {
                                        firstCh?.let { onChapterClick(it.resolvedSlug) }
                                    }
                            ) {
                                Icon(Icons.Rounded.PlayArrow, null, tint = Color.Black, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = if (firstCh != null) "Baca Sekarang" else "Belum Ada Chapter",
                                    fontFamily = SFProFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = if (firstCh != null) Color.Black else subLabel
                                )
                            }
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .height(46.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(surface)
                                    .border(0.6.dp, border, RoundedCornerShape(14.dp))
                                    .clickable {
                                        viewModel.toggleFavorite(
                                            KomikItem(
                                                title = detail.title,
                                                slug = detail.slug,
                                                cover = detail.cover,
                                                type = detail.type
                                            )
                                        )
                                    }
                                    .padding(horizontal = 14.dp)
                            ) {
                                Icon(
                                    imageVector = if (isFav) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                    contentDescription = "Favorit",
                                    tint = if (isFav) DetailWebtoonGreen else label,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    // Genres & Synopsis
                    if (detail.genres.isNotEmpty() || detail.synopsis.isNotBlank()) {
                        item(key = "detail_info") {
                            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                                if (detail.genres.isNotEmpty()) {
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        items(detail.genres) { g ->
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(elevated)
                                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                                            ) {
                                                Text(g, fontFamily = SFProFontFamily, fontSize = 11.sp, color = subLabel)
                                            }
                                        }
                                    }
                                    Spacer(Modifier.height(10.dp))
                                }
                                if (detail.synopsis.isNotBlank()) {
                                    Text(
                                        text = detail.synopsis,
                                        fontFamily = SFProFontFamily,
                                        fontSize = 13.sp,
                                        lineHeight = 18.sp,
                                        color = subLabel
                                    )
                                }
                            }
                        }
                    }

                    // Chapter List Header
                    item(key = "detail_ch_hdr") {
                        Text(
                            text = "Daftar Episode / Chapter (${detail.chapters.size})",
                            fontFamily = SFProFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = label,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                        )
                    }

                    items(detail.chapters, key = { "ch_${it.resolvedSlug.ifBlank { it.title }}" }) { ch ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(surface)
                                .border(0.5.dp, border, RoundedCornerShape(14.dp))
                                .clickable { onChapterClick(ch.resolvedSlug) }
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(ch.title, fontFamily = SFProFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, color = label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (ch.date.isNotBlank()) {
                                    Text(ch.date, fontFamily = SFProFontFamily, fontSize = 11.sp, color = subLabel)
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(DetailWebtoonGreen.copy(alpha = 0.16f))
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text("Baca", fontFamily = SFProFontFamily, fontWeight = FontWeight.Bold, fontSize = 11.sp, color = DetailWebtoonGreen)
                            }
                        }
                    }
                }
            }
        }

        // Back pill
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(start = 12.dp, top = 6.dp)
                .size(36.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.55f))
                .clickable { backDispatcher?.onBackPressed() }
        ) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, tint = Color.White, modifier = Modifier.size(18.dp))
        }

        // iPhone Dynamic Island
        IosDynamicIsland(
            providerName = "WEBTOON",
            statusLabel = "Detail",
            accentColor = DetailWebtoonGreen,
            onSearch = { backDispatcher?.onBackPressed() },
            onExplore = { backDispatcher?.onBackPressed() },
            onScheduleOrHot = { viewModel.loadDetail(slug) },
            scheduleOrHotLabel = "Refresh",
            onMyList = {
                detail?.let {
                    viewModel.toggleFavorite(KomikItem(title = it.title, slug = it.slug, cover = it.cover, type = it.type))
                }
            },
            onExit = { backDispatcher?.onBackPressed() },
            modifier = Modifier.align(Alignment.TopCenter)
        )
    }
}

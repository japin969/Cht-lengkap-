package com.jayra.app.ui.komik

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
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
import com.jayra.app.ui.theme.SFProFontFamily

private val WebtoonGreen = Color(0xFF00DC64)
private val WebtoonGreenDark = Color(0xFF00B853)

private fun Modifier.webtoonSpringClick(onClick: () -> Unit): Modifier = composed {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.95f else 1f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
        label = "wt_scale"
    )
    this.graphicsLayer { scaleX = scale; scaleY = scale }
        .clickable(interactionSource = src, indication = null, onClick = onClick)
}

@Composable
private fun WebtoonCover(
    url: String,
    title: String,
    isHero: Boolean = false,
    modifier: Modifier = Modifier
) {
    val ctx = LocalContext.current
    val req = remember(url, isHero) {
        ImageRequest.Builder(ctx)
            .data(url)
            .size(if (isHero) 900 else 360, if (isHero) 540 else 480)
            .crossfade(140)
            .addHeader("Referer", "https://komiku.org/")
            .addHeader("User-Agent", NetworkClient.BROWSER_UA)
            .build()
    }
    AsyncImage(
        model = req,
        contentDescription = title,
        contentScale = ContentScale.Crop,
        modifier = modifier
    )
}

@Composable
fun KomikHomeScreen(
    viewModel: KomikViewModel = viewModel(),
    onKomikClick: (String) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val sysDark = isSystemInDarkTheme()
    var darkOverride by remember { mutableStateOf<Boolean?>(null) }
    val isDark = darkOverride ?: sysDark

    val bg = if (isDark) Color(0xFF0A0A0C) else Color(0xFFF6F7F9)
    val surface = if (isDark) Color(0xFF141418) else Color(0xFFFFFFFF)
    val elevated = if (isDark) Color(0xFF1E1E24) else Color(0xFFEBEDF0)
    val label = if (isDark) Color(0xFFF5F5F7) else Color(0xFF111114)
    val subLabel = if (isDark) Color(0xFFA1A1AA) else Color(0xFF6B7280)
    val border = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.07f)

    var showAdvSearch by remember { mutableStateOf(false) }
    var advType by remember { mutableStateOf("semua") }
    var advGenre by remember { mutableStateOf("") }
    var showStatsSheet by remember { mutableStateOf(false) }

    val heroList = remember(state.trending, state.homepagePopular, state.populer) {
        (state.trending.ifEmpty { state.homepagePopular }.ifEmpty { state.populer }).take(6)
    }

    val feedModes = remember {
        listOf(
            "terbaru" to "Terbaru",
            "berwarna" to "Berwarna",
            "pustaka" to "Pustaka",
            "unlimited" to "Unlimited",
            "realtime" to "Realtime",
            "scroll" to "Scroll",
            "infinite" to "Infinite",
            "browse" to "Browse"
        )
    }
    val typeFilters = remember {
        listOf("semua" to "Semua", "manhwa" to "Manhwa", "manga" to "Manga", "manhua" to "Manhua", "berwarna" to "Full Color")
    }

    Box(modifier = Modifier.fillMaxSize().background(bg)) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().statusBarsPadding(),
            contentPadding = PaddingValues(bottom = 110.dp)
        ) {
            // Sticky WEBTOON iOS Header
            item(key = "wt_header") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(surface)
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(WebtoonGreen)
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = "WEBTOON",
                                    fontFamily = SFProFontFamily,
                                    fontWeight = FontWeight.Black,
                                    fontSize = 13.sp,
                                    color = Color.Black,
                                    letterSpacing = 0.6.sp
                                )
                            }
                            Text(
                                text = "Komik",
                                fontFamily = SFProFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 20.sp,
                                color = label
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            // Random (/comic/random)
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(elevated)
                                    .webtoonSpringClick { viewModel.openRandomComic(onKomikClick) }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Icon(Icons.Rounded.Shuffle, null, tint = WebtoonGreenDark, modifier = Modifier.size(14.dp))
                                    Text("Acak", fontFamily = SFProFontFamily, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = label)
                                }
                            }
                            // API Stats (/comic/health, stats, fullstats, analytics, comparison, docs)
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(elevated)
                                    .webtoonSpringClick {
                                        showStatsSheet = !showStatsSheet
                                        if (showStatsSheet && state.systemReport == null) {
                                            viewModel.loadSystemDiagnostics()
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text("API", fontFamily = SFProFontFamily, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = label)
                            }
                            // Dark / Light toggle
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(elevated)
                                    .webtoonSpringClick { darkOverride = !isDark }
                            ) {
                                Icon(
                                    imageVector = if (isDark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                                    contentDescription = "Tema",
                                    tint = label,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // iOS Search Pill + Advanced Search button
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(elevated)
                                .padding(horizontal = 12.dp)
                        ) {
                            Icon(Icons.Rounded.Search, null, tint = subLabel, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(modifier = Modifier.weight(1f)) {
                                if (state.searchQuery.isEmpty()) {
                                    Text("Cari komik, manhwa, manga...", color = subLabel, fontFamily = SFProFontFamily, fontSize = 13.sp)
                                }
                                BasicTextField(
                                    value = state.searchQuery,
                                    onValueChange = { viewModel.onSearchQueryChange(it) },
                                    singleLine = true,
                                    textStyle = TextStyle(color = label, fontFamily = SFProFontFamily, fontSize = 13.sp),
                                    cursorBrush = SolidColor(WebtoonGreen),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            if (state.searchQuery.isNotEmpty()) {
                                Icon(
                                    Icons.Rounded.Close,
                                    null,
                                    tint = subLabel,
                                    modifier = Modifier.size(16.dp).webtoonSpringClick { viewModel.onSearchQueryChange("") }
                                )
                            }
                        }
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (showAdvSearch) WebtoonGreen else elevated)
                                .webtoonSpringClick { showAdvSearch = !showAdvSearch }
                        ) {
                            Icon(
                                Icons.Rounded.Tune,
                                null,
                                tint = if (showAdvSearch) Color.Black else label,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    AnimatedVisibility(visible = showAdvSearch) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(elevated)
                                .padding(12.dp)
                        ) {
                            Text("Pencarian Lanjutan (/comic/advanced-search)", fontFamily = SFProFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = label)
                            Spacer(Modifier.height(6.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(typeFilters, key = { it.first }) { (tKey, tLabel) ->
                                    val sel = advType == tKey
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .background(if (sel) WebtoonGreen else surface)
                                            .webtoonSpringClick { advType = tKey }
                                            .padding(horizontal = 10.dp, vertical = 5.dp)
                                    ) {
                                        Text(tLabel, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = if (sel) Color.Black else label)
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(WebtoonGreen)
                                    .webtoonSpringClick {
                                        viewModel.runAdvancedSearch(state.searchQuery, advType, advGenre.ifBlank { null })
                                    }
                                    .padding(vertical = 8.dp)
                            ) {
                                Text("Terapkan Filter", fontFamily = SFProFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Color.Black)
                            }
                        }
                    }
                }
            }

            // Open & Clear Error Box for Komik (Raw Endpoint + HTTP + Exception)
            if (!state.error.isNullOrBlank()) {
                item(key = "wt_error") {
                    WebtoonRawErrorCard(
                        title = "Error Komik API",
                        rawError = state.error.orEmpty(),
                        isDark = isDark,
                        onRetry = { viewModel.loadHome() }
                    )
                }
            }

            // Search Results mode
            if (state.searchQuery.isNotBlank() || state.searchResults.isNotEmpty()) {
                item(key = "wt_search_hdr") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = if (state.isSearching) "Mencari..." else "Hasil Pencarian (${state.searchResults.size})",
                            fontFamily = SFProFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = label
                        )
                    }
                }
                val rows = state.searchResults.chunked(3)
                itemsIndexed(rows, key = { idx, _ -> "sr_$idx" }) { _, rowItems ->
                    WebtoonGridRow(rowItems, surface, label, subLabel, border, onKomikClick)
                }
            } else {
                // Hero Banner Carousel (WEBTOON style)
                if (heroList.isNotEmpty()) {
                    item(key = "wt_hero") {
                        val pagerState = rememberPagerState(pageCount = { heroList.size })
                        Column(modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
                            HorizontalPager(
                                state = pagerState,
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                pageSpacing = 12.dp,
                                modifier = Modifier.fillMaxWidth().height(206.dp)
                            ) { idx ->
                                val item = heroList[idx]
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(elevated)
                                        .webtoonSpringClick {
                                            if (item.resolvedSlug.isNotBlank()) onKomikClick(item.resolvedSlug)
                                        }
                                ) {
                                    WebtoonCover(item.resolvedCover, item.cleanTitle, isHero = true, modifier = Modifier.fillMaxSize())
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(
                                                Brush.verticalGradient(
                                                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.25f), Color.Black.copy(alpha = 0.88f))
                                                )
                                            )
                                    )
                                    Column(
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .padding(14.dp)
                                    ) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(WebtoonGreen)
                                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    text = item.type.ifBlank { "TRENDING" }.uppercase(),
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.Black,
                                                    color = Color.Black
                                                )
                                            }
                                            if (item.latestChapter.isNotBlank()) {
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(6.dp))
                                                        .background(Color.White.copy(alpha = 0.2f))
                                                        .padding(horizontal = 7.dp, vertical = 2.dp)
                                                ) {
                                                    Text(item.latestChapter, fontSize = 9.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                                                }
                                            }
                                        }
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            text = item.cleanTitle,
                                            fontFamily = SFProFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 17.sp,
                                            color = Color.White,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                repeat(heroList.size) { i ->
                                    val active = pagerState.currentPage == i
                                    Box(
                                        modifier = Modifier
                                            .padding(horizontal = 3.dp)
                                            .height(5.dp)
                                            .width(if (active) 16.dp else 5.dp)
                                            .clip(CircleShape)
                                            .background(if (active) WebtoonGreen else subLabel.copy(alpha = 0.35f))
                                    )
                                }
                            }
                        }
                    }
                }

                // Favorites Rail (Local + /comic/favorites)
                val favDisplay = remember(state.favorites, state.remoteFavoriteSamples) {
                    state.favorites.ifEmpty { state.remoteFavoriteSamples }
                }
                if (favDisplay.isNotEmpty()) {
                    item(key = "wt_fav_rail") {
                        WebtoonHorizontalRail(
                            title = if (state.favorites.isNotEmpty()) "Favorit Saya" else "Pilihan Editor",
                            items = favDisplay,
                            surface = surface,
                            label = label,
                            subLabel = subLabel,
                            border = border,
                            onKomikClick = onKomikClick
                        )
                    }
                }

                // Trending / Populer / Recommendations Rails
                if (state.populer.isNotEmpty()) {
                    item(key = "wt_pop_rail") {
                        WebtoonHorizontalRail("Populer di WEBTOON", state.populer, surface, label, subLabel, border, onKomikClick)
                    }
                }
                if (state.recommendations.isNotEmpty()) {
                    item(key = "wt_rec_rail") {
                        WebtoonHorizontalRail("Rekomendasi Untukmu", state.recommendations, surface, label, subLabel, border, onKomikClick)
                    }
                }

                // Type & Genre Filter Chips (/comic/type/:type, /comic/genres, /comic/genre/:genre)
                item(key = "wt_filters") {
                    Column(modifier = Modifier.fillMaxWidth().padding(top = 14.dp)) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(typeFilters, key = { "t_${it.first}" }) { (tKey, tLabel) ->
                                val sel = state.selectedType == tKey && state.selectedGenre == null
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(if (sel) WebtoonGreen else surface)
                                        .border(0.6.dp, if (sel) WebtoonGreen else border, RoundedCornerShape(50))
                                        .webtoonSpringClick { viewModel.selectType(tKey) }
                                        .padding(horizontal = 14.dp, vertical = 7.dp)
                                ) {
                                    Text(
                                        text = tLabel,
                                        fontFamily = SFProFontFamily,
                                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                        fontSize = 12.sp,
                                        color = if (sel) Color.Black else label
                                    )
                                }
                            }
                        }
                        if (state.genres.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                items(state.genres, key = { "g_${it.value}" }) { g ->
                                    val sel = state.selectedGenre?.value == g.value
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (sel) WebtoonGreen.copy(alpha = 0.2f) else elevated)
                                            .border(0.6.dp, if (sel) WebtoonGreen else Color.Transparent, RoundedCornerShape(10.dp))
                                            .webtoonSpringClick { viewModel.selectGenre(if (sel) null else g) }
                                            .padding(horizontal = 10.dp, vertical = 5.dp)
                                    ) {
                                        Text(
                                            text = g.name,
                                            fontFamily = SFProFontFamily,
                                            fontSize = 11.sp,
                                            fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                                            color = if (sel) WebtoonGreenDark else subLabel
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Feed Mode Tabs (Terbaru, Berwarna, Pustaka, Unlimited, Realtime, Scroll, Infinite, Browse)
                item(key = "wt_feed_modes") {
                    Column(modifier = Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 6.dp)) {
                        Text(
                            text = state.selectedGenre?.let { "Genre: ${it.name}" } ?: "Jelajah Katalog",
                            fontFamily = SFProFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            color = label,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                        Spacer(Modifier.height(8.dp))
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(feedModes, key = { "m_${it.first}" }) { (mKey, mLabel) ->
                                val sel = state.activeFeedMode == mKey && state.selectedGenre == null
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (sel) label else surface)
                                        .border(0.6.dp, border, RoundedCornerShape(12.dp))
                                        .webtoonSpringClick { viewModel.selectFeedMode(mKey, 1) }
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = mLabel,
                                        fontFamily = SFProFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 11.5.sp,
                                        color = if (sel) bg else label
                                    )
                                }
                            }
                        }
                    }
                }

                if (state.isLoading || state.isFeedLoading) {
                    item(key = "wt_loading") {
                        Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = WebtoonGreen, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
                        }
                    }
                } else {
                    val gridRows = state.feedItems.chunked(3)
                    itemsIndexed(gridRows, key = { idx, _ -> "grid_$idx" }) { _, rowItems ->
                        WebtoonGridRow(rowItems, surface, label, subLabel, border, onKomikClick)
                    }
                    if (state.feedItems.isNotEmpty()) {
                        item(key = "wt_load_more") {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(surface)
                                    .border(0.6.dp, border, RoundedCornerShape(14.dp))
                                    .webtoonSpringClick {
                                        viewModel.selectFeedMode(state.activeFeedMode, state.activePage + 1)
                                    }
                                    .padding(vertical = 12.dp)
                            ) {
                                Text(
                                    text = "Muat Halaman ${state.activePage + 1}",
                                    fontFamily = SFProFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    color = WebtoonGreenDark
                                )
                            }
                        }
                    }
                }
            }
        }

        // System API Diagnostics Overlay (/comic/health, stats, fullstats, analytics, comparison, docs)
        if (showStatsSheet) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .clickable { showStatsSheet = false },
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth(0.92f)
                        .fillMaxHeight(0.75f)
                        .clip(RoundedCornerShape(22.dp))
                        .background(surface)
                        .border(0.6.dp, border, RoundedCornerShape(22.dp))
                        .clickable(enabled = false) {}
                        .padding(16.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Status & Statistik API Komik", fontFamily = SFProFontFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = label)
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(elevated)
                                .webtoonSpringClick { showStatsSheet = false }
                                .padding(6.dp)
                        ) {
                            Icon(Icons.Rounded.Close, null, tint = label, modifier = Modifier.size(16.dp))
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    if (state.isStatsLoading) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = WebtoonGreen)
                        }
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!state.statsError.isNullOrBlank()) {
                                item {
                                    WebtoonRawErrorCard("Error Diagnostik", state.statsError.orEmpty(), isDark) {
                                        viewModel.loadSystemDiagnostics()
                                    }
                                }
                            }
                            val rep = state.systemReport
                            val blocks = listOf(
                                "GET /comic/health" to rep?.health.orEmpty(),
                                "GET /comic/stats" to rep?.stats.orEmpty(),
                                "GET /comic/fullstats" to rep?.fullStats.orEmpty(),
                                "GET /comic/analytics" to rep?.analytics.orEmpty(),
                                "GET /comic/comparison" to rep?.comparison.orEmpty(),
                                "GET /comic/docs" to rep?.docs.orEmpty()
                            )
                            items(blocks) { (ep, jsonTxt) ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(elevated)
                                        .padding(10.dp)
                                ) {
                                    Text(ep, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 11.sp, color = WebtoonGreenDark)
                                    Spacer(Modifier.height(4.dp))
                                    Text(jsonTxt.ifBlank { "(kosong)" }, fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = subLabel)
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
private fun WebtoonHorizontalRail(
    title: String,
    items: List<KomikItem>,
    surface: Color,
    label: Color,
    subLabel: Color,
    border: Color,
    onKomikClick: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
        Text(
            text = title,
            fontFamily = SFProFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 17.sp,
            color = label,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        Spacer(Modifier.height(10.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(items, key = { "rail_${title}_${it.resolvedSlug.ifBlank { it.cleanTitle }}" }) { item ->
                Column(
                    modifier = Modifier
                        .width(118.dp)
                        .webtoonSpringClick {
                            if (item.resolvedSlug.isNotBlank()) onKomikClick(item.resolvedSlug)
                        }
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(0.72f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(surface)
                            .border(0.5.dp, border, RoundedCornerShape(12.dp))
                    ) {
                        WebtoonCover(item.resolvedCover, item.cleanTitle, modifier = Modifier.fillMaxSize())
                        if (item.type.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(6.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(Color.Black.copy(alpha = 0.72f))
                                    .padding(horizontal = 5.dp, vertical = 2.dp)
                            ) {
                                Text(item.type.uppercase(), fontSize = 8.sp, fontWeight = FontWeight.Bold, color = WebtoonGreen)
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = item.cleanTitle,
                        fontFamily = SFProFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = label,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = 15.sp
                    )
                    if (item.latestChapter.isNotBlank()) {
                        Text(
                            text = item.latestChapter,
                            fontFamily = SFProFontFamily,
                            fontSize = 10.5.sp,
                            color = subLabel,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WebtoonGridRow(
    rowItems: List<KomikItem>,
    surface: Color,
    label: Color,
    subLabel: Color,
    border: Color,
    onKomikClick: (String) -> Unit
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        rowItems.forEach { item ->
            Column(
                modifier = Modifier
                    .weight(1f)
                    .webtoonSpringClick {
                        if (item.resolvedSlug.isNotBlank()) onKomikClick(item.resolvedSlug)
                    }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(0.72f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(surface)
                        .border(0.5.dp, border, RoundedCornerShape(12.dp))
                ) {
                    WebtoonCover(item.resolvedCover, item.cleanTitle, modifier = Modifier.fillMaxSize())
                }
                Spacer(Modifier.height(5.dp))
                Text(
                    text = item.cleanTitle,
                    fontFamily = SFProFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.5.sp,
                    color = label,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 14.sp
                )
                if (item.latestChapter.isNotBlank()) {
                    Text(
                        text = item.latestChapter,
                        fontFamily = SFProFontFamily,
                        fontSize = 10.sp,
                        color = subLabel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        repeat(3 - rowItems.size) {
            Spacer(modifier = Modifier.weight(1f))
        }
    }
}

@Composable
internal fun WebtoonRawErrorCard(
    title: String,
    rawError: String,
    isDark: Boolean,
    onRetry: () -> Unit
) {
    val ctx = LocalContext.current
    var copied by remember(rawError) { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (isDark) Color(0xFF231315) else Color(0xFFFFF1F2))
            .border(0.8.dp, Color(0xFFEF4444).copy(alpha = 0.5f), RoundedCornerShape(16.dp))
            .padding(14.dp)
    ) {
        Text(title, fontFamily = SFProFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color(0xFFEF4444))
        Spacer(Modifier.height(6.dp))
        Text(
            text = rawError,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.5.sp,
            color = if (isDark) Color(0xFFFCA5A5) else Color(0xFF991B1B)
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(WebtoonGreen)
                    .webtoonSpringClick(onClick = onRetry)
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text("Muat Ulang", fontFamily = SFProFontFamily, fontWeight = FontWeight.Bold, fontSize = 11.5.sp, color = Color.Black)
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.Black.copy(alpha = 0.12f))
                    .webtoonSpringClick {
                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("komik_error", rawError))
                        copied = true
                    }
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(if (copied) "Tersalin" else "Salin Error", fontFamily = SFProFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 11.5.sp, color = if (isDark) Color.White else Color.Black)
            }
        }
    }
}

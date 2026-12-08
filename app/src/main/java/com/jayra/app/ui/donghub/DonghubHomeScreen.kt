package com.jayra.app.ui.donghub

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.jayra.app.data.DonghubItem
import com.jayra.app.data.NetworkClient
import com.jayra.app.ui.anime.JayraCustomExoPlayer
import com.jayra.app.ui.component.IosDynamicIslandDetail
import com.jayra.app.ui.component.IosDynamicIslandPlayer
import com.jayra.app.ui.theme.SFProFontFamily
import com.jayra.app.util.JayraPipManager

private val DonghubAccent = Color(0xFFFF4D6D)

private sealed interface DonghubRoute {
    data object Main : DonghubRoute
    data class Detail(val slug: String) : DonghubRoute
    data class Player(val episodeSlug: String, val parentSlug: String) : DonghubRoute
}

private enum class DonghubTab(val label: String) {
    HOME("Beranda"),
    CATALOG("Katalog"),
    SCHEDULE("Jadwal")
}

private fun Modifier.dhSpringClick(onClick: () -> Unit): Modifier = composed {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.95f else 1f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
        label = "dh_scale"
    )
    this.graphicsLayer { scaleX = scale; scaleY = scale }
        .clickable(interactionSource = src, indication = null, onClick = onClick)
}

@Composable
private fun DonghubPoster(url: String, title: String, isHero: Boolean = false, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val req = remember(url, isHero) {
        ImageRequest.Builder(ctx)
            .data(url)
            .size(if (isHero) 900 else 380, if (isHero) 540 else 520)
            .crossfade(140)
            .addHeader("User-Agent", NetworkClient.BROWSER_UA)
            .build()
    }
    AsyncImage(model = req, contentDescription = title, contentScale = ContentScale.Crop, modifier = modifier)
}

@Composable
fun DonghubHomeScreen(
    onDonghubClick: (String) -> Unit = {},
    vm: DonghubViewModel = viewModel()
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    var isDark by rememberSaveable { mutableStateOf(true) }
    var stack by remember { mutableStateOf<List<DonghubRoute>>(listOf(DonghubRoute.Main)) }
    var activeTab by rememberSaveable { mutableStateOf(DonghubTab.HOME) }
    val route = stack.lastOrNull() ?: DonghubRoute.Main

    val bg = if (isDark) Color(0xFF0A0A0D) else Color(0xFFF5F6F8)
    val surface = if (isDark) Color(0xFF141419) else Color(0xFFFFFFFF)
    val elevated = if (isDark) Color(0xFF1F1F27) else Color(0xFFE9EBEF)
    val label = if (isDark) Color(0xFFF5F5F7) else Color(0xFF111114)
    val subLabel = if (isDark) Color(0xFFA1A1AA) else Color(0xFF6B7280)
    val border = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.07f)

    fun push(r: DonghubRoute) {
        when (r) {
            is DonghubRoute.Detail -> vm.loadDetail(r.slug)
            is DonghubRoute.Player -> {
                vm.markWatched(r.parentSlug)
                vm.loadEpisode(r.episodeSlug)
            }
            DonghubRoute.Main -> Unit
        }
        stack = stack + r
    }

    fun pop() {
        if (stack.size > 1) stack = stack.dropLast(1)
        else if (activeTab != DonghubTab.HOME) activeTab = DonghubTab.HOME
        else onDonghubClick("exit")
    }

    LaunchedEffect(activeTab) {
        if (activeTab == DonghubTab.SCHEDULE) vm.ensureScheduleLoaded()
    }

    BackHandler(enabled = stack.size > 1 || activeTab != DonghubTab.HOME) { pop() }

    Box(modifier = Modifier.fillMaxSize().background(bg)) {
        AnimatedContent(
            targetState = route,
            transitionSpec = { fadeIn(tween(180, easing = FastOutSlowInEasing)) togetherWith fadeOut(tween(140)) },
            label = "donghub_route"
        ) { cur ->
            when (cur) {
                DonghubRoute.Main -> Box(modifier = Modifier.fillMaxSize()) {
                    when (activeTab) {
                        DonghubTab.HOME -> DonghubMainTab(
                            state = state,
                            isDark = isDark,
                            onToggleTheme = { isDark = !isDark },
                            surface = surface,
                            elevated = elevated,
                            label = label,
                            subLabel = subLabel,
                            border = border,
                            onOpenSearch = { activeTab = DonghubTab.CATALOG },
                            onOpenItem = { push(DonghubRoute.Detail(it.resolvedSlug)) },
                            onRetry = { vm.loadHome() }
                        )
                        DonghubTab.CATALOG -> DonghubCatalogTab(
                            state = state,
                            vm = vm,
                            isDark = isDark,
                            bg = bg,
                            surface = surface,
                            elevated = elevated,
                            label = label,
                            subLabel = subLabel,
                            border = border,
                            onOpenItem = { push(DonghubRoute.Detail(it.resolvedSlug)) }
                        )
                        DonghubTab.SCHEDULE -> DonghubScheduleTab(
                            state = state,
                            isDark = isDark,
                            surface = surface,
                            label = label,
                            subLabel = subLabel,
                            border = border,
                            onOpenItem = { push(DonghubRoute.Detail(it.resolvedSlug)) },
                            onRetry = { vm.ensureScheduleLoaded() }
                        )
                    }

                    // Bottom iOS Pill Nav
                    Row(
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(horizontal = 24.dp, vertical = 14.dp)
                            .fillMaxWidth()
                            .height(58.dp)
                            .clip(RoundedCornerShape(29.dp))
                            .background(surface.copy(alpha = 0.96f))
                            .border(0.6.dp, border, RoundedCornerShape(29.dp))
                    ) {
                        DonghubTab.entries.forEach { t ->
                            val sel = t == activeTab
                            val icon = when (t) {
                                DonghubTab.HOME -> Icons.Rounded.Home
                                DonghubTab.CATALOG -> Icons.Rounded.Explore
                                DonghubTab.SCHEDULE -> Icons.Rounded.DateRange
                            }
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.dhSpringClick { activeTab = t }.padding(horizontal = 14.dp, vertical = 6.dp)
                            ) {
                                Icon(icon, null, tint = if (sel) DonghubAccent else subLabel, modifier = Modifier.size(21.dp))
                                Text(t.label, fontFamily = SFProFontFamily, fontSize = 10.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium, color = if (sel) DonghubAccent else subLabel)
                            }
                        }
                    }
                }

                is DonghubRoute.Detail -> DonghubDetailScreen(
                    slug = cur.slug,
                    state = state,
                    isDark = isDark,
                    bg = bg,
                    surface = surface,
                    elevated = elevated,
                    label = label,
                    subLabel = subLabel,
                    border = border,
                    onBack = ::pop,
                    onRetry = { vm.loadDetail(cur.slug) },
                    onGenreClick = { gSlug ->
                        pop()
                        activeTab = DonghubTab.CATALOG
                        vm.loadByGenre(gSlug)
                    },
                    onPlayEpisode = { epSlug -> push(DonghubRoute.Player(epSlug, cur.slug)) }
                )

                is DonghubRoute.Player -> DonghubPlayerScreen(
                    episodeSlug = cur.episodeSlug,
                    state = state,
                    vm = vm,
                    isDark = isDark,
                    bg = bg,
                    surface = surface,
                    label = label,
                    subLabel = subLabel,
                    border = border,
                    onBack = ::pop,
                    onSwitchEpisode = { epSlug -> vm.loadEpisode(epSlug) }
                )
            }
        }
    }
}

@Composable
private fun DonghubMainTab(
    state: DonghubUiState,
    isDark: Boolean,
    onToggleTheme: () -> Unit,
    surface: Color,
    elevated: Color,
    label: Color,
    subLabel: Color,
    border: Color,
    onOpenSearch: () -> Unit,
    onOpenItem: (DonghubItem) -> Unit,
    onRetry: () -> Unit
) {
    LazyColumn(modifier = Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = 100.dp)) {
        item(key = "dh_hdr") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(DonghubAccent))
                    Text("Donghub", fontFamily = SFProFontFamily, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = label)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(34.dp).clip(CircleShape).background(elevated).dhSpringClick(onClick = onOpenSearch)
                    ) { Icon(Icons.Rounded.Search, null, tint = label, modifier = Modifier.size(18.dp)) }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(34.dp).clip(CircleShape).background(elevated).dhSpringClick(onClick = onToggleTheme)
                    ) { Icon(if (isDark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode, null, tint = label, modifier = Modifier.size(17.dp)) }
                }
            }
        }

        if (!state.homeError.isNullOrBlank()) {
            item(key = "dh_err") { DonghubRawErrorCard("Error Donghub Home", state.homeError, isDark, onRetry) }
        }

        if (state.isLoading) {
            item(key = "dh_load") {
                Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = DonghubAccent)
                }
            }
        } else {
            if (state.slider.isNotEmpty()) {
                item(key = "dh_slider") {
                    val pager = rememberPagerState(pageCount = { state.slider.size })
                    HorizontalPager(
                        state = pager,
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        pageSpacing = 12.dp,
                        modifier = Modifier.fillMaxWidth().height(200.dp)
                    ) { idx ->
                        val item = state.slider[idx]
                        Box(
                            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(18.dp)).background(elevated).dhSpringClick { onOpenItem(item) }
                        ) {
                            DonghubPoster(item.poster, item.cleanTitle, isHero = true, modifier = Modifier.fillMaxSize())
                            Box(modifier = Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f)))))
                            Text(
                                text = item.cleanTitle,
                                fontFamily = SFProFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = Color.White,
                                maxLines = 2,
                                modifier = Modifier.align(Alignment.BottomStart).padding(14.dp)
                            )
                        }
                    }
                }
            }

            if (state.popular.isNotEmpty()) {
                item(key = "dh_pop") { DonghubHorizontalRail("Populer", state.popular, surface, label, subLabel, border, onOpenItem) }
            }
            if (state.latest.isNotEmpty()) {
                item(key = "dh_lat") { DonghubHorizontalRail("Terbaru", state.latest, surface, label, subLabel, border, onOpenItem) }
            }
        }
    }
}

@Composable
private fun DonghubCatalogTab(
    state: DonghubUiState,
    vm: DonghubViewModel,
    isDark: Boolean,
    bg: Color,
    surface: Color,
    elevated: Color,
    label: Color,
    subLabel: Color,
    border: Color,
    onOpenItem: (DonghubItem) -> Unit
) {
    val modes = remember { listOf("latest" to "Terbaru", "popular" to "Populer", "movie" to "Movie", "list" to "Semua List") }
    LazyColumn(modifier = Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = 100.dp)) {
        item(key = "dh_cat_hdr") {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().height(42.dp).clip(RoundedCornerShape(14.dp)).background(elevated).padding(horizontal = 12.dp)
                ) {
                    Icon(Icons.Rounded.Search, null, tint = subLabel, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (state.searchQuery.isEmpty()) Text("Cari Donghub...", color = subLabel, fontFamily = SFProFontFamily, fontSize = 13.sp)
                        BasicTextField(
                            value = state.searchQuery,
                            onValueChange = { vm.onSearchQueryChange(it) },
                            singleLine = true,
                            textStyle = TextStyle(color = label, fontFamily = SFProFontFamily, fontSize = 13.sp),
                            cursorBrush = SolidColor(DonghubAccent),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (state.searchQuery.isNotEmpty()) {
                        Icon(Icons.Rounded.Close, null, tint = subLabel, modifier = Modifier.size(16.dp).dhSpringClick { vm.onSearchQueryChange("") })
                    }
                }
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(modes, key = { it.first }) { (k, t) ->
                        val sel = state.activeCatalogMode == k && state.activeGenreSlug.isBlank()
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (sel) DonghubAccent else surface)
                                .border(0.6.dp, border, RoundedCornerShape(50))
                                .dhSpringClick { vm.selectCatalogMode(k) }
                                .padding(horizontal = 14.dp, vertical = 7.dp)
                        ) {
                            Text(t, fontFamily = SFProFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = if (sel) Color.White else label)
                        }
                    }
                }
            }
        }
        if (!state.catalogError.isNullOrBlank()) {
            item(key = "dh_cat_err") { DonghubRawErrorCard("Error Katalog Donghub", state.catalogError, isDark) { vm.selectCatalogMode(state.activeCatalogMode) } }
        }
        if (state.isCatalogLoading) {
            item(key = "dh_cat_load") {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = DonghubAccent) }
            }
        } else {
            val rows = state.catalogItems.chunked(3)
            itemsIndexed(rows, key = { idx, _ -> "dh_grid_$idx" }) { _, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                    row.forEach { item ->
                        Column(modifier = Modifier.weight(1f).dhSpringClick { onOpenItem(item) }) {
                            Box(modifier = Modifier.fillMaxWidth().aspectRatio(0.72f).clip(RoundedCornerShape(12.dp)).background(surface).border(0.5.dp, border, RoundedCornerShape(12.dp))) {
                                DonghubPoster(item.poster, item.cleanTitle, modifier = Modifier.fillMaxSize())
                            }
                            Spacer(Modifier.height(5.dp))
                            Text(item.cleanTitle, fontFamily = SFProFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 11.5.sp, color = label, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun DonghubScheduleTab(
    state: DonghubUiState,
    isDark: Boolean,
    surface: Color,
    label: Color,
    subLabel: Color,
    border: Color,
    onOpenItem: (DonghubItem) -> Unit,
    onRetry: () -> Unit
) {
    LazyColumn(modifier = Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = 100.dp)) {
        item(key = "dh_sch_hdr") {
            Text("Jadwal Rilis Donghub", fontFamily = SFProFontFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = label, modifier = Modifier.padding(16.dp))
        }
        if (!state.catalogError.isNullOrBlank()) {
            item(key = "dh_sch_err") { DonghubRawErrorCard("Error Jadwal Donghub", state.catalogError, isDark, onRetry) }
        }
        if (state.isScheduleLoading) {
            item { Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = DonghubAccent) } }
        } else {
            state.scheduleMap.forEach { (day, items) ->
                item(key = "day_$day") {
                    DonghubHorizontalRail(day, items, surface, label, subLabel, border, onOpenItem)
                }
            }
        }
    }
}

@Composable
private fun DonghubDetailScreen(
    slug: String,
    state: DonghubUiState,
    isDark: Boolean,
    bg: Color,
    surface: Color,
    elevated: Color,
    label: Color,
    subLabel: Color,
    border: Color,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onGenreClick: (String) -> Unit,
    onPlayEpisode: (String) -> Unit
) {
    val det = state.detail
    val watched = slug in state.watchedSlugs
    Box(modifier = Modifier.fillMaxSize().background(bg)) {
        when {
            state.isDetailLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = DonghubAccent) }
            !state.detailError.isNullOrBlank() && det == null -> Column(Modifier.fillMaxSize().statusBarsPadding().padding(top = 64.dp)) {
                DonghubRawErrorCard("Error Detail Donghub", state.detailError, isDark, onRetry)
            }
            det != null -> {
                LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp)) {
                    item(key = "det_hero") {
                        Box(modifier = Modifier.fillMaxWidth().height(300.dp)) {
                            DonghubPoster(det.poster, det.title, isHero = true, modifier = Modifier.fillMaxSize())
                            Box(modifier = Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.45f), Color.Transparent, bg))))
                            Column(modifier = Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                                Text(det.title, fontFamily = SFProFontFamily, fontWeight = FontWeight.Bold, fontSize = 21.sp, color = label, maxLines = 2)
                                if (det.status.isNotBlank() || det.duration.isNotBlank()) {
                                    Text("${det.status} • ${det.duration}".trim(' ', '•'), fontFamily = SFProFontFamily, fontSize = 12.sp, color = subLabel)
                                }
                            }
                        }
                    }
                    if (det.genres.isNotEmpty()) {
                        item(key = "det_genres") {
                            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(det.genres, key = { it.slug }) { g ->
                                    Box(
                                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(elevated).dhSpringClick { onGenreClick(g.slug) }.padding(horizontal = 10.dp, vertical = 5.dp)
                                    ) { Text(g.name, fontFamily = SFProFontFamily, fontSize = 11.sp, color = label) }
                                }
                            }
                        }
                    }
                    if (det.synopsis.isNotBlank()) {
                        item(key = "det_syn") {
                            Text(det.synopsis, fontFamily = SFProFontFamily, fontSize = 13.sp, lineHeight = 18.sp, color = subLabel, modifier = Modifier.padding(16.dp))
                        }
                    }
                    items(det.episodes, key = { it.slug }) { ep ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(14.dp)).background(surface).border(0.5.dp, border, RoundedCornerShape(14.dp)).dhSpringClick { onPlayEpisode(ep.slug) }.padding(14.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(ep.title, fontFamily = SFProFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (ep.date.isNotBlank()) Text(ep.date, fontFamily = SFProFontFamily, fontSize = 11.sp, color = subLabel)
                            }
                            Icon(Icons.Rounded.PlayArrow, null, tint = DonghubAccent, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(12.dp).size(36.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).dhSpringClick(onClick = onBack)
        ) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, tint = Color.White, modifier = Modifier.size(18.dp)) }

        IosDynamicIslandDetail(
            providerName = "Donghub",
            title = det?.title ?: "Donghub",
            hasWatchedOrRead = watched,
            isComic = false,
            totalCountText = "${det?.episodes?.size ?: 0} Eps${det?.duration?.takeIf { it.isNotBlank() }?.let { " • $it" }.orEmpty()}",
            accentColor = DonghubAccent,
            modifier = Modifier.align(Alignment.TopCenter)
        )
    }
}

@Composable
private fun DonghubPlayerScreen(
    episodeSlug: String,
    state: DonghubUiState,
    vm: DonghubViewModel,
    isDark: Boolean,
    bg: Color,
    surface: Color,
    label: Color,
    subLabel: Color,
    border: Color,
    onBack: () -> Unit,
    onSwitchEpisode: (String) -> Unit
) {
    val active = state.activeStream
    val ep = state.episodeData
    Column(modifier = Modifier.fillMaxSize().background(bg).statusBarsPadding()) {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black)) {
            when {
                state.isPlayerLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = DonghubAccent) }
                active != null -> JayraCustomExoPlayer(
                    videoUrl = active.url,
                    title = ep?.title ?: episodeSlug,
                    streamHeaders = active.headers,
                    sourceLabel = "${active.name} ${active.quality}".trim(),
                    onStreamError = { vm.reportStreamError(it) },
                    onAutoFallbackNext = { vm.autoFallbackNext() },
                    modifier = Modifier.fillMaxSize()
                )
                else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Menunggu stream...", color = Color.White, fontFamily = SFProFontFamily, fontSize = 13.sp)
                }
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.align(Alignment.TopStart).padding(10.dp).size(36.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).dhSpringClick(onClick = onBack)
            ) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, tint = Color.White, modifier = Modifier.size(18.dp)) }

            IosDynamicIslandPlayer(
                providerName = "Donghub",
                episodeLabel = ep?.title ?: episodeSlug,
                accentColor = DonghubAccent,
                hasPrev = !ep?.prevSlug.isNullOrBlank(),
                hasNext = !ep?.nextSlug.isNullOrBlank(),
                onPrev = { ep?.prevSlug?.let(onSwitchEpisode) },
                onNext = { ep?.nextSlug?.let(onSwitchEpisode) },
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }

        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Text(ep?.title ?: episodeSlug, fontFamily = SFProFontFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = label)
            }
            if (!state.playerError.isNullOrBlank() || state.streamErrors.isNotEmpty()) {
                item {
                    val rawErr = buildString {
                        if (!state.playerError.isNullOrBlank()) appendLine(state.playerError)
                        state.streamErrors.forEach { appendLine("[${it.sourceName}] (${it.errorCode}): ${it.exceptionText}") }
                    }.trim()
                    DonghubRawErrorCard("Error Player Donghub", rawErr, isDark) { vm.loadEpisode(episodeSlug) }
                }
            }
            if (state.resolvedStreams.isNotEmpty()) {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(state.resolvedStreams) { idx, srv ->
                            val sel = idx == state.activeStreamIndex
                            Box(
                                modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(if (sel) DonghubAccent else surface).border(0.6.dp, border, RoundedCornerShape(12.dp)).dhSpringClick { vm.selectStreamIndex(idx) }.padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Text("${srv.name} ${srv.quality}".trim(), fontFamily = SFProFontFamily, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (sel) Color.White else label)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DonghubHorizontalRail(
    title: String,
    items: List<DonghubItem>,
    surface: Color,
    label: Color,
    subLabel: Color,
    border: Color,
    onOpenItem: (DonghubItem) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
        Text(title, fontFamily = SFProFontFamily, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = label, modifier = Modifier.padding(horizontal = 16.dp))
        Spacer(Modifier.height(10.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(items, key = { "dh_${title}_${it.resolvedSlug.ifBlank { it.cleanTitle }}" }) { item ->
                Column(modifier = Modifier.width(118.dp).dhSpringClick { onOpenItem(item) }) {
                    Box(modifier = Modifier.fillMaxWidth().aspectRatio(0.72f).clip(RoundedCornerShape(12.dp)).background(surface).border(0.5.dp, border, RoundedCornerShape(12.dp))) {
                        DonghubPoster(item.poster, item.cleanTitle, modifier = Modifier.fillMaxSize())
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(item.cleanTitle, fontFamily = SFProFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = label, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (item.episode.isNotBlank()) Text(item.episode, fontFamily = SFProFontFamily, fontSize = 10.5.sp, color = subLabel, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun DonghubRawErrorCard(title: String, rawError: String, isDark: Boolean, onRetry: () -> Unit) {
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
        Text(rawError, fontFamily = FontFamily.Monospace, fontSize = 10.5.sp, color = if (isDark) Color(0xFFFCA5A5) else Color(0xFF991B1B))
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(DonghubAccent).dhSpringClick(onClick = onRetry).padding(horizontal = 12.dp, vertical = 6.dp)
            ) { Text("Muat Ulang", fontFamily = SFProFontFamily, fontWeight = FontWeight.Bold, fontSize = 11.5.sp, color = Color.White) }
            Box(
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = 0.12f)).dhSpringClick {
                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("donghub_error", rawError))
                    copied = true
                }.padding(horizontal = 12.dp, vertical = 6.dp)
            ) { Text(if (copied) "Tersalin" else "Salin Error", fontFamily = SFProFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 11.5.sp, color = Color.White) }
        }
    }
}

package com.jayra.app.ui.donghua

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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.jayra.app.data.DonghuaItem
import com.jayra.app.data.NetworkClient
import com.jayra.app.ui.anime.JayraCustomExoPlayer
import com.jayra.app.ui.theme.SFProFontFamily
import com.jayra.app.util.JayraPipManager

object ShudderColors {
    var isDark by mutableStateOf(true)
    val Bg: Color get() = if (isDark) Color(0xFF09090B) else Color(0xFFF5F5F7)
    val Surface: Color get() = if (isDark) Color(0xFF131418) else Color(0xFFFFFFFF)
    val Elevated: Color get() = if (isDark) Color(0xFF1C1E24) else Color(0xFFE5E7EB)
    val Glass: Color get() = if (isDark) Color(0xEC111216) else Color(0xF5FFFFFF)
    val Crimson = Color(0xFFDC2626)
    val CrimsonDark = Color(0xFF991B1B)
    val TextPrimary: Color get() = if (isDark) Color(0xFFF4F4F5) else Color(0xFF111113)
    val TextSecondary: Color get() = if (isDark) Color(0xFFA1A1AA) else Color(0xFF52525B)
    val Border: Color get() = if (isDark) Color(0x22FFFFFF) else Color(0x18000000)
}

enum class ShudderTab(val label: String, val icon: ImageVector, val selectedIcon: ImageVector) {
    FEATURED("Featured", Icons.Outlined.Home, Icons.Rounded.Home),
    BROWSE("Browse", Icons.Outlined.Explore, Icons.Rounded.Explore),
    SCHEDULE("Schedule", Icons.Outlined.DateRange, Icons.Rounded.DateRange),
    MY_LIST("My List", Icons.Outlined.BookmarkBorder, Icons.Rounded.Bookmark)
}

private sealed interface DonghuaRoute {
    data object Tabs : DonghuaRoute
    data class Detail(val slug: String) : DonghuaRoute
    data class Player(val episodeSlug: String, val titleHint: String) : DonghuaRoute
}

private fun Modifier.shudderSpringClick(onClick: () -> Unit): Modifier = composed {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioNoBouncy),
        label = "shudder_scale"
    )
    this.graphicsLayer { scaleX = scale; scaleY = scale }
        .clickable(interactionSource = src, indication = null, onClick = onClick)
}

@Composable
private fun ShudderPoster(url: String, title: String, isHero: Boolean = false, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val req = remember(url, isHero) {
        ImageRequest.Builder(ctx)
            .data(url)
            .size(if (isHero) 960 else 420, if (isHero) 1100 else 620)
            .crossfade(160)
            .apply {
                if (url.contains("anichin", ignoreCase = true)) {
                    addHeader("Referer", "https://anichin.moe/")
                    addHeader("User-Agent", NetworkClient.BROWSER_UA)
                }
            }
            .build()
    }
    AsyncImage(model = req, contentDescription = title, contentScale = ContentScale.Crop, modifier = modifier.background(ShudderColors.Elevated))
}

@Composable
fun DonghuaHomeScreen(
    onDonghuaClick: (String) -> Unit = {},
    vm: DonghuaViewModel = viewModel()
) {
    var stack by remember { mutableStateOf<List<DonghuaRoute>>(listOf(DonghuaRoute.Tabs)) }
    var tab by rememberSaveable { mutableStateOf(ShudderTab.FEATURED) }
    val route = stack.lastOrNull() ?: DonghuaRoute.Tabs

    fun push(r: DonghuaRoute) {
        when (r) {
            is DonghuaRoute.Detail -> vm.loadDetail(r.slug)
            is DonghuaRoute.Player -> vm.loadEpisode(r.episodeSlug, r.titleHint)
            else -> Unit
        }
        stack = stack + r
    }

    fun pop() {
        if (stack.size > 1) stack = stack.dropLast(1)
        else if (tab != ShudderTab.FEATURED) tab = ShudderTab.FEATURED
        else onDonghuaClick("exit")
    }

    LaunchedEffect(tab) {
        when (tab) {
            ShudderTab.BROWSE -> vm.ensureBrowseLoaded()
            ShudderTab.SCHEDULE -> vm.ensureScheduleLoaded()
            else -> Unit
        }
    }

    BackHandler(enabled = stack.size > 1 || tab != ShudderTab.FEATURED) { pop() }

    Box(modifier = Modifier.fillMaxSize().background(ShudderColors.Bg)) {
        AnimatedContent(
            targetState = route,
            transitionSpec = { fadeIn(tween(180, easing = FastOutSlowInEasing)) togetherWith fadeOut(tween(140)) },
            label = "donghua_route"
        ) { cur ->
            when (cur) {
                DonghuaRoute.Tabs -> Box(modifier = Modifier.fillMaxSize()) {
                    when (tab) {
                        ShudderTab.FEATURED -> ShudderFeaturedTab(
                            vm = vm,
                            onOpenSearch = { tab = ShudderTab.BROWSE },
                            onOpenItem = { item ->
                                vm.recordHistory(item)
                                push(DonghuaRoute.Detail(item.resolvedSlug))
                            }
                        )
                        ShudderTab.BROWSE -> ShudderBrowseTab(vm) { item ->
                            vm.recordHistory(item)
                            push(DonghuaRoute.Detail(item.resolvedSlug))
                        }
                        ShudderTab.SCHEDULE -> ShudderScheduleTab(vm) { item ->
                            vm.recordHistory(item)
                            push(DonghuaRoute.Detail(item.resolvedSlug))
                        }
                        ShudderTab.MY_LIST -> ShudderMyListTab(vm) { item ->
                            push(DonghuaRoute.Detail(item.resolvedSlug))
                        }
                    }

                    // Floating iOS-style Shudder Bottom Pill
                    Row(
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 20.dp, vertical = 14.dp)
                            .navigationBarsPadding()
                            .fillMaxWidth()
                            .height(62.dp)
                            .clip(RoundedCornerShape(31.dp))
                            .background(ShudderColors.Glass)
                            .border(0.8.dp, ShudderColors.Border, RoundedCornerShape(31.dp))
                            .padding(horizontal = 8.dp)
                    ) {
                        ShudderTab.entries.forEach { t ->
                            val sel = t == tab
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(22.dp))
                                    .shudderSpringClick { tab = t }
                                    .padding(vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = if (sel) t.selectedIcon else t.icon,
                                    contentDescription = t.label,
                                    tint = if (sel) ShudderColors.Crimson else ShudderColors.TextSecondary,
                                    modifier = Modifier.size(22.dp)
                                )
                                Text(
                                    text = t.label,
                                    fontFamily = SFProFontFamily,
                                    fontSize = 10.sp,
                                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                    color = if (sel) ShudderColors.Crimson else ShudderColors.TextSecondary
                                )
                            }
                        }
                    }
                }

                is DonghuaRoute.Detail -> Box(modifier = Modifier.fillMaxSize()) {
                    ShudderDetailScreen(
                        vm = vm,
                        onBack = ::pop,
                        onPlayEpisode = { epSlug, title -> push(DonghuaRoute.Player(epSlug, title)) },
                        onOpenItem = { item -> push(DonghuaRoute.Detail(item.resolvedSlug)) }
                    )
                    val dhDet by vm.detailState.collectAsStateWithLifecycle()
                    val dhHist by vm.history.collectAsStateWithLifecycle()
                    val epCnt = dhDet.detail?.episodesList?.size ?: 0
                    val dur = dhDet.detail?.duration?.takeIf { it.isNotBlank() }
                    com.jayra.app.ui.component.IosDynamicIslandDetail(
                        providerName = "Donghua",
                        title = dhDet.detail?.title ?: cur.slug,
                        hasWatchedOrRead = dhHist.any { it.resolvedSlug == cur.slug },
                        isComic = false,
                        totalCountText = "$epCnt Eps${dur?.let { " • $it" }.orEmpty()}",
                        accentColor = ShudderColors.Crimson,
                        modifier = Modifier.align(Alignment.TopCenter)
                    )
                }

                is DonghuaRoute.Player -> Box(modifier = Modifier.fillMaxSize()) {
                    ShudderPlayerScreen(
                        vm = vm,
                        onBack = ::pop,
                        onSwitchEpisode = { epSlug, title -> vm.loadEpisode(epSlug, title) }
                    )
                    val dhPlay by vm.playerState.collectAsStateWithLifecycle()
                    val prevEp = dhPlay.episodeData?.navigation?.previousEpisode
                    val nextEp = dhPlay.episodeData?.navigation?.nextEpisode
                    com.jayra.app.ui.component.IosDynamicIslandPlayer(
                        providerName = "Donghua",
                        episodeLabel = dhPlay.title.ifBlank { cur.titleHint },
                        accentColor = ShudderColors.Crimson,
                        hasPrev = !prevEp?.slug.isNullOrBlank(),
                        hasNext = !nextEp?.slug.isNullOrBlank(),
                        onPrev = { prevEp?.slug?.let { s -> vm.loadEpisode(s, prevEp.episode ?: dhPlay.title) } },
                        onNext = { nextEp?.slug?.let { s -> vm.loadEpisode(s, nextEp.episode ?: dhPlay.title) } },
                        modifier = Modifier.align(Alignment.TopCenter)
                    )
                }
            }
        }
    }
}

@Composable
private fun ShudderFeaturedTab(
    vm: DonghuaViewModel,
    onOpenSearch: () -> Unit,
    onOpenItem: (DonghuaItem) -> Unit
) {
    val state by vm.homeState.collectAsStateWithLifecycle()
    val heroItems = remember(state.latestRelease, state.ongoing) {
        (state.ongoing.ifEmpty { state.latestRelease }).take(6)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(ShudderColors.Bg).statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 110.dp)
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier.size(10.dp).clip(CircleShape).background(ShudderColors.Crimson)
                    )
                    Text(
                        text = "SHUDDER · DONGHUA",
                        fontFamily = SFProFontFamily,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.4.sp,
                        fontSize = 17.sp,
                        color = ShudderColors.TextPrimary
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(38.dp).clip(CircleShape).background(ShudderColors.Elevated)
                            .shudderSpringClick { ShudderColors.isDark = !ShudderColors.isDark }
                    ) {
                        Icon(
                            imageVector = if (ShudderColors.isDark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                            contentDescription = "Theme",
                            tint = ShudderColors.TextPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(38.dp).clip(CircleShape).background(ShudderColors.Elevated)
                            .shudderSpringClick(onClick = onOpenSearch)
                    ) {
                        Icon(Icons.Rounded.Search, contentDescription = "Search", tint = ShudderColors.TextPrimary, modifier = Modifier.size(19.dp))
                    }
                }
            }
        }

        if (state.isLoading && heroItems.isEmpty()) {
            item {
                Box(Modifier.fillMaxWidth().height(360.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = ShudderColors.Crimson)
                }
            }
        } else if (heroItems.isNotEmpty()) {
            item {
                val pagerState = rememberPagerState(pageCount = { heroItems.size })
                Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(400.dp).clip(RoundedCornerShape(20.dp))) {
                    HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
                        val item = heroItems[page]
                        Box(modifier = Modifier.fillMaxSize().shudderSpringClick { onOpenItem(item) }) {
                            ShudderPoster(item.resolvedPoster, item.displayTitle, isHero = true, modifier = Modifier.fillMaxSize())
                            Box(
                                modifier = Modifier.fillMaxSize().background(
                                    Brush.verticalGradient(0f to Color.Transparent, 0.5f to Color(0x44000000), 1f to Color(0xEE09090B))
                                )
                            )
                            Column(modifier = Modifier.align(Alignment.BottomStart).padding(18.dp)) {
                                Text(
                                    text = (item.status ?: "FEATURED").uppercase(),
                                    fontFamily = SFProFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp,
                                    letterSpacing = 1.2.sp,
                                    color = ShudderColors.Crimson
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = item.displayTitle,
                                    fontFamily = SFProFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 22.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    color = Color.White
                                )
                                Spacer(Modifier.height(10.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(ShudderColors.Crimson)
                                        .shudderSpringClick { onOpenItem(item) }
                                        .padding(horizontal = 16.dp, vertical = 9.dp)
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("WATCH NOW", fontFamily = SFProFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Color.White)
                                }
                            }
                        }
                    }
                }
            }
        }

        val rails = listOf(
            "NEWLY ADDED" to state.latestRelease,
            "ONGOING SERIES" to state.ongoing,
            "LATEST UPDATES" to state.latest,
            "COMPLETED VAULT" to state.completed
        )
        rails.forEach { (title, list) ->
            if (list.isNotEmpty()) {
                item {
                    Column(modifier = Modifier.padding(top = 20.dp)) {
                        Text(
                            text = title,
                            fontFamily = SFProFontFamily,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp,
                            fontSize = 14.sp,
                            color = ShudderColors.TextPrimary,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(list, key = { "${title}_${it.resolvedSlug}" }) { item ->
                                ShudderCard(item = item, onClick = { onOpenItem(item) })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShudderCard(item: DonghuaItem, onClick: () -> Unit, modifier: Modifier = Modifier.width(126.dp)) {
    Column(modifier = modifier.shudderSpringClick(onClick)) {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(0.68f).clip(RoundedCornerShape(14.dp)).border(0.6.dp, ShudderColors.Border, RoundedCornerShape(14.dp))) {
            ShudderPoster(item.resolvedPoster, item.displayTitle, modifier = Modifier.fillMaxSize())
            item.status?.takeIf { it.isNotBlank() }?.let { st ->
                Box(
                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp).clip(RoundedCornerShape(6.dp))
                        .background(ShudderColors.Crimson.copy(alpha = 0.9f)).padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(st.uppercase(), fontFamily = SFProFontFamily, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = item.displayTitle,
            fontFamily = SFProFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            color = ShudderColors.TextPrimary
        )
    }
}

@Composable
private fun ShudderBrowseTab(vm: DonghuaViewModel, onOpenItem: (DonghuaItem) -> Unit) {
    val state by vm.browseState.collectAsStateWithLifecycle()
    val years = remember { listOf("2026", "2025", "2024", "2023", "2022", "2021", "2020") }
    val modes = listOf("ongoing" to "Ongoing", "completed" to "Completed", "latest" to "Latest", "az" to "A–Z", "season" to "Seasons")

    Column(modifier = Modifier.fillMaxSize().background(ShudderColors.Bg).statusBarsPadding()) {
        Text(
            text = "BROWSE CATALOG",
            fontFamily = SFProFontFamily,
            fontWeight = FontWeight.Black,
            letterSpacing = 1.2.sp,
            fontSize = 20.sp,
            color = ShudderColors.TextPrimary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(46.dp)
                .clip(RoundedCornerShape(14.dp)).background(ShudderColors.Elevated).padding(horizontal = 12.dp)
        ) {
            Icon(Icons.Rounded.Search, null, tint = ShudderColors.TextSecondary, modifier = Modifier.size(19.dp))
            Spacer(Modifier.width(8.dp))
            Box(Modifier.weight(1f)) {
                if (state.query.isEmpty()) Text("Search Donghua...", fontFamily = SFProFontFamily, fontSize = 14.sp, color = ShudderColors.TextSecondary)
                BasicTextField(
                    value = state.query,
                    onValueChange = vm::onSearchChange,
                    singleLine = true,
                    textStyle = TextStyle(fontFamily = SFProFontFamily, fontSize = 14.sp, color = ShudderColors.TextPrimary),
                    cursorBrush = SolidColor(ShudderColors.Crimson),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (state.query.isNotEmpty()) {
                Icon(Icons.Rounded.Close, null, tint = ShudderColors.TextSecondary, modifier = Modifier.size(18.dp).shudderSpringClick { vm.onSearchChange("") })
            }
        }

        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(modes) { (k, lbl) ->
                val sel = state.mode == k
                Box(
                    modifier = Modifier.clip(RoundedCornerShape(16.dp))
                        .background(if (sel) ShudderColors.Crimson else ShudderColors.Elevated)
                        .shudderSpringClick { vm.loadBrowse(mode = k, page = 1) }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Text(lbl, fontFamily = SFProFontFamily, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (sel) Color.White else ShudderColors.TextPrimary)
                }
            }
        }

        if (state.mode == "az") {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(state.azLetters) { letter ->
                    val sel = state.activeSlug.equals(letter, true)
                    Box(
                        modifier = Modifier.clip(RoundedCornerShape(10.dp))
                            .background(if (sel) ShudderColors.Crimson else ShudderColors.Surface)
                            .shudderSpringClick { vm.loadBrowse(mode = "az", slug = letter, page = 1) }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(letter, fontFamily = SFProFontFamily, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (sel) Color.White else ShudderColors.TextPrimary)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        } else if (state.mode == "season") {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(years) { yr ->
                    val sel = state.activeSeason == yr
                    Box(
                        modifier = Modifier.clip(RoundedCornerShape(12.dp))
                            .background(if (sel) ShudderColors.Crimson else ShudderColors.Surface)
                            .shudderSpringClick { vm.loadBrowse(mode = "season", season = yr, page = 1) }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(yr, fontFamily = SFProFontFamily, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (sel) Color.White else ShudderColors.TextPrimary)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        if (state.genres.isNotEmpty() && state.query.isEmpty()) {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.genres) { g ->
                    val slug = g.slug.orEmpty()
                    val sel = state.mode == "genre" && state.activeSlug == slug
                    Box(
                        modifier = Modifier.clip(RoundedCornerShape(12.dp))
                            .background(if (sel) ShudderColors.Crimson else ShudderColors.Surface)
                            .border(0.6.dp, ShudderColors.Border, RoundedCornerShape(12.dp))
                            .shudderSpringClick { vm.loadBrowse(mode = "genre", slug = slug, genreName = g.name.orEmpty(), page = 1) }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(g.name.orEmpty(), fontFamily = SFProFontFamily, fontSize = 11.sp, color = if (sel) Color.White else ShudderColors.TextSecondary)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        if (state.isLoading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = ShudderColors.Crimson) }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 110.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                itemsIndexed(state.items, key = { idx, it -> "${idx}_${it.resolvedSlug}" }) { _, item ->
                    ShudderCard(item = item, onClick = { onOpenItem(item) }, modifier = Modifier.fillMaxWidth())
                }
                if (state.hasNextPage) {
                    item(span = { GridItemSpan(3) }) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(RoundedCornerShape(14.dp))
                                .background(ShudderColors.Elevated).shudderSpringClick { vm.loadBrowse(page = state.page + 1) }.padding(12.dp)
                        ) {
                            Text("Halaman Berikutnya (${state.page + 1})", fontFamily = SFProFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = ShudderColors.TextPrimary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShudderScheduleTab(vm: DonghuaViewModel, onOpenItem: (DonghuaItem) -> Unit) {
    val state by vm.scheduleState.collectAsStateWithLifecycle()
    var selectedDayIdx by rememberSaveable { mutableIntStateOf(0) }
    Column(modifier = Modifier.fillMaxSize().background(ShudderColors.Bg).statusBarsPadding()) {
        Text(
            text = "RELEASE SCHEDULE",
            fontFamily = SFProFontFamily,
            fontWeight = FontWeight.Black,
            letterSpacing = 1.2.sp,
            fontSize = 20.sp,
            color = ShudderColors.TextPrimary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
        )
        if (state.isLoading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = ShudderColors.Crimson) }
        } else if (state.schedule.isNotEmpty()) {
            val days = state.schedule
            val cur = days.getOrNull(selectedDayIdx.coerceIn(0, days.lastIndex))
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(days.indices.toList()) { idx ->
                    val sel = idx == selectedDayIdx
                    Box(
                        modifier = Modifier.clip(RoundedCornerShape(14.dp))
                            .background(if (sel) ShudderColors.Crimson else ShudderColors.Elevated)
                            .shudderSpringClick { selectedDayIdx = idx }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text(days[idx].day.orEmpty(), fontFamily = SFProFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = if (sel) Color.White else ShudderColors.TextPrimary)
                    }
                }
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 110.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                itemsIndexed(cur?.donghuaList.orEmpty(), key = { idx, it -> "${idx}_${it.resolvedSlug}" }) { _, item ->
                    ShudderCard(item = item, onClick = { onOpenItem(item) }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun ShudderMyListTab(vm: DonghuaViewModel, onOpenItem: (DonghuaItem) -> Unit) {
    val myList by vm.myList.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    LazyColumn(
        modifier = Modifier.fillMaxSize().background(ShudderColors.Bg).statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text("MY VAULT & HISTORY", fontFamily = SFProFontFamily, fontWeight = FontWeight.Black, letterSpacing = 1.2.sp, fontSize = 20.sp, color = ShudderColors.TextPrimary)
        }
        if (myList.isNotEmpty()) {
            item { Text("SAVED LIST", fontFamily = SFProFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = ShudderColors.Crimson) }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(myList, key = { "saved_${it.resolvedSlug}" }) { item -> ShudderCard(item, { onOpenItem(item) }) }
                }
            }
        }
        if (history.isNotEmpty()) {
            item { Text("RECENTLY WATCHED", fontFamily = SFProFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = ShudderColors.TextSecondary) }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(history, key = { "hist_${it.resolvedSlug}" }) { item -> ShudderCard(item, { onOpenItem(item) }) }
                }
            }
        }
        if (myList.isEmpty() && history.isEmpty()) {
            item {
                Box(Modifier.fillMaxWidth().padding(vertical = 80.dp), contentAlignment = Alignment.Center) {
                    Text("Belum ada Donghua tersimpan.", fontFamily = SFProFontFamily, fontSize = 14.sp, color = ShudderColors.TextSecondary)
                }
            }
        }
    }
}

@Composable
private fun ShudderDetailScreen(
    vm: DonghuaViewModel,
    onBack: () -> Unit,
    onPlayEpisode: (String, String) -> Unit,
    onOpenItem: (DonghuaItem) -> Unit
) {
    val state by vm.detailState.collectAsStateWithLifecycle()
    val myList by vm.myList.collectAsStateWithLifecycle()
    val detail = state.detail

    LazyColumn(modifier = Modifier.fillMaxSize().background(ShudderColors.Bg), contentPadding = PaddingValues(bottom = 40.dp)) {
        item {
            Box(modifier = Modifier.fillMaxWidth().height(340.dp)) {
                val poster = detail?.poster ?: detail?.cover.orEmpty()
                ShudderPoster(poster, detail?.title.orEmpty(), isHero = true, modifier = Modifier.fillMaxSize())
                Box(modifier = Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0x55000000), 1f to ShudderColors.Bg)))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.statusBarsPadding().padding(14.dp).size(40.dp).clip(CircleShape).background(Color(0x99000000)).shudderSpringClick(onClick = onBack)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, tint = Color.White, modifier = Modifier.size(20.dp))
                }
                if (detail != null) {
                    Column(modifier = Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                        Text(detail.title.orEmpty(), fontFamily = SFProFontFamily, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = ShudderColors.TextPrimary)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            listOfNotNull(detail.rating?.takeIf { it.isNotBlank() }?.let { "★ $it" }, detail.studio, detail.season).joinToString("  •  "),
                            fontFamily = SFProFontFamily, fontSize = 12.sp, color = ShudderColors.TextSecondary
                        )
                    }
                }
            }
        }

        if (state.isLoading) {
            item { Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = ShudderColors.Crimson) } }
        } else if (detail != null) {
            val eps = detail.episodesList.orEmpty()
            val saved = myList.any { it.resolvedSlug == state.slug }
            val selfItem = DonghuaItem(title = detail.title, slug = state.slug, poster = detail.poster)

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                    val firstEp = eps.lastOrNull() ?: eps.firstOrNull()
                    val epSlug = firstEp?.slug?.takeIf { it.isNotBlank() } ?: state.slug
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(14.dp)).background(ShudderColors.Crimson)
                            .shudderSpringClick { onPlayEpisode(epSlug, firstEp?.episode ?: detail.title.orEmpty()) }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("WATCH NOW", fontFamily = SFProFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color.White)
                        }
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.height(46.dp).clip(RoundedCornerShape(14.dp)).background(ShudderColors.Elevated)
                            .shudderSpringClick { vm.toggleMyList(selfItem) }.padding(horizontal = 16.dp)
                    ) {
                        Text(if (saved) "SAVED" else "+ MY LIST", fontFamily = SFProFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = ShudderColors.TextPrimary)
                    }
                }
            }

            if (!detail.synopsis.isNullOrBlank()) {
                item {
                    Text(detail.synopsis.orEmpty(), fontFamily = SFProFontFamily, fontSize = 13.sp, lineHeight = 19.sp, color = ShudderColors.TextSecondary, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                }
            }

            if (eps.isNotEmpty()) {
                item {
                    Text("EPISODES (${eps.size})", fontFamily = SFProFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = ShudderColors.TextPrimary, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
                }
                items(eps) { ep ->
                    val slug = ep.slug.orEmpty()
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                            .clip(RoundedCornerShape(14.dp)).background(ShudderColors.Surface)
                            .border(0.6.dp, ShudderColors.Border, RoundedCornerShape(14.dp))
                            .shudderSpringClick { if (slug.isNotBlank()) onPlayEpisode(slug, ep.episode ?: detail.title.orEmpty()) }
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Text(ep.episode.orEmpty(), fontFamily = SFProFontFamily, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = ShudderColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Icon(Icons.Rounded.PlayArrow, null, tint = ShudderColors.Crimson, modifier = Modifier.size(20.dp))
                    }
                }
            }

            val recs = detail.recommendations.orEmpty()
            if (recs.isNotEmpty()) {
                item {
                    Text("MORE LIKE THIS", fontFamily = SFProFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = ShudderColors.TextPrimary, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(recs, key = { "rec_${it.resolvedSlug}" }) { r -> ShudderCard(r, { onOpenItem(r) }) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShudderPlayerScreen(
    vm: DonghuaViewModel,
    onBack: () -> Unit,
    onSwitchEpisode: (String, String) -> Unit
) {
    val state by vm.playerState.collectAsStateWithLifecycle()
    val isInPip = JayraPipManager.isInSystemPip
    val activeStream = state.activeStream

    Column(modifier = Modifier.fillMaxSize().background(Color(0xFF09090B)).then(if (isInPip) Modifier else Modifier.statusBarsPadding().navigationBarsPadding())) {
        Box(modifier = if (isInPip) Modifier.fillMaxSize().background(Color.Black) else Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black)) {
            when {
                state.isLoading || state.isResolvingServer -> {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center, modifier = Modifier.fillMaxSize()) {
                        CircularProgressIndicator(color = ShudderColors.Crimson, modifier = Modifier.size(32.dp))
                        Spacer(Modifier.height(8.dp))
                        Text("Menyiapkan stream...", fontFamily = SFProFontFamily, fontSize = 12.sp, color = Color(0xFFA1A1AA))
                    }
                }
                activeStream != null && activeStream.url.isNotBlank() -> {
                    JayraCustomExoPlayer(
                        videoUrl = activeStream.url,
                        title = state.title,
                        streamHeaders = activeStream.headers,
                        sourceLabel = "${activeStream.name} ${activeStream.quality}".trim(),
                        onStreamError = { vm.reportStreamError(it) },
                        onAutoFallbackNext = { vm.autoFallbackNextServer() },
                        onEnterInAppPip = { pos ->
                            JayraPipManager.startInAppPip(activeStream.url, state.title, pos)
                            onBack()
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
                else -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxSize().padding(20.dp)
                    ) {
                        Text(
                            text = "Video Sedang Tidak Tersedia",
                            fontFamily = SFProFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = Color.White,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Server pemutaran sedang penuh atau belum aktif. Silakan coba server lain atau muat ulang.",
                            fontFamily = SFProFontFamily,
                            fontSize = 12.sp,
                            color = Color(0xFFA1A1AA),
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(12.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(18.dp))
                                .background(ShudderColors.Crimson)
                                .shudderSpringClick {
                                    if (!vm.autoFallbackNextServer()) {
                                        vm.loadEpisode(state.episodeSlug, state.title)
                                    }
                                }
                                .padding(horizontal = 16.dp, vertical = 9.dp)
                        ) {
                            Text(
                                text = "Coba Server Lain",
                                fontFamily = SFProFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                color = Color.White
                            )
                        }
                    }
                }
            }
            if (!isInPip) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.align(Alignment.TopStart).padding(10.dp).size(36.dp).clip(CircleShape).background(Color(0x88000000)).shudderSpringClick(onClick = onBack)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }
        }

        if (!isInPip) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                Text(state.title, fontFamily = SFProFontFamily, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = Color.White)
                Spacer(Modifier.height(10.dp))
                val nav = state.episodeData?.navigation
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    nav?.previousEpisode?.slug?.takeIf { it.isNotBlank() }?.let { prevSlug ->
                        Box(
                            modifier = Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(Color(0xFF1C1E24))
                                .shudderSpringClick { onSwitchEpisode(prevSlug, nav.previousEpisode.episode ?: state.title) }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Sebelumnya", fontFamily = SFProFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = Color.White)
                        }
                    }
                    nav?.nextEpisode?.slug?.takeIf { it.isNotBlank() }?.let { nextSlug ->
                        Box(
                            modifier = Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(ShudderColors.Crimson)
                                .shudderSpringClick { onSwitchEpisode(nextSlug, nav.nextEpisode.episode ?: state.title) }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Berikutnya", fontFamily = SFProFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = Color.White)
                        }
                    }
                }
            }
        }
    }
}

package com.jayra.app.ui.anime

import androidx.compose.animation.core.Animatable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForwardIos
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.jayra.app.data.NetworkClient
import com.jayra.app.data.AnimeCardItem
import com.jayra.app.data.AnimeEpisodeItem
import com.jayra.app.data.AnimeTaxonomyItem
import com.jayra.app.ui.theme.SFProFontFamily

@Composable
fun AnimeHomeScreen(
    onExitAnimeModule: () -> Unit = {},
    viewModel: AnimeViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsState()

    BackHandler(enabled = state.navStack.size > 1 || state.tooltipData != null) {
        if (state.tooltipData != null) {
            viewModel.dismissTooltip()
        } else {
            viewModel.popBack()
        }
    }

    NetflixAnimeTheme {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(NetflixColors.Black)
        ) {
            AnimatedContent(
                targetState = state.currentRoute,
                transitionSpec = {
                    fun rank(r: NetflixRoute) = when (r) {
                        is NetflixRoute.MainTabs -> 0
                        is NetflixRoute.Catalog -> 1
                        is NetflixRoute.Detail -> 2
                        is NetflixRoute.Player -> 3
                    }
                    val isForward = rank(targetState) >= rank(initialState)
                    val iosEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
                    val enter = slideInHorizontally(
                        animationSpec = tween(280, easing = iosEase),
                        initialOffsetX = { if (isForward) (it * 0.28f).toInt() else -(it * 0.14f).toInt() }
                    ) + fadeIn(tween(240, easing = iosEase))
                    val exit = slideOutHorizontally(
                        animationSpec = tween(260, easing = iosEase),
                        targetOffsetX = { if (isForward) -(it * 0.14f).toInt() else (it * 0.28f).toInt() }
                    ) + fadeOut(tween(200, easing = iosEase))
                    (enter togetherWith exit).using(SizeTransform(clip = false))
                },
                label = "netflix_route_transition"
            ) { route ->
                when (route) {
                    is NetflixRoute.MainTabs -> {
                        NetflixMainScaffold(
                            state = state,
                            viewModel = viewModel,
                            onExitAnimeModule = onExitAnimeModule
                        )
                    }
                    is NetflixRoute.Detail -> {
                        Box(modifier = Modifier.fillMaxSize()) {
                            AnimeDetailScreen(
                                animeSlug = route.slug,
                                viewModel = viewModel,
                                onBack = { viewModel.popBack() }
                            )
                            com.jayra.app.ui.component.IosDynamicIsland(
                                providerName = "Animekompi",
                                statusLabel = "Detail",
                                accentColor = NetflixColors.Red,
                                onSearch = { viewModel.popBack(); viewModel.selectTab(NetflixTab.EXPLORE) },
                                onExplore = { viewModel.popBack(); viewModel.selectTab(NetflixTab.EXPLORE) },
                                onScheduleOrHot = { viewModel.popBack(); viewModel.selectTab(NetflixTab.NEW_HOT) },
                                scheduleOrHotLabel = "Hot",
                                onMyList = { viewModel.popBack(); viewModel.selectTab(NetflixTab.MY_NETFLIX) },
                                onExit = { viewModel.popBack() },
                                modifier = Modifier.align(Alignment.TopCenter)
                            )
                        }
                    }
                    is NetflixRoute.Player -> {
                        Box(modifier = Modifier.fillMaxSize()) {
                            AnimeNativePlayerScreen(
                                episodeSlug = route.episodeSlug,
                                animeSlug = route.animeSlug,
                                animeTitle = route.animeTitle,
                                viewModel = viewModel,
                                onBack = { viewModel.popBack() }
                            )
                            com.jayra.app.ui.component.IosDynamicIsland(
                                providerName = "Animekompi",
                                statusLabel = "Now Playing",
                                accentColor = NetflixColors.Red,
                                onSearch = { viewModel.popBack(); viewModel.selectTab(NetflixTab.EXPLORE) },
                                onExplore = { viewModel.popBack(); viewModel.selectTab(NetflixTab.EXPLORE) },
                                onScheduleOrHot = { viewModel.popBack(); viewModel.selectTab(NetflixTab.NEW_HOT) },
                                scheduleOrHotLabel = "Hot",
                                onMyList = { viewModel.popBack(); viewModel.selectTab(NetflixTab.MY_NETFLIX) },
                                onExit = { viewModel.popBack() },
                                modifier = Modifier.align(Alignment.TopCenter)
                            )
                        }
                    }
                    is NetflixRoute.Catalog -> {
                        NetflixCatalogScreen(
                            state = state,
                            onBack = { viewModel.popBack() },
                            onAnimeClick = { viewModel.openDetail(it) },
                            onTooltipClick = { viewModel.openTooltip(it) },
                            onLoadMore = {
                                viewModel.loadCatalogPage(
                                    title = route.title,
                                    endpointKey = route.endpointKey,
                                    slug = route.slug,
                                    page = state.catalogPage + 1
                                )
                            }
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = state.isTooltipLoading || state.tooltipData != null,
                enter = fadeIn() + slideInVertically(
                    animationSpec = spring(dampingRatio = 0.84f, stiffness = Spring.StiffnessMediumLow),
                    initialOffsetY = { it / 2 }
                ),
                exit = fadeOut() + slideOutVertically(
                    animationSpec = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMedium),
                    targetOffsetY = { it / 2 }
                )
            ) {
                NetflixTooltipModal(
                    isLoading = state.isTooltipLoading,
                    tooltip = state.tooltipData,
                    onDismiss = { viewModel.dismissTooltip() },
                    onOpenDetail = { slug -> viewModel.openDetail(slug) }
                )
            }
        }
    }
}

@Composable
private fun NetflixMainScaffold(
    state: AnimeNetflixUiState,
    viewModel: AnimeViewModel,
    onExitAnimeModule: () -> Unit
) {
    var showSearchOverlay by remember { mutableStateOf(false) }
    val navScope = rememberCoroutineScope()
    var isNavFolded by remember { mutableStateOf(false) }
    val navScrollBounce = remember { Animatable(0f) }
    var navBounceJob by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(state.selectedTab, showSearchOverlay) {
        isNavFolded = false
    }

    val navNestedScroll = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y < -14f) {
                    isNavFolded = true
                } else if (available.y > 14f) {
                    isNavFolded = false
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                val edgeDelta = available.y
                // Only animate at a true overscroll edge; avoid restarting a spring during every fling frame.
                val scrollKick = if (abs(edgeDelta) > 2f) {
                    (edgeDelta / 110f).coerceIn(-1f, 1f)
                } else {
                    0f
                }
                if (scrollKick != 0f) {
                    navBounceJob?.cancel()
                    navBounceJob = navScope.launch {
                        navScrollBounce.snapTo(scrollKick)
                        navScrollBounce.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(
                                dampingRatio = 0.50f,
                                stiffness = 360f
                            )
                        )
                    }
                }
                return Offset.Zero
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NetflixColors.Black)
            .nestedScroll(navNestedScroll)
    ) {
        if (showSearchOverlay) {
            NetflixSearchOverlay(
                state = state,
                onQueryChange = { viewModel.onSearchQueryChanged(it) },
                onClose = {
                    showSearchOverlay = false
                    viewModel.onSearchQueryChanged("")
                },
                onSelectAnime = { slug ->
                    showSearchOverlay = false
                    viewModel.openDetail(slug)
                }
            )
        } else {
            AnimatedContent(
                targetState = state.selectedTab,
                transitionSpec = {
                    fadeIn(animationSpec = tween(170, easing = FastOutSlowInEasing)) togetherWith
                        fadeOut(animationSpec = tween(120, easing = FastOutSlowInEasing))
                },
                label = "netflix_tab_crossfade"
            ) { currentTab ->
                when (currentTab) {
                    NetflixTab.HOME -> NetflixHomeTab(
                        state = state,
                        viewModel = viewModel,
                        onOpenSearch = { showSearchOverlay = true },
                        onExitAnimeModule = onExitAnimeModule
                    )
                    NetflixTab.NEW_HOT -> NetflixNewAndHotTab(
                        state = state,
                        viewModel = viewModel,
                        onOpenSearch = { showSearchOverlay = true }
                    )
                    NetflixTab.EXPLORE -> NetflixExploreTab(
                        state = state,
                        viewModel = viewModel,
                        onOpenSearch = { showSearchOverlay = true }
                    )
                    NetflixTab.MY_NETFLIX -> NetflixMyListTab(
                        state = state,
                        viewModel = viewModel,
                        onOpenSearch = { showSearchOverlay = true },
                        onExitAnimeModule = onExitAnimeModule
                    )
                }
            }

            NetflixBottomNavBar(
                selectedTab = state.selectedTab,
                onSelectTab = {
                    showSearchOverlay = false
                    isNavFolded = false
                    viewModel.selectTab(it)
                },
                isFolded = isNavFolded,
                scrollStretch = navScrollBounce.value,
                onExpandRequested = { isNavFolded = false },
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
    }
}

@Composable
private fun NetflixTopHeader(
    titleText: String? = null,
    isScrolled: Boolean = false,
    onOpenSearch: () -> Unit,
    onExitAnimeModule: (() -> Unit)? = null,
    categoryChips: List<String> = emptyList(),
    selectedCategory: String = "Semua",
    onSelectCategory: (String) -> Unit = {}
) {
    val topBase = if (NetflixColors.isDarkTheme) Color(0xE6000000) else Color(0xE6F5F5F7)
    val headerBg by animateColorAsState(
        targetValue = if (isScrolled) NetflixColors.FrostedBar else topBase.copy(alpha = 0.55f),
        animationSpec = tween(220, easing = FastOutSlowInEasing),
        label = "netflix_header_bg"
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    if (isScrolled) listOf(headerBg, headerBg)
                    else listOf(topBase, headerBg, Color.Transparent)
                )
            )
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (onExitAnimeModule != null) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(NetflixColors.SurfaceElevated.copy(alpha = 0.72f))
                            .border(0.5.dp, NetflixColors.HairlineBorder, CircleShape)
                            .iosSpringClickable(pressedScale = 0.88f, onClick = onExitAnimeModule),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Keluar Anime",
                            tint = NetflixColors.TextPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                NetflixMonogramBadge()
                if (!titleText.isNullOrBlank()) {
                    Text(
                        text = titleText,
                        fontFamily = SFProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        letterSpacing = 0.3.sp,
                        color = NetflixColors.TextPrimary
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(NetflixColors.SurfaceElevated.copy(alpha = 0.72f))
                        .border(0.5.dp, NetflixColors.HairlineBorder, CircleShape)
                        .iosSpringClickable(pressedScale = 0.88f) {
                            NetflixColors.isDarkTheme = !NetflixColors.isDarkTheme
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (NetflixColors.isDarkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                        contentDescription = "Ganti Tema",
                        tint = NetflixColors.TextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(NetflixColors.SurfaceElevated.copy(alpha = 0.72f))
                        .border(0.5.dp, NetflixColors.HairlineBorder, CircleShape)
                        .iosSpringClickable(pressedScale = 0.88f, onClick = onOpenSearch),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "Cari Anime",
                        tint = NetflixColors.TextPrimary,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }

        if (categoryChips.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(categoryChips) { chip ->
                    val active = chip == selectedCategory
                    val activePill = if (NetflixColors.isDarkTheme) Color.White else Color(0xFF111113)
                    val inactivePill = if (NetflixColors.isDarkTheme) Color(0x24FFFFFF) else NetflixColors.SurfaceElevated
                    val chipBg by animateColorAsState(
                        targetValue = if (active) activePill else inactivePill,
                        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMedium),
                        label = "chip_bg"
                    )
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(chipBg)
                            .border(0.6.dp, if (active) activePill else NetflixColors.HairlineBorder, CircleShape)
                            .iosSpringClickable(pressedScale = 0.92f) { onSelectCategory(chip) }
                            .padding(horizontal = 15.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = chip,
                            fontFamily = SFProFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = if (active) (if (NetflixColors.isDarkTheme) Color.Black else Color.White) else NetflixColors.TextPrimary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NetflixHomeTab(
    state: AnimeNetflixUiState,
    viewModel: AnimeViewModel,
    onOpenSearch: () -> Unit,
    onExitAnimeModule: () -> Unit
) {
    val home = state.homeData
    val featuredList = home?.featured.orEmpty().ifEmpty { state.terbaruList }
    val hero = featuredList.firstOrNull()
    val categoryPills = listOf("Semua", "Series", "Film", "Batch", "Donghua", "Live Action", "Tokusatsu")

    when {
        state.isHomeLoading && hero == null -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = NetflixColors.Red)
            }
        }
        state.homeError != null && hero == null -> {
            Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = state.homeError,
                    fontFamily = SFProFontFamily,
                    color = NetflixColors.TextSecondary,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(14.dp))
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(NetflixColors.Red)
                        .iosSpringClickable { viewModel.loadHomeDashboard() }
                        .padding(horizontal = 24.dp, vertical = 12.dp)
                ) {
                    Text(
                        text = "Coba Lagi",
                        fontFamily = SFProFontFamily,
                        fontWeight = FontWeight.Bold,
                        color = NetflixColors.TextPrimary
                    )
                }
            }
        }
        else -> {
            val listState = rememberLazyListState()
            val isScrolled by remember {
                derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 36 }
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to if (NetflixColors.isDarkTheme) Color(0xFF260609) else Color(0xFFFFECEE),
                            0.38f to if (NetflixColors.isDarkTheme) Color(0xFF0C0506) else Color(0xFFF9F1F2),
                            0.65f to NetflixColors.Black
                        )
                    )
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 104.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    if (hero != null) {
                        item(key = "netflix_billboard") {
                            val inMyList = viewModel.isInMyList(hero.resolvedSlug)
                            NetflixBillboardHero(
                                anime = hero,
                                inMyList = inMyList,
                                onPlay = { viewModel.playFirstEpisodeOfAnime(hero.resolvedSlug, hero.displayTitle) },
                                onToggleMyList = { viewModel.toggleMyList(hero) },
                                onInfo = { viewModel.openDetail(hero.resolvedSlug) }
                            )
                        }
                    }

                    state.settings?.notice?.takeIf { it.isNotBlank() }?.let { notice ->
                        item(key = "netflix_notice") {
                            Row(
                                modifier = Modifier
                                    .padding(horizontal = 16.dp)
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(NetflixColors.SurfaceElevated)
                                    .border(0.5.dp, NetflixColors.Red.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = notice,
                                    fontFamily = SFProFontFamily,
                                    fontSize = 12.sp,
                                    color = NetflixColors.TextPrimary
                                )
                            }
                        }
                    }

                    item(key = "netflix_quick_genres") {
                        val quickGenres = remember {
                            listOf(
                                "Action" to "action",
                                "Fantasy" to "fantasy",
                                "Isekai" to "isekai",
                                "Romance" to "romance",
                                "Comedy" to "comedy",
                                "Adventure" to "adventure",
                                "Sci-Fi" to "sci-fi"
                            )
                        }
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(quickGenres, key = { it.second }) { (label, slug) ->
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(NetflixColors.SurfaceElevated)
                                        .border(0.6.dp, NetflixColors.HairlineBorder, CircleShape)
                                        .iosSpringClickable(pressedScale = 0.93f) {
                                            viewModel.openCatalog("Genre: $label", "genre", slug)
                                        }
                                        .padding(horizontal = 14.dp, vertical = 7.dp)
                                ) {
                                    Text(
                                        text = label,
                                        fontFamily = SFProFontFamily,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 12.sp,
                                        color = NetflixColors.TextPrimary
                                    )
                                }
                            }
                        }
                    }

                    if (state.continueWatching.isNotEmpty() && state.homeCategoryFilter == "Semua") {
                        item(key = "row_continue_watching") {
                            NetflixContinueWatchingRow(
                                items = state.continueWatching,
                                onResume = { cw ->
                                    viewModel.playEpisode(
                                        AnimeEpisodeItem(slug = cw.episodeSlug, title = cw.episodeLabel),
                                        animeSlug = cw.animeSlug,
                                        animeTitle = cw.animeTitle
                                    )
                                }
                            )
                        }
                    }

                    val filter = state.homeCategoryFilter
                    if (filter == "Semua" || filter == "Series") {
                        val top10 = (home?.resolvedPopular.orEmpty().ifEmpty { featuredList }).take(10)
                        if (top10.isNotEmpty()) {
                            item(key = "row_top10") {
                                NetflixCarouselRow(
                                    title = "Top 10 Anime Hari Ini",
                                    items = top10,
                                    isTop10 = true,
                                    onSeeAll = { viewModel.openCatalog("Semua Daftar Anime", "list") },
                                    onSelect = { viewModel.openDetail(it.resolvedSlug) },
                                    onTooltip = { viewModel.openTooltip(it.resolvedSlug) }
                                )
                            }
                        }

                        val latest = state.terbaruList.ifEmpty { home?.resolvedLatest.orEmpty() }
                        if (latest.isNotEmpty()) {
                            item(key = "row_terbaru") {
                                NetflixCarouselRow(
                                    title = "Episode Terbaru",
                                    items = latest,
                                    onSeeAll = { viewModel.openCatalog("Episode Terbaru", "terbaru") },
                                    onSelect = { viewModel.openDetail(it.resolvedSlug) },
                                    onTooltip = { viewModel.openTooltip(it.resolvedSlug) }
                                )
                            }
                        }

                        val ongoingList = home?.ongoing.orEmpty()
                        if (ongoingList.isNotEmpty()) {
                            item(key = "row_ongoing") {
                                NetflixCarouselRow(
                                    title = "Sedang Tayang (Ongoing)",
                                    items = ongoingList,
                                    onSeeAll = { viewModel.openCatalog("Anime Ongoing", "status", "ongoing") },
                                    onSelect = { viewModel.openDetail(it.resolvedSlug) },
                                    onTooltip = { viewModel.openTooltip(it.resolvedSlug) }
                                )
                            }
                        }

                        val completedList = home?.completed.orEmpty()
                        if (completedList.isNotEmpty()) {
                            item(key = "row_completed") {
                                NetflixCarouselRow(
                                    title = "Serial Tamat Pilihan",
                                    items = completedList,
                                    onSeeAll = { viewModel.openCatalog("Anime Tamat", "status", "completed") },
                                    onSelect = { viewModel.openDetail(it.resolvedSlug) },
                                    onTooltip = { viewModel.openTooltip(it.resolvedSlug) }
                                )
                            }
                        }
                    }

                    if (filter == "Semua" || filter == "Film") {
                        val movies = state.movieList.ifEmpty { home?.resolvedMovies.orEmpty() }
                        if (movies.isNotEmpty()) {
                            item(key = "row_movie") {
                                NetflixCarouselRow(
                                    title = "Anime Movie Box Office",
                                    items = movies,
                                    onSeeAll = { viewModel.openCatalog("Anime Movie", "movie") },
                                    onSelect = { viewModel.openDetail(it.resolvedSlug) },
                                    onTooltip = { viewModel.openTooltip(it.resolvedSlug) }
                                )
                            }
                        }
                    }

                    if (filter == "Semua" || filter == "Batch") {
                        val batches = state.batchList.ifEmpty { home?.batch.orEmpty() }
                        if (batches.isNotEmpty()) {
                            item(key = "row_batch") {
                                NetflixCarouselRow(
                                    title = "Tamat & Paket Batch",
                                    items = batches,
                                    onSeeAll = { viewModel.openCatalog("Paket Batch Lengkap", "batch") },
                                    onSelect = { viewModel.openDetail(it.resolvedSlug) },
                                    onTooltip = { viewModel.openTooltip(it.resolvedSlug) }
                                )
                            }
                        }
                    }

                    if (filter == "Semua" || filter == "Donghua") {
                        if (state.donghuaList.isNotEmpty()) {
                            item(key = "row_donghua") {
                                NetflixCarouselRow(
                                    title = "Donghua Pilihan",
                                    items = state.donghuaList,
                                    onSeeAll = { viewModel.openCatalog("Donghua", "donghua") },
                                    onSelect = { viewModel.openDetail(it.resolvedSlug) },
                                    onTooltip = { viewModel.openTooltip(it.resolvedSlug) }
                                )
                            }
                        }
                    }

                    if (filter == "Semua" || filter == "Live Action") {
                        if (state.liveActionList.isNotEmpty()) {
                            item(key = "row_live_action") {
                                NetflixCarouselRow(
                                    title = "Adaptasi Live Action",
                                    items = state.liveActionList,
                                    onSeeAll = { viewModel.openCatalog("Live Action", "live-action") },
                                    onSelect = { viewModel.openDetail(it.resolvedSlug) },
                                    onTooltip = { viewModel.openTooltip(it.resolvedSlug) }
                                )
                            }
                        }
                    }

                    if (filter == "Semua" || filter == "Tokusatsu") {
                        if (state.tokusatsuList.isNotEmpty()) {
                            item(key = "row_tokusatsu") {
                                NetflixCarouselRow(
                                    title = "Tokusatsu & Hero",
                                    items = state.tokusatsuList,
                                    onSeeAll = { viewModel.openCatalog("Tokusatsu", "tokusatsu") },
                                    onSelect = { viewModel.openDetail(it.resolvedSlug) },
                                    onTooltip = { viewModel.openTooltip(it.resolvedSlug) }
                                )
                            }
                        }
                    }
                }

                NetflixTopHeader(
                    isScrolled = isScrolled,
                    onOpenSearch = onOpenSearch,
                    onExitAnimeModule = onExitAnimeModule,
                    categoryChips = categoryPills,
                    selectedCategory = state.homeCategoryFilter,
                    onSelectCategory = { viewModel.setHomeCategoryFilter(it) }
                )
            }
        }
    }
}

@Composable
private fun NetflixBillboardHero(
    anime: AnimeCardItem,
    inMyList: Boolean,
    onPlay: () -> Unit,
    onToggleMyList: () -> Unit,
    onInfo: () -> Unit
) {
    val context = LocalContext.current
    val imageLoader = remember(context) { NetworkClient.imageLoader(context) }
    val heroRequest = remember(context, anime.bestBanner) {
        ImageRequest.Builder(context)
            .data(anime.bestBanner)
            .size(960, 1280)
            .crossfade(false)
            .build()
    }
    var isHeroLoaded by remember(anime.bestBanner) { mutableStateOf(false) }
    val heroAlpha by animateFloatAsState(
        targetValue = if (isHeroLoaded) 1f else 0f,
        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
        label = "anime_hero_crossfade"
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(510.dp)
            .padding(horizontal = 12.dp)
            .padding(top = 96.dp)
            .clip(RoundedCornerShape(24.dp))
            .border(0.6.dp, NetflixColors.HairlineBorder, RoundedCornerShape(24.dp))
    ) {
        AsyncImage(
            imageLoader = imageLoader,
            model = heroRequest,
            contentDescription = anime.title,
            contentScale = ContentScale.Crop,
            onSuccess = { isHeroLoaded = true },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = heroAlpha }
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color(0x33000000),
                        0.45f to Color(0x11000000),
                        0.75f to Color(0xCC000000),
                        1.0f to Color(0xF5000000)
                    )
                )
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                NetflixMonogramBadge(modifier = Modifier.size(18.dp))
                Text(
                    text = "SERIAL ANIME PILIHAN",
                    fontFamily = SFProFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    letterSpacing = 1.6.sp,
                    color = NetflixColors.TextSecondary
                )
            }

            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = anime.title ?: "Anime Pilihan",
                fontFamily = SFProFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 24.sp,
                lineHeight = 28.sp,
                color = NetflixColors.TextPrimary,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(6.dp))
            val genreLabels = anime.genres.orEmpty().mapNotNull { it.name }.take(4)
            if (genreLabels.isNotEmpty()) {
                Text(
                    text = genreLabels.joinToString("  •  "),
                    fontFamily = SFProFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    color = NetflixColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White)
                        .iosSpringClickable(pressedScale = 0.94f, onClick = onPlay)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = Color.Black,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Putar",
                        fontFamily = SFProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = Color.Black
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0x33FFFFFF))
                        .border(0.6.dp, NetflixColors.HairlineBorder, RoundedCornerShape(16.dp))
                        .iosSpringClickable(pressedScale = 0.94f, onClick = onToggleMyList)
                ) {
                    Icon(
                        imageVector = if (inMyList) Icons.Rounded.Check else Icons.Rounded.Add,
                        contentDescription = "Daftar Saya",
                        tint = NetflixColors.TextPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = if (inMyList) "Tersimpan" else "Daftar Saya",
                        fontFamily = SFProFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        color = NetflixColors.TextPrimary
                    )
                }

                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0x33FFFFFF))
                        .border(0.6.dp, NetflixColors.HairlineBorder, RoundedCornerShape(16.dp))
                        .iosSpringClickable(pressedScale = 0.9f, onClick = onInfo),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = "Detail",
                        tint = NetflixColors.TextPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun NetflixContinueWatchingRow(
    items: List<ContinueWatchingItem>,
    onResume: (ContinueWatchingItem) -> Unit
) {
    val context = LocalContext.current
    val imageLoader = remember(context) { NetworkClient.imageLoader(context) }
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "Lanjutkan Menonton",
            fontFamily = SFProFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 17.sp,
            color = NetflixColors.TextPrimary,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        Spacer(modifier = Modifier.height(10.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(items, key = { "cw_${it.animeSlug}" }) { cw ->
                val posterRequest = remember(context, cw.posterUrl) {
                    ImageRequest.Builder(context)
                        .data(cw.posterUrl)
                        .size(480, 300)
                        .crossfade(120)
                        .build()
                }
                val tileShape = RoundedCornerShape(16.dp)
                Column(
                    modifier = Modifier
                        .width(156.dp)
                        .clip(tileShape)
                        .background(NetflixColors.SurfaceElevated)
                        .border(0.5.dp, NetflixColors.HairlineBorder, tileShape)
                        .iosSpringClickable(pressedScale = 0.95f) { onResume(cw) }
                ) {
                    Box(modifier = Modifier.fillMaxWidth().height(94.dp)) {
                        AsyncImage(
                            imageLoader = imageLoader,
                            model = posterRequest,
                            contentDescription = cw.animeTitle,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color(0xB3000000))
                                .border(1.2.dp, Color.White, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Lanjut", tint = Color.White)
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .background(NetflixColors.SurfaceHighlight)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(cw.progressFraction)
                                .fillMaxHeight()
                                .background(NetflixColors.Red)
                        )
                    }
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = cw.animeTitle,
                            fontFamily = SFProFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = NetflixColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = cw.episodeLabel,
                            fontFamily = SFProFontFamily,
                            fontSize = 10.sp,
                            color = NetflixColors.TextSecondary,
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
private fun NetflixCarouselRow(
    title: String,
    items: List<AnimeCardItem>,
    isTop10: Boolean = false,
    onSeeAll: () -> Unit,
    onSelect: (AnimeCardItem) -> Unit,
    onTooltip: (AnimeCardItem) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                fontFamily = SFProFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                color = NetflixColors.TextPrimary
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(CircleShape)
                    .iosSpringClickable(pressedScale = 0.92f, onClick = onSeeAll)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "Semua",
                    fontFamily = SFProFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = NetflixColors.TextSecondary
                )
                Spacer(modifier = Modifier.width(3.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForwardIos,
                    contentDescription = null,
                    tint = NetflixColors.TextSecondary,
                    modifier = Modifier.size(11.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            itemsIndexed(items, key = { idx, item -> "${title}_${idx}_${item.resolvedSlug}" }) { index, anime ->
                NetflixPosterTile(
                    anime = anime,
                    rankNumber = if (isTop10) index + 1 else null,
                    onClick = { onSelect(anime) },
                    onQuickInfo = { onTooltip(anime) }
                )
            }
        }
    }
}

// ==================== TAB 2: BARU & POPULER (UPCOMING + SCHEDULE) ====================

@Composable
private fun NetflixNewAndHotTab(
    state: AnimeNetflixUiState,
    viewModel: AnimeViewModel,
    onOpenSearch: () -> Unit
) {
    var mode by remember { mutableIntStateOf(0) }
    val context = LocalContext.current
    val imageLoader = remember(context) { NetworkClient.imageLoader(context) }

    Column(modifier = Modifier.fillMaxSize().background(NetflixColors.Black)) {
        NetflixTopHeader(titleText = "Baru & Populer", onOpenSearch = onOpenSearch)

        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val segments = listOf(
                Pair("Segera Hadir", Icons.Rounded.LocalFireDepartment),
                Pair("Jadwal Rilis", Icons.Rounded.CalendarMonth)
            )
            segments.forEachIndexed { idx, (label, icon) ->
                val active = mode == idx
                val activeSeg = if (NetflixColors.isDarkTheme) Color.White else Color(0xFF111113)
                val pillColor by animateColorAsState(
                    targetValue = if (active) activeSeg else NetflixColors.SurfaceElevated,
                    animationSpec = spring(stiffness = Spring.StiffnessMedium),
                    label = "segment_bg"
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(pillColor)
                        .border(0.5.dp, if (active) activeSeg else NetflixColors.HairlineBorder, CircleShape)
                        .iosSpringClickable(pressedScale = 0.93f) { mode = idx }
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (active) (if (NetflixColors.isDarkTheme) Color.Black else Color.White) else NetflixColors.TextPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = label,
                        fontFamily = SFProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = if (active) (if (NetflixColors.isDarkTheme) Color.Black else Color.White) else NetflixColors.TextPrimary
                    )
                }
            }
        }

        if (mode == 0) {
            val list = state.upcomingList.ifEmpty { state.homeData?.upcoming.orEmpty() }
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                itemsIndexed(list, key = { idx, it -> "upc_${idx}_${it.resolvedSlug}" }) { _, item ->
                    val bannerRequest = remember(context, item.bestBanner) {
                        ImageRequest.Builder(context)
                            .data(item.bestBanner)
                            .size(900, 520)
                            .crossfade(140)
                            .build()
                    }
                    val cardShape = RoundedCornerShape(18.dp)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(cardShape)
                            .background(NetflixColors.Surface)
                            .border(0.5.dp, NetflixColors.HairlineBorder, cardShape)
                            .iosSpringClickable(pressedScale = 0.97f) { viewModel.openDetail(item.resolvedSlug) }
                    ) {
                        AsyncImage(
                            imageLoader = imageLoader,
                            model = bannerRequest,
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth().height(195.dp)
                        )
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = item.title ?: "Upcoming Anime",
                                    fontFamily = SFProFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 17.sp,
                                    color = NetflixColors.TextPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                val saved = viewModel.isInMyList(item.resolvedSlug)
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(NetflixColors.SurfaceElevated)
                                        .iosSpringClickable(pressedScale = 0.88f) { viewModel.toggleMyList(item) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (saved) Icons.Rounded.Check else Icons.Rounded.Add,
                                        contentDescription = "Ingatkan Saya",
                                        tint = NetflixColors.TextPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            item.synopsis?.takeIf { it.isNotBlank() }?.let { syn ->
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = syn,
                                    fontFamily = SFProFontFamily,
                                    fontSize = 13.sp,
                                    color = NetflixColors.TextSecondary,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        } else {
            val days = state.scheduleMap.keys.toList()
            if (days.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(days) { day ->
                        val active = day == state.selectedScheduleDay
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (active) NetflixColors.Red else NetflixColors.SurfaceElevated)
                                .iosSpringClickable(pressedScale = 0.92f) { viewModel.selectScheduleDay(day) }
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = day.uppercase(),
                                fontFamily = SFProFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = NetflixColors.TextPrimary
                            )
                        }
                    }
                }
            }

            val dayItems = state.scheduleMap[state.selectedScheduleDay].orEmpty()
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                itemsIndexed(dayItems, key = { idx, it -> "sch_${idx}_${it.resolvedSlug}" }) { _, anime ->
                    NetflixPosterTile(
                        anime = anime,
                        onClick = { viewModel.openDetail(anime.resolvedSlug) },
                        onQuickInfo = { viewModel.openTooltip(anime.resolvedSlug) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

// ==================== TAB 3: JELAJAH & MULTI-FILTER ====================

@Composable
private fun NetflixExploreTab(
    state: AnimeNetflixUiState,
    viewModel: AnimeViewModel,
    onOpenSearch: () -> Unit
) {
    val letters = remember { listOf("A","B","C","D","E","F","G","H","I","J","K","L","M","N","O","P","Q","R","S","T","U","V","W","X","Y","Z") }

    Column(modifier = Modifier.fillMaxSize().background(NetflixColors.Black)) {
        NetflixTopHeader(titleText = "Jelajah Katalog", onOpenSearch = onOpenSearch)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            item(key = "filter_bar") {
                val panelShape = RoundedCornerShape(18.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(panelShape)
                        .background(NetflixColors.Surface)
                        .border(0.5.dp, NetflixColors.HairlineBorder, panelShape)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Filter Lanjutan",
                            fontFamily = SFProFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = NetflixColors.TextPrimary
                        )
                        Text(
                            text = "Reset",
                            fontFamily = SFProFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = NetflixColors.Red,
                            modifier = Modifier
                                .clip(CircleShape)
                                .iosSpringClickable { viewModel.clearFilters() }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }

                    TaxonomySelectorRow(
                        label = "Genre",
                        items = state.genres,
                        selectedSlug = state.selectedGenre,
                        onSelect = { slug ->
                            viewModel.updateFilterAndFetch(genre = if (state.selectedGenre == slug) null else slug)
                        },
                        onDrill = { item ->
                            viewModel.openCatalog("Genre: ${item.displayName}", "genre", item.resolvedSlug)
                        }
                    )

                    TaxonomySelectorRow(
                        label = "Musim",
                        items = state.seasons,
                        selectedSlug = state.selectedSeason,
                        onSelect = { slug ->
                            viewModel.updateFilterAndFetch(season = if (state.selectedSeason == slug) null else slug)
                        },
                        onDrill = { item ->
                            viewModel.openCatalog("Musim: ${item.displayName}", "season", item.resolvedSlug)
                        }
                    )

                    TaxonomySelectorRow(
                        label = "Studio",
                        items = state.studios.take(25),
                        selectedSlug = state.selectedStudio,
                        onSelect = { slug ->
                            viewModel.updateFilterAndFetch(studio = if (state.selectedStudio == slug) null else slug)
                        },
                        onDrill = { item ->
                            viewModel.openCatalog("Studio: ${item.displayName}", "studio", item.resolvedSlug)
                        }
                    )

                    TaxonomySelectorRow(
                        label = "Status",
                        items = state.statuses,
                        selectedSlug = state.selectedStatus,
                        onSelect = { slug ->
                            viewModel.updateFilterAndFetch(status = if (state.selectedStatus == slug) null else slug)
                        },
                        onDrill = { item ->
                            viewModel.openCatalog("Status: ${item.displayName}", "status", item.resolvedSlug)
                        }
                    )

                    TaxonomySelectorRow(
                        label = "Tipe",
                        items = state.types,
                        selectedSlug = state.selectedType,
                        onSelect = { slug ->
                            viewModel.updateFilterAndFetch(type = if (state.selectedType == slug) null else slug)
                        },
                        onDrill = { item ->
                            viewModel.openCatalog("Tipe: ${item.displayName}", "type", item.resolvedSlug)
                        }
                    )

                    TaxonomySelectorRow(
                        label = "Urutkan",
                        items = state.orders,
                        selectedSlug = state.selectedOrder,
                        onSelect = { slug ->
                            viewModel.updateFilterAndFetch(order = if (state.selectedOrder == slug) null else slug)
                        },
                        onDrill = { item ->
                            viewModel.openCatalog("Urutan: ${item.displayName}", "order", item.resolvedSlug)
                        }
                    )
                }
            }

            if (state.isFiltering) {
                item(key = "filter_loading") {
                    Box(modifier = Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = NetflixColors.Red)
                    }
                }
            } else if (state.filteredResults.isNotEmpty()) {
                item(key = "filter_results_row") {
                    NetflixCarouselRow(
                        title = "Hasil Filter (${state.filteredResults.size})",
                        items = state.filteredResults,
                        onSeeAll = {},
                        onSelect = { viewModel.openDetail(it.resolvedSlug) },
                        onTooltip = { viewModel.openTooltip(it.resolvedSlug) }
                    )
                }
            }

            item(key = "az_index_section") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Direktori A - Z",
                            fontFamily = SFProFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = NetflixColors.TextPrimary
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(CircleShape)
                                .iosSpringClickable {
                                    viewModel.openCatalog("Direktori Huruf ${state.selectedAzLetter}", "az", state.selectedAzLetter)
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "Semua",
                                fontFamily = SFProFontFamily,
                                fontSize = 12.sp,
                                color = NetflixColors.TextSecondary
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowForwardIos,
                                contentDescription = null,
                                tint = NetflixColors.TextSecondary,
                                modifier = Modifier.size(11.dp)
                            )
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(letters) { letter ->
                            val active = letter == state.selectedAzLetter
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(if (active) NetflixColors.Red else NetflixColors.SurfaceElevated)
                                    .iosSpringClickable(pressedScale = 0.88f) { viewModel.selectAzLetter(letter) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = letter,
                                    fontFamily = SFProFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = NetflixColors.TextPrimary
                                )
                            }
                        }
                    }
                    if (state.azAnimeList.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            itemsIndexed(state.azAnimeList, key = { idx, it -> "az_${idx}_${it.resolvedSlug}" }) { _, anime ->
                                NetflixPosterTile(
                                    anime = anime,
                                    onClick = { viewModel.openDetail(anime.resolvedSlug) },
                                    onQuickInfo = { viewModel.openTooltip(anime.resolvedSlug) }
                                )
                            }
                        }
                    }
                }
            }

            if (state.allAnimeList.isNotEmpty()) {
                item(key = "all_list_row") {
                    NetflixCarouselRow(
                        title = "Katalog Lengkap Animekompi",
                        items = state.allAnimeList,
                        onSeeAll = { viewModel.openCatalog("Katalog Lengkap", "list") },
                        onSelect = { viewModel.openDetail(it.resolvedSlug) },
                        onTooltip = { viewModel.openTooltip(it.resolvedSlug) }
                    )
                }
            }
        }
    }
}

@Composable
private fun TaxonomySelectorRow(
    label: String,
    items: List<AnimeTaxonomyItem>,
    selectedSlug: String?,
    onSelect: (String) -> Unit,
    onDrill: (AnimeTaxonomyItem) -> Unit
) {
    if (items.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = label,
            fontFamily = SFProFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            color = NetflixColors.TextSecondary
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(items, key = { idx, it -> "${label}_${idx}_${it.resolvedSlug}" }) { _, item ->
                val slug = item.resolvedSlug
                val active = slug == selectedSlug
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (active) NetflixColors.Red else NetflixColors.SurfaceElevated)
                        .border(0.5.dp, NetflixColors.HairlineBorder, CircleShape)
                        .iosSpringClickable(pressedScale = 0.92f) { onSelect(slug) }
                        .padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp)
                ) {
                    Text(
                        text = item.displayName,
                        fontFamily = SFProFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                        color = NetflixColors.TextPrimary
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(NetflixColors.SurfaceElevated)
                            .iosSpringClickable(pressedScale = 0.85f) { onDrill(item) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.NorthEast,
                            contentDescription = "Buka Katalog",
                            tint = NetflixColors.TextPrimary,
                            modifier = Modifier.size(11.dp)
                        )
                    }
                }
            }
        }
    }
}

// ==================== TAB 4: DAFTAR SAYA ====================

@Composable
private fun NetflixMyListTab(
    state: AnimeNetflixUiState,
    viewModel: AnimeViewModel,
    onOpenSearch: () -> Unit,
    onExitAnimeModule: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().background(NetflixColors.Black)) {
        NetflixTopHeader(
            titleText = "Daftar Saya",
            onOpenSearch = onOpenSearch,
            onExitAnimeModule = onExitAnimeModule
        )

        if (state.myList.isEmpty() && state.continueWatching.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Text(
                    text = "Belum ada anime di Daftar Saya.\nTekan Daftar Saya pada serial favoritmu untuk menyimpannya di sini.",
                    fontFamily = SFProFontFamily,
                    fontSize = 14.sp,
                    color = NetflixColors.TextSecondary,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                if (state.continueWatching.isNotEmpty()) {
                    item(key = "mynetflix_cw") {
                        NetflixContinueWatchingRow(
                            items = state.continueWatching,
                            onResume = { cw ->
                                viewModel.playEpisode(
                                    AnimeEpisodeItem(slug = cw.episodeSlug, title = cw.episodeLabel),
                                    animeSlug = cw.animeSlug,
                                    animeTitle = cw.animeTitle
                                )
                            }
                        )
                    }
                }
                if (state.myList.isNotEmpty()) {
                    item(key = "mynetflix_saved_header") {
                        Text(
                            text = "Serial & Film Tersimpan (${state.myList.size})",
                            fontFamily = SFProFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            color = NetflixColors.TextPrimary
                        )
                    }
                    items(state.myList.chunked(3)) { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            rowItems.forEach { anime ->
                                NetflixPosterTile(
                                    anime = anime,
                                    onClick = { viewModel.openDetail(anime.resolvedSlug) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            repeat(3 - rowItems.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

// ==================== INSTANT SEARCH & SUGGEST OVERLAY ====================

@Composable
private fun NetflixSearchOverlay(
    state: AnimeNetflixUiState,
    onQueryChange: (String) -> Unit,
    onClose: () -> Unit,
    onSelectAnime: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NetflixColors.Black)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(NetflixColors.SurfaceElevated)
                .border(0.5.dp, NetflixColors.HairlineBorder, RoundedCornerShape(16.dp))
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .iosSpringClickable(pressedScale = 0.88f, onClick = onClose),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Tutup", tint = NetflixColors.TextPrimary, modifier = Modifier.size(18.dp))
            }
            BasicTextField(
                value = state.searchQuery,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(
                    fontFamily = SFProFontFamily,
                    fontSize = 15.sp,
                    color = NetflixColors.TextPrimary
                ),
                cursorBrush = SolidColor(NetflixColors.Red),
                decorationBox = { inner ->
                    Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                        if (state.searchQuery.isEmpty()) {
                            Text(
                                text = "Cari judul anime, movie, donghua...",
                                fontFamily = SFProFontFamily,
                                fontSize = 15.sp,
                                color = NetflixColors.TextMuted
                            )
                        }
                        inner()
                    }
                },
                modifier = Modifier.weight(1f)
            )
            if (state.searchQuery.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(NetflixColors.SurfaceHighlight)
                        .iosSpringClickable(pressedScale = 0.88f) { onQueryChange("") },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Hapus", tint = NetflixColors.TextSecondary, modifier = Modifier.size(16.dp))
                }
            }
        }

        if (state.searchSuggestions.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(state.searchSuggestions.take(8), key = { idx, it -> "sug_${idx}_${it.resolvedSlug}" }) { _, sug ->
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(NetflixColors.SurfaceElevated)
                            .border(0.5.dp, NetflixColors.HairlineBorder, CircleShape)
                            .iosSpringClickable(pressedScale = 0.93f) { onSelectAnime(sug.resolvedSlug) }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = sug.displayTitle,
                            fontFamily = SFProFontFamily,
                            fontSize = 12.sp,
                            color = NetflixColors.TextPrimary,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        if (state.isSearching) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = NetflixColors.Red)
            }
        } else {
            val density = LocalDensity.current
            var resultsVisible by remember { mutableStateOf(false) }
            LaunchedEffect(state.searchResults.isNotEmpty()) {
                resultsVisible = state.searchResults.isNotEmpty()
            }
            val gridAlpha by animateFloatAsState(
                targetValue = if (resultsVisible) 1f else 0f,
                animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                label = "anime_search_fade"
            )
            val gridSlideFraction by animateFloatAsState(
                targetValue = if (resultsVisible) 0f else 1f,
                animationSpec = spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow),
                label = "anime_search_slide"
            )
            val slidePx = with(density) { 20.dp.toPx() } * gridSlideFraction

            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = gridAlpha
                        translationY = slidePx
                    }
            ) {
                itemsIndexed(state.searchResults, key = { idx, it -> "sres_${idx}_${it.resolvedSlug}" }) { _, anime ->
                    NetflixPosterTile(
                        anime = anime,
                        onClick = { onSelectAnime(anime.resolvedSlug) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

// ==================== CATALOG GRID SCREEN ====================

@Composable
private fun NetflixCatalogScreen(
    state: AnimeNetflixUiState,
    onBack: () -> Unit,
    onAnimeClick: (String) -> Unit,
    onTooltipClick: (String) -> Unit,
    onLoadMore: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().background(NetflixColors.Black).statusBarsPadding()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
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
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali", tint = NetflixColors.TextPrimary, modifier = Modifier.size(18.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = state.catalogTitle,
                    fontFamily = SFProFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = NetflixColors.TextPrimary
                )
                state.genreDetail?.description?.takeIf { it.isNotBlank() }?.let { desc ->
                    Text(
                        text = desc,
                        fontFamily = SFProFontFamily,
                        fontSize = 12.sp,
                        color = NetflixColors.TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.weight(1f)
        ) {
            itemsIndexed(state.catalogItems, key = { idx, it -> "cat_${idx}_${it.resolvedSlug}" }) { _, anime ->
                NetflixPosterTile(
                    anime = anime,
                    onClick = { onAnimeClick(anime.resolvedSlug) },
                    onQuickInfo = { onTooltipClick(anime.resolvedSlug) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        if (state.catalogHasNext) {
            Box(
                modifier = Modifier
                    .padding(16.dp)
                    .fillMaxWidth()
                    .height(46.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(NetflixColors.SurfaceElevated)
                    .border(0.5.dp, NetflixColors.HairlineBorder, RoundedCornerShape(16.dp))
                    .iosSpringClickable(pressedScale = 0.96f, onClick = onLoadMore),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (state.isCatalogLoading) "Memuat..." else "Muat Halaman Berikutnya",
                    fontFamily = SFProFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    color = NetflixColors.TextPrimary
                )
            }
        }
    }
}

// ==================== TOOLTIP PREVIEW SHEET (/tooltip/:slug) ====================

@Composable
private fun NetflixTooltipModal(
    isLoading: Boolean,
    tooltip: com.jayra.app.data.AnimeTooltipData?,
    onDismiss: () -> Unit,
    onOpenDetail: (String) -> Unit
) {
    val context = LocalContext.current
    val imageLoader = remember(context) { NetworkClient.imageLoader(context) }
    val sheetShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xB8000000))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            ),
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(sheetShape)
                .background(NetflixColors.Surface)
                .border(0.5.dp, NetflixColors.HairlineBorder, sheetShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 14.dp)
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(38.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Color(0x44FFFFFF))
            )
            Spacer(modifier = Modifier.height(14.dp))

            if (isLoading || tooltip == null) {
                Box(modifier = Modifier.fillMaxWidth().height(140.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = NetflixColors.Red)
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    val tooltipPoster = tooltip.poster ?: tooltip.image
                    val tooltipRequest = remember(context, tooltipPoster) {
                        ImageRequest.Builder(context)
                            .data(tooltipPoster)
                            .size(300, 420)
                            .crossfade(120)
                            .build()
                    }
                    AsyncImage(
                        imageLoader = imageLoader,
                        model = tooltipRequest,
                        contentDescription = tooltip.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .width(90.dp)
                            .height(128.dp)
                            .clip(RoundedCornerShape(16.dp))
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = tooltip.title ?: "Info Cepat",
                                fontFamily = SFProFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = NetflixColors.TextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(NetflixColors.SurfaceElevated)
                                    .iosSpringClickable(pressedScale = 0.88f, onClick = onDismiss),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = "Tutup", tint = NetflixColors.TextSecondary, modifier = Modifier.size(16.dp))
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        val meta = listOfNotNull(
                            tooltip.year?.toString(),
                            tooltip.type,
                            tooltip.status?.uppercase(),
                            tooltip.rating?.let { "Skor $it" }
                        ).joinToString("  •  ")
                        if (meta.isNotBlank()) {
                            Text(
                                text = meta,
                                fontFamily = SFProFontFamily,
                                fontSize = 12.sp,
                                color = NetflixColors.MatchGreen,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = tooltip.synopsis ?: "Ketuk tombol di bawah untuk melihat daftar episode lengkap.",
                            fontFamily = SFProFontFamily,
                            fontSize = 12.sp,
                            color = NetflixColors.TextSecondary,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(NetflixColors.Red)
                        .iosSpringClickable(pressedScale = 0.96f) { onOpenDetail(tooltip.slug.orEmpty()) }
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = NetflixColors.TextPrimary)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Buka Halaman & Episode",
                        fontFamily = SFProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = NetflixColors.TextPrimary
                    )
                }
            }
        }
    }
}

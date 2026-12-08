package com.jayra.app.ui.winbu

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.jayra.app.data.WinbuItem
import com.jayra.app.ui.theme.SFProFontFamily

private val homeCategories = listOf(
    "home" to "Semua",
    "update" to "Update",
    "latest" to "Terbaru",
    "ongoing" to "Ongoing",
    "completed" to "Tamat",
    "populer" to "Populer",
    "animedonghua" to "Donghua",
    "film" to "Film",
    "series" to "Series",
    "tvshow" to "TV Show",
    "others" to "Lainnya"
)

@Composable
fun WinbuRootScreen(
    onExit: () -> Unit,
    viewModel: WinbuViewModel = viewModel()
) {
    var routeStack by remember { mutableStateOf<List<WinbuRoute>>(listOf(WinbuRoute.MainTabs)) }
    var selectedTab by rememberSaveable { mutableStateOf(WinbuTab.HOME) }
    val currentRoute = routeStack.lastOrNull() ?: WinbuRoute.MainTabs

    fun pushRoute(route: WinbuRoute) {
        when (route) {
            is WinbuRoute.Catalog -> viewModel.openCatalog(route.title, route.sourceKey, route.genreSlug)
            is WinbuRoute.Detail -> viewModel.loadDetail(route.id, route.kindHint)
            is WinbuRoute.Player -> viewModel.loadPlayer(route.episodeId, route.titleHint, route.isDirectFilm)
            WinbuRoute.MainTabs -> Unit
        }
        routeStack = routeStack + route
    }

    fun popRoute() {
        if (routeStack.size > 1) {
            routeStack = routeStack.dropLast(1)
        } else if (selectedTab != WinbuTab.HOME) {
            selectedTab = WinbuTab.HOME
        } else {
            onExit()
        }
    }

    fun openItem(item: WinbuItem) {
        if (item.resolvedId.isBlank()) return
        pushRoute(WinbuRoute.Detail(id = item.resolvedId, kindHint = item.resolvedType))
    }

    LaunchedEffect(selectedTab) {
        when (selectedTab) {
            WinbuTab.EXPLORE -> viewModel.ensureExploreLoaded()
            WinbuTab.SCHEDULE -> viewModel.ensureScheduleLoaded()
            else -> Unit
        }
    }

    BackHandler(enabled = true) { popRoute() }

    WinbuVidioTheme {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(WinbuColors.Background)
        ) {
            AnimatedContent(
                targetState = currentRoute,
                transitionSpec = {
                    fun rank(r: WinbuRoute) = when (r) {
                        WinbuRoute.MainTabs -> 0
                        is WinbuRoute.Catalog -> 1
                        is WinbuRoute.Detail -> 2
                        is WinbuRoute.Player -> 3
                    }
                    val forward = rank(targetState) >= rank(initialState)
                    val iosEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
                    val enter = slideInHorizontally(
                        animationSpec = tween(280, easing = iosEase)
                    ) { w -> if (forward) (w * 0.28f).toInt() else -(w * 0.14f).toInt() } +
                        fadeIn(tween(240, easing = iosEase))
                    val exit = slideOutHorizontally(
                        animationSpec = tween(260, easing = iosEase)
                    ) { w -> if (forward) -(w * 0.14f).toInt() else (w * 0.28f).toInt() } +
                        fadeOut(tween(200, easing = iosEase))
                    (enter togetherWith exit).using(SizeTransform(clip = false))
                },
                label = "winbu_route_transition"
            ) { route ->
                when (route) {
                    WinbuRoute.MainTabs -> {
                        Box(modifier = Modifier.fillMaxSize()) {
                            AnimatedContent(
                                targetState = selectedTab,
                                transitionSpec = {
                                    (fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                                        scaleIn(
                                            initialScale = 0.975f,
                                            animationSpec = spring(dampingRatio = 0.88f, stiffness = Spring.StiffnessMediumLow)
                                        )) togetherWith fadeOut(tween(140, easing = FastOutSlowInEasing))
                                },
                                label = "winbu_tab_transition"
                            ) { tab ->
                                when (tab) {
                                    WinbuTab.HOME -> WinbuHomeTab(
                                        viewModel = viewModel,
                                        onOpenSearch = { selectedTab = WinbuTab.EXPLORE },
                                        onExit = onExit,
                                        onOpenItem = ::openItem,
                                        onOpenCatalog = { title, key ->
                                            pushRoute(WinbuRoute.Catalog(title = title, sourceKey = key))
                                        }
                                    )
                                    WinbuTab.EXPLORE -> WinbuExploreTab(
                                        viewModel = viewModel,
                                        onOpenItem = ::openItem
                                    )
                                    WinbuTab.SCHEDULE -> WinbuScheduleTab(
                                        viewModel = viewModel,
                                        onOpenItem = ::openItem
                                    )
                                    WinbuTab.MY_LIST -> WinbuMyListTab(
                                        viewModel = viewModel,
                                        onOpenItem = ::openItem
                                    )
                                }
                            }

                            WinbuFloatingGlassNavBar(
                                selectedTab = selectedTab,
                                onSelectTab = { selectedTab = it },
                                modifier = Modifier.align(Alignment.BottomCenter)
                            )

                        }
                    }

                    is WinbuRoute.Catalog -> WinbuCatalogScreen(
                        viewModel = viewModel,
                        onBack = ::popRoute,
                        onOpenItem = ::openItem
                    )

                    is WinbuRoute.Detail -> Box(modifier = Modifier.fillMaxSize()) {
                        WinbuDetailScreen(
                            viewModel = viewModel,
                            onBack = ::popRoute,
                            onOpenGenre = { genre ->
                                pushRoute(
                                    WinbuRoute.Catalog(
                                        title = genre.displayName,
                                        sourceKey = "genre",
                                        genreSlug = genre.resolvedSlug
                                    )
                                )
                            },
                            onOpenItem = ::openItem,
                            onPlayEpisode = { epId, title, isFilm ->
                                pushRoute(
                                    WinbuRoute.Player(
                                        episodeId = epId,
                                        titleHint = title,
                                        parentId = route.id,
                                        parentKind = route.kindHint,
                                        isDirectFilm = isFilm
                                    )
                                )
                            }
                        )
                        val dState by viewModel.detailState.collectAsStateWithLifecycle()
                        val wHist by viewModel.history.collectAsStateWithLifecycle()
                        val epCount = dState.detail?.episodes?.size ?: 0
                        val durTxt = dState.detail?.info?.duration?.takeIf { it.isNotBlank() }
                        val countTxt = if (epCount > 0) "$epCount Eps${durTxt?.let { " • $it" }.orEmpty()}" else (durTxt ?: "Film")
                        com.jayra.app.ui.component.IosDynamicIslandDetail(
                            providerName = "Winbu",
                            title = dState.detail?.displayTitle ?: "Winbu",
                            hasWatchedOrRead = wHist.any { it.resolvedId == route.id },
                            isComic = false,
                            totalCountText = countTxt,
                            accentColor = WinbuColors.VidioRed,
                            modifier = Modifier.align(Alignment.TopCenter)
                        )
                    }

                    is WinbuRoute.Player -> Box(modifier = Modifier.fillMaxSize()) {
                        WinbuPlayerScreen(
                            viewModel = viewModel,
                            onBack = ::popRoute,
                            onSwitchEpisode = { newEpId, newTitle ->
                                viewModel.loadPlayer(newEpId, newTitle, isDirectFilm = false)
                            },
                            parentId = route.parentId
                        )
                        val pState by viewModel.playerState.collectAsStateWithLifecycle()
                        val prevId = pState.episodeData?.navigation?.prev?.validId
                        val nextId = pState.episodeData?.navigation?.next?.validId
                        com.jayra.app.ui.component.IosDynamicIslandPlayer(
                            providerName = "Winbu",
                            episodeLabel = pState.title.ifBlank { "Winbu" },
                            accentColor = WinbuColors.VidioRed,
                            hasPrev = !prevId.isNullOrBlank(),
                            hasNext = !nextId.isNullOrBlank(),
                            onPrev = { prevId?.let { viewModel.loadPlayer(it, pState.title, false) } },
                            onNext = { nextId?.let { viewModel.loadPlayer(it, pState.title, false) } },
                            modifier = Modifier.align(Alignment.TopCenter)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WinbuHomeTab(
    viewModel: WinbuViewModel,
    onOpenSearch: () -> Unit,
    onExit: () -> Unit,
    onOpenItem: (WinbuItem) -> Unit,
    onOpenCatalog: (title: String, sourceKey: String) -> Unit
) {
    val state by viewModel.homeState.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val savedList by viewModel.myList.collectAsStateWithLifecycle()
    val savedIds = remember(savedList) { savedList.map { it.resolvedId }.toSet() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WinbuColors.Background)
            .statusBarsPadding()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(WinbuColors.VidioRed, WinbuColors.VidioRedDark)
                            )
                        )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "Winbu",
                        fontFamily = SFProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        color = WinbuColors.TextPrimary
                    )
                    Text(
                        text = "Anime, Film & Series",
                        fontFamily = SFProFontFamily,
                        fontSize = 11.sp,
                        color = WinbuColors.TextMuted
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .winbuGlassSurface(cornerRadius = 20.dp, fillColor = WinbuColors.SurfaceElevated)
                        .winbuSpringClickable { WinbuColors.isDarkTheme = !WinbuColors.isDarkTheme }
                ) {
                    Icon(
                        imageVector = if (WinbuColors.isDarkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                        contentDescription = "Ganti Tema",
                        tint = WinbuColors.TextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .winbuGlassSurface(cornerRadius = 20.dp, fillColor = WinbuColors.SurfaceElevated)
                        .winbuSpringClickable(onClick = onOpenSearch)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "Cari",
                        tint = WinbuColors.TextPrimary,
                        modifier = Modifier.size(19.dp)
                    )
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .winbuGlassSurface(cornerRadius = 20.dp, fillColor = WinbuColors.SurfaceElevated)
                        .winbuSpringClickable(onClick = onExit)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Tutup Winbu",
                        tint = WinbuColors.TextPrimary,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(homeCategories, key = { it.first }) { (key, label) ->
                WinbuFilterChip(
                    label = label,
                    selected = state.selectedCategoryKey == key,
                    onClick = { viewModel.selectHomeCategory(key) }
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        if (state.selectedCategoryKey != "home") {
            val activeLabel = homeCategories.firstOrNull { it.first == state.selectedCategoryKey }?.second ?: "Katalog"
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                Text(
                    text = activeLabel,
                    fontFamily = SFProFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    color = WinbuColors.TextPrimary
                )
                Text(
                    text = "Lihat Halaman Penuh >",
                    fontFamily = SFProFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = WinbuColors.VidioRed,
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .winbuSpringClickable { onOpenCatalog(activeLabel, state.selectedCategoryKey) }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                )
            }
            WinbuPosterGridSection(
                items = state.categoryItems,
                isLoading = state.isCategoryLoading,
                isLoadingMore = false,
                hasNext = false,
                error = state.error,
                emptyMessage = "Belum ada item di kategori $activeLabel.",
                onRetry = { viewModel.selectHomeCategory(state.selectedCategoryKey) },
                onLoadMore = {},
                onOpenItem = onOpenItem,
                bottomPadding = 96.dp
            )
            return
        }

        val homeData = state.homeData
        when {
            state.isLoading && homeData == null -> {
                Column(
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                ) {
                    WinbuVidioShimmerBox(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(190.dp)
                            .clip(RoundedCornerShape(20.dp))
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        repeat(3) {
                            WinbuVidioShimmerBox(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(168.dp)
                                    .clip(RoundedCornerShape(14.dp))
                            )
                        }
                    }
                }
            }

            state.error != null && homeData == null -> {
                WinbuStateMessageBox(
                    message = state.error ?: "Gagal memuat beranda Winbu.",
                    actionLabel = "Muat Ulang",
                    onAction = { viewModel.loadHome(forceRefresh = true) }
                )
            }

            homeData != null -> {
                val heroItems = remember(homeData) {
                    (homeData.top10Anime.orEmpty().take(4) + homeData.top10Film.orEmpty().take(2))
                        .distinctBy { it.resolvedId }
                }
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 104.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (heroItems.isNotEmpty()) {
                        item(key = "hero_carousel") {
                            val pagerState = rememberPagerState(pageCount = { heroItems.size })
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                HorizontalPager(
                                    state = pagerState,
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    pageSpacing = 12.dp,
                                    modifier = Modifier.fillMaxWidth()
                                ) { page ->
                                    val hero = heroItems[page]
                                    WinbuHeroBannerCard(
                                        item = hero,
                                        isSaved = hero.resolvedId in savedIds,
                                        onPlay = { onOpenItem(hero) },
                                        onToggleSave = { viewModel.toggleBookmark(hero) }
                                    )
                                }
                                Row(
                                    horizontalArrangement = Arrangement.Center,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    repeat(heroItems.size) { idx ->
                                        val active = pagerState.currentPage == idx
                                        val dotW by animateDpAsState(
                                            targetValue = if (active) 20.dp else 6.dp,
                                            animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
                                            label = "hero_dot_w"
                                        )
                                        Box(
                                            modifier = Modifier
                                                .padding(horizontal = 3.dp)
                                                .height(5.dp)
                                                .width(dotW)
                                                .clip(CircleShape)
                                                .background(if (active) WinbuColors.VidioRed else Color(0x44FFFFFF))
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item(key = "vidio_shortcuts") {
                        val quickLinks = remember {
                            listOf(
                                "Populer" to "populer",
                                "Terbaru" to "latest",
                                "Ongoing" to "ongoing",
                                "Tamat" to "completed",
                                "Donghua" to "animedonghua",
                                "Film" to "film",
                                "Series" to "series"
                            )
                        }
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(quickLinks, key = { it.second }) { (label, key) ->
                                WinbuFilterChip(
                                    label = label,
                                    selected = false,
                                    onClick = { onOpenCatalog(label, key) }
                                )
                            }
                        }
                    }

                    if (history.isNotEmpty()) {
                        item(key = "history_rail") {
                            WinbuHorizontalRail(
                                title = "Terakhir Dilihat",
                                items = history,
                                onSeeAll = null,
                                onOpenItem = onOpenItem
                            )
                        }
                    }

                    if (!homeData.top10Anime.isNullOrEmpty()) {
                        item(key = "top10_anime") {
                            WinbuHorizontalRail(
                                title = "Top 10 Anime Hari Ini",
                                items = homeData.top10Anime,
                                ranked = true,
                                onSeeAll = { onOpenCatalog("Populer Anime", "populer") },
                                onOpenItem = onOpenItem
                            )
                        }
                    }

                    if (!homeData.latestAnime.isNullOrEmpty()) {
                        item(key = "latest_anime") {
                            WinbuHorizontalRail(
                                title = "Episode Terbaru",
                                items = homeData.latestAnime,
                                landscape = true,
                                onSeeAll = { onOpenCatalog("Terbaru", "latest") },
                                onOpenItem = onOpenItem
                            )
                        }
                    }

                    if (!homeData.top10Film.isNullOrEmpty()) {
                        item(key = "top10_film") {
                            WinbuHorizontalRail(
                                title = "Top 10 Film",
                                items = homeData.top10Film,
                                ranked = true,
                                onSeeAll = { onOpenCatalog("Film Pilihan", "film") },
                                onOpenItem = onOpenItem
                            )
                        }
                    }

                    if (!homeData.latestSeries.isNullOrEmpty()) {
                        item(key = "latest_series") {
                            WinbuHorizontalRail(
                                title = "Series Pilihan",
                                items = homeData.latestSeries,
                                onSeeAll = { onOpenCatalog("Series", "series") },
                                onOpenItem = onOpenItem
                            )
                        }
                    }

                    if (!homeData.latestFilm.isNullOrEmpty()) {
                        item(key = "latest_film") {
                            WinbuHorizontalRail(
                                title = "Film Terbaru",
                                items = homeData.latestFilm,
                                onSeeAll = { onOpenCatalog("Film Terbaru", "film") },
                                onOpenItem = onOpenItem
                            )
                        }
                    }

                    if (!homeData.tvShow.isNullOrEmpty()) {
                        item(key = "tv_show") {
                            WinbuHorizontalRail(
                                title = "TV Show",
                                items = homeData.tvShow,
                                onSeeAll = { onOpenCatalog("TV Show", "tvshow") },
                                onOpenItem = onOpenItem
                            )
                        }
                    }

                    if (state.donghuaRail.isNotEmpty()) {
                        item(key = "donghua_rail") {
                            WinbuHorizontalRail(
                                title = "Anime & Donghua",
                                items = state.donghuaRail,
                                onSeeAll = { onOpenCatalog("Anime & Donghua", "animedonghua") },
                                onOpenItem = onOpenItem
                            )
                        }
                    }

                    if (state.updateRail.isNotEmpty()) {
                        item(key = "update_rail") {
                            WinbuHorizontalRail(
                                title = "Baru Diperbarui",
                                items = state.updateRail,
                                landscape = true,
                                onSeeAll = { onOpenCatalog("Update Terbaru", "update") },
                                onOpenItem = onOpenItem
                            )
                        }
                    }

                    if (state.ongoingRail.isNotEmpty()) {
                        item(key = "ongoing_rail") {
                            WinbuHorizontalRail(
                                title = "Sedang Tayang",
                                items = state.ongoingRail,
                                onSeeAll = { onOpenCatalog("Ongoing", "ongoing") },
                                onOpenItem = onOpenItem
                            )
                        }
                    }

                    if (state.populerRail.isNotEmpty()) {
                        item(key = "populer_rail") {
                            WinbuHorizontalRail(
                                title = "Paling Populer",
                                items = state.populerRail,
                                onSeeAll = { onOpenCatalog("Populer", "populer") },
                                onOpenItem = onOpenItem
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WinbuHeroBannerCard(
    item: WinbuItem,
    isSaved: Boolean,
    onPlay: () -> Unit,
    onToggleSave: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(420.dp)
            .clip(RoundedCornerShape(20.dp))
            .border(0.8.dp, WinbuColors.GlassBorderBright, RoundedCornerShape(22.dp))
            .winbuSpringClickable(pressedScale = 0.97f, onClick = onPlay)
    ) {
        WinbuPosterImage(
            url = item.bestImage,
            contentDescription = item.displayTitle,
            isHero = true,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color(0x220A0E17),
                        0.45f to Color(0x660A0E17),
                        1f to Color(0xF0080B12)
                    )
                )
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(12.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(WinbuColors.VidioRed)
                .padding(horizontal = 8.dp, vertical = 3.dp)
        ) {
            Text(
                text = "UNGGULAN",
                fontFamily = SFProFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                color = Color.White
            )
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Text(
                text = item.displayTitle,
                fontFamily = SFProFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White)
                        .winbuSpringClickable(onClick = onPlay)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = Color.Black,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Putar",
                        fontFamily = SFProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = Color.Black
                    )
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .winbuGlassSurface(cornerRadius = 10.dp, fillColor = Color(0x991A2234))
                        .winbuSpringClickable(onClick = onToggleSave)
                ) {
                    Icon(
                        imageVector = if (isSaved) Icons.Rounded.Bookmark else Icons.Outlined.BookmarkBorder,
                        contentDescription = "Simpan",
                        tint = if (isSaved) WinbuColors.VidioRed else Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun WinbuHorizontalRail(
    title: String,
    items: List<WinbuItem>,
    ranked: Boolean = false,
    landscape: Boolean = false,
    onSeeAll: (() -> Unit)?,
    onOpenItem: (WinbuItem) -> Unit
) {
    val uniqueItems = remember(items) { items.distinctBy { it.resolvedId.ifBlank { it.displayTitle } } }
    Column {
        WinbuSectionHeader(
            title = title,
            actionLabel = if (onSeeAll != null) "Semua" else null,
            onActionClick = onSeeAll
        )
        Spacer(modifier = Modifier.height(6.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(
                items = uniqueItems,
                key = { idx, item -> "${title}_${item.resolvedId}_$idx" }
            ) { index, item ->
                if (landscape) {
                    WinbuLandscapeEpisodeCard(
                        item = item,
                        onClick = { onOpenItem(item) }
                    )
                } else {
                    WinbuVidioPosterCard(
                        item = item,
                        rankNumber = if (ranked && index < 10) index + 1 else null,
                        onClick = { onOpenItem(item) }
                    )
                }
            }
        }
    }
}

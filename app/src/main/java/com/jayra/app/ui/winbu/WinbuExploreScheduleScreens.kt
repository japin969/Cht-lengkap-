package com.jayra.app.ui.winbu

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jayra.app.data.WinbuItem
import com.jayra.app.ui.theme.SFProFontFamily

private val exploreModes = listOf(
    "catalog" to "Katalog",
    "update" to "Update",
    "latest" to "Terbaru",
    "ongoing" to "Ongoing",
    "completed" to "Tamat",
    "populer" to "Populer",
    "animedonghua" to "Anime",
    "film" to "Film",
    "series" to "Series",
    "tvshow" to "TV Show",
    "others" to "Lainnya",
    "all-anime" to "A - Z",
    "all-anime-reverse" to "Z - A",
    "list" to "Daftar"
)

@Composable
fun WinbuExploreTab(
    viewModel: WinbuViewModel,
    onOpenItem: (WinbuItem) -> Unit
) {
    val state by viewModel.exploreState.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WinbuColors.Background)
            .statusBarsPadding()
    ) {
        Text(
            text = "Jelajah Winbu",
            fontFamily = SFProFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 24.sp,
            color = WinbuColors.TextPrimary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .height(46.dp)
                .winbuGlassSurface(cornerRadius = 14.dp, fillColor = WinbuColors.SurfaceElevated)
                .padding(horizontal = 12.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = "Cari",
                tint = WinbuColors.TextSecondary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Box(modifier = Modifier.weight(1f)) {
                if (state.query.isEmpty()) {
                    Text(
                        text = "Cari anime, film, series, donghua...",
                        fontFamily = SFProFontFamily,
                        fontSize = 14.sp,
                        color = WinbuColors.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = state.query,
                    onValueChange = { viewModel.updateSearchQuery(it) },
                    singleLine = true,
                    textStyle = TextStyle(
                        fontFamily = SFProFontFamily,
                        fontSize = 14.sp,
                        color = WinbuColors.TextPrimary
                    ),
                    cursorBrush = SolidColor(WinbuColors.VidioRed),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (state.query.isNotEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .winbuSpringClickable { viewModel.updateSearchQuery("") }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Hapus",
                        tint = WinbuColors.TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(exploreModes, key = { it.first }) { (key, label) ->
                val selected = state.selectedGenre == null && state.query.isBlank() && state.directoryMode == key
                WinbuFilterChip(
                    label = label,
                    selected = selected,
                    onClick = { viewModel.setExploreMode(key) }
                )
            }
        }

        if (state.genres.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(state.genres, key = { it.resolvedSlug }) { genre ->
                    val selected = state.selectedGenre?.resolvedSlug == genre.resolvedSlug
                    WinbuFilterChip(
                        label = genre.displayName,
                        selected = selected,
                        accentColor = WinbuColors.VidioCyan,
                        onClick = {
                            if (selected) viewModel.selectExploreGenre(null)
                            else viewModel.selectExploreGenre(genre)
                        }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        WinbuPosterGridSection(
            items = state.items,
            isLoading = state.isLoading,
            isLoadingMore = state.isLoadingMore,
            hasNext = state.pagination?.hasNext == true,
            error = state.error,
            emptyMessage = "Judul tidak ditemukan.",
            onRetry = { viewModel.setExploreMode(state.directoryMode) },
            onLoadMore = { viewModel.loadExploreNextPage() },
            onOpenItem = onOpenItem,
            bottomPadding = 96.dp
        )
    }
}

@Composable
fun WinbuScheduleTab(
    viewModel: WinbuViewModel,
    onOpenItem: (WinbuItem) -> Unit
) {
    val state by viewModel.scheduleState.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WinbuColors.Background)
            .statusBarsPadding()
    ) {
        Text(
            text = "Jadwal Rilis",
            fontFamily = SFProFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 24.sp,
            color = WinbuColors.TextPrimary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(state.availableDays, key = { it }) { day ->
                val label = day.replaceFirstChar { it.uppercase() }
                WinbuFilterChip(
                    label = label,
                    selected = state.selectedDay.equals(day, ignoreCase = true),
                    onClick = { viewModel.loadSchedule(day) }
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        WinbuPosterGridSection(
            items = state.items,
            isLoading = state.isLoading,
            isLoadingMore = false,
            hasNext = false,
            error = state.error,
            emptyMessage = "Belum ada jadwal untuk hari ${state.selectedDay.replaceFirstChar { it.uppercase() }}.",
            onRetry = { viewModel.loadSchedule(state.selectedDay) },
            onLoadMore = {},
            onOpenItem = onOpenItem,
            bottomPadding = 96.dp
        )
    }
}

@Composable
fun WinbuMyListTab(
    viewModel: WinbuViewModel,
    onOpenItem: (WinbuItem) -> Unit
) {
    val saved by viewModel.myList.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    var activeSegment by rememberSaveable { mutableIntStateOf(0) }
    val activeItems = if (activeSegment == 0) saved else history

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WinbuColors.Background)
            .statusBarsPadding()
    ) {
        Text(
            text = "Daftarku",
            fontFamily = SFProFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 24.sp,
            color = WinbuColors.TextPrimary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(WinbuColors.Surface)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf("Disimpan (${saved.size})", "Riwayat (${history.size})").forEachIndexed { idx, title ->
                val selected = activeSegment == idx
                val bg by animateColorAsState(
                    targetValue = if (selected) WinbuColors.VidioRed else Color.Transparent,
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    label = "seg_bg"
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(bg)
                        .winbuSpringClickable(pressedScale = 0.96f) { activeSegment = idx }
                ) {
                    Text(
                        text = title,
                        fontFamily = SFProFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = if (selected) Color.White else WinbuColors.TextSecondary
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        WinbuPosterGridSection(
            items = activeItems,
            isLoading = false,
            isLoadingMore = false,
            hasNext = false,
            error = null,
            emptyMessage = if (activeSegment == 0) "Belum ada tontonan yang disimpan." else "Riwayat tonton masih kosong.",
            onRetry = {},
            onLoadMore = {},
            onOpenItem = onOpenItem,
            bottomPadding = 96.dp
        )
    }
}

@Composable
fun WinbuCatalogScreen(
    viewModel: WinbuViewModel,
    onBack: () -> Unit,
    onOpenItem: (WinbuItem) -> Unit
) {
    val state by viewModel.catalogState.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WinbuColors.Background)
            .statusBarsPadding()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .winbuGlassSurface(cornerRadius = 22.dp, fillColor = WinbuColors.SurfaceElevated)
                    .winbuSpringClickable(onClick = onBack)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Kembali",
                    tint = WinbuColors.TextPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = state.title,
                    fontFamily = SFProFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    color = WinbuColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                state.pagination?.let { pg ->
                    Text(
                        text = "Halaman ${pg.currentPage ?: state.currentPage} dari ${pg.totalPages ?: "?"}",
                        fontFamily = SFProFontFamily,
                        fontSize = 12.sp,
                        color = WinbuColors.TextMuted
                    )
                }
            }
        }

        WinbuPosterGridSection(
            items = state.items,
            isLoading = state.isLoading,
            isLoadingMore = state.isLoadingMore,
            hasNext = state.pagination?.hasNext == true,
            error = state.error,
            emptyMessage = "Katalog masih kosong.",
            onRetry = { viewModel.openCatalog(state.title, state.sourceKey, state.genreSlug) },
            onLoadMore = { viewModel.loadCatalogNextPage() },
            onOpenItem = onOpenItem,
            bottomPadding = 24.dp
        )
    }
}

@Composable
fun WinbuFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    accentColor: Color = WinbuColors.VidioRed
) {
    val bg by animateColorAsState(
        targetValue = if (selected) accentColor else WinbuColors.SurfaceElevated,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "chip_bg"
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(17.dp))
            .background(bg)
            .border(
                width = 0.7.dp,
                color = if (selected) accentColor else WinbuColors.GlassBorderDim,
                shape = RoundedCornerShape(17.dp)
            )
            .winbuSpringClickable(pressedScale = 0.94f, onClick = onClick)
            .padding(horizontal = 14.dp)
    ) {
        Text(
            text = label,
            fontFamily = SFProFontFamily,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            fontSize = 13.sp,
            color = if (selected) Color.White else WinbuColors.TextSecondary,
            maxLines = 1
        )
    }
}

@Composable
fun WinbuPosterGridSection(
    items: List<WinbuItem>,
    isLoading: Boolean,
    isLoadingMore: Boolean,
    hasNext: Boolean,
    error: String?,
    emptyMessage: String,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenItem: (WinbuItem) -> Unit,
    bottomPadding: androidx.compose.ui.unit.Dp
) {
    when {
        isLoading && items.isEmpty() -> {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomPadding),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(9) { idx ->
                    WinbuVidioShimmerBox(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(0.68f)
                            .clip(RoundedCornerShape(14.dp))
                    )
                }
            }
        }
        error != null && items.isEmpty() -> {
            WinbuStateMessageBox(
                message = error,
                actionLabel = "Coba Lagi",
                onAction = onRetry
            )
        }
        items.isEmpty() -> {
            WinbuStateMessageBox(
                message = emptyMessage,
                actionLabel = null,
                onAction = null
            )
        }
        else -> {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = bottomPadding),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                itemsIndexed(
                    items = items,
                    key = { idx, item -> "grid_${idx}_${item.resolvedId}" }
                ) { _, item ->
                    WinbuVidioPosterCard(
                        item = item,
                        onClick = { onOpenItem(item) },
                        modifier = Modifier.fillMaxWidth(),
                        cardWidth = 120.dp
                    )
                }
                if (hasNext) {
                    item(span = { GridItemSpan(3) }) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp)
                                .height(46.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(WinbuColors.SurfaceElevated)
                                .border(0.7.dp, WinbuColors.GlassBorderBright, RoundedCornerShape(14.dp))
                                .winbuSpringClickable(enabled = !isLoadingMore, onClick = onLoadMore)
                        ) {
                            Text(
                                text = if (isLoadingMore) "Memuat halaman berikutnya..." else "Muat Lebih Banyak",
                                fontFamily = SFProFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                color = WinbuColors.TextPrimary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun WinbuStateMessageBox(
    message: String,
    actionLabel: String?,
    onAction: (() -> Unit)?
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .winbuGlassSurface(cornerRadius = 20.dp, fillColor = WinbuColors.SurfaceElevated)
                .padding(22.dp)
        ) {
            Text(
                text = message,
                fontFamily = SFProFontFamily,
                fontSize = 14.sp,
                color = WinbuColors.TextSecondary,
                textAlign = TextAlign.Center
            )
            if (actionLabel != null && onAction != null) {
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(WinbuColors.VidioRed)
                        .winbuSpringClickable(onClick = onAction)
                        .padding(horizontal = 18.dp, vertical = 10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = actionLabel,
                        fontFamily = SFProFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = Color.White
                    )
                }
            }
        }
    }
}

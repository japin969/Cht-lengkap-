package com.jayra.app.ui.komik

import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.jayra.app.data.NetworkClient
import com.jayra.app.ui.component.IosDynamicIsland
import com.jayra.app.ui.theme.SFProFontFamily

private val ReaderWebtoonGreen = Color(0xFF00DC64)

@Composable
fun KomikReaderScreen(
    slug: String,
    viewModel: KomikViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val isDark = isSystemInDarkTheme()
    val bg = if (isDark) Color(0xFF050507) else Color(0xFFFAFAFC)
    val barBg = if (isDark) Color(0xEE141418) else Color(0xEEFFFFFF)
    val label = if (isDark) Color.White else Color(0xFF111114)
    val border = if (isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.08f)

    var showControls by remember { mutableStateOf(true) }
    val listState = rememberLazyListState()

    LaunchedEffect(slug) {
        viewModel.loadChapter(slug)
    }

    LaunchedEffect(state.activeChapterSlug) {
        if (state.chapterPage != null) {
            listState.scrollToItem(0)
        }
    }

    val page = state.chapterPage
    val ctx = LocalContext.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { showControls = !showControls }
    ) {
        when {
            state.isReaderLoading -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = ReaderWebtoonGreen)
                }
            }
            !state.readerError.isNullOrBlank() -> {
                Column(modifier = Modifier.fillMaxSize().statusBarsPadding().padding(top = 64.dp)) {
                    WebtoonRawErrorCard(
                        title = "Error Reader Komik",
                        rawError = state.readerError.orEmpty(),
                        isDark = isDark,
                        onRetry = { viewModel.loadChapter(state.activeChapterSlug.ifBlank { slug }) }
                    )
                }
            }
            page != null -> {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 0.dp, bottom = 96.dp)
                ) {
                    itemsIndexed(page.images, key = { idx, url -> "p_${idx}_$url" }) { _, imgUrl ->
                        val req = remember(imgUrl) {
                            ImageRequest.Builder(ctx)
                                .data(imgUrl)
                                .size(1080, 3200)
                                .allowHardware(true)
                                .addHeader("Referer", "https://komiku.org/")
                                .addHeader("User-Agent", NetworkClient.BROWSER_UA)
                                .build()
                        }
                        AsyncImage(
                            model = req,
                            contentDescription = null,
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier.fillMaxWidth().wrapContentHeight()
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = showControls,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Back button
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .statusBarsPadding()
                        .padding(start = 12.dp, top = 6.dp)
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.6f))
                        .clickable { backDispatcher?.onBackPressed() }
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, tint = Color.White, modifier = Modifier.size(18.dp))
                }

                // iPhone Dynamic Island
                IosDynamicIsland(
                    providerName = "WEBTOON",
                    statusLabel = page?.chapterTitle ?: "Reading",
                    accentColor = ReaderWebtoonGreen,
                    onSearch = { backDispatcher?.onBackPressed() },
                    onExplore = { backDispatcher?.onBackPressed() },
                    onScheduleOrHot = { viewModel.loadChapter(state.activeChapterSlug.ifBlank { slug }) },
                    scheduleOrHotLabel = "Reload",
                    onMyList = { page?.prevSlug?.let { viewModel.loadChapter(it) } },
                    onExit = { backDispatcher?.onBackPressed() },
                    modifier = Modifier.align(Alignment.TopCenter)
                )

                // Floating iOS Bottom Prev / Next Chapter Bar
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(26.dp))
                        .background(barBg)
                        .border(0.6.dp, border, RoundedCornerShape(26.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    val hasPrev = !page?.prevSlug.isNullOrBlank()
                    val hasNext = !page?.nextSlug.isNullOrBlank()
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (hasPrev) ReaderWebtoonGreen.copy(alpha = 0.15f) else Color.Transparent)
                            .clickable(enabled = hasPrev) { page?.prevSlug?.let { viewModel.loadChapter(it) } }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, null, tint = if (hasPrev) ReaderWebtoonGreen else label.copy(alpha = 0.3f), modifier = Modifier.size(18.dp))
                        Text("Prev", fontFamily = SFProFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = if (hasPrev) label else label.copy(alpha = 0.3f))
                    }

                    Text(
                        text = page?.chapterTitle ?: "Reader",
                        fontFamily = SFProFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.5.sp,
                        color = label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (hasNext) ReaderWebtoonGreen else Color.Transparent)
                            .clickable(enabled = hasNext) { page?.nextSlug?.let { viewModel.loadChapter(it) } }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text("Next", fontFamily = SFProFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = if (hasNext) Color.Black else label.copy(alpha = 0.3f))
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = if (hasNext) Color.Black else label.copy(alpha = 0.3f), modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

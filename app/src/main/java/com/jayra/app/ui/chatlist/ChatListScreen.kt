package com.jayra.app.ui.chatlist

import android.content.Context
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.jayra.app.di.AppModule
import com.jayra.app.model.Chat
import com.jayra.app.model.ChatFilter
import com.jayra.app.model.ChatListUiState
import com.jayra.app.security.AccountSessionManager
import com.jayra.app.security.JayraSignalManager
import com.jayra.app.ui.ios.IosAlertDialog
import com.jayra.app.ui.ios.IosBannerData
import com.jayra.app.ui.ios.IosColors
import com.jayra.app.ui.ios.IosContextMenuItem
import com.jayra.app.ui.ios.IosContextMenuOverlay
import com.jayra.app.ui.ios.IosDialogTextField
import com.jayra.app.ui.ios.IosIcon
import com.jayra.app.ui.ios.IosMenuItem
import com.jayra.app.ui.ios.IosPullDownMenu
import com.jayra.app.ui.ios.IosSymbols
import com.jayra.app.ui.ios.IosText
import com.jayra.app.ui.ios.IosToastBanner
import com.jayra.app.ui.ios.iosRubberBandOverscroll
import com.jayra.app.ui.theme.iosBounceClickable
import com.jayra.app.ui.viewmodel.ChatListViewModel
import io.github.alexzhirkevich.cupertino.icons.CupertinoIcons
import io.github.alexzhirkevich.cupertino.icons.outlined.Ellipsis
import io.github.alexzhirkevich.cupertino.icons.outlined.Xmark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatListScreen(
    onChatClick: (String) -> Unit,
    onContactInfoClick: (String) -> Unit,
    onMyProfileClick: () -> Unit = {},
    onCallsClick: () -> Unit = {},
    onContactsClick: () -> Unit = {},
    onSearchClick: () -> Unit = {},
    onCreateGroupClick: () -> Unit = {},
    onSavedMessagesClick: () -> Unit = {},
    onCommunitiesClick: () -> Unit = {},
    onStoriesClick: () -> Unit = {},
    onAiClick: () -> Unit = {},
    onArchivedClick: () -> Unit = {},
    viewModel: ChatListViewModel = viewModel()
) {
    val isDark = IosColors.isDark
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val allActiveChats by viewModel.allActiveChats.collectAsStateWithLifecycle()
    val totalUnread by viewModel.totalUnreadCount.collectAsStateWithLifecycle()
    val unreadByFilter by viewModel.unreadByFilter.collectAsStateWithLifecycle()
    val filtersWithUnmuted by viewModel.filtersWithUnmutedUnread.collectAsStateWithLifecycle()
    val syncError by viewModel.errorMessage.collectAsStateWithLifecycle()
    val archivedChats by viewModel.archivedChats.collectAsStateWithLifecycle()
    val archivedUnread by viewModel.archivedUnreadCount.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedFilter by viewModel.selectedFilter.collectAsStateWithLifecycle()
    val lockedVaultUid by JayraSignalManager.lockedVaultUid.collectAsStateWithLifecycle()
    val activeUid by AccountSessionManager.activeUserId.collectAsStateWithLifecycle(initialValue = null)

    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val searchFocus = remember { FocusRequester() }

    val filters = ChatFilter.entries
    val pagerState = rememberPagerState(
        initialPage = filters.indexOf(selectedFilter).coerceAtLeast(0),
        pageCount = { filters.size }
    )
    val pageListStates = filters.map { rememberLazyListState() }
    val activeListState = pageListStates[pagerState.currentPage.coerceIn(0, filters.lastIndex)]

    // Persist hidden Archived folder state per account (ChatListItem.swift:1006-1016)
    val prefs = remember(context) { context.getSharedPreferences("jayra_chatlist_prefs", Context.MODE_PRIVATE) }
    val archivePrefKey = remember(activeUid) { "archive_hidden_${activeUid ?: "default"}" }
    var isArchiveHidden by remember(archivePrefKey) { mutableStateOf(prefs.getBoolean(archivePrefKey, false)) }
    var archivePulledReveal by remember { mutableStateOf(false) }
    var pullOverscrollPx by remember { mutableFloatStateOf(0f) }
    val pullThresholdPx = with(density) { 52.dp.toPx() }

    fun setArchiveHidden(hidden: Boolean) {
        isArchiveHidden = hidden
        prefs.edit().putBoolean(archivePrefKey, hidden).apply()
        if (hidden) archivePulledReveal = false
    }

    var showMenu by remember { mutableStateOf(false) }
    var isSelectionMode by remember { mutableStateOf(false) }
    val selectedChats = remember { mutableStateListOf<String>() }
    var openSwipeChatId by remember { mutableStateOf<String?>(null) }
    var showBulkDeleteConfirm by remember { mutableStateOf(false) }
    var isPaused by remember { mutableStateOf(false) }
    var searchActive by remember { mutableStateOf(false) }
    var toastBanner by remember { mutableStateOf<IosBannerData?>(null) }

    var contextChat by remember { mutableStateOf<Chat?>(null) }
    var contextAnchor by remember { mutableStateOf<Rect?>(null) }
    var singleDeleteTarget by remember { mutableStateOf<Chat?>(null) }
    var menuTab by remember { mutableStateOf<ChatFilter?>(null) }

    var recoveryInput by remember { mutableStateOf("") }
    var recoveryError by remember { mutableStateOf<String?>(null) }
    var recoveryBusy by remember { mutableStateOf(false) }
    var confirmVaultReset by remember { mutableStateOf(false) }

    // Sync pager <-> ViewModel selectedFilter bidirectionally
    LaunchedEffect(pagerState.currentPage) {
        val pageFilter = filters[pagerState.currentPage]
        if (selectedFilter != pageFilter) {
            openSwipeChatId = null
            viewModel.onFilterChange(pageFilter)
        }
    }
    LaunchedEffect(selectedFilter) {
        val target = filters.indexOf(selectedFilter)
        if (target >= 0 && pagerState.currentPage != target) {
            pagerState.animateScrollToPage(target, animationSpec = tween(260))
        }
    }

    // Back priority: ContextMenu -> Selection -> Search
    BackHandler(enabled = contextChat != null || isSelectionMode || searchActive) {
        when {
            contextChat != null -> contextChat = null
            isSelectionMode -> {
                isSelectionMode = false
                selectedChats.clear()
            }
            searchActive -> {
                searchActive = false
                viewModel.onSearchQueryChange("")
                focusManager.clearFocus(force = true)
                keyboardController?.hide()
            }
        }
    }

    LaunchedEffect(activeListState.isScrollInProgress, pagerState.isScrollInProgress) {
        if ((activeListState.isScrollInProgress || pagerState.isScrollInProgress) && openSwipeChatId != null) {
            openSwipeChatId = null
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> isPaused = true
                Lifecycle.Event.ON_RESUME -> isPaused = false
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(searchActive) {
        if (searchActive) {
            activeListState.animateScrollToItem(0)
            runCatching { searchFocus.requestFocus() }
        } else {
            runCatching { focusManager.clearFocus(force = true); keyboardController?.hide() }
        }
    }

    LaunchedEffect(Unit) {
        for (d in listOf(120L, 180L, 300L, 600L)) {
            delay(d)
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
    }

    val archivedPreview = remember(archivedChats) {
        archivedChats.take(3).joinToString(", ") { it.name.substringBefore(" ") }
    }
    val currentPageChats = remember(allActiveChats, selectedFilter, searchQuery) {
        filterChatsForTab(allActiveChats, selectedFilter, searchQuery)
    }
    val allSelected = currentPageChats.isNotEmpty() && selectedChats.size == currentPageChats.size
    val selectedChatObjects = remember(selectedChats.toList(), allActiveChats) {
        val idSet = selectedChats.toSet()
        allActiveChats.filter { it.id in idSet }
    }
    val shouldMarkRead = selectedChatObjects.any { it.unreadCount > 0 || (!it.isRead && !it.lastMessageIsOutgoing) }
    val shouldMute = selectedChatObjects.any { !it.isMuted }
    val shouldPin = selectedChatObjects.any { !it.isPinned }

    val navFadeStartPx = with(density) { 18.dp.toPx() }
    val navFadeEndPx = with(density) { 46.dp.toPx() }
    val dividerFadePx = with(density) { 10.dp.toPx() }
    val accent = TgChatListColors.accent(isDark)
    val listBg = TgChatListColors.listBg(isDark)

    val inlineTitleText = when {
        isSelectionMode -> "${selectedChats.size} dipilih"
        totalUnread > 0 -> "Chat ($totalUnread)"
        else -> "Chat"
    }

    LaunchedEffect(pageListStates[0].firstVisibleItemIndex, pagerState.currentPage, isArchiveHidden, archivePulledReveal) {
        if (archivePulledReveal && (pagerState.currentPage != 0 || pageListStates[0].firstVisibleItemIndex > 1)) {
            archivePulledReveal = false
        }
    }
    val pullRevealConnection = remember(isArchiveHidden, archivedChats.size, pagerState.currentPage) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput &&
                    pagerState.currentPage == 0 &&
                    isArchiveHidden &&
                    archivedChats.isNotEmpty() &&
                    available.y > 0f &&
                    activeListState.firstVisibleItemIndex == 0 &&
                    activeListState.firstVisibleItemScrollOffset == 0
                ) {
                    pullOverscrollPx += available.y
                    if (pullOverscrollPx >= pullThresholdPx && !archivePulledReveal) {
                        archivePulledReveal = true
                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    }
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                pullOverscrollPx = 0f
                return Velocity.Zero
            }
        }
    }

    // Subtle background scale when context menu is open (Telegram-iOS feel)
    val bgScale = remember { Animatable(1f) }
    LaunchedEffect(contextChat != null) {
        bgScale.animateTo(
            targetValue = if (contextChat != null) 0.968f else 1f,
            animationSpec = spring(dampingRatio = 0.86f, stiffness = 400f)
        )
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = bgScale.value
                    scaleY = bgScale.value
                }
                .background(listBg)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // ========== STICKY iOS NAV BAR (44dp exact) ==========
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .background(listBg)
                        .padding(horizontal = 16.dp)
                ) {
                    IosText(
                        text = if (isSelectionMode) "Batal" else "Edit",
                        fontSize = 17.sp,
                        color = accent,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .iosBounceClickable(scaleDown = 0.94f) {
                                if (isSelectionMode) {
                                    isSelectionMode = false
                                    selectedChats.clear()
                                } else {
                                    openSwipeChatId = null
                                    isSelectionMode = true
                                }
                            }
                            .padding(vertical = 4.dp)
                    )

                    IosText(
                        text = inlineTitleText,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TgChatListColors.title(isDark),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        tabular = true,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .graphicsLayer {
                                alpha = when {
                                    isSelectionMode -> 1f
                                    activeListState.firstVisibleItemIndex > 0 -> 1f
                                    else -> ((activeListState.firstVisibleItemScrollOffset - navFadeStartPx) / (navFadeEndPx - navFadeStartPx)).coerceIn(0f, 1f)
                                }
                            }
                            .iosBounceClickable(scaleDown = 0.96f, haptic = false) {
                                coroutineScope.launch { activeListState.animateScrollToItem(0) }
                            }
                    )

                    if (isSelectionMode) {
                        IosText(
                            text = if (allSelected) "Lepas" else "Semua",
                            fontSize = 17.sp,
                            color = accent,
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .iosBounceClickable(scaleDown = 0.94f) {
                                    selectedChats.clear()
                                    if (!allSelected) selectedChats.addAll(currentPageChats.map { it.id })
                                }
                                .padding(vertical = 4.dp)
                        )
                    } else {
                        // Clean 2-button Telegram-iOS right cluster (Compose + Menu)
                        Row(
                            modifier = Modifier.align(Alignment.CenterEnd),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            IosTopBarCircleButton(
                                icon = IosSymbols.ComposeSquare,
                                contentDescription = "Chat Baru",
                                iconSize = 17.dp,
                                onClick = onContactsClick
                            )
                            Box {
                                IosTopBarCircleButton(
                                    icon = CupertinoIcons.Default.Ellipsis,
                                    contentDescription = "Menu",
                                    iconSize = 18.dp,
                                    onClick = { showMenu = true }
                                )
                                IosPullDownMenu(
                                    expanded = showMenu,
                                    onDismissRequest = { showMenu = false },
                                    offsetY = 42.dp,
                                    items = listOf(
                                        IosMenuItem("Jayra AI", IosSymbols.Sparkles, onClick = onAiClick),
                                        IosMenuItem("Grup Baru", IosSymbols.PersonGroup, onClick = onCreateGroupClick),
                                        IosMenuItem("Pesan Berbintang", IosSymbols.Star, onClick = onSavedMessagesClick),
                                        IosMenuItem("Diarsipkan", IosSymbols.Archive, onClick = onArchivedClick),
                                        IosMenuItem("Pengaturan", IosSymbols.Gear, onClick = onMyProfileClick)
                                    )
                                )
                            }
                        }
                    }
                }

                // Hairline scroll-edge divider
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(with(LocalDensity.current) { 1f.toDp() })
                        .background(TgChatListColors.separator(isDark))
                        .graphicsLayer {
                            val off = if (activeListState.firstVisibleItemIndex > 0) dividerFadePx
                            else activeListState.firstVisibleItemScrollOffset.toFloat()
                            alpha = (off / dividerFadePx).coerceIn(0f, 1f)
                        }
                )

                // Large Title + Search Bar + Floating Folder Capsule
                if (!isSelectionMode) {
                    val hideLarge = activeListState.firstVisibleItemIndex > 0
                    val collapseFrac = if (hideLarge) 1f else (activeListState.firstVisibleItemScrollOffset / navFadeEndPx).coerceIn(0f, 1f)
                    AnimatedVisibility(visible = !hideLarge && !searchActive) {
                        IosText(
                            text = if (totalUnread > 0) "Chat ($totalUnread)" else "Chat",
                            fontSize = 34.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.4).sp,
                            color = TgChatListColors.title(isDark),
                            maxLines = 1,
                            tabular = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 6.dp)
                                .graphicsLayer {
                                    alpha = 1f - collapseFrac
                                    transformOrigin = TransformOrigin(0f, 0.5f)
                                }
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    JayraSearchBar(
                        query = searchQuery,
                        onQueryChange = viewModel::onSearchQueryChange,
                        enabled = searchActive,
                        focusRequester = searchFocus,
                        onActivate = { searchActive = true },
                        onSearchSubmit = {
                            focusManager.clearFocus(force = true)
                            keyboardController?.hide()
                            if (searchQuery.isBlank()) {
                                searchActive = false
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                    AnimatedVisibility(
                        visible = searchActive,
                        enter = fadeIn(tween(150)) + expandHorizontally(tween(180)),
                        exit = fadeOut(tween(120)) + shrinkHorizontally(tween(160))
                    ) {
                        IosText(
                            text = "Batal",
                            fontSize = 17.sp,
                            color = accent,
                            modifier = Modifier
                                .padding(start = 12.dp)
                                .iosBounceClickable(scaleDown = 0.94f, haptic = false) {
                                    viewModel.onSearchQueryChange("")
                                    searchActive = false
                                    focusManager.clearFocus(force = true)
                                    keyboardController?.hide()
                                }
                                .padding(vertical = 4.dp)
                        )
                    }
                }

                // Floating Capsule Folder Tabs (1:1 synced with HorizontalPager progress)
                val pagerProgress = pagerState.currentPage + pagerState.currentPageOffsetFraction
                FilterChipRow(
                    selectedFilter = filters[pagerState.currentPage],
                    onFilterSelected = { target ->
                        val idx = filters.indexOf(target)
                        if (idx >= 0) coroutineScope.launch { pagerState.animateScrollToPage(idx, animationSpec = spring(dampingRatio = 0.84f, stiffness = 380f)) }
                    },
                    counts = unreadByFilter,
                    unmutedFilters = filtersWithUnmuted,
                    pagerProgress = pagerProgress,
                    shortAllLabel = "Semua",
                    onTabLongPress = { menuTab = it },
                    modifier = Modifier.padding(top = 6.dp, bottom = 8.dp)
                )

                // Sync error banner
                if (!syncError.isNullOrBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFFEB5545).copy(alpha = 0.14f))
                            .border(0.5.dp, Color(0xFFEB5545).copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IosIcon(IosSymbols.ExclamationCircle, null, tint = Color(0xFFEB5545), modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        IosText("Sinkronisasi gagal: $syncError", fontSize = 13.sp, color = Color(0xFFEB5545), modifier = Modifier.weight(1f))
                        Spacer(Modifier.width(8.dp))
                        IosIcon(
                            imageVector = CupertinoIcons.Default.Xmark,
                            contentDescription = "Tutup",
                            tint = Color(0xFFEB5545),
                            modifier = Modifier
                                .size(15.dp)
                                .iosBounceClickable(scaleDown = 0.88f, haptic = false) { viewModel.clearError() }
                        )
                    }
                }

                // ========== LIVE FOLDER HORIZONTAL PAGER ==========
                HorizontalPager(
                    state = pagerState,
                    userScrollEnabled = openSwipeChatId == null && !isSelectionMode && !searchActive,
                    modifier = Modifier.weight(1f).fillMaxWidth()
                ) { pageIndex ->
                    val pageFilter = filters[pageIndex]
                    val pageState = pageListStates[pageIndex]
                    val pageChats = remember(allActiveChats, pageFilter, searchQuery) {
                        filterChatsForTab(allActiveChats, pageFilter, searchQuery)
                    }
                    val pageFiltered = searchQuery.isNotBlank() || pageFilter != ChatFilter.ALL
                    val showArchiveRow = pageFilter == ChatFilter.ALL &&
                        archivedChats.isNotEmpty() &&
                        searchQuery.isBlank() &&
                        !isSelectionMode &&
                        (!isArchiveHidden || archivePulledReveal)

                    when (val state = uiState) {
                        is ChatListUiState.Loading -> {
                            ShimmerChatList(itemCount = 8)
                        }
                        is ChatListUiState.Error -> {
                            Column(
                                modifier = Modifier.fillMaxSize().padding(horizontal = 32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                IosIcon(IosSymbols.ExclamationCircle, null, tint = Color(0xFFEB5545), modifier = Modifier.size(44.dp))
                                Spacer(Modifier.height(10.dp))
                                IosText(
                                    text = "Gagal memuat chat: ${state.message}",
                                    color = TgChatListColors.metaText(isDark),
                                    fontSize = 14.sp,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(14.dp))
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(Color(0xFF0088FF))
                                        .iosBounceClickable(scaleDown = 0.95f) { viewModel.onRetry() }
                                        .padding(horizontal = 18.dp, vertical = 9.dp)
                                ) {
                                    IosText("Coba Lagi", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                        else -> {
                            LazyColumn(
                                state = pageState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .then(if (pageFilter == ChatFilter.ALL) Modifier.nestedScroll(pullRevealConnection) else Modifier)
                                    .iosRubberBandOverscroll(),
                                contentPadding = PaddingValues(bottom = 116.dp)
                            ) {
                                if (showArchiveRow) {
                                    item(key = "archived_chats_folder") {
                                        AnimatedVisibility(
                                            visible = true,
                                            enter = expandVertically() + fadeIn(tween(140)),
                                            exit = shrinkVertically() + fadeOut(tween(120))
                                        ) {
                                            ArchivedFolderRow(
                                                count = archivedChats.size,
                                                unreadCount = archivedUnread,
                                                previewNames = archivedPreview,
                                                onClick = {
                                                    openSwipeChatId = null
                                                    archivePulledReveal = false
                                                    onArchivedClick()
                                                },
                                                onHide = {
                                                    val nextHidden = !isArchiveHidden
                                                    setArchiveHidden(nextHidden)
                                                    toastBanner = IosBannerData(
                                                        message = if (nextHidden) "Folder Diarsipkan disembunyikan (tarik ke bawah untuk melihat)" else "Folder Diarsipkan ditampilkan",
                                                        actionLabel = "Batal",
                                                        durationMillis = 3600L,
                                                        onAction = { setArchiveHidden(!nextHidden) }
                                                    )
                                                }
                                            )
                                        }
                                    }
                                }

                                if (pageChats.isEmpty()) {
                                    item(key = "empty_${pageFilter.name}") {
                                        EmptyState(
                                            isFiltered = pageFiltered,
                                            query = searchQuery,
                                            filterLabel = pageFilter.indonesianLabel(),
                                            onStartChat = onContactsClick,
                                            onResetFilters = {
                                                viewModel.onSearchQueryChange("")
                                                viewModel.onFilterChange(ChatFilter.ALL)
                                                searchActive = false
                                                focusManager.clearFocus(force = true)
                                                keyboardController?.hide()
                                            }
                                        )
                                    }
                                } else {
                                    items(
                                        items = pageChats,
                                        key = { "${pageFilter.name}_${it.id}" },
                                        contentType = { "chat_item" }
                                    ) { chat ->
                                        SwipeableChatRow(
                                            chat = chat,
                                            isSelectionMode = isSelectionMode,
                                            isSelected = selectedChats.contains(chat.id),
                                            isSwipeOpen = openSwipeChatId == chat.id,
                                            onSwipeOpenChange = { open ->
                                                openSwipeChatId = if (open) chat.id
                                                else if (openSwipeChatId == chat.id) null
                                                else openSwipeChatId
                                            },
                                            onClick = {
                                                if (openSwipeChatId != null && !isSelectionMode) {
                                                    openSwipeChatId = null
                                                } else if (isSelectionMode) {
                                                    if (selectedChats.contains(chat.id)) selectedChats.remove(chat.id)
                                                    else selectedChats.add(chat.id)
                                                } else {
                                                    onChatClick(chat.id)
                                                }
                                            },
                                            onLongPressMenu = {
                                                contextAnchor = null
                                                contextChat = chat
                                            },
                                            onLongPressBounds = { bounds ->
                                                contextAnchor = bounds
                                                contextChat = chat
                                            },
                                            onRequestDelete = { singleDeleteTarget = chat },
                                            onArchive = {
                                                viewModel.archiveChat(chat.id)
                                                toastBanner = IosBannerData(
                                                    message = "Chat diarsipkan",
                                                    actionLabel = "Batal",
                                                    durationMillis = 3600L,
                                                    onAction = { viewModel.onUnarchiveChat(chat.id) }
                                                )
                                            },
                                            onPin = { viewModel.togglePin(chat.id) },
                                            onMute = { viewModel.toggleMute(chat.id) },
                                            onMarkReadToggle = {
                                                val unread = chat.unreadCount > 0 || (!chat.isRead && !chat.lastMessageIsOutgoing)
                                                if (unread) viewModel.onMarkAsRead(chat.id)
                                                else viewModel.onMarkAsUnread(chat.id)
                                            },
                                            modifier = Modifier.animateItem()
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // ========== SMART SELECTION ACTION BAR (No-blur glass) ==========
            AnimatedVisibility(
                visible = isSelectionMode,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp, bottom = 92.dp),
                enter = slideInVertically(
                    initialOffsetY = { it },
                    animationSpec = spring(dampingRatio = 0.82f, stiffness = 390f)
                ) + fadeIn(tween(180)),
                exit = slideOutVertically(targetOffsetY = { it }, animationSpec = tween(160)) + fadeOut(tween(140))
            ) {
                val barBg = if (isDark) Color(0xEC1C1C1D) else Color(0xF5F7F7F9)
                val barBorder = if (isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.08f)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(60.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(barBg)
                        .border(0.5.dp, barBorder, RoundedCornerShape(22.dp))
                        .padding(horizontal = 6.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val canArchiveSel = selectedChats.isNotEmpty() && selectedChatObjects.none { it.id == "777000" || it.id.contains("saved", ignoreCase = true) }
                    if (selectedChats.isEmpty()) {
                        val hasUnreadTab = currentPageChats.any { it.unreadCount > 0 || (!it.isRead && !it.lastMessageIsOutgoing) }
                        IosText(
                            text = "Baca Semua", fontSize = 15.sp, fontWeight = FontWeight.Medium,
                            color = if (hasUnreadTab) accent else TgChatListColors.metaText(isDark),
                            modifier = Modifier.then(if (hasUnreadTab) Modifier.iosBounceClickable(scaleDown = 0.94f) {
                                currentPageChats.filter { it.unreadCount > 0 || (!it.isRead && !it.lastMessageIsOutgoing) }.forEach { viewModel.onMarkAsRead(it.id) }
                                isSelectionMode = false
                            } else Modifier).padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                        IosText("Arsip", fontSize = 15.sp, color = TgChatListColors.metaText(isDark).copy(alpha = 0.45f), modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp))
                        IosText("Hapus", fontSize = 15.sp, color = Color(0xFFEB5545).copy(alpha = 0.40f), modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp))
                    } else {
                    if (canArchiveSel) ActionBarItem(IosSymbols.Archive, "Arsip") {
                        val snapshot = selectedChats.toList()
                        snapshot.forEach { viewModel.archiveChat(it) }
                        selectedChats.clear()
                        isSelectionMode = false
                        toastBanner = IosBannerData(
                            message = "${snapshot.size} chat diarsipkan",
                            actionLabel = "Batal",
                            durationMillis = 3600L,
                            onAction = { snapshot.forEach { viewModel.onUnarchiveChat(it) } }
                        )
                    }
                    ActionBarItem(
                        icon = if (shouldMute) IosSymbols.BellSlash else IosSymbols.Bell,
                        label = if (shouldMute) "Bisukan" else "Bunyi"
                    ) {
                        selectedChatObjects.filter { it.isMuted != shouldMute }.forEach { viewModel.toggleMute(it.id) }
                        selectedChats.clear()
                        isSelectionMode = false
                    }
                    ActionBarItem(
                        icon = if (shouldPin) IosSymbols.Pin else IosSymbols.PinFill,
                        label = if (shouldPin) "Pin" else "Lepas"
                    ) {
                        selectedChatObjects.filter { it.isPinned != shouldPin }.forEach { viewModel.togglePin(it.id) }
                        selectedChats.clear()
                        isSelectionMode = false
                    }
                    ActionBarItem(
                        icon = if (shouldMarkRead) IosSymbols.EnvelopeOpen else IosSymbols.Bubble,
                        label = if (shouldMarkRead) "Dibaca" else "Belum"
                    ) {
                        selectedChatObjects.forEach { c ->
                            if (shouldMarkRead) viewModel.onMarkAsRead(c.id) else viewModel.onMarkAsUnread(c.id)
                        }
                        selectedChats.clear()
                        isSelectionMode = false
                    }
                    ActionBarItem(IosSymbols.Trash, "Hapus", isDestructive = true) {
                        showBulkDeleteConfirm = true
                    }
                    }
                }
            }

            IosToastBanner(
                data = toastBanner,
                onDismiss = { toastBanner = null },
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 92.dp)
            )
        }

        // ========== ROW-ANCHORED LIQUID GLASS CONTEXT MENU (Hold & Drag) ==========
        val menuChat = contextChat
        IosContextMenuOverlay(
            visible = menuChat != null,
            anchorBoundsInRoot = contextAnchor,
            onDismiss = { contextChat = null },
            items = if (menuChat == null) emptyList() else buildList {
                val isUnread = menuChat.unreadCount > 0 || (!menuChat.isRead && !menuChat.lastMessageIsOutgoing)
                add(IosContextMenuItem(if (isUnread) "Tandai Dibaca" else "Tandai Belum Dibaca", if (isUnread) IosSymbols.EnvelopeOpen else IosSymbols.Bubble) {
                    if (isUnread) viewModel.onMarkAsRead(menuChat.id) else viewModel.onMarkAsUnread(menuChat.id)
                })
                add(IosContextMenuItem(if (menuChat.isPinned) "Lepaskan Sematan" else "Sematkan", if (menuChat.isPinned) IosSymbols.PinFill else IosSymbols.Pin) {
                    viewModel.togglePin(menuChat.id)
                })
                add(IosContextMenuItem(if (menuChat.isMuted) "Bunyikan" else "Bisukan", if (menuChat.isMuted) IosSymbols.Bell else IosSymbols.BellSlash) {
                    viewModel.toggleMute(menuChat.id)
                })
                add(IosContextMenuItem(if (menuChat.isFavorite) "Hapus Favorit" else "Tambah Favorit", if (menuChat.isFavorite) IosSymbols.StarFill else IosSymbols.Star) {
                    viewModel.toggleFavorite(menuChat.id)
                })
                add(IosContextMenuItem("Info Kontak", IosSymbols.InfoCircle) {
                    onContactInfoClick(menuChat.id)
                })
                add(IosContextMenuItem("Pilih Chat", IosSymbols.Checklist) {
                    isSelectionMode = true
                    selectedChats.clear()
                    selectedChats.add(menuChat.id)
                })
                add(IosContextMenuItem("Arsipkan", IosSymbols.Archive) {
                    viewModel.archiveChat(menuChat.id)
                    toastBanner = IosBannerData(
                        message = "Chat diarsipkan",
                        actionLabel = "Batal",
                        durationMillis = 3600L,
                        onAction = { viewModel.onUnarchiveChat(menuChat.id) }
                    )
                })
                add(IosContextMenuItem("Hapus", IosSymbols.Trash, isDestructive = true) {
                    singleDeleteTarget = menuChat
                })
            },
            preview = menuChat?.let { c ->
                {
                    ChatRowContent(
                        chat = c,
                        isSelectionMode = false,
                        isSelected = false,
                        onClick = {},
                        onLongPress = {},
                        isPreview = true
                    )
                }
            }
        )

        val tabMenu = menuTab
        IosContextMenuOverlay(
            visible = tabMenu != null,
            anchorBoundsInRoot = null,
            onDismiss = { menuTab = null },
            preview = null,
            items = if (tabMenu == null) emptyList() else buildList {
                val tc = filterChatsForTab(allActiveChats, tabMenu, "")
                val uc = tc.filter { it.unreadCount > 0 || (!it.isRead && !it.lastMessageIsOutgoing) }
                val allMuted = tc.isNotEmpty() && tc.all { it.isMuted }
                if (uc.isNotEmpty()) add(IosContextMenuItem("Tandai Semua Dibaca", IosSymbols.EnvelopeOpen) { uc.forEach { viewModel.onMarkAsRead(it.id) } })
                if (tc.isNotEmpty()) {
                    add(IosContextMenuItem(if (allMuted) "Bunyikan Semua" else "Bisukan Semua", if (allMuted) IosSymbols.Bell else IosSymbols.BellSlash) {
                        tc.filter { it.isMuted == allMuted }.forEach { viewModel.toggleMute(it.id) }
                    })
                    add(IosContextMenuItem("Pilih Chat", IosSymbols.Checklist) {
                        val idx = filters.indexOf(tabMenu)
                        if (idx >= 0) coroutineScope.launch { pagerState.scrollToPage(idx) }
                        isSelectionMode = true; selectedChats.clear()
                    })
                }
            }
        )
        // Single delete confirmation
        val delOne = singleDeleteTarget
        IosAlertDialog(
            visible = delOne != null,
            title = "Hapus chat ini?",
            message = delOne?.let { "Chat \"${it.name}\" akan dihapus permanen." }.orEmpty(),
            confirmLabel = "Hapus",
            isConfirmDestructive = true,
            onConfirm = {
                if (delOne != null) viewModel.deleteChat(delOne.id)
                singleDeleteTarget = null
            },
            onDismiss = { singleDeleteTarget = null }
        )

        // Bulk delete confirmation
        IosAlertDialog(
            visible = showBulkDeleteConfirm,
            title = "Hapus ${selectedChats.size} chat?",
            message = "Percakapan terpilih akan dihapus permanen.",
            confirmLabel = "Hapus",
            isConfirmDestructive = true,
            onConfirm = {
                selectedChats.toList().forEach { viewModel.deleteChat(it) }
                selectedChats.clear()
                isSelectionMode = false
                showBulkDeleteConfirm = false
            },
            onDismiss = { showBulkDeleteConfirm = false }
        )

        // Privacy veil when app moves to background
        if (isPaused) {
            Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.96f)))
        }

        // ========== E2EE VAULT RECOVERY (100% preserved logic) ==========
        val targetVaultUid = lockedVaultUid
        IosAlertDialog(
            visible = !targetVaultUid.isNullOrBlank(),
            title = "Pulihkan Riwayat E2EE",
            message = "Password akun berubah atau vault lama terkunci. Masukkan password lama atau Kunci Pemulihan E2EE untuk membuka pesan lama.",
            confirmLabel = if (recoveryBusy) "Memulihkan..." else "Pulihkan",
            confirmEnabled = !recoveryBusy && recoveryInput.isNotBlank(),
            dismissLabel = if (confirmVaultReset) "Konfirmasi Reset" else "Reset Vault",
            isDismissDestructive = true,
            dismissEnabled = !recoveryBusy,
            dismissable = false,
            maxWidth = 312.dp,
            onConfirm = {
                val uid = targetVaultUid ?: return@IosAlertDialog
                recoveryBusy = true
                coroutineScope.launch {
                    val db = AppModule.firestore
                    val ok = if (db != null) {
                        withContext(Dispatchers.IO) {
                            JayraSignalManager.unlockVaultWithRecovery(
                                context, uid, recoveryInput.trim(), null, db
                            ).also { unlocked ->
                                if (unlocked) AppModule.chatRepository.resyncAfterVaultUnlock()
                            }
                        }
                    } else false
                    recoveryBusy = false
                    if (!ok) {
                        recoveryError = "Password lama atau Kunci Pemulihan salah."
                    } else {
                        recoveryInput = ""
                        recoveryError = null
                        confirmVaultReset = false
                        toastBanner = IosBannerData(
                            message = "Riwayat chat terenkripsi dipulihkan",
                            isSuccess = true,
                            durationMillis = 2600L
                        )
                    }
                }
            },
            onDismiss = {
                val uid = targetVaultUid ?: return@IosAlertDialog
                if (!confirmVaultReset) {
                    confirmVaultReset = true
                } else {
                    recoveryBusy = true
                    coroutineScope.launch {
                        val db = AppModule.firestore
                        if (db != null) {
                            withContext(Dispatchers.IO) {
                                JayraSignalManager.resetLockedVault(context, uid, null, db)
                            }
                        }
                        recoveryBusy = false
                        confirmVaultReset = false
                    }
                }
            },
            content = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    IosDialogTextField(
                        value = recoveryInput,
                        onValueChange = {
                            recoveryInput = it
                            recoveryError = null
                        },
                        placeholder = "Password lama / Kunci Pemulihan",
                        enabled = !recoveryBusy
                    )
                    if (!recoveryError.isNullOrBlank()) {
                        IosText(
                            text = recoveryError!!,
                            color = Color(0xFFEB5545),
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (confirmVaultReset) {
                        IosText(
                            text = "Yakin reset? Pesan lama sebelum ini tidak bisa didekripsi lagi.",
                            color = Color(0xFFEB5545),
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center,
                            lineHeight = 16.sp,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        )
    }
}

private fun filterChatsForTab(chats: List<Chat>, filter: ChatFilter, query: String): List<Chat> {
    val byTab = when (filter) {
        ChatFilter.ALL -> chats
        ChatFilter.UNREAD -> chats.filter { it.unreadCount > 0 || (!it.isRead && !it.lastMessageIsOutgoing) }
        ChatFilter.FAVORITES -> chats.filter { it.isFavorite }
        ChatFilter.GROUPS -> chats.filter { it.isGroup }
        ChatFilter.CHANNELS -> chats.filter { it.isChannel }
        ChatFilter.DRAFTS -> chats.filter { it.hasDraft }
    }
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return byTab
    return byTab.filter {
        it.name.contains(trimmed, ignoreCase = true) ||
            it.lastMessage.contains(trimmed, ignoreCase = true) ||
            (it.hasDraft && it.draftText.contains(trimmed, ignoreCase = true))
    }
}

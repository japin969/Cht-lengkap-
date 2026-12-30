package com.jayra.app.ui.chatlist

import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.jayra.app.di.AppModule
import com.jayra.app.model.Chat
import com.jayra.app.model.ChatFilter
import com.jayra.app.model.ChatListUiState
import com.jayra.app.security.JayraSignalManager
import com.jayra.app.ui.ios.IosActionSheet
import com.jayra.app.ui.ios.IosActionSheetItemData
import com.jayra.app.ui.ios.IosAlertDialog
import com.jayra.app.ui.ios.IosBannerData
import com.jayra.app.security.EncryptedMediaHelper
import com.jayra.app.ui.ios.IosColors
import com.jayra.app.ui.ios.IosDialogTextField
import com.jayra.app.ui.ios.IosDivider
import com.jayra.app.ui.ios.IosIcon
import com.jayra.app.ui.ios.IosMenuItem
import com.jayra.app.ui.ios.IosMonogramAvatar
import com.jayra.app.ui.ios.IosPullDownMenu
import com.jayra.app.ui.ios.IosSymbols
import com.jayra.app.ui.ios.IosText
import com.jayra.app.ui.ios.IosToastBanner
import com.jayra.app.ui.ios.iosRubberBandOverscroll
import com.jayra.app.ui.theme.iosBounceClickable
import com.jayra.app.ui.viewmodel.ChatListViewModel
import io.github.alexzhirkevich.cupertino.icons.CupertinoIcons
import io.github.alexzhirkevich.cupertino.icons.outlined.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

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
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val syncError by viewModel.errorMessage.collectAsStateWithLifecycle()
    val archivedChats by viewModel.archivedChats.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedFilter by viewModel.selectedFilter.collectAsStateWithLifecycle()
    val lockedVaultUid by JayraSignalManager.lockedVaultUid.collectAsStateWithLifecycle()

    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current
    val density = LocalDensity.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val searchFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()

    var showMenu by remember { mutableStateOf(false) }
    var isSelectionMode by remember { mutableStateOf(false) }
    val selectedChats = remember { mutableStateListOf<String>() }
    var openSwipeChatId by remember { mutableStateOf<String?>(null) }
    var showBulkDeleteConfirm by remember { mutableStateOf(false) }
    var isPaused by remember { mutableStateOf(false) }
    var searchActive by remember { mutableStateOf(false) }
    var toastBanner by remember { mutableStateOf<IosBannerData?>(null) }

    var recoveryInput by remember { mutableStateOf("") }
    var recoveryError by remember { mutableStateOf<String?>(null) }
    var recoveryBusy by remember { mutableStateOf(false) }
    var confirmVaultReset by remember { mutableStateOf(false) }

    // Back closes selection mode or search cleanly before leaving screen
    BackHandler(enabled = isSelectionMode || searchActive) {
        when {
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

    // Close any open swipe tray while scrolling
    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress && openSwipeChatId != null) {
            openSwipeChatId = null
        }
    }

    // Privacy veil when app moves to background (WhatsApp / Telegram iOS style)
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
            listState.animateScrollToItem(0)
            runCatching { searchFocus.requestFocus() }
        }
    }

    LaunchedEffect(Unit) {
        for (d in listOf(120L, 180L, 300L, 600L)) {
            delay(d)
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
    }

    val visibleChats = (uiState as? ChatListUiState.Success)?.chats ?: emptyList()
    val totalUnread = remember(visibleChats) { visibleChats.count { it.unreadCount > 0 } }
    val archivedUnread = remember(archivedChats) { archivedChats.count { it.unreadCount > 0 } }
    val archivedPreview = remember(archivedChats) {
        archivedChats.take(3).joinToString(", ") { it.name.substringBefore(" ") }
    }
    val allSelected = visibleChats.isNotEmpty() && selectedChats.size == visibleChats.size
    val isFiltering = searchQuery.isNotBlank() || selectedFilter != ChatFilter.ALL
    val showArchivedFolder = archivedChats.isNotEmpty() && !isFiltering && !isSelectionMode

    val navFadeStartPx = with(density) { 18.dp.toPx() }
    val navFadeEndPx = with(density) { 46.dp.toPx() }
    val dividerFadePx = with(density) { 10.dp.toPx() }

    val inlineTitleText = when {
        isSelectionMode -> "${selectedChats.size} dipilih"
        totalUnread > 0 -> "Chat ($totalUnread)"
        else -> "Chat"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(IosColors.background)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // ========== STICKY iOS NAVIGATION BAR (44dp exact HIG) ==========
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .background(IosColors.background)
                    .padding(horizontal = 16.dp)
            ) {
                // Left action
                if (isSelectionMode) {
                    IosText(
                        text = "Batal",
                        fontSize = 17.sp,
                        color = IosColors.blue,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .iosBounceClickable(scaleDown = 0.94f) {
                                isSelectionMode = false
                                selectedChats.clear()
                            }
                            .padding(vertical = 4.dp)
                    )
                } else {
                    IosText(
                        text = "Edit",
                        fontSize = 17.sp,
                        color = IosColors.blue,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .iosBounceClickable(scaleDown = 0.94f) {
                                openSwipeChatId = null
                                isSelectionMode = true
                            }
                            .padding(vertical = 4.dp)
                    )
                }

                // Inline title fades in as large title scrolls away (layer phase = 0 recomp)
                IosText(
                    text = inlineTitleText,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = IosColors.label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    tabular = true,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .graphicsLayer {
                            alpha = when {
                                isSelectionMode -> 1f
                                listState.firstVisibleItemIndex > 0 -> 1f
                                else -> ((listState.firstVisibleItemScrollOffset - navFadeStartPx) / (navFadeEndPx - navFadeStartPx))
                                    .coerceIn(0f, 1f)
                            }
                        }
                        .iosBounceClickable(scaleDown = 0.96f, haptic = false) {
                            coroutineScope.launch { listState.animateScrollToItem(0) }
                        }
                )

                // Right actions
                if (isSelectionMode) {
                    IosText(
                        text = if (allSelected) "Lepas" else "Semua",
                        fontSize = 17.sp,
                        color = IosColors.blue,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .iosBounceClickable(scaleDown = 0.94f) {
                                if (allSelected) {
                                    selectedChats.clear()
                                } else {
                                    selectedChats.clear()
                                    selectedChats.addAll(visibleChats.map { it.id })
                                }
                            }
                            .padding(vertical = 4.dp)
                    )
                } else {
                    Row(
                        modifier = Modifier.align(Alignment.CenterEnd),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IosTopBarCircleButton(
                            icon = IosSymbols.Sparkles,
                            contentDescription = "Jayra AI",
                            iconSize = 16.dp,
                            onClick = onAiClick
                        )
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

            // Hairline scroll-edge divider fades in when scrolled
            IosDivider(
                modifier = Modifier.graphicsLayer {
                    val off = if (listState.firstVisibleItemIndex > 0) dividerFadePx
                    else listState.firstVisibleItemScrollOffset.toFloat()
                    alpha = (off / dividerFadePx).coerceIn(0f, 1f)
                }
            )

            // ========== UNIFIED SCROLLABLE FEED (Telegram x WA iOS) ==========
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .iosRubberBandOverscroll(),
                contentPadding = PaddingValues(bottom = 116.dp)
            ) {
                // Collapsible Large Title inside LazyColumn
                if (!isSelectionMode) {
                    item(key = "large_title") {
                        IosText(
                            text = if (totalUnread > 0) "Chat ($totalUnread)" else "Chat",
                            fontSize = 34.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.4).sp,
                            color = IosColors.label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            tabular = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 6.dp)
                                .graphicsLayer {
                                    alpha = if (listState.firstVisibleItemIndex > 0) 0f
                                    else (1f - (listState.firstVisibleItemScrollOffset / navFadeEndPx)).coerceIn(0f, 1f)
                                    transformOrigin = TransformOrigin(0f, 0.5f)
                                }
                        )
                    }
                }

                // Search bar + Filter chips
                item(key = "search_and_filters") {
                    Column(modifier = Modifier.fillMaxWidth()) {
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
                                    color = IosColors.blue,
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

                        FilterChipRow(
                            selectedFilter = selectedFilter,
                            onFilterSelected = viewModel::onFilterChange,
                            unreadCount = if (selectedFilter == ChatFilter.ALL) totalUnread else 0,
                            modifier = Modifier.padding(top = 4.dp, bottom = 6.dp)
                        )
                    }
                }

                if (!syncError.isNullOrBlank()) {
                    item(key = "sync_error_banner") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(IosColors.red.copy(alpha = 0.14f))
                                .border(0.5.dp, IosColors.red.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IosIcon(IosSymbols.ExclamationCircle, null, tint = IosColors.red, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            IosText(
                                text = "Sinkronisasi gagal: $syncError",
                                fontSize = 13.sp,
                                color = IosColors.red,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            IosIcon(
                                imageVector = CupertinoIcons.Default.Xmark,
                                contentDescription = "Tutup",
                                tint = IosColors.red,
                                modifier = Modifier
                                    .size(15.dp)
                                    .iosBounceClickable(scaleDown = 0.88f, haptic = false) {
                                        viewModel.clearError()
                                    }
                            )
                        }
                    }
                }

                when (val state = uiState) {
                    is ChatListUiState.Loading -> {
                        item(key = "shimmer_loading") {
                            ShimmerChatList(itemCount = 8)
                        }
                    }
                    is ChatListUiState.Empty -> {
                        item(key = "empty_state") {
                            EmptyState(
                                isFiltered = isFiltering,
                                query = searchQuery,
                                filterLabel = selectedFilter.indonesianLabel(),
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
                    }
                    is ChatListUiState.Error -> {
                        item(key = "error_state") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 32.dp, vertical = 72.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                IosIcon(IosSymbols.ExclamationCircle, null, tint = IosColors.red, modifier = Modifier.size(44.dp))
                                Spacer(Modifier.height(10.dp))
                                IosText(
                                    text = "Gagal memuat chat: ${state.message}",
                                    color = IosColors.secondaryLabel,
                                    fontSize = 14.sp,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(14.dp))
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(IosColors.blue)
                                        .iosBounceClickable(scaleDown = 0.95f) { viewModel.onRetry() }
                                        .padding(horizontal = 18.dp, vertical = 9.dp)
                                ) {
                                    IosText("Coba Lagi", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                    is ChatListUiState.Success -> {
                        if (showArchivedFolder) {
                            item(key = "archived_chats_folder") {
                                ArchivedFolderRow(
                                    count = archivedChats.size,
                                    unreadCount = archivedUnread,
                                    previewNames = archivedPreview,
                                    onClick = {
                                        openSwipeChatId = null
                                        onArchivedClick()
                                    }
                                )
                            }
                        }

                        items(
                            items = state.chats,
                            key = { it.id },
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
                                onDelete = { viewModel.deleteChat(chat.id) },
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
                                onToggleFavorite = { viewModel.toggleFavorite(chat.id) },
                                onMarkRead = { viewModel.onMarkAsRead(chat.id) },
                                onOpenInfo = { onContactInfoClick(chat.id) },
                                modifier = Modifier.animateItem()
                            )
                        }
                    }
                }
            }
        }

        // ========== SELECTION ACTION BAR (iOS floating matte) ==========
        AnimatedVisibility(
            visible = isSelectionMode && selectedChats.isNotEmpty(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(start = 14.dp, end = 14.dp, bottom = 92.dp),
            enter = slideInVertically(
                initialOffsetY = { it },
                animationSpec = spring(dampingRatio = 0.82f, stiffness = 390f)
            ) + fadeIn(tween(180)),
            exit = slideOutVertically(
                targetOffsetY = { it },
                animationSpec = tween(160)
            ) + fadeOut(tween(140))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(60.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(IosColors.surface)
                    .border(0.5.dp, IosColors.hairlineBorder, RoundedCornerShape(18.dp))
                    .padding(horizontal = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ActionBarItem(IosSymbols.Archive, "Arsip") {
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
                ActionBarItem(IosSymbols.BellSlash, "Bisukan") {
                    selectedChats.toList().forEach { viewModel.onMuteToggle(it) }
                    selectedChats.clear()
                    isSelectionMode = false
                }
                ActionBarItem(IosSymbols.Pin, "Pin") {
                    selectedChats.toList().forEach { viewModel.onPinToggle(it) }
                    selectedChats.clear()
                    isSelectionMode = false
                }
                ActionBarItem(IosSymbols.EnvelopeOpen, "Dibaca") {
                    selectedChats.toList().forEach { viewModel.onMarkAsRead(it) }
                    selectedChats.clear()
                    isSelectionMode = false
                }
                ActionBarItem(IosSymbols.Trash, "Hapus", isDestructive = true) {
                    showBulkDeleteConfirm = true
                }
            }
        }

        // ========== FLOATING iOS TOAST / UNDO BANNER ==========
        IosToastBanner(
            data = toastBanner,
            onDismiss = { toastBanner = null },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 92.dp)
        )

        // ========== PRIVACY SCREEN (App Background) ==========
        if (isPaused) {
            Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.96f)))
        }

        // ========== BULK DELETE CONFIRMATION ==========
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
                            color = IosColors.red,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (confirmVaultReset) {
                        IosText(
                            text = "Yakin reset? Pesan lama sebelum ini tidak bisa didekripsi lagi.",
                            color = IosColors.red,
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

@Composable
private fun ArchivedFolderRow(
    count: Int,
    unreadCount: Int,
    previewNames: String,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val highlight by animateColorAsState(
        targetValue = if (pressed) IosColors.pressHighlight else Color.Transparent,
        animationSpec = tween(100),
        label = "archived_folder_press"
    )
    Column(modifier = Modifier.fillMaxWidth().background(IosColors.background)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(highlight)
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    onClick = onClick
                )
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(IosColors.archiveTint),
                contentAlignment = Alignment.Center
            ) {
                IosIcon(
                    imageVector = IosSymbols.Archive,
                    contentDescription = "Diarsipkan",
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IosText(
                        text = "Diarsipkan",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = IosColors.label
                    )
                    IosText(
                        text = "$count chat",
                        fontSize = 13.sp,
                        color = IosColors.secondaryLabel,
                        tabular = true
                    )
                }
                Spacer(Modifier.height(3.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IosText(
                        text = previewNames.ifBlank { "Ketuk untuk melihat percakapan" },
                        fontSize = 15.sp,
                        color = IosColors.secondaryLabel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (unreadCount > 0) {
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minWidth = 20.dp)
                                .height(20.dp)
                                .clip(CircleShape)
                                .background(IosColors.gray)
                                .padding(horizontal = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            IosText(
                                text = if (unreadCount > 99) "99+" else unreadCount.toString(),
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                tabular = true
                            )
                        }
                    } else {
                        Spacer(Modifier.width(6.dp))
                        IosIcon(
                            imageVector = IosSymbols.ChevronRight,
                            contentDescription = null,
                            tint = IosColors.iconMuted,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }
        }
        IosDivider(startIndent = 84.dp)
    }
}

@Composable
private fun IosTopBarCircleButton(
    icon: ImageVector,
    contentDescription: String,
    iconSize: Dp,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(IosColors.pillBg)
            .border(0.5.dp, IosColors.hairlineBorder, CircleShape)
            .iosBounceClickable(scaleDown = 0.90f, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        IosIcon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = IosColors.blue,
            modifier = Modifier.size(iconSize)
        )
    }
}

@Composable
fun EmptyState(
    isFiltered: Boolean = false,
    query: String = "",
    filterLabel: String = "",
    onStartChat: () -> Unit,
    onResetFilters: () -> Unit = {}
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 88.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        IosIcon(
            imageVector = if (isFiltered) CupertinoIcons.Default.MagnifyingGlass else IosSymbols.Bubble,
            contentDescription = null,
            tint = IosColors.iconMuted,
            modifier = Modifier.size(50.dp)
        )
        Spacer(Modifier.height(14.dp))
        IosText(
            text = if (isFiltered) "Tidak ada hasil" else "Belum ada chat",
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            color = IosColors.label
        )
        Spacer(Modifier.height(4.dp))
        IosText(
            text = when {
                isFiltered && query.isNotBlank() -> "Tidak ditemukan chat untuk \"$query\""
                isFiltered -> "Tidak ada percakapan di filter $filterLabel"
                else -> "Mulai percakapan baru terenkripsi"
            },
            fontSize = 14.sp,
            color = IosColors.secondaryLabel,
            textAlign = TextAlign.Center,
            lineHeight = 19.sp
        )
        Spacer(Modifier.height(18.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(18.dp))
                .background(if (isFiltered) IosColors.pillBg else IosColors.blue)
                .iosBounceClickable(
                    scaleDown = 0.95f,
                    onClick = if (isFiltered) onResetFilters else onStartChat
                )
                .padding(horizontal = 20.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            IosText(
                text = if (isFiltered) "Reset Filter" else "Mulai Chat",
                color = if (isFiltered) IosColors.blue else Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun SwipeableChatRow(
    chat: Chat,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    isSwipeOpen: Boolean,
    onSwipeOpenChange: (Boolean) -> Unit,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    onArchive: () -> Unit,
    onPin: () -> Unit,
    onMute: () -> Unit,
    onToggleFavorite: () -> Unit,
    onMarkRead: () -> Unit,
    onOpenInfo: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var showSheet by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    val view = LocalView.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val offsetX = remember(chat.id) { Animatable(0f) }

    // Left tray: Dibaca + Pin (2 x 74dp = 148dp)
    // Right tray: Bisukan + Arsip + Hapus (3 x 74dp = 222dp)
    val slotWidth = 74.dp
    val leftTrayPx = with(density) { (slotWidth * 2).toPx() }
    val rightTrayPx = with(density) { (slotWidth * 3).toPx() }
    val leftTriggerPx = with(density) { 196.dp.toPx() }
    val rightTriggerPx = with(density) { 276.dp.toPx() }
    val snapSpec = remember { spring<Float>(dampingRatio = 0.85f, stiffness = 440f) }

    val latestArchive by rememberUpdatedState(onArchive)
    val latestPin by rememberUpdatedState(onPin)
    val latestMarkRead by rememberUpdatedState(onMarkRead)
    val latestHasUnread by rememberUpdatedState(chat.unreadCount > 0)
    val latestSelectionMode by rememberUpdatedState(isSelectionMode)

    // Recompose ONLY when crossing 0 (never per drag pixel)
    val revealSide by remember {
        derivedStateOf {
            when {
                offsetX.value > 0.5f -> 1
                offsetX.value < -0.5f -> -1
                else -> 0
            }
        }
    }

    LaunchedEffect(isSwipeOpen, isSelectionMode) {
        if ((!isSwipeOpen || isSelectionMode) && offsetX.value != 0f) {
            offsetX.animateTo(0f, snapSpec)
        }
    }

    fun closeRow() {
        scope.launch { offsetX.animateTo(0f, snapSpec) }
        onSwipeOpenChange(false)
    }

    Box(modifier = modifier.fillMaxWidth().clipToBounds()) {
        // ========== LEFT TRAY (Swipe Right -> Dibaca + Pin) ==========
        if (revealSide == 1) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(IosColors.indigo),
                contentAlignment = Alignment.CenterStart
            ) {
                Row(modifier = Modifier.fillMaxHeight()) {
                    SwipeTrayButton(
                        width = slotWidth,
                        bg = IosColors.blue,
                        icon = IosSymbols.EnvelopeOpen,
                        label = "Dibaca",
                        onClick = { closeRow(); onMarkRead() }
                    )
                    SwipeTrayButton(
                        width = slotWidth,
                        bg = IosColors.indigo,
                        icon = if (chat.isPinned) IosSymbols.PinFill else IosSymbols.Pin,
                        label = if (chat.isPinned) "Lepas" else "Pin",
                        modifier = Modifier.graphicsLayer {
                            val pop = if (offsetX.value >= leftTriggerPx) 1.18f else 1f
                            scaleX = pop
                            scaleY = pop
                        },
                        onClick = { closeRow(); onPin() }
                    )
                }
            }
        } else if (revealSide == -1) {
            // ========== RIGHT TRAY (Swipe Left -> Bisukan + Arsip + Hapus) ==========
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(IosColors.blue),
                contentAlignment = Alignment.CenterEnd
            ) {
                Row(modifier = Modifier.fillMaxHeight()) {
                    SwipeTrayButton(
                        width = slotWidth,
                        bg = IosColors.orange,
                        icon = if (chat.isMuted) IosSymbols.Bell else IosSymbols.BellSlash,
                        label = if (chat.isMuted) "Bunyi" else "Bisukan",
                        onClick = { closeRow(); onMute() }
                    )
                    SwipeTrayButton(
                        width = slotWidth,
                        bg = IosColors.blue,
                        icon = IosSymbols.Archive,
                        label = "Arsip",
                        modifier = Modifier.graphicsLayer {
                            val pop = if (offsetX.value <= -rightTriggerPx) 1.18f else 1f
                            scaleX = pop
                            scaleY = pop
                        },
                        onClick = { closeRow(); onArchive() }
                    )
                    SwipeTrayButton(
                        width = slotWidth,
                        bg = IosColors.red,
                        icon = IosSymbols.Trash,
                        label = "Hapus",
                        onClick = { closeRow(); showDeleteDialog = true }
                    )
                }
            }
        }

        // ========== FOREGROUND ROW (GPU translationX only) ==========
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { translationX = offsetX.value }
                .pointerInput(chat.id, isSelectionMode) {
                    if (latestSelectionMode) return@pointerInput
                    var thresholdHapticFired = false
                    detectHorizontalDragGestures(
                        onDragStart = {
                            thresholdHapticFired = false
                            onSwipeOpenChange(true)
                        },
                        onDragCancel = {
                            closeRow()
                        },
                        onDragEnd = {
                            val current = offsetX.value
                            when {
                                current >= leftTriggerPx -> {
                                    closeRow()
                                    if (latestHasUnread) latestMarkRead() else latestPin()
                                }
                                current <= -rightTriggerPx -> {
                                    closeRow()
                                    latestArchive()
                                }
                                current >= leftTrayPx * 0.42f -> {
                                    scope.launch { offsetX.animateTo(leftTrayPx, snapSpec) }
                                }
                                current <= -rightTrayPx * 0.36f -> {
                                    scope.launch { offsetX.animateTo(-rightTrayPx, snapSpec) }
                                }
                                else -> closeRow()
                            }
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            val raw = offsetX.value + dragAmount
                            val mapped = when {
                                raw > leftTrayPx -> leftTrayPx + (raw - leftTrayPx) * 0.34f
                                raw < -rightTrayPx -> -rightTrayPx + (raw + rightTrayPx) * 0.34f
                                else -> raw
                            }
                            val over = mapped >= leftTriggerPx || mapped <= -rightTriggerPx
                            if (!thresholdHapticFired && over) {
                                thresholdHapticFired = true
                                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                            } else if (thresholdHapticFired && !over) {
                                thresholdHapticFired = false
                            }
                            scope.launch { offsetX.snapTo(mapped) }
                        }
                    )
                }
        ) {
            ChatRowContent(
                chat = chat,
                isSelectionMode = isSelectionMode,
                isSelected = isSelected,
                onClick = {
                    if (offsetX.value != 0f) closeRow() else onClick()
                },
                onLongPress = {
                    if (offsetX.value != 0f) closeRow() else showSheet = true
                }
            )
        }
    }

    IosAlertDialog(
        visible = showDeleteDialog,
        title = "Hapus chat ini?",
        message = "Chat \"${chat.name}\" akan dihapus permanen.",
        confirmLabel = "Hapus",
        isConfirmDestructive = true,
        onConfirm = {
            onDelete()
            showDeleteDialog = false
        },
        onDismiss = { showDeleteDialog = false }
    )

    IosActionSheet(
        visible = showSheet,
        title = chat.name,
        subtitle = if (chat.isGroup) "Grup" else if (chat.isChannel) "Saluran" else null,
        onDismiss = { showSheet = false },
        items = listOf(
            IosActionSheetItemData(
                label = if (chat.isFavorite) "Hapus dari Favorit" else "Tambah ke Favorit",
                icon = if (chat.isFavorite) IosSymbols.StarFill else IosSymbols.Star,
                iconTint = IosColors.orange,
                onClick = onToggleFavorite
            ),
            IosActionSheetItemData(
                label = "Tandai Dibaca",
                icon = IosSymbols.EnvelopeOpen,
                onClick = onMarkRead
            ),
            IosActionSheetItemData(
                label = if (chat.isPinned) "Lepas Pin" else "Sematkan",
                icon = if (chat.isPinned) IosSymbols.PinFill else IosSymbols.Pin,
                onClick = onPin
            ),
            IosActionSheetItemData(
                label = if (chat.isMuted) "Bunyikan" else "Bisukan",
                icon = if (chat.isMuted) IosSymbols.Bell else IosSymbols.BellSlash,
                onClick = onMute
            ),
            IosActionSheetItemData(
                label = "Info Kontak",
                icon = IosSymbols.InfoCircle,
                onClick = onOpenInfo
            ),
            IosActionSheetItemData(
                label = "Arsipkan",
                icon = IosSymbols.Archive,
                onClick = onArchive
            ),
            IosActionSheetItemData(
                label = "Hapus",
                icon = IosSymbols.Trash,
                isDestructive = true,
                onClick = { showDeleteDialog = true }
            )
        )
    )
}

@Composable
private fun SwipeTrayButton(
    width: Dp,
    bg: Color,
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .width(width)
            .fillMaxHeight()
            .background(bg)
            .iosBounceClickable(scaleDown = 0.90f, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        IosIcon(imageVector = icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(3.dp))
        IosText(label, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatRowContent(
    chat: Chat,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongPress: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val rowBg by animateColorAsState(
        targetValue = when {
            isSelectionMode && isSelected -> IosColors.selectedRowBg
            isPressed -> IosColors.pressHighlight
            else -> Color.Transparent
        },
        animationSpec = tween(105),
        label = "row_bg"
    )
    val badgeColor = if (chat.isMuted) IosColors.gray else IosColors.blue
    val timeColor = if (chat.unreadCount > 0 && !chat.isMuted) IosColors.blue else IosColors.secondaryLabel

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(IosColors.background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(rowBg)
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        onClick()
                    },
                    onLongClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        if (!isSelectionMode) onLongPress()
                    }
                )
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left-slide selection checkbox (exact Telegram / WA iOS)
            AnimatedVisibility(
                visible = isSelectionMode,
                enter = expandHorizontally(spring(dampingRatio = 0.82f, stiffness = 420f)) + fadeIn(tween(130)),
                exit = shrinkHorizontally(tween(160)) + fadeOut(tween(110))
            ) {
                Box(
                    modifier = Modifier
                        .padding(end = 12.dp)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(if (isSelected) IosColors.blue else Color.Transparent)
                        .border(1.5.dp, if (isSelected) IosColors.blue else IosColors.iconMuted, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    if (isSelected) {
                        IosIcon(
                            imageVector = IosSymbols.Checkmark,
                            contentDescription = "Dipilih",
                            tint = Color.White,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }

            // Avatar + Online dot
            Box(modifier = Modifier.size(56.dp)) {
                Box(modifier = Modifier.size(56.dp).clip(CircleShape)) {
                    IosMonogramAvatar(name = chat.name, size = 56.dp, fontSize = 20.sp)
                    if (chat.avatarUrl.isNotBlank()) {
                        val req = remember(chat.avatarUrl) {
                            ImageRequest.Builder(context)
                                .data(chat.avatarUrl)
                                .crossfade(false)
                                .size(112)
                                .build()
                        }
                        AsyncImage(
                            model = req,
                            contentDescription = chat.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
                androidx.compose.animation.AnimatedVisibility(
                    visible = chat.isOnline,
                    modifier = Modifier.align(Alignment.BottomEnd).offset(x = 1.dp, y = 1.dp),
                    enter = fadeIn(tween(180)),
                    exit = fadeOut(tween(140))
                ) {
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(IosColors.background)
                            .padding(2.dp)
                            .clip(CircleShape)
                            .background(IosColors.green)
                    )
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                // Top line: Type badge + Name + Favorite/Pin/Mute + Timestamp
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (chat.isChannel) {
                            IosIcon(IosSymbols.Megaphone, null, tint = IosColors.secondaryLabel, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                        } else if (chat.isGroup) {
                            IosIcon(IosSymbols.PersonGroup, null, tint = IosColors.secondaryLabel, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                        }
                        IosText(
                            text = chat.name,
                            fontWeight = if (chat.unreadCount > 0) FontWeight.Bold else FontWeight.SemiBold,
                            fontSize = 17.sp,
                            letterSpacing = (-0.2).sp,
                            color = IosColors.label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (chat.isFavorite) {
                            Spacer(Modifier.width(4.dp))
                            IosIcon(IosSymbols.StarFill, "Favorit", tint = IosColors.orange, modifier = Modifier.size(11.dp))
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (chat.isMuted) {
                            IosIcon(IosSymbols.BellSlash, "Dibisukan", tint = IosColors.iconMuted, modifier = Modifier.size(12.dp))
                            Spacer(Modifier.width(4.dp))
                        }
                        IosText(
                            text = chat.timestamp,
                            fontSize = 13.sp,
                            color = timeColor,
                            tabular = true
                        )
                    }
                }

                Spacer(Modifier.height(3.dp))

                // Bottom line: Draft / "Anda: " + Last message + Ticks / Pin / Unread badge
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (chat.hasDraft) {
                        IosText("Draf: ", fontSize = 15.sp, color = IosColors.red, fontWeight = FontWeight.SemiBold)
                    } else if (chat.lastMessageIsOutgoing) {
                        IosText("Anda: ", fontSize = 15.sp, color = IosColors.secondaryLabel)
                    }
                    IosText(
                        text = if (chat.hasDraft) chat.draftText else EncryptedMediaHelper.formatMediaPreview(chat.lastMessage),
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = if (chat.hasDraft) IosColors.red else IosColors.secondaryLabel,
                        modifier = Modifier.weight(1f)
                    )
                    if (chat.lastMessageIsOutgoing && !chat.hasDraft) {
                        Spacer(Modifier.width(6.dp))
                        ChatMessageStatusTick(status = chat.lastMessageStatus)
                    }
                    if (chat.isPinned && chat.unreadCount == 0) {
                        Spacer(Modifier.width(6.dp))
                        IosIcon(IosSymbols.PinFill, "Disematkan", tint = IosColors.iconMuted, modifier = Modifier.size(13.dp))
                    }
                    if (chat.unreadCount > 0) {
                        Spacer(Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minWidth = 20.dp)
                                .height(20.dp)
                                .clip(CircleShape)
                                .background(badgeColor)
                                .padding(horizontal = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            IosText(
                                text = if (chat.unreadCount > 99) "99+" else chat.unreadCount.toString(),
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                tabular = true
                            )
                        }
                    }
                }
            }
        }
        IosDivider(startIndent = if (isSelectionMode) 118.dp else 84.dp)
    }
}

@Composable
fun ActionBarItem(
    icon: ImageVector,
    label: String,
    isDestructive: Boolean = false,
    onClick: () -> Unit
) {
    val tint = if (isDestructive) IosColors.red else IosColors.blue
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .iosBounceClickable(scaleDown = 0.90f, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp)
    ) {
        IosIcon(icon, label, tint = tint, modifier = Modifier.size(21.dp))
        Spacer(Modifier.height(3.dp))
        IosText(label, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = tint, maxLines = 1)
    }
}

package com.jayra.app.ui.chatlist

import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.jayra.app.model.Chat
import com.jayra.app.ui.ios.IosActionSheet
import com.jayra.app.ui.ios.IosActionSheetItemData
import com.jayra.app.ui.ios.IosAlertDialog
import com.jayra.app.ui.ios.IosBannerData
import com.jayra.app.security.EncryptedMediaHelper
import com.jayra.app.ui.ios.IosColors
import com.jayra.app.ui.ios.IosDivider
import com.jayra.app.ui.ios.IosIcon
import com.jayra.app.ui.ios.IosMonogramAvatar
import com.jayra.app.ui.ios.IosSymbols
import com.jayra.app.ui.ios.IosText
import com.jayra.app.ui.ios.IosToastBanner
import com.jayra.app.ui.ios.iosRubberBandOverscroll
import com.jayra.app.ui.theme.iosBounceClickable
import com.jayra.app.ui.viewmodel.ChatListViewModel
import io.github.alexzhirkevich.cupertino.icons.CupertinoIcons
import io.github.alexzhirkevich.cupertino.icons.outlined.*
import kotlinx.coroutines.launch

@Composable
fun ArchivedChatsScreen(
    onBack: () -> Unit,
    onChatClick: (String) -> Unit = {},
    viewModel: ChatListViewModel = viewModel()
) {
    BackHandler { onBack() }
    val archived by viewModel.archivedChats.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    var openSwipeChatId by remember { mutableStateOf<String?>(null) }
    var toastBanner by remember { mutableStateOf<IosBannerData?>(null) }

    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress && openSwipeChatId != null) {
            openSwipeChatId = null
        }
    }

    val dividerFadePx = with(density) { 12.dp.toPx() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(IosColors.background)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Sticky iOS Navigation Bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .background(IosColors.background)
                    .padding(horizontal = 8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .iosBounceClickable(scaleDown = 0.94f, onClick = onBack)
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IosIcon(
                        imageVector = CupertinoIcons.Default.ChevronBackward,
                        contentDescription = "Kembali",
                        tint = IosColors.blue,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(2.dp))
                    IosText(
                        text = "Chat",
                        color = IosColors.blue,
                        fontSize = 17.sp
                    )
                }
                IosText(
                    text = "Diarsipkan",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = IosColors.label,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .iosBounceClickable(scaleDown = 0.96f, haptic = false) {
                            scope.launch { listState.animateScrollToItem(0) }
                        }
                )
            }
            IosDivider(
                modifier = Modifier.graphicsLayer {
                    val off = if (listState.firstVisibleItemIndex > 0) dividerFadePx
                    else listState.firstVisibleItemScrollOffset.toFloat()
                    alpha = (off / dividerFadePx).coerceIn(0f, 1f)
                }
            )

            if (archived.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 36.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    IosIcon(
                        imageVector = IosSymbols.Archive,
                        contentDescription = null,
                        tint = IosColors.iconMuted,
                        modifier = Modifier.size(56.dp)
                    )
                    Spacer(Modifier.height(14.dp))
                    IosText(
                        text = "Tidak ada chat diarsipkan",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = IosColors.label,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(4.dp))
                    IosText(
                        text = "Geser ke kiri pada daftar chat untuk mengarsipkan percakapan",
                        fontSize = 14.sp,
                        color = IosColors.secondaryLabel,
                        textAlign = TextAlign.Center,
                        lineHeight = 19.sp
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .iosRubberBandOverscroll(),
                    contentPadding = PaddingValues(bottom = 120.dp)
                ) {
                    item(key = "archived_hint") {
                        IosText(
                            text = "Geser ke kanan untuk memulihkan atau ke kiri untuk menghapus",
                            fontSize = 12.sp,
                            color = IosColors.secondaryLabel,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 10.dp)
                        )
                        IosDivider()
                    }
                    items(archived, key = { it.id }, contentType = { "archived_chat" }) { chat ->
                        ArchivedSwipeRow(
                            chat = chat,
                            isOpen = openSwipeChatId == chat.id,
                            onOpenChange = { open ->
                                openSwipeChatId = if (open) chat.id else if (openSwipeChatId == chat.id) null else openSwipeChatId
                            },
                            onClick = {
                                if (openSwipeChatId != null) {
                                    openSwipeChatId = null
                                } else {
                                    onChatClick(chat.id)
                                }
                            },
                            onUnarchive = {
                                viewModel.onUnarchiveChat(chat.id)
                                toastBanner = IosBannerData(
                                    message = "\"${chat.name}\" dipulihkan",
                                    actionLabel = "Batal",
                                    durationMillis = 3200L,
                                    onAction = { viewModel.archiveChat(chat.id) }
                                )
                            },
                            onToggleMute = { viewModel.toggleMute(chat.id) },
                            onDelete = { viewModel.deleteChat(chat.id) },
                            modifier = Modifier.animateItem()
                        )
                    }
                }
            }
        }

        IosToastBanner(
            data = toastBanner,
            onDismiss = { toastBanner = null },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 28.dp)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ArchivedSwipeRow(
    chat: Chat,
    isOpen: Boolean,
    onOpenChange: (Boolean) -> Unit,
    onClick: () -> Unit,
    onUnarchive: () -> Unit,
    onToggleMute: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val offsetX = remember(chat.id) { Animatable(0f) }
    var showSheet by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val actionWidthPx = with(density) { 82.dp.toPx() }
    val triggerPx = with(density) { 164.dp.toPx() }
    val snapSpec = remember { spring<Float>(dampingRatio = 0.85f, stiffness = 430f) }
    val latestUnarchive by rememberUpdatedState(onUnarchive)

    val revealSide by remember {
        derivedStateOf {
            when {
                offsetX.value > 0.5f -> 1
                offsetX.value < -0.5f -> -1
                else -> 0
            }
        }
    }

    LaunchedEffect(isOpen) {
        if (!isOpen && offsetX.value != 0f) {
            offsetX.animateTo(0f, snapSpec)
        }
    }

    Box(modifier = modifier.fillMaxWidth().clipToBounds()) {
        if (revealSide == 1) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(IosColors.blue),
                contentAlignment = Alignment.CenterStart
            ) {
                Column(
                    modifier = Modifier
                        .width(82.dp)
                        .fillMaxHeight()
                        .iosBounceClickable(scaleDown = 0.92f) {
                            scope.launch { offsetX.animateTo(0f, snapSpec) }
                            onOpenChange(false)
                            onUnarchive()
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    IosIcon(IosSymbols.Unarchive, "Pulihkan", tint = Color.White, modifier = Modifier.size(21.dp))
                    Spacer(Modifier.height(3.dp))
                    IosText("Pulihkan", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                }
            }
        } else if (revealSide == -1) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(IosColors.red),
                contentAlignment = Alignment.CenterEnd
            ) {
                Column(
                    modifier = Modifier
                        .width(82.dp)
                        .fillMaxHeight()
                        .iosBounceClickable(scaleDown = 0.92f) {
                            scope.launch { offsetX.animateTo(0f, snapSpec) }
                            onOpenChange(false)
                            showDeleteConfirm = true
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    IosIcon(IosSymbols.Trash, "Hapus", tint = Color.White, modifier = Modifier.size(21.dp))
                    Spacer(Modifier.height(3.dp))
                    IosText("Hapus", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        val interaction = remember { MutableInteractionSource() }
        val isPressed by interaction.collectIsPressedAsState()
        val pressBg by animateColorAsState(
            targetValue = if (isPressed) IosColors.pressHighlight else Color.Transparent,
            animationSpec = tween(100),
            label = "arch_press"
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { translationX = offsetX.value }
                .background(IosColors.background)
                .pointerInput(chat.id) {
                    var fired = false
                    detectHorizontalDragGestures(
                        onDragStart = {
                            fired = false
                            onOpenChange(true)
                        },
                        onDragCancel = {
                            scope.launch { offsetX.animateTo(0f, snapSpec) }
                            onOpenChange(false)
                        },
                        onDragEnd = {
                            val cur = offsetX.value
                            when {
                                cur >= triggerPx -> {
                                    scope.launch { offsetX.animateTo(0f, snapSpec) }
                                    onOpenChange(false)
                                    latestUnarchive()
                                }
                                cur <= -triggerPx -> {
                                    scope.launch { offsetX.animateTo(0f, snapSpec) }
                                    onOpenChange(false)
                                    showDeleteConfirm = true
                                }
                                cur >= actionWidthPx * 0.45f -> scope.launch { offsetX.animateTo(actionWidthPx, snapSpec) }
                                cur <= -actionWidthPx * 0.45f -> scope.launch { offsetX.animateTo(-actionWidthPx, snapSpec) }
                                else -> {
                                    scope.launch { offsetX.animateTo(0f, snapSpec) }
                                    onOpenChange(false)
                                }
                            }
                        },
                        onHorizontalDrag = { change, drag ->
                            change.consume()
                            val raw = offsetX.value + drag
                            val mapped = when {
                                raw > triggerPx -> triggerPx + (raw - triggerPx) * 0.30f
                                raw < -triggerPx -> -triggerPx + (raw + triggerPx) * 0.30f
                                else -> raw
                            }
                            if (!fired && (mapped >= triggerPx || mapped <= -triggerPx)) {
                                fired = true
                                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                            }
                            scope.launch { offsetX.snapTo(mapped) }
                        }
                    )
                }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(pressBg)
                    .combinedClickable(
                        interactionSource = interaction,
                        indication = null,
                        onClick = {
                            if (offsetX.value != 0f) {
                                scope.launch { offsetX.animateTo(0f, snapSpec) }
                                onOpenChange(false)
                            } else {
                                onClick()
                            }
                        },
                        onLongClick = {
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            showSheet = true
                        }
                    )
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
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
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IosText(
                            text = chat.name,
                            fontSize = 17.sp,
                            fontWeight = if (chat.unreadCount > 0) FontWeight.Bold else FontWeight.SemiBold,
                            letterSpacing = (-0.2).sp,
                            color = IosColors.label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        )
                        IosText(
                            text = chat.timestamp,
                            fontSize = 13.sp,
                            color = if (chat.unreadCount > 0 && !chat.isMuted) IosColors.blue else IosColors.secondaryLabel,
                            tabular = true
                        )
                    }
                    Spacer(Modifier.height(3.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IosText(
                            text = EncryptedMediaHelper.formatMediaPreview(chat.lastMessage),
                            fontSize = 15.sp,
                            color = IosColors.secondaryLabel,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (chat.isMuted) {
                            Spacer(Modifier.width(6.dp))
                            IosIcon(IosSymbols.BellSlash, "Dibisukan", tint = IosColors.iconMuted, modifier = Modifier.size(12.dp))
                        }
                        if (chat.unreadCount > 0) {
                            Spacer(Modifier.width(6.dp))
                            val badgeColor = if (chat.isMuted) IosColors.gray else IosColors.blue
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
            IosDivider(startIndent = 84.dp)
        }
    }

    IosActionSheet(
        visible = showSheet,
        title = chat.name,
        subtitle = "Chat diarsipkan",
        onDismiss = { showSheet = false },
        items = listOf(
            IosActionSheetItemData("Pulihkan ke Daftar Chat", IosSymbols.Unarchive, onClick = onUnarchive),
            IosActionSheetItemData(
                label = if (chat.isMuted) "Bunyikan" else "Bisukan",
                icon = if (chat.isMuted) IosSymbols.Bell else IosSymbols.BellSlash,
                onClick = onToggleMute
            ),
            IosActionSheetItemData("Hapus Permanen", IosSymbols.Trash, isDestructive = true) {
                showDeleteConfirm = true
            }
        )
    )

    IosAlertDialog(
        visible = showDeleteConfirm,
        title = "Hapus chat ini?",
        message = "Chat \"${chat.name}\" akan dihapus permanen.",
        confirmLabel = "Hapus",
        isConfirmDestructive = true,
        onConfirm = {
            onDelete()
            showDeleteConfirm = false
        },
        onDismiss = { showDeleteConfirm = false }
    )
}

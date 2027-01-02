package com.jayra.app.ui.chatlist

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.jayra.app.model.Chat
import com.jayra.app.ui.ios.IosAlertDialog
import com.jayra.app.ui.ios.IosBannerData
import com.jayra.app.ui.ios.IosColors
import com.jayra.app.ui.ios.IosContextMenuItem
import com.jayra.app.ui.ios.IosContextMenuOverlay
import com.jayra.app.ui.ios.IosDivider
import com.jayra.app.ui.ios.IosIcon
import com.jayra.app.ui.ios.IosSymbols
import com.jayra.app.ui.ios.IosText
import com.jayra.app.ui.ios.IosToastBanner
import com.jayra.app.ui.ios.iosRubberBandOverscroll
import com.jayra.app.ui.theme.iosBounceClickable
import com.jayra.app.ui.viewmodel.ChatListViewModel
import io.github.alexzhirkevich.cupertino.icons.CupertinoIcons
import io.github.alexzhirkevich.cupertino.icons.outlined.ChevronBackward
import kotlinx.coroutines.launch

@Composable
fun ArchivedChatsScreen(
    onBack: () -> Unit,
    onChatClick: (String) -> Unit = {},
    viewModel: ChatListViewModel = viewModel()
) {
    BackHandler { onBack() }
    val isDark = IosColors.isDark
    val archived by viewModel.archivedChats.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    var openSwipeChatId by remember { mutableStateOf<String?>(null) }
    var contextChat by remember { mutableStateOf<Chat?>(null) }
    var contextAnchor by remember { mutableStateOf<Rect?>(null) }
    var deleteTarget by remember { mutableStateOf<Chat?>(null) }
    var toastBanner by remember { mutableStateOf<IosBannerData?>(null) }

    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress && openSwipeChatId != null) {
            openSwipeChatId = null
        }
    }

    val dividerFadePx = with(density) { 12.dp.toPx() }
    val navTint = if (isDark) Color.White else IosColors.blue

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(TgChatListColors.listBg(isDark))
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .background(TgChatListColors.listBg(isDark))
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
                        tint = navTint,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(2.dp))
                    IosText(text = "Chat", color = navTint, fontSize = 17.sp)
                }
                IosText(
                    text = "Diarsipkan",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TgChatListColors.title(isDark),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .iosBounceClickable(scaleDown = 0.96f, haptic = false) {
                            scope.launch { listState.animateScrollToItem(0) }
                        }
                )
            }
            IosDivider(
                color = TgChatListColors.separator(isDark),
                modifier = Modifier.graphicsLayer {
                    val off = if (listState.firstVisibleItemIndex > 0) dividerFadePx
                    else listState.firstVisibleItemScrollOffset.toFloat()
                    alpha = (off / dividerFadePx).coerceIn(0f, 1f)
                }
            )

            if (archived.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 36.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    IosIcon(IosSymbols.Archive, null, tint = TgChatListColors.metaText(isDark), modifier = Modifier.size(56.dp))
                    Spacer(Modifier.height(14.dp))
                    IosText(
                        text = "Tidak ada chat diarsipkan",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TgChatListColors.title(isDark),
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(4.dp))
                    IosText(
                        text = "Geser ke kiri pada daftar chat untuk mengarsipkan percakapan",
                        fontSize = 14.sp,
                        color = TgChatListColors.metaText(isDark),
                        textAlign = TextAlign.Center,
                        lineHeight = 19.sp
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().iosRubberBandOverscroll(),
                    contentPadding = PaddingValues(bottom = 120.dp)
                ) {
                    items(archived, key = { it.id }, contentType = { "archived_chat" }) { chat ->
                        SwipeableChatRow(
                            chat = chat,
                            isSelectionMode = false,
                            isSelected = false,
                            isSwipeOpen = openSwipeChatId == chat.id,
                            onSwipeOpenChange = { open ->
                                openSwipeChatId = if (open) chat.id else if (openSwipeChatId == chat.id) null else openSwipeChatId
                            },
                            onClick = {
                                if (openSwipeChatId != null) openSwipeChatId = null
                                else onChatClick(chat.id)
                            },
                            onLongPressMenu = {
                                contextAnchor = null
                                contextChat = chat
                            },
                            onLongPressBounds = { bounds ->
                                contextAnchor = bounds
                                contextChat = chat
                            },
                            onRequestDelete = { deleteTarget = chat },
                            onArchive = {
                                viewModel.onUnarchiveChat(chat.id)
                                toastBanner = IosBannerData(
                                    message = "“${chat.name}” dipulihkan",
                                    actionLabel = "Batal",
                                    durationMillis = 3200L,
                                    onAction = { viewModel.archiveChat(chat.id) }
                                )
                            },
                            onPin = { viewModel.togglePin(chat.id) },
                            onMute = { viewModel.toggleMute(chat.id) },
                            onMarkReadToggle = {},
                            isArchivedMode = true,
                            modifier = Modifier.animateItem()
                        )
                    }
                }
            }
        }

        val menuChat = contextChat
        IosContextMenuOverlay(
            visible = menuChat != null,
            anchorBoundsInRoot = contextAnchor,
            onDismiss = { contextChat = null },
            items = if (menuChat == null) emptyList() else buildList {
                add(IosContextMenuItem("Pulihkan", IosSymbols.Unarchive) {
                    viewModel.onUnarchiveChat(menuChat.id)
                    toastBanner = IosBannerData(
                        message = "“${menuChat.name}” dipulihkan",
                        actionLabel = "Batal",
                        durationMillis = 3200L,
                        onAction = { viewModel.archiveChat(menuChat.id) }
                    )
                })
                add(IosContextMenuItem(if (menuChat.isPinned) "Lepas Pin" else "Sematkan", if (menuChat.isPinned) IosSymbols.PinFill else IosSymbols.Pin) {
                    viewModel.togglePin(menuChat.id)
                })
                add(IosContextMenuItem(if (menuChat.isMuted) "Bunyikan" else "Bisukan", if (menuChat.isMuted) IosSymbols.Bell else IosSymbols.BellSlash) {
                    viewModel.toggleMute(menuChat.id)
                })
                add(IosContextMenuItem("Hapus", IosSymbols.Trash, isDestructive = true) {
                    deleteTarget = menuChat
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

        val del = deleteTarget
        IosAlertDialog(
            visible = del != null,
            title = "Hapus chat ini?",
            message = del?.let { "Chat “${it.name}” akan dihapus permanen." }.orEmpty(),
            confirmLabel = "Hapus",
            isConfirmDestructive = true,
            onConfirm = {
                if (del != null) viewModel.deleteChat(del.id)
                deleteTarget = null
            },
            onDismiss = { deleteTarget = null }
        )

        IosToastBanner(
            data = toastBanner,
            onDismiss = { toastBanner = null },
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp)
        )
    }
}

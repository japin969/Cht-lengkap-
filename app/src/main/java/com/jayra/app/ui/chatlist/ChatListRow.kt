package com.jayra.app.ui.chatlist

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.jayra.app.model.Chat
import com.jayra.app.ui.ios.IosColors
import com.jayra.app.ui.ios.IosIcon
import com.jayra.app.ui.ios.IosMonogramAvatar
import com.jayra.app.ui.ios.IosSymbols
import com.jayra.app.ui.ios.IosText
import com.jayra.app.ui.theme.iosBounceClickable
import io.github.alexzhirkevich.cupertino.icons.CupertinoIcons
import io.github.alexzhirkevich.cupertino.icons.outlined.MagnifyingGlass
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import androidx.compose.ui.graphics.Brush
import com.jayra.app.security.EncryptedMediaHelper

// Verified constants from DefaultDarkPresentationTheme.swift:483-510 & ChatListItem.swift:783-796
// Note: exact itemDisclosureActions fill hexes pending VPS dump (currently matched to icon tint constants)
internal object TgChatListColors {
    fun listBg(isDark: Boolean) = if (isDark) Color(0xFF000000) else Color(0xFFFFFFFF)
    fun pinnedBg(isDark: Boolean) = if (isDark) Color(0xFF1C1C1D) else Color(0xFFF7F7F7)
    fun pressedBg(isDark: Boolean, pinned: Boolean) = when {
        isDark && pinned -> Color(0xFF2B2B2C)
        isDark -> Color(0xFF121212)
        else -> Color(0xFFE5E5EA)
    }
    fun selectedBg(isDark: Boolean) = if (isDark) Color(0xFF191919) else Color(0xFFE9F0FA)
    fun separator(isDark: Boolean) = if (isDark) Color(0xFF545458).copy(alpha = 0.55f) else Color(0xFFC8C7CC)
    fun title(isDark: Boolean) = if (isDark) Color(0xFFFFFFFF) else Color(0xFF000000)
    fun metaText(isDark: Boolean) = if (isDark) Color(0xFF8D8E93) else Color(0xFF8E8E93)
    fun muteIcon(isDark: Boolean) = if (isDark) Color(0xFF8D8E93) else Color(0xFFA7A7AD)
    fun draft(isDark: Boolean) = if (isDark) Color(0xFFDD4B39) else Color(0xFFDD4B39)
    fun pinnedBadge(isDark: Boolean) = if (isDark) Color(0xFF767677) else Color(0xFFB6B6BB)
    fun accent(isDark: Boolean) = if (isDark) Color(0xFFFFFFFF) else Color(0xFF0088FF)
    fun badgeActiveBg(isDark: Boolean) = if (isDark) Color(0xFFFFFFFF) else Color(0xFF0088FF)
    fun checkFill(isDark: Boolean) = if (isDark) Color(0xFFFFFFFF) else Color(0xFF0088FF)
    fun checkStroke(isDark: Boolean) = if (isDark) Color(0xFFFFFFFF).copy(alpha = 0.30f) else Color(0xFFC7C7CC)
    fun checkFg(isDark: Boolean) = if (isDark) Color(0xFF000000) else Color(0xFFFFFFFF)
    fun badgeActiveFg(isDark: Boolean) = if (isDark) Color(0xFF000000) else Color(0xFFFFFFFF)
    fun badgeMutedBg(isDark: Boolean) = if (isDark) Color(0xFF666666) else Color(0xFFB6B6BB)
    fun badgeMutedFg(isDark: Boolean) = if (isDark) Color(0xFF000000) else Color(0xFFFFFFFF)
    fun onlineDot(isDark: Boolean) = if (isDark) Color(0xFF4CC91F) else Color(0xFF4CC91F)
    fun secretTitle(isDark: Boolean) = Color(0xFF00B12C)
    fun messageHighlighted(isDark: Boolean) = if (isDark) Color(0xFFFFFFFF) else Color(0xFF000000)
    fun failedFill(isDark: Boolean) = if (isDark) Color(0xFFEB5545) else Color(0xFFFF3B30)
    fun failedFg(isDark: Boolean) = Color(0xFFFFFFFF)
    fun reactionBadgeBg(isDark: Boolean) = Color(0xFFFF2D55)
    fun pinnedSearchBar(isDark: Boolean) = if (isDark) Color(0xFF1C1C1D) else Color(0xFFE5E5E5)
    fun regularSearchBar(isDark: Boolean) = if (isDark) Color(0xFF1C1C1D) else Color(0xFFE9E9E9)

    // Exact DefaultDarkPresentationTheme.swift:440-448 & DefaultDayPresentationTheme.swift:496-504
    fun actionRead(isDark: Boolean) = if (isDark) Color(0xFF666666) else Color(0xFF4892F2)
    fun actionUnread(isDark: Boolean) = if (isDark) Color(0xFF666666) else Color(0xFF0088FF)
    fun actionPin(isDark: Boolean) = if (isDark) Color(0xFF08A723) else Color(0xFF00C900)
    fun actionMute(isDark: Boolean) = if (isDark) Color(0xFFCD7800) else Color(0xFFF09A37)
    fun actionDelete(isDark: Boolean) = if (isDark) Color(0xFFC70C0C) else Color(0xFFFF3824)
    fun actionArchive(isDark: Boolean) = if (isDark) Color(0xFF666666) else Color(0xFFBCBCC3)
    val ActionArchive = Color(0xFF666666)
}

private data class RevealCircleAction(
    val label: String,
    val icon: ImageVector,
    val fill: Color,
    val onClick: () -> Unit
)

@Composable
internal fun ArchivedFolderRow(
    count: Int,
    unreadCount: Int,
    previewNames: String,
    onClick: () -> Unit,
    onHide: (() -> Unit)? = null
) {
    val isDark = IosColors.isDark
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val offsetX = remember { Animatable(0f) }
    val hideSlotPx = with(density) { 80.dp.toPx() }
    val snapSpec = remember { spring<Float>(dampingRatio = 0.88f, stiffness = 390f) }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val bg by animateColorAsState(
        targetValue = if (pressed) TgChatListColors.pressedBg(isDark, false) else TgChatListColors.listBg(isDark),
        animationSpec = tween(80),
        label = "arch_folder_bg"
    )
    val cardCorner by animateDpAsState(
        targetValue = if (offsetX.value < -0.5f) 16.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.95f, stiffness = 320f),
        label = "arch_corner"
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(TgChatListColors.listBg(isDark))
            .clipToBounds()
    ) {
        if (onHide != null && offsetX.value < -0.5f) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(CircleShape)
                            .background(TgChatListColors.actionArchive(isDark))
                            .iosBounceClickable(scaleDown = 0.90f) {
                                scope.launch { offsetX.animateTo(0f, snapSpec) }
                                onHide()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        IosIcon(IosSymbols.Archive, "Sembunyikan", tint = Color.White, modifier = Modifier.size(21.dp))
                    }
                    Spacer(Modifier.height(4.dp))
                    IosText("Sembunyikan", fontSize = 11.sp, color = TgChatListColors.metaText(isDark), maxLines = 1)
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 76.dp)
                .graphicsLayer { translationX = offsetX.value }
                .clip(RoundedCornerShape(cardCorner))
                .background(bg)
                .then(
                    if (onHide == null) Modifier
                    else Modifier.pointerInput(Unit) {
                        var startX = 0f
                        var total = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { startX = offsetX.value; total = 0f },
                            onDragCancel = { scope.launch { offsetX.animateTo(0f, snapSpec) } },
                            onDragEnd = {
                                if (offsetX.value <= -hideSlotPx * 0.85f) {
                                    scope.launch { offsetX.animateTo(0f, snapSpec) }
                                    onHide()
                                } else {
                                    scope.launch { offsetX.animateTo(0f, snapSpec) }
                                }
                            },
                            onHorizontalDrag = { change, drag ->
                                total += drag
                                val raw = startX + total
                                if (raw < 0f) {
                                    change.consume()
                                    val mapped = -(-raw).toDouble().pow(0.82).toFloat().coerceAtMost(hideSlotPx * 1.35f)
                                    scope.launch { offsetX.snapTo(mapped) }
                                }
                            }
                        )
                    }
                )
                .clickable(interactionSource = interaction, indication = null) {
                    if (offsetX.value != 0f) scope.launch { offsetX.animateTo(0f, snapSpec) }
                    else onClick()
                }
                .padding(start = 16.dp, end = 18.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val archiveGrad = if (isDark) listOf(Color(0xFF666666), Color(0xFF666666)) else listOf(Color(0xFFDEDEE5), Color(0xFFC5C6CC))
            val archiveFg = if (isDark) Color(0xFF000000) else Color(0xFFFFFFFF)
            Box(
                modifier = Modifier
                    .size(60.dp)
                    .clip(CircleShape)
                    .background(Brush.verticalGradient(archiveGrad)),
                contentAlignment = Alignment.Center
            ) {
                IosIcon(IosSymbols.Archive, "Diarsipkan", tint = archiveFg, modifier = Modifier.size(26.dp))
            }
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IosText(
                        text = "Diarsipkan",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.25).sp,
                        color = TgChatListColors.title(isDark)
                    )
                    IosText(
                        text = "$count chat",
                        fontSize = 14.sp,
                        color = TgChatListColors.metaText(isDark),
                        tabular = true
                    )
                }
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IosText(
                        text = previewNames.ifBlank { "Ketuk untuk melihat percakapan" },
                        fontSize = 15.sp,
                        lineHeight = 19.sp,
                        color = TgChatListColors.metaText(isDark),
                        maxLines = 2,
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
                                .background(TgChatListColors.badgeMutedBg(isDark))
                                .padding(horizontal = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            IosText(
                                text = if (unreadCount > 99) "99+" else unreadCount.toString(),
                                color = TgChatListColors.badgeMutedFg(isDark),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                tabular = true
                            )
                        }
                    }
                }
            }
        }
        if (offsetX.value >= -0.5f) {
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 84.dp).height(with(LocalDensity.current) { 1f.toDp() }).background(TgChatListColors.separator(isDark)))
        }
    }
}

@Composable
internal fun IosTopBarCircleButton(
    icon: ImageVector,
    contentDescription: String,
    iconSize: Dp,
    onClick: () -> Unit
) {
    val isDark = IosColors.isDark
    val bg = if (isDark) Color.White.copy(alpha = 0.08f) else IosColors.pillBg
    val borderColor = if (isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.06f)
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(bg)
            .border(0.5.dp, borderColor, CircleShape)
            .iosBounceClickable(scaleDown = 0.90f, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        IosIcon(icon, contentDescription, tint = TgChatListColors.accent(isDark), modifier = Modifier.size(iconSize))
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
    val isDark = IosColors.isDark
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 88.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        IosIcon(
            imageVector = if (isFiltered) CupertinoIcons.Default.MagnifyingGlass else IosSymbols.Bubble,
            contentDescription = null,
            tint = TgChatListColors.metaText(isDark),
            modifier = Modifier.size(50.dp)
        )
        Spacer(Modifier.height(14.dp))
        IosText(
            text = if (isFiltered) "Tidak ada hasil" else "Belum ada chat",
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            color = TgChatListColors.title(isDark)
        )
        Spacer(Modifier.height(4.dp))
        IosText(
            text = when {
                isFiltered && query.isNotBlank() -> "Tidak ditemukan chat untuk \"$query\""
                isFiltered -> "Tidak ada percakapan di filter $filterLabel"
                else -> "Mulai percakapan baru terenkripsi"
            },
            fontSize = 15.sp,
            color = TgChatListColors.metaText(isDark),
            textAlign = TextAlign.Center,
            lineHeight = 20.sp
        )
        Spacer(Modifier.height(18.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(18.dp))
                .background(if (isFiltered) IosColors.pillBg else IosColors.blue)
                .iosBounceClickable(scaleDown = 0.95f, onClick = if (isFiltered) onResetFilters else onStartChat)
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

/**
 * Matches ItemListRevealOptionsNode.swift (50x50 circular pills, spacing 10, edgeInset 10, label 11sp below)
 * and ItemListRevealMotion.swift (pow(d,0.7) resistance, confirmation=min(w,max(open+20,w*0.525)),
 * primary circle stretching to pill on arm, dragged row rounding corners 0->16dp).
 */
@Composable
fun SwipeableChatRow(
    chat: Chat,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    isSwipeOpen: Boolean,
    onSwipeOpenChange: (Boolean) -> Unit,
    onClick: () -> Unit,
    onLongPressMenu: () -> Unit,
    onRequestDelete: () -> Unit,
    onArchive: () -> Unit,
    onPin: () -> Unit,
    onMute: () -> Unit,
    onMarkReadToggle: () -> Unit,
    modifier: Modifier = Modifier,
    isArchivedMode: Boolean = false,
    onLongPressBounds: ((Rect) -> Unit)? = null
) {
    val isDark = IosColors.isDark
    val view = LocalView.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val offsetX = remember(chat.id) { Animatable(0f) }
    var rowWidthPx by remember { mutableFloatStateOf(1080f) }
    var rowBoundsInRoot by remember { mutableStateOf(Rect.Zero) }

    val hasUnread = chat.unreadCount > 0 || (!chat.isRead && !chat.lastMessageIsOutgoing)

    // Exact ItemListRevealOptionsNode.swift metrics
    val buttonSizeDp = 50f
    val spacingDp = 10f
    val edgeInsetDp = 10f
    val btnPx = with(density) { buttonSizeDp.dp.toPx() }
    val gapPx = with(density) { spacingDp.dp.toPx() }
    val edgePx = with(density) { edgeInsetDp.dp.toPx() }

    // Left actions (empty in archive per ChatListItem.swift:1109-1111)
    val leftActions = if (isArchivedMode) emptyList() else listOf(
        RevealCircleAction(
            label = if (hasUnread) "Dibaca" else "Belum",
            icon = if (hasUnread) IosSymbols.EnvelopeOpen else IosSymbols.Bubble,
            fill = if (hasUnread) TgChatListColors.actionRead(isDark) else TgChatListColors.actionUnread(isDark),
            onClick = onMarkReadToggle
        ),
        RevealCircleAction(
            label = if (chat.isPinned) "Lepaskan" else "Semat",
            icon = if (chat.isPinned) IosSymbols.PinFill else IosSymbols.Pin,
            fill = TgChatListColors.actionPin(isDark),
            onClick = onPin
        )
    )

    // Right actions (index 0 = outermost primary per ChatListItem.swift:939-986)
    val rightActions = if (isArchivedMode) {
        listOf(
            RevealCircleAction("Pulihkan", IosSymbols.Unarchive, TgChatListColors.actionArchive(isDark), onArchive),
            RevealCircleAction("Hapus", IosSymbols.Trash, TgChatListColors.actionDelete(isDark), onRequestDelete),
            RevealCircleAction(
                label = if (chat.isPinned) "Lepaskan" else "Semat",
                icon = if (chat.isPinned) IosSymbols.PinFill else IosSymbols.Pin,
                fill = TgChatListColors.actionPin(isDark),
                onClick = onPin
            )
        )
    } else {
        listOf(
            RevealCircleAction("Arsip", IosSymbols.Archive, TgChatListColors.actionArchive(isDark), onArchive),
            RevealCircleAction("Hapus", IosSymbols.Trash, TgChatListColors.actionDelete(isDark), onRequestDelete),
            RevealCircleAction(
                label = if (chat.isMuted) "Bunyi" else "Bisukan",
                icon = if (chat.isMuted) IosSymbols.Bell else IosSymbols.BellSlash,
                fill = TgChatListColors.actionMute(isDark),
                onClick = onMute
            )
        )
    }

    fun openDistPx(count: Int) = if (count == 0) 0f else edgePx * 2f + count * btnPx + (count - 1) * gapPx
    val leftOpenPx = openDistPx(leftActions.size)
    val rightOpenPx = openDistPx(rightActions.size)
    val leftConfirmPx = if (leftActions.isEmpty()) 0f else min(rowWidthPx, max(leftOpenPx + with(density) { 20.dp.toPx() }, rowWidthPx * 0.525f))
    val rightConfirmPx = min(rowWidthPx, max(rightOpenPx + with(density) { 20.dp.toPx() }, rowWidthPx * 0.525f))

    fun resisted(dist: Float, confirm: Float): Float = when {
        dist < 0f -> -(-dist).toDouble().pow(0.7).toFloat()
        dist > confirm -> confirm + (dist - confirm).toDouble().pow(0.7).toFloat()
        else -> dist
    }

    val snapSpec = remember { spring<Float>(dampingRatio = 0.88f, stiffness = 390f) }
    val latestRowWidth by rememberUpdatedState(rowWidthPx)
    val latestSelectionMode by rememberUpdatedState(isSelectionMode)
    val latestLeftPrimary by rememberUpdatedState(leftActions.firstOrNull()?.onClick)
    val latestRightPrimary by rememberUpdatedState(rightActions.first().onClick)

    val revealSide by remember {
        derivedStateOf {
            when {
                offsetX.value > 0.5f && leftActions.isNotEmpty() -> 1
                offsetX.value < -0.5f -> -1
                else -> 0
            }
        }
    }
    val leftArmed by remember { derivedStateOf { leftActions.isNotEmpty() && offsetX.value >= leftConfirmPx } }
    val rightArmed by remember { derivedStateOf { offsetX.value <= -rightConfirmPx } }
    val leftConsolidation by animateFloatAsState(
        targetValue = if (leftArmed) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.80f, stiffness = 360f),
        label = "l_consol"
    )
    val rightConsolidation by animateFloatAsState(
        targetValue = if (rightArmed) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.80f, stiffness = 360f),
        label = "r_consol"
    )
    // ItemListRevealMotion.swift:187-191 — foreground card rounds its corners while revealed
    val cardCorner by animateDpAsState(
        targetValue = if (revealSide != 0) 16.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.95f, stiffness = 320f),
        label = "reveal_corner"
    )

    LaunchedEffect(isSwipeOpen, isSelectionMode) {
        if ((!isSwipeOpen || isSelectionMode) && offsetX.value != 0f) {
            offsetX.animateTo(0f, snapSpec)
        }
    }

    fun closeRow() {
        scope.launch { offsetX.animateTo(0f, snapSpec) }
        onSwipeOpenChange(false)
    }

    fun triggerRightPrimary() {
        scope.launch {
            offsetX.animateTo(-latestRowWidth, tween(175))
            onSwipeOpenChange(false)
            latestRightPrimary()
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(TgChatListColors.listBg(isDark))
            .clipToBounds()
            .onSizeChanged { if (it.width > 0) rowWidthPx = it.width.toFloat() }
            .onGloballyPositioned { coords ->
                val pos = coords.positionInRoot()
                rowBoundsInRoot = Rect(pos, Size(coords.size.width.toFloat(), coords.size.height.toFloat()))
            }
    ) {
        // ========== FLOATING CIRCULAR REVEAL BUTTONS ==========
        if (revealSide == 1) {
            RevealCircleTray(
                actions = leftActions,
                isLeftSide = true,
                distancePx = offsetX.value,
                openPx = leftOpenPx,
                confirmPx = leftConfirmPx,
                consolidation = leftConsolidation,
                btnPx = btnPx,
                gapPx = gapPx,
                edgePx = edgePx,
                metaColor = TgChatListColors.metaText(isDark),
                onActionClick = { act -> closeRow(); act.onClick() }
            )
        } else if (revealSide == -1) {
            RevealCircleTray(
                actions = rightActions,
                isLeftSide = false,
                distancePx = -offsetX.value,
                openPx = rightOpenPx,
                confirmPx = rightConfirmPx,
                consolidation = rightConsolidation,
                btnPx = btnPx,
                gapPx = gapPx,
                edgePx = edgePx,
                metaColor = TgChatListColors.metaText(isDark),
                onActionClick = { act ->
                    if (act.label == "Arsip" || act.label == "Pulihkan") triggerRightPrimary()
                    else { closeRow(); act.onClick() }
                }
            )
        }

        // ========== FOREGROUND CHAT ROW (rounds corners + translates cleanly) ==========
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { translationX = offsetX.value }
                .clip(RoundedCornerShape(cardCorner))
                .pointerInput(chat.id, isSelectionMode, isArchivedMode) {
                    if (latestSelectionMode) return@pointerInput
                    var dragStart = 0f
                    var totalDrag = 0f
                    var armedHaptic = false
                    detectHorizontalDragGestures(
                        onDragStart = {
                            dragStart = offsetX.value
                            totalDrag = 0f
                            armedHaptic = false
                            onSwipeOpenChange(true)
                        },
                        onDragCancel = { closeRow() },
                        onDragEnd = {
                            val dist = offsetX.value
                            when {
                                leftActions.isNotEmpty() && dist >= leftConfirmPx -> {
                                    closeRow()
                                    latestLeftPrimary?.invoke()
                                }
                                dist <= -rightConfirmPx -> triggerRightPrimary()
                                leftActions.isNotEmpty() && dist >= leftOpenPx * 0.45f -> {
                                    scope.launch { offsetX.animateTo(leftOpenPx, snapSpec) }
                                }
                                dist <= -rightOpenPx * 0.42f -> {
                                    scope.launch { offsetX.animateTo(-rightOpenPx, snapSpec) }
                                }
                                else -> closeRow()
                            }
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            totalDrag += dragAmount
                            val raw = dragStart + totalDrag
                            val mapped = when {
                                raw > 0f && leftActions.isEmpty() -> (raw * 0.14f).coerceAtMost(24f)
                                raw > 0f -> resisted(raw, leftConfirmPx)
                                else -> -resisted(-raw, rightConfirmPx)
                            }
                            val over = (leftActions.isNotEmpty() && mapped >= leftConfirmPx) || mapped <= -rightConfirmPx
                            if (over && !armedHaptic) {
                                armedHaptic = true
                                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                            } else if (!over && armedHaptic) {
                                armedHaptic = false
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
                onClick = { if (offsetX.value != 0f) closeRow() else onClick() },
                onLongPress = {
                    if (offsetX.value != 0f) closeRow()
                    else if (onLongPressBounds != null) onLongPressBounds(rowBoundsInRoot)
                    else onLongPressMenu()
                }
            )
        }

        // Static 1px separator on outer container (hidden during swipe rounding)
        if (revealSide == 0) {
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = if (isSelectionMode) 118.dp else 84.dp).height(with(LocalDensity.current) { 1f.toDp() }).background(TgChatListColors.separator(isDark)))
        }
    }
}

@Composable
private fun RevealCircleTray(
    actions: List<RevealCircleAction>,
    isLeftSide: Boolean,
    distancePx: Float,
    openPx: Float,
    confirmPx: Float,
    consolidation: Float,
    btnPx: Float,
    gapPx: Float,
    edgePx: Float,
    metaColor: Color,
    onActionClick: (RevealCircleAction) -> Unit
) {
    val density = LocalDensity.current
    Box(modifier = Modifier.fillMaxSize()) {
        actions.forEachIndexed { index, action ->
            // Ported directly from ItemListRevealButtonGeometry.calculate (ItemListRevealMotion.swift:90-120)
            val outside = edgePx + index * (btnPx + gapPx)
            val end = outside + btnPx + edgePx
            val start = end - btnPx + 2f * gapPx
            var scale = ((distancePx - start) / max(1f, end - start)).coerceIn(0f, 1f)
            var opacity = scale
            var widthPx = btnPx
            var centerFromEdge = outside + widthPx / 2f

            if (index == 0) {
                val stretchedW = btnPx + max(0f, distancePx - openPx)
                val expandedW = max(btnPx, distancePx - 2f * edgePx)
                widthPx = stretchedW + (expandedW - stretchedW) * consolidation
                centerFromEdge = edgePx + widthPx / 2f
            }
            if (distancePx > openPx + 0.001f) {
                if (index == 0) {
                    scale = 1f
                    opacity = 1f
                } else {
                    centerFromEdge += distancePx - openPx
                    scale = 1f - consolidation
                    opacity = (1f - min(1f, distancePx / max(1f, confirmPx)) * 0.7f) * (1f - consolidation)
                }
            }
            if (opacity >= 0.01f) {
                val pillWidthDp = with(density) { widthPx.toDp() }
                val edgeOffsetPx = (centerFromEdge - widthPx / 2f).coerceAtLeast(edgePx)
                val edgeOffsetDp = with(density) { edgeOffsetPx.toDp() }
                val alignMod = if (isLeftSide) {
                    Modifier.align(Alignment.CenterStart).padding(start = edgeOffsetDp)
                } else {
                    Modifier.align(Alignment.CenterEnd).padding(end = edgeOffsetDp)
                }
                Column(
                    modifier = alignMod
                        .graphicsLayer {
                            alpha = opacity
                            scaleX = scale
                            scaleY = scale
                        },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .width(pillWidthDp)
                            .height(50.dp)
                            .clip(RoundedCornerShape(25.dp))
                            .background(action.fill)
                            .iosBounceClickable(scaleDown = 0.90f) { onActionClick(action) },
                        contentAlignment = Alignment.Center
                    ) {
                        IosIcon(action.icon, action.label, tint = Color.White, modifier = Modifier.size(21.dp))
                    }
                    Spacer(Modifier.height(4.dp))
                    IosText(
                        text = action.label,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Normal,
                        color = metaColor,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatRowContent(
    chat: Chat,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    isPreview: Boolean = false
) {
    val isDark = IosColors.isDark
    val context = LocalContext.current
    val view = LocalView.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val hasUnread = chat.unreadCount > 0 || (!chat.isRead && !chat.lastMessageIsOutgoing)
    val rowBg by animateColorAsState(
        targetValue = when {
            isPreview -> Color.Transparent
            isSelectionMode && isSelected -> TgChatListColors.selectedBg(isDark)
            isPressed -> TgChatListColors.pressedBg(isDark, chat.isPinned)
            chat.isPinned -> TgChatListColors.pinnedBg(isDark)
            else -> TgChatListColors.listBg(isDark)
        },
        animationSpec = tween(75),
        label = "tg_row_bg"
    )
    val badgeBg = if (chat.isMuted) TgChatListColors.badgeMutedBg(isDark) else TgChatListColors.badgeActiveBg(isDark)
    val badgeFg = if (chat.isMuted) TgChatListColors.badgeMutedFg(isDark) else TgChatListColors.badgeActiveFg(isDark)
    val metaColor = TgChatListColors.metaText(isDark)
    val showTwoLines = !chat.hasDraft && !chat.isGroup && !chat.isChannel

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 76.dp)
            .background(rowBg)
            .then(
                if (isPreview) Modifier
                else Modifier.combinedClickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = { onClick() },
                    onLongClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        if (!isSelectionMode) onLongPress()
                    }
                )
            )
            .padding(start = 16.dp, end = 18.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!isPreview) {
            AnimatedVisibility(
                visible = isSelectionMode,
                enter = expandHorizontally(spring(dampingRatio = 0.82f, stiffness = 420f)) + fadeIn(tween(130)),
                exit = shrinkHorizontally(tween(150)) + fadeOut(tween(100))
            ) {
                Box(
                    modifier = Modifier
                        .padding(end = 12.dp)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(if (isSelected) TgChatListColors.checkFill(isDark) else Color.Transparent)
                        .border(1.5.dp, if (isSelected) TgChatListColors.checkFill(isDark) else TgChatListColors.checkStroke(isDark), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    if (isSelected) {
                        IosIcon(IosSymbols.Checkmark, "Dipilih", tint = TgChatListColors.checkFg(isDark), modifier = Modifier.size(13.dp))
                    }
                }
            }
        }

        // Exact 60dp avatar (monogram 26sp) with no white ring
        Box(modifier = Modifier.size(60.dp)) {
            Box(modifier = Modifier.size(60.dp).clip(CircleShape)) {
                IosMonogramAvatar(name = chat.name, size = 60.dp, fontSize = 26.sp)
                if (chat.avatarUrl.isNotBlank()) {
                    val req = remember(chat.avatarUrl) {
                        ImageRequest.Builder(context)
                            .data(chat.avatarUrl)
                            .crossfade(false)
                            .size(120)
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
                modifier = Modifier.align(Alignment.BottomEnd).offset(x = (-1).dp, y = (-1).dp),
                enter = scaleIn(spring(dampingRatio = 0.65f, stiffness = 450f)) + fadeIn(tween(150)),
                exit = scaleOut(tween(110)) + fadeOut(tween(110))
            ) {
                Box(
                    modifier = Modifier
                        .size(15.dp)
                        .clip(CircleShape)
                        .background(if (isPreview) (if (isDark) Color(0xFF1C1C1D) else Color(0xFFFFFFFF)) else rowBg)
                        .padding(2.5.dp)
                        .clip(CircleShape)
                        .background(TgChatListColors.onlineDot(isDark))
                )
            }
        }

        Spacer(Modifier.width(8.dp))

        Column(modifier = Modifier.weight(1f)) {
            // Top line: Icon + Name + Mute + Fav | Status Tick + Date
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
                        IosIcon(IosSymbols.Megaphone, null, tint = metaColor, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                    } else if (chat.isGroup) {
                        IosIcon(IosSymbols.PersonGroup, null, tint = metaColor, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                    }
                    IosText(
                        text = chat.name,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp,
                        letterSpacing = (-0.25).sp,
                        color = TgChatListColors.title(isDark),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (chat.isMuted) {
                        Spacer(Modifier.width(4.dp))
                        IosIcon(IosSymbols.BellSlash, "Dibisukan", tint = TgChatListColors.muteIcon(isDark), modifier = Modifier.size(13.dp))
                    }
                    if (chat.isFavorite) {
                        Spacer(Modifier.width(4.dp))
                        IosIcon(IosSymbols.StarFill, "Favorit", tint = IosColors.orange, modifier = Modifier.size(11.dp))
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (chat.lastMessageIsOutgoing && !chat.hasDraft) {
                        ChatMessageStatusTick(status = chat.lastMessageStatus)
                        Spacer(Modifier.width(3.dp))
                    }
                    IosText(
                        text = chat.timestamp,
                        fontSize = 14.sp,
                        color = metaColor,
                        tabular = true
                    )
                }
            }

            Spacer(Modifier.height(2.dp))

            // Bottom line: Draft / Preview (up to 2 lines) | Pin or Unread Badge (20dp)
            Row(verticalAlignment = Alignment.Top) {
                Row(modifier = Modifier.weight(1f)) {
                    if (chat.hasDraft) {
                        IosText("Draf: ", fontSize = 15.sp, lineHeight = 19.sp, color = TgChatListColors.draft(isDark))
                    } else if (chat.lastMessageIsOutgoing && chat.isGroup && !isPreview) {
                        IosText("Anda: ", fontSize = 15.sp, lineHeight = 19.sp, color = TgChatListColors.title(isDark))
                    }
                    IosText(
                        text = if (chat.hasDraft) chat.draftText else EncryptedMediaHelper.formatMediaPreview(chat.lastMessage),
                        fontSize = 15.sp,
                        lineHeight = 19.sp,
                        maxLines = if (showTwoLines || isPreview) 2 else 1,
                        overflow = TextOverflow.Ellipsis,
                        color = if (chat.hasDraft) metaColor else metaColor,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (chat.isPinned && !hasUnread) {
                    Spacer(Modifier.width(8.dp))
                    IosIcon(
                        imageVector = IosSymbols.PinFill,
                        contentDescription = "Disematkan",
                        tint = TgChatListColors.pinnedBadge(isDark),
                        modifier = Modifier.padding(top = 3.dp).size(14.dp)
                    )
                }
                AnimatedVisibility(
                    visible = hasUnread,
                    enter = scaleIn(spring(dampingRatio = 0.65f, stiffness = 460f)) + fadeIn(tween(120)),
                    exit = scaleOut(tween(110)) + fadeOut(tween(100))
                ) {
                    Box(
                        modifier = Modifier
                            .padding(start = 8.dp, top = 2.dp)
                            .defaultMinSize(minWidth = 20.dp)
                            .height(20.dp)
                            .clip(CircleShape)
                            .background(badgeBg)
                            .padding(horizontal = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        IosText(
                            text = when {
                                chat.unreadCount > 99 -> "99+"
                                chat.unreadCount > 0 -> chat.unreadCount.toString()
                                else -> ""
                            },
                            color = badgeFg,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            tabular = true
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ActionBarItem(
    icon: ImageVector,
    label: String,
    isDestructive: Boolean = false,
    onClick: () -> Unit
) {
    val tint = if (isDestructive) (if (IosColors.isDark) Color(0xFFEB5545) else Color(0xFFFF3B30)) else TgChatListColors.accent(IosColors.isDark)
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

package com.jayra.app.ui.chatlist

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jayra.app.R
import com.jayra.app.model.ChatFilter
import com.jayra.app.model.MessageStatus
import com.jayra.app.ui.ios.IosColors
import com.jayra.app.ui.ios.IosDivider
import com.jayra.app.ui.ios.IosIcon
import com.jayra.app.ui.ios.IosSymbols
import com.jayra.app.ui.ios.IosText
import com.jayra.app.ui.theme.SFProFontFamily
import com.jayra.app.ui.theme.iosBounceClickable
import com.jayra.app.ui.theme.iosShimmer
import io.github.alexzhirkevich.cupertino.icons.CupertinoIcons
import io.github.alexzhirkevich.cupertino.icons.outlined.MagnifyingGlass
import io.github.alexzhirkevich.cupertino.icons.outlined.Xmark
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

internal fun ChatFilter.indonesianLabel(): String = when (this) {
    ChatFilter.ALL -> "Semua"
    ChatFilter.UNREAD -> "Belum Dibaca"
    ChatFilter.FAVORITES -> "Favorit"
    ChatFilter.GROUPS -> "Grup"
    ChatFilter.CHANNELS -> "Saluran"
    ChatFilter.DRAFTS -> "Draf"
}

/**
 * Telegram-iOS Search Bar (DefaultDarkPresentationTheme.swift:455-460, 509-510;
 * DefaultDayPresentationTheme.swift:565-566).
 */
@Composable
fun JayraSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    focusRequester: FocusRequester? = null,
    onActivate: (() -> Unit)? = null,
    onSearchSubmit: () -> Unit = {}
) {
    val isDark = IosColors.isDark
    val barBg = if (isDark) Color(0xFF272728) else Color(0xFFE9E9E9)
    val placeholderTint = if (isDark) Color(0xFF98989E) else Color(0xFF8E8E93)
    val textColor = if (isDark) Color.White else Color.Black
    val clearBg = if (isDark) Color(0xFF8B9197) else Color(0xFF8E8E93)
    val showCenteredIdle = !enabled && query.isEmpty()
    val fieldModifier = if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(barBg)
            .clickable(
                enabled = !enabled && onActivate != null,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { onActivate?.invoke() }
            )
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!showCenteredIdle) {
            IosIcon(
                imageVector = CupertinoIcons.Default.MagnifyingGlass,
                contentDescription = "Cari",
                tint = placeholderTint,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(7.dp))
        }
        BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            enabled = enabled,
            singleLine = true,
            cursorBrush = SolidColor(TgChatListColors.accent(isDark)),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearchSubmit() }),
            textStyle = TextStyle(
                fontFamily = SFProFontFamily,
                fontSize = 16.sp,
                color = textColor
            ),
            modifier = fieldModifier
                .weight(1f)
                .testTag("chat_search_input"),
            decorationBox = { innerTextField ->
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = if (showCenteredIdle) Alignment.Center else Alignment.CenterStart
                ) {
                    if (query.isEmpty()) {
                        if (showCenteredIdle) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                IosIcon(
                                    imageVector = CupertinoIcons.Default.MagnifyingGlass,
                                    contentDescription = "Cari",
                                    tint = placeholderTint,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(5.dp))
                                IosText("Cari", fontSize = 16.sp, color = placeholderTint, maxLines = 1)
                            }
                        } else {
                            IosText("Cari", fontSize = 16.sp, color = placeholderTint, maxLines = 1)
                        }
                    }
                    innerTextField()
                }
            }
        )
        AnimatedVisibility(
            visible = query.isNotEmpty(),
            enter = fadeIn(tween(120)) + scaleIn(tween(120), initialScale = 0.72f),
            exit = fadeOut(tween(100)) + scaleOut(tween(100), targetScale = 0.72f)
        ) {
            Box(
                modifier = Modifier
                    .padding(start = 6.dp)
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(clearBg)
                    .iosBounceClickable(scaleDown = 0.88f, haptic = false) { onQueryChange("") },
                contentAlignment = Alignment.Center
            ) {
                IosIcon(
                    imageVector = CupertinoIcons.Default.Xmark,
                    contentDescription = "Hapus pencarian",
                    tint = if (isDark) Color(0xFF1C1C1D) else Color.White,
                    modifier = Modifier.size(9.dp)
                )
            }
        }
    }
}

private data class TabFrame(val leftPx: Float, val widthPx: Float)

/**
 * Floating Capsule Folder Tab Bar matched directly to ChatListFilterTabContainerNode.swift:
 * - Capsule height 44dp, cornerRadius 22dp, horizontal inset 16dp (line 701-707)
 * - Sliding selection pill height 36dp, horizontal pad 10dp each side (line 719, 956)
 * - Title Font.medium(14sp), tab spacing 26dp, badge 18dp gap 4dp (line 216, 304, 360, 879)
 * - Badge selection rule: unreadHasUnmuted ? 1 : selectionFraction, alpha = f^2 (line 316-320)
 */
@Composable
fun FilterChipRow(
    selectedFilter: ChatFilter,
    onFilterSelected: (ChatFilter) -> Unit,
    unreadCount: Int = 0,
    modifier: Modifier = Modifier,
    counts: Map<ChatFilter, Int> = emptyMap(),
    mutedFilters: Set<ChatFilter> = emptySet(),
    pagerProgress: Float? = null,
    unmutedFilters: Set<ChatFilter>? = null
) {
    val isDark = IosColors.isDark
    val density = LocalDensity.current
    val scrollState = rememberScrollState()
    val entries = ChatFilter.entries
    val selectedIndex = entries.indexOf(selectedFilter).coerceAtLeast(0)
    val continuousPos = (pagerProgress ?: selectedIndex.toFloat()).coerceIn(0f, (entries.size - 1).toFloat())

    val tabFrames = remember { mutableStateMapOf<Int, TabFrame>() }
    var viewportWidthPx by remember { mutableIntStateOf(0) }

    val capsuleBg = if (isDark) Color(0xEC1C1C1D) else Color(0xF0EFEFF4)
    val capsuleBorder = if (isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.06f)
    val pillBg = if (isDark) Color(0xFF333336) else Color.White
    val pillBorder = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.07f)
    val activeTitleColor = if (isDark) Color.White else Color.Black
    val inactiveTitleColor = if (isDark) Color(0xFF8D8E93) else Color(0xFF8E8E93)

    val pillPadPx = with(density) { 10.dp.toPx() }
    val lowIdx = floor(continuousPos).toInt().coerceIn(0, entries.lastIndex)
    val highIdx = ceil(continuousPos).toInt().coerceIn(0, entries.lastIndex)
    val t = (continuousPos - lowIdx).coerceIn(0f, 1f)
    val lowFrame = tabFrames[lowIdx]
    val highFrame = tabFrames[highIdx]

    val hasPillBounds = lowFrame != null && highFrame != null
    val pillLeftPx = if (hasPillBounds) {
        (lowFrame!!.leftPx * (1f - t) + highFrame!!.leftPx * t) - pillPadPx
    } else 0f
    val pillWidthPx = if (hasPillBounds) {
        (lowFrame!!.widthPx * (1f - t) + highFrame!!.widthPx * t) + pillPadPx * 2f
    } else 0f

    LaunchedEffect(selectedIndex, tabFrames.size, viewportWidthPx) {
        val frame = tabFrames[selectedIndex] ?: return@LaunchedEffect
        if (viewportWidthPx <= 0) return@LaunchedEffect
        val targetScroll = (frame.leftPx + frame.widthPx * 0.5f - viewportWidthPx * 0.5f)
            .roundToInt()
            .coerceIn(0, scrollState.maxValue)
        scrollState.animateScrollTo(targetScroll, tween(260))
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(44.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(capsuleBg)
            .border(0.5.dp, capsuleBorder, RoundedCornerShape(22.dp))
            .onSizeChanged { viewportWidthPx = it.width }
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .horizontalScroll(scrollState)
                .padding(horizontal = 14.dp)
        ) {
            // Sliding selection pill (height 36dp, vertically centered inside 44dp capsule)
            if (hasPillBounds && pillWidthPx > 1f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .offset { IntOffset(pillLeftPx.roundToInt().coerceAtLeast(0), 0) }
                        .width(with(density) { pillWidthPx.toDp() })
                        .height(36.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(pillBg)
                        .border(0.5.dp, pillBorder, RoundedCornerShape(18.dp))
                )
            }

            Row(
                modifier = Modifier.fillMaxHeight(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(26.dp)
            ) {
                entries.forEachIndexed { index, filter ->
                    val selectionFraction = (1f - abs(continuousPos - index)).coerceIn(0f, 1f)
                    val titleColor = lerp(inactiveTitleColor, activeTitleColor, selectionFraction)

                    val badgeCount = if (counts.isNotEmpty()) {
                        counts[filter] ?: 0
                    } else {
                        if (filter == ChatFilter.UNREAD) unreadCount else 0
                    }
                    val hasUnmuted = when {
                        unmutedFilters != null -> filter in unmutedFilters
                        else -> filter !in mutedFilters
                    }
                    // Exact ChatListFilterTabContainerNode.swift:316-320 rule
                    val badgeSelFraction = if (hasUnmuted) 1f else selectionFraction
                    val badgeBg = lerp(
                        TgChatListColors.badgeMutedBg(isDark),
                        TgChatListColors.badgeActiveBg(isDark),
                        badgeSelFraction * badgeSelFraction
                    )
                    val badgeFg = lerp(
                        TgChatListColors.badgeMutedFg(isDark),
                        TgChatListColors.badgeActiveFg(isDark),
                        badgeSelFraction * badgeSelFraction
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxHeight()
                            .onGloballyPositioned { coords ->
                                tabFrames[index] = TabFrame(coords.positionInParent().x, coords.size.width.toFloat())
                            }
                            .iosBounceClickable(scaleDown = 0.94f, haptic = false) {
                                onFilterSelected(filter)
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IosText(
                            text = filter.indonesianLabel(),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = (-0.15).sp,
                            color = titleColor,
                            maxLines = 1
                        )
                        if (badgeCount > 0) {
                            Spacer(Modifier.width(4.dp))
                            Box(
                                modifier = Modifier
                                    .defaultMinSize(minWidth = 18.dp)
                                    .height(18.dp)
                                    .clip(CircleShape)
                                    .background(badgeBg)
                                    .padding(horizontal = 5.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                IosText(
                                    text = if (badgeCount > 99) "99+" else badgeCount.toString(),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = badgeFg,
                                    maxLines = 1,
                                    tabular = true
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ChatMessageStatusTick(
    status: MessageStatus,
    modifier: Modifier = Modifier
) {
    val isDark = IosColors.isDark
    // DefaultDarkPresentationTheme.swift:498 (white) & DefaultDayPresentationTheme.swift:554 (#0088FF)
    val readColor = if (isDark) Color.White else Color(0xFF0088FF)
    val sentColor = if (isDark) Color(0xFF8D8E93) else Color(0xFF8E8E93)
    when (status) {
        MessageStatus.SENDING -> Image(
            painter = painterResource(R.drawable.ic_pending_clock),
            contentDescription = "Mengirim",
            colorFilter = ColorFilter.tint(sentColor),
            modifier = modifier.size(13.dp)
        )
        MessageStatus.SENT -> Image(
            painter = painterResource(R.drawable.ic_check),
            contentDescription = "Terkirim",
            colorFilter = ColorFilter.tint(readColor.copy(alpha = if (isDark) 0.7f else 0.9f)),
            modifier = modifier.size(14.dp)
        )
        MessageStatus.DELIVERED -> Image(
            painter = painterResource(R.drawable.ic_double_check),
            contentDescription = "Diterima",
            colorFilter = ColorFilter.tint(sentColor),
            modifier = modifier.size(15.dp)
        )
        MessageStatus.READ -> Image(
            painter = painterResource(R.drawable.ic_double_check),
            contentDescription = "Dibaca",
            colorFilter = ColorFilter.tint(readColor),
            modifier = modifier.size(15.dp)
        )
        MessageStatus.FAILED,
        MessageStatus.FAILED_ENCRYPTION,
        MessageStatus.FAILED_NETWORK -> IosIcon(
            imageVector = IosSymbols.ExclamationCircle,
            contentDescription = "Gagal",
            tint = if (isDark) Color(0xFFEB5545) else Color(0xFFFF3B30),
            modifier = modifier.size(14.dp)
        )
    }
}

@Composable
fun ShimmerChatList(itemCount: Int = 8) {
    val isDark = IosColors.isDark
    val base = IosColors.shimmerBase
    val highlight = IosColors.shimmerHighlight
    Column(modifier = Modifier.fillMaxWidth()) {
        repeat(itemCount) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(76.dp)
                    .padding(start = 16.dp, end = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(60.dp)
                        .clip(CircleShape)
                        .iosShimmer(baseColor = base, highlightColor = highlight)
                )
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.46f)
                            .height(15.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .iosShimmer(baseColor = base, highlightColor = highlight)
                    )
                    Spacer(Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.76f)
                            .height(12.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .iosShimmer(baseColor = base, highlightColor = highlight)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Box(
                    modifier = Modifier
                        .width(34.dp)
                        .height(11.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .iosShimmer(baseColor = base, highlightColor = highlight)
                )
            }
            IosDivider(startIndent = 84.dp, color = TgChatListColors.separator(isDark))
        }
    }
}

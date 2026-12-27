package com.jayra.app.ui.chatlist

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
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
import io.github.alexzhirkevich.cupertino.icons.outlined.*

internal fun ChatFilter.indonesianLabel(): String = when (this) {
    ChatFilter.ALL -> "Semua"
    ChatFilter.UNREAD -> "Belum Dibaca"
    ChatFilter.FAVORITES -> "Favorit"
    ChatFilter.GROUPS -> "Grup"
    ChatFilter.CHANNELS -> "Saluran"
    ChatFilter.DRAFTS -> "Draf"
}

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
    val fieldModifier = if (focusRequester != null) {
        Modifier.weight(1f).focusRequester(focusRequester)
    } else {
        Modifier.weight(1f)
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(IosColors.fieldFill)
            .clickable(
                enabled = !enabled && onActivate != null,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { onActivate?.invoke() }
            )
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IosIcon(
            imageVector = CupertinoIcons.Default.MagnifyingGlass,
            contentDescription = "Cari",
            tint = IosColors.secondaryLabel,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(7.dp))
        BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            enabled = enabled,
            singleLine = true,
            cursorBrush = SolidColor(IosColors.blue),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearchSubmit() }),
            textStyle = TextStyle(
                fontFamily = SFProFontFamily,
                fontSize = 17.sp,
                color = IosColors.label
            ),
            modifier = fieldModifier.testTag("chat_search_input"),
            decorationBox = { innerTextField ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        IosText(
                            text = "Cari",
                            fontSize = 17.sp,
                            color = IosColors.secondaryLabel,
                            maxLines = 1
                        )
                    }
                    innerTextField()
                }
            }
        )
        AnimatedVisibility(
            visible = query.isNotEmpty(),
            enter = fadeIn(tween(120)) + scaleIn(tween(120), initialScale = 0.7f),
            exit = fadeOut(tween(100)) + scaleOut(tween(100), targetScale = 0.7f)
        ) {
            Box(
                modifier = Modifier
                    .padding(start = 6.dp)
                    .size(17.dp)
                    .clip(CircleShape)
                    .background(IosColors.iconMuted)
                    .iosBounceClickable(scaleDown = 0.88f, haptic = false) {
                        onQueryChange("")
                    },
                contentAlignment = Alignment.Center
            ) {
                IosIcon(
                    imageVector = CupertinoIcons.Default.Xmark,
                    contentDescription = "Hapus pencarian",
                    tint = if (IosColors.isDark) Color(0xFF1C1C1E) else Color.White,
                    modifier = Modifier.size(9.dp)
                )
            }
        }
    }
}

@Composable
fun FilterChipRow(
    selectedFilter: ChatFilter,
    onFilterSelected: (ChatFilter) -> Unit,
    unreadCount: Int = 0,
    modifier: Modifier = Modifier
) {
    val activeBg = IosColors.blue.copy(alpha = if (IosColors.isDark) 0.24f else 0.14f)
    val inactiveBg = IosColors.chipInactive

    LazyRow(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(ChatFilter.entries, key = { it.name }) { filter ->
            val isSelected = filter == selectedFilter
            val bg by animateColorAsState(
                targetValue = if (isSelected) activeBg else inactiveBg,
                animationSpec = tween(160),
                label = "filter_bg"
            )
            val textColor by animateColorAsState(
                targetValue = if (isSelected) IosColors.blue else IosColors.secondaryLabel,
                animationSpec = tween(160),
                label = "filter_text"
            )
            Row(
                modifier = Modifier
                    .height(31.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(bg)
                    .iosBounceClickable(scaleDown = 0.94f, haptic = false) {
                        onFilterSelected(filter)
                    }
                    .padding(horizontal = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                IosText(
                    text = filter.indonesianLabel(),
                    fontSize = 14.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    color = textColor,
                    maxLines = 1
                )
                if (filter == ChatFilter.UNREAD && unreadCount > 0) {
                    Spacer(Modifier.width(5.dp))
                    IosText(
                        text = if (unreadCount > 99) "99+" else unreadCount.toString(),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isSelected) IosColors.blue else IosColors.iconMuted,
                        tabular = true
                    )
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
    val readColor = IosColors.blue
    val mutedColor = IosColors.iconMuted
    when (status) {
        MessageStatus.SENDING -> Image(
            painter = painterResource(R.drawable.ic_pending_clock),
            contentDescription = "Mengirim",
            colorFilter = ColorFilter.tint(mutedColor),
            modifier = modifier.size(13.dp)
        )
        MessageStatus.SENT -> Image(
            painter = painterResource(R.drawable.ic_check),
            contentDescription = "Terkirim",
            colorFilter = ColorFilter.tint(mutedColor),
            modifier = modifier.size(14.dp)
        )
        MessageStatus.DELIVERED -> Image(
            painter = painterResource(R.drawable.ic_double_check),
            contentDescription = "Diterima",
            colorFilter = ColorFilter.tint(mutedColor),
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
            tint = IosColors.red,
            modifier = modifier.size(14.dp)
        )
    }
}

@Composable
fun ShimmerChatList(itemCount: Int = 8) {
    val base = IosColors.shimmerBase
    val highlight = IosColors.shimmerHighlight
    Column(modifier = Modifier.fillMaxWidth()) {
        repeat(itemCount) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(76.dp)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .iosShimmer(baseColor = base, highlightColor = highlight)
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.48f)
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
            IosDivider(startIndent = 84.dp)
        }
    }
}

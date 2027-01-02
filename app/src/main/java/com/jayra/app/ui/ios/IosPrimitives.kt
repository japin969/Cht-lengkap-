package com.jayra.app.ui.ios
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.activity.compose.BackHandler

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.jayra.app.ui.theme.IOSBlue
import com.jayra.app.ui.theme.IOSBlueDark
import com.jayra.app.ui.theme.IOSGray
import com.jayra.app.ui.theme.IOSGray2
import com.jayra.app.ui.theme.IOSGray2Dark
import com.jayra.app.ui.theme.IOSGray5
import com.jayra.app.ui.theme.IOSGray5Dark
import com.jayra.app.ui.theme.IOSGray6
import com.jayra.app.ui.theme.IOSGray6Dark
import com.jayra.app.ui.theme.IOSGrayDark
import com.jayra.app.ui.theme.IOSGreen
import com.jayra.app.ui.theme.IOSGreenDark
import com.jayra.app.ui.theme.IOSIndigo
import com.jayra.app.ui.theme.IOSLabel
import com.jayra.app.ui.theme.IOSLabelDark
import com.jayra.app.ui.theme.IOSOrange
import com.jayra.app.ui.theme.IOSRed
import com.jayra.app.ui.theme.IOSRedDark
import com.jayra.app.ui.theme.IOSSecondaryLabel
import com.jayra.app.ui.theme.IOSSecondaryLabelDark
import com.jayra.app.ui.theme.IOSSecondarySystemBackgroundDark
import com.jayra.app.ui.theme.IOSSeparatorDark
import com.jayra.app.ui.theme.IOSSeparatorOpaque
import com.jayra.app.ui.theme.IOSSystemBackground
import com.jayra.app.ui.theme.IOSSystemBackgroundDark
import com.jayra.app.ui.theme.IOSTeal
import com.jayra.app.ui.theme.LocalJayraDarkTheme
import com.jayra.app.ui.theme.SFProFontFamily
import com.jayra.app.ui.theme.iosBounceClickable
import io.github.alexzhirkevich.cupertino.icons.CupertinoIcons
import io.github.alexzhirkevich.cupertino.icons.outlined.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sign
import kotlin.math.sin
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import kotlin.math.roundToInt
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.runtime.mutableStateMapOf

object IosColors {
    val isDark: Boolean
        @Composable @ReadOnlyComposable
        get() = LocalJayraDarkTheme.current

    val blue: Color
        @Composable @ReadOnlyComposable
        get() = if (isDark) IOSBlueDark else IOSBlue

    val indigo: Color = IOSIndigo

    val green: Color
        @Composable @ReadOnlyComposable
        get() = if (isDark) IOSGreenDark else IOSGreen

    val red: Color
        @Composable @ReadOnlyComposable
        get() = if (isDark) IOSRedDark else IOSRed

    val orange: Color = IOSOrange

    val gray: Color
        @Composable @ReadOnlyComposable
        get() = if (isDark) IOSGrayDark else IOSGray

    val background: Color
        @Composable @ReadOnlyComposable
        get() = if (isDark) IOSSystemBackgroundDark else IOSSystemBackground

    val surface: Color
        @Composable @ReadOnlyComposable
        get() = if (isDark) IOSSecondarySystemBackgroundDark else Color.White

    val elevatedSurface: Color
        @Composable @ReadOnlyComposable
        get() = if (isDark) Color(0xFF252527) else Color(0xFFFFFFFF)

    val fieldFill: Color
        @Composable @ReadOnlyComposable
        get() = if (isDark) Color(0xFF1C1C1E) else Color(0x1F767680)

    val chipInactive: Color
        @Composable @ReadOnlyComposable
        get() = if (isDark) Color(0xFF1C1C1E) else Color(0x14767680)

    val label: Color
        @Composable @ReadOnlyComposable
        get() = if (isDark) IOSLabelDark else IOSLabel

    val secondaryLabel: Color
        @Composable @ReadOnlyComposable
        get() = if (isDark) IOSSecondaryLabelDark else IOSSecondaryLabel

    val tertiaryLabel: Color
        @Composable @ReadOnlyComposable
        get() = if (isDark) Color(0x5CEBEBF5) else Color(0x4C3C3C43)

    val iconMuted: Color
        @Composable @ReadOnlyComposable
        get() = if (isDark) IOSGray2Dark else IOSGray2

    val separator: Color
        @Composable @ReadOnlyComposable
        get() = if (isDark) IOSSeparatorDark.copy(alpha = 0.65f) else IOSSeparatorOpaque.copy(alpha = 0.78f)

    val hairlineBorder: Color
        @Composable @ReadOnlyComposable
        get() = if (isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.08f)

    val pressHighlight: Color
        @Composable @ReadOnlyComposable
        get() = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f)

    val selectedRowBg: Color
        @Composable @ReadOnlyComposable
        get() = if (isDark) IOSBlueDark.copy(alpha = 0.14f) else IOSBlue.copy(alpha = 0.08f)

    val shimmerBase: Color
        @Composable @ReadOnlyComposable
        get() = if (isDark) IOSGray6Dark else IOSGray5

    val shimmerHighlight: Color
        @Composable @ReadOnlyComposable
        get() = if (isDark) IOSGray5Dark else IOSGray6

    val pillBg: Color
        @Composable @ReadOnlyComposable
        get() = if (isDark) Color(0xFF1C1C1E) else Color(0xFFF2F2F7)

    val archiveTint: Color
        @Composable @ReadOnlyComposable
        get() = if (isDark) Color(0xFF3A3A3C) else Color(0xFF8E8E93)
}

@Composable
fun IosText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = IosColors.label,
    fontSize: TextUnit = 15.sp,
    fontWeight: FontWeight = FontWeight.Normal,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    lineHeight: TextUnit = TextUnit.Unspecified,
    textAlign: TextAlign = TextAlign.Unspecified,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    tabular: Boolean = false,
    fontFamily: androidx.compose.ui.text.font.FontFamily = SFProFontFamily
) {
    val renderedEmojiText = androidx.compose.runtime.remember(text) {
        com.jayra.app.util.EmojiParser.parse(text)
    }
    BasicText(
        text = renderedEmojiText,
        modifier = modifier,
        maxLines = maxLines,
        overflow = overflow,
        style = TextStyle(
            fontFamily = fontFamily,
            fontSize = fontSize,
            fontWeight = fontWeight,
            color = color,
            letterSpacing = letterSpacing,
            lineHeight = lineHeight,
            textAlign = textAlign,
            fontFeatureSettings = if (tabular) "tnum" else null
        )
    )
}

@Composable
fun IosText(
    text: androidx.compose.ui.text.AnnotatedString,
    modifier: Modifier = Modifier,
    color: Color = IosColors.label,
    fontSize: TextUnit = 15.sp,
    fontWeight: FontWeight = FontWeight.Normal,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    lineHeight: TextUnit = TextUnit.Unspecified,
    textAlign: TextAlign = TextAlign.Unspecified,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    tabular: Boolean = false,
    fontFamily: androidx.compose.ui.text.font.FontFamily = SFProFontFamily
) {
    BasicText(
        text = text,
        modifier = modifier,
        maxLines = maxLines,
        overflow = overflow,
        style = TextStyle(
            fontFamily = fontFamily,
            fontSize = fontSize,
            fontWeight = fontWeight,
            color = color,
            letterSpacing = letterSpacing,
            lineHeight = lineHeight,
            textAlign = textAlign,
            fontFeatureSettings = if (tabular) "tnum" else null
        )
    )
}

@Composable
fun IosIcon(
    imageVector: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = IosColors.label
) {
    Image(
        imageVector = imageVector,
        contentDescription = contentDescription,
        modifier = modifier,
        contentScale = ContentScale.Fit,
        colorFilter = if (tint == Color.Unspecified) null else ColorFilter.tint(tint)
    )
}

@Composable
fun IosIcon(
    painter: androidx.compose.ui.graphics.painter.Painter,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = IosColors.label
) {
    Image(
        painter = painter,
        contentDescription = contentDescription,
        modifier = modifier,
        contentScale = ContentScale.Fit,
        colorFilter = if (tint == Color.Unspecified) null else ColorFilter.tint(tint)
    )
}

@Composable
fun IosDivider(
    modifier: Modifier = Modifier,
    startIndent: Dp = 0.dp,
    endIndent: Dp = 0.dp,
    color: Color = IosColors.separator
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = startIndent, end = endIndent)
            .height(0.5.dp)
            .background(color)
    )
}

/**
 * Elastic iOS UIScrollView-style rubber-band overscroll.
 * Runs translation strictly in graphicsLayer (zero recomposition per frame).
 */
fun Modifier.iosRubberBandOverscroll(
    maxOverscrollDp: Dp = 110.dp,
    resistance: Float = 0.44f,
    enableTop: Boolean = true,
    enableBottom: Boolean = true,
    onPullProgress: ((Float) -> Unit)? = null
): Modifier = composed {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val maxPx = with(density) { maxOverscrollDp.toPx() }
    val translation = remember { Animatable(0f) }
    var rawPull by remember { mutableStateOf(0f) }
    var snapJob by remember { mutableStateOf<Job?>(null) }

    fun rubber(raw: Float): Float {
        val a = abs(raw)
        val damped = maxPx * (1f - 1f / (1f + (a * resistance) / maxPx))
        return sign(raw) * damped
    }

    fun settleToZero() {
        rawPull = 0f
        snapJob?.cancel()
        snapJob = scope.launch {
            translation.animateTo(
                targetValue = 0f,
                animationSpec = spring(dampingRatio = 0.86f, stiffness = 360f)
            )
            onPullProgress?.invoke(0f)
        }
    }

    val connection = remember(maxPx, resistance, enableTop, enableBottom) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || rawPull == 0f || available.y == 0f) {
                    return Offset.Zero
                }
                val opposing = sign(available.y) != sign(rawPull)
                if (!opposing) return Offset.Zero
                val nextRaw = if (sign(rawPull + available.y) != sign(rawPull)) 0f else rawPull + available.y
                val consumedY = nextRaw - rawPull
                rawPull = nextRaw
                val mapped = rubber(rawPull)
                snapJob?.cancel()
                snapJob = scope.launch {
                    translation.snapTo(mapped)
                    onPullProgress?.invoke((mapped / maxPx).coerceIn(-1f, 1f))
                }
                return Offset(0f, consumedY)
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (source != NestedScrollSource.UserInput || available.y == 0f) return Offset.Zero
                if (available.y > 0f && !enableTop) return Offset.Zero
                if (available.y < 0f && !enableBottom) return Offset.Zero
                rawPull += available.y
                val mapped = rubber(rawPull)
                snapJob?.cancel()
                snapJob = scope.launch {
                    translation.snapTo(mapped)
                    onPullProgress?.invoke((mapped / maxPx).coerceIn(-1f, 1f))
                }
                return Offset(0f, available.y)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (rawPull != 0f) {
                    settleToZero()
                }
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                val vy = available.y
                if (abs(vy) > 450f && ((vy > 0f && enableTop) || (vy < 0f && enableBottom))) {
                    val kick = (vy * 0.018f).coerceIn(-maxPx * 0.38f, maxPx * 0.38f)
                    snapJob?.cancel()
                    snapJob = scope.launch {
                        translation.animateTo(
                            targetValue = kick,
                            animationSpec = tween(durationMillis = 85)
                        )
                        translation.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(dampingRatio = 0.80f, stiffness = 320f)
                        )
                        onPullProgress?.invoke(0f)
                    }
                } else if (translation.value != 0f) {
                    settleToZero()
                }
                return Velocity.Zero
            }
        }
    }

    this
        .nestedScroll(connection)
        .graphicsLayer { translationY = translation.value }
}

// Exact Telegram-iOS AvatarPlaceholderColors.swift pairs (stored [bottom, top], drawn top -> bottom)
private val avatarGradients = listOf(
    listOf(Color(0xFFFF885E), Color(0xFFFF516A)), // 0: Red/Coral
    listOf(Color(0xFFFFCD6A), Color(0xFFFFA85C)), // 1: Orange
    listOf(Color(0xFF82B1FF), Color(0xFF665FFF)), // 2: Violet
    listOf(Color(0xFFA0DE7E), Color(0xFF54CB68)), // 3: Green
    listOf(Color(0xFF00FCFD), Color(0xFF4ACCCD)), // 4: Cyan
    listOf(Color(0xFF72D5FD), Color(0xFF2A9EF1)), // 5: Blue / Saved Messages
    listOf(Color(0xFFE0A2F3), Color(0xFFD669ED))  // 6: Pink
)

@Composable
fun IosMonogramAvatar(
    name: String,
    size: Dp = 60.dp,
    fontSize: TextUnit = 26.sp,
    modifier: Modifier = Modifier
) {
    val gradientStops = remember(name) {
        avatarGradients[abs(name.hashCode()) % avatarGradients.size]
    }
    val initials = remember(name) {
        val parts = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        when {
            parts.size >= 2 -> "${parts[0].first().uppercaseChar()}${parts[1].first().uppercaseChar()}"
            parts.size == 1 -> parts[0].take(1).uppercase()
            else -> "?"
        }
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(Brush.verticalGradient(gradientStops)),
        contentAlignment = Alignment.Center
    ) {
        IosText(
            text = initials,
            color = Color.White,
            fontSize = fontSize,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.4).sp,
            maxLines = 1
        )
    }
}

data class IosBannerData(
    val id: Long = System.nanoTime(),
    val message: String,
    val actionLabel: String? = null,
    val isSuccess: Boolean = false,
    val isError: Boolean = false,
    val durationMillis: Long = 3400L,
    val onAction: (() -> Unit)? = null
)

@Composable
fun IosToastBanner(
    data: IosBannerData?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cached = remember { mutableStateOf<IosBannerData?>(null) }
    if (data != null) cached.value = data

    LaunchedEffect(data?.id) {
        if (data != null) {
            delay(data.durationMillis)
            onDismiss()
        }
    }

    AnimatedVisibility(
        visible = data != null,
        modifier = modifier,
        enter = slideInVertically(
            initialOffsetY = { it / 2 },
            animationSpec = spring(dampingRatio = 0.84f, stiffness = 420f)
        ) + fadeIn(tween(180)),
        exit = slideOutVertically(
            targetOffsetY = { it / 2 },
            animationSpec = tween(160)
        ) + fadeOut(tween(140))
    ) {
        val item = cached.value ?: return@AnimatedVisibility
        val bg = Color(0xFF232325)
        val border = Color.White.copy(alpha = 0.14f)
        val accent = when {
            item.isError -> IOSRedDark
            item.isSuccess -> IOSGreenDark
            else -> IOSBlueDark
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(bg)
                .border(0.5.dp, border, RoundedCornerShape(14.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (item.isSuccess || item.isError) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.Center
                ) {
                    IosIcon(
                        imageVector = if (item.isError) IosSymbols.ExclamationCircle else IosSymbols.Checkmark,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(12.dp)
                    )
                }
                Spacer(Modifier.width(10.dp))
            }
            IosText(
                text = item.message,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (!item.actionLabel.isNullOrBlank() && item.onAction != null) {
                Spacer(Modifier.width(12.dp))
                IosText(
                    text = item.actionLabel,
                    color = IOSBlueDark,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .iosBounceClickable(scaleDown = 0.94f) {
                            onDismiss()
                            item.onAction.invoke()
                        }
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                )
            }
        }
    }
}

data class IosMenuItem(
    val label: String,
    val icon: ImageVector? = null,
    val isDestructive: Boolean = false,
    val onClick: () -> Unit
)

@Composable
fun IosPullDownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    items: List<IosMenuItem>,
    offsetY: Dp = 40.dp,
    menuWidth: Dp = 232.dp,
    alignment: Alignment = Alignment.TopEnd
) {
    val transitionState = remember { MutableTransitionState(false) }
    LaunchedEffect(expanded) {
        transitionState.targetState = expanded
    }
    if (!expanded && !transitionState.currentState && !transitionState.targetState) return

    val density = LocalDensity.current
    val offsetYPx = with(density) { offsetY.roundToPx() }
    val isDarkMenu = IosColors.isDark
    val menuBg = if (isDarkMenu) Color(0xFF1C1C1E).copy(alpha = 0.92f) else Color(0xFFFFFFFF).copy(alpha = 0.94f)
    val menuBorder = if (isDarkMenu) Color(0xFF3A3A3C) else Color(0xFFC6C6C8)
    val dividerColor = if (isDarkMenu) Color(0xFF3A3A3C) else Color(0xFFC6C6C8)
    val origin = if (alignment == Alignment.TopStart || alignment == Alignment.BottomStart) {
        TransformOrigin(0f, 0f)
    } else {
        TransformOrigin(1f, 0f)
    }

    Popup(
        alignment = alignment,
        offset = IntOffset(0, offsetYPx),
        onDismissRequest = onDismissRequest,
        properties = PopupProperties(focusable = true)
    ) {
        AnimatedVisibility(
            visibleState = transitionState,
            enter = fadeIn(tween(130)) + scaleIn(
                initialScale = 0.86f,
                transformOrigin = origin,
                animationSpec = spring(dampingRatio = 0.78f, stiffness = 460f)
            ),
            exit = fadeOut(tween(110)) + scaleOut(
                targetScale = 0.90f,
                transformOrigin = origin,
                animationSpec = tween(110)
            )
        ) {
            Column(
                modifier = Modifier
                    .width(menuWidth)
                    .shadow(14.dp, RoundedCornerShape(18.dp), ambientColor = Color.Black.copy(alpha = 0.45f), spotColor = Color.Black.copy(alpha = 0.45f))
                    .clip(RoundedCornerShape(18.dp))
                    .background(menuBg)
                    .border(0.5.dp, menuBorder, RoundedCornerShape(18.dp))
            ) {
                items.forEachIndexed { index, item ->
                    val interaction = remember { MutableInteractionSource() }
                    val pressed by interaction.collectIsPressedAsState()
                    val rowHighlight by animateColorAsState(
                        targetValue = if (pressed) IosColors.pressHighlight else Color.Transparent,
                        animationSpec = tween(90),
                        label = "menu_press"
                    )
                    val contentColor = if (item.isDestructive) IosColors.red else IosColors.label
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .background(rowHighlight)
                            .clickable(
                                interactionSource = interaction,
                                indication = null
                            ) {
                                onDismissRequest()
                                item.onClick()
                            }
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (item.icon != null) {
                            IosIcon(
                                imageVector = item.icon,
                                contentDescription = null,
                                tint = contentColor,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                        }
                        IosText(
                            text = item.label,
                            color = contentColor,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (index < items.lastIndex) {
                        val nextIsDestructive = !item.isDestructive && items[index + 1].isDestructive
                        if (nextIsDestructive) {
                            Spacer(
                                Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .background(if (isDarkMenu) Color.White.copy(alpha = 0.04f) else Color.Black.copy(alpha = 0.04f))
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(0.5.dp)
                                    .background(dividerColor)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(0.5.dp)
                                    .background(dividerColor)
                            )
                        }
                    }
                }
            }
        }
    }
}

data class IosActionSheetItemData(
    val label: String,
    val icon: ImageVector? = null,
    val iconTint: Color? = null,
    val isDestructive: Boolean = false,
    val onClick: () -> Unit
)

@Composable
fun IosActionSheet(
    visible: Boolean,
    title: String? = null,
    subtitle: String? = null,
    items: List<IosActionSheetItemData>,
    cancelLabel: String = "Batal",
    onDismiss: () -> Unit
) {
    val transitionState = remember { MutableTransitionState(false) }
    LaunchedEffect(visible) {
        transitionState.targetState = visible
    }
    if (!visible && !transitionState.currentState && !transitionState.targetState) return

    val cachedTitle = remember { mutableStateOf(title) }
    val cachedSubtitle = remember { mutableStateOf(subtitle) }
    val cachedItems = remember { mutableStateOf(items) }
    if (visible) {
        cachedTitle.value = title
        cachedSubtitle.value = subtitle
        cachedItems.value = items
    }

    val cardBg = if (IosColors.isDark) Color(0xFF232325) else Color(0xFFF9F9FB)
    val cancelBg = if (IosColors.isDark) Color(0xFF2C2C2E) else Color(0xFFFFFFFF)
    val dividerColor = if (IosColors.isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.08f)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false
        )
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.BottomCenter
        ) {
            AnimatedVisibility(
                visibleState = transitionState,
                enter = fadeIn(tween(160)),
                exit = fadeOut(tween(150))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.45f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onDismiss
                        )
                )
            }
            AnimatedVisibility(
                visibleState = transitionState,
                enter = slideInVertically(
                    initialOffsetY = { it },
                    animationSpec = spring(dampingRatio = 0.86f, stiffness = 390f)
                ) + fadeIn(tween(140)),
                exit = slideOutVertically(
                    targetOffsetY = { it },
                    animationSpec = tween(170)
                ) + fadeOut(tween(150))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 10.dp, vertical = 10.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        ),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(cardBg)
                            .border(0.5.dp, IosColors.hairlineBorder, RoundedCornerShape(14.dp))
                    ) {
                        val headerTitle = cachedTitle.value
                        val headerSub = cachedSubtitle.value
                        if (!headerTitle.isNullOrBlank()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                IosText(
                                    text = headerTitle,
                                    color = IosColors.secondaryLabel,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (!headerSub.isNullOrBlank()) {
                                    Spacer(Modifier.height(2.dp))
                                    IosText(
                                        text = headerSub,
                                        color = IosColors.tertiaryLabel,
                                        fontSize = 12.sp,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            IosDivider(color = dividerColor)
                        }
                        val sheetItems = cachedItems.value
                        sheetItems.forEachIndexed { index, item ->
                            val interaction = remember { MutableInteractionSource() }
                            val pressed by interaction.collectIsPressedAsState()
                            val rowHighlight by animateColorAsState(
                                targetValue = if (pressed) IosColors.pressHighlight else Color.Transparent,
                                animationSpec = tween(90),
                                label = "sheet_press"
                            )
                            val textColor = if (item.isDestructive) IosColors.red else IosColors.label
                            val tint = item.iconTint ?: if (item.isDestructive) IosColors.red else IosColors.blue
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .background(rowHighlight)
                                    .clickable(
                                        interactionSource = interaction,
                                        indication = null
                                    ) {
                                        onDismiss()
                                        item.onClick()
                                    }
                                    .padding(horizontal = 20.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (item.icon != null) {
                                    IosIcon(
                                        imageVector = item.icon,
                                        contentDescription = null,
                                        tint = tint,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(Modifier.width(14.dp))
                                }
                                IosText(
                                    text = item.label,
                                    color = textColor,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (index < sheetItems.lastIndex) {
                                IosDivider(
                                    startIndent = if (item.icon != null) 54.dp else 0.dp,
                                    color = dividerColor
                                )
                            }
                        }
                    }

                    val cancelInteraction = remember { MutableInteractionSource() }
                    val cancelPressed by cancelInteraction.collectIsPressedAsState()
                    val cancelHighlight by animateColorAsState(
                        targetValue = if (cancelPressed) IosColors.pressHighlight else Color.Transparent,
                        animationSpec = tween(90),
                        label = "sheet_cancel_press"
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(cancelBg)
                            .background(cancelHighlight)
                            .border(0.5.dp, IosColors.hairlineBorder, RoundedCornerShape(14.dp))
                            .clickable(
                                interactionSource = cancelInteraction,
                                indication = null,
                                onClick = onDismiss
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        IosText(
                            text = cancelLabel,
                            color = IosColors.blue,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun IosAlertDialog(
    visible: Boolean,
    title: String,
    message: String? = null,
    confirmLabel: String,
    onConfirm: () -> Unit,
    dismissLabel: String = "Batal",
    onDismiss: () -> Unit,
    isConfirmDestructive: Boolean = false,
    isDismissDestructive: Boolean = false,
    confirmEnabled: Boolean = true,
    dismissEnabled: Boolean = true,
    dismissable: Boolean = true,
    maxWidth: Dp = 280.dp,
    content: (@Composable ColumnScope.() -> Unit)? = null
) {
    val transitionState = remember { MutableTransitionState(false) }
    LaunchedEffect(visible) {
        transitionState.targetState = visible
    }
    if (!visible && !transitionState.currentState && !transitionState.targetState) return

    val cardBg = if (IosColors.isDark) Color(0xFF232325) else Color(0xFFF8F8FA)
    val dividerColor = if (IosColors.isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.12f)

    Dialog(
        onDismissRequest = { if (dismissable) onDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = dismissable,
            dismissOnClickOutside = dismissable,
            usePlatformDefaultWidth = false
        )
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            AnimatedVisibility(
                visibleState = transitionState,
                enter = fadeIn(tween(150)),
                exit = fadeOut(tween(130))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.45f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { if (dismissable) onDismiss() }
                        )
                )
            }
            AnimatedVisibility(
                visibleState = transitionState,
                enter = fadeIn(tween(130)) + scaleIn(
                    initialScale = 1.10f,
                    animationSpec = spring(dampingRatio = 0.85f, stiffness = 460f)
                ),
                exit = fadeOut(tween(110)) + scaleOut(
                    targetScale = 0.96f,
                    animationSpec = tween(110)
                )
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(min = 266.dp, max = maxWidth)
                        .clip(RoundedCornerShape(14.dp))
                        .background(cardBg)
                        .border(0.5.dp, IosColors.hairlineBorder, RoundedCornerShape(14.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        IosText(
                            text = title,
                            color = IosColors.label,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            lineHeight = 22.sp
                        )
                        if (!message.isNullOrBlank()) {
                            Spacer(Modifier.height(6.dp))
                            IosText(
                                text = message,
                                color = IosColors.secondaryLabel,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Normal,
                                textAlign = TextAlign.Center,
                                lineHeight = 18.sp
                            )
                        }
                        if (content != null) {
                            Spacer(Modifier.height(12.dp))
                            content()
                        }
                    }
                    IosDivider(color = dividerColor)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val dismissInteraction = remember { MutableInteractionSource() }
                        val dismissPressed by dismissInteraction.collectIsPressedAsState()
                        val dismissBg by animateColorAsState(
                            targetValue = if (dismissPressed) IosColors.pressHighlight else Color.Transparent,
                            animationSpec = tween(80),
                            label = "alert_dismiss_bg"
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .background(dismissBg)
                                .alpha(if (dismissEnabled) 1f else 0.4f)
                                .clickable(
                                    enabled = dismissEnabled,
                                    interactionSource = dismissInteraction,
                                    indication = null,
                                    onClick = onDismiss
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            IosText(
                                text = dismissLabel,
                                color = if (isDismissDestructive) IosColors.red else IosColors.blue,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Box(
                            modifier = Modifier
                                .width(0.5.dp)
                                .fillMaxHeight()
                                .background(dividerColor)
                        )
                        val confirmInteraction = remember { MutableInteractionSource() }
                        val confirmPressed by confirmInteraction.collectIsPressedAsState()
                        val confirmBg by animateColorAsState(
                            targetValue = if (confirmPressed) IosColors.pressHighlight else Color.Transparent,
                            animationSpec = tween(80),
                            label = "alert_confirm_bg"
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .background(confirmBg)
                                .alpha(if (confirmEnabled) 1f else 0.4f)
                                .clickable(
                                    enabled = confirmEnabled,
                                    interactionSource = confirmInteraction,
                                    indication = null,
                                    onClick = onConfirm
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            IosText(
                                text = confirmLabel,
                                color = if (isConfirmDestructive) IosColors.red else IosColors.blue,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun IosDialogTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    enabled: Boolean = true,
    imeAction: ImeAction = ImeAction.Done,
    onDone: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val bg = if (IosColors.isDark) Color(0xFF141416) else Color(0xFFFFFFFF)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(38.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .border(0.5.dp, IosColors.hairlineBorder, RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = true,
            cursorBrush = SolidColor(IosColors.blue),
            keyboardOptions = KeyboardOptions(imeAction = imeAction),
            keyboardActions = KeyboardActions(onDone = { onDone() }, onSearch = { onDone() }),
            textStyle = TextStyle(
                fontFamily = SFProFontFamily,
                fontSize = 15.sp,
                color = IosColors.label
            ),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        IosText(
                            text = placeholder,
                            color = IosColors.tertiaryLabel,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    inner()
                }
            }
        )
        if (value.isNotEmpty() && enabled) {
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(IosColors.iconMuted)
                    .iosBounceClickable(scaleDown = 0.88f, haptic = false) { onValueChange("") },
                contentAlignment = Alignment.Center
            ) {
                IosIcon(
                    imageVector = CupertinoIcons.Default.Xmark,
                    contentDescription = "Hapus",
                    tint = if (IosColors.isDark) Color(0xFF1C1C1E) else Color.White,
                    modifier = Modifier.size(9.dp)
                )
            }
        }
    }
}

object IosSymbols {
    private fun strokeVec(
        name: String,
        strokeWidth: Float = 1.75f,
        block: PathBuilder.() -> Unit
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = strokeWidth,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            block()
        }
    }.build()

    private fun fillVec(
        name: String,
        block: PathBuilder.() -> Unit
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(
            fill = SolidColor(Color.Black),
            pathFillType = PathFillType.NonZero
        ) {
            block()
        }
    }.build()

    private fun PathBuilder.circlePath(cx: Float, cy: Float, r: Float) {
        val k = r * 0.5522848f
        moveTo(cx, cy - r)
        curveTo(cx + k, cy - r, cx + r, cy - k, cx + r, cy)
        curveTo(cx + r, cy + k, cx + k, cy + r, cx, cy + r)
        curveTo(cx - k, cy + r, cx - r, cy + k, cx - r, cy)
        curveTo(cx - r, cy - k, cx - k, cy - r, cx, cy - r)
        close()
    }

    private fun rotPt(x: Float, y: Float, deg: Double): Pair<Float, Float> {
        val rad = deg * PI / 180.0
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        val dx = x - 12f
        val dy = y - 12f
        return (12f + dx * c - dy * s) to (12f + dx * s + dy * c)
    }

    private fun PathBuilder.rotMove(x: Float, y: Float, deg: Double = 42.0) {
        val (rx, ry) = rotPt(x, y, deg)
        moveTo(rx, ry)
    }

    private fun PathBuilder.rotLine(x: Float, y: Float, deg: Double = 42.0) {
        val (rx, ry) = rotPt(x, y, deg)
        lineTo(rx, ry)
    }

    val Archive: ImageVector by lazy {
        strokeVec("IosArchive", 1.7f) {
            moveTo(3.5f, 4.5f)
            lineTo(20.5f, 4.5f)
            lineTo(20.5f, 8.5f)
            lineTo(3.5f, 8.5f)
            close()
            moveTo(5.0f, 8.5f)
            lineTo(5.0f, 18.0f)
            quadTo(5.0f, 19.5f, 6.5f, 19.5f)
            lineTo(17.5f, 19.5f)
            quadTo(19.0f, 19.5f, 19.0f, 18.0f)
            lineTo(19.0f, 8.5f)
            moveTo(9.5f, 12.5f)
            lineTo(14.5f, 12.5f)
        }
    }

    val Unarchive: ImageVector by lazy {
        strokeVec("IosUnarchive", 1.7f) {
            moveTo(3.5f, 4.5f)
            lineTo(20.5f, 4.5f)
            lineTo(20.5f, 8.5f)
            lineTo(3.5f, 8.5f)
            close()
            moveTo(5.0f, 8.5f)
            lineTo(5.0f, 18.0f)
            quadTo(5.0f, 19.5f, 6.5f, 19.5f)
            lineTo(17.5f, 19.5f)
            quadTo(19.0f, 19.5f, 19.0f, 18.0f)
            lineTo(19.0f, 8.5f)
            moveTo(12.0f, 16.5f)
            lineTo(12.0f, 11.2f)
            moveTo(9.4f, 13.6f)
            lineTo(12.0f, 11.0f)
            lineTo(14.6f, 13.6f)
        }
    }

    val Trash: ImageVector by lazy {
        strokeVec("IosTrash", 1.7f) {
            moveTo(4.0f, 6.5f)
            lineTo(20.0f, 6.5f)
            moveTo(9.0f, 6.5f)
            lineTo(9.0f, 4.5f)
            quadTo(9.0f, 3.5f, 10.0f, 3.5f)
            lineTo(14.0f, 3.5f)
            quadTo(15.0f, 3.5f, 15.0f, 4.5f)
            lineTo(15.0f, 6.5f)
            moveTo(6.0f, 6.5f)
            lineTo(7.1f, 19.2f)
            quadTo(7.25f, 20.5f, 8.6f, 20.5f)
            lineTo(15.4f, 20.5f)
            quadTo(16.75f, 20.5f, 16.9f, 19.2f)
            lineTo(18.0f, 6.5f)
            moveTo(10.0f, 10.5f)
            lineTo(10.3f, 16.5f)
            moveTo(14.0f, 10.5f)
            lineTo(13.7f, 16.5f)
        }
    }

    // Tilted 42 deg like SF Symbols pin / pin.fill
    val Pin: ImageVector by lazy {
        strokeVec("IosPin", 1.7f) {
            rotMove(8.5f, 3.8f)
            rotLine(15.5f, 3.8f)
            rotMove(9.5f, 3.8f)
            rotLine(9.0f, 10.3f)
            rotLine(6.2f, 13.0f)
            rotLine(6.2f, 14.5f)
            rotLine(17.8f, 14.5f)
            rotLine(17.8f, 13.0f)
            rotLine(15.0f, 10.3f)
            rotLine(14.5f, 3.8f)
            rotMove(12.0f, 14.5f)
            rotLine(12.0f, 20.8f)
        }
    }

    val PinFill: ImageVector by lazy {
        fillVec("IosPinFill") {
            rotMove(8.5f, 3.6f)
            rotLine(15.5f, 3.6f)
            rotLine(15.0f, 10.1f)
            rotLine(18.0f, 12.9f)
            rotLine(18.0f, 14.6f)
            rotLine(13.0f, 14.6f)
            rotLine(12.0f, 21.0f)
            rotLine(11.0f, 14.6f)
            rotLine(6.0f, 14.6f)
            rotLine(6.0f, 12.9f)
            rotLine(9.0f, 10.1f)
            close()
        }
    }

    val BellSlash: ImageVector by lazy {
        strokeVec("IosBellSlash", 1.7f) {
            moveTo(6.5f, 15.0f)
            lineTo(6.5f, 10.5f)
            curveTo(6.5f, 6.5f, 8.9f, 4.0f, 12.0f, 4.0f)
            curveTo(15.1f, 4.0f, 17.5f, 6.5f, 17.5f, 10.5f)
            lineTo(17.5f, 15.0f)
            lineTo(19.5f, 17.0f)
            lineTo(4.5f, 17.0f)
            close()
            moveTo(10.0f, 19.5f)
            quadTo(12.0f, 21.0f, 14.0f, 19.5f)
            moveTo(4.0f, 4.0f)
            lineTo(20.0f, 20.0f)
        }
    }

    val Bell: ImageVector by lazy {
        strokeVec("IosBell", 1.7f) {
            moveTo(6.5f, 15.0f)
            lineTo(6.5f, 10.5f)
            curveTo(6.5f, 6.5f, 8.9f, 4.0f, 12.0f, 4.0f)
            curveTo(15.1f, 4.0f, 17.5f, 6.5f, 17.5f, 10.5f)
            lineTo(17.5f, 15.0f)
            lineTo(19.5f, 17.0f)
            lineTo(4.5f, 17.0f)
            close()
            moveTo(10.0f, 19.5f)
            quadTo(12.0f, 21.0f, 14.0f, 19.5f)
        }
    }

    // SF Symbols square.and.pencil (authentic iOS new chat button)
    val ComposeSquare: ImageVector by lazy {
        strokeVec("IosComposeSquare", 1.7f) {
            moveTo(11.0f, 5.2f)
            lineTo(6.2f, 5.2f)
            quadTo(4.5f, 5.2f, 4.5f, 6.9f)
            lineTo(4.5f, 17.8f)
            quadTo(4.5f, 19.5f, 6.2f, 19.5f)
            lineTo(17.1f, 19.5f)
            quadTo(18.8f, 19.5f, 18.8f, 17.8f)
            lineTo(18.8f, 13.0f)
            moveTo(10.5f, 13.5f)
            lineTo(11.3f, 10.3f)
            lineTo(18.4f, 3.2f)
            lineTo(20.8f, 5.6f)
            lineTo(13.7f, 12.7f)
            close()
        }
    }

    val Checkmark: ImageVector by lazy {
        strokeVec("IosCheckmark", 2.2f) {
            moveTo(5.0f, 12.5f)
            lineTo(9.8f, 17.5f)
            lineTo(19.0f, 6.5f)
        }
    }

    val ChevronRight: ImageVector by lazy {
        strokeVec("IosChevronRight", 2.0f) {
            moveTo(9.0f, 5.5f)
            lineTo(15.5f, 12.0f)
            lineTo(9.0f, 18.5f)
        }
    }

    val Star: ImageVector by lazy {
        strokeVec("IosStar", 1.7f) {
            val cx = 12f
            val cy = 12.2f
            val outer = 8.8f
            val inner = 3.9f
            for (i in 0 until 10) {
                val angle = (-90.0 + i * 36.0) * PI / 180.0
                val r = if (i % 2 == 0) outer else inner
                val x = cx + (cos(angle) * r).toFloat()
                val y = cy + (sin(angle) * r).toFloat()
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }
    }

    val StarFill: ImageVector by lazy {
        fillVec("IosStarFill") {
            val cx = 12f
            val cy = 12.2f
            val outer = 9.0f
            val inner = 4.0f
            for (i in 0 until 10) {
                val angle = (-90.0 + i * 36.0) * PI / 180.0
                val r = if (i % 2 == 0) outer else inner
                val x = cx + (cos(angle) * r).toFloat()
                val y = cy + (sin(angle) * r).toFloat()
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }
    }

    val Sparkles: ImageVector by lazy {
        fillVec("IosSparkles") {
            moveTo(10.8f, 4.2f)
            quadTo(10.8f, 12.0f, 18.6f, 12.0f)
            quadTo(10.8f, 12.0f, 10.8f, 19.8f)
            quadTo(10.8f, 12.0f, 3.0f, 12.0f)
            quadTo(10.8f, 12.0f, 10.8f, 4.2f)
            close()
            moveTo(18.5f, 2.8f)
            quadTo(18.5f, 5.8f, 21.5f, 5.8f)
            quadTo(18.5f, 5.8f, 18.5f, 8.8f)
            quadTo(18.5f, 5.8f, 15.5f, 5.8f)
            quadTo(18.5f, 5.8f, 18.5f, 2.8f)
            close()
        }
    }

    val PersonGroup: ImageVector by lazy {
        strokeVec("IosPersonGroup", 1.65f) {
            circlePath(9.3f, 8.2f, 3.1f)
            moveTo(3.5f, 18.8f)
            curveTo(3.8f, 15.3f, 6.2f, 13.3f, 9.3f, 13.3f)
            curveTo(12.4f, 13.3f, 14.8f, 15.3f, 15.1f, 18.8f)
            circlePath(16.6f, 9.0f, 2.3f)
            moveTo(15.6f, 13.9f)
            curveTo(18.0f, 13.9f, 19.9f, 15.6f, 20.4f, 18.4f)
        }
    }

    val Megaphone: ImageVector by lazy {
        strokeVec("IosMegaphone", 1.65f) {
            moveTo(4.0f, 10.2f)
            lineTo(9.0f, 10.2f)
            lineTo(17.5f, 5.5f)
            lineTo(17.5f, 17.5f)
            lineTo(9.0f, 13.2f)
            lineTo(4.0f, 13.2f)
            close()
            moveTo(7.2f, 13.2f)
            lineTo(8.5f, 18.5f)
            lineTo(11.0f, 18.0f)
            lineTo(9.8f, 13.5f)
            moveTo(19.8f, 9.8f)
            quadTo(21.2f, 11.5f, 19.8f, 13.2f)
        }
    }

    val Bubble: ImageVector by lazy {
        strokeVec("IosBubble", 1.5f) {
            moveTo(12.0f, 4.0f)
            curveTo(17.2f, 4.0f, 20.5f, 7.2f, 20.5f, 11.4f)
            curveTo(20.5f, 15.6f, 17.2f, 18.8f, 12.0f, 18.8f)
            curveTo(10.6f, 18.8f, 9.2f, 18.55f, 8.0f, 18.1f)
            lineTo(4.0f, 19.7f)
            lineTo(5.3f, 16.3f)
            curveTo(4.15f, 15.0f, 3.5f, 13.3f, 3.5f, 11.4f)
            curveTo(3.5f, 7.2f, 6.8f, 4.0f, 12.0f, 4.0f)
            close()
        }
    }

    val Gear: ImageVector by lazy {
        strokeVec("IosGear", 1.75f) {
            circlePath(12f, 12f, 6.2f)
            circlePath(12f, 12f, 2.5f)
            for (i in 0 until 8) {
                val angle = (i * 45.0) * PI / 180.0
                val x1 = 12f + (cos(angle) * 6.4f).toFloat()
                val y1 = 12f + (sin(angle) * 6.4f).toFloat()
                val x2 = 12f + (cos(angle) * 9.0f).toFloat()
                val y2 = 12f + (sin(angle) * 9.0f).toFloat()
                moveTo(x1, y1)
                lineTo(x2, y2)
            }
        }
    }

    val ExclamationCircle: ImageVector by lazy {
        strokeVec("IosExclamationCircle", 1.75f) {
            circlePath(12f, 12f, 8.8f)
            moveTo(12f, 7.6f)
            lineTo(12f, 13.0f)
            moveTo(12f, 16.2f)
            lineTo(12f, 16.4f)
        }
    }

    val InfoCircle: ImageVector by lazy {
        strokeVec("IosInfoCircle", 1.75f) {
            circlePath(12f, 12f, 8.8f)
            moveTo(12f, 7.8f)
            lineTo(12f, 8.0f)
            moveTo(12f, 11.2f)
            lineTo(12f, 16.4f)
        }
    }

    val EnvelopeOpen: ImageVector by lazy {
        strokeVec("IosEnvelopeOpen", 1.65f) {
            moveTo(3.5f, 9.2f)
            lineTo(12.0f, 4.0f)
            lineTo(20.5f, 9.2f)
            lineTo(20.5f, 18.0f)
            quadTo(20.5f, 19.5f, 19.0f, 19.5f)
            lineTo(5.0f, 19.5f)
            quadTo(3.5f, 19.5f, 3.5f, 18.0f)
            close()
            moveTo(3.5f, 9.5f)
            lineTo(12.0f, 14.2f)
            lineTo(20.5f, 9.5f)
        }
    }

    val PlayFill: ImageVector by lazy {
        fillVec("IosPlayFill") {
            moveTo(8.0f, 5.2f)
            lineTo(19.2f, 12.0f)
            lineTo(8.0f, 18.8f)
            close()
        }
    }

    val PauseFill: ImageVector by lazy {
        fillVec("IosPauseFill") {
            moveTo(6.6f, 5.2f)
            lineTo(10.4f, 5.2f)
            lineTo(10.4f, 18.8f)
            lineTo(6.6f, 18.8f)
            close()
            moveTo(13.6f, 5.2f)
            lineTo(17.4f, 5.2f)
            lineTo(17.4f, 18.8f)
            lineTo(13.6f, 18.8f)
            close()
        }
    }

    val ArrowUp: ImageVector by lazy {
        strokeVec("IosArrowUp", 2.3f) {
            moveTo(12.0f, 19.0f)
            lineTo(12.0f, 5.4f)
            moveTo(6.4f, 11.0f)
            lineTo(12.0f, 5.2f)
            lineTo(17.6f, 11.0f)
        }
    }

    val ShieldCheck: ImageVector by lazy {
        strokeVec("IosShieldCheck", 1.75f) {
            moveTo(12.0f, 3.2f)
            lineTo(19.2f, 6.2f)
            lineTo(19.2f, 11.4f)
            curveTo(19.2f, 16.0f, 16.1f, 19.2f, 12.0f, 20.8f)
            curveTo(7.9f, 19.2f, 4.8f, 16.0f, 4.8f, 11.4f)
            lineTo(4.8f, 6.2f)
            close()
            moveTo(8.7f, 12.1f)
            lineTo(11.1f, 14.5f)
            lineTo(15.6f, 9.6f)
        }
    }

    val Checklist: ImageVector by lazy {
        strokeVec("IosChecklist", 1.85f) {
            moveTo(4.2f, 7.2f)
            lineTo(6.0f, 9.0f)
            lineTo(8.8f, 5.8f)
            moveTo(11.5f, 7.5f)
            lineTo(19.8f, 7.5f)
            moveTo(4.2f, 13.0f)
            lineTo(6.0f, 14.8f)
            lineTo(8.8f, 11.6f)
            moveTo(11.5f, 13.3f)
            lineTo(19.8f, 13.3f)
            moveTo(11.5f, 18.8f)
            lineTo(19.8f, 18.8f)
            circlePath(6.2f, 18.8f, 1.3f)
        }
    }

    val ChartBar: ImageVector by lazy {
        strokeVec("IosChartBar", 1.9f) {
            moveTo(5.0f, 19.5f)
            lineTo(19.0f, 19.5f)
            moveTo(7.5f, 19.5f)
            lineTo(7.5f, 12.2f)
            moveTo(12.0f, 19.5f)
            lineTo(12.0f, 5.6f)
            moveTo(16.5f, 19.5f)
            lineTo(16.5f, 9.5f)
        }
    }

    val Reply: ImageVector by lazy {
        strokeVec("IosReply", 1.7f) {
            moveTo(9.8f, 5.4f)
            lineTo(4.2f, 10.5f)
            lineTo(9.8f, 15.6f)
            moveTo(4.8f, 10.5f)
            lineTo(14.2f, 10.5f)
            curveTo(17.3f, 10.5f, 19.4f, 12.6f, 19.4f, 15.6f)
            lineTo(19.4f, 18.6f)
        }
    }

    val Forward: ImageVector by lazy {
        strokeVec("IosForward", 1.7f) {
            moveTo(14.2f, 5.4f)
            lineTo(19.8f, 10.5f)
            lineTo(14.2f, 15.6f)
            moveTo(19.2f, 10.5f)
            lineTo(9.8f, 10.5f)
            curveTo(6.7f, 10.5f, 4.6f, 12.6f, 4.6f, 15.6f)
            lineTo(4.6f, 18.6f)
        }
    }

    val Edit: ImageVector by lazy {
        strokeVec("IosEdit", 1.7f) {
            moveTo(4.6f, 19.4f)
            lineTo(8.8f, 18.5f)
            lineTo(19.0f, 8.3f)
            lineTo(15.7f, 5.0f)
            lineTo(5.5f, 15.2f)
            close()
            moveTo(13.6f, 7.1f)
            lineTo(16.9f, 10.4f)
        }
    }

    val Smiley: ImageVector by lazy {
        strokeVec("IosSmiley", 1.7f) {
            circlePath(12f, 12f, 8.6f)
            circlePath(9.0f, 9.8f, 0.9f)
            circlePath(15.0f, 9.8f, 0.9f)
            moveTo(8.2f, 14.2f)
            curveTo(9.4f, 16.6f, 14.6f, 16.6f, 15.8f, 14.2f)
        }
    }

    val Sparkle: ImageVector by lazy {
        strokeVec("IosSparkle", 1.6f) {
            moveTo(11.0f, 3.4f)
            lineTo(12.7f, 8.6f)
            lineTo(18.0f, 10.3f)
            lineTo(12.7f, 12.0f)
            lineTo(11.0f, 17.2f)
            lineTo(9.3f, 12.0f)
            lineTo(4.0f, 10.3f)
            lineTo(9.3f, 8.6f)
            close()
            moveTo(18.2f, 14.6f)
            lineTo(18.9f, 16.6f)
            lineTo(20.8f, 17.3f)
            lineTo(18.9f, 18.0f)
            lineTo(18.2f, 20.0f)
            lineTo(17.5f, 18.0f)
            lineTo(15.6f, 17.3f)
            lineTo(17.5f, 16.6f)
            close()
        }
    }

    val Copy: ImageVector by lazy {
        strokeVec("IosCopy", 1.7f) {
            moveTo(9.0f, 8.2f)
            lineTo(18.0f, 8.2f)
            quadTo(19.5f, 8.2f, 19.5f, 9.7f)
            lineTo(19.5f, 18.5f)
            quadTo(19.5f, 20.0f, 18.0f, 20.0f)
            lineTo(9.0f, 20.0f)
            quadTo(7.5f, 20.0f, 7.5f, 18.5f)
            lineTo(7.5f, 9.7f)
            quadTo(7.5f, 8.2f, 9.0f, 8.2f)
            close()
            moveTo(15.5f, 8.2f)
            lineTo(15.5f, 5.6f)
            quadTo(15.5f, 4.2f, 14.0f, 4.2f)
            lineTo(6.0f, 4.2f)
            quadTo(4.5f, 4.2f, 4.5f, 5.7f)
            lineTo(4.5f, 14.2f)
            quadTo(4.5f, 15.7f, 6.0f, 15.7f)
            lineTo(7.5f, 15.7f)
        }
    }

    val FormatBold: ImageVector by lazy {
        strokeVec("IosFormatBold", 2.2f) {
            moveTo(7.2f, 5.0f)
            lineTo(7.2f, 19.0f)
            moveTo(7.2f, 5.0f)
            lineTo(13.2f, 5.0f)
            curveTo(16.2f, 5.0f, 16.5f, 11.4f, 13.0f, 11.6f)
            lineTo(7.2f, 11.6f)
            moveTo(13.0f, 11.6f)
            curveTo(17.2f, 11.6f, 17.6f, 19.0f, 13.4f, 19.0f)
            lineTo(7.2f, 19.0f)
        }
    }

    val FormatItalic: ImageVector by lazy {
        strokeVec("IosFormatItalic", 1.9f) {
            moveTo(10.0f, 5.2f)
            lineTo(16.8f, 5.2f)
            moveTo(7.2f, 18.8f)
            lineTo(14.0f, 18.8f)
            moveTo(13.6f, 5.2f)
            lineTo(10.4f, 18.8f)
        }
    }

    val FormatStrike: ImageVector by lazy {
        strokeVec("IosFormatStrike", 1.85f) {
            moveTo(4.5f, 12.0f)
            lineTo(19.5f, 12.0f)
            moveTo(16.0f, 7.6f)
            curveTo(15.2f, 5.5f, 13.4f, 4.8f, 11.6f, 4.8f)
            curveTo(9.0f, 4.8f, 7.8f, 6.2f, 7.8f, 7.8f)
            curveTo(7.8f, 9.0f, 8.6f, 9.9f, 10.2f, 10.5f)
            moveTo(8.0f, 16.6f)
            curveTo(8.8f, 18.5f, 10.6f, 19.2f, 12.4f, 19.2f)
            curveTo(15.1f, 19.2f, 16.4f, 17.8f, 16.4f, 16.0f)
            curveTo(16.4f, 15.0f, 15.9f, 14.3f, 15.0f, 13.7f)
        }
    }

    val Code: ImageVector by lazy {
        strokeVec("IosCode", 1.85f) {
            moveTo(8.5f, 7.5f)
            lineTo(4.0f, 12.0f)
            lineTo(8.5f, 16.5f)
            moveTo(15.5f, 7.5f)
            lineTo(20.0f, 12.0f)
            lineTo(15.5f, 16.5f)
            moveTo(13.2f, 5.5f)
            lineTo(10.8f, 18.5f)
        }
    }

    val Link: ImageVector by lazy {
        strokeVec("IosLink", 1.8f) {
            moveTo(10.2f, 13.8f)
            lineTo(13.8f, 10.2f)
            moveTo(9.2f, 16.8f)
            lineTo(7.4f, 18.6f)
            curveTo(5.6f, 20.4f, 2.8f, 17.6f, 4.6f, 15.8f)
            lineTo(7.6f, 12.8f)
            curveTo(9.2f, 11.2f, 11.4f, 11.8f, 12.0f, 12.4f)
            moveTo(14.8f, 7.2f)
            lineTo(16.6f, 5.4f)
            curveTo(18.4f, 3.6f, 21.2f, 6.4f, 19.4f, 8.2f)
            lineTo(16.4f, 11.2f)
            curveTo(14.8f, 12.8f, 12.6f, 12.2f, 12.0f, 11.6f)
        }
    }

    val Search: ImageVector by lazy {
        strokeVec("IosSearch", 1.8f) {
            circlePath(10.6f, 10.6f, 6.2f)
            moveTo(15.2f, 15.2f)
            lineTo(20.0f, 20.0f)
        }
    }

    val Photo: ImageVector by lazy {
        strokeVec("IosPhoto", 1.7f) {
            moveTo(4.0f, 5.5f)
            lineTo(20.0f, 5.5f)
            quadTo(21.0f, 5.5f, 21.0f, 6.5f)
            lineTo(21.0f, 17.5f)
            quadTo(21.0f, 18.5f, 20.0f, 18.5f)
            lineTo(4.0f, 18.5f)
            quadTo(3.0f, 18.5f, 3.0f, 17.5f)
            lineTo(3.0f, 6.5f)
            quadTo(3.0f, 5.5f, 4.0f, 5.5f)
            close()
            circlePath(8.3f, 10.0f, 1.4f)
            moveTo(4.5f, 16.5f)
            lineTo(9.2f, 12.4f)
            lineTo(12.4f, 15.0f)
            lineTo(15.4f, 12.4f)
            lineTo(19.5f, 16.2f)
        }
    }

    val Document: ImageVector by lazy {
        strokeVec("IosDocument", 1.7f) {
            moveTo(6.0f, 3.5f)
            lineTo(14.0f, 3.5f)
            lineTo(18.5f, 8.0f)
            lineTo(18.5f, 20.5f)
            lineTo(6.0f, 20.5f)
            close()
            moveTo(14.0f, 3.5f)
            lineTo(14.0f, 8.0f)
            lineTo(18.5f, 8.0f)
            moveTo(9.0f, 12.5f)
            lineTo(15.5f, 12.5f)
            moveTo(9.0f, 16.0f)
            lineTo(14.0f, 16.0f)
        }
    }

    val Phone: ImageVector by lazy {
        strokeVec("IosPhone", 1.8f) {
            moveTo(6.8f, 3.6f)
            lineTo(9.4f, 3.6f)
            lineTo(10.7f, 8.4f)
            lineTo(8.9f, 10.0f)
            curveTo(9.8f, 12.2f, 11.8f, 14.2f, 14.0f, 15.1f)
            lineTo(15.6f, 13.3f)
            lineTo(20.4f, 14.6f)
            lineTo(20.4f, 17.2f)
            curveTo(20.4f, 19.1f, 18.8f, 20.5f, 16.9f, 20.2f)
            curveTo(10.2f, 19.2f, 4.8f, 13.8f, 3.8f, 7.1f)
            curveTo(3.5f, 5.2f, 4.9f, 3.6f, 6.8f, 3.6f)
            close()
        }
    }

    val Video: ImageVector by lazy {
        strokeVec("IosVideo", 1.8f) {
            moveTo(3.5f, 7.5f)
            quadTo(3.5f, 6.0f, 5.0f, 6.0f)
            lineTo(13.0f, 6.0f)
            quadTo(14.5f, 6.0f, 14.5f, 7.5f)
            lineTo(14.5f, 16.5f)
            quadTo(14.5f, 18.0f, 13.0f, 18.0f)
            lineTo(5.0f, 18.0f)
            quadTo(3.5f, 18.0f, 3.5f, 16.5f)
            close()
            moveTo(14.5f, 10.2f)
            lineTo(20.0f, 7.2f)
            lineTo(20.0f, 16.8f)
            lineTo(14.5f, 13.8f)
            close()
        }
    }

    val Cake: ImageVector by lazy {
        strokeVec("IosCake", 1.7f) {
            moveTo(4.0f, 20.0f)
            lineTo(4.0f, 13.0f)
            curveTo(4.0f, 11.6f, 5.1f, 10.8f, 6.5f, 10.8f)
            lineTo(17.5f, 10.8f)
            curveTo(18.9f, 10.8f, 20.0f, 11.6f, 20.0f, 13.0f)
            lineTo(20.0f, 20.0f)
            close()
            moveTo(4.0f, 15.2f)
            curveTo(5.2f, 16.4f, 6.6f, 16.4f, 7.8f, 15.2f)
            curveTo(9.0f, 16.4f, 10.4f, 16.4f, 11.6f, 15.2f)
            curveTo(12.8f, 16.4f, 14.2f, 16.4f, 15.4f, 15.2f)
            curveTo(16.6f, 16.4f, 18.0f, 16.4f, 20.0f, 15.2f)
            moveTo(8.0f, 10.8f)
            lineTo(8.0f, 8.4f)
            moveTo(12.0f, 10.8f)
            lineTo(12.0f, 8.4f)
            moveTo(16.0f, 10.8f)
            lineTo(16.0f, 8.4f)
            moveTo(8.0f, 5.3f)
            curveTo(8.0f, 6.4f, 7.0f, 6.6f, 8.0f, 7.8f)
            moveTo(12.0f, 5.3f)
            curveTo(12.0f, 6.4f, 11.0f, 6.6f, 12.0f, 7.8f)
            moveTo(16.0f, 5.3f)
            curveTo(16.0f, 6.4f, 15.0f, 6.6f, 16.0f, 7.8f)
        }
    }

    val Timer: ImageVector by lazy {
        strokeVec("IosTimer", 1.8f) {
            circlePath(12f, 13.2f, 7.4f)
            moveTo(12.0f, 13.2f)
            lineTo(12.0f, 9.2f)
            moveTo(9.4f, 3.6f)
            lineTo(14.6f, 3.6f)
            moveTo(12.0f, 3.8f)
            lineTo(12.0f, 5.8f)
            moveTo(17.8f, 6.8f)
            lineTo(19.2f, 5.4f)
        }
    }

    val Palette: ImageVector by lazy {
        strokeVec("IosPalette", 1.7f) {
            moveTo(12.0f, 3.6f)
            curveTo(7.2f, 3.6f, 3.6f, 7.4f, 3.6f, 12.0f)
            curveTo(3.6f, 16.5f, 7.1f, 20.4f, 11.6f, 20.4f)
            curveTo(13.0f, 20.4f, 13.6f, 19.5f, 13.6f, 18.5f)
            curveTo(13.6f, 17.2f, 14.6f, 16.4f, 15.9f, 16.4f)
            lineTo(17.4f, 16.4f)
            curveTo(19.1f, 16.4f, 20.4f, 15.1f, 20.4f, 13.4f)
            curveTo(20.4f, 8.0f, 16.6f, 3.6f, 12.0f, 3.6f)
            close()
            circlePath(7.8f, 11.2f, 1.1f)
            circlePath(10.4f, 7.6f, 1.1f)
            circlePath(14.6f, 7.6f, 1.1f)
            circlePath(17.2f, 11.2f, 1.1f)
        }
    }

    val Download: ImageVector by lazy {
        strokeVec("IosDownload", 1.8f) {
            moveTo(12.0f, 3.8f)
            lineTo(12.0f, 14.8f)
            moveTo(7.8f, 10.8f)
            lineTo(12.0f, 15.0f)
            lineTo(16.2f, 10.8f)
            moveTo(4.6f, 16.4f)
            lineTo(4.6f, 19.2f)
            lineTo(19.4f, 19.2f)
            lineTo(19.4f, 16.4f)
        }
    }

    val Note: ImageVector by lazy {
        strokeVec("IosNote", 1.7f) {
            moveTo(5.0f, 4.2f)
            lineTo(19.0f, 4.2f)
            lineTo(19.0f, 19.8f)
            lineTo(5.0f, 19.8f)
            close()
            moveTo(8.2f, 8.6f)
            lineTo(15.8f, 8.6f)
            moveTo(8.2f, 12.0f)
            lineTo(15.8f, 12.0f)
            moveTo(8.2f, 15.4f)
            lineTo(12.8f, 15.4f)
        }
    }

    val VolumeUp: ImageVector by lazy {
        strokeVec("IosVolumeUp", 1.8f) {
            moveTo(4.0f, 9.6f)
            lineTo(7.4f, 9.6f)
            lineTo(11.6f, 5.6f)
            lineTo(11.6f, 18.4f)
            lineTo(7.4f, 14.4f)
            lineTo(4.0f, 14.4f)
            close()
            moveTo(14.8f, 9.2f)
            curveTo(16.0f, 10.8f, 16.0f, 13.2f, 14.8f, 14.8f)
            moveTo(17.4f, 6.8f)
            curveTo(19.8f, 9.8f, 19.8f, 14.2f, 17.4f, 17.2f)
        }
    }

    val Lock: ImageVector by lazy {
        strokeVec("IosLock", 1.8f) {
            moveTo(6.0f, 10.4f)
            lineTo(18.0f, 10.4f)
            lineTo(18.0f, 19.4f)
            lineTo(6.0f, 19.4f)
            close()
            moveTo(8.4f, 10.4f)
            lineTo(8.4f, 7.8f)
            curveTo(8.4f, 5.5f, 10.0f, 3.8f, 12.0f, 3.8f)
            curveTo(14.0f, 3.8f, 15.6f, 5.5f, 15.6f, 7.8f)
            lineTo(15.6f, 10.4f)
            circlePath(12.0f, 14.6f, 1.1f)
        }
    }

    val Filter: ImageVector by lazy {
        strokeVec("IosFilter", 1.8f) {
            moveTo(4.0f, 6.4f)
            lineTo(20.0f, 6.4f)
            moveTo(7.0f, 12.0f)
            lineTo(17.0f, 12.0f)
            moveTo(10.0f, 17.6f)
            lineTo(14.0f, 17.6f)
        }
    }
}

@Composable
fun IosBottomSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    cornerRadius: Dp = 26.dp,
    dismissable: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    val transitionState = remember { MutableTransitionState(false) }
    LaunchedEffect(visible) {
        transitionState.targetState = visible
    }
    if (!visible && !transitionState.currentState && !transitionState.targetState) return

    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val dragOffsetY = remember { Animatable(0f) }
    val dismissPx = with(density) { 88.dp.toPx() }
    val latestDismiss by rememberUpdatedState(onDismiss)

    LaunchedEffect(visible) {
        if (visible) dragOffsetY.snapTo(0f)
    }

    val sheetBg = if (IosColors.isDark) Color(0xFF1C1C1E) else Color(0xFFFFFFFF)
    val handleColor = if (IosColors.isDark) Color(0xFF48484A) else Color(0xFFD1D1D6)

    Dialog(
        onDismissRequest = { if (dismissable) onDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = dismissable,
            dismissOnClickOutside = dismissable,
            usePlatformDefaultWidth = false
        )
    ) {
        BackHandler(enabled = dismissable) { onDismiss() }
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.BottomCenter
        ) {
            AnimatedVisibility(
                visibleState = transitionState,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(150))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.45f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { if (dismissable) onDismiss() }
                        )
                )
            }
            AnimatedVisibility(
                visibleState = transitionState,
                enter = slideInVertically(
                    initialOffsetY = { it },
                    animationSpec = spring(dampingRatio = 0.86f, stiffness = 380f)
                ) + fadeIn(tween(130)),
                exit = slideOutVertically(
                    targetOffsetY = { it },
                    animationSpec = tween(175)
                ) + fadeOut(tween(150))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer { translationY = dragOffsetY.value.coerceAtLeast(0f) }
                        .clip(RoundedCornerShape(topStart = cornerRadius, topEnd = cornerRadius))
                        .background(sheetBg)
                        .border(
                            width = 0.5.dp,
                            color = IosColors.hairlineBorder,
                            shape = RoundedCornerShape(topStart = cornerRadius, topEnd = cornerRadius)
                        )
                        .pointerInput(dismissable) {
                            if (!dismissable) return@pointerInput
                            detectVerticalDragGestures(
                                onDragEnd = {
                                    if (dragOffsetY.value >= dismissPx) {
                                        latestDismiss()
                                    } else {
                                        scope.launch {
                                            dragOffsetY.animateTo(
                                                0f,
                                                spring(dampingRatio = 0.82f, stiffness = 420f)
                                            )
                                        }
                                    }
                                },
                                onDragCancel = {
                                    scope.launch { dragOffsetY.animateTo(0f, spring(dampingRatio = 0.82f, stiffness = 420f)) }
                                },
                                onVerticalDrag = { change, dragAmount ->
                                    val next = (dragOffsetY.value + dragAmount).coerceAtLeast(0f)
                                    if (next > 0f || dragAmount > 0f) {
                                        change.consume()
                                        scope.launch { dragOffsetY.snapTo(next) }
                                    }
                                }
                            )
                        }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                        .navigationBarsPadding()
                        .imePadding(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .padding(top = 10.dp, bottom = 6.dp)
                            .width(36.dp)
                            .height(5.dp)
                            .clip(CircleShape)
                            .background(handleColor)
                    )
                    content()
                }
            }
        }
    }
}


data class IosContextMenuItem(
    val label: String,
    val icon: ImageVector,
    val isDestructive: Boolean = false,
    val onClick: () -> Unit
)

/**
 * Telegram-iOS Liquid Glass context menu (No-Blur adaptation).
 * Constants matched to:
 * - ContextControllerImpl.swift (no-blur dim alpha 0.40, spring enter)
 * - ContextActionNode.swift (verticalInset 12dp, font 17sp, standardIconWidth 32dp)
 * - ContextControllerActionsStackNode.swift (24dp icon, inset pill highlight, cornerRadius <= 24-30dp)
 * - DefaultDarkPresentationTheme.swift (bg 0x252525, sep white@0.15, highlight white@0.15, destructive 0xEB5545)
 */
@Composable
fun IosContextMenuOverlay(
    visible: Boolean,
    items: List<IosContextMenuItem>,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    anchorBoundsInRoot: Rect? = null,
    preview: (@Composable () -> Unit)? = null
) {
    val isDark = IosColors.isDark
    val view = androidx.compose.ui.platform.LocalView.current
    val density = LocalDensity.current
    val primaryItems = remember(items) { items.filterNot { it.isDestructive } }
    val destructiveItems = remember(items) { items.filter { it.isDestructive } }

    // No-blur translucency tuned for legibility without RenderEffect
    val dimColor = if (isDark) Color.Black.copy(alpha = 0.60f) else Color(0xFF000A26).copy(alpha = 0.20f)
    val menuBg = if (isDark) Color(0xE8252525) else Color(0xF2F9F9F9)
    val menuBorder = if (isDark) Color.White.copy(alpha = 0.15f) else Color.Black.copy(alpha = 0.08f)
    val sepColor = if (isDark) Color.White.copy(alpha = 0.15f) else Color(0xFF3C3C43).copy(alpha = 0.20f)
    val previewBg = if (isDark) Color(0xFA1C1C1D) else Color(0xFAFFFFFF)

    var overlayOriginY by remember { mutableFloatStateOf(0f) }
    var containerHeightPx by remember { mutableIntStateOf(0) }
    var previewHeightPx by remember { mutableIntStateOf(0) }
    var menuHeightPx by remember { mutableIntStateOf(0) }

    val gapPx = with(density) { 10.dp.roundToPx() }
    val topSafePx = with(density) { 48.dp.roundToPx() }
    val bottomSafePx = with(density) { 36.dp.roundToPx() }

    val hasAnchor = anchorBoundsInRoot != null && containerHeightPx > 0
    val openAbove = remember(anchorBoundsInRoot, overlayOriginY, containerHeightPx, previewHeightPx, menuHeightPx) {
        if (!hasAnchor || anchorBoundsInRoot == null) false
        else {
            val anchorTop = anchorBoundsInRoot.top - overlayOriginY
            val spaceBelow = containerHeightPx - (anchorTop + previewHeightPx) - bottomSafePx
            val spaceAbove = anchorTop - topSafePx
            spaceBelow < menuHeightPx + gapPx && spaceAbove > spaceBelow
        }
    }

    val stackTopPx = remember(anchorBoundsInRoot, overlayOriginY, containerHeightPx, previewHeightPx, menuHeightPx, openAbove) {
        if (!hasAnchor || anchorBoundsInRoot == null) 0
        else {
            val anchorTop = (anchorBoundsInRoot.top - overlayOriginY).roundToInt()
            val totalHeight = (if (preview != null) previewHeightPx + gapPx else 0) + menuHeightPx
            val rawTop = if (openAbove) anchorTop - menuHeightPx - gapPx else anchorTop
            val maxTop = (containerHeightPx - bottomSafePx - totalHeight).coerceAtLeast(topSafePx)
            rawTop.coerceIn(topSafePx, maxTop)
        }
    }

    BackHandler(enabled = visible) { onDismiss() }

    AnimatedVisibility(
        visible = visible,
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { overlayOriginY = it.positionInRoot().y }
            .onSizeChanged { containerHeightPx = it.height },
        enter = fadeIn(tween(180)),
        exit = fadeOut(tween(140))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(dimColor)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
        ) {
            val menuCard: @Composable () -> Unit = {
                val orderedItems = remember(primaryItems, destructiveItems) { primaryItems + destructiveItems }
                val rowBounds = remember(orderedItems) { mutableStateMapOf<Int, Rect>() }
                var highlightedIdx by remember(visible, orderedItems) { mutableStateOf<Int?>(null) }

                Column(
                    modifier = Modifier
                        .width(250.dp)
                        .onSizeChanged { menuHeightPx = it.height }
                        .animateEnterExit(
                            enter = scaleIn(
                                initialScale = 0.1f,
                                transformOrigin = TransformOrigin(0.16f, if (openAbove) 1f else 0f),
                                animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f)
                            ) + fadeIn(tween(150)),
                            exit = scaleOut(
                                targetScale = 0.1f,
                                transformOrigin = TransformOrigin(0.16f, if (openAbove) 1f else 0f),
                                animationSpec = tween(130)
                            ) + fadeOut(tween(110))
                        )
                        .clip(RoundedCornerShape(22.dp))
                        .background(menuBg)
                        .border(0.5.dp, menuBorder, RoundedCornerShape(22.dp))
                        .pointerInput(orderedItems) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                down.consume()
                                fun hitTest(posY: Float): Int? {
                                    return rowBounds.entries.firstOrNull { (_, r) ->
                                        posY >= r.top && posY <= r.bottom
                                    }?.key
                                }
                                var active = hitTest(down.position.y)
                                highlightedIdx = active
                                if (active != null) {
                                    view.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                                }
                                var cancelled = false
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val ch = event.changes.firstOrNull() ?: break
                                    if (ch.isConsumed) {
                                        cancelled = true
                                        break
                                    }
                                    if (!ch.pressed) {
                                        ch.consume()
                                        break
                                    }
                                    ch.consume()
                                    val next = hitTest(ch.position.y)
                                    if (next != active) {
                                        active = next
                                        highlightedIdx = next
                                        if (next != null) {
                                            view.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                                        }
                                    }
                                }
                                highlightedIdx = null
                                if (!cancelled && active != null && active in orderedItems.indices) {
                                    val chosen = orderedItems[active]
                                    onDismiss()
                                    chosen.onClick()
                                }
                            }
                        }
                        .padding(vertical = 6.dp)
                ) {
                    primaryItems.forEachIndexed { idx, item ->
                        IosContextMenuRow(
                            item = item,
                            isHighlighted = highlightedIdx == idx,
                            modifier = Modifier.onGloballyPositioned { coords ->
                                rowBounds[idx] = coords.boundsInParent()
                            }
                        )
                        if (idx < primaryItems.lastIndex) {
                            IosDivider(startIndent = 16.dp, endIndent = 16.dp, color = sepColor)
                        }
                    }
                    if (primaryItems.isNotEmpty() && destructiveItems.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .height(6.dp)
                                .background(if (isDark) Color.Black.copy(alpha = 0.20f) else Color(0xFF8A8A8A).copy(alpha = 0.20f))
                        )
                    }
                    destructiveItems.forEachIndexed { idx, item ->
                        val globalIdx = primaryItems.size + idx
                        IosContextMenuRow(
                            item = item,
                            isHighlighted = highlightedIdx == globalIdx,
                            modifier = Modifier.onGloballyPositioned { coords ->
                                rowBounds[globalIdx] = coords.boundsInParent()
                            }
                        )
                        if (idx < destructiveItems.lastIndex) {
                            IosDivider(startIndent = 16.dp, endIndent = 16.dp, color = sepColor)
                        }
                    }
                }
            }

            val previewCard: @Composable () -> Unit = {
                if (preview != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onSizeChanged { previewHeightPx = it.height }
                            .animateEnterExit(
                                enter = scaleIn(
                                    initialScale = 0.96f,
                                    animationSpec = spring(dampingRatio = 0.80f, stiffness = 430f)
                                ) + fadeIn(tween(130)),
                                exit = scaleOut(targetScale = 0.97f, animationSpec = tween(120)) + fadeOut(tween(100))
                            )
                            .clip(RoundedCornerShape(30.dp))
                            .background(previewBg)
                            .border(0.5.dp, menuBorder, RoundedCornerShape(30.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onDismiss
                            )
                    ) {
                        preview()
                    }
                }
            }

            val stackModifier = if (hasAnchor) {
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .offset { IntOffset(0, stackTopPx) }
            } else {
                Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
            }

            Column(
                modifier = stackModifier,
                horizontalAlignment = Alignment.Start
            ) {
                if (openAbove) {
                    menuCard()
                    if (preview != null) {
                        Spacer(Modifier.height(10.dp))
                        previewCard()
                    }
                } else {
                    if (preview != null) {
                        previewCard()
                        Spacer(Modifier.height(10.dp))
                    }
                    menuCard()
                }
            }
        }
    }
}

@Composable
private fun IosContextMenuRow(
    item: IosContextMenuItem,
    isHighlighted: Boolean,
    modifier: Modifier = Modifier
) {
    val isDark = IosColors.isDark
    val highlightColor = if (isDark) Color.White.copy(alpha = 0.15f) else Color(0xFF3C3C43).copy(alpha = 0.20f)
    val bg by animateColorAsState(
        targetValue = if (isHighlighted) highlightColor else Color.Transparent,
        animationSpec = tween(65),
        label = "ctx_row_press"
    )
    val contentColor = if (item.isDestructive) (if (isDark) Color(0xFFEB5545) else Color(0xFFFF3B30)) else if (isDark) Color.White else Color.Black
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .clip(RoundedCornerShape(15.dp))
            .background(bg)
            .heightIn(min = 44.dp)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        IosText(
            text = item.label,
            fontSize = 17.sp,
            fontWeight = FontWeight.Normal,
            letterSpacing = (-0.3).sp,
            color = contentColor,
            maxLines = 1,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(12.dp))
        Box(
            modifier = Modifier.size(32.dp),
            contentAlignment = Alignment.Center
        ) {
            IosIcon(
                imageVector = item.icon,
                contentDescription = item.label,
                tint = contentColor,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

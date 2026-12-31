package com.jayra.app.ui.ios

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jayra.app.R
import kotlinx.coroutines.delay

val IosSfPro = FontFamily(
    Font(R.font.sf_pro_regular, FontWeight.Normal),
    Font(R.font.sf_pro_medium, FontWeight.Medium),
    Font(R.font.sf_pro_semibold, FontWeight.SemiBold),
    Font(R.font.sf_pro_bold, FontWeight.Bold)
)

object IosUiColors {
    fun groupedBg(isDark: Boolean) = if (isDark) Color(0xFF000000) else Color(0xFFF2F2F7)
    fun card(isDark: Boolean) = if (isDark) Color(0xFF1C1C1E) else Color(0xFFFFFFFF)
    fun pressed(isDark: Boolean) = if (isDark) Color(0xFF2C2C2E) else Color(0xFFE5E5EA)
    fun navBg(isDark: Boolean) = if (isDark) Color(0xF01C1C1E) else Color(0xF2F9F9FB)
    fun separator(isDark: Boolean) = if (isDark) Color(0xFF38383A) else Color(0xFFC6C6C8)
    fun label(isDark: Boolean) = if (isDark) Color(0xFFFFFFFF) else Color(0xFF000000)
    fun secondaryLabel(isDark: Boolean) = if (isDark) Color(0xFF8E8E93) else Color(0xFF6E6E73)
    fun blue(isDark: Boolean) = if (isDark) Color(0xFF0A84FF) else Color(0xFF007AFF)
    fun green(isDark: Boolean) = if (isDark) Color(0xFF30D158) else Color(0xFF34C759)
    fun red(isDark: Boolean) = if (isDark) Color(0xFFFF453A) else Color(0xFFFF3B30)
    fun orange(isDark: Boolean) = if (isDark) Color(0xFFFF9F0A) else Color(0xFFFF9500)
    fun fieldBg(isDark: Boolean) = if (isDark) Color(0xFF2C2C2E) else Color(0xFFEEEEF3)
}

enum class IosGlyph {
    BACK, CHEVRON_RIGHT, PLUS, CLOSE, CHECK, PERSON, MIC, STOP, PLAY, PAUSE, TRASH, POLL, CHECKLIST, SHARE, WARNING, SEARCH
}

@Composable
fun IosGlyphIcon(
    glyph: IosGlyph,
    tint: Color,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 1.9.dp
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = strokeWidth.toPx()
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (glyph) {
            IosGlyph.BACK -> {
                val p = Path().apply {
                    moveTo(w * 0.68f, h * 0.14f)
                    lineTo(w * 0.28f, h * 0.50f)
                    lineTo(w * 0.68f, h * 0.86f)
                }
                drawPath(p, tint, style = stroke)
            }
            IosGlyph.CHEVRON_RIGHT -> {
                val p = Path().apply {
                    moveTo(w * 0.32f, h * 0.14f)
                    lineTo(w * 0.72f, h * 0.50f)
                    lineTo(w * 0.32f, h * 0.86f)
                }
                drawPath(p, tint, style = stroke)
            }
            IosGlyph.PLUS -> {
                drawLine(tint, Offset(w * 0.50f, h * 0.18f), Offset(w * 0.50f, h * 0.82f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.18f, h * 0.50f), Offset(w * 0.82f, h * 0.50f), sw, StrokeCap.Round)
            }
            IosGlyph.CLOSE -> {
                drawLine(tint, Offset(w * 0.22f, h * 0.22f), Offset(w * 0.78f, h * 0.78f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.78f, h * 0.22f), Offset(w * 0.22f, h * 0.78f), sw, StrokeCap.Round)
            }
            IosGlyph.CHECK -> {
                val p = Path().apply {
                    moveTo(w * 0.18f, h * 0.52f)
                    lineTo(w * 0.40f, h * 0.74f)
                    lineTo(w * 0.82f, h * 0.28f)
                }
                drawPath(p, tint, style = stroke)
            }
            IosGlyph.PERSON -> {
                drawCircle(tint, radius = w * 0.19f, center = Offset(w * 0.50f, h * 0.32f), style = stroke)
                drawArc(
                    color = tint,
                    startAngle = 195f,
                    sweepAngle = 150f,
                    useCenter = false,
                    topLeft = Offset(w * 0.14f, h * 0.56f),
                    size = Size(w * 0.72f, h * 0.58f),
                    style = stroke
                )
            }
            IosGlyph.MIC -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.34f, h * 0.10f),
                    size = Size(w * 0.32f, h * 0.48f),
                    cornerRadius = CornerRadius(w * 0.16f, w * 0.16f),
                    style = stroke
                )
                drawArc(
                    color = tint,
                    startAngle = 0f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(w * 0.22f, h * 0.26f),
                    size = Size(w * 0.56f, h * 0.44f),
                    style = stroke
                )
                drawLine(tint, Offset(w * 0.50f, h * 0.70f), Offset(w * 0.50f, h * 0.88f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.34f, h * 0.88f), Offset(w * 0.66f, h * 0.88f), sw, StrokeCap.Round)
            }
            IosGlyph.STOP -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.22f, h * 0.22f),
                    size = Size(w * 0.56f, h * 0.56f),
                    cornerRadius = CornerRadius(w * 0.12f, w * 0.12f)
                )
            }
            IosGlyph.PLAY -> {
                val p = Path().apply {
                    moveTo(w * 0.24f, h * 0.14f)
                    lineTo(w * 0.86f, h * 0.50f)
                    lineTo(w * 0.24f, h * 0.86f)
                    close()
                }
                drawPath(p, tint)
            }
            IosGlyph.PAUSE -> {
                drawRoundRect(tint, Offset(w * 0.20f, h * 0.14f), Size(w * 0.22f, h * 0.72f), CornerRadius(w * 0.08f, w * 0.08f))
                drawRoundRect(tint, Offset(w * 0.58f, h * 0.14f), Size(w * 0.22f, h * 0.72f), CornerRadius(w * 0.08f, w * 0.08f))
            }
            IosGlyph.TRASH -> {
                drawLine(tint, Offset(w * 0.18f, h * 0.24f), Offset(w * 0.82f, h * 0.24f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.38f, h * 0.14f), Offset(w * 0.62f, h * 0.14f), sw, StrokeCap.Round)
                val bin = Path().apply {
                    moveTo(w * 0.26f, h * 0.24f)
                    lineTo(w * 0.32f, h * 0.86f)
                    lineTo(w * 0.68f, h * 0.86f)
                    lineTo(w * 0.74f, h * 0.24f)
                }
                drawPath(bin, tint, style = stroke)
            }
            IosGlyph.POLL -> {
                drawLine(tint, Offset(w * 0.16f, h * 0.28f), Offset(w * 0.56f, h * 0.28f), sw * 1.15f, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.16f, h * 0.52f), Offset(w * 0.84f, h * 0.52f), sw * 1.15f, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.16f, h * 0.76f), Offset(w * 0.70f, h * 0.76f), sw * 1.15f, StrokeCap.Round)
            }
            IosGlyph.CHECKLIST -> {
                val c1 = Path().apply { moveTo(w * 0.14f, h * 0.34f); lineTo(w * 0.24f, h * 0.44f); lineTo(w * 0.38f, h * 0.26f) }
                val c2 = Path().apply { moveTo(w * 0.14f, h * 0.68f); lineTo(w * 0.24f, h * 0.78f); lineTo(w * 0.38f, h * 0.60f) }
                drawPath(c1, tint, style = stroke)
                drawPath(c2, tint, style = stroke)
                drawLine(tint, Offset(w * 0.50f, h * 0.36f), Offset(w * 0.86f, h * 0.36f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.50f, h * 0.70f), Offset(w * 0.86f, h * 0.70f), sw, StrokeCap.Round)
            }
            IosGlyph.SHARE -> {
                drawLine(tint, Offset(w * 0.50f, h * 0.12f), Offset(w * 0.50f, h * 0.62f), sw, StrokeCap.Round)
                val up = Path().apply { moveTo(w * 0.30f, h * 0.30f); lineTo(w * 0.50f, h * 0.10f); lineTo(w * 0.70f, h * 0.30f) }
                drawPath(up, tint, style = stroke)
                val box = Path().apply {
                    moveTo(w * 0.30f, h * 0.44f)
                    lineTo(w * 0.18f, h * 0.44f)
                    lineTo(w * 0.18f, h * 0.88f)
                    lineTo(w * 0.82f, h * 0.88f)
                    lineTo(w * 0.82f, h * 0.44f)
                    lineTo(w * 0.70f, h * 0.44f)
                }
                drawPath(box, tint, style = stroke)
            }
            IosGlyph.WARNING -> {
                val tri = Path().apply {
                    moveTo(w * 0.50f, h * 0.14f)
                    lineTo(w * 0.88f, h * 0.84f)
                    lineTo(w * 0.12f, h * 0.84f)
                    close()
                }
                drawPath(tri, tint, style = stroke)
                drawLine(tint, Offset(w * 0.50f, h * 0.38f), Offset(w * 0.50f, h * 0.60f), sw, StrokeCap.Round)
                drawCircle(tint, radius = sw * 0.55f, center = Offset(w * 0.50f, h * 0.72f))
            }
            IosGlyph.SEARCH -> {
                drawCircle(tint, radius = w * 0.28f, center = Offset(w * 0.42f, h * 0.42f), style = stroke)
                drawLine(tint, Offset(w * 0.62f, h * 0.62f), Offset(w * 0.84f, h * 0.84f), sw, StrokeCap.Round)
            }
        }
    }
}

@Composable
fun IosNavBar(
    title: String,
    isDark: Boolean,
    backLabel: String = "Kembali",
    onBack: () -> Unit,
    actionLabel: String? = null,
    actionEnabled: Boolean = true,
    onAction: (() -> Unit)? = null
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(IosUiColors.navBg(isDark))
            .statusBarsPadding()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .padding(horizontal = 8.dp)
        ) {
            Row(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onBack
                    )
                    .padding(horizontal = 4.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IosGlyphIcon(
                    glyph = IosGlyph.BACK,
                    tint = IosUiColors.blue(isDark),
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.2.dp
                )
                if (backLabel.isNotBlank()) {
                    Spacer(Modifier.width(2.dp))
                    BasicText(
                        text = backLabel,
                        style = TextStyle(
                            fontFamily = IosSfPro,
                            color = IosUiColors.blue(isDark),
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Normal,
                            letterSpacing = (-0.4).sp
                        )
                    )
                }
            }
            BasicText(
                text = title,
                style = TextStyle(
                    fontFamily = IosSfPro,
                    color = IosUiColors.label(isDark),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.4).sp
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 92.dp)
            )
            if (!actionLabel.isNullOrBlank() && onAction != null) {
                BasicText(
                    text = actionLabel,
                    style = TextStyle(
                        fontFamily = IosSfPro,
                        color = if (actionEnabled) IosUiColors.blue(isDark) else IosUiColors.secondaryLabel(isDark).copy(alpha = 0.6f),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.4).sp
                    ),
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .clickable(
                            enabled = actionEnabled,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onAction
                        )
                        .padding(horizontal = 8.dp, vertical = 8.dp)
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.5.dp)
                .background(IosUiColors.separator(isDark))
        )
    }
}

@Composable
fun IosSectionHeader(
    text: String,
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    BasicText(
        text = text.uppercase(),
        style = TextStyle(
            fontFamily = IosSfPro,
            color = IosUiColors.secondaryLabel(isDark),
            fontSize = 12.sp,
            fontWeight = FontWeight.Normal,
            letterSpacing = 0.3.sp
        ),
        modifier = modifier.padding(start = 16.dp, end = 16.dp, bottom = 6.dp)
    )
}

@Composable
fun IosGroupedCard(
    isDark: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(IosUiColors.card(isDark))
            .border(
                0.5.dp,
                if (isDark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.04f),
                RoundedCornerShape(12.dp)
            ),
        content = content
    )
}

@Composable
fun IosHairline(isDark: Boolean, startPadding: Dp = 16.dp) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = startPadding)
            .height(0.5.dp)
            .background(IosUiColors.separator(isDark))
    )
}

@Composable
fun IosToggle(
    checked: Boolean,
    isDark: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 22.dp else 2.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "ios_toggle_thumb"
    )
    val trackColor = if (checked) {
        IosUiColors.green(isDark)
    } else {
        if (isDark) Color(0xFF39393D) else Color(0xFFE9E9EB)
    }
    Box(
        modifier = Modifier
            .size(width = 51.dp, height = 31.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(trackColor)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { onCheckedChange(!checked) }
            )
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset, y = 2.dp)
                .size(27.dp)
                .shadow(2.dp, CircleShape)
                .clip(CircleShape)
                .background(Color.White)
        )
    }
}

@Composable
fun IosTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    isDark: Boolean,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    maxLines: Int = if (singleLine) 1 else 4,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        if (value.isEmpty()) {
            BasicText(
                text = placeholder,
                style = TextStyle(
                    fontFamily = IosSfPro,
                    color = IosUiColors.secondaryLabel(isDark).copy(alpha = 0.72f),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Normal,
                    letterSpacing = (-0.3).sp
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            maxLines = maxLines,
            keyboardOptions = keyboardOptions,
            cursorBrush = SolidColor(IosUiColors.blue(isDark)),
            textStyle = TextStyle(
                fontFamily = IosSfPro,
                color = IosUiColors.label(isDark),
                fontSize = 16.sp,
                fontWeight = FontWeight.Normal,
                letterSpacing = (-0.3).sp
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
fun IosPrimaryButton(
    text: String,
    isDark: Boolean,
    enabled: Boolean = true,
    loading: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val bg = when {
        !enabled -> if (isDark) Color(0xFF2C2C2E) else Color(0xFFD1D1D6)
        pressed -> IosUiColors.blue(isDark).copy(alpha = 0.82f)
        else -> IosUiColors.blue(isDark)
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(50.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .alpha(if (enabled || loading) 1f else 0.75f)
            .clickable(
                enabled = enabled && !loading,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        if (loading) {
            IosActivityIndicator(color = Color.White, modifier = Modifier.size(20.dp))
        } else {
            BasicText(
                text = text,
                style = TextStyle(
                    fontFamily = IosSfPro,
                    color = if (enabled) Color.White else IosUiColors.secondaryLabel(isDark),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.4).sp
                )
            )
        }
    }
}

@Composable
fun IosActivityIndicator(
    color: Color,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "ios_spinner")
    val step by transition.animateFloat(
        initialValue = 0f,
        targetValue = 12f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 840, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ios_spinner_step"
    )
    val activeIndex = step.toInt() % 12
    Canvas(modifier = modifier) {
        val strokeW = (size.minDimension * 0.095f).coerceAtLeast(1.5f)
        val outerR = size.minDimension * 0.46f
        val innerR = size.minDimension * 0.24f
        for (i in 0 until 12) {
            val dist = (activeIndex - i + 12) % 12
            val alpha = (1f - dist / 12f).coerceIn(0.18f, 1f)
            rotate(degrees = i * 30f) {
                drawLine(
                    color = color.copy(alpha = alpha),
                    start = Offset(center.x, center.y - innerR),
                    end = Offset(center.x, center.y - outerR),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round
                )
            }
        }
    }
}

/** Compact iOS snackbar with message + action in one tight row (no Material Snackbar). */
@Composable
fun IosUndoSnackbar(
    visible: Boolean,
    message: String,
    actionLabel: String = "Urungkan",
    onAction: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(150)) + slideInVertically(tween(200)) { it / 2 },
        exit = fadeOut(tween(140)) + slideOutVertically(tween(160)) { it / 2 },
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(10.dp, RoundedCornerShape(14.dp))
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xF01C1C1E))
                .border(0.5.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            BasicText(
                text = message,
                style = TextStyle(
                    fontFamily = IosSfPro,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(4.dp))
            BasicText(
                text = actionLabel,
                style = TextStyle(
                    fontFamily = IosSfPro,
                    color = Color(0xFF0A84FF),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                modifier = Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onAction
                )
            )
        }
    }
}

@Composable
fun IosToastBanner(
    message: String?,
    isError: Boolean = false,
    isDark: Boolean = false,
    durationMs: Long = 2800L,
    onDismiss: () -> Unit
) {
    var displayText by remember { mutableStateOf("") }
    if (!message.isNullOrBlank()) {
        displayText = message
    }
    LaunchedEffect(message) {
        if (!message.isNullOrBlank()) {
            delay(durationMs)
            onDismiss()
        }
    }
    AnimatedVisibility(
        visible = !message.isNullOrBlank(),
        enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { -it },
        exit = fadeOut(tween(160)) + slideOutVertically(tween(180)) { -it }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(top = 10.dp, start = 16.dp, end = 16.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            Row(
                modifier = Modifier
                    .widthIn(max = 360.dp)
                    .shadow(8.dp, RoundedCornerShape(22.dp))
                    .clip(RoundedCornerShape(22.dp))
                    .background(if (isDark) Color(0xF01C1C1E) else Color(0xF5FFFFFF))
                    .border(
                        0.5.dp,
                        if (isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.08f),
                        RoundedCornerShape(22.dp)
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    )
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (isError) IosUiColors.red(isDark) else IosUiColors.green(isDark))
                )
                BasicText(
                    text = displayText,
                    style = TextStyle(
                        fontFamily = IosSfPro,
                        color = IosUiColors.label(isDark),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = (-0.2).sp
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

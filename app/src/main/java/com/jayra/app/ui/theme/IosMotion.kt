package com.jayra.app.ui.theme

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Standar fisika animasi spring ala iOS (UIKit / SwiftUI).
 * Semua menggunakan GPU / spring ringan agar 60-120fps di semua HP.
 */
object IosSpring {
    val Snappy = spring<Float>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMedium
    )
    val Smooth = spring<Float>(
        dampingRatio = 0.86f,
        stiffness = Spring.StiffnessMediumLow
    )
    val Bouncy = spring<Float>(
        dampingRatio = 0.62f,
        stiffness = Spring.StiffnessLow
    )
    val Page = spring<Float>(
        dampingRatio = 0.88f,
        stiffness = 380f
    )
    val Sheet = spring<Float>(
        dampingRatio = 0.80f,
        stiffness = 340f
    )
}

/**
 * Modifier klik bergaya iOS:
 * - Tanpa ripple gelombang Android
 * - Skala membal halus (default 0.96f) saat ditekan
 * - Opsional Taptic Engine haptic feedback
 */
fun Modifier.iosBounceClickable(
    enabled: Boolean = true,
    scaleDown: Float = 0.96f,
    haptic: Boolean = true,
    onClick: () -> Unit
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val hapticFeedback = LocalHapticFeedback.current

    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) scaleDown else 1f,
        animationSpec = if (isPressed) IosSpring.Snappy else IosSpring.Bouncy,
        label = "ios_bounce_scale"
    )

    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            enabled = enabled,
            interactionSource = interactionSource,
            indication = null,
            onClick = {
                if (haptic) {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                onClick()
            }
        )
}

/**
 * Efek shimmer loading gelap bergaya iOS / Apple Music.
 */
fun Modifier.iosShimmer(
    baseColor: Color = Color(0xFF1C1C1E),
    highlightColor: Color = Color(0xFF2C2C2E)
): Modifier = composed {
    val transition = rememberInfiniteTransition(label = "ios_shimmer")
    val translateAnim by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1000f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ios_shimmer_x"
    )
    val brush = Brush.linearGradient(
        colors = listOf(baseColor, highlightColor, baseColor),
        start = Offset(translateAnim - 300f, 0f),
        end = Offset(translateAnim, 200f)
    )
    this.background(brush)
}

/**
 * Border hairline tipis 0.5dp khas Apple Music / iOS Dark Matte.
 */
fun Modifier.iosHairlineBorder(
    color: Color = Color.White.copy(alpha = 0.12f),
    shape: Shape = RoundedCornerShape(16.dp),
    width: Dp = 0.5.dp
): Modifier = this.border(width = width, color = color, shape = shape)


@androidx.compose.runtime.Composable
fun IosWavyProgressBar(
    progress: Float,
    isPlaying: Boolean,
    modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier,
    activeColor: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color(0xFFFA2D48),
    trackColor: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color(0xFF38383A),
    strokeWidth: androidx.compose.ui.unit.Dp = 3.dp,
    amplitudeDp: androidx.compose.ui.unit.Dp = 3.dp,
    wavelengthDp: androidx.compose.ui.unit.Dp = 24.dp,
    showThumb: Boolean = false,
    thumbRadiusDp: androidx.compose.ui.unit.Dp = 6.dp
) {
    val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "ios_wave")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * kotlin.math.PI).toFloat(),
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = androidx.compose.animation.core.tween(durationMillis = 1200, easing = androidx.compose.animation.core.LinearEasing),
            repeatMode = androidx.compose.animation.core.RepeatMode.Restart
        ),
        label = "ios_wave_phase"
    )
    val clamped = progress.coerceIn(0f, 1f)
    val ampFactor by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = IosSpring.Smooth,
        label = "ios_wave_amp"
    )

    androidx.compose.foundation.Canvas(modifier = modifier) {
        val w = size.width
        val centerY = size.height / 2f
        val strokePx = strokeWidth.toPx()
        val ampPx = amplitudeDp.toPx() * ampFactor
        val wavePx = wavelengthDp.toPx().coerceAtLeast(8f)
        val activeEndX = w * clamped

        // Track belakang (lurus)
        drawLine(
            color = trackColor,
            start = androidx.compose.ui.geometry.Offset(activeEndX, centerY),
            end = androidx.compose.ui.geometry.Offset(w, centerY),
            strokeWidth = strokePx,
            cap = androidx.compose.ui.graphics.StrokeCap.Round
        )

        // Track aktif (bergelombang sinus saat playing, lurus saat pause)
        if (activeEndX > 0f) {
            val path = androidx.compose.ui.graphics.Path()
            val step = 3f
            var x = 0f
            while (x <= activeEndX) {
                val y = centerY + kotlin.math.sin((x / wavePx) * (2.0 * kotlin.math.PI) + phase).toFloat() * ampPx
                if (x == 0f) path.moveTo(x, y) else path.lineTo(x, y)
                x += step
            }
            val endY = centerY + kotlin.math.sin((activeEndX / wavePx) * (2.0 * kotlin.math.PI) + phase).toFloat() * ampPx
            path.lineTo(activeEndX, endY)
            drawPath(
                path = path,
                color = activeColor,
                style = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = strokePx,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round,
                    join = androidx.compose.ui.graphics.StrokeJoin.Round
                )
            )
            if (showThumb) {
                drawCircle(
                    color = androidx.compose.ui.graphics.Color.White,
                    radius = thumbRadiusDp.toPx(),
                    center = androidx.compose.ui.geometry.Offset(activeEndX, endY)
                )
            }
        } else if (showThumb) {
            drawCircle(
                color = androidx.compose.ui.graphics.Color.White,
                radius = thumbRadiusDp.toPx(),
                center = androidx.compose.ui.geometry.Offset(0f, centerY)
            )
        }
    }
}

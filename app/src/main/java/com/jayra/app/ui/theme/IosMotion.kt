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

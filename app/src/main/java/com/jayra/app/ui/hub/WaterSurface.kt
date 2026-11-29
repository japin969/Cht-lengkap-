package com.jayra.app.ui.hub

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.jayra.app.util.GlassEffectPrefs
import com.jayra.app.util.GlassTier
import kotlin.math.cos
import kotlin.math.sin

/**
 * MATERIAL 1: Liquid Water Caustic Backdrop
 * Permukaan air sutera pearlescent dengan pita cahaya kaustik multi-harmonik.
 * Zero blur — ringan & mulus di perangkat RAM 3 GB.
 */
@Composable
fun WaterSurfaceBackground(modifier: Modifier = Modifier) {
    val isGlassOn = GlassEffectPrefs.enabledState.value
    val tier = if (isGlassOn) GlassEffectPrefs.resolveTier() else GlassTier.OFF

    val phase = if (tier != GlassTier.OFF) {
        val transition = rememberInfiniteTransition(label = "water_caustics")
        val anim by transition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * Math.PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 9000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "water_phase"
        )
        anim
    } else {
        0.8f
    }

    Box(
        modifier = modifier.background(
            Brush.verticalGradient(
                colors = listOf(
                    Color(0xFFFCF8F9),
                    Color(0xFFF6ECEF),
                    Color(0xFFEEE1E6),
                    Color(0xFFF5ECEF)
                )
            )
        )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val phaseD = phase.toDouble()

            // Kedalaman kolam cahaya lembut (ambient water pools)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFFFFFFFF).copy(alpha = 0.55f), Color.Transparent),
                    center = Offset(w * 0.82f, h * 0.14f),
                    radius = w * 0.75f
                ),
                radius = w * 0.75f,
                center = Offset(w * 0.82f, h * 0.14f)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFFE5CDD6).copy(alpha = 0.32f), Color.Transparent),
                    center = Offset(w * 0.18f, h * 0.62f),
                    radius = w * 0.85f
                ),
                radius = w * 0.85f,
                center = Offset(w * 0.18f, h * 0.62f)
            )

            // Pita kaustik air (caustic light ribbons + trough shadows)
            val bandCount = 6
            for (i in 0 until bandCount) {
                val baseY = h * (0.08f + 0.16f * i)
                val amp = 16f + (i % 3) * 6f
                val freq = 2.6 + (i % 2) * 0.7

                val crestPath = Path()
                val shadowPath = Path()
                var x = -20f
                var first = true

                while (x <= w + 20f) {
                    val nx = (x / w) * freq * Math.PI
                    val wave = sin(nx + phaseD + i * 1.15) * amp +
                        cos(nx * 1.65 - phaseD * 0.7 + i * 0.8) * (amp * 0.42)
                    val y = baseY + wave.toFloat()

                    if (first) {
                        crestPath.moveTo(x, y)
                        shadowPath.moveTo(x, y + 10f)
                        first = false
                    } else {
                        crestPath.lineTo(x, y)
                        shadowPath.lineTo(x, y + 10f)
                    }
                    x += 14f
                }

                // Bayangan lembut cekungan riak air
                drawPath(
                    path = shadowPath,
                    color = Color(0xFFD9C2CB).copy(alpha = 0.18f),
                    style = Stroke(width = 18f, cap = StrokeCap.Round)
                )
                // Pita cahaya kaustik utama
                drawPath(
                    path = crestPath,
                    color = Color.White.copy(alpha = 0.42f - i * 0.025f),
                    style = Stroke(width = 14f, cap = StrokeCap.Round)
                )
                // Garis kilau tajam di puncak gelombang
                drawPath(
                    path = crestPath,
                    color = Color.White.copy(alpha = 0.62f),
                    style = Stroke(width = 2.2f, cap = StrokeCap.Round)
                )
            }
        }
    }
}

/**
 * MATERIAL 2: Thick Refractive Water-Glass Slab
 * Lempeng kaca tebal dengan refraksi riak air di bagian dalam, specular glare sudut,
 * dan double-bevel rim (tepi luar + tepi refraksi dalam).
 */
@Composable
fun WaterGlassCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val isGlassOn = GlassEffectPrefs.enabledState.value
    val tier = if (isGlassOn) GlassEffectPrefs.resolveTier() else GlassTier.OFF

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current

    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.985f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "card_press_scale"
    )

    val cornerRadius = 24.dp
    val shape = RoundedCornerShape(cornerRadius)

    val topAlpha = if (tier == GlassTier.OFF) 0.94f else 0.74f
    val bottomAlpha = if (tier == GlassTier.OFF) 0.88f else 0.36f

    Box(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .shadow(
                elevation = 10.dp,
                shape = shape,
                clip = false,
                ambientColor = Color(0x266B4F5B),
                spotColor = Color(0x335A3F4B)
            )
            .clip(shape)
            .drawWithContent {
                val rPx = cornerRadius.toPx()
                val cr = CornerRadius(rPx, rPx)

                // 1. Badan kaca frosted translucent
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = topAlpha),
                            Color(0xFFFDF8FA).copy(alpha = (topAlpha + bottomAlpha) * 0.5f),
                            Color(0xFFF5EAEE).copy(alpha = bottomAlpha)
                        )
                    ),
                    cornerRadius = cr,
                    size = size
                )

                // 2. Refraksi gelombang air di balik kaca (efek kaca berisi/di atas air)
                if (tier != GlassTier.OFF) {
                    val causticWave = Path().apply {
                        moveTo(0f, size.height * 0.62f)
                        cubicTo(
                            size.width * 0.28f, size.height * 0.38f,
                            size.width * 0.64f, size.height * 0.84f,
                            size.width, size.height * 0.44f
                        )
                        lineTo(size.width, size.height)
                        lineTo(0f, size.height)
                        close()
                    }
                    drawPath(
                        path = causticWave,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.28f),
                                Color(0xFFE7D4DC).copy(alpha = 0.14f)
                            )
                        )
                    )

                    // Garis kilau refraksi melengkung di dalam kaca
                    val innerRefraction = Path().apply {
                        moveTo(size.width * 0.52f, 0f)
                        cubicTo(
                            size.width * 0.64f, size.height * 0.36f,
                            size.width * 0.82f, size.height * 0.55f,
                            size.width, size.height * 0.32f
                        )
                    }
                    drawPath(
                        path = innerRefraction,
                        color = Color.White.copy(alpha = 0.45f),
                        style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                    )
                }

                // 3. Konten kartu (Thumbnail Material 3 + Teks)
                drawContent()

                // 4. Top meniscus sheen & top-left specular glare
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color.White.copy(alpha = 0.48f),
                            0.35f to Color.White.copy(alpha = 0.08f),
                            1.0f to Color.Transparent
                        )
                    ),
                    cornerRadius = cr,
                    size = size
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.White.copy(alpha = 0.32f), Color.Transparent),
                        center = Offset(size.width * 0.10f, size.height * 0.12f),
                        radius = size.minDimension * 0.95f
                    ),
                    radius = size.minDimension * 0.95f,
                    center = Offset(size.width * 0.10f, size.height * 0.12f)
                )

                // 5. Double-Bevel Glass Rim (bingkai luar mengilap + tepi refraksi dalam)
                val outerStroke = 1.35.dp.toPx()
                drawRoundRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.96f),
                            Color.White.copy(alpha = 0.42f),
                            Color(0xFFD8C2CB).copy(alpha = 0.48f),
                            Color.White.copy(alpha = 0.85f)
                        ),
                        start = Offset.Zero,
                        end = Offset(size.width, size.height)
                    ),
                    topLeft = Offset(outerStroke / 2f, outerStroke / 2f),
                    size = Size(size.width - outerStroke, size.height - outerStroke),
                    cornerRadius = cr,
                    style = Stroke(width = outerStroke)
                )

                val inset = 2.dp.toPx()
                val innerStroke = 0.8.dp.toPx()
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.55f),
                            Color.Transparent,
                            Color(0xFFC5AEB8).copy(alpha = 0.25f)
                        )
                    ),
                    topLeft = Offset(inset, inset),
                    size = Size(size.width - inset * 2f, size.height - inset * 2f),
                    cornerRadius = CornerRadius((rPx - inset).coerceAtLeast(0f)),
                    style = Stroke(width = innerStroke)
                )
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
            content = content
        )
    }
}

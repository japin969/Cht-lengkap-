package com.jayra.app.util

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jayra.app.ui.theme.AuralysOutline

/**
 * JAYRA — Flat iOS / Auralys Surface (TANPA blur, TANPA RenderEffect, TANPA glassmorphism berat).
 *
 * Menggunakan fill solid / translucent flat dan outline tipis 1dp (#38383A / alpha)
 * untuk menjaga tampilan iOS bersih dan GPU cost minimal.
 */
@Composable
fun Modifier.glassSurface(
    solidColor: Color,
    cornerRadius: Dp = 20.dp
): Modifier {
    val shape = RoundedCornerShape(cornerRadius)
    return this
        .clip(shape)
        .background(solidColor)
        .border(
            width = 0.75.dp,
            color = AuralysOutline.copy(alpha = 0.75f),
            shape = shape
        )
}

@Deprecated(
    "Gunakan glassSurface(solidColor, cornerRadius) tanpa blur",
    replaceWith = ReplaceWith("glassSurface(solidColor, cornerRadius)")
)
@Composable
fun Modifier.glassSurface(
    solidColor: Color,
    tintAlpha: Float,
    blurRadius: Dp,
    cornerRadius: Dp = 0.dp
): Modifier = this.glassSurface(
    solidColor = solidColor.copy(alpha = tintAlpha.coerceIn(0.85f, 1f)),
    cornerRadius = cornerRadius
)

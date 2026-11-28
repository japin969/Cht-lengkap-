package com.jayra.app.ui.hub

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.math.sin

@Composable
fun WaterSurfaceBackground(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "water")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(6000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "phase"
    )

    Box(modifier = modifier.background(
        Brush.verticalGradient(listOf(Color(0xFFF7F0F2L), Color(0xFFEEDFE3L), Color(0xFFF3E9ECL)))
    )) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val phaseD = phase.toDouble()
            for (i in 0 until 7) {
                val baseY = size.height * (0.10f + 0.13f * i)
                val amp = 10f + i * 2.5f
                val path = Path().apply { moveTo(0f, baseY) }
                var x = 0f
                while (x <= size.width) {
                    val t = (x / size.width) * 4.0 * Math.PI + phaseD + i * 0.9
                    path.lineTo(x, baseY + (sin(t) * amp).toFloat())
                    x += 10f
                }
                drawPath(path, Color.White.copy(alpha = 0.08f + 0.02f * i), Stroke(2f))
            }
        }
    }
}

@Composable
fun WaterGlassCard(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Box(modifier = modifier.fillMaxWidth().shadow(8.dp, shape).clip(shape)
        .background(Brush.verticalGradient(listOf(Color.White.copy(0.60f), Color.White.copy(0.28f))))
        .border(1.2.dp, Color.White.copy(0.85f), shape)
        .clickable(onClick = onClick)
    ) {
        Box(Modifier.matchParentSize().background(
            Brush.verticalGradient(colorStops = arrayOf(0f to Color.White.copy(0.35f), 0.45f to Color.White.copy(0f)))
        ))
        Column(modifier = Modifier.padding(16.dp), content = content)
    }
}

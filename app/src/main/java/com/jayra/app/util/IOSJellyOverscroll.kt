package com.jayra.app.util

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.launch
import kotlin.math.abs

fun Modifier.iosJellyOverscroll(
    maxOffset: Float = 150f,
    resistance: Float = 0.34f
): Modifier = composed {
    val scope = rememberCoroutineScope()
    val offsetY = remember { Animatable(0f) }

    val connection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && offsetY.value != 0f) {
                    val cur = offsetY.value
                    val next = cur + available.y * resistance
                    val crossedZero = (cur > 0f && next <= 0f) || (cur < 0f && next >= 0f)
                    scope.launch {
                        offsetY.snapTo(if (crossedZero) 0f else next.coerceIn(-maxOffset, maxOffset))
                    }
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (source == NestedScrollSource.UserInput && abs(available.y) > 0.5f) {
                    val next = (offsetY.value + available.y * resistance).coerceIn(-maxOffset, maxOffset)
                    scope.launch { offsetY.snapTo(next) }
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (offsetY.value != 0f) {
                    offsetY.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(
                            dampingRatio = 0.48f,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    )
                }
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (abs(available.y) > 120f && offsetY.value == 0f) {
                    val impulse = (available.y * 0.018f).coerceIn(-65f, 65f)
                    offsetY.snapTo(impulse)
                }
                if (offsetY.value != 0f) {
                    offsetY.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(
                            dampingRatio = 0.48f,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    )
                }
                return Velocity.Zero
            }
        }
    }

    this
        .nestedScroll(connection)
        .graphicsLayer {
            val v = offsetY.value
            if (v != 0f) {
                translationY = v
                val stretch = (abs(v) / 2000f).coerceAtMost(0.042f)
                scaleY = 1f + stretch
                transformOrigin = TransformOrigin(0.5f, if (v > 0f) 0f else 1f)
            }
        }
}

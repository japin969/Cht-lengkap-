package com.jayra.app.util

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

private fun iosRubberBand(rawDelta: Float, dimension: Float = 520f): Float {
    val d = abs(rawDelta)
    val c = 0.55f
    val result = (1f - (1f / ((d * c / dimension) + 1f))) * dimension
    return result * sign(rawDelta)
}

fun Modifier.iosJellyOverscroll(): Modifier = composed {
    val scope = rememberCoroutineScope()
    val rawPull = remember { Animatable(0f) }

    val connection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && rawPull.value != 0f) {
                    val cur = rawPull.value
                    val next = cur + available.y
                    val crossedZero = (cur > 0f && next <= 0f) || (cur < 0f && next >= 0f)
                    scope.launch {
                        rawPull.snapTo(if (crossedZero) 0f else next)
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
                    scope.launch {
                        rawPull.snapTo(rawPull.value + available.y)
                    }
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (rawPull.value != 0f) {
                    rawPull.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(dampingRatio = 0.86f, stiffness = 360f)
                    )
                }
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (abs(available.y) > 250f && rawPull.value == 0f) {
                    val impulse = (available.y * 0.025f).coerceIn(-140f, 140f)
                    rawPull.snapTo(impulse)
                }
                if (rawPull.value != 0f) {
                    rawPull.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(dampingRatio = 0.86f, stiffness = 360f)
                    )
                }
                return Velocity.Zero
            }
        }
    }

    this
        .nestedScroll(connection)
        .graphicsLayer {
            val v = rawPull.value
            if (v != 0f) {
                translationY = iosRubberBand(v)
            }
        }
}

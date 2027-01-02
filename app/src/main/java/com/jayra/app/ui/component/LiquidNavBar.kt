package com.jayra.app.ui.component

import android.net.Uri
import android.widget.VideoView
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.jayra.app.R
import kotlin.math.abs

data class JayraNavItem(
    val label: String,
    @androidx.annotation.DrawableRes val iconRes: Int
)

val jayraNavItems = listOf(
    JayraNavItem("Chat", R.drawable.ic_chat),
    JayraNavItem("Calls", R.drawable.ic_panggilan),
    JayraNavItem("Music", R.drawable.ic_music),
    JayraNavItem("Hub", R.drawable.ic_hub),
    JayraNavItem("Settings", R.drawable.ic_setting)
)

@Composable
fun LiquidNavBar(
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    isFolded: Boolean,
    modifier: Modifier = Modifier,
    scrollStretch: Float = 0f,
    onExpandRequested: () -> Unit = {}
) {
    val ctx = LocalContext.current
    val videoView = remember {
        object : VideoView(ctx) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                setMeasuredDimension(
                    MeasureSpec.getSize(widthMeasureSpec),
                    MeasureSpec.getSize(heightMeasureSpec)
                )
            }
        }.apply {
            setVideoURI(Uri.parse("android.resource://${ctx.packageName}/${R.raw.nav_bg}"))
            setOnPreparedListener { mp ->
                mp.isLooping = true
                mp.setVideoScalingMode(android.media.MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING)
                mp.setVolume(0f, 0f)
                start()
            }
        }
    }
    DisposableEffect(Unit) { onDispose { videoView.stopPlayback() } }

    // Anti-lag: pause video saat app background
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            when (e) {
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> videoView.pause()
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> videoView.start()
                else -> {}
            }
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }

    val scaleAnim = remember { Animatable(1f) }
    LaunchedEffect(selectedIndex) {
        scaleAnim.snapTo(0.92f)
        scaleAnim.animateTo(
            targetValue = 1.15f,
            animationSpec = spring(dampingRatio = 0.56f, stiffness = 420f)
        )
    }

    val collapseFraction by animateFloatAsState(
        targetValue = if (isFolded) 1f else 0f,
        animationSpec = spring(
            dampingRatio = 0.72f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "nav_collapse_fraction"
    )
    val linearScrollIconScale = (1f - (abs(scrollStretch).coerceIn(0f, 1f) * 0.14f) - (collapseFraction * 0.06f))
        .coerceIn(0.80f, 1.05f)
    val expandedAlpha = (1f - collapseFraction * 1.45f).coerceIn(0f, 1f)
    val foldedAlpha = ((collapseFraction - 0.35f) / 0.65f).coerceIn(0f, 1f)

    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = Alignment.CenterEnd
    ) {
        val targetWidth = if (isFolded) 56.dp else maxWidth
        val animatedWidth by animateDpAsState(
            targetValue = targetWidth,
            animationSpec = spring(
                dampingRatio = 0.70f,
                stiffness = 360f
            ),
            label = "nav_pill_width"
        )
        val barHeight = 64.dp - (8.dp * collapseFraction)
        val cornerRadius = 32.dp - (4.dp * collapseFraction)
        val pillShape = RoundedCornerShape(cornerRadius)

        Box(
            modifier = Modifier
                .width(animatedWidth)
                .height(barHeight)
                .shadow(
                    elevation = 16.dp,
                    shape = pillShape,
                    ambientColor = Color.Black.copy(alpha = 0.35f),
                    spotColor = Color.Black.copy(alpha = 0.45f)
                )
                .clip(pillShape)
                .background(Color.Black)
                .border(
                    width = 0.85.dp,
                    brush = Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.34f),
                            Color.White.copy(alpha = 0.10f)
                        )
                    ),
                    shape = pillShape
                )
        ) {
            AndroidView(
                factory = { videoView },
                update = { /* video terus berjalan mulus tanpa restart saat fold/ganti tab */ },
                modifier = Modifier
                    .fillMaxSize()
                    .scale(1.03f)
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x36000000))
            )

            if (expandedAlpha > 0.02f) {
                val itemCount = jayraNavItems.size
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 5.dp, vertical = 4.dp)
                        .graphicsLayer { alpha = expandedAlpha }
                ) {
                    val gap = 2.dp
                    val itemWidth = (maxWidth - gap * (itemCount - 1)) / itemCount
                    val indicatorOffset by animateDpAsState(
                        targetValue = (itemWidth + gap) * selectedIndex,
                        animationSpec = spring(
                            dampingRatio = 0.78f,
                            stiffness = 380f
                        ),
                        label = "nav_sliding_pill_offset"
                    )
                    // Sliding glass capsule
                    Box(
                        modifier = Modifier
                            .offset(x = indicatorOffset)
                            .width(itemWidth)
                            .height(56.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(Color(0x4AFFFFFF))
                            .border(
                                width = 0.6.dp,
                                color = Color.White.copy(alpha = 0.28f),
                                shape = RoundedCornerShape(24.dp)
                            )
                    )
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(gap)
                    ) {
                        jayraNavItems.forEachIndexed { i, item ->
                            val selected = i == selectedIndex
                            val interaction = remember { MutableInteractionSource() }
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(56.dp)
                                    .clip(RoundedCornerShape(24.dp))
                                .clickable(
                                    interactionSource = interaction,
                                    indication = null,
                                    enabled = !isFolded
                                ) {
                                    if (selectedIndex != i) onSelect(i)
                                },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                painter = painterResource(item.iconRes),
                                contentDescription = item.label,
                                tint = Color.White,
                                modifier = Modifier
                                    .size(23.dp)
                                    .graphicsLayer {
                                        val activeScale = if (selected) scaleAnim.value else 1f
                                        val finalScale = activeScale * linearScrollIconScale
                                        scaleX = finalScale
                                        scaleY = finalScale
                                        rotationZ = when {
                                            selected && item.label == "Settings" -> 90f
                                            selected && item.label == "Music" -> -6f
                                            else -> 0f
                                        }
                                    }
                            )
                            Text(
                                text = item.label,
                                color = Color.White,
                                fontSize = 10.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                fontFamily = com.jayra.app.ui.theme.SFProFontFamily,
                                lineHeight = 11.sp
                            )
                        }
                    }
                    }
                }
            }

            if (foldedAlpha > 0.02f) {
                val activeItem = jayraNavItems.getOrElse(selectedIndex) { jayraNavItems.first() }
                val expandInteraction = remember { MutableInteractionSource() }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .graphicsLayer { alpha = foldedAlpha }
                        .clickable(
                            interactionSource = expandInteraction,
                            indication = null,
                            enabled = isFolded
                        ) {
                            onExpandRequested()
                        }
                ) {
                    Icon(
                        painter = painterResource(activeItem.iconRes),
                        contentDescription = activeItem.label,
                        tint = Color.White,
                        modifier = Modifier
                            .size(24.dp)
                            .graphicsLayer {
                                val s = linearScrollIconScale
                                scaleX = s
                                scaleY = s
                            }
                    )
                }
            }
        }
    }
}

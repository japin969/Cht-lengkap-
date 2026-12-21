package com.jayra.app.ui.component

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jayra.app.R
import com.jayra.app.ui.theme.AuralysAccent
import com.jayra.app.ui.theme.AuralysOutline
import com.jayra.app.ui.theme.AuralysPill
import com.jayra.app.ui.theme.AuralysSurface
import com.jayra.app.ui.theme.AuralysTextPrimary
import com.jayra.app.ui.theme.AuralysTextSecondary
import com.jayra.app.ui.theme.SFProFontFamily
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

/**
 * iOS / Auralys flat pill bottom navigation bar.
 * TANPA blur, TANPA RenderEffect, TANPA looping VideoView.
 */
@Composable
fun LiquidNavBar(
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    isFolded: Boolean,
    modifier: Modifier = Modifier,
    scrollStretch: Float = 0f,
    onExpandRequested: () -> Unit = {}
) {
    val scaleAnim = remember { Animatable(1f) }
    LaunchedEffect(selectedIndex) {
        scaleAnim.snapTo(0.92f)
        scaleAnim.animateTo(
            targetValue = 1.08f,
            animationSpec = spring(dampingRatio = 0.64f, stiffness = 420f)
        )
        scaleAnim.animateTo(
            targetValue = 1f,
            animationSpec = spring(dampingRatio = 0.72f, stiffness = 360f)
        )
    }

    val collapseFraction by animateFloatAsState(
        targetValue = if (isFolded) 1f else 0f,
        animationSpec = spring(
            dampingRatio = 0.76f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "nav_collapse_fraction"
    )
    val linearScrollIconScale = (1f - (abs(scrollStretch).coerceIn(0f, 1f) * 0.10f) - (collapseFraction * 0.04f))
        .coerceIn(0.84f, 1.04f)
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
                dampingRatio = 0.74f,
                stiffness = 380f
            ),
            label = "nav_pill_width"
        )
        val barHeight = 64.dp - (8.dp * collapseFraction)
        val cornerRadius = 28.dp - (2.dp * collapseFraction)
        val pillShape = RoundedCornerShape(cornerRadius)

        Box(
            modifier = Modifier
                .width(animatedWidth)
                .height(barHeight)
                .clip(pillShape)
                .background(AuralysSurface.copy(alpha = 0.96f))
                .border(
                    width = 1.dp,
                    color = AuralysOutline,
                    shape = pillShape
                )
        ) {
            if (expandedAlpha > 0.02f) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 6.dp, vertical = 5.dp)
                        .graphicsLayer { alpha = expandedAlpha },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    jayraNavItems.forEachIndexed { i, item ->
                        val selected = i == selectedIndex
                        val interaction = remember { MutableInteractionSource() }
                        val pillBg by animateColorAsState(
                            targetValue = if (selected) AuralysPill else Color.Transparent,
                            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                            label = "nav_item_bg"
                        )
                        val contentTint by animateColorAsState(
                            targetValue = if (selected) AuralysAccent else AuralysTextSecondary,
                            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                            label = "nav_item_tint"
                        )
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .height(54.dp)
                                .clip(RoundedCornerShape(22.dp))
                                .background(pillBg)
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
                                tint = contentTint,
                                modifier = Modifier
                                    .size(22.dp)
                                    .graphicsLayer {
                                        val activeScale = if (selected) scaleAnim.value else 1f
                                        val finalScale = activeScale * linearScrollIconScale
                                        scaleX = finalScale
                                        scaleY = finalScale
                                    }
                            )
                            Text(
                                text = item.label,
                                color = if (selected) AuralysTextPrimary else AuralysTextSecondary,
                                fontSize = 10.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                fontFamily = SFProFontFamily,
                                lineHeight = 12.sp
                            )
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
                        tint = AuralysAccent,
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

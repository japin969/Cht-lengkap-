package com.jayra.app.ui.anime

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import kotlin.math.abs
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.outlined.Whatshot
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.jayra.app.data.NetworkClient
import com.jayra.app.data.AnimeCardItem
import com.jayra.app.ui.theme.SFProFontFamily
import com.jayra.app.ui.theme.Typography

object NetflixColors {
    var isDarkTheme by mutableStateOf(true)
    val Black: Color get() = if (isDarkTheme) Color(0xFF000000) else Color(0xFFF5F5F7)
    val Background: Color get() = if (isDarkTheme) Color(0xFF08080A) else Color(0xFFF2F2F7)
    val Surface: Color get() = if (isDarkTheme) Color(0xFF141416) else Color(0xFFFFFFFF)
    val SurfaceElevated: Color get() = if (isDarkTheme) Color(0xFF1E1E22) else Color(0xFFE5E5EA)
    val SurfaceHighlight: Color get() = if (isDarkTheme) Color(0xFF2C2C32) else Color(0xFFD1D1D6)
    val FrostedBar: Color get() = if (isDarkTheme) Color(0xEB101013) else Color(0xF2FFFFFF)
    val Red = Color(0xFFE50914)
    val RedDark = Color(0xFFB20710)
    val MatchGreen = Color(0xFF34C759)
    val TextPrimary: Color get() = if (isDarkTheme) Color(0xFFFFFFFF) else Color(0xFF111113)
    val TextSecondary: Color get() = if (isDarkTheme) Color(0xFFAEAEB2) else Color(0xFF5C5C62)
    val TextMuted: Color get() = if (isDarkTheme) Color(0xFF6E6E73) else Color(0xFF8E8E93)
    val HairlineBorder: Color get() = if (isDarkTheme) Color(0x26FFFFFF) else Color(0x1C000000)
}

@Composable
fun NetflixAnimeTheme(content: @Composable () -> Unit) {
    val scheme = if (NetflixColors.isDarkTheme) {
        darkColorScheme(
            primary = NetflixColors.Red, onPrimary = Color.White,
            secondary = NetflixColors.SurfaceElevated, onSecondary = Color.White,
            background = NetflixColors.Black, onBackground = NetflixColors.TextPrimary,
            surface = NetflixColors.Surface, onSurface = NetflixColors.TextPrimary,
            surfaceVariant = NetflixColors.SurfaceElevated, onSurfaceVariant = NetflixColors.TextSecondary,
            outline = NetflixColors.HairlineBorder
        )
    } else {
        lightColorScheme(
            primary = NetflixColors.Red, onPrimary = Color.White,
            secondary = NetflixColors.SurfaceElevated, onSecondary = NetflixColors.TextPrimary,
            background = NetflixColors.Black, onBackground = NetflixColors.TextPrimary,
            surface = NetflixColors.Surface, onSurface = NetflixColors.TextPrimary,
            surfaceVariant = NetflixColors.SurfaceElevated, onSurfaceVariant = NetflixColors.TextSecondary,
            outline = NetflixColors.HairlineBorder
        )
    }
    MaterialTheme(
        colorScheme = scheme,
        typography = Typography,
        content = content
    )
}

fun Modifier.iosSpringClickable(
    pressedScale: Float = 0.95f,
    enabled: Boolean = true,
    hapticFeedback: Boolean = true,
    onClick: () -> Unit
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val haptics = LocalHapticFeedback.current
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = 0.80f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "auralyse_spring_scale"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            onClick = {
                if (hapticFeedback) {
                    runCatching { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                }
                onClick()
            }
        )
}

@Composable
fun AuralyseShimmerBox(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(16.dp)
) {
    val transition = rememberInfiniteTransition(label = "auralyse_shimmer")
    val translateAnim by transition.animateFloat(
        initialValue = 0f,
        targetValue = 900f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1150),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmer_offset"
    )
    val shimmerBrush = Brush.linearGradient(
        colors = if (NetflixColors.isDarkTheme) {
            listOf(Color(0xFF151519), Color(0xFF24242B), Color(0xFF151519))
        } else {
            listOf(Color(0xFFE5E5EA), Color(0xFFF2F2F7), Color(0xFFE5E5EA))
        },
        start = Offset(translateAnim - 300f, 0f),
        end = Offset(translateAnim, 300f)
    )
    Box(
        modifier = modifier
            .clip(shape)
            .background(shimmerBrush)
            .border(0.5.dp, NetflixColors.HairlineBorder, shape)
    )
}

enum class NetflixTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME("Beranda", Icons.Rounded.Home, Icons.Outlined.Home),
    NEW_HOT("Baru & Populer", Icons.Rounded.Whatshot, Icons.Outlined.Whatshot),
    EXPLORE("Jelajah", Icons.Rounded.Explore, Icons.Outlined.Explore),
    MY_NETFLIX("Daftar Saya", Icons.Rounded.VideoLibrary, Icons.Outlined.VideoLibrary)
}

sealed interface NetflixRoute {
    data object MainTabs : NetflixRoute
    data class Detail(val slug: String) : NetflixRoute
    data class Player(
        val episodeSlug: String,
        val animeSlug: String = "",
        val animeTitle: String = ""
    ) : NetflixRoute
    data class Catalog(
        val title: String,
        val endpointKey: String,
        val slug: String = ""
    ) : NetflixRoute
}

@Composable
fun NetflixMonogramBadge(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(28.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(
                Brush.verticalGradient(
                    listOf(NetflixColors.Red, NetflixColors.RedDark)
                )
            )
            .border(0.5.dp, Color(0x44FFFFFF), RoundedCornerShape(16.dp)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "J",
            fontFamily = SFProFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 17.sp,
            color = Color.White
        )
    }
}

@Composable
fun NetflixPosterTile(
    anime: AnimeCardItem,
    onClick: () -> Unit,
    onQuickInfo: (() -> Unit)? = null,
    rankNumber: Int? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val imageLoader = remember(context) { NetworkClient.imageLoader(context) }
    val posterRequest = remember(context, anime.bestImage) {
        ImageRequest.Builder(context)
            .data(anime.bestImage)
            .size(320, 460)
            .crossfade(140)
            .build()
    }
    val cardShape = RoundedCornerShape(16.dp)

    Column(
        modifier = modifier
            .width(if (rankNumber != null) 144.dp else 116.dp)
            .iosSpringClickable(pressedScale = 0.965f, onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(168.dp)
                .clip(cardShape)
                .background(NetflixColors.SurfaceElevated)
                .border(0.5.dp, NetflixColors.HairlineBorder, cardShape)
        ) {
            AsyncImage(
                imageLoader = imageLoader,
                model = posterRequest,
                contentDescription = anime.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color(0x40000000),
                            0.45f to Color.Transparent,
                            1.0f to Color(0xD9000000)
                        )
                    )
            )

            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(NetflixColors.Red),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "J",
                        fontFamily = SFProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = Color.White
                    )
                }
                anime.type?.takeIf { it.isNotBlank() }?.let { t ->
                    Text(
                        text = t.uppercase(),
                        fontFamily = SFProFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 9.sp,
                        color = Color.White,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color(0x88000000))
                            .border(0.5.dp, NetflixColors.HairlineBorder, CircleShape)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            if (rankNumber != null) {
                Text(
                    text = rankNumber.toString(),
                    fontFamily = SFProFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 44.sp,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 8.dp, bottom = 22.dp)
                )
            }

            anime.displayBadge?.let { badge ->
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 7.dp, vertical = 7.dp)
                        .fillMaxWidth()
                        .clip(CircleShape)
                        .background(NetflixColors.Red.copy(alpha = 0.94f))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = badge,
                        fontFamily = SFProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 9.sp,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp)
        ) {
            Text(
                text = anime.title ?: "Tanpa Judul",
                fontFamily = SFProFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                color = NetflixColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (onQuickInfo != null) {
                Box(
                    modifier = Modifier
                        .padding(start = 4.dp)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(NetflixColors.SurfaceElevated)
                        .iosSpringClickable(pressedScale = 0.88f, onClick = onQuickInfo),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = "Info Cepat",
                        tint = NetflixColors.TextSecondary,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun NetflixBottomNavBar(
    selectedTab: NetflixTab,
    onSelectTab: (NetflixTab) -> Unit,
    isFolded: Boolean = false,
    scrollStretch: Float = 0f,
    onExpandRequested: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val collapseFraction by animateFloatAsState(
        targetValue = if (isFolded) 1f else 0f,
        animationSpec = spring(
            dampingRatio = 0.72f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "anime_nav_collapse"
    )
    val absStretch = abs(scrollStretch).coerceIn(0f, 1f)
    val linearScrollIconScale = (1f - (absStretch * 0.14f) - (collapseFraction * 0.06f))
        .coerceIn(0.80f, 1.05f)
    val expandedAlpha = (1f - collapseFraction * 1.45f).coerceIn(0f, 1f)
    val foldedAlpha = ((collapseFraction - 0.35f) / 0.65f).coerceIn(0f, 1f)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.CenterEnd
    ) {
        val targetWidth = if (isFolded) 56.dp else maxWidth
        val animatedWidth by animateDpAsState(
            targetValue = targetWidth,
            animationSpec = spring(
                dampingRatio = 0.70f,
                stiffness = 360f
            ),
            label = "anime_nav_width"
        )
        val barHeight = 64.dp - (8.dp * collapseFraction)
        val cornerRadius = 30.dp + (2.dp * collapseFraction)
        val shape = RoundedCornerShape(cornerRadius)

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .width(animatedWidth)
                .height(barHeight)
                .graphicsLayer {
                    translationY = scrollStretch * 8.dp.toPx()
                    scaleX = 1f - (absStretch * 0.03f)
                    scaleY = 1f + (absStretch * 0.04f)
                }
                .clip(shape)
                .background(NetflixColors.FrostedBar, shape)
                .border(
                    width = 0.65.dp,
                    brush = Brush.verticalGradient(
                        if (NetflixColors.isDarkTheme) listOf(Color(0x40FFFFFF), Color(0x14FFFFFF))
                        else listOf(Color(0x28000000), Color(0x0D000000))
                    ),
                    shape = shape
                )
        ) {
            if (expandedAlpha > 0.02f) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 8.dp)
                        .graphicsLayer { alpha = expandedAlpha },
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    NetflixTab.entries.forEach { tab ->
                        val isSelected = tab == selectedTab
                        val tint by animateColorAsState(
                            targetValue = if (isSelected) NetflixColors.Red else NetflixColors.TextMuted,
                            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                            label = "anime_tab_tint"
                        )
                        val bgAlpha by animateFloatAsState(
                            targetValue = if (isSelected) 0.16f else 0f,
                            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                            label = "anime_tab_pill"
                        )

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .clip(RoundedCornerShape(22.dp))
                                .background(NetflixColors.Red.copy(alpha = bgAlpha))
                                .iosSpringClickable(pressedScale = 0.90f) { onSelectTab(tab) }
                        ) {
                            Icon(
                                imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                                contentDescription = tab.label,
                                tint = tint,
                                modifier = Modifier
                                    .size(22.dp)
                                    .graphicsLayer {
                                        scaleX = linearScrollIconScale
                                        scaleY = linearScrollIconScale
                                    }
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = tab.label,
                                fontFamily = SFProFontFamily,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                fontSize = 11.sp,
                                color = tint,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            if (foldedAlpha > 0.02f) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = foldedAlpha
                            scaleX = linearScrollIconScale
                            scaleY = linearScrollIconScale
                        }
                        .iosSpringClickable(pressedScale = 0.88f) {
                            onExpandRequested()
                        }
                ) {
                    Icon(
                        imageVector = selectedTab.selectedIcon,
                        contentDescription = "Buka Navigasi Anime",
                        tint = NetflixColors.Red,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
    }
}

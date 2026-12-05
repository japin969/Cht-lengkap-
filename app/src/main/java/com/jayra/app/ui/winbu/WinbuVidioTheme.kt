package com.jayra.app.ui.winbu

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.jayra.app.data.NetworkClient
import com.jayra.app.data.WinbuItem
import com.jayra.app.ui.theme.SFProFontFamily
import com.jayra.app.ui.theme.Typography

object WinbuColors {
    var isDarkTheme by mutableStateOf(true)
    val Background: Color get() = if (isDarkTheme) Color(0xFF0A0B0F) else Color(0xFFF5F5F7)
    val BackgroundDeep: Color get() = if (isDarkTheme) Color(0xFF0A0B0F) else Color(0xFFF2F2F7)
    val Surface: Color get() = if (isDarkTheme) Color(0xFF14161D) else Color(0xFFFFFFFF)
    val SurfaceElevated: Color get() = if (isDarkTheme) Color(0xFF1E212B) else Color(0xFFE5E5EA)
    val SurfaceGlass: Color get() = if (isDarkTheme) Color(0xEB101013) else Color(0xF2FFFFFF)
    val SurfaceChip: Color get() = if (isDarkTheme) Color(0xFF2C2C32) else Color(0xFFE5E5EA)
    val VidioRed = Color(0xFFED2024)
    val VidioRedDark = Color(0xFFC41418)
    val VidioGold = Color(0xFFFFB800)
    val VidioCyan = Color(0xFF00B4FF)
    val VidioGreen = Color(0xFF30D158)
    val TextPrimary: Color get() = if (isDarkTheme) Color(0xFFFFFFFF) else Color(0xFF111113)
    val TextSecondary: Color get() = if (isDarkTheme) Color(0xFFAEAEB2) else Color(0xFF5C5C62)
    val TextMuted: Color get() = if (isDarkTheme) Color(0xFF6E6E73) else Color(0xFF8E8E93)
    val GlassBorderBright: Color get() = if (isDarkTheme) Color(0x38FFFFFF) else Color(0x24000000)
    val GlassBorderDim: Color get() = if (isDarkTheme) Color(0x16FFFFFF) else Color(0x14000000)
    val Hairline: Color get() = if (isDarkTheme) Color(0x22FFFFFF) else Color(0x18000000)
}

enum class WinbuTab(
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector
) {
    HOME("Beranda", Icons.Outlined.Home, Icons.Rounded.Home),
    EXPLORE("Jelajah", Icons.Outlined.Explore, Icons.Rounded.Explore),
    SCHEDULE("Jadwal", Icons.Outlined.DateRange, Icons.Rounded.DateRange),
    MY_LIST("Daftarku", Icons.Outlined.BookmarkBorder, Icons.Rounded.Bookmark)
}

sealed interface WinbuRoute {
    data object MainTabs : WinbuRoute
    data class Catalog(
        val title: String,
        val sourceKey: String,
        val genreSlug: String? = null
    ) : WinbuRoute

    data class Detail(
        val id: String,
        val kindHint: String = "anime"
    ) : WinbuRoute

    data class Player(
        val episodeId: String,
        val titleHint: String = "",
        val parentId: String = "",
        val parentKind: String = "anime",
        val isDirectFilm: Boolean = false
    ) : WinbuRoute
}

@Composable
fun WinbuVidioTheme(content: @Composable () -> Unit) {
    val scheme = if (WinbuColors.isDarkTheme) {
        darkColorScheme(
            primary = WinbuColors.VidioRed, onPrimary = Color.White,
            secondary = WinbuColors.VidioCyan, onSecondary = Color.White,
            background = WinbuColors.Background, onBackground = WinbuColors.TextPrimary,
            surface = WinbuColors.Surface, onSurface = WinbuColors.TextPrimary,
            surfaceVariant = WinbuColors.SurfaceElevated, onSurfaceVariant = WinbuColors.TextSecondary,
            outline = WinbuColors.Hairline
        )
    } else {
        lightColorScheme(
            primary = WinbuColors.VidioRed, onPrimary = Color.White,
            secondary = WinbuColors.VidioCyan, onSecondary = WinbuColors.TextPrimary,
            background = WinbuColors.Background, onBackground = WinbuColors.TextPrimary,
            surface = WinbuColors.Surface, onSurface = WinbuColors.TextPrimary,
            surfaceVariant = WinbuColors.SurfaceElevated, onSurfaceVariant = WinbuColors.TextSecondary,
            outline = WinbuColors.Hairline
        )
    }
    MaterialTheme(
        colorScheme = scheme,
        typography = Typography,
        content = content
    )
}

/**
 * Spring physics touch feedback modeled after iOS UIKit fluid interactions.
 * Runs purely on GPU layer (graphicsLayer) to keep 60fps on 3-4GB RAM devices.
 */
fun Modifier.winbuSpringClickable(
    enabled: Boolean = true,
    pressedScale: Float = 0.955f,
    withHaptic: Boolean = true,
    onClick: () -> Unit
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = 0.66f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "winbu_press_scale"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled
        ) {
            if (withHaptic) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            onClick()
        }
}

/**
 * Lightweight iOS frosted glass surface without expensive RenderEffect blur.
 */
fun Modifier.winbuGlassSurface(
    cornerRadius: Dp = 18.dp,
    fillColor: Color = WinbuColors.SurfaceGlass,
    borderTopColor: Color = WinbuColors.GlassBorderBright,
    borderBottomColor: Color = WinbuColors.GlassBorderDim
): Modifier {
    val shape = RoundedCornerShape(cornerRadius)
    return this
        .clip(shape)
        .background(fillColor, shape)
        .border(
            width = 0.8.dp,
            brush = Brush.verticalGradient(listOf(borderTopColor, borderBottomColor)),
            shape = shape
        )
}

@Composable
fun WinbuPosterImage(
    url: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    crossfadeDurationMs: Int = 220,
    isHero: Boolean = false
) {
    val context = LocalContext.current
    val loader = remember(context) { NetworkClient.imageLoader(context) }
    var isLoaded by remember(url) { mutableStateOf(false) }
    val imageAlpha by animateFloatAsState(
        targetValue = if (isLoaded) 1f else 0f,
        animationSpec = tween(durationMillis = crossfadeDurationMs, easing = FastOutSlowInEasing),
        label = "winbu_poster_crossfade"
    )
    val request = remember(url, context, crossfadeDurationMs) {
        ImageRequest.Builder(context)
            .data(url)
            .size(if (isHero) 960 else 420, if (isHero) 1100 else 620)
            .crossfade(crossfadeDurationMs)
            .build()
    }
    Box(
        modifier = modifier.background(
            Brush.verticalGradient(
                listOf(WinbuColors.SurfaceElevated, WinbuColors.Surface)
            )
        )
    ) {
        if (!url.isNullOrBlank()) {
            AsyncImage(
                model = request,
                imageLoader = loader,
                contentDescription = contentDescription,
                contentScale = contentScale,
                onSuccess = { isLoaded = true },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = imageAlpha }
            )
        }
    }
}

@Composable
fun WinbuSectionHeader(
    title: String,
    actionLabel: String? = "Semua",
    onActionClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .width(3.5.dp)
                    .height(18.dp)
                    .clip(CircleShape)
                    .background(WinbuColors.VidioRed)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = title,
                fontFamily = SFProFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = WinbuColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (actionLabel != null && onActionClick != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .winbuSpringClickable(pressedScale = 0.92f, onClick = onActionClick)
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            ) {
                Text(
                    text = actionLabel,
                    fontFamily = SFProFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = WinbuColors.VidioRed
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = WinbuColors.VidioRed,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
fun WinbuVidioPosterCard(
    item: WinbuItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    rankNumber: Int? = null,
    cardWidth: Dp = 122.dp
) {
    Column(
        modifier = modifier
            .width(cardWidth)
            .winbuSpringClickable(pressedScale = 0.95f, onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.68f)
                .clip(RoundedCornerShape(16.dp))
                .border(
                    0.6.dp,
                    Brush.verticalGradient(listOf(Color(0x30FFFFFF), Color(0x0AFFFFFF))),
                    RoundedCornerShape(16.dp)
                )
        ) {
            WinbuPosterImage(
                url = item.bestImage,
                contentDescription = item.displayTitle,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.45f to Color.Transparent,
                            1f to Color(0xCC060910)
                        )
                    )
            )
            item.badgeLabel?.let { badge ->
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(
                            if (badge.equals("FILM", true) || badge.equals("MOVIE", true))
                                WinbuColors.VidioRed
                            else Color(0xCC0A0E17)
                        )
                        .border(0.5.dp, WinbuColors.GlassBorderBright, CircleShape)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = badge,
                        fontFamily = SFProFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.sp,
                        color = Color.White,
                        maxLines = 1
                    )
                }
            }
            item.cleanRating?.let { rating ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(Color(0xC20A0E17))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = null,
                        tint = WinbuColors.VidioGold,
                        modifier = Modifier.size(10.dp)
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                    Text(
                        text = rating,
                        fontFamily = SFProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        color = Color.White
                    )
                }
            }
            if (rankNumber != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 8.dp, bottom = 6.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(WinbuColors.VidioRed, WinbuColors.VidioRedDark)
                            )
                        )
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "#$rankNumber",
                        fontFamily = SFProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = Color.White
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = item.displayTitle,
            fontFamily = SFProFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 13.sp,
            lineHeight = 16.sp,
            color = WinbuColors.TextPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        item.time?.takeIf { it.isNotBlank() }?.let { timeText ->
            Text(
                text = timeText,
                fontFamily = SFProFontFamily,
                fontSize = 11.sp,
                color = WinbuColors.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun WinbuFloatingGlassNavBar(
    selectedTab: WinbuTab,
    onSelectTab: (WinbuTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .winbuGlassSurface(
                    cornerRadius = 32.dp,
                    fillColor = WinbuColors.SurfaceGlass,
                    borderTopColor = WinbuColors.GlassBorderBright,
                    borderBottomColor = WinbuColors.GlassBorderDim
                )
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            WinbuTab.entries.forEach { tab ->
                val isSelected = tab == selectedTab
                val tint by animateColorAsState(
                    targetValue = if (isSelected) WinbuColors.VidioRed else WinbuColors.TextSecondary,
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    label = "tab_tint"
                )
                val bgAlpha by animateFloatAsState(
                    targetValue = if (isSelected) 0.16f else 0f,
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    label = "tab_pill"
                )
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(WinbuColors.VidioRed.copy(alpha = bgAlpha))
                        .winbuSpringClickable(pressedScale = 0.90f) { onSelectTab(tab) }
                ) {
                    val iconScale by animateFloatAsState(
                        targetValue = if (isSelected) 1.08f else 0.96f,
                        animationSpec = spring(dampingRatio = 0.62f, stiffness = 420f),
                        label = "tab_icon_scale"
                    )
                    Icon(
                        imageVector = if (isSelected) tab.selectedIcon else tab.icon,
                        contentDescription = tab.label,
                        tint = tint,
                        modifier = Modifier.size(22.dp).graphicsLayer {
                            scaleX = iconScale
                            scaleY = iconScale
                        }
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = tab.label,
                        fontFamily = SFProFontFamily,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        fontSize = 11.sp,
                        color = tint,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun WinbuVidioShimmerBox(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "winbu_shimmer")
    val shift by transition.animateFloat(
        initialValue = -300f,
        targetValue = 900f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmer_x"
    )
    Box(
        modifier = modifier.background(
            Brush.linearGradient(
                colors = listOf(
                    WinbuColors.Surface,
                    WinbuColors.SurfaceElevated,
                    WinbuColors.Surface
                ),
                start = Offset(shift, 0f),
                end = Offset(shift + 320f, 320f)
            )
        )
    )
}

@Composable
fun WinbuLandscapeEpisodeCard(
    item: WinbuItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    cardWidth: Dp = 204.dp
) {
    Column(
        modifier = modifier
            .width(cardWidth)
            .winbuSpringClickable(pressedScale = 0.96f, onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(16.dp))
                .border(
                    0.6.dp,
                    Brush.verticalGradient(listOf(Color(0x30FFFFFF), Color(0x0AFFFFFF))),
                    RoundedCornerShape(16.dp)
                )
        ) {
            WinbuPosterImage(
                url = item.bestImage,
                contentDescription = item.displayTitle,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.45f to Color.Transparent,
                            1f to Color(0xD9060910)
                        )
                    )
            )
            item.badgeLabel?.let { badge ->
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .clip(CircleShape)
                        .background(WinbuColors.VidioRed)
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = badge,
                        fontFamily = SFProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        color = Color.White,
                        maxLines = 1
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = item.displayTitle,
            fontFamily = SFProFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            lineHeight = 16.sp,
            color = WinbuColors.TextPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        item.time?.takeIf { it.isNotBlank() }?.let { timeText ->
            Text(
                text = timeText,
                fontFamily = SFProFontFamily,
                fontSize = 11.sp,
                color = WinbuColors.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

package com.jayra.app.ui.hub

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.text.TextStyle
import com.jayra.app.ui.ios.IosSfPro
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun HubHomeScreen(
    onOpenCategory: (String) -> Unit,
    viewModel: HubHomeViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val scrollState = rememberScrollState()
    val iosFling = rememberIosSpringFlingBehavior()
    val overscrollY = remember { Animatable(0f) }
    val overscrollScope = rememberCoroutineScope()
    var overscrollJob by remember { mutableStateOf<Job?>(null) }

    val iosOverscrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (abs(available.y) > 1.5f) {
                    val pull = (available.y * 0.22f).coerceIn(-36f, 36f)
                    overscrollJob?.cancel()
                    overscrollJob = overscrollScope.launch {
                        overscrollY.snapTo((overscrollY.value + pull).coerceIn(-44f, 44f))
                        overscrollY.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(
                                dampingRatio = 0.62f,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        )
                    }
                }
                return Offset.Zero
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Material 1: Liquid Water Caustic Backdrop
        WaterSurfaceBackground(modifier = Modifier.fillMaxSize())

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .nestedScroll(iosOverscrollConnection)
                .verticalScroll(state = scrollState, flingBehavior = iosFling)
                .graphicsLayer { translationY = overscrollY.value }
                .padding(horizontal = 22.dp)
        ) {
            Spacer(modifier = Modifier.height(18.dp))
            BasicText(
                text = "Hub",
                style = TextStyle(
                    fontFamily = IosSfPro,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.4).sp,
                    color = Color(0xFF2B2729)
                )
            )
            Spacer(modifier = Modifier.height(22.dp))

            if (uiState.isLoading) {
                HubSkeletonList()
            } else {
                uiState.categories.forEachIndexed { index, category ->
                    StaggeredHubCard(index = index) {
                        // Material 2: Thick Refractive Water-Glass Card
                        WaterGlassCard(onClick = { onOpenCategory(category.id) }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                // Material 3: Glossy Illustrated Acrylic Tile
                                CategoryThumb(category = category)
                                Spacer(modifier = Modifier.width(18.dp))
                                Column(verticalArrangement = Arrangement.Center) {
                                    BasicText(
                                        text = category.title,
                                        style = TextStyle(
                                            fontFamily = IosSfPro,
                                            fontSize = 22.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            letterSpacing = (-0.2).sp,
                                            color = Color(0xFF252224)
                                        )
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    BasicText(
                                        text = category.countLabel,
                                        style = TextStyle(
                                            fontFamily = IosSfPro,
                                            fontSize = 14.5.sp,
                                            fontWeight = FontWeight.Normal,
                                            color = Color(0xFF6E676B)
                                        )
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(18.dp))
                }
                Spacer(modifier = Modifier.height(104.dp))
            }
        }
    }
}

/**
 * MATERIAL 3: Glossy Illustrated Acrylic Tile
 * Badge thumbnail berlapis kilau resin/kaca basah dengan ilustrasi vektor per kategori.
 */
@Composable
private fun CategoryThumb(category: HubCategory) {
    val tileShape = RoundedCornerShape(18.dp)
    Box(
        modifier = Modifier
            .size(76.dp)
            .shadow(
                elevation = 5.dp,
                shape = tileShape,
                ambientColor = Color(0x285B424D),
                spotColor = Color(0x334D3640)
            )
            .clip(tileShape)
            .background(
                Brush.linearGradient(
                    colors = listOf(Color(category.startColor), Color(category.endColor)),
                    start = Offset.Zero,
                    end = Offset(180f, 180f)
                )
            )
            .border(1.1.dp, Color.White.copy(alpha = 0.88f), tileShape),
        contentAlignment = Alignment.Center
    ) {
        if (category.thumbRes != 0) {
            Image(
                painter = painterResource(id = category.thumbRes),
                contentDescription = category.title,
                modifier = Modifier.matchParentSize(),
                contentScale = ContentScale.Crop
            )
        } else {
            Canvas(modifier = Modifier.matchParentSize()) {
                when (category.style) {
                    HubCategoryStyle.ANIME -> drawAnimeIllustration()
                    HubCategoryStyle.KOMIK -> drawKomikIllustration()
                    HubCategoryStyle.DONGHUA -> drawDonghuaIllustration()
                    HubCategoryStyle.DONGHUB -> drawDonghubIllustration()
                    HubCategoryStyle.WINBU -> drawWinbuIllustration()
                    HubCategoryStyle.REACTION -> drawReactionIllustration()
                }
            }

            if (category.style == HubCategoryStyle.DONGHUB) {
                BasicText(
                    text = "Hub",
                    style = TextStyle(
                        fontFamily = IosSfPro,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.3).sp,
                        color = Color(0xFF9F6478)
                    ),
                    modifier = Modifier.offset(y = 2.dp)
                )
            }
        }

        // Lapisan kilau kaca basah di atas thumbnail (Material 3 top gloss)
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color.White.copy(alpha = 0.42f),
                            0.42f to Color.White.copy(alpha = 0.06f),
                            1.0f to Color(0xFF3E2C34).copy(alpha = 0.06f)
                        )
                    )
                )
        )
    }
}

private fun DrawScope.drawAnimeIllustration() {
    val w = size.width
    val h = size.height
    // Langit sakura pastel
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color(0xFFA9D6F5), Color(0xFFF6C2D4), Color(0xFFFDE6EE))
        )
    )
    // Cahaya bokeh lembut
    drawCircle(Color.White.copy(alpha = 0.45f), radius = w * 0.24f, center = Offset(w * 0.72f, h * 0.28f))
    drawCircle(Color(0xFFFFE5EE).copy(alpha = 0.55f), radius = w * 0.30f, center = Offset(w * 0.28f, h * 0.76f))

    // Ranting sakura
    val branch = Path().apply {
        moveTo(0f, h * 0.32f)
        quadraticTo(w * 0.42f, h * 0.26f, w * 0.78f, h * 0.46f)
    }
    drawPath(branch, color = Color(0xFF7D5A68).copy(alpha = 0.65f), style = Stroke(width = 3.2f, cap = StrokeCap.Round))

    // Bunga sakura 5 kelopak
    drawSakuraFlower(center = Offset(w * 0.32f, h * 0.30f), radius = w * 0.13f, color = Color(0xFFFF8FB1))
    drawSakuraFlower(center = Offset(w * 0.66f, h * 0.44f), radius = w * 0.14f, color = Color(0xFFFFA5C0))
    drawSakuraFlower(center = Offset(w * 0.48f, h * 0.66f), radius = w * 0.11f, color = Color(0xFFFF7AA2))
    // Kelopak melayang
    drawCircle(Color.White.copy(alpha = 0.85f), radius = 3.2f, center = Offset(w * 0.22f, h * 0.62f))
    drawCircle(Color(0xFFFF94B4), radius = 3.6f, center = Offset(w * 0.80f, h * 0.72f))
}

private fun DrawScope.drawSakuraFlower(center: Offset, radius: Float, color: Color) {
    for (i in 0 until 5) {
        val angle = Math.toRadians((i * 72.0) - 90.0)
        val px = center.x + (cos(angle) * radius * 0.58f).toFloat()
        val py = center.y + (sin(angle) * radius * 0.58f).toFloat()
        drawCircle(color = color, radius = radius * 0.46f, center = Offset(px, py))
    }
    drawCircle(color = Color(0xFFFFF3F7), radius = radius * 0.24f, center = center)
}

private fun DrawScope.drawKomikIllustration() {
    val w = size.width
    val h = size.height
    drawRect(
        brush = Brush.linearGradient(
            colors = listOf(Color(0xFFF7EBEF), Color(0xFFE7D7DE))
        )
    )
    val pad = w * 0.11f
    val gap = w * 0.06f
    val cellW = (w - pad * 2 - gap) / 2f
    val cellH = (h - pad * 2 - gap) / 2f
    val stroke = Stroke(width = 2.2f)
    val ink = Color(0xFF6B535D).copy(alpha = 0.65f)

    // 4 Panel komik klasik
    val rects = listOf(
        Offset(pad, pad) to Size(cellW, cellH * 1.12f),
        Offset(pad + cellW + gap, pad) to Size(cellW, cellH * 0.88f),
        Offset(pad, pad + cellH * 1.12f + gap) to Size(cellW, cellH * 0.88f),
        Offset(pad + cellW + gap, pad + cellH * 0.88f + gap) to Size(cellW, cellH * 1.12f)
    )
    rects.forEachIndexed { idx, (tl, sz) ->
        drawRoundRect(
            color = if (idx % 2 == 0) Color.White.copy(alpha = 0.82f) else Color(0xFFF3DFE6),
            topLeft = tl,
            size = sz,
            cornerRadius = CornerRadius(6f, 6f)
        )
        drawRoundRect(
            color = ink,
            topLeft = tl,
            size = sz,
            cornerRadius = CornerRadius(6f, 6f),
            style = stroke
        )
    }
    // Aksen garis aksi & balon dialog
    drawLine(ink, Offset(pad + 6f, pad + 10f), Offset(pad + cellW - 6f, pad + cellH * 0.85f), strokeWidth = 1.8f)
    drawCircle(Color.White, radius = cellW * 0.30f, center = Offset(pad + cellW + gap + cellW * 0.5f, pad + cellH * 0.44f))
    drawCircle(ink, radius = cellW * 0.30f, center = Offset(pad + cellW + gap + cellW * 0.5f, pad + cellH * 0.44f), style = stroke)
}

private fun DrawScope.drawDonghuaIllustration() {
    val w = size.width
    val h = size.height
    // Langit senja giok & kabut keemasan
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color(0xFF9DBBD4), Color(0xFFD5E1EA), Color(0xFFF1ECE4))
        )
    )
    // Bulan purnama xianxia
    drawCircle(
        color = Color(0xFFFFFBF2).copy(alpha = 0.90f),
        radius = w * 0.16f,
        center = Offset(w * 0.70f, h * 0.28f)
    )
    // Gunung jauh
    val backMountain = Path().apply {
        moveTo(0f, h)
        lineTo(0f, h * 0.58f)
        lineTo(w * 0.34f, h * 0.34f)
        lineTo(w * 0.66f, h * 0.56f)
        lineTo(w, h * 0.38f)
        lineTo(w, h)
        close()
    }
    drawPath(backMountain, color = Color(0xFF6B859C).copy(alpha = 0.55f))

    // Gunung depan
    val frontMountain = Path().apply {
        moveTo(0f, h)
        lineTo(0f, h * 0.72f)
        lineTo(w * 0.26f, h * 0.52f)
        lineTo(w * 0.58f, h * 0.74f)
        lineTo(w * 0.84f, h * 0.48f)
        lineTo(w, h * 0.66f)
        lineTo(w, h)
        close()
    }
    drawPath(frontMountain, color = Color(0xFF3E5366).copy(alpha = 0.78f))

    // Kabut awan melintang
    drawRoundRect(
        color = Color.White.copy(alpha = 0.55f),
        topLeft = Offset(w * 0.08f, h * 0.62f),
        size = Size(w * 0.62f, h * 0.10f),
        cornerRadius = CornerRadius(20f, 20f)
    )
}

private fun DrawScope.drawDonghubIllustration() {
    val w = size.width
    val h = size.height
    val c = Offset(w * 0.5f, h * 0.47f)
    val r = w * 0.31f
    val globeColor = Color(0xFFB8798E).copy(alpha = 0.52f)
    val stroke = Stroke(width = 2.4f)

    // Lingkaran globe wireframe
    drawCircle(color = globeColor, radius = r, center = c, style = stroke)
    // Garis bujur elips
    drawOval(
        color = globeColor,
        topLeft = Offset(c.x - r * 0.52f, c.y - r),
        size = Size(r * 1.04f, r * 2f),
        style = stroke
    )
    // Garis lintang atas & bawah
    drawLine(globeColor, Offset(c.x - r * 0.86f, c.y - r * 0.44f), Offset(c.x + r * 0.86f, c.y - r * 0.44f), strokeWidth = 2.2f)
    drawLine(globeColor, Offset(c.x - r * 0.86f, c.y + r * 0.44f), Offset(c.x + r * 0.86f, c.y + r * 0.44f), strokeWidth = 2.2f)

    // Pita kaca di tengah tempat teks "Hub" berada
    drawRoundRect(
        color = Color(0xFFF9EEF1).copy(alpha = 0.88f),
        topLeft = Offset(w * 0.16f, h * 0.37f),
        size = Size(w * 0.68f, h * 0.24f),
        cornerRadius = CornerRadius(10f, 10f)
    )
}

private fun DrawScope.drawWinbuIllustration() {
    val w = size.width
    val h = size.height
    drawRect(
        brush = Brush.linearGradient(
            colors = listOf(Color(0xFF0E1525), Color(0xFF1E223A), Color(0xFF47122B)),
            start = Offset.Zero,
            end = Offset(w, h)
        )
    )
    drawCircle(
        color = Color(0xFFFD1C45).copy(alpha = 0.28f),
        radius = w * 0.36f,
        center = Offset(w * 0.72f, h * 0.26f)
    )
    drawCircle(
        color = Color(0xFF00B4FF).copy(alpha = 0.16f),
        radius = w * 0.28f,
        center = Offset(w * 0.22f, h * 0.80f)
    )
    val c = Offset(w * 0.5f, h * 0.5f)
    val badgeR = w * 0.25f
    drawCircle(
        brush = Brush.linearGradient(
            colors = listOf(Color(0xFFFD1C45), Color(0xFFC80E32))
        ),
        radius = badgeR,
        center = c
    )
    val play = Path().apply {
        moveTo(c.x - badgeR * 0.28f, c.y - badgeR * 0.38f)
        lineTo(c.x + badgeR * 0.44f, c.y)
        lineTo(c.x - badgeR * 0.28f, c.y + badgeR * 0.38f)
        close()
    }
    drawPath(play, color = Color.White)
}

private fun DrawScope.drawReactionIllustration() {
    val w = size.width
    val h = size.height
    // Latar hijau lembut khas WhatsApp dengan gelembung chat putih
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color(0xFFD8F3DC), Color(0xFFFFFFFF), Color(0xFFB7E4C7))
        )
    )
    val bubbleColor = Color(0xFF25D366)
    drawRoundRect(
        color = bubbleColor,
        topLeft = Offset(w * 0.16f, h * 0.22f),
        size = Size(w * 0.68f, h * 0.52f),
        cornerRadius = CornerRadius(18f, 18f)
    )
    // Ekor gelembung
    val tail = Path().apply {
        moveTo(w * 0.24f, h * 0.72f)
        lineTo(w * 0.18f, h * 0.90f)
        lineTo(w * 0.42f, h * 0.73f)
        close()
    }
    drawPath(tail, color = bubbleColor)
    // Hati reaction di dalam gelembung
    val heart = Color(0xFFFF3B5C)
    val cx = w * 0.5f
    val cy = h * 0.46f
    val r = w * 0.13f
    drawCircle(heart, radius = r * 0.62f, center = Offset(cx - r * 0.55f, cy - r * 0.35f))
    drawCircle(heart, radius = r * 0.62f, center = Offset(cx + r * 0.55f, cy - r * 0.35f))
    val heartPath = Path().apply {
        moveTo(cx - r * 1.12f, cy - r * 0.1f)
        quadraticBezierTo(cx, cy + r * 1.25f, cx + r * 1.12f, cy - r * 0.1f)
        close()
    }
    drawPath(heartPath, color = heart)
}

@Composable
private fun StaggeredHubCard(
    index: Int,
    content: @Composable () -> Unit
) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(index * 55L)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = 0.82f,
                stiffness = Spring.StiffnessMediumLow
            )
        )
    }
    Box(
        modifier = Modifier.graphicsLayer {
            val p = progress.value
            alpha = p.coerceIn(0f, 1f)
            translationY = (1f - p) * 28.dp.toPx()
            val scale = 0.96f + (0.04f * p)
            scaleX = scale
            scaleY = scale
        }
    ) {
        content()
    }
}


@Composable
private fun rememberIosSpringFlingBehavior(): FlingBehavior {
    val decaySpec = rememberSplineBasedDecay<Float>()
    return remember(decaySpec) {
        object : FlingBehavior {
            override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
                if (abs(initialVelocity) < 1f) return initialVelocity
                var velocityLeft = initialVelocity * 0.82f
                var lastValue = 0f
                AnimationState(
                    initialValue = 0f,
                    initialVelocity = velocityLeft
                ).animateDecay(decaySpec) {
                    val delta = value - lastValue
                    val consumed = scrollBy(delta)
                    lastValue = value
                    velocityLeft = this.velocity
                    if (abs(delta - consumed) > 0.5f) {
                        cancelAnimation()
                    }
                }
                return velocityLeft
            }
        }
    }
}

@Composable
private fun HubSkeletonList() {
    val infiniteTransition = rememberInfiniteTransition(label = "hub_shimmer")
    val shimmerX by infiniteTransition.animateFloat(
        initialValue = -300f,
        targetValue = 900f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1250, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "hub_shimmer_x"
    )
    val shimmerBrush = Brush.linearGradient(
        colors = listOf(
            Color.White.copy(alpha = 0.34f),
            Color.White.copy(alpha = 0.72f),
            Color.White.copy(alpha = 0.34f)
        ),
        start = Offset(shimmerX, 0f),
        end = Offset(shimmerX + 260f, 160f)
    )

    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        repeat(4) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color.White.copy(alpha = 0.42f))
                    .border(0.8.dp, Color.White.copy(alpha = 0.65f), RoundedCornerShape(24.dp))
                    .padding(16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(shimmerBrush)
                )
                Spacer(modifier = Modifier.width(18.dp))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.55f)
                            .height(20.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(shimmerBrush)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.36f)
                            .height(14.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(shimmerBrush)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(104.dp))
    }
}

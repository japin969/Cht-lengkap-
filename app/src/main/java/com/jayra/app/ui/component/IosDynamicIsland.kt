package com.jayra.app.ui.component

import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jayra.app.ui.theme.SFProFontFamily

object JayraPlaybackBridge {
    var currentTitle: String = ""
    var currentArtist: String = ""
    var lyricPrev: String = ""
    var lyricCurrent: String = ""
    var lyricNext: String = ""
    var isPlaying by mutableStateOf(false)
    var positionMs by mutableStateOf(0L)
    var durationMs by mutableStateOf(0L)
    var onTogglePlayPause: (() -> Unit)? = null

    fun formatMs(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return if (h > 0) String.format("%d:%02d:%02d", h, m, s)
        else String.format("%02d:%02d", m, s)
    }
}

@Composable
fun IosDynamicIslandDetail(
    providerName: String,
    title: String,
    hasWatchedOrRead: Boolean,
    isComic: Boolean = false,
    totalCountText: String,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
        label = "island_det_scale"
    )
    val historyLabel = if (isComic) {
        if (hasWatchedOrRead) "Sudah Pernah Dibaca" else "Belum Pernah Dibaca"
    } else {
        if (hasWatchedOrRead) "Sudah Pernah Ditonton" else "Belum Pernah Ditonton"
    }

    Box(
        modifier = modifier
            .statusBarsPadding()
            .padding(top = 4.dp)
            .graphicsLayer { scaleX = pressScale; scaleY = pressScale }
            .widthIn(min = if (expanded) 300.dp else 150.dp, max = if (expanded) 346.dp else 220.dp)
            .clip(RoundedCornerShape(if (expanded) 28.dp else 50.dp))
            .background(Color.Black)
            .border(0.6.dp, Color.White.copy(alpha = if (expanded) 0.14f else 0.09f), RoundedCornerShape(if (expanded) 28.dp else 50.dp))
            .animateContentSize(animationSpec = spring(dampingRatio = 0.76f, stiffness = 380f))
            .clickable(interactionSource = interactionSource, indication = null) { expanded = !expanded }
            .padding(horizontal = if (expanded) 16.dp else 12.dp, vertical = if (expanded) 13.dp else 7.dp)
    ) {
        if (!expanded) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Box(
                        modifier = Modifier.size(8.dp).clip(CircleShape).background(if (hasWatchedOrRead) Color(0xFF30D158) else accentColor)
                    )
                    Text(providerName, color = Color.White, fontFamily = SFProFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 11.5.sp, maxLines = 1)
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = totalCountText.ifBlank { "Detail" },
                    color = Color.White.copy(alpha = 0.7f),
                    fontFamily = SFProFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 10.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.size(30.dp).clip(RoundedCornerShape(9.dp)).background(accentColor.copy(alpha = 0.22f))
                        ) {
                            Icon(
                                imageVector = if (hasWatchedOrRead) Icons.Rounded.CheckCircle else Icons.Rounded.Bookmark,
                                contentDescription = null,
                                tint = if (hasWatchedOrRead) Color(0xFF30D158) else accentColor,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                        Column {
                            Text(title.ifBlank { providerName }, color = Color.White, fontFamily = SFProFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(historyLabel, color = if (hasWatchedOrRead) Color(0xFF30D158) else Color.White.copy(alpha = 0.68f), fontFamily = SFProFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
                        }
                    }
                    Box(
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.1f)).padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(providerName, color = Color.White.copy(alpha = 0.85f), fontFamily = SFProFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 10.sp)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.08f)).padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(if (isComic) "Total Chapter" else "Total Durasi / Episode", color = Color.White.copy(alpha = 0.65f), fontFamily = SFProFontFamily, fontSize = 11.sp)
                    Text(totalCountText, color = Color.White, fontFamily = SFProFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
fun IosDynamicIslandPlayer(
    providerName: String,
    episodeLabel: String,
    accentColor: Color,
    hasPrev: Boolean,
    hasNext: Boolean,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
        label = "island_play_scale"
    )
    val playing = JayraPlaybackBridge.isPlaying
    val posText = JayraPlaybackBridge.formatMs(JayraPlaybackBridge.positionMs)
    val durText = if (JayraPlaybackBridge.durationMs > 0L) JayraPlaybackBridge.formatMs(JayraPlaybackBridge.durationMs) else "--:--"

    Box(
        modifier = modifier
            .statusBarsPadding()
            .padding(top = 4.dp)
            .graphicsLayer { scaleX = pressScale; scaleY = pressScale }
            .widthIn(min = if (expanded) 310.dp else 164.dp, max = if (expanded) 348.dp else 236.dp)
            .clip(RoundedCornerShape(if (expanded) 28.dp else 50.dp))
            .background(Color.Black)
            .border(0.6.dp, Color.White.copy(alpha = if (expanded) 0.14f else 0.09f), RoundedCornerShape(if (expanded) 28.dp else 50.dp))
            .animateContentSize(animationSpec = spring(dampingRatio = 0.76f, stiffness = 380f))
            .clickable(interactionSource = interactionSource, indication = null) { expanded = !expanded }
            .padding(horizontal = if (expanded) 16.dp else 12.dp, vertical = if (expanded) 13.dp else 7.dp)
    ) {
        if (!expanded) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = if (playing) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = episodeLabel.ifBlank { providerName },
                        color = Color.White,
                        fontFamily = SFProFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(8.dp))
                if (playing) {
                    IphoneWaveformBars(color = accentColor)
                } else {
                    Text(posText, color = Color.White.copy(alpha = 0.7f), fontFamily = SFProFontFamily, fontSize = 10.5.sp)
                }
            }
        } else {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(episodeLabel.ifBlank { providerName }, color = Color.White, fontFamily = SFProFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            text = "${if (playing) "Playing" else "Paused"} • $posText / $durText",
                            color = if (playing) accentColor else Color.White.copy(alpha = 0.68f),
                            fontFamily = SFProFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp
                        )
                    }
                    if (playing) IphoneWaveformBars(color = accentColor)
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = if (hasPrev) 0.12f else 0.04f))
                            .clickable(enabled = hasPrev) { onPrev() }
                            .padding(vertical = 8.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, null, tint = Color.White.copy(alpha = if (hasPrev) 1f else 0.3f), modifier = Modifier.size(16.dp))
                        Text("Prev", color = Color.White.copy(alpha = if (hasPrev) 1f else 0.3f), fontFamily = SFProFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .weight(1.2f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(accentColor)
                            .clickable { JayraPlaybackBridge.onTogglePlayPause?.invoke() }
                            .padding(vertical = 8.dp)
                    ) {
                        Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (playing) "Pause" else "Play", color = Color.White, fontFamily = SFProFontFamily, fontWeight = FontWeight.Bold, fontSize = 11.5.sp)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = if (hasNext) 0.12f else 0.04f))
                            .clickable(enabled = hasNext) { onNext() }
                            .padding(vertical = 8.dp)
                    ) {
                        Text("Next", color = Color.White.copy(alpha = if (hasNext) 1f else 0.3f), fontFamily = SFProFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Color.White.copy(alpha = if (hasNext) 1f else 0.3f), modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun IphoneWaveformBars(color: Color) {
    val transition = rememberInfiniteTransition(label = "island_wave")
    val b1 by transition.animateFloat(0.35f, 1.0f, infiniteRepeatable(tween(420, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "b1")
    val b2 by transition.animateFloat(0.9f, 0.3f, infiniteRepeatable(tween(340, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "b2")
    val b3 by transition.animateFloat(0.45f, 0.95f, infiniteRepeatable(tween(480, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "b3")
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        listOf(b1, b2, b3).forEach { scale ->
            Box(
                modifier = Modifier
                    .width(2.5.dp)
                    .height(12.dp)
                    .graphicsLayer { scaleY = scale }
                    .clip(RoundedCornerShape(2.dp))
                    .background(color)
            )
        }
    }
}

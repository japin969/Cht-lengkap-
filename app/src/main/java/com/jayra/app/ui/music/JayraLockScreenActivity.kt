package com.jayra.app.ui.music

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jayra.app.ui.component.JayraPlaybackBridge
import com.jayra.app.ui.theme.AuralysAccent
import com.jayra.app.ui.theme.AuralysOutline
import com.jayra.app.ui.theme.AuralysPill
import com.jayra.app.ui.theme.AuralysSurface
import com.jayra.app.ui.theme.AuralysTextPrimary
import com.jayra.app.ui.theme.AuralysTextSecondary
import com.jayra.app.ui.theme.SFProFontFamily
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class JayraLockScreenActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(
            WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        )

        setContent {
            JayraLockScreenUi(onDismiss = { finish() })
        }
    }
}

@Composable
private fun JayraLockScreenUi(onDismiss: () -> Unit) {
    var title by remember { mutableStateOf(JayraPlaybackBridge.currentTitle) }
    var artist by remember { mutableStateOf(JayraPlaybackBridge.currentArtist) }
    var lyricPrev by remember { mutableStateOf(JayraPlaybackBridge.lyricPrev) }
    var lyricCurrent by remember { mutableStateOf(JayraPlaybackBridge.lyricCurrent) }
    var lyricNext by remember { mutableStateOf(JayraPlaybackBridge.lyricNext) }
    var isPlaying by remember { mutableStateOf(JayraPlaybackBridge.isPlaying) }
    var now by remember { mutableStateOf(Date()) }

    LaunchedEffect(Unit) {
        while (true) {
            title = JayraPlaybackBridge.currentTitle
            artist = JayraPlaybackBridge.currentArtist
            lyricPrev = JayraPlaybackBridge.lyricPrev
            lyricCurrent = JayraPlaybackBridge.lyricCurrent
            lyricNext = JayraPlaybackBridge.lyricNext
            isPlaying = JayraPlaybackBridge.isPlaying
            now = Date()
            delay(500L)
        }
    }

    val timeStr = remember(now) { SimpleDateFormat("HH:mm", Locale.getDefault()).format(now) }
    val dateStr = remember(now) { SimpleDateFormat("EEEE, d MMMM", Locale("id", "ID")).format(now) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0x99000000),
                        Color(0x88000000),
                        Color(0xE6000000)
                    )
                )
            )
            .padding(horizontal = 24.dp, vertical = 48.dp)
    ) {
        // Jam & Tanggal iOS Style
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = dateStr,
                fontFamily = SFProFontFamily,
                color = AuralysTextPrimary.copy(alpha = 0.85f),
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = timeStr,
                fontFamily = SFProFontFamily,
                color = AuralysTextPrimary,
                fontSize = 72.sp,
                fontWeight = FontWeight.Thin
            )
        }

        // 3 Baris Synced Lyrics + Flat Dark Auralys Media Card (NO blur)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 22.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (lyricPrev.isNotBlank()) {
                    Text(
                        text = lyricPrev,
                        fontFamily = SFProFontFamily,
                        color = AuralysTextSecondary.copy(alpha = 0.6f),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = lyricCurrent.ifBlank { title.ifBlank { "Putar lagu di Auralys Music" } },
                    fontFamily = SFProFontFamily,
                    color = AuralysTextPrimary,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (lyricNext.isNotBlank()) {
                    Text(
                        text = lyricNext,
                        fontFamily = SFProFontFamily,
                        color = AuralysTextSecondary.copy(alpha = 0.6f),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Flat Dark Media Card (#1C1C1E, #38383A outline, no blur)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(AuralysSurface.copy(alpha = 0.94f))
                    .border(1.dp, AuralysOutline, RoundedCornerShape(24.dp))
                    .padding(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(AuralysPill),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(text = "♪", color = AuralysAccent, fontSize = 22.sp)
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title.ifBlank { "Auralys Music" },
                            fontFamily = SFProFontFamily,
                            color = AuralysTextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = artist.ifBlank { "YouTube Music" },
                            fontFamily = SFProFontFamily,
                            color = AuralysTextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = if (isPlaying) "ılıl" else "•••",
                        fontFamily = SFProFontFamily,
                        color = AuralysAccent,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "⏮",
                        color = AuralysTextPrimary,
                        fontSize = 22.sp,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { JayraPlaybackBridge.onPrev?.invoke() }
                            .padding(10.dp)
                    )
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(AuralysAccent)
                            .clickable { JayraPlaybackBridge.onTogglePlayPause?.invoke() },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (isPlaying) "❚❚" else "▶",
                            color = AuralysTextPrimary,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = "⏭",
                        color = AuralysTextPrimary,
                        fontSize = 22.sp,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { JayraPlaybackBridge.onNext?.invoke() }
                            .padding(10.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "Ketuk untuk tutup",
                fontFamily = SFProFontFamily,
                color = AuralysTextSecondary,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onDismiss() }
            )
        }
    }
}

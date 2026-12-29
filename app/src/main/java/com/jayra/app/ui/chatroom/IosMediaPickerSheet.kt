package com.jayra.app.ui.chatroom

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.jayra.app.ui.ios.IosActivityIndicator
import com.jayra.app.ui.ios.IosColors
import com.jayra.app.ui.ios.IosGlyph
import com.jayra.app.ui.ios.IosGlyphIcon
import com.jayra.app.ui.ios.IosHairline
import com.jayra.app.ui.ios.IosSfPro
import com.jayra.app.ui.ios.IosUiColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class LocalMediaItem(
    val uri: Uri,
    val isVideo: Boolean,
    val durationMs: Long = 0L,
    val dateAddedSec: Long = 0L
)

@Composable
private fun Modifier.pickerNoRippleClick(
    enabled: Boolean = true,
    pressedAlpha: Float = 0.55f,
    onClick: () -> Unit
): Modifier {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    return this
        .alpha(if (!enabled) 0.4f else if (pressed) pressedAlpha else 1f)
        .clickable(enabled = enabled, interactionSource = src, indication = null, onClick = onClick)
}

private suspend fun loadDeviceMedia(context: Context): List<LocalMediaItem> = withContext(Dispatchers.IO) {
    val result = mutableListOf<LocalMediaItem>()
    val cr = context.contentResolver

    runCatching {
        val imgProj = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DATE_ADDED)
        cr.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            imgProj,
            null,
            null,
            "${MediaStore.Images.Media.DATE_ADDED} DESC"
        )?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val dateCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
            var count = 0
            while (c.moveToNext() && count < 120) {
                val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, c.getLong(idCol))
                result.add(
                    LocalMediaItem(
                        uri = uri,
                        isVideo = false,
                        dateAddedSec = c.getLong(dateCol)
                    )
                )
                count++
            }
        }
    }

    runCatching {
        val vidProj = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.DATE_ADDED
        )
        cr.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            vidProj,
            null,
            null,
            "${MediaStore.Video.Media.DATE_ADDED} DESC"
        )?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
            val durCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
            val dateCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)
            var count = 0
            while (c.moveToNext() && count < 40) {
                val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, c.getLong(idCol))
                result.add(
                    LocalMediaItem(
                        uri = uri,
                        isVideo = true,
                        durationMs = c.getLong(durCol),
                        dateAddedSec = c.getLong(dateCol)
                    )
                )
                count++
            }
        }
    }

    result.sortedByDescending { it.dateAddedSec }
}

@Composable
fun IosMediaPickerSheet(
    onDismiss: () -> Unit,
    onMediaSelected: (Uri, Boolean) -> Unit
) {
    val isDark = IosColors.isDark
    val context = LocalContext.current
    val perms = remember {
        if (Build.VERSION.SDK_INT >= 33) {
            arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }
    var hasPermission by remember {
        mutableStateOf(perms.any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED })
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        hasPermission = res.values.any { it }
    }

    var isLoading by remember { mutableStateOf(false) }
    var items by remember { mutableStateOf<List<LocalMediaItem>>(emptyList()) }
    var selected by remember { mutableStateOf<LocalMediaItem?>(null) }
    var previewItem by remember { mutableStateOf<LocalMediaItem?>(null) }

    val sheetBg = if (isDark) Color(0xFF1C1C1E) else Color(0xFFFFFFFF)
    val handleColor = if (isDark) Color(0xFF48484A) else Color(0xFFC7C7CC)
    val labelPrimary = IosUiColors.label(isDark)
    val labelSecondary = IosUiColors.secondaryLabel(isDark)
    val blue = IosUiColors.blue(isDark)

    LaunchedEffect(hasPermission) {
        if (hasPermission) {
            isLoading = true
            items = loadDeviceMedia(context)
            isLoading = false
        } else {
            permLauncher.launch(perms)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            ),
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(if (previewItem != null) 0.88f else 0.72f)
                .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                .background(if (previewItem != null) Color.Black else sheetBg)
                .navigationBarsPadding()
                .clickable(
                    enabled = false,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {}
        ) {
            val activePreview = previewItem
            if (activePreview != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BasicText(
                        text = "Kembali",
                        style = TextStyle(fontFamily = IosSfPro, color = Color(0xFF0A84FF), fontSize = 16.sp),
                        modifier = Modifier.pickerNoRippleClick { previewItem = null }
                    )
                    BasicText(
                        text = if (activePreview.isVideo) "Pratinjau Video" else "Pratinjau Foto",
                        style = TextStyle(
                            fontFamily = IosSfPro,
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                    BasicText(
                        text = "Kirim",
                        style = TextStyle(
                            fontFamily = IosSfPro,
                            color = Color(0xFF0A84FF),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        modifier = Modifier.pickerNoRippleClick {
                            onMediaSelected(activePreview.uri, activePreview.isVideo)
                            onDismiss()
                        }
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .background(Color.Black),
                    contentAlignment = Alignment.Center
                ) {
                    AsyncImage(
                        model = activePreview.uri,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (activePreview.isVideo && activePreview.durationMs > 0L) {
                        val sec = (activePreview.durationMs / 1000L).toInt()
                        BasicText(
                            text = "Video ${"%d:%02d".format(sec / 60, sec % 60)}",
                            style = TextStyle(fontFamily = IosSfPro, color = Color.White, fontSize = 12.sp),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 18.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color.Black.copy(alpha = 0.65f))
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .width(36.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(handleColor)
                        .align(Alignment.CenterHorizontally)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BasicText(
                        text = "Batal",
                        style = TextStyle(fontFamily = IosSfPro, color = blue, fontSize = 16.sp),
                        modifier = Modifier.pickerNoRippleClick(onClick = onDismiss)
                    )
                    BasicText(
                        text = "Terbaru",
                        style = TextStyle(
                            fontFamily = IosSfPro,
                            color = labelPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                    BasicText(
                        text = "Kirim",
                        style = TextStyle(
                            fontFamily = IosSfPro,
                            color = if (selected != null) blue else labelSecondary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        modifier = Modifier.pickerNoRippleClick(enabled = selected != null) {
                            selected?.let { onMediaSelected(it.uri, it.isVideo) }
                            onDismiss()
                        }
                    )
                }
                IosHairline(isDark = isDark)

                when {
                    !hasPermission -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            BasicText(
                                text = "Ketuk untuk mengizinkan akses foto & video",
                                style = TextStyle(fontFamily = IosSfPro, color = blue, fontSize = 14.sp, fontWeight = FontWeight.Medium),
                                modifier = Modifier.pickerNoRippleClick { permLauncher.launch(perms) }
                            )
                        }
                    }
                    isLoading -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            IosActivityIndicator(color = labelSecondary, modifier = Modifier.size(24.dp))
                        }
                    }
                    items.isEmpty() -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            BasicText(
                                text = "Belum ada foto atau video",
                                style = TextStyle(fontFamily = IosSfPro, color = labelSecondary, fontSize = 14.sp)
                            )
                        }
                    }
                    else -> {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            contentPadding = PaddingValues(2.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(items, key = { it.uri.toString() }) { item ->
                                val isSel = selected?.uri == item.uri
                                Box(
                                    modifier = Modifier
                                        .aspectRatio(1f)
                                        .pickerNoRippleClick(pressedAlpha = 0.85f) {
                                            selected = item
                                            previewItem = item
                                        }
                                ) {
                                    AsyncImage(
                                        model = item.uri,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(4.dp)
                                            .size(26.dp)
                                            .pickerNoRippleClick(pressedAlpha = 0.7f) {
                                                selected = if (isSel) null else item
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(22.dp)
                                                .clip(CircleShape)
                                                .background(if (isSel) blue else Color.Black.copy(alpha = 0.38f))
                                                .border(1.5.dp, Color.White, CircleShape),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (isSel) {
                                                IosGlyphIcon(
                                                    glyph = IosGlyph.CHECK,
                                                    tint = Color.White,
                                                    modifier = Modifier.size(11.dp),
                                                    strokeWidth = 2.2.dp
                                                )
                                            }
                                        }
                                    }
                                    if (item.isVideo) {
                                        val sec = (item.durationMs / 1000L).toInt()
                                        val txt = "%d:%02d".format(sec / 60, sec % 60)
                                        BasicText(
                                            text = txt,
                                            style = TextStyle(fontFamily = IosSfPro, color = Color.White, fontSize = 11.sp),
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .padding(4.dp)
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(Color.Black.copy(alpha = 0.62f))
                                                .padding(horizontal = 4.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.text.TextStyle
import com.jayra.app.ui.ios.IosSfPro
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class LocalMediaItem(
    val uri: Uri,
    val isVideo: Boolean,
    val durationMs: Long = 0L
)

private suspend fun loadDeviceMedia(context: Context): List<LocalMediaItem> = withContext(Dispatchers.IO) {
    val result = mutableListOf<LocalMediaItem>()
    val cr = context.contentResolver

    // Foto
    val imgProj = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DATE_ADDED)
    cr.query(
        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
        imgProj, null, null,
        "${MediaStore.Images.Media.DATE_ADDED} DESC"
    )?.use { c ->
        val idCol = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
        var count = 0
        while (c.moveToNext() && count < 120) {
            val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, c.getLong(idCol))
            result.add(LocalMediaItem(uri, isVideo = false))
            count++
        }
    }

    // Video
    val vidProj = arrayOf(
        MediaStore.Video.Media._ID,
        MediaStore.Video.Media.DURATION
    )
    cr.query(
        MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
        vidProj, null, null,
        "${MediaStore.Video.Media.DATE_ADDED} DESC"
    )?.use { c ->
        val idCol = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
        val durCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
        var count = 0
        while (c.moveToNext() && count < 40) {
            val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, c.getLong(idCol))
            result.add(LocalMediaItem(uri, isVideo = true, durationMs = c.getLong(durCol)))
            count++
        }
    }
    result
}

@Composable
fun IosMediaPickerSheet(
    onDismiss: () -> Unit,
    onMediaSelected: (Uri, Boolean) -> Unit
) {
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

    var items by remember { mutableStateOf<List<LocalMediaItem>>(emptyList()) }
    var selected by remember { mutableStateOf<LocalMediaItem?>(null) }

    LaunchedEffect(hasPermission) {
        if (hasPermission) items = loadDeviceMedia(context)
        else permLauncher.launch(perms)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.72f)
                .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                .background(Color(0xFF1C1C1E))
                .clickable(enabled = false) {}
        ) {
            // Grab handle
            Box(
                modifier = Modifier
                    .padding(top = 8.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color(0xFF48484A))
                    .align(Alignment.CenterHorizontally)
            )
            // Header ala Telegram iOS
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                BasicText(
                    text = "Batal",
                    style = TextStyle(fontFamily = IosSfPro, color = Color(0xFF0A84FF), fontSize = 16.sp),
                    modifier = Modifier.clickable(onClick = onDismiss)
                )
                BasicText(
                    text = "Terbaru",
                    style = TextStyle(fontFamily = IosSfPro, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                )
                BasicText(
                    text = "Kirim",
                    style = TextStyle(
                        fontFamily = IosSfPro,
                        color = if (selected != null) Color(0xFF0A84FF) else Color(0xFF636366),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    modifier = Modifier.clickable(enabled = selected != null) {
                        selected?.let { onMediaSelected(it.uri, it.isVideo) }
                        onDismiss()
                    }
                )
            }

            if (!hasPermission) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    BasicText(
                        text = "Izinkan akses foto untuk memilih media",
                        style = TextStyle(fontFamily = IosSfPro, color = Color(0xFF8E8E93), fontSize = 14.sp),
                        modifier = Modifier.clickable { permLauncher.launch(perms) }
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(items) { item ->
                        val isSel = selected?.uri == item.uri
                        Box(
                            modifier = Modifier
                                .aspectRatio(1f)
                                .clickable { selected = if (isSel) null else item }
                        ) {
                            AsyncImage(
                                model = item.uri,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            // Badge centang ala Telegram iOS
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(6.dp)
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(if (isSel) Color(0xFF0A84FF) else Color.Black.copy(alpha = 0.35f))
                                    .border(1.5.dp, Color.White, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isSel) BasicText(text = "✓", style = TextStyle(fontFamily = IosSfPro, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold))
                            }
                            if (item.isVideo) {
                                val sec = (item.durationMs / 1000).toInt()
                                val txt = "%d:%02d".format(sec / 60, sec % 60)
                                BasicText(
                                    text = txt,
                                    style = TextStyle(fontFamily = IosSfPro, color = Color.White, fontSize = 11.sp),
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(4.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color.Black.copy(alpha = 0.6f))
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

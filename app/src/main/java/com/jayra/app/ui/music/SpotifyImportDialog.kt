package com.jayra.app.ui.music

import com.jayra.app.ui.theme.JayraAccent
import com.jayra.app.ui.theme.JayraBackground
import com.jayra.app.ui.theme.JayraOutline
import com.jayra.app.ui.theme.JayraPill
import com.jayra.app.ui.theme.JayraSurface
import com.jayra.app.ui.theme.JayraTextPrimary
import com.jayra.app.ui.theme.JayraTextSecondary
import com.jayra.app.ui.theme.SFProFontFamily

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.jayra.app.data.ImportedPlaylistStore
import com.jayra.app.data.SavedImportedPlaylist
import com.jayra.app.data.SpotifyPlaylistClient
import com.jayra.app.data.SpotifyTrackItem
import kotlinx.coroutines.launch

@Composable
fun SpotifyImportDialog(
    onDismiss: () -> Unit,
    onPlayTrack: (SpotifyTrackItem) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var urlInput by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var isSyncing by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var showImportForm by remember { mutableStateOf(false) }
    var savedPlaylists by remember { mutableStateOf(ImportedPlaylistStore.loadLocal(context)) }
    var selectedPlaylist by remember { mutableStateOf<SavedImportedPlaylist?>(null) }

    LaunchedEffect(Unit) {
        isSyncing = true
        savedPlaylists = ImportedPlaylistStore.syncFromCloud(context)
        isSyncing = false
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .background(JayraBackground),
            color = JayraBackground
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 18.dp, vertical = 14.dp)
            ) {
                // Header ala Spotify × Apple Music
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (selectedPlaylist != null) {
                            IconButton(
                                onClick = { selectedPlaylist = null },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ArrowBack,
                                    contentDescription = "Kembali",
                                    tint = JayraTextPrimary
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                        }
                        Column {
                            Text(
                                text = selectedPlaylist?.title ?: "Library",
                                fontFamily = SFProFontFamily,
                                color = JayraTextPrimary,
                                fontSize = if (selectedPlaylist != null) 20.sp else 26.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (selectedPlaylist == null) {
                                Text(
                                    text = if (isSyncing) "Menyinkronkan cloud..." else "${savedPlaylists.size} playlist tersimpan",
                                    fontFamily = SFProFontFamily,
                                    color = JayraTextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (selectedPlaylist == null) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(if (showImportForm) JayraAccent else JayraSurface)
                                    .border(0.5.dp, JayraOutline, RoundedCornerShape(50))
                                    .clickable { showImportForm = !showImportForm }
                                    .padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Rounded.Link,
                                        contentDescription = null,
                                        tint = JayraTextPrimary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = if (showImportForm) "Tutup Form" else "Impor",
                                        fontFamily = SFProFontFamily,
                                        color = JayraTextPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                            Spacer(Modifier.width(6.dp))
                        }
                        IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Tutup",
                                tint = JayraTextPrimary
                            )
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Form Import Link Spotify (Dark Matte)
                if (selectedPlaylist == null && (showImportForm || savedPlaylists.isEmpty())) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(JayraSurface)
                            .border(0.5.dp, JayraOutline, RoundedCornerShape(16.dp))
                            .padding(14.dp)
                    ) {
                        Text(
                            text = "Impor Playlist Spotify",
                            fontFamily = SFProFontFamily,
                            color = JayraTextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = urlInput,
                            onValueChange = {
                                urlInput = it
                                errorMsg = null
                            },
                            placeholder = {
                                Text(
                                    "Tempel link open.spotify.com/playlist/...",
                                    fontFamily = SFProFontFamily,
                                    fontSize = 13.sp,
                                    color = JayraTextSecondary
                                )
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = JayraTextPrimary.copy(alpha = 0.35f),
                                unfocusedBorderColor = JayraOutline,
                                focusedTextColor = JayraTextPrimary,
                                unfocusedTextColor = JayraTextPrimary,
                                cursorColor = JayraAccent
                            )
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = {
                                val trimmed = urlInput.trim()
                                if (trimmed.isBlank()) {
                                    errorMsg = "Masukkan link playlist Spotify terlebih dahulu."
                                    return@Button
                                }
                                scope.launch {
                                    isLoading = true
                                    errorMsg = null
                                    SpotifyPlaylistClient.fetchPlaylist(trimmed)
                                        .onSuccess { res ->
                                            val updated = ImportedPlaylistStore.save(context, res, trimmed)
                                            savedPlaylists = updated
                                            selectedPlaylist = updated.firstOrNull()
                                            urlInput = ""
                                            showImportForm = false
                                        }
                                        .onFailure {
                                            errorMsg = it.message ?: "Gagal memuat playlist"
                                        }
                                    isLoading = false
                                }
                            },
                            enabled = !isLoading,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = JayraAccent)
                        ) {
                            if (isLoading) {
                                CircularProgressIndicator(
                                    color = JayraTextPrimary,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp)
                                )
                            } else {
                                Text(
                                    text = "Simpan ke Library",
                                    fontFamily = SFProFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp
                                )
                            }
                        }
                        if (errorMsg != null) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = errorMsg.orEmpty(),
                                fontFamily = SFProFontFamily,
                                color = MaterialTheme.colorScheme.error,
                                fontSize = 12.sp
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }

                // Tampilan Detail Playlist atau Daftar Playlist Tersimpan
                val activePlaylist = selectedPlaylist
                if (activePlaylist != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (activePlaylist.coverUrl.isNotBlank()) {
                            AsyncImage(
                                model = activePlaylist.coverUrl,
                                contentDescription = activePlaylist.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(RoundedCornerShape(12.dp))
                            )
                            Spacer(Modifier.width(12.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${activePlaylist.tracks.size} lagu • Tersimpan di Cloud",
                                fontFamily = SFProFontFamily,
                                color = JayraTextSecondary,
                                fontSize = 13.sp
                            )
                        }
                        IconButton(
                            onClick = {
                                activePlaylist.tracks.firstOrNull()?.let { first ->
                                    onPlayTrack(first)
                                    onDismiss()
                                }
                            },
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(JayraAccent)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = "Putar semua",
                                tint = JayraTextPrimary
                            )
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(activePlaylist.tracks) { track ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(JayraSurface)
                                    .border(0.5.dp, JayraOutline, RoundedCornerShape(14.dp))
                                    .clickable {
                                        onPlayTrack(track)
                                        onDismiss()
                                    }
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AsyncImage(
                                    model = track.coverUrl,
                                    contentDescription = track.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(9.dp))
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = track.title,
                                        fontFamily = SFProFontFamily,
                                        color = JayraTextPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${track.artist} • ${track.duration}",
                                        fontFamily = SFProFontFamily,
                                        color = JayraTextSecondary,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "Putar",
                                    tint = JayraAccent
                                )
                            }
                        }
                    }
                } else {
                    if (savedPlaylists.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    imageVector = Icons.Rounded.LibraryMusic,
                                    contentDescription = null,
                                    tint = JayraTextSecondary.copy(alpha = 0.5f),
                                    modifier = Modifier.size(44.dp)
                                )
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = "Belum ada playlist tersimpan",
                                    fontFamily = SFProFontFamily,
                                    color = JayraTextSecondary,
                                    fontSize = 14.sp
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(savedPlaylists, key = { it.id }) { pl ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(JayraSurface)
                                        .border(0.5.dp, JayraOutline, RoundedCornerShape(16.dp))
                                        .clickable { selectedPlaylist = pl }
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AsyncImage(
                                        model = pl.coverUrl,
                                        contentDescription = pl.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(RoundedCornerShape(11.dp))
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = pl.title,
                                            fontFamily = SFProFontFamily,
                                            color = JayraTextPrimary,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${pl.tracks.size} lagu • Spotify Import",
                                            fontFamily = SFProFontFamily,
                                            color = JayraTextSecondary,
                                            fontSize = 12.sp
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            scope.launch {
                                                savedPlaylists = ImportedPlaylistStore.delete(context, pl.id)
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Hapus",
                                            tint = JayraTextSecondary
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

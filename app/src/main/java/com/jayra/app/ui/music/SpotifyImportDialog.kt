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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.jayra.app.data.SpotifyPlaylistClient
import com.jayra.app.data.SpotifyPlaylistResult
import com.jayra.app.data.SpotifyTrackItem
import kotlinx.coroutines.launch

@Composable
fun SpotifyImportDialog(
    onDismiss: () -> Unit,
    onPlayTrack: (SpotifyTrackItem) -> Unit
) {
    val scope = rememberCoroutineScope()
    var urlInput by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<SpotifyPlaylistResult?>(null) }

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
                    .padding(horizontal = 20.dp, vertical = 16.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Library",
                        fontFamily = SFProFontFamily,
                        color = JayraTextPrimary,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Tutup",
                            tint = JayraTextPrimary
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                // Input Link Spotify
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
                            fontSize = 14.sp
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = JayraAccent,
                        unfocusedBorderColor = JayraOutline,
                        focusedTextColor = JayraTextPrimary,
                        unfocusedTextColor = JayraTextPrimary,
                        cursorColor = JayraAccent
                    )
                )

                Spacer(Modifier.height(12.dp))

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
                                .onSuccess { result = it }
                                .onFailure { errorMsg = it.message ?: "Gagal memuat playlist" }
                            isLoading = false
                        }
                    },
                    enabled = !isLoading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = JayraAccent)
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            color = JayraTextPrimary,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(20.dp)
                        )
                    } else {
                        Text(
                            text = "Import Playlist",
                            fontFamily = SFProFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp
                        )
                    }
                }

                if (errorMsg != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = errorMsg.orEmpty(),
                        fontFamily = SFProFontFamily,
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 13.sp
                    )
                }

                Spacer(Modifier.height(16.dp))

                // Hasil Import
                result?.let { playlist ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (playlist.coverUrl.isNotBlank()) {
                            AsyncImage(
                                model = playlist.coverUrl,
                                contentDescription = playlist.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                            Spacer(Modifier.width(12.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = playlist.title,
                                fontFamily = SFProFontFamily,
                                color = JayraTextPrimary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${playlist.tracks.size} lagu",
                                fontFamily = SFProFontFamily,
                                color = JayraTextSecondary,
                                fontSize = 13.sp
                            )
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(playlist.tracks) { track ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(JayraSurface)
                                    .border(0.5.dp, JayraOutline, RoundedCornerShape(12.dp))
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
                                        .clip(RoundedCornerShape(8.dp))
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
                }
            }
        }
    }
}

package com.jayra.app.ui.music

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.jayra.app.data.Song
import com.jayra.app.ui.theme.JayraAccent
import com.jayra.app.ui.theme.JayraBackground
import com.jayra.app.ui.theme.JayraOutline
import com.jayra.app.ui.theme.JayraPill
import com.jayra.app.ui.theme.JayraSurface
import com.jayra.app.ui.theme.JayraTextPrimary
import com.jayra.app.ui.theme.JayraTextSecondary
import com.jayra.app.ui.theme.SFProFontFamily

@Composable
fun MusicHomeScreen(
    viewModel: MusicViewModel,
    onOpenPlayer: () -> Unit,
    isNavFolded: Boolean = false,
    modifier: Modifier = Modifier
) {
        val trendingCharts by viewModel.trendingCharts.collectAsState()
    val topArtists by viewModel.topArtists.collectAsState()
    val catalogSections by viewModel.catalogSections.collectAsState()
    androidx.compose.runtime.LaunchedEffect(Unit) { viewModel.loadCatalogHome() }

    val uiState by viewModel.uiState.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val currentSong by viewModel.currentSong.collectAsState()
    var showSpotifyImport by remember { mutableStateOf(false) }
    val isPlaying by viewModel.isPlaying.collectAsState()
    val isBuffering by viewModel.isBuffering.collectAsState()
    val playbackError by viewModel.playbackError.collectAsState()
    val quickPicks by viewModel.quickPicks.collectAsState()
    val isQuickPicksLoading by viewModel.isQuickPicksLoading.collectAsState()
    val quickPicksError by viewModel.quickPicksError.collectAsState()
    val searchHistory by viewModel.searchHistory.collectAsState()
    val currentPosition by viewModel.currentPosition.collectAsState()
    val duration by viewModel.duration.collectAsState()

    val focusManager = LocalFocusManager.current

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(JayraBackground)
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(top = 8.dp),
            contentPadding = PaddingValues(bottom = if (currentSong != null) 182.dp else 108.dp)
        ) {
            // Header — iOS / Jayra large title
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp)
                    ) {
                        Text(
                            text = "JAYRA MUSIC",
                            fontFamily = SFProFontFamily,
                            color = JayraAccent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.1.sp
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = greetingWithName(),
                            fontFamily = SFProFontFamily,
                            color = JayraTextPrimary,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.5).sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(JayraSurface)
                            .border(1.5.dp, JayraTextPrimary.copy(alpha = 0.85f), RoundedCornerShape(10.dp))
                            .clickable { showSpotifyImport = true },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Import Playlist Spotify",
                            tint = JayraTextPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            // Quick Mood & Genre Pills (iOS Matte Style)
            item {
                val moods = listOf("Pop Indonesia", "Santai", "Top Hits", "Lofi", "Energi", "Galau")
                androidx.compose.foundation.lazy.LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp, bottom = 6.dp),
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(moods.size) { i ->
                        val label = moods[i]
                        val selected = searchQuery.equals(label, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (selected) JayraAccent else JayraPill)
                                .border(
                                    0.5.dp,
                                    if (selected) JayraAccent else Color.White.copy(alpha = 0.08f),
                                    RoundedCornerShape(50)
                                )
                                .clickable {
                                    viewModel.onSearchQueryChange(if (selected) "" else label)
                                }
                                .padding(horizontal = 15.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                fontFamily = SFProFontFamily,
                                color = if (selected) androidx.compose.ui.graphics.Color.White else JayraTextPrimary,
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                            )
                        }
                    }
                }
            }

            // Search Pill (#2C2C2E) + Jayra Red Action Button (#FA2D48)
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(JayraSurface)
                            .border(0.5.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = JayraTextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = "Cari lagu, artis, atau lirik...",
                                    fontFamily = SFProFontFamily,
                                    color = JayraTextSecondary,
                                    fontSize = 15.sp
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { viewModel.onSearchQueryChange(it) },
                                singleLine = true,
                                textStyle = TextStyle(
                                    fontFamily = SFProFontFamily,
                                    color = JayraTextPrimary,
                                    fontSize = 15.sp
                                ),
                                cursorBrush = SolidColor(JayraAccent),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(
                                    onSearch = {
                                        viewModel.searchNow()
                                        focusManager.clearFocus()
                                    }
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (searchQuery.isNotEmpty()) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Hapus",
                                tint = JayraTextSecondary,
                                modifier = Modifier
                                    .size(18.dp)
                                    .clickable { viewModel.onSearchQueryChange("") }
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(JayraAccent)
                            .clickable {
                                viewModel.searchNow()
                                focusManager.clearFocus()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = "Cari",
                            tint = JayraTextPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            when (val state = uiState) {
                is MusicUiState.Loading -> {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 64.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                color = JayraAccent,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }
                }

                is MusicUiState.Error -> {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 48.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = state.message,
                                fontFamily = SFProFontFamily,
                                color = JayraTextSecondary,
                                fontSize = 14.sp,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(14.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(JayraAccent)
                                    .clickable { viewModel.onRetry() }
                                    .padding(horizontal = 22.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = "Coba Lagi",
                                    fontFamily = SFProFontFamily,
                                    color = JayraTextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                is MusicUiState.Success -> {
                    item {
                        JayraSectionHeader(title = "Hasil Pencarian", action = "${state.songs.size} lagu")
                    }
                    items(state.songs, key = { it.id }) { song ->
                        JayraSongRow(
                            song = song,
                            isCurrent = currentSong?.id == song.id,
                            isPlaying = isPlaying && currentSong?.id == song.id,
                            onClick = {
                                viewModel.onSongClick(song)
                                if (currentSong == null) onOpenPlayer()
                            }
                        )
                    }
                }

                is MusicUiState.Empty -> {
                    if (searchHistory.isNotEmpty()) {
                        item {
                            JayraSectionHeader(
                                title = "Terakhir Dicari",
                                action = "Hapus",
                                onActionClick = { viewModel.onClearHistory() }
                            )
                        }
                        item {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(searchHistory) { q ->
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(20.dp))
                                            .background(JayraPill)
                                            .border(0.75.dp, JayraOutline, RoundedCornerShape(20.dp))
                                            .clickable { viewModel.onHistoryClick(q) }
                                            .padding(horizontal = 14.dp, vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = q,
                                            fontFamily = SFProFontFamily,
                                            color = JayraTextPrimary,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Artis Populer (Circular iOS Shelf)
                    if (topArtists.isNotEmpty()) {
                        item {
                            JayraSectionHeader(title = "Artis Populer", action = "${topArtists.size} artis")
                        }
                        item {
                            androidx.compose.foundation.lazy.LazyRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 14.dp),
                                contentPadding = PaddingValues(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                items(topArtists.size) { i ->
                                    val artist = topArtists[i]
                                    Column(
                                        modifier = Modifier
                                            .width(74.dp)
                                            .clickable { viewModel.onSearchQueryChange(artist.name) },
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        AsyncImage(
                                            model = artist.pictureUrl,
                                            contentDescription = artist.name,
                                            modifier = Modifier
                                                .size(68.dp)
                                                .clip(CircleShape)
                                                .background(JayraSurface)
                                                .border(0.75.dp, JayraOutline, CircleShape),
                                            contentScale = androidx.compose.ui.layout.ContentScale.Crop
                                        )
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            text = artist.name,
                                            fontFamily = SFProFontFamily,
                                            color = JayraTextPrimary,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (quickPicks.isNotEmpty()) {
                        item {
                            JayraSectionHeader(title = "Pilihan Teratas", action = "${quickPicks.size} lagu")
                        }
                        item {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                items(quickPicks.take(8).distinctBy { it.id }, key = { "rel_${it.id}" }) { song ->
                                    JayraAlbumCard(
                                        song = song,
                                        isCurrent = currentSong?.id == song.id,
                                        onClick = {
                                            viewModel.onSongClick(song)
                                            if (currentSong == null) onOpenPlayer()
                                        }
                                    )
                                }
                            }
                        }

                        item {
                            JayraSectionHeader(title = "Untukmu", action = "Putar")
                        }
                        items(quickPicks.distinctBy { it.id }, key = { "pick_${it.id}" }) { song ->
                            JayraSongRow(
                                song = song,
                                isCurrent = currentSong?.id == song.id,
                                isPlaying = isPlaying && currentSong?.id == song.id,
                                onClick = {
                                    viewModel.onSongClick(song)
                                    if (currentSong == null) onOpenPlayer()
                                }
                            )
                        }
                    } else if (isQuickPicksLoading) {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 80.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                CircularProgressIndicator(
                                    color = JayraAccent,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(30.dp)
                                )
                                Spacer(Modifier.height(14.dp))
                                Text(
                                    text = "Memuat katalog musik...",
                                    fontFamily = SFProFontFamily,
                                    color = JayraTextSecondary,
                                    fontSize = 14.sp
                                )
                            }
                        }
                    } else {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 72.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MusicNote,
                                    contentDescription = null,
                                    tint = JayraTextSecondary,
                                    modifier = Modifier.size(36.dp)
                                )
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    text = quickPicksError ?: "Belum ada daftar musik",
                                    fontFamily = SFProFontFamily,
                                    color = JayraTextSecondary,
                                    fontSize = 14.sp,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(16.dp))
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(JayraAccent)
                                        .clickable { viewModel.loadQuickPicks() }
                                        .padding(horizontal = 22.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        text = "Coba Lagi",
                                        fontFamily = SFProFontFamily,
                                        color = JayraTextPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }


                    // Tangga Lagu / Trending (iOS Rounded Card Shelf)
                    if (trendingCharts.isNotEmpty()) {
                        item {
                            JayraSectionHeader(title = "Tangga Lagu", action = "${trendingCharts.size} lagu")
                        }
                        item {
                            androidx.compose.foundation.lazy.LazyRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 14.dp),
                                contentPadding = PaddingValues(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(trendingCharts.size) { i ->
                                    val track = trendingCharts[i]
                                    Column(
                                        modifier = Modifier
                                            .width(136.dp)
                                            .clickable {
                                                viewModel.playFromCatalog(track.title, track.artist, track.coverUrl, if (currentSong == null) onOpenPlayer else null)
                                            }
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(136.dp)
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(JayraSurface)
                                                .border(0.75.dp, JayraOutline, RoundedCornerShape(14.dp))
                                        ) {
                                            AsyncImage(
                                                model = track.coverUrl,
                                                contentDescription = track.title,
                                                modifier = Modifier.fillMaxSize(),
                                                contentScale = androidx.compose.ui.layout.ContentScale.Crop
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.TopStart)
                                                    .padding(8.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(androidx.compose.ui.graphics.Color(0xCC0A0A0A))
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    text = "#${i + 1}",
                                                    fontFamily = SFProFontFamily,
                                                    color = JayraAccent,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            text = track.title,
                                            fontFamily = SFProFontFamily,
                                            color = JayraTextPrimary,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = track.artist,
                                            fontFamily = SFProFontFamily,
                                            color = JayraTextSecondary,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Multi-Section Catalog Shelves (Pop, Galau, Akustik, Dangdut, Global)
                    val quickPickKeys = quickPicks.map {
                        com.jayra.app.data.MetadataCatalogClient.normalizeTrackKey(it.title, it.artist)
                    }.toMutableSet()
                    val seenCatalogKeys = quickPickKeys.toMutableSet()
                    val seenCoverUrls = quickPicks.map { it.coverUrl.trim().substringBefore("?") }.filter { it.isNotBlank() }.toMutableSet()
                    catalogSections.forEach { (sectionTitle, rawTracks) ->
                        val seenArtistsInSection = mutableSetOf<String>()
                        val tracks = rawTracks.filter {
                            val coverKey = it.coverUrl.trim().substringBefore("?")
                            val artistKey = it.artist.lowercase().replace(Regex("[^a-z0-9]"), "")
                            com.jayra.app.data.MetadataCatalogClient.isCleanTrack(it.title, it.artist) &&
                            seenCatalogKeys.add(com.jayra.app.data.MetadataCatalogClient.normalizeTrackKey(it.title, it.artist)) &&
                            (coverKey.isBlank() || seenCoverUrls.add(coverKey)) &&
                            (artistKey.isBlank() || seenArtistsInSection.add(artistKey))
                        }
                        if (tracks.isEmpty()) return@forEach
                        if (tracks.isNotEmpty()) {
                            item(key = "sec_hdr_$sectionTitle") {
                                JayraSectionHeader(title = sectionTitle, action = "${tracks.size} lagu")
                            }
                            item(key = "sec_row_$sectionTitle") {
                                androidx.compose.foundation.lazy.LazyRow(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 14.dp),
                                    contentPadding = PaddingValues(horizontal = 20.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    items(tracks.size) { i ->
                                        val track = tracks[i]
                                        Column(
                                            modifier = Modifier
                                                .width(136.dp)
                                                .clickable {
                                                    viewModel.playFromCatalog(track.title, track.artist, track.coverUrl, if (currentSong == null) onOpenPlayer else null)
                                                }
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(136.dp)
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .background(JayraSurface)
                                                    .border(0.75.dp, JayraOutline, RoundedCornerShape(14.dp))
                                            ) {
                                                AsyncImage(
                                                    model = track.coverUrl,
                                                    contentDescription = track.title,
                                                    modifier = Modifier.fillMaxSize(),
                                                    contentScale = androidx.compose.ui.layout.ContentScale.Crop
                                                )
                                            }
                                            Spacer(Modifier.height(6.dp))
                                            Text(
                                                text = track.title,
                                                fontFamily = SFProFontFamily,
                                                color = JayraTextPrimary,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = track.artist,
                                                fontFamily = SFProFontFamily,
                                                color = JayraTextSecondary,
                                                fontSize = 11.sp,
                                                maxLines = 1,
                                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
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

        // Jayra / Apple Music Flat Mini-Player (NO blur)
        currentSong?.takeIf { !isNavFolded }?.let { song ->
            val progress = if (duration > 0L) (currentPosition.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 14.dp, vertical = 88.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xFF1A1A1D))
                    .border(0.5.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(18.dp))
                    .clickable { onOpenPlayer() }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AsyncImage(
                        model = song.coverUrl,
                        contentDescription = song.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(JayraPill)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = song.title,
                            fontFamily = SFProFontFamily,
                            color = JayraTextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = when {
                                !playbackError.isNullOrBlank() -> "Gagal memutar — ketuk coba lagi"
                                isBuffering -> "Memuat stream..."
                                else -> song.artist
                            },
                            fontFamily = SFProFontFamily,
                            color = if (!playbackError.isNullOrBlank()) JayraAccent else JayraTextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = { viewModel.onPrev() }, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.SkipPrevious,
                            contentDescription = "Sebelumnya",
                            tint = JayraTextPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(JayraAccent)
                            .clickable {
                                if (!playbackError.isNullOrBlank()) viewModel.retryPlayback()
                                else viewModel.onPlayPauseClick()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (isBuffering) {
                            CircularProgressIndicator(
                                color = JayraTextPrimary,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                        } else {
                            Icon(
                                imageVector = when {
                                    !playbackError.isNullOrBlank() -> Icons.Rounded.Refresh
                                    isPlaying -> Icons.Rounded.Pause
                                    else -> Icons.Rounded.PlayArrow
                                },
                                contentDescription = "Play/Pause",
                                tint = JayraTextPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    IconButton(onClick = { viewModel.onNext() }, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = "Berikutnya",
                            tint = JayraTextPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                com.jayra.app.ui.theme.IosWavyProgressBar(
                    progress = progress,
                    isPlaying = isPlaying,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp),
                    activeColor = JayraAccent,
                    trackColor = JayraPill,
                    strokeWidth = 2.5.dp,
                    amplitudeDp = 2.dp,
                    wavelengthDp = 20.dp,
                    showThumb = false
                )
            }
        }
        }
    if (showSpotifyImport) {
        SpotifyImportDialog(
            onDismiss = { showSpotifyImport = false },
            onPlayTrack = { track ->
                viewModel.playFromCatalog(track.title, track.artist, track.coverUrl, if (currentSong == null) onOpenPlayer else null)
            }
        )
    }
}

@Composable
private fun JayraSectionHeader(
    title: String,
    action: String? = null,
    onActionClick: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            fontFamily = SFProFontFamily,
            color = JayraTextPrimary,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.3).sp
        )
        if (!action.isNullOrBlank()) {
            Text(
                text = action,
                fontFamily = SFProFontFamily,
                color = JayraAccent,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = if (onActionClick != null) Modifier.clickable(onClick = onActionClick) else Modifier
            )
        }
    }
}

@Composable
private fun JayraAlbumCard(
    song: Song,
    isCurrent: Boolean,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(142.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
    ) {
        Box {
            AsyncImage(
                model = song.coverUrl,
                contentDescription = song.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(142.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(JayraSurface)
                    .border(
                        width = if (isCurrent) 1.5.dp else 0.75.dp,
                        color = if (isCurrent) JayraAccent else JayraOutline,
                        shape = RoundedCornerShape(18.dp)
                    )
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(10.dp)
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(JayraAccent),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = JayraTextPrimary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = song.title,
            fontFamily = SFProFontFamily,
            color = if (isCurrent) JayraAccent else JayraTextPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = song.artist,
            fontFamily = SFProFontFamily,
            color = JayraTextSecondary,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun JayraSongRow(
    song: Song,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 3.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (isCurrent) JayraSurface else Color.Transparent)
            .border(
                width = if (isCurrent) 0.75.dp else 0.dp,
                color = if (isCurrent) JayraOutline else Color.Transparent,
                shape = RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = song.coverUrl,
            contentDescription = song.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(JayraSurface)
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                fontFamily = SFProFontFamily,
                color = if (isCurrent) JayraAccent else JayraTextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "${song.artist} • ${song.duration}",
                fontFamily = SFProFontFamily,
                color = JayraTextSecondary,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (isCurrent) {
            Icon(
                imageVector = if (isPlaying) Icons.Rounded.GraphicEq else Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = JayraAccent,
                modifier = Modifier.size(22.dp)
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.MoreHoriz,
                contentDescription = null,
                tint = JayraTextSecondary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

private fun greetingWithName(): String {
    val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
    val greeting = when (hour) {
        in 4..10 -> "Selamat pagi"
        in 11..14 -> "Selamat siang"
        in 15..17 -> "Selamat sore"
        else -> "Selamat malam"
    }
    val rawName = runCatching {
        com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.displayName
    }.getOrNull()?.trim().orEmpty()
    val firstName = rawName.substringBefore(" ").ifBlank { "" }
    return if (firstName.isNotEmpty()) "$greeting, $firstName" else greeting
}

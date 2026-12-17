package com.jayra.app.data.ytmusic

import androidx.compose.runtime.Immutable

@Immutable
data class YtMusicSong(
    val id: String,
    val videoId: String,
    val title: String,
    val artist: String,
    val artistId: String = "",
    val album: String = "",
    val albumId: String = "",
    val duration: String = "0:00",
    val durationMs: Long = 0L,
    val coverUrl: String = "",
    val audioUrl: String = "",
    val isExplicit: Boolean = false
)

@Immutable
data class YtMusicArtist(
    val id: String,
    val name: String,
    val subscribers: Long = 0L,
    val coverUrl: String = "",
    val isVerified: Boolean = false
)

@Immutable
data class YtMusicAlbum(
    val id: String,
    val title: String,
    val artist: String,
    val artistId: String = "",
    val year: Int = 0,
    val coverUrl: String = "",
    val songs: List<YtMusicSong> = emptyList()
)

@Immutable
data class YtMusicSection(
    val id: String,
    val title: String,
    val songs: List<YtMusicSong> = emptyList()
)

@Immutable
data class YtMusicSearchResponse(
    val songs: List<YtMusicSong>,
    val artists: List<YtMusicArtist>,
    val albums: List<YtMusicAlbum>,
    val playlists: List<YtMusicPlaylist>
)

@Immutable
data class YtMusicPlaylist(
    val id: String,
    val title: String,
    val description: String = "",
    val coverUrl: String = "",
    val songs: List<YtMusicSong> = emptyList()
)

@Immutable
data class YtMusicStreamingData(
    val formats: List<YtMusicFormat> = emptyList(),
    val adaptiveFormats: List<YtMusicFormat> = emptyList(),
    val expiresInSeconds: Long? = null
)

@Immutable
data class YtMusicFormat(
    val itag: Int,
    val url: String,
    val mimeType: String,
    val bitrate: Int,
    val quality: String
)

@Immutable
data class YtMusicPlayerResponse(
    val playabilityStatus: String,
    val formats: List<YtMusicFormat>,
    val adaptiveFormats: List<YtMusicFormat>,
    val streamingUrl: String? = null
)
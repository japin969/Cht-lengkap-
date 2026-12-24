package com.jayra.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class SpotifyTrackItem(
    val title: String,
    val artist: String,
    val album: String,
    val duration: String,
    val coverUrl: String,
    val spotifyUrl: String
)

data class SpotifyPlaylistResult(
    val title: String,
    val coverUrl: String,
    val tracks: List<SpotifyTrackItem>
)

object SpotifyPlaylistClient {
    private const val ENDPOINT = "https://api.nexadev.my.id/api/spotifypl?url="

    suspend fun fetchPlaylist(playlistUrl: String): Result<SpotifyPlaylistResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val encoded = URLEncoder.encode(playlistUrl.trim(), "UTF-8")
                val conn = (URL("$ENDPOINT$encoded").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 15_000
                    readTimeout = 20_000
                    setRequestProperty("User-Agent", "JayraApp/1.0")
                }

                try {
                    val code = conn.responseCode
                    val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                        ?.bufferedReader()
                        ?.use { it.readText() }
                        .orEmpty()

                    if (code !in 200..299 || body.isBlank()) {
                        error("HTTP $code: Gagal mengambil playlist Spotify")
                    }

                    val json = JSONObject(body)
                    if (!json.optBoolean("status", false)) {
                        error("API mengembalikan status false")
                    }

                    val data = json.optJSONObject("data") ?: JSONObject()
                    val playlistTitle = data.optString("title").ifBlank { "Playlist Spotify" }
                    val playlistCover = data.optString("cover")

                    val tracksArr = json.optJSONArray("tracks")
                    val tracks = buildList {
                        if (tracksArr != null) {
                            for (i in 0 until tracksArr.length()) {
                                val obj = tracksArr.optJSONObject(i) ?: continue
                                val rawTitle = obj.optString("title").trim()
                                val artist = obj.optString("artists").trim()
                                // Bersihkan prefix "Artis - " jika ada
                                val cleanTitle = if (artist.isNotBlank() &&
                                    rawTitle.startsWith("$artist - ", ignoreCase = true)
                                ) {
                                    rawTitle.substring(artist.length + 3).trim()
                                } else if (rawTitle.contains(" - ")) {
                                    rawTitle.substringAfter(" - ").trim()
                                } else {
                                    rawTitle
                                }

                                if (cleanTitle.isNotBlank()) {
                                    add(
                                        SpotifyTrackItem(
                                            title = cleanTitle,
                                            artist = artist,
                                            album = obj.optString("album"),
                                            duration = obj.optString("duration"),
                                            coverUrl = obj.optString("cover"),
                                            spotifyUrl = obj.optString("url")
                                        )
                                    )
                                }
                            }
                        }
                    }

                    if (tracks.isEmpty()) {
                        error("Tidak ada lagu ditemukan di playlist ini")
                    }

                    SpotifyPlaylistResult(
                        title = playlistTitle,
                        coverUrl = playlistCover,
                        tracks = tracks
                    )
                } finally {
                    conn.disconnect()
                }
            }
        }
}

package com.jayra.app.data

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class AppleMusicResponse(
    @Json(name = "status") val status: Boolean? = false,
    @Json(name = "data") val data: List<AppleMusicItem>? = null,
    @Json(name = "timestamp") val timestamp: String? = null
)

@JsonClass(generateAdapter = true)
data class AppleMusicItem(
    @Json(name = "title") val title: String? = null,
    @Json(name = "artist") val artist: String? = null,
    @Json(name = "link") val link: String? = null,
    @Json(name = "image") val image: String? = null
) {
    fun isSongItem(): Boolean {
        val rawArtist = artist.orEmpty().trim()
        val rawLink = link.orEmpty()
        if (rawArtist.equals("Artist", ignoreCase = true)) return false
        if (rawArtist.startsWith("Album", ignoreCase = true)) return false
        return rawArtist.startsWith("Song", ignoreCase = true) || rawLink.contains("?i=")
    }

    fun cleanArtist(): String {
        val raw = artist.orEmpty().trim()
        return if (raw.contains("·")) {
            raw.substringAfter("·").trim().ifBlank { "Artis Tidak Diketahui" }
        } else {
            raw.ifBlank { "Artis Tidak Diketahui" }
        }
    }

    fun highResCover(): String {
        val raw = image.orEmpty().trim()
        return raw.replace("110x110bb.webp", "300x300bb.webp")
    }

    fun toSong(region: String): Song {
        val cleanTitle = title?.trim().orEmpty().ifBlank { "Lagu Tanpa Judul" }
        val artistName = cleanArtist()
        val stableKey = link?.takeIf { it.isNotBlank() } ?: "${cleanTitle}_${artistName}_$region"
        return Song(
            id = "am_${stableKey.hashCode()}",
            title = cleanTitle,
            artist = artistName,
            album = "Apple Music (${region.uppercase()})",
            duration = "Full Track",
            coverUrl = highResCover(),
            audioUrl = "", // Di-resolve full track saat lagu dipilih
            source = "applemusic"
        )
    }
}

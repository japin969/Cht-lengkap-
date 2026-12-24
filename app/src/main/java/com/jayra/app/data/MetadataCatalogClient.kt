package com.jayra.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class CatalogTrackMeta(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val coverUrl: String,
    val durationSec: Int,
    val source: String
)

data class CatalogArtistMeta(
    val id: String,
    val name: String,
    val pictureUrl: String
)

object MetadataCatalogClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private fun getJson(url: String): JSONObject? = runCatching {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "JayraMusic/1.0 (Android)")
            .header("Accept", "application/json")
            .build()
        client.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return@use null
            val body = res.body?.string().orEmpty()
            if (body.isBlank()) null else JSONObject(body)
        }
    }.getOrNull()

    /**
     * Trending tracks untuk Home (sumber: Deezer Public Chart API - metadata only).
     */
    suspend fun fetchTrendingCharts(limit: Int = 15): List<CatalogTrackMeta> = withContext(Dispatchers.IO) {
        val json = getJson("https://api.deezer.com/chart/0/tracks?limit=$limit") ?: return@withContext emptyList()
        val data = json.optJSONArray("data") ?: return@withContext emptyList()
        buildList {
            for (i in 0 until data.length()) {
                val item = data.optJSONObject(i) ?: continue
                val artistObj = item.optJSONObject("artist")
                val albumObj = item.optJSONObject("album")
                val cover = albumObj?.optString("cover_xl")?.takeIf { it.isNotBlank() }
                    ?: albumObj?.optString("cover_big")?.takeIf { it.isNotBlank() }
                    ?: albumObj?.optString("cover_medium").orEmpty()
                add(
                    CatalogTrackMeta(
                        id = "dz_${item.optLong("id")}",
                        title = item.optString("title"),
                        artist = artistObj?.optString("name").orEmpty(),
                        album = albumObj?.optString("title").orEmpty(),
                        coverUrl = cover,
                        durationSec = item.optInt("duration", 0),
                        source = "deezer"
                    )
                )
            }
        }
    }

    /**
     * Artis populer untuk carousel lingkaran di Home (sumber: Deezer Public Chart API).
     */
    suspend fun fetchTopArtists(limit: Int = 12): List<CatalogArtistMeta> = withContext(Dispatchers.IO) {
        val json = getJson("https://api.deezer.com/chart/0/artists?limit=$limit") ?: return@withContext emptyList()
        val data = json.optJSONArray("data") ?: return@withContext emptyList()
        buildList {
            for (i in 0 until data.length()) {
                val item = data.optJSONObject(i) ?: continue
                val pic = item.optString("picture_big").takeIf { it.isNotBlank() }
                    ?: item.optString("picture_medium").orEmpty()
                add(
                    CatalogArtistMeta(
                        id = "dza_${item.optLong("id")}",
                        name = item.optString("name"),
                        pictureUrl = pic
                    )
                )
            }
        }
    }

    /**
     * Fallback metadata & artwork 600x600 dari iTunes Search API.
     */
    suspend fun searchMetaFallback(query: String, limit: Int = 10): List<CatalogTrackMeta> = withContext(Dispatchers.IO) {
        val q = URLEncoder.encode(query.trim(), "UTF-8")
        // 1. Coba Deezer Search dulu
        val dzJson = getJson("https://api.deezer.com/search?q=$q&limit=$limit")
        val dzData = dzJson?.optJSONArray("data")
        if (dzData != null && dzData.length() > 0) {
            return@withContext buildList {
                for (i in 0 until dzData.length()) {
                    val item = dzData.optJSONObject(i) ?: continue
                    val artistObj = item.optJSONObject("artist")
                    val albumObj = item.optJSONObject("album")
                    val cover = albumObj?.optString("cover_big")?.takeIf { it.isNotBlank() }
                        ?: albumObj?.optString("cover_medium").orEmpty()
                    add(
                        CatalogTrackMeta(
                            id = "dz_${item.optLong("id")}",
                            title = item.optString("title"),
                            artist = artistObj?.optString("name").orEmpty(),
                            album = albumObj?.optString("title").orEmpty(),
                            coverUrl = cover,
                            durationSec = item.optInt("duration", 0),
                            source = "deezer"
                        )
                    )
                }
            }
        }
        // 2. Fallback ke iTunes Search API
        val itJson = getJson("https://itunes.apple.com/search?term=$q&entity=song&limit=$limit")
        val results = itJson?.optJSONArray("results") ?: return@withContext emptyList()
        buildList {
            for (i in 0 until results.length()) {
                val item = results.optJSONObject(i) ?: continue
                val art = item.optString("artworkUrl100").replace("100x100bb", "600x600bb")
                add(
                    CatalogTrackMeta(
                        id = "it_${item.optLong("trackId")}",
                        title = item.optString("trackName"),
                        artist = item.optString("artistName"),
                        album = item.optString("collectionName"),
                        coverUrl = art,
                        durationSec = (item.optLong("trackTimeMillis", 0L) / 1000L).toInt(),
                        source = "itunes"
                    )
                )
            }
        }
    }

    /**
     * Resolve link Spotify (oEmbed) menjadi judul & thumbnail untuk dicari di YouTube Music.
     */
    suspend fun resolveSpotifyOembed(spotifyUrl: String): Pair<String, String>? = withContext(Dispatchers.IO) {
        val enc = URLEncoder.encode(spotifyUrl.trim(), "UTF-8")
        val json = getJson("https://open.spotify.com/oembed?url=$enc") ?: return@withContext null
        val title = json.optString("title").trim()
        val thumb = json.optString("thumbnail_url").trim()
        if (title.isBlank()) null else title to thumb
    }
}

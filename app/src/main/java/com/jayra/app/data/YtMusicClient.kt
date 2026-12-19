package com.jayra.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object YtMusicClient {
    private const val MUSIC_API = "https://music.youtube.com/youtubei/v1/"
    private const val YT_API = "https://www.youtube.com/youtubei/v1/"
    private const val UA_DESKTOP = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
    private const val UA_IOS = "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)"
    private const val UA_ANDROID_VR = "com.google.android.apps.youtube.vr.oculus/1.56.21 (Linux; U; Android 12; en_US; Quest 3; Build/SQ3A.220605.009.A1) gzip"
    private const val UA_ANDROID = "com.google.android.youtube/19.29.37 (Linux; U; Android 11) gzip"
    private const val CLIENT_VERSION = "1.20250317.01.00"
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    data class StreamResult(
        val url: String,
        val userAgent: String,
        val needsMusicOrigin: Boolean = false
    )

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .build()
    }

    private fun webRemixContext(): JSONObject = JSONObject().put(
        "client", JSONObject()
            .put("hl", "en")
            .put("gl", "ID")
            .put("clientName", "WEB_REMIX")
            .put("clientVersion", CLIENT_VERSION)
    )

    private fun postJson(
        url: String,
        body: JSONObject,
        ua: String = UA_DESKTOP,
        extraHeaders: Map<String, String> = emptyMap()
    ): JSONObject? {
        val reqBuilder = Request.Builder()
            .url(url)
            .post(body.toString().toRequestBody(JSON_MEDIA))
            .header("User-Agent", ua)
            .header("Content-Type", "application/json")
            .header("Accept-Language", "en,id;q=0.9")
        extraHeaders.forEach { (k, v) -> reqBuilder.header(k, v) }
        return runCatching {
            client.newCall(reqBuilder.build()).execute().use { res ->
                if (!res.isSuccessful) return@use null
                val txt = res.body?.string().orEmpty()
                if (txt.isBlank()) null else JSONObject(txt)
            }
        }.getOrNull()
    }

    private fun bestThumb(obj: JSONObject?): String {
        val thumbs = obj?.optJSONObject("musicThumbnailRenderer")
            ?.optJSONObject("thumbnail")
            ?.optJSONArray("thumbnails")
            ?: obj?.optJSONArray("thumbnails")
            ?: return ""
        if (thumbs.length() == 0) return ""
        val raw = thumbs.optJSONObject(thumbs.length() - 1)?.optString("url").orEmpty()
        return raw.replace(Regex("=w\\d+-h\\d+[^/]*$"), "=w544-h544-l90-rj")
    }

    private fun parseRunsText(arr: JSONArray?): String {
        if (arr == null) return ""
        val sb = StringBuilder()
        for (i in 0 until arr.length()) {
            sb.append(arr.optJSONObject(i)?.optString("text").orEmpty())
        }
        return sb.toString().trim()
    }

    private fun parseItem(renderer: JSONObject?): Song? {
        if (renderer == null) return null
        val nav = renderer.optJSONObject("navigationEndpoint")
        val flex = renderer.optJSONArray("flexColumns") ?: return null
        val col0Runs = flex.optJSONObject(0)
            ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
            ?.optJSONObject("text")
            ?.optJSONArray("runs")
        val col1Runs = flex.optJSONObject(1)
            ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
            ?.optJSONObject("text")
            ?.optJSONArray("runs")

        val title = parseRunsText(col0Runs)
        if (title.isBlank()) return null

        var videoId = nav?.optJSONObject("watchEndpoint")?.optString("videoId").orEmpty()
        if (videoId.isBlank() && col0Runs != null) {
            for (i in 0 until col0Runs.length()) {
                val vid = col0Runs.optJSONObject(i)
                    ?.optJSONObject("navigationEndpoint")
                    ?.optJSONObject("watchEndpoint")
                    ?.optString("videoId").orEmpty()
                if (vid.isNotBlank()) {
                    videoId = vid
                    break
                }
            }
        }
        if (videoId.isBlank()) return null

        var artist = ""
        var duration = ""
        if (col1Runs != null) {
            for (i in 0 until col1Runs.length()) {
                val r = col1Runs.optJSONObject(i) ?: continue
                val txt = r.optString("text").trim()
                val bId = r.optJSONObject("navigationEndpoint")
                    ?.optJSONObject("browseEndpoint")
                    ?.optString("browseId").orEmpty()
                if (artist.isBlank() && bId.startsWith("UC")) artist = txt
                if (Regex("^(\\d+:)?\\d{1,2}:\\d{2}$").matches(txt)) duration = txt
            }
            if (artist.isBlank()) {
                artist = parseRunsText(col1Runs).split("•").firstOrNull()?.trim().orEmpty()
            }
        }

        val thumb = bestThumb(renderer.optJSONObject("thumbnail"))
        return Song(
            id = videoId,
            title = title,
            artist = artist.ifBlank { "YouTube Music" },
            duration = duration.ifBlank { "3:30" },
            coverUrl = thumb,
            audioUrl = "",
            source = "youtube"
        )
    }

    private fun collectSongs(node: Any?, out: MutableList<Song>, seen: MutableSet<String>) {
        when (node) {
            is JSONObject -> {
                if (node.has("musicResponsiveListItemRenderer")) {
                    parseItem(node.optJSONObject("musicResponsiveListItemRenderer"))?.let { s ->
                        if (seen.add(s.id)) out.add(s)
                    }
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    collectSongs(node.opt(keys.next()), out, seen)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) collectSongs(node.opt(i), out, seen)
            }
        }
    }

    suspend fun searchSongs(query: String, limit: Int = 20): List<Song> = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("context", webRemixContext())
            .put("query", query)
        val headers = mapOf(
            "Origin" to "https://music.youtube.com",
            "X-Youtube-Client-Name" to "67",
            "X-Youtube-Client-Version" to CLIENT_VERSION
        )
        val json = postJson("${MUSIC_API}search?prettyPrint=false", body, UA_DESKTOP, headers)
            ?: return@withContext emptyList()
        val results = mutableListOf<Song>()
        collectSongs(json, results, mutableSetOf())
        results.take(limit)
    }

    suspend fun fetchQuickPicks(): List<Song> = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("context", webRemixContext())
            .put("browseId", "FEmusic_home")
        val headers = mapOf(
            "Origin" to "https://music.youtube.com",
            "X-Youtube-Client-Name" to "67",
            "X-Youtube-Client-Version" to CLIENT_VERSION
        )
        val json = postJson("${MUSIC_API}browse?prettyPrint=false", body, UA_DESKTOP, headers)
            ?: return@withContext emptyList()
        val results = mutableListOf<Song>()
        collectSongs(json, results, mutableSetOf())
        results.take(15)
    }

    suspend fun resolveStreamResult(videoId: String): StreamResult? = withContext(Dispatchers.IO) {
        data class ClientCfg(
            val url: String,
            val ua: String,
            val payload: JSONObject,
            val headers: Map<String, String>,
            val needsMusicOrigin: Boolean
        )

        val clients = listOf(
            ClientCfg(
                "${YT_API}player?prettyPrint=false",
                UA_ANDROID_VR,
                JSONObject()
                    .put("context", JSONObject().put("client", JSONObject()
                        .put("clientName", "ANDROID_VR")
                        .put("clientVersion", "1.56.21")
                        .put("androidSdkVersion", 32)
                        .put("hl", "en")
                        .put("gl", "ID")))
                    .put("videoId", videoId)
                    .put("contentCheckOk", true)
                    .put("racyCheckOk", true),
                mapOf("X-Youtube-Client-Name" to "28", "X-Youtube-Client-Version" to "1.56.21"),
                false
            ),
            ClientCfg(
                "${YT_API}player?prettyPrint=false",
                UA_ANDROID,
                JSONObject()
                    .put("context", JSONObject().put("client", JSONObject()
                        .put("clientName", "ANDROID")
                        .put("clientVersion", "19.29.37")
                        .put("androidSdkVersion", 30)
                        .put("hl", "en")
                        .put("gl", "ID")))
                    .put("videoId", videoId)
                    .put("contentCheckOk", true)
                    .put("racyCheckOk", true),
                mapOf("X-Youtube-Client-Name" to "3", "X-Youtube-Client-Version" to "19.29.37"),
                false
            ),
            ClientCfg(
                "${YT_API}player?prettyPrint=false",
                UA_IOS,
                JSONObject()
                    .put("context", JSONObject().put("client", JSONObject()
                        .put("clientName", "IOS")
                        .put("clientVersion", "20.10.4")
                        .put("deviceModel", "iPhone16,2")
                        .put("osName", "iPhone")
                        .put("osVersion", "18.3.2.21E236")
                        .put("hl", "en")
                        .put("gl", "ID")))
                    .put("videoId", videoId)
                    .put("contentCheckOk", true)
                    .put("racyCheckOk", true),
                mapOf("X-Ios-Bundle-Identifier" to "com.google.ios.youtube"),
                false
            ),
            ClientCfg(
                "${MUSIC_API}player?prettyPrint=false",
                UA_DESKTOP,
                JSONObject()
                    .put("context", webRemixContext())
                    .put("videoId", videoId)
                    .put("contentCheckOk", true)
                    .put("racyCheckOk", true),
                mapOf(
                    "Origin" to "https://music.youtube.com",
                    "X-Youtube-Client-Name" to "67",
                    "X-Youtube-Client-Version" to CLIENT_VERSION
                ),
                true
            )
        )

        for (cfg in clients) {
            val json = postJson(cfg.url, cfg.payload, cfg.ua, cfg.headers) ?: continue
            val sd = json.optJSONObject("streamingData") ?: continue
            val adaptive = sd.optJSONArray("adaptiveFormats") ?: JSONArray()
            var bestUrl: String? = null
            var bestBitrate = 0
            for (i in 0 until adaptive.length()) {
                val f = adaptive.optJSONObject(i) ?: continue
                val mime = f.optString("mimeType")
                val streamUrl = f.optString("url")
                val br = f.optInt("bitrate", 0)
                if (mime.startsWith("audio/") && streamUrl.isNotBlank() && br > bestBitrate) {
                    bestBitrate = br
                    bestUrl = streamUrl
                }
            }
            if (!bestUrl.isNullOrBlank()) {
                return@withContext StreamResult(bestUrl, cfg.ua, cfg.needsMusicOrigin)
            }
            val formats = sd.optJSONArray("formats") ?: JSONArray()
            for (i in 0 until formats.length()) {
                val f = formats.optJSONObject(i) ?: continue
                val streamUrl = f.optString("url")
                if (streamUrl.isNotBlank()) {
                    return@withContext StreamResult(streamUrl, cfg.ua, cfg.needsMusicOrigin)
                }
            }
        }
        null
    }

    suspend fun resolveAudioStream(videoId: String): String? =
        resolveStreamResult(videoId)?.url

    data class LyricLine(val text: String, val startMs: Long, val endMs: Long)
    data class LyricsResult(val synced: Boolean, val lines: List<LyricLine>, val plainText: String)

    suspend fun getSuggestions(input: String): List<String> = withContext(Dispatchers.IO) {
        if (input.isBlank()) return@withContext emptyList()
        val body = JSONObject()
            .put("context", webRemixContext())
            .put("input", input)
        val headers = mapOf(
            "Origin" to "https://music.youtube.com",
            "X-Youtube-Client-Name" to "67",
            "X-Youtube-Client-Version" to CLIENT_VERSION
        )
        val json = postJson("${MUSIC_API}music/get_search_suggestions?prettyPrint=false", body, UA_DESKTOP, headers)
            ?: return@withContext emptyList()
        val out = mutableListOf<String>()
        val contents = json.optJSONArray("contents") ?: return@withContext emptyList()
        for (i in 0 until contents.length()) {
            val items = contents.optJSONObject(i)
                ?.optJSONObject("searchSuggestionsSectionRenderer")
                ?.optJSONArray("contents") ?: continue
            for (j in 0 until items.length()) {
                val runs = items.optJSONObject(j)
                    ?.optJSONObject("searchSuggestionRenderer")
                    ?.optJSONObject("suggestion")
                    ?.optJSONArray("runs")
                val txt = parseRunsText(runs)
                if (txt.isNotBlank()) out.add(txt)
            }
        }
        out.distinct()
    }

    suspend fun fetchCharts(): List<Song> = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("context", webRemixContext())
            .put("browseId", "FEmusic_charts")
        val headers = mapOf(
            "Origin" to "https://music.youtube.com",
            "X-Youtube-Client-Name" to "67",
            "X-Youtube-Client-Version" to CLIENT_VERSION
        )
        val json = postJson("${MUSIC_API}browse?prettyPrint=false", body, UA_DESKTOP, headers)
            ?: return@withContext emptyList()
        val results = mutableListOf<Song>()
        collectSongs(json, results, mutableSetOf())
        results.take(25)
    }

    suspend fun fetchLyrics(videoId: String): LyricsResult? = withContext(Dispatchers.IO) {
        if (videoId.isBlank()) return@withContext null
        val headers = mapOf(
            "Origin" to "https://music.youtube.com",
            "X-Youtube-Client-Name" to "67",
            "X-Youtube-Client-Version" to CLIENT_VERSION
        )
        val nextBody = JSONObject()
            .put("context", webRemixContext())
            .put("videoId", videoId)
            .put("isAudioOnly", true)
        val nextJson = postJson("${MUSIC_API}next?prettyPrint=false", nextBody, UA_DESKTOP, headers)
            ?: return@withContext null
        val tabs = nextJson.optJSONObject("contents")
            ?.optJSONObject("singleColumnMusicWatchNextResultsRenderer")
            ?.optJSONObject("tabbedRenderer")
            ?.optJSONObject("watchNextTabbedResultsRenderer")
            ?.optJSONArray("tabs") ?: return@withContext null
        val lyricsBrowseId = tabs.optJSONObject(1)
            ?.optJSONObject("tabRenderer")
            ?.optJSONObject("endpoint")
            ?.optJSONObject("browseEndpoint")
            ?.optString("browseId").orEmpty()
        if (lyricsBrowseId.isBlank()) return@withContext null

        val lyrBody = JSONObject()
            .put("context", webRemixContext())
            .put("browseId", lyricsBrowseId)
        val lyrJson = postJson("${MUSIC_API}browse?prettyPrint=false", lyrBody, UA_DESKTOP, headers)
            ?: return@withContext null
        val sec = lyrJson.optJSONObject("contents")
            ?.optJSONObject("sectionListRenderer")
            ?.optJSONArray("contents")
            ?.optJSONObject(0) ?: return@withContext null

        val timed = sec.optJSONObject("musicTimedLyricsRenderer")
        if (timed != null) {
            val arr = timed.optJSONArray("timedLyricsData") ?: JSONArray()
            val lines = mutableListOf<LyricLine>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val text = obj.optString("lyricLine").trim()
                val cue = obj.optJSONObject("cueRange")
                val startMs = cue?.optString("startTimeMilliseconds")?.toLongOrNull() ?: 0L
                val endMs = cue?.optString("endTimeMilliseconds")?.toLongOrNull() ?: 0L
                if (text.isNotBlank()) lines.add(LyricLine(text, startMs, endMs))
            }
            if (lines.isNotEmpty()) {
                return@withContext LyricsResult(true, lines, lines.joinToString("\n") { it.text })
            }
        }

        val desc = sec.optJSONObject("musicDescriptionShelfRenderer")
        if (desc != null) {
            val text = parseRunsText(desc.optJSONObject("description")?.optJSONArray("runs"))
            if (text.isNotBlank()) {
                val lines = text.lines().filter { it.isNotBlank() }.map { LyricLine(it, 0L, 0L) }
                return@withContext LyricsResult(false, lines, text)
            }
        }
        null
    }
}

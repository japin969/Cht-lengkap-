package com.jayra.app.data

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.stream.StreamInfo
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

object YtMusicClient {
    private const val TAG = "YtMusicClient"
    private const val PLAYBACK_TAG = "MusicPlayback"
    private const val MUSIC_API = "https://music.youtube.com/youtubei/v1/"
    private const val YT_API = "https://www.youtube.com/youtubei/v1/"

    private const val UA_DESKTOP =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/132.0.0.0 Safari/537.36"
    private const val UA_IOS =
        "com.google.ios.youtube/20.11.3 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)"
    private const val UA_ANDROID_VR =
        "com.google.android.apps.youtube.vr.oculus/1.65.2 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
    private const val UA_ANDROID_MUSIC =
        "com.google.android.apps.youtube.music/7.34.52 (Linux; U; Android 14; en_US; Pixel 8) gzip"
    private const val UA_ANDROID =
        "com.google.android.youtube/20.11.37 (Linux; U; Android 14; en_US; Pixel 8) gzip"
    private const val UA_TV =
        "Mozilla/5.0 (ChromiumStylePlatform) Cobalt/Version"
    private const val UA_VISIONOS =
        "com.google.youtube.videocall/0.1.0 (Unknown; Unknown; Unknown)"

    private const val FALLBACK_WEB_REMIX_VERSION = "1.20260101.01.00"
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    @Volatile
    private var sessionClientVersion: String = FALLBACK_WEB_REMIX_VERSION

    @Volatile
    private var sessionVisitorData: String = ""

    @Volatile
    private var sessionInitialized: Boolean = false

    private val PIPED_INSTANCES = listOf(
        "https://pipedapi.kavin.rocks",
        "https://api.piped.private.coffee",
        "https://pipedapi.adminforge.de"
    )

    private val INVIDIOUS_INSTANCES = listOf(
        "https://inv.nadeko.net",
        "https://invidious.nerdvpn.de",
        "https://yewtu.be"
    )

    data class StreamResult(
        val url: String,
        val userAgent: String,
        val needsMusicOrigin: Boolean = false,
        val headers: Map<String, String> = emptyMap(),
        val mimeType: String? = null,
        val isHls: Boolean = false,
        val clientName: String = ""
    )

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    private val probeClient: OkHttpClient by lazy {
        client.newBuilder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    private fun logWarn(msg: String) {
        runCatching { Log.w(TAG, msg) }
    }

    private fun ensureSession() {
        if (sessionInitialized) return
        synchronized(this) {
            if (sessionInitialized) return
            var attempt = 0
            while (attempt < 2) {
                runCatching {
                    val req = Request.Builder()
                        .url("https://music.youtube.com/")
                        .header("User-Agent", UA_DESKTOP)
                        .header("Accept-Language", "id-ID,id;q=0.9,en-US;q=0.8,en;q=0.7")
                        .build()
                    probeClient.newCall(req).execute().use { res ->
                        if (res.isSuccessful) {
                            val html = res.body?.string().orEmpty()
                            Regex("\"INNERTUBE_CLIENT_VERSION\"\\s*:\\s*\"([\\d.]+)\"").find(html)
                                ?.groupValues?.getOrNull(1)
                                ?.takeIf { it.isNotBlank() }
                                ?.let { sessionClientVersion = it }
                            Regex("\"VISITOR_DATA\"\\s*:\\s*\"([^\"]+)\"").find(html)
                                ?.groupValues?.getOrNull(1)
                                ?.takeIf { it.isNotBlank() }
                                ?.let { sessionVisitorData = it }
                        }
                    }
                }.onFailure {
                    logWarn("ensureSession attempt ${attempt + 1} failed: ${it.message}")
                }
                attempt++
            }
            sessionInitialized = true
        }
    }

    private fun musicHeaders(): Map<String, String> {
        val map = mutableMapOf(
            "Origin" to "https://music.youtube.com",
            "Referer" to "https://music.youtube.com/",
            "X-Youtube-Client-Name" to "67",
            "X-Youtube-Client-Version" to sessionClientVersion
        )
        if (sessionVisitorData.isNotBlank()) {
            map["X-Goog-Visitor-Id"] = sessionVisitorData
        }
        return map
    }

    private fun webRemixContext(): JSONObject {
        val clientObj = JSONObject()
            .put("hl", "en")
            .put("gl", "ID")
            .put("clientName", "WEB_REMIX")
            .put("clientVersion", sessionClientVersion)
        if (sessionVisitorData.isNotBlank()) {
            clientObj.put("visitorData", sessionVisitorData)
        }
        return JSONObject().put("client", clientObj)
    }

    @Volatile var lastFetchError: String? = null

    private fun postJsonWithCode(
        url: String,
        body: JSONObject,
        ua: String = UA_DESKTOP,
        extraHeaders: Map<String, String> = emptyMap(),
        httpClient: OkHttpClient = client
    ): Pair<Int, JSONObject?> {
        val reqBuilder = Request.Builder()
            .url(url)
            .post(body.toString().toRequestBody(JSON_MEDIA))
            .header("User-Agent", ua)
            .header("Content-Type", "application/json")
            .header("Accept-Language", "en-US,en;q=0.9,id;q=0.8")
        extraHeaders.forEach { (k, v) -> reqBuilder.header(k, v) }
        return runCatching {
            httpClient.newCall(reqBuilder.build()).execute().use { res ->
                val txt = res.body?.string().orEmpty()
                if (!res.isSuccessful || txt.isBlank()) {
                    lastFetchError = "HTTP ${res.code}" + if (txt.isBlank()) " (kosong)" else ""
                    res.code to null
                } else {
                    res.code to JSONObject(txt)
                }
            }
        }.getOrElse { e ->
            lastFetchError = "${e.javaClass.simpleName}: ${e.message?.take(80) ?: "error"}"
            logWarn("POST $url failed: ${e.message}")
            -1 to null
        }
    }

    private fun postJson(
        url: String,
        body: JSONObject,
        ua: String = UA_DESKTOP,
        extraHeaders: Map<String, String> = emptyMap()
    ): JSONObject? = postJsonWithCode(url, body, ua, extraHeaders).second

    private fun getJson(url: String): JSONObject? {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", UA_DESKTOP)
            .header("Accept", "application/json")
            .build()
        return runCatching {
            probeClient.newCall(req).execute().use { res ->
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
        if (videoId.isBlank()) {
            videoId = renderer.optJSONObject("playlistItemData")?.optString("videoId").orEmpty()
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
            artist = artist.ifBlank { "Music" },
            duration = duration.ifBlank { "3:30" },
            coverUrl = thumb,
            audioUrl = "",
            source = "youtube"
        )
    }

    private fun parseTwoRowItem(renderer: JSONObject?): Song? {
        if (renderer == null) return null
        val videoId = renderer.optJSONObject("navigationEndpoint")
            ?.optJSONObject("watchEndpoint")
            ?.optString("videoId").orEmpty()
        if (videoId.isBlank()) return null
        val title = parseRunsText(renderer.optJSONObject("title")?.optJSONArray("runs"))
        if (title.isBlank()) return null
        val subtitle = parseRunsText(renderer.optJSONObject("subtitle")?.optJSONArray("runs"))
            .split("•").firstOrNull()?.trim().orEmpty()
        if (subtitle.equals("Episode", ignoreCase = true) || subtitle.contains("Podcast", ignoreCase = true)) return null
        val thumb = bestThumb(renderer.optJSONObject("thumbnailRenderer"))
        return Song(
            id = videoId,
            title = title,
            artist = subtitle.ifBlank { "Music" },
            duration = "3:30",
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
                if (node.has("musicTwoRowItemRenderer")) {
                    parseTwoRowItem(node.optJSONObject("musicTwoRowItemRenderer"))?.let { s ->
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
        ensureSession()
        val body = JSONObject()
            .put("context", webRemixContext())
            .put("query", query)
        val json = postJson("${MUSIC_API}search?prettyPrint=false", body, UA_DESKTOP, musicHeaders())
        if (json != null) {
            val results = mutableListOf<Song>()
            collectSongs(json, results, mutableSetOf())
            if (results.isNotEmpty()) return@withContext results.take(limit)
        }
        val encoded = URLEncoder.encode(query, "UTF-8")
        for (instance in PIPED_INSTANCES) {
            val piped = getJson("$instance/search?q=$encoded&filter=music_songs") ?: continue
            val items = piped.optJSONArray("items") ?: continue
            val fallbackSongs = mutableListOf<Song>()
            for (i in 0 until items.length()) {
                val obj = items.optJSONObject(i) ?: continue
                val url = obj.optString("url")
                val videoId = url.substringAfter("v=", "").substringBefore("&")
                val title = obj.optString("title").trim()
                if (videoId.isBlank() || title.isBlank()) continue
                val durSec = obj.optLong("duration", 210L).coerceAtLeast(0L)
                val durText = "%d:%02d".format(durSec / 60L, durSec % 60L)
                fallbackSongs.add(
                    Song(
                        id = videoId,
                        title = title,
                        artist = obj.optString("uploaderName").ifBlank { "Music" },
                        duration = durText,
                        coverUrl = obj.optString("thumbnail"),
                        audioUrl = "",
                        source = "youtube"
                    )
                )
            }
            if (fallbackSongs.isNotEmpty()) return@withContext fallbackSongs.take(limit)
        }
        emptyList()
    }

    suspend fun fetchQuickPicks(): List<Song> = withContext(Dispatchers.IO) {
        lastFetchError = null
        ensureSession()
        val body = JSONObject()
            .put("context", webRemixContext())
            .put("browseId", "FEmusic_home")
        val json = postJson("${MUSIC_API}browse?prettyPrint=false", body, UA_DESKTOP, musicHeaders())
        if (json != null) {
            val results = mutableListOf<Song>()
            collectSongs(json, results, mutableSetOf())
            if (results.isNotEmpty()) return@withContext results.take(16)
        }
        val charts = fetchCharts()
        if (charts.isNotEmpty()) return@withContext charts.take(16)
        searchSongs("Indonesia top hits", 16)
    }

    private fun normalizeMimeType(rawMime: String): String {
        val base = rawMime.substringBefore(";").trim().lowercase()
        return base
    }

    private fun isStreamReachable(candidate: StreamResult): Boolean {
        val reqBuilder = Request.Builder()
            .url(candidate.url)
            .get()
            .header("User-Agent", candidate.userAgent)
            .header("Range", "bytes=0-1")
        candidate.headers.forEach { (k, v) -> reqBuilder.header(k, v) }
        return runCatching {
            probeClient.newCall(reqBuilder.build()).execute().use { res ->
                val ok = res.code in 200..299 || res.code == 302 || res.code == 301
                if (!ok) {
                    logWarn("Probe rejected [${candidate.clientName}] HTTP ${res.code} (${candidate.mimeType ?: "unknown"})")
                }
                ok
            }
        }.getOrElse { e ->
            logWarn("Probe error [${candidate.clientName}]: ${e.message}")
            false
        }
    }

    private fun extractCandidatesFromPlayerJson(
        json: JSONObject,
        clientName: String,
        ua: String,
        headers: Map<String, String>,
        needsMusicOrigin: Boolean
    ): Pair<List<StreamResult>, String?> {
        val playability = json.optJSONObject("playabilityStatus")
        val status = playability?.optString("status").orEmpty()
        val reason = playability?.optString("reason")?.takeIf { it.isNotBlank() }

        if (status.isNotBlank() && status != "OK") {
            logWarn("Client $clientName unplayable: $status — $reason")
            return emptyList<StreamResult>() to (reason ?: status)
        }

        val sd = json.optJSONObject("streamingData") ?: return emptyList<StreamResult>() to "NO_STREAMING_DATA"
        val out = mutableListOf<StreamResult>()

        val adaptive = sd.optJSONArray("adaptiveFormats") ?: JSONArray()
        val audioMp4 = mutableListOf<Pair<Int, StreamResult>>()
        val audioOther = mutableListOf<Pair<Int, StreamResult>>()

        for (i in 0 until adaptive.length()) {
            val f = adaptive.optJSONObject(i) ?: continue
            val rawMime = f.optString("mimeType")
            val mime = normalizeMimeType(rawMime)
            if (!mime.startsWith("audio/")) continue
            val streamUrl = f.optString("url")
            if (streamUrl.isBlank()) continue
            val bitrate = f.optInt("bitrate", 0)
            val candidate = StreamResult(
                url = streamUrl,
                userAgent = ua,
                needsMusicOrigin = needsMusicOrigin,
                headers = headers,
                mimeType = mime,
                isHls = false,
                clientName = clientName
            )
            if (mime == "audio/mp4") {
                audioMp4.add(bitrate to candidate)
            } else {
                audioOther.add(bitrate to candidate)
            }
        }

        fun List<Pair<Int, StreamResult>>.sortedForPlayback(): List<StreamResult> {
            return sortedByDescending { (br, _) ->
                when {
                    br > 200_000 -> 1_500_000 + br
                    br in 96_000..200_000 -> 1_000_000 + br
                    else -> br
                }
            }.map { it.second }
        }

        out.addAll(audioMp4.sortedForPlayback().take(2))
        out.addAll(audioOther.sortedForPlayback().take(2))

        val hlsUrl = sd.optString("hlsManifestUrl")
        if (hlsUrl.isNotBlank()) {
            out.add(
                StreamResult(
                    url = hlsUrl,
                    userAgent = ua,
                    needsMusicOrigin = needsMusicOrigin,
                    headers = headers,
                    mimeType = "application/x-mpegURL",
                    isHls = true,
                    clientName = "${clientName}_HLS"
                )
            )
        }

        val formats = sd.optJSONArray("formats") ?: JSONArray()
        for (i in 0 until formats.length()) {
            val f = formats.optJSONObject(i) ?: continue
            val streamUrl = f.optString("url")
            if (streamUrl.isBlank()) continue
            val mime = normalizeMimeType(f.optString("mimeType")).ifBlank { "video/mp4" }
            out.add(
                StreamResult(
                    url = streamUrl,
                    userAgent = ua,
                    needsMusicOrigin = needsMusicOrigin,
                    headers = headers,
                    mimeType = mime,
                    isHls = false,
                    clientName = "${clientName}_MUXED"
                )
            )
            break
        }

        return out to null
    }

    /**
     * Resolve stream candidates using NewPipeExtractor.
     * NewPipeExtractor handles poToken/cipher/redirects automatically for YouTube
     * audio-only streams and is the most stable path for YouTube Music.
     * URLs returned by NewPipeExtractor are freshly generated and not cached,
     * so they won't expire before playback.
     */
    private suspend fun resolveFromNewPipe(videoId: String): List<StreamResult> = withContext(Dispatchers.IO) {
        val out = mutableListOf<StreamResult>()
        runCatching {
            val url = if (videoId.startsWith("http")) videoId else "youtube:$videoId"
            val service = NewPipe.getServiceByUrl(url)
            val linkHandler = service.getStreamLHFactory().fromId(videoId)
            val extractor = service.getStreamExtractor(linkHandler)
            extractor.fetchPage()
            val audioStreams = extractor.getAudioStreams().sortedByDescending { it.bitrate }
            for (s in audioStreams) {
                val streamUrl = s.url ?: ""
                if (streamUrl.isBlank()) continue
                val mime = (s.format?.mimeType) ?: "audio/mp4"
                out.add(
                    StreamResult(
                        url = streamUrl,
                        userAgent = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36",
                        needsMusicOrigin = false,
                        headers = emptyMap(),
                        mimeType = mime,
                        isHls = false,
                        clientName = "NEWPIKE"
                    )
                )
            }
            // HLS manifest
            val hlsUrl = try {
                extractor.getHlsUrl()
            } catch (e: Exception) {
                ""
            }
            if (hlsUrl.isNotBlank()) {
                out.add(
                    StreamResult(
                        url = hlsUrl,
                        userAgent = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36",
                        needsMusicOrigin = false,
                        headers = emptyMap(),
                        mimeType = "application/x-mpegURL",
                        isHls = true,
                        clientName = "NEWPIKE_HLS"
                    )
                )
            }
        }.onFailure {
            Log.w(PLAYBACK_TAG, "NewPipeExtractor resolve failed for $videoId: ${it.message}")
        }
        Log.d(PLAYBACK_TAG, "NewPipeExtractor resolve for $videoId: ${out.size} candidates")
        out
    }

    private fun resolveFromPiped(videoId: String): List<StreamResult> {
        val out = mutableListOf<StreamResult>()
        for (instance in PIPED_INSTANCES) {
            val json = getJson("$instance/streams/$videoId") ?: continue
            val audioStreams = json.optJSONArray("audioStreams") ?: JSONArray()
            val m4a = mutableListOf<Pair<Int, StreamResult>>()
            val other = mutableListOf<Pair<Int, StreamResult>>()
            for (i in 0 until audioStreams.length()) {
                val s = audioStreams.optJSONObject(i) ?: continue
                val url = s.optString("url")
                if (url.isBlank()) continue
                val mime = normalizeMimeType(s.optString("mimeType")).ifBlank { "audio/mp4" }
                val br = s.optInt("bitrate", 0)
                val cand = StreamResult(
                    url = url,
                    userAgent = UA_DESKTOP,
                    needsMusicOrigin = false,
                    headers = emptyMap(),
                    mimeType = mime,
                    isHls = false,
                    clientName = "PIPED"
                )
                if (mime == "audio/mp4" || mime.contains("m4a")) m4a.add(br to cand)
                else other.add(br to cand)
            }
            out.addAll(m4a.sortedByDescending { it.first }.take(2).map { it.second })
            out.addAll(other.sortedByDescending { it.first }.take(1).map { it.second })
            val hls = json.optString("hls")
            if (hls.isNotBlank()) {
                out.add(
                    StreamResult(
                        url = hls,
                        userAgent = UA_DESKTOP,
                        needsMusicOrigin = false,
                        headers = emptyMap(),
                        mimeType = "application/x-mpegURL",
                        isHls = true,
                        clientName = "PIPED_HLS"
                    )
                )
            }
            if (out.isNotEmpty()) break
        }
        return out
    }

    private fun resolveFromInvidious(videoId: String): List<StreamResult> {
        val out = mutableListOf<StreamResult>()
        for (instance in INVIDIOUS_INSTANCES) {
            val json = getJson("$instance/api/v1/videos/$videoId") ?: continue
            val adaptive = json.optJSONArray("adaptiveFormats") ?: JSONArray()
            for (i in 0 until adaptive.length()) {
                val f = adaptive.optJSONObject(i) ?: continue
                val rawType = f.optString("type")
                val mime = normalizeMimeType(rawType)
                if (!mime.startsWith("audio/")) continue
                val url = f.optString("url")
                if (url.isBlank()) continue
                out.add(
                    StreamResult(
                        url = url,
                        userAgent = UA_DESKTOP,
                        needsMusicOrigin = false,
                        headers = emptyMap(),
                        mimeType = mime,
                        isHls = false,
                        clientName = "INVIDIOUS"
                    )
                )
                if (out.size >= 2) break
            }
            if (out.isNotEmpty()) break
        }
        return out
    }

    suspend fun resolveStreamCandidates(videoId: String): Pair<List<StreamResult>, String?> =
        withContext(Dispatchers.IO) {
            ensureSession()
            val verified = mutableListOf<StreamResult>()
            val seenUrls = mutableSetOf<String>()
            var lastReason: String? = null

            // Priority 1: NewPipeExtractor (handles poToken/cipher/redirects automatically for YT Music)
            val newPipeCands = resolveFromNewPipe(videoId)
            Log.d(PLAYBACK_TAG, "NewPipeExtractor for $videoId: ${newPipeCands.size} raw candidates")
            for (cand in newPipeCands) {
                if (seenUrls.add(cand.url) && isStreamReachable(cand)) {
                    verified.add(cand)
                    if (verified.size >= 2) {
                        Log.d(PLAYBACK_TAG, "NewPipeExtractor verified ${verified.size} for $videoId")
                        return@withContext verified to null
                    }
                }
            }
            if (verified.isNotEmpty()) {
                Log.d(PLAYBACK_TAG, "NewPipeExtractor path succeeded for $videoId: ${verified.size} verified candidates")
                return@withContext verified to null
            }
            lastReason = "NewPipeExtractor failed"

            data class ClientCfg(
                val name: String,
                val url: String,
                val ua: String,
                val payload: JSONObject,
                val headers: Map<String, String>,
                val needsMusicOrigin: Boolean
            )

            val visitorHeader = if (sessionVisitorData.isNotBlank()) {
                mapOf("X-Goog-Visitor-Id" to sessionVisitorData)
            } else emptyMap()

            val clients = listOf(
                ClientCfg(
                    "VISIONOS",
                    "${YT_API}player?prettyPrint=false",
                    UA_VISIONOS,
                    JSONObject()
                        .put("context", JSONObject().put("client", JSONObject()
                            .put("clientName", "VISIONOS")
                            .put("clientVersion", "0.1")
                            .put("clientId", "101")
                            .put("hl", "en")
                            .put("gl", "ID")))
                        .put("videoId", videoId)
                        .put("contentCheckOk", true)
                        .put("racyCheckOk", true),
                    mapOf(
                        "X-Youtube-Client-Name" to "55",
                        "X-Youtube-Client-Version" to "0.1",
                        "X-Youtube-Client-Id" to "101",
                        "Origin" to "https://music.youtube.com",
                        "Referer" to "https://music.youtube.com/"
                    ) + visitorHeader,
                    true
                ),
                ClientCfg(
                    "IOS",
                    "${YT_API}player?prettyPrint=false",
                    UA_IOS,
                    JSONObject()
                        .put("context", JSONObject().put("client", JSONObject()
                            .put("clientName", "IOS")
                            .put("clientVersion", "20.11.3")
                            .put("deviceMake", "Apple")
                            .put("deviceModel", "iPhone16,2")
                            .put("osName", "iPhone")
                            .put("osVersion", "18.3.2.21E236")
                            .put("hl", "en")
                            .put("gl", "ID")))
                        .put("videoId", videoId)
                        .put("contentCheckOk", true)
                        .put("racyCheckOk", true),
                    mapOf(
                        "X-Ios-Bundle-Identifier" to "com.google.ios.youtube",
                        "X-Youtube-Client-Name" to "5",
                        "X-Youtube-Client-Version" to "20.11.3"
                    ) + visitorHeader,
                    false
                ),
                ClientCfg(
                    "ANDROID_MUSIC",
                    "${MUSIC_API}player?prettyPrint=false",
                    UA_ANDROID_MUSIC,
                    JSONObject()
                        .put("context", JSONObject().put("client", JSONObject()
                            .put("clientName", "ANDROID_MUSIC")
                            .put("clientVersion", "7.34.52")
                            .put("androidSdkVersion", 34)
                            .put("osName", "Android")
                            .put("osVersion", "14")
                            .put("hl", "en")
                            .put("gl", "ID")))
                        .put("videoId", videoId)
                        .put("contentCheckOk", true)
                        .put("racyCheckOk", true),
                    mapOf(
                        "X-Youtube-Client-Name" to "21",
                        "X-Youtube-Client-Version" to "7.34.52",
                        "X-Goog-Api-Format-Version" to "2"
                    ) + visitorHeader,
                    true
                ),
                ClientCfg(
                    "ANDROID_VR",
                    "${YT_API}player?prettyPrint=false",
                    UA_ANDROID_VR,
                    JSONObject()
                        .put("context", JSONObject().put("client", JSONObject()
                            .put("clientName", "ANDROID_VR")
                            .put("clientVersion", "1.65.2")
                            .put("deviceMake", "Oculus")
                            .put("deviceModel", "Quest 3")
                            .put("osName", "Android")
                            .put("osVersion", "12L")
                            .put("androidSdkVersion", 32)
                            .put("hl", "en")
                            .put("gl", "ID")))
                        .put("videoId", videoId)
                        .put("contentCheckOk", true)
                        .put("racyCheckOk", true),
                    mapOf(
                        "X-Youtube-Client-Name" to "28",
                        "X-Youtube-Client-Version" to "1.65.2",
                        "X-Goog-Api-Format-Version" to "2"
                    ) + visitorHeader,
                    false
                ),
                ClientCfg(
                    "ANDROID",
                    "${YT_API}player?prettyPrint=false",
                    UA_ANDROID,
                    JSONObject()
                        .put("context", JSONObject().put("client", JSONObject()
                            .put("clientName", "ANDROID")
                            .put("clientVersion", "20.11.37")
                            .put("androidSdkVersion", 34)
                            .put("osName", "Android")
                            .put("osVersion", "14")
                            .put("hl", "en")
                            .put("gl", "ID")))
                        .put("videoId", videoId)
                        .put("contentCheckOk", true)
                        .put("racyCheckOk", true),
                    mapOf(
                        "X-Youtube-Client-Name" to "3",
                        "X-Youtube-Client-Version" to "20.11.37",
                        "X-Goog-Api-Format-Version" to "2"
                    ) + visitorHeader,
                    false
                ),
                ClientCfg(
                    "TV_EMBED",
                    "${YT_API}player?prettyPrint=false",
                    UA_TV,
                    JSONObject()
                        .put("context", JSONObject()
                            .put("client", JSONObject()
                                .put("clientName", "TVHTML5_SIMPLY_EMBEDDED_PLAYER")
                                .put("clientVersion", "2.0")
                                .put("hl", "en")
                                .put("gl", "ID"))
                            .put("thirdParty", JSONObject()
                                .put("embedUrl", "https://www.youtube.com/")))
                        .put("videoId", videoId)
                        .put("contentCheckOk", true)
                        .put("racyCheckOk", true),
                    mapOf(
                        "X-Youtube-Client-Name" to "85",
                        "X-Youtube-Client-Version" to "2.0",
                        "Origin" to "https://www.youtube.com",
                        "Referer" to "https://www.youtube.com/"
                    ) + visitorHeader,
                    false
                ),
                ClientCfg(
                    "WEB_REMIX",
                    "${MUSIC_API}player?prettyPrint=false",
                    UA_DESKTOP,
                    JSONObject()
                        .put("context", webRemixContext())
                        .put("videoId", videoId)
                        .put("contentCheckOk", true)
                        .put("racyCheckOk", true),
                    musicHeaders(),
                    true
                )
            )

            for (cfg in clients) {
                val (code, json) = postJsonWithCode(cfg.url, cfg.payload, cfg.ua, cfg.headers)
                if (json == null) {
                    lastReason = if (code > 0) "HTTP $code (${cfg.name})" else "Koneksi gagal (${cfg.name})"
                    continue
                }
                val streamHeaders = if (cfg.needsMusicOrigin) {
                    mapOf(
                        "Origin" to "https://music.youtube.com",
                        "Referer" to "https://music.youtube.com/"
                    )
                } else emptyMap()

                val (rawCandidates, reason) = extractCandidatesFromPlayerJson(
                    json = json,
                    clientName = cfg.name,
                    ua = cfg.ua,
                    headers = streamHeaders,
                    needsMusicOrigin = cfg.needsMusicOrigin
                )
                if (reason != null) lastReason = reason

                for (cand in rawCandidates) {
                    if (!seenUrls.add(cand.url)) continue
                    if (isStreamReachable(cand)) {
                        verified.add(cand)
                        if (verified.size >= 2) {
                            return@withContext verified to null
                        }
                    }
                }
            }

            if (verified.isNotEmpty()) {
                return@withContext verified to null
            }

            val piped = resolveFromPiped(videoId)
            for (cand in piped) {
                if (seenUrls.add(cand.url) && isStreamReachable(cand)) {
                    verified.add(cand)
                    if (verified.size >= 2) return@withContext verified to null
                }
            }

            val invidious = resolveFromInvidious(videoId)
            for (cand in invidious) {
                if (seenUrls.add(cand.url) && isStreamReachable(cand)) {
                    verified.add(cand)
                    if (verified.size >= 2) return@withContext verified to null
                }
            }

            verified to (lastReason ?: "Server audio tidak merespons")
        }

    suspend fun resolveStreamResult(videoId: String): StreamResult? =
        resolveStreamCandidates(videoId).first.firstOrNull()

    suspend fun resolveAudioStream(videoId: String): String? =
        resolveStreamResult(videoId)?.url

    data class LyricLine(val text: String, val startMs: Long, val endMs: Long)
    data class LyricsResult(val synced: Boolean, val lines: List<LyricLine>, val plainText: String)

    suspend fun getSuggestions(input: String): List<String> = withContext(Dispatchers.IO) {
        if (input.isBlank()) return@withContext emptyList()
        ensureSession()
        val body = JSONObject()
            .put("context", webRemixContext())
            .put("input", input)
        val json = postJson("${MUSIC_API}music/get_search_suggestions?prettyPrint=false", body, UA_DESKTOP, musicHeaders())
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
        ensureSession()
        val body = JSONObject()
            .put("context", webRemixContext())
            .put("browseId", "FEmusic_charts")
        val json = postJson("${MUSIC_API}browse?prettyPrint=false", body, UA_DESKTOP, musicHeaders())
            ?: return@withContext emptyList()
        val results = mutableListOf<Song>()
        collectSongs(json, results, mutableSetOf())
        results.take(25)
    }

    private fun cleanQueryPart(raw: String): String = raw
        .replace(Regex("\\s*\\([^)]*(live|feat|ft\\.|official|video|audio|lyric|remix|ver\\.|version|remaster|acoustic|session)[^)]*\\)", RegexOption.IGNORE_CASE), "")
        .replace(Regex("\\s*\\[[^]]*\\]"), "")
        .replace(Regex("\\s+"), " ")
        .trim()

    private fun parseLrcLines(lrc: String): List<LyricLine> {
        val out = mutableListOf<LyricLine>()
        val re = Regex("^\\[(\\d{1,2}):(\\d{2})(?:\\.(\\d{1,3}))?\\]\\s*(.*)$")
        for (raw in lrc.lines()) {
            val m = re.matchEntire(raw.trim()) ?: continue
            val min = m.groupValues[1].toLongOrNull() ?: 0L
            val sec = m.groupValues[2].toLongOrNull() ?: 0L
            val fracRaw = m.groupValues[3]
            val ms = when (fracRaw.length) {
                3 -> fracRaw.toLongOrNull() ?: 0L
                2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                else -> 0L
            }
            val text = m.groupValues[4].trim()
            if (text.isNotBlank()) out.add(LyricLine(text, (min * 60_000L) + (sec * 1_000L) + ms, 0L))
        }
        return out
    }

    private fun fetchLrcLibLyrics(title: String, artist: String): LyricsResult? {
        val cleanTitle = cleanQueryPart(title).ifBlank { title.trim() }
        val cleanArtist = cleanQueryPart(artist).ifBlank { artist.trim() }
        if (cleanTitle.isBlank()) return null

        val qTitle = java.net.URLEncoder.encode(cleanTitle, "UTF-8")
        val qArtist = java.net.URLEncoder.encode(cleanArtist, "UTF-8")
        val urls = listOf(
            "https://lrclib.net/api/get?track_name=$qTitle&artist_name=$qArtist",
            "https://lrclib.net/api/search?track_name=$qTitle&artist_name=$qArtist",
            "https://lrclib.net/api/search?q=$qTitle"
        )

        for (u in urls) {
            val obj: JSONObject = runCatching {
                val req = Request.Builder()
                    .url(u)
                    .get()
                    .header("User-Agent", "JayraMusic/1.0 (Android)")
                    .build()
                client.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) return@use null
                    val body = res.body?.string().orEmpty()
                    if (body.isBlank()) return@use null
                    val trimmed = body.trim()
                    if (trimmed.startsWith("[")) {
                        val arr = JSONArray(trimmed)
                        if (arr.length() == 0) null else arr.optJSONObject(0)
                    } else {
                        JSONObject(trimmed)
                    }
                }
            }.getOrNull() ?: continue

            val synced = obj.optString("syncedLyrics").trim()
            if (synced.isNotBlank() && synced != "null") {
                val lines = parseLrcLines(synced)
                if (lines.isNotEmpty()) {
                    return LyricsResult(true, lines, lines.joinToString("\n") { it.text })
                }
            }
            val plain = obj.optString("plainLyrics").trim()
            if (plain.isNotBlank() && plain != "null") {
                val lines = plain.lines().map { it.trim() }.filter { it.isNotBlank() }.map { LyricLine(it, 0L, 0L) }
                if (lines.isNotEmpty()) {
                    return LyricsResult(false, lines, plain)
                }
            }
        }
        return null
    }

    suspend fun fetchLyrics(videoId: String, title: String = "", artist: String = ""): LyricsResult? = withContext(Dispatchers.IO) {
        if (videoId.isNotBlank()) {
            val headers = mapOf(
                "Origin" to "https://music.youtube.com",
                "X-Youtube-Client-Name" to "67",
                "X-Youtube-Client-Version" to "1.20241118.01.00"
            )
            val nextBody = JSONObject()
                .put("context", webRemixContext())
                .put("videoId", videoId)
                .put("isAudioOnly", true)
            val nextJson = postJson("${MUSIC_API}next?prettyPrint=false", nextBody, UA_DESKTOP, headers)
            val tabs = nextJson?.optJSONObject("contents")
                ?.optJSONObject("singleColumnMusicWatchNextResultsRenderer")
                ?.optJSONObject("tabbedRenderer")
                ?.optJSONObject("watchNextTabbedResultsRenderer")
                ?.optJSONArray("tabs")

            if (tabs != null) {
                var lyricsBrowseId = ""
                for (i in 0 until tabs.length()) {
                    val tr = tabs.optJSONObject(i)?.optJSONObject("tabRenderer") ?: continue
                    val tabTitle = tr.optString("title").lowercase()
                    val bId = tr.optJSONObject("endpoint")?.optJSONObject("browseEndpoint")?.optString("browseId").orEmpty()
                    if (bId.isNotBlank() && (tabTitle.contains("lyric") || tabTitle.contains("lirik") || i == 1)) {
                        lyricsBrowseId = bId
                        if (tabTitle.contains("lyric") || tabTitle.contains("lirik")) break
                    }
                }
                if (lyricsBrowseId.isNotBlank()) {
                    val lyrBody = JSONObject()
                        .put("context", webRemixContext())
                        .put("browseId", lyricsBrowseId)
                    val lyrJson = postJson("${MUSIC_API}browse?prettyPrint=false", lyrBody, UA_DESKTOP, headers)
                    val sec = lyrJson?.optJSONObject("contents")
                        ?.optJSONObject("sectionListRenderer")
                        ?.optJSONArray("contents")
                        ?.optJSONObject(0)

                    val timed = sec?.optJSONObject("musicTimedLyricsRenderer")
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

                    val desc = sec?.optJSONObject("musicDescriptionShelfRenderer")
                    if (desc != null) {
                        val text = parseRunsText(desc.optJSONObject("description")?.optJSONArray("runs"))
                        if (text.isNotBlank()) {
                            val lines = text.lines().filter { it.isNotBlank() }.map { LyricLine(it, 0L, 0L) }
                            return@withContext LyricsResult(false, lines, text)
                        }
                    }
                }
            }
        }
        // Fallback: LRCLIB (synced / plain)
        if (title.isNotBlank()) {
            return@withContext fetchLrcLibLyrics(title, artist)
        }
        null
    }
}

package com.jayra.app.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Headers
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/** Immutable data mirrored from the Node Vamz Pinterest scraper. */
data class PinterestUser(
    val id: String = "",
    val username: String = "",
    val fullName: String = "",
    val avatar: String = "",
    val followers: Int = 0,
    val url: String = "",
    val bio: String = "",
    val pinCount: Int = 0,
    val boardCount: Int = 0
)

data class PinterestBoard(
    val id: String = "",
    val name: String = "",
    val url: String = "",
    val pinCount: Int = 0,
    val cover: String = "",
    val owner: PinterestUser? = null
)

data class PinterestVideo(
    val quality: String = "",
    val url: String = "",
    val width: Int = 0,
    val height: Int = 0,
    val durationSeconds: Int = 0,
    val thumbnail: String = "",
    val format: String = "mp4"
)

data class PinterestCarouselItem(
    val id: String = "",
    val title: String = "",
    val description: String = "",
    val image: String = "",
    val link: String = ""
)

data class PinterestPin(
    val id: String = "",
    val type: String = "image",
    val mediaType: String = "image",
    val title: String = "",
    val description: String = "",
    val altText: String = "",
    val url: String = "",
    val link: String = "",
    val domain: String = "",
    val createdAt: String = "",
    val reactions: Int = 0,
    val image: String = "",
    val imageWidth: Int = 0,
    val imageHeight: Int = 0,
    val images: Map<String, String> = emptyMap(),
    val videos: List<PinterestVideo> = emptyList(),
    val carouselItems: List<PinterestCarouselItem> = emptyList(),
    val storyPages: List<String> = emptyList(),
    val downloadUrl: String = "",
    val downloadFormat: String = "",
    val pinner: PinterestUser? = null,
    val board: PinterestBoard? = null
)

data class PinterestSearchPage(
    val items: List<PinterestPin> = emptyList(),
    val bookmark: String = ""
)

data class PinterestStalkResult(
    val user: PinterestUser,
    val pins: List<PinterestPin> = emptyList()
)

data class PinterestLensItem(
    val title: String = "",
    val pageUrl: String = "",
    val imageUrl: String = "",
    val source: String = ""
)

data class PinterestVerifyResult(
    val contentType: String = "",
    val size: Long = 0L,
    val verified: Boolean = false
)

class PinterestException(message: String, val httpCode: Int? = null) : IOException(message)

/**
 * Kotlin migration of the Node Vamz Pinterest scraper.
 * Uses Pinterest's verified BaseSearchResource/get/ contract:
 * - scope="pins" (handler www/search/pins.js) for all/images
 * - scope="videos" (handler www/search/videos.js) for videos
 * - bookmarks as a JSON array ([...] instead of "")
 * - Chrome 131 UA, X-Pinterest-AppState: active, X-CSRFToken, Cookie, Referer
 * - Reads bookmark from resource_response.bookmark
 */
class PinterestRepository(
    private val httpClient: OkHttpClient = defaultClient(),
    private val baseUrl: String = BASE,
    private val uguuUploadUrl: String = UGUU_UPLOAD_URL,
    private val bingSearchUrl: String = BING_SEARCH_URL
) {
    private val moshi = Moshi.Builder().build()
    private val mapType = Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
    private val mapAdapter = moshi.adapter<Map<String, Any?>>(mapType)

    @Volatile private var cachedCookie: String? = null
    @Volatile private var cachedCsrf: String? = null

    /** Exposed for unit tests inspecting captured session state. */
    fun currentSessionCsrf(): String? = cachedCsrf
    fun currentSessionCookie(): String? = cachedCookie

    fun clearSession() {
        cachedCookie = null
        cachedCsrf = null
    }

    companion object {
        const val SOURCE = "https://whatsapp.com/channel/0029Vb8SClgHQbRwhvyMDo0m"
        const val BASE = "https://www.pinterest.com"
        const val UGUU_UPLOAD_URL = "https://uguu.se/upload"
        const val BING_SEARCH_URL = "https://www.bing.com/images/search"
        const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        const val ACCEPT_LANGUAGE = "id-ID,id;q=0.9,en;q=0.8"
        const val ACCEPT_JSON = "application/json, text/javascript, */*, q=0.01"
        const val FEATURE = "base_search"

        val HEAD: Headers = Headers.Builder()
            .add("User-Agent", USER_AGENT)
            .add("Accept-Language", ACCEPT_LANGUAGE)
            .add("Referer", "$BASE/")
            .build()

        private val RETRY_CODES = setOf(429, 502, 503, 504)
        private val PIN_ID_REGEX = Regex("(?:/pin/|/pin/|^)(\\d{10,})")
        private val ANY_LONG_DIGITS = Regex("(\\d{10,})")
        private val M3U8_BANDWIDTH_REGEX = Regex("BANDWIDTH=(\\d+)")
        private val BING_M_REGEX = Regex("""m="(\{[^"]+\})"""")
        private val JSON_FIELD_REGEX_MURL = Regex(""""murl":"([^"]+)"""")
        private val JSON_FIELD_REGEX_PURL = Regex(""""purl":"([^"]+)"""")
        private val JSON_FIELD_REGEX_T = Regex(""""t":"([^"]*)"""")

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .callTimeout(45, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

        /** trim + collapse whitespace */
        fun clean(value: Any?): String = value?.toString().orEmpty()
            .replace(Regex("\\s+"), " ")
            .trim()

        /** Base64 decode that also works on old Android API levels (pure Kotlin). */
        fun decodeBase64(input: String): ByteArray {
            val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
            val cleaned = input.trim().replace("=", "").replace(Regex("\\s+"), "")
            val out = ArrayList<Byte>(cleaned.length * 3 / 4)
            var buffer = 0
            var bits = 0
            for (ch in cleaned) {
                val idx = alphabet.indexOf(ch)
                if (idx < 0) continue
                buffer = (buffer shl 6) or idx
                bits += 6
                if (bits >= 8) {
                    bits -= 8
                    out.add(((buffer shr bits) and 0xFF).toByte())
                }
            }
            return out.toByteArray()
        }

        fun fnv1a(text: String): Long {
            var hash = 0x811C9DC5L
            for (b in text.toByteArray(Charsets.UTF_8)) {
                hash = hash xor (b.toLong() and 0xFFL)
                hash = (hash * 0x01000193L) and 0xFFFFFFFFL
            }
            return hash
        }

        fun decodeCreator(
            a7_0: String,
            a7_1: String,
            c9_0: String,
            c9_1: String,
            b3: Int,
            feature: String = FEATURE
        ): String {
            return try {
                val head = decodeBase64(a7_0)
                val tail = decodeBase64(a7_1)
                val mask = decodeBase64(c9_0)
                val combined = ByteArray(head.size + tail.size) { i ->
                    if (i < head.size) head[i] else tail[i - head.size]
                }
                val decoded = ByteArray(combined.size) { i ->
                    val baseChar = BASE[i % BASE.length].code
                    val maskChar = if (mask.isNotEmpty()) mask[i % mask.size].toInt() else 0
                    (combined[i].toInt() xor b3 xor baseChar xor maskChar).toByte()
                }
                val text = String(decoded, Charsets.UTF_8)
                val hash = fnv1a("$text|$BASE|${HEAD["Referer"].orEmpty()}|$feature").toString()
                if (c9_1.isNotBlank() && hash == c9_1) text else text
            } catch (_: Throwable) {
                ""
            }
        }

        /**
         * Builds the full header set matching the verified Node Vamz scraper.
         */
        fun getHeaders(
            handler: String,
            sourceUrl: String,
            csrf: String,
            cookie: String,
            base: String = BASE
        ): Headers {
            val cleanBase = base.trimEnd('/')
            val normalizedSource = if (sourceUrl.startsWith("/")) sourceUrl else "/$sourceUrl"
            return Headers.Builder()
                .add("User-Agent", USER_AGENT)
                .add("Accept", ACCEPT_JSON)
                .add("Accept-Language", ACCEPT_LANGUAGE)
                .add("X-Requested-With", "XMLHttpRequest")
                .add("X-CSRFToken", csrf)
                .add("X-Pinterest-AppState", "active")
                .add("X-Pinterest-PWS-Handler", handler)
                .add("Referer", "$cleanBase$normalizedSource")
                .apply {
                    if (cookie.isNotBlank()) add("Cookie", cookie)
                }
                .build()
        }

        /** Extracts a numeric pin id from digits, a pin URL, or a resolved pin.it URL. */
        fun extractPinId(input: String, resolvedUrl: String? = null): String? {
            val raw = input.trim()
            if (raw.isEmpty()) return null
            if (Regex("^\\d{10,}$").matches(raw)) return raw
            val target = listOfNotNull(raw, resolvedUrl).joinToString(" ")
            PIN_ID_REGEX.find(target)?.groupValues?.getOrNull(1)?.let { return it }
            return ANY_LONG_DIGITS.find(target)?.groupValues?.getOrNull(1)
        }

        /** Base64 node_id is shaped "board:<id>"; fall back to plain id. */
        fun decodeBoardId(nodeId: String?, fallback: String): String {
            if (nodeId.isNullOrBlank()) return fallback
            val decoded = runCatching { String(decodeBase64(nodeId), Charsets.UTF_8) }.getOrDefault("")
            val part = decoded.split(':').getOrNull(1)?.trim().orEmpty()
            return part.ifBlank { fallback }
        }

        /**
         * Resolves a relative URI against an HLS playlist URL (pure JVM).
         */
        fun resolvePlaylistEntry(playlistUrl: String, entry: String): String {
            val trimmed = entry.trim()
            if (trimmed.isEmpty()) return ""
            if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) return trimmed
            val basePrefix = playlistUrl.substringBefore('?').substringBeforeLast('/')
            return "$basePrefix/${trimmed.removePrefix("/")}"
        }

        /**
         * Parses an HLS master playlist and picks the highest-bandwidth sub-playlist URL.
         */
        fun pickBestSubPlaylist(masterContent: String, masterUrl: String): String? {
            val lines = masterContent.lines().map { it.trim() }.filter { it.isNotEmpty() }
            var bestBandwidth = -1
            var bestUrl: String? = null
            var i = 0
            while (i < lines.size) {
                val line = lines[i]
                if (line.startsWith("#EXT-X-STREAM-INF")) {
                    val bw = M3U8_BANDWIDTH_REGEX.find(line)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                    val next = lines.getOrNull(i + 1)
                    if (!next.isNullOrBlank() && !next.startsWith("#")) {
                        if (bw >= bestBandwidth) {
                            bestBandwidth = bw
                            bestUrl = resolvePlaylistEntry(masterUrl, next)
                        }
                        i += 2
                        continue
                    }
                }
                i++
            }
            if (bestUrl != null) return bestUrl
            return lines.firstOrNull { !it.startsWith("#") && it.contains(".m3u8", ignoreCase = true) }
                ?.let { resolvePlaylistEntry(masterUrl, it) }
        }

        /**
         * Extracts the direct .cmfv (or .mp4) media URL from an HLS sub-playlist.
         */
        fun extractDirectMediaFromSubPlaylist(subContent: String, subUrl: String): String? {
            val lines = subContent.lines().map { it.trim() }.filter { it.isNotEmpty() }
            // Check #EXT-X-MAP:URI="..." first (Pinterest fMP4 .cmfv init/full file)
            for (line in lines) {
                if (line.startsWith("#EXT-X-MAP:", ignoreCase = true)) {
                    val uri = Regex("""URI="([^"]+)"""").find(line)?.groupValues?.getOrNull(1)
                    if (!uri.isNullOrBlank()) {
                        return resolvePlaylistEntry(subUrl, uri)
                    }
                }
            }
            // Otherwise pick first .cmfv or .mp4 entry
            return lines.firstOrNull {
                !it.startsWith("#") &&
                    (it.contains(".cmfv", ignoreCase = true) || it.contains(".mp4", ignoreCase = true))
            }?.let { resolvePlaylistEntry(subUrl, it) }
        }

        fun mapUser(raw: Any?): PinterestUser? {
            val u = raw as? Map<*, *> ?: return null
            val id = u["id"]?.toString().orEmpty()
            val username = clean(u["username"])
            val fullName = clean(u["full_name"] ?: u["fullName"] ?: u["name"])
            val avatar = imageUrlFrom(u["image_xlarge_url"] ?: u["image_medium_url"] ?: u["image"] ?: u["avatar_url"])
            val followers = (u["follower_count"] as? Number)?.toInt()
                ?: (u["followers"] as? Number)?.toInt() ?: 0
            val pinCount = (u["pin_count"] as? Number)?.toInt() ?: 0
            val boardCount = (u["board_count"] as? Number)?.toInt() ?: 0
            val bio = clean(u["about"] ?: u["bio"])
            val url = clean(u["url"]).ifBlank {
                if (username.isNotBlank()) "$BASE/$username/" else ""
            }
            return PinterestUser(
                id = id,
                username = username,
                fullName = fullName.ifBlank { username },
                avatar = avatar,
                followers = followers,
                url = url,
                bio = bio,
                pinCount = pinCount,
                boardCount = boardCount
            )
        }

        private fun imageUrlFrom(raw: Any?): String {
            return when (raw) {
                is String -> raw
                is Map<*, *> -> {
                    val url = raw["url"] as? String
                    if (!url.isNullOrBlank()) url else {
                        raw.values.asSequence()
                            .mapNotNull { (it as? Map<*, *>)?.get("url") as? String }
                            .firstOrNull { it.isNotBlank() }
                            .orEmpty()
                    }
                }
                else -> ""
            }
        }

        fun mapBoard(raw: Any?): PinterestBoard? {
            val b = raw as? Map<*, *> ?: return null
            val id = decodeBoardId(b["node_id"] as? String, b["id"]?.toString().orEmpty())
            val name = clean(b["name"])
            val url = clean(b["url"]).ifBlank { if (id.isNotBlank()) "$BASE/board/$id/" else "" }
            val pinCount = (b["pin_count"] as? Number)?.toInt() ?: 0
            val cover = imageUrlFrom(b["image_cover_url"] ?: b["cover"] ?: b["images"])
            return PinterestBoard(
                id = id,
                name = name,
                url = url,
                pinCount = pinCount,
                cover = cover,
                owner = mapUser(b["owner"])
            )
        }

        fun mapVideos(rawPin: Any?): List<PinterestVideo> {
            val pin = rawPin as? Map<*, *> ?: return emptyList()
            val videos = pin["videos"] as? Map<*, *> ?: return emptyList()
            val list = videos["video_list"] as? Map<*, *> ?: return emptyList()
            val fallbackThumb = imgFromPin(pin, "orig")
            val result = list.mapNotNull { (key, value) ->
                val v = value as? Map<*, *> ?: return@mapNotNull null
                val url = clean(v["url"])
                if (url.isBlank()) return@mapNotNull null
                val width = (v["width"] as? Number)?.toInt() ?: 0
                val height = (v["height"] as? Number)?.toInt() ?: 0
                val rawDuration = (v["duration"] as? Number)?.toLong() ?: 0L
                val durationSeconds = (if (rawDuration > 1000L) rawDuration / 1000L else rawDuration).toInt()
                val format = if (url.contains(".m3u8", ignoreCase = true) || key.toString().contains("HLS", true)) "hls" else "mp4"
                val quality = clean(v["quality"]).ifBlank { key.toString() }
                PinterestVideo(
                    quality = quality,
                    url = url,
                    width = width,
                    height = height,
                    durationSeconds = durationSeconds,
                    thumbnail = imageUrlFrom(v["thumbnail"]).ifBlank { fallbackThumb },
                    format = format
                )
            }
            return result.sortedByDescending { it.width }
        }

        private fun imgFromPin(pin: Map<*, *>, key: String): String {
            val images = pin["images"] as? Map<*, *> ?: return ""
            return imageUrlFrom(images[key])
        }

        fun mapCarouselSlots(rawPin: Map<*, *>): List<PinterestCarouselItem> {
            val carouselData = rawPin["carousel_data"] as? Map<*, *> ?: return emptyList()
            val slots = carouselData["carousel_slots"] as? List<*> ?: return emptyList()
            return slots.mapNotNull { raw ->
                val slot = raw as? Map<*, *> ?: return@mapNotNull null
                val images = slot["images"] as? Map<*, *>
                val img = imageUrlFrom(images?.get("orig") ?: images?.get("736x") ?: images ?: slot["image"])
                if (img.isBlank()) return@mapNotNull null
                PinterestCarouselItem(
                    id = slot["id"]?.toString().orEmpty(),
                    title = clean(slot["title"]),
                    description = clean(slot["details"] ?: slot["description"]),
                    image = img,
                    link = clean(slot["link"])
                )
            }
        }

        fun mapStoryPages(rawPin: Map<*, *>): List<String> {
            val storyData = rawPin["story_pin_data"] as? Map<*, *> ?: return emptyList()
            val pages = storyData["pages"] as? List<*> ?: return emptyList()
            val urls = mutableListOf<String>()
            for (rawPage in pages) {
                val page = rawPage as? Map<*, *> ?: continue
                val pageImg = imageUrlFrom(page["image"])
                if (pageImg.isNotBlank()) urls += pageImg
                val blocks = page["blocks"] as? List<*> ?: continue
                for (rawBlock in blocks) {
                    val block = rawBlock as? Map<*, *> ?: continue
                    val img = imageUrlFrom(block["image"])
                    if (img.isNotBlank()) urls += img
                }
            }
            return urls.distinct()
        }

        /**
         * Maps raw pin JSON to PinterestPin with mediaType classification:
         * "video", "carousel", "gif", or "image", prioritizing V_720P for video.
         */
        fun mapPin(rawPin: Any?): PinterestPin? {
            val p = rawPin as? Map<*, *> ?: return null
            val id = p["id"]?.toString().orEmpty()
            val images = (p["images"] as? Map<*, *>).orEmpty()
            val imageMap = linkedMapOf<String, String>()
            listOf("orig", "736x", "474x", "236x").forEach { key ->
                val url = imageUrlFrom(images[key])
                if (url.isNotBlank()) imageMap[key] = url
            }
            val storyPages = mapStoryPages(p)
            val carouselItems = mapCarouselSlots(p)
            val image = imageMap["orig"]?.takeIf { it.isNotBlank() }
                ?: imageMap["736x"]?.takeIf { it.isNotBlank() }
                ?: imageMap["474x"]?.takeIf { it.isNotBlank() }
                ?: imageUrlFrom(p["image"]).takeIf { it.isNotBlank() }
                ?: carouselItems.firstOrNull()?.image
                ?: storyPages.firstOrNull().orEmpty()
            val origMap = images["orig"] as? Map<*, *>
            val imageWidth = (origMap?.get("width") as? Number)?.toInt()
                ?: (p["image_width"] as? Number)?.toInt() ?: 0
            val imageHeight = (origMap?.get("height") as? Number)?.toInt()
                ?: (p["image_height"] as? Number)?.toInt() ?: 0
            val videos = mapVideos(p)
            val reactions = (p["reaction_counts"] as? Map<*, *>)?.values
                ?.mapNotNull { (it as? Number)?.toInt() }
                ?.sum() ?: 0
            val isGif = image.contains(".gif", ignoreCase = true) ||
                (p["is_gif"] as? Boolean == true) ||
                (p["embed"] as? Map<*, *>)?.get("type")?.toString()?.equals("gif", true) == true
            val mediaType = when {
                videos.isNotEmpty() -> "video"
                carouselItems.isNotEmpty() -> "carousel"
                isGif -> "gif"
                else -> "image"
            }
            // Priority: V_720P -> EXP7 -> any mp4 -> HLS -> image.
            val preferredMp4 = videos.firstOrNull {
                it.format == "mp4" && it.quality.equals("V_720P", true)
            } ?: videos.firstOrNull {
                it.format == "mp4" && (it.quality.contains("720", true) || it.quality.contains("EXP7", true))
            } ?: videos.firstOrNull { it.format == "mp4" }
            val chosen = preferredMp4 ?: videos.firstOrNull { it.format == "hls" }
            val downloadUrl = chosen?.url ?: image
            val downloadFormat = chosen?.format ?: when {
                isGif -> "gif"
                image.isNotBlank() -> "image"
                else -> ""
            }
            val created = clean(p["created_at"] ?: p["createdAt"])
            val link = clean(p["link"] ?: (p["domain_metadata"] as? Map<*, *>)?.get("url") ?: "")
            val domain = clean(
                p["domain"] ?: (p["domain_metadata"] as? Map<*, *>)?.get("name")
                    ?: link.substringAfter("://", "").substringBefore("/")
            )
            val pinUrl = clean(p["url"]).ifBlank { if (id.isNotBlank()) "$BASE/pin/$id/" else "" }
            val shareUrl = clean(p["share_url"])
            return PinterestPin(
                id = id,
                type = if (mediaType == "video") "video" else "image",
                mediaType = mediaType,
                title = clean(p["title"] ?: p["grid_title"]),
                description = clean(p["description"]),
                altText = clean(p["alt_text"]),
                url = pinUrl.ifBlank { shareUrl },
                link = link,
                domain = domain,
                createdAt = created,
                reactions = reactions,
                image = image,
                imageWidth = imageWidth,
                imageHeight = imageHeight,
                images = imageMap,
                videos = videos,
                carouselItems = carouselItems,
                storyPages = storyPages,
                downloadUrl = downloadUrl,
                downloadFormat = downloadFormat,
                pinner = mapUser(p["pinner"]),
                board = mapBoard(p["board"])
            )
        }

        /** Parses `resource_response` (preferred) or `resource_response.data` into pins + bookmark. */
        fun mapSearchResponse(response: Map<String, Any?>, topLevelBookmark: String = ""): PinterestSearchPage {
            val results = (response["results"] as? List<*>).orEmpty()
            val items = results.mapNotNull { mapPin(it) }
            val rawBookmark = topLevelBookmark.ifBlank { response["bookmark"]?.toString().orEmpty() }
            val bookmark = if (rawBookmark.startsWith("-end-")) "" else rawBookmark
            return PinterestSearchPage(items = items, bookmark = bookmark)
        }

        /**
         * Maps UI filter type to valid Pinterest BaseSearchResource scope:
         * "pins" for all/images (scope="all" and "images" return 404 from Pinterest!)
         * "videos" for videos.
         */
        fun searchScope(type: String): String = when (type.trim().lowercase()) {
            "video", "videos" -> "videos"
            "board", "boards" -> "boards"
            "user", "users" -> "users"
            else -> "pins"
        }

        fun searchHandlerForScope(scope: String): String = when (scope) {
            "videos" -> "www/search/videos.js"
            "boards" -> "www/search/boards.js"
            "users" -> "www/search/users.js"
            else -> "www/search/pins.js"
        }

        fun parseBingLensHtml(html: String, limit: Int = 20): List<PinterestLensItem> {
            val out = mutableListOf<PinterestLensItem>()
            for (match in BING_M_REGEX.findAll(html)) {
                val decoded = match.groupValues[1]
                    .replace("&quot;", "\"")
                    .replace("&amp;", "&")
                    .replace("&#39;", "'")
                val murl = JSON_FIELD_REGEX_MURL.find(decoded)?.groupValues?.getOrNull(1)
                    ?.replace("\\/", "/") ?: continue
                val purl = JSON_FIELD_REGEX_PURL.find(decoded)?.groupValues?.getOrNull(1)
                    ?.replace("\\/", "/").orEmpty()
                val title = JSON_FIELD_REGEX_T.find(decoded)?.groupValues?.getOrNull(1)
                    ?.replace("\\/", "/").orEmpty()
                val source = purl.substringAfter("://", "").substringBefore("/")
                out += PinterestLensItem(
                    title = clean(title),
                    pageUrl = purl,
                    imageUrl = murl,
                    source = source
                )
                if (out.size >= limit) break
            }
            return out
        }

        private fun formatHttpError(code: Int, detail: String = ""): String {
            val suffix = if (detail.isNotBlank()) ": $detail" else ""
            return when (code) {
                404 -> "Pinterest mengembalikan 404 (metode/konten tidak ditemukan)$suffix"
                403 -> "Pinterest menolak sesi (403 Forbidden — CSRF/cookie tidak valid)$suffix"
                429 -> "Terlalu banyak permintaan ke Pinterest (429 Rate Limit)$suffix"
                else -> "Pinterest resource gagal ($code)$suffix"
            }
        }
    }

    // ---------------------------------------------------------------------
    // Network layer
    // ---------------------------------------------------------------------

    private val cleanBase: String get() = baseUrl.trimEnd('/')

    private fun parseJsonObject(json: String): Map<String, Any?> =
        mapAdapter.fromJson(json) ?: emptyMap()

    private fun executeWithRetry(builder: () -> Request): Response {
        var lastError: IOException? = null
        for (attempt in 0 until 3) {
            try {
                val response = httpClient.newCall(builder()).execute()
                if (response.code in RETRY_CODES && attempt < 2) {
                    response.close()
                    runCatching { Thread.sleep(400L * (attempt + 1)) }
                    continue
                }
                return response
            } catch (e: IOException) {
                lastError = e
                if (attempt < 2) runCatching { Thread.sleep(400L * (attempt + 1)) }
            }
        }
        throw lastError ?: IOException("Permintaan Pinterest gagal")
    }

    private fun captureCookies(headers: Headers): Map<String, String> {
        val cookies = mutableMapOf<String, String>()
        headers.values("Set-Cookie").forEach { cookie ->
            val pair = cookie.substringBefore(';').trim()
            val name = pair.substringBefore('=')
            val value = pair.substringAfter('=', "")
            if (name.isNotBlank() && value.isNotBlank()) cookies[name] = value
        }
        return cookies
    }

    @Synchronized
    fun ensureSession(forceRefresh: Boolean = false): Pair<String, String> {
        if (!forceRefresh) {
            cachedCsrf?.takeIf { it.isNotBlank() && cachedCookie?.isNotBlank() == true }?.let {
                return it to cachedCookie.orEmpty()
            }
        }
        val cookies = linkedMapOf<String, String>()
        val request = Request.Builder()
            .url("$cleanBase/")
            .headers(
                Headers.Builder()
                    .add("User-Agent", USER_AGENT)
                    .add("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                    .add("Accept-Language", ACCEPT_LANGUAGE)
                    .build()
            )
            .get()
            .build()
        val response = executeWithRetry { request }
        response.use { resp ->
            if (!resp.isSuccessful) {
                throw PinterestException(formatHttpError(resp.code, "saat membuka sesi"), resp.code)
            }
            cookies.putAll(captureCookies(resp.headers))
        }
        val csrf = cookies["csrftoken"]
        if (csrf.isNullOrBlank()) {
            throw PinterestException("csrftoken tidak ditemukan dari sesi Pinterest", 403)
        }
        val cookieHeader = cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }
        cachedCookie = cookieHeader
        cachedCsrf = csrf
        return csrf to cookieHeader
    }

    /** GET to Pinterest's internal resource endpoint; returns full resource_response map. */
    fun resourceEnvelope(
        name: String,
        sourceUrl: String,
        options: Map<String, Any?>,
        handler: String,
        allowSessionRefresh: Boolean = true
    ): Map<*, *> {
        val (csrf, cookie) = ensureSession()
        val payload = mapOf("options" to options, "context" to emptyMap<String, Any?>())
        val json = mapAdapter.toJson(payload)
        val encodedSource = URLEncoder.encode(sourceUrl, "UTF-8")
        val encodedData = URLEncoder.encode(json, "UTF-8")
        val url = "$cleanBase/resource/$name/get/?source_url=$encodedSource&data=$encodedData"
        val request = Request.Builder()
            .url(url)
            .headers(getHeaders(handler = handler, sourceUrl = sourceUrl, csrf = csrf, cookie = cookie, base = cleanBase))
            .get()
            .build()
        val response = executeWithRetry { request }
        val (httpCode, body) = response.use { resp ->
            resp.code to resp.body?.string().orEmpty()
        }
        if (httpCode == 403 && allowSessionRefresh) {
            clearSession()
            return resourceEnvelope(name, sourceUrl, options, handler, allowSessionRefresh = false)
        }
        if (httpCode !in 200..299) {
            throw PinterestException(formatHttpError(httpCode), httpCode)
        }
        val parsed = runCatching { parseJsonObject(body) }.getOrElse {
            throw PinterestException("Gagal membaca respons Pinterest: ${it.message}")
        }
        val resourceResponse = parsed["resource_response"] as? Map<*, *>
            ?: throw PinterestException("Respons Pinterest tidak valid")
        val errorMap = resourceResponse["error"] as? Map<*, *>
        if (errorMap != null) {
            val errStatus = (errorMap["http_status"] as? Number)?.toInt() ?: 404
            val errMsg = errorMap["message"]?.toString().orEmpty()
            throw PinterestException(formatHttpError(errStatus, errMsg), errStatus)
        }
        val status = resourceResponse["status"]?.toString().orEmpty()
        if (status.isNotBlank() && status != "success") {
            val msg = resourceResponse["message"]?.toString() ?: "status=$status"
            val errStatus = (resourceResponse["http_status"] as? Number)?.toInt()
            throw PinterestException("Pinterest menolak permintaan: $msg", errStatus)
        }
        return resourceResponse
    }

    /** Convenience wrapper returning `resource_response.data`. */
    fun resource(
        name: String,
        sourceUrl: String,
        options: Map<String, Any?>,
        handler: String
    ): Map<String, Any?> {
        val envelope = resourceEnvelope(name, sourceUrl, options, handler)
        @Suppress("UNCHECKED_CAST")
        return envelope["data"] as? Map<String, Any?> ?: emptyMap()
    }

    /**
     * Resolves a Pinterest HLS master `.m3u8` URL into a direct `.cmfv` / `.mp4` URL
     * by traversing master -> highest-bandwidth sub-playlist -> `#EXT-X-MAP` / `.cmfv`.
     */
    fun resolveVideoDirectUrl(m3u8Url: String): String {
        val trimmed = m3u8Url.trim()
        if (!trimmed.contains(".m3u8", ignoreCase = true)) return trimmed
        val masterBody = executeWithRetry {
            Request.Builder().url(trimmed).headers(HEAD).get().build()
        }.use { resp ->
            if (!resp.isSuccessful) throw PinterestException(formatHttpError(resp.code, "saat membaca playlist HLS"), resp.code)
            resp.body?.string().orEmpty()
        }
        // Sometimes the passed URL is already a sub-playlist containing .cmfv directly.
        extractDirectMediaFromSubPlaylist(masterBody, trimmed)?.let { return it }
        val subUrl = pickBestSubPlaylist(masterBody, trimmed) ?: return trimmed
        val subBody = executeWithRetry {
            Request.Builder().url(subUrl).headers(HEAD).get().build()
        }.use { resp ->
            if (!resp.isSuccessful) throw PinterestException(formatHttpError(resp.code, "saat membaca sub-playlist HLS"), resp.code)
            resp.body?.string().orEmpty()
        }
        return extractDirectMediaFromSubPlaylist(subBody, subUrl) ?: subUrl
    }

    fun searchResource(
        query: String,
        scope: String = "pins",
        limit: Int = 24,
        bookmark: String = "",
        flags: Map<String, Any?> = emptyMap(),
        imagesOnly: Boolean = false
    ): PinterestSearchPage {
        val safeLimit = limit.coerceIn(1, 50)
        val safeScope = when (scope.trim().lowercase()) {
            "videos", "video" -> "videos"
            "boards", "board" -> "boards"
            "users", "user" -> "users"
            else -> "pins"
        }
        val bookmarksList = if (bookmark.isBlank()) emptyList() else listOf(bookmark)
        val options = linkedMapOf<String, Any?>(
            "query" to query,
            "scope" to safeScope,
            "page_size" to safeLimit,
            "bookmarks" to bookmarksList
        )
        options.putAll(flags)
        val encodedQuery = URLEncoder.encode(query, "UTF-8")
        val sourceUrl = "/search/$safeScope/?q=$encodedQuery"
        val envelope = resourceEnvelope(
            name = "BaseSearchResource",
            sourceUrl = sourceUrl,
            options = options,
            handler = searchHandlerForScope(safeScope)
        )
        @Suppress("UNCHECKED_CAST")
        val data = envelope["data"] as? Map<String, Any?> ?: emptyMap()
        val topBookmark = envelope["bookmark"]?.toString().orEmpty()
        val page = mapSearchResponse(data, topBookmark)
        return if (imagesOnly) {
            page.copy(items = page.items.filter { it.mediaType != "video" && it.type != "video" })
        } else {
            page
        }
    }

    /** Extracts a numeric pin id; pin.it links are resolved via redirect. */
    fun pinId(input: String): String? {
        extractPinId(input)?.let { return it }
        if (!input.contains("pin.it", ignoreCase = true)) return null
        val request = Request.Builder()
            .url(if (input.startsWith("http")) input else "https://$input")
            .headers(HEAD)
            .get()
            .build()
        val response = executeWithRetry { request }
        response.use { resp ->
            val finalUrl = resp.request.url.toString()
            return extractPinId(finalUrl, finalUrl)
        }
    }

    fun getPin(input: String): PinterestPin {
        val id = pinId(input) ?: throw PinterestException("ID pin Pinterest tidak ditemukan", 404)
        val response = resource(
            name = "PinResource",
            sourceUrl = "/pin/$id/",
            options = mapOf("id" to id, "field_set_key" to "detailed"),
            handler = "www/pin/[id].js"
        )
        val pinRaw = response["data"] as? Any ?: response
        val mapped = mapPin(pinRaw) ?: throw PinterestException("Data pin kosong", 404)
        if (mapped.downloadFormat == "hls" && mapped.downloadUrl.contains(".m3u8", ignoreCase = true)) {
            val resolved = runCatching { resolveVideoDirectUrl(mapped.downloadUrl) }.getOrDefault(mapped.downloadUrl)
            val resolvedFormat = when {
                resolved.contains(".cmfv", ignoreCase = true) -> "cmfv"
                resolved.contains(".mp4", ignoreCase = true) -> "mp4"
                else -> mapped.downloadFormat
            }
            return mapped.copy(downloadUrl = resolved, downloadFormat = resolvedFormat)
        }
        return mapped
    }

    fun uploadLocalImage(
        bytes: ByteArray,
        fileName: String = "jayra_lens.jpg",
        mimeType: String = "image/jpeg"
    ): String {
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
                "files[]",
                fileName,
                bytes.toRequestBody(mimeType.toMediaType())
            )
            .build()
        val request = Request.Builder()
            .url(uguuUploadUrl)
            .headers(Headers.Builder().add("User-Agent", USER_AGENT).build())
            .post(body)
            .build()
        val raw = executeWithRetry { request }.use { resp ->
            if (!resp.isSuccessful) {
                throw PinterestException("Gagal unggah gambar ke uguu.se (${resp.code})", resp.code)
            }
            resp.body?.string().orEmpty()
        }
        val parsed = runCatching { parseJsonObject(raw) }.getOrNull()
        val files = parsed?.get("files") as? List<*>
        val first = files?.firstOrNull() as? Map<*, *>
        val uploadedUrl = first?.get("url")?.toString().orEmpty()
        if (uploadedUrl.isBlank()) throw PinterestException("uguu.se tidak mengembalikan URL gambar")
        return uploadedUrl
    }

    fun verify(url: String): PinterestVerifyResult {
        val request = Request.Builder()
            .url(url)
            .head()
            .headers(HEAD)
            .build()
        val response = executeWithRetry { request }
        return response.use { resp ->
            val type = resp.header("Content-Type").orEmpty()
            val size = resp.header("Content-Length")?.toLongOrNull() ?: 0L
            PinterestVerifyResult(
                contentType = type,
                size = size,
                verified = resp.isSuccessful && (type.startsWith("image/") || type.startsWith("video/"))
            )
        }
    }

    // ---------------------------------------------------------------------
    // Suspend actions
    // ---------------------------------------------------------------------

    suspend fun search(
        type: String,
        query: String,
        limit: Int = 24,
        bookmark: String = ""
    ): Result<PinterestSearchPage> = withContext(Dispatchers.IO) {
        val normalizedType = type.trim().lowercase()
        val imagesOnly = normalizedType in setOf("image", "images", "gambar")
        runCatching { searchResource(query, searchScope(type), limit, bookmark, imagesOnly = imagesOnly) }
            .recoverCatching { e ->
                if (e is PinterestException) throw e
                throw PinterestException(e.message ?: "Gagal mencari di Gallery Jayra")
            }
    }

    suspend fun detail(input: String): Result<PinterestPin> = withContext(Dispatchers.IO) {
        runCatching { getPin(input) }
            .recoverCatching { e ->
                if (e is PinterestException) throw e
                throw PinterestException(e.message ?: "Gagal memuat detail pin")
            }
    }

    suspend fun stalk(username: String, limit: Int = 20): Result<PinterestStalkResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleanUser = username.trim().removePrefix("@")
                if (cleanUser.isBlank()) throw PinterestException("Username Pinterest tidak valid")
                val profileData = resource(
                    name = "UserProfileResource",
                    sourceUrl = "/$cleanUser/",
                    options = mapOf("username" to cleanUser),
                    handler = "www/user/[username].js"
                )
                val user = mapUser(profileData["data"] ?: profileData["user"] ?: profileData)
                    ?: throw PinterestException("Profil Pinterest tidak ditemukan", 404)
                val pinsPage = runCatching {
                    val envelope = resourceEnvelope(
                        name = "UserPinsResource",
                        sourceUrl = "/$cleanUser/pins/",
                        options = mapOf(
                            "username" to cleanUser,
                            "page_size" to limit.coerceIn(1, 50),
                            "bookmarks" to emptyList<String>()
                        ),
                        handler = "www/[username]/pins.js"
                    )
                    @Suppress("UNCHECKED_CAST")
                    val d = envelope["data"] as? Map<String, Any?> ?: emptyMap()
                    mapSearchResponse(d, envelope["bookmark"]?.toString().orEmpty())
                }.getOrDefault(PinterestSearchPage())
                PinterestStalkResult(user = user, pins = pinsPage.items)
            }
        }

    suspend fun lens(
        imageUrlOrBytes: Any,
        limit: Int = 20,
        fileName: String = "jayra_lens.jpg",
        mimeType: String = "image/jpeg"
    ): Result<List<PinterestLensItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val publicUrl = when (imageUrlOrBytes) {
                is ByteArray -> uploadLocalImage(imageUrlOrBytes, fileName, mimeType)
                is File -> uploadLocalImage(imageUrlOrBytes.readBytes(), imageUrlOrBytes.name, mimeType)
                is String -> imageUrlOrBytes.trim()
                else -> throw PinterestException("Input lens tidak didukung")
            }
            if (publicUrl.isBlank()) throw PinterestException("URL gambar untuk lens kosong")
            val encoded = URLEncoder.encode("imgurl:$publicUrl", "UTF-8")
            val request = Request.Builder()
                .url("$bingSearchUrl?view=detailv2&iss=sbi&q=$encoded")
                .headers(
                    Headers.Builder()
                        .add("User-Agent", USER_AGENT)
                        .add("Accept", "text/html,application/xhtml+xml")
                        .add("Accept-Language", ACCEPT_LANGUAGE)
                        .build()
                )
                .get()
                .build()
            val html = executeWithRetry { request }.use { resp ->
                if (!resp.isSuccessful) {
                    throw PinterestException("Bing visual search gagal (${resp.code})", resp.code)
                }
                resp.body?.string().orEmpty()
            }
            parseBingLensHtml(html, limit.coerceIn(1, 50))
        }
    }

    suspend fun boards(query: String, limit: Int = 24, bookmark: String = ""): Result<List<PinterestBoard>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val bookmarksList = if (bookmark.isBlank()) emptyList() else listOf(bookmark)
                val response = resource(
                    "BaseSearchResource",
                    "/search/boards/?q=" + URLEncoder.encode(query, "UTF-8"),
                    mapOf(
                        "query" to query,
                        "scope" to "boards",
                        "bookmarks" to bookmarksList,
                        "page_size" to limit.coerceIn(1, 50)
                    ),
                    "www/search/boards.js"
                )
                (response["results"] as? List<*>).orEmpty().mapNotNull { mapBoard(it) }
            }
        }

    suspend fun users(query: String, limit: Int = 24, bookmark: String = ""): Result<List<PinterestUser>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val bookmarksList = if (bookmark.isBlank()) emptyList() else listOf(bookmark)
                val response = resource(
                    "BaseSearchResource",
                    "/search/users/?q=" + URLEncoder.encode(query, "UTF-8"),
                    mapOf(
                        "query" to query,
                        "scope" to "users",
                        "bookmarks" to bookmarksList,
                        "page_size" to limit.coerceIn(1, 50)
                    ),
                    "www/search/users.js"
                )
                (response["results"] as? List<*>).orEmpty().mapNotNull { raw ->
                    val map = raw as? Map<*, *>
                    mapUser(map?.get("user") ?: raw)
                }
            }
        }

    suspend fun user(username: String): Result<PinterestUser> =
        stalk(username, limit = 1).map { it.user }

    /** Downloads the pin's best media URL (resolving HLS -> direct .cmfv when needed). */
    suspend fun download(
        input: String,
        destFile: File? = null,
        onProgress: ((Long, Long) -> Unit)? = null
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val pin = getPin(input)
            var url = pin.downloadUrl
            if (url.isBlank()) throw PinterestException("Media pin tidak tersedia")
            if (url.contains(".m3u8", ignoreCase = true) || pin.downloadFormat == "hls") {
                url = resolveVideoDirectUrl(url)
            }
            val ext = when {
                url.contains(".cmfv", ignoreCase = true) -> ".mp4"
                pin.downloadFormat == "mp4" || pin.downloadFormat == "cmfv" -> ".mp4"
                pin.downloadFormat == "gif" -> ".gif"
                else -> ".jpg"
            }
            val target = destFile ?: File.createTempFile("jayra_pin_", ext)
            downloadUrlToFile(url, target, onProgress)
            target
        }
    }

    suspend fun downloadUrl(url: String, destFile: File): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val resolved = if (url.contains(".m3u8", ignoreCase = true)) resolveVideoDirectUrl(url) else url
            downloadUrlToFile(resolved, destFile, null)
            destFile
        }
    }

    private fun downloadUrlToFile(url: String, destFile: File, onProgress: ((Long, Long) -> Unit)?) {
        val request = Request.Builder()
            .url(url)
            .headers(HEAD)
            .get()
            .build()
        val response = executeWithRetry { request }
        response.use { resp ->
            if (!resp.isSuccessful) throw PinterestException("Gagal mengunduh media (${resp.code})", resp.code)
            val body = resp.body ?: throw PinterestException("Media kosong")
            val total = body.contentLength()
            destFile.parentFile?.mkdirs()
            body.byteStream().use { input ->
                destFile.outputStream().use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var written = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        written += read
                        onProgress?.invoke(written, total)
                    }
                }
            }
        }
    }

    /**
     * Saves the pin media to the device gallery (Pictures/JayraGallery or
     * Movies/JayraGallery). Resolves HLS playlists into direct video URLs first.
     */
    suspend fun saveToGallery(context: Context, pin: PinterestPin, fileName: String? = null): Result<Uri> =
        withContext(Dispatchers.IO) {
            runCatching {
                var url = pin.downloadUrl
                if (url.isBlank()) throw PinterestException("Media pin tidak tersedia")
                if (url.contains(".m3u8", ignoreCase = true) || pin.downloadFormat == "hls") {
                    url = resolveVideoDirectUrl(url)
                }
                val isVideo = pin.type == "video" || pin.downloadFormat in setOf("mp4", "cmfv", "hls")
                val isGif = pin.mediaType == "gif" || pin.downloadFormat == "gif"
                val extension = when {
                    isVideo -> "mp4"
                    isGif -> "gif"
                    else -> "jpg"
                }
                val mime = when {
                    isVideo -> "video/mp4"
                    isGif -> "image/gif"
                    else -> "image/jpeg"
                }
                val safeName = (fileName?.takeIf { it.isNotBlank() }
                    ?: "jayra_pin_${pin.id.ifBlank { System.currentTimeMillis() }}") + ".$extension"
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val collection = if (isVideo) {
                        MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                    } else {
                        MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                    }
                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, safeName)
                        put(MediaStore.MediaColumns.MIME_TYPE, mime)
                        put(
                            MediaStore.MediaColumns.RELATIVE_PATH,
                            if (isVideo) Environment.DIRECTORY_MOVIES + "/JayraGallery"
                            else Environment.DIRECTORY_PICTURES + "/JayraGallery"
                        )
                    }
                    val uri = context.contentResolver.insert(collection, values)
                        ?: throw PinterestException("Galeri tidak dapat ditulis")
                    val request = Request.Builder().url(url).headers(HEAD).get().build()
                    executeWithRetry { request }.use { resp ->
                        if (!resp.isSuccessful) throw PinterestException("Gagal mengunduh media (${resp.code})", resp.code)
                        val body = resp.body ?: throw PinterestException("Media kosong")
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            body.byteStream().use { input -> input.copyTo(out) }
                        } ?: throw PinterestException("Galeri tidak dapat ditulis")
                    }
                    uri
                } else {
                    val dir = File(
                        Environment.getExternalStoragePublicDirectory(
                            if (isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES
                        ),
                        "JayraGallery"
                    ).apply { mkdirs() }
                    val target = File(dir, safeName)
                    downloadUrlToFile(url, target, null)
                    Uri.fromFile(target)
                }
            }
        }
}

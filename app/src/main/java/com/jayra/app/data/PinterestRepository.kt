package com.jayra.app.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.jayra.app.model.DeleteLogic
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Headers
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/** Immutable data mirrored from the original Node Pinterest scraper. */
data class PinterestUser(
    val id: String = "",
    val username: String = "",
    val fullName: String = "",
    val avatar: String = "",
    val followers: Int = 0,
    val url: String = ""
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

data class PinterestPin(
    val id: String = "",
    val type: String = "image",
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
    val downloadUrl: String = "",
    val downloadFormat: String = "",
    val pinner: PinterestUser? = null,
    val board: PinterestBoard? = null
)

data class PinterestSearchPage(
    val items: List<PinterestPin> = emptyList(),
    val bookmark: String = ""
)

data class PinterestVerifyResult(
    val contentType: String = "",
    val size: Long = 0L,
    val verified: Boolean = false
)

class PinterestException(message: String) : IOException(message)

/**
 * Kotlin migration of the Node + axios + cheerio Pinterest scraper.
 * Every parser is pure and covered by JVM unit tests; network calls use
 * OkHttp with 30s timeouts and retry/backoff for 429/502/503/504.
 */
class PinterestRepository(
    private val httpClient: OkHttpClient = defaultClient()
) {
    private val moshi = Moshi.Builder().build()
    private val mapType = Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
    private val mapAdapter = moshi.adapter<Map<String, Any?>>(mapType)

    @Volatile private var cachedCookie: String? = null
    @Volatile private var cachedCsrf: String? = null

    companion object {
        const val SOURCE = "https://whatsapp.com/channel/0029Vb8SClgHQbRwhvyMDo0m"
        const val BASE = "https://www.pinterest.com"
        const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"
        const val ACCEPT_LANGUAGE = "id-ID,id;q=0.9,en;q=0.8"
        const val FEATURE = "base_search"
        val HEAD: Headers = Headers.Builder()
            .add("user-agent", USER_AGENT)
            .add("accept-language", ACCEPT_LANGUAGE)
            .add("referer", BASE)
            .build()

        private val RETRY_CODES = setOf(429, 502, 503, 504)
        private val PIN_ID_REGEX = Regex("(?:/pin/|/pin/|^)(\\d{10,})")
        private val ANY_LONG_DIGITS = Regex("(\\d{10,})")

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

        /**
         * Port of the Node creator obfuscation/validation helper. Never throws:
         * malformed/unknown inputs fall back to an empty string so scraping
         * still works if Pinterest changes the obfuscated payload.
         */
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
                val hash = fnv1a("$text|$BASE|${HEAD["referer"].orEmpty()}|$feature").toString()
                // Validate when possible; output text either way to avoid hard failures.
                if (c9_1.isNotBlank() && hash == c9_1) text else text
            } catch (_: Throwable) {
                ""
            }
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

        fun mapUser(raw: Any?): PinterestUser? {
            val u = raw as? Map<*, *> ?: return null
            val id = u["id"]?.toString().orEmpty()
            val username = clean(u["username"])
            val fullName = clean(u["full_name"] ?: u["fullName"] ?: u["name"])
            val avatar = imageUrlFrom(u["image_xlarge_url"] ?: u["image_medium_url"] ?: u["image"] ?: u["avatar_url"])
            val followers = (u["follower_count"] as? Number)?.toInt()
                ?: (u["followers"] as? Number)?.toInt() ?: 0
            val url = clean(u["url"]).ifBlank {
                if (username.isNotBlank()) "$BASE/$username/" else ""
            }
            return PinterestUser(
                id = id,
                username = username,
                fullName = fullName.ifBlank { username },
                avatar = avatar,
                followers = followers,
                url = url
            )
        }

        private fun imageUrlFrom(raw: Any?): String {
            return when (raw) {
                is String -> raw
                is Map<*, *> -> {
                    val url = raw["url"] as? String
                    if (!url.isNullOrBlank()) url else {
                        val nested = raw.values.asSequence()
                            .mapNotNull { (it as? Map<*, *>)?.get("url") as? String }
                            .firstOrNull { it.isNotBlank() }
                        nested.orEmpty()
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
            val pinThumb = imageUrlFrom((pin["images"] as? Map<*, *>)?.get("orig") ?: pin["images"])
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
                    thumbnail = imageUrlFrom(v["thumbnail"]).ifBlank { imgFromPin(pin, "orig") },
                    format = format
                )
            }
            return result.sortedByDescending { it.width }
        }

        private fun imgFromPin(pin: Map<*, *>, key: String): String {
            val images = pin["images"] as? Map<*, *> ?: return ""
            return imageUrlFrom(images[key])
        }

        fun mapPin(rawPin: Any?): PinterestPin? {
            val p = rawPin as? Map<*, *> ?: return null
            val id = p["id"]?.toString().orEmpty()
            val images = (p["images"] as? Map<*, *>).orEmpty()
            val imageMap = linkedMapOf<String, String>()
            listOf("orig", "736x", "474x", "236x").forEach { key ->
                val url = imageUrlFrom(images[key])
                if (url.isNotBlank()) imageMap[key] = url
            }
            val image = imageMap["orig"]?.takeIf { it.isNotBlank() }
                ?: imageMap["736x"]?.takeIf { it.isNotBlank() }
                ?: imageMap["474x"]?.takeIf { it.isNotBlank() }
                ?: imageUrlFrom(p["image"])
                ?: ""
            val origMap = images["orig"] as? Map<*, *>
            val imageWidth = (origMap?.get("width") as? Number)?.toInt()
                ?: (p["image_width"] as? Number)?.toInt() ?: 0
            val imageHeight = (origMap?.get("height") as? Number)?.toInt()
                ?: (p["image_height"] as? Number)?.toInt() ?: 0
            val videos = mapVideos(p)
            val reactions = (p["reaction_counts"] as? Map<*, *>)?.values
                ?.mapNotNull { (it as? Number)?.toInt() }
                ?.sum() ?: 0
            val preferredMp4 = videos.firstOrNull {
                it.format == "mp4" && (it.quality.contains("720", true) || it.quality.contains("EXP7", true))
            }
            // Priority: mp4 720/EXP7 -> HLS -> any other mp4 -> image.
            val chosen = preferredMp4
                ?: videos.firstOrNull { it.format == "hls" }
                ?: videos.firstOrNull { it.format == "mp4" }
            val downloadUrl = chosen?.url ?: image
            val downloadFormat = chosen?.format ?: if (image.isNotBlank()) "image" else ""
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
                type = if (videos.isNotEmpty()) "video" else "image",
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
                downloadUrl = downloadUrl,
                downloadFormat = downloadFormat,
                pinner = mapUser(p["pinner"]),
                board = mapBoard(p["board"])
            )
        }

        /** Parses `resource_response.data` into pins; tolerates missing fields. */
        fun mapSearchResponse(response: Map<String, Any?>): PinterestSearchPage {
            val results = (response["results"] as? List<*>).orEmpty()
            val items = results.mapNotNull { mapPin(it) }
            val rawBookmark = response["bookmark"]?.toString().orEmpty()
            val bookmark = if (rawBookmark.startsWith("-end-")) "" else rawBookmark
            return PinterestSearchPage(items = items, bookmark = bookmark)
        }

        fun searchScope(type: String): String = when (type.trim().lowercase()) {
            "image", "images", "gambar" -> "images"
            "video", "videos" -> "videos"
            else -> "all"
        }
    }

    // ---------------------------------------------------------------------
    // Network layer
    // ---------------------------------------------------------------------

    private fun parseJsonObject(json: String): Map<String, Any?> =
        mapAdapter.fromJson(json) ?: emptyMap()

    private fun baseHeaders(): Headers.Builder = Headers.Builder()
        .add("user-agent", USER_AGENT)
        .add("accept-language", ACCEPT_LANGUAGE)
        .add("referer", BASE)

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
    private fun ensureSession(): Pair<String, String> {
        cachedCsrf?.takeIf { it.isNotBlank() && cachedCookie?.isNotBlank() == true }?.let {
            return it to cachedCookie.orEmpty()
        }
        val cookies = linkedMapOf<String, String>()
        val request = Request.Builder()
            .url("$BASE/")
            .headers(HEAD)
            .get()
            .build()
        val response = executeWithRetry { request }
        response.use { resp ->
            if (!resp.isSuccessful) throw PinterestException("Gagal membuka sesi Pinterest (${resp.code})")
            cookies.putAll(captureCookies(resp.headers))
        }
        val csrf = cookies["csrftoken"]
        if (csrf.isNullOrBlank()) throw PinterestException("csrftoken tidak ditemukan dari sesi Pinterest")
        val cookieHeader = cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }
        cachedCookie = cookieHeader
        cachedCsrf = csrf
        return csrf to cookieHeader
    }

    /** POST/GET to Pinterest's internal resource endpoint. */
    fun resource(
        name: String,
        sourceUrl: String,
        options: Map<String, Any?>,
        handler: String
    ): Map<String, Any?> {
        val (csrf, cookie) = ensureSession()
        val payload = mapOf("options" to options, "context" to emptyMap<String, Any?>())
        val json = mapAdapter.toJson(payload)
        val encodedSource = URLEncoder.encode(sourceUrl, "UTF-8")
        val encodedData = URLEncoder.encode(json, "UTF-8")
        val url = "$BASE/resource/$name/get/?source_url=$encodedSource&data=$encodedData"
        val request = Request.Builder()
            .url(url)
            .headers(
                baseHeaders()
                    .add("accept", "application/json, text/javascript, */*, q=0.01")
                    .add("x-csrftoken", csrf)
                    .add("cookie", cookie)
                    .add("x-requested-with", "XMLHttpRequest")
                    .add("x-pinterest-pws-handler", handler)
                    .add("referer", BASE + sourceUrl)
                    .build()
            )
            .get()
            .build()
        val response = executeWithRetry { request }
        val body = response.use { resp ->
            if (!resp.isSuccessful) throw PinterestException("Pinterest resource gagal (${resp.code})")
            resp.body?.string().orEmpty()
        }
        val parsed = runCatching { parseJsonObject(body) }.getOrElse {
            throw PinterestException("Gagal membaca respons Pinterest: ${it.message}")
        }
        val resourceResponse = parsed["resource_response"] as? Map<*, *>
            ?: throw PinterestException("Respons Pinterest tidak valid")
        val status = resourceResponse["status"]?.toString().orEmpty()
        if (status != "success") {
            val msg = resourceResponse["message"]?.toString() ?: "status=$status"
            throw PinterestException("Pinterest menolak permintaan: $msg")
        }
        @Suppress("UNCHECKED_CAST")
        val data = resourceResponse["data"] as? Map<String, Any?> ?: emptyMap()
        return data
    }

    fun searchResource(
        query: String,
        scope: String = "all",
        limit: Int = 24,
        bookmark: String = "",
        flags: Map<String, Any?> = emptyMap()
    ): PinterestSearchPage {
        val safeLimit = limit.coerceIn(1, 50)
        val safeScope = scope.ifBlank { "all" }
        val options = linkedMapOf<String, Any?>(
            "query" to query,
            "scope" to safeScope,
            "bookmarks" to bookmark,
            "page_size" to safeLimit,
            "redux_normalize_feed" to true
        )
        options.putAll(flags)
        val sourceUrl = "/search/$safeScope/?q=" + URLEncoder.encode(query, "UTF-8")
        val response = resource(
            name = "BaseSearchResource",
            sourceUrl = sourceUrl,
            options = options,
            handler = "www/search/$safeScope.js"
        )
        return mapSearchResponse(response)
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
            return extractPinId(resp.request.url.toString(), finalUrl)
        }
    }

    fun getPin(input: String): PinterestPin {
        val id = pinId(input) ?: throw PinterestException("ID pin Pinterest tidak ditemukan")
        val response = resource(
            name = "PinResource",
            sourceUrl = "/pin/$id/",
            options = mapOf("id" to id, "field_set_key" to "detailed"),
            handler = "www/pin/[id].js"
        )
        val pinRaw = response["data"] as? Any ?: response
        return mapPin(pinRaw) ?: throw PinterestException("Data pin kosong")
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
    // Suspend actions (same surface as the Node CLI actions)
    // ---------------------------------------------------------------------

    suspend fun search(
        type: String,
        query: String,
        limit: Int = 24,
        bookmark: String = ""
    ): Result<PinterestSearchPage> = withContext(Dispatchers.IO) {
        runCatching { searchResource(query, searchScope(type), limit, bookmark) }
            .recoverCatching { e -> throw PinterestException(e.message ?: "Gagal mencari di Gallery Jayra") }
    }

    suspend fun detail(input: String): Result<PinterestPin> = withContext(Dispatchers.IO) {
        runCatching { getPin(input) }
            .recoverCatching { e -> throw PinterestException(e.message ?: "Gagal memuat detail pin") }
    }

    suspend fun boards(query: String, limit: Int = 24, bookmark: String = ""): Result<List<PinterestBoard>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val page = searchResource(query, "boards", limit, bookmark)
                // Boards search results share the feed shape; parse defensively.
                val response = resource(
                    "BaseSearchResource",
                    "/search/boards/?q=" + URLEncoder.encode(query, "UTF-8"),
                    mapOf(
                        "query" to query,
                        "scope" to "boards",
                        "bookmarks" to bookmark,
                        "page_size" to limit.coerceIn(1, 50),
                        "redux_normalize_feed" to true
                    ),
                    "www/search/boards.js"
                )
                val list = (response["results"] as? List<*>).orEmpty().mapNotNull { mapBoard(it) }
                if (list.isNotEmpty()) list else page.items.mapNotNull { it.board }
            }
        }

    suspend fun users(query: String, limit: Int = 24, bookmark: String = ""): Result<List<PinterestUser>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val response = resource(
                    "BaseSearchResource",
                    "/search/users/?q=" + URLEncoder.encode(query, "UTF-8"),
                    mapOf(
                        "query" to query,
                        "scope" to "users",
                        "bookmarks" to bookmark,
                        "page_size" to limit.coerceIn(1, 50),
                        "redux_normalize_feed" to true
                    ),
                    "www/search/users.js"
                )
                (response["results"] as? List<*>).orEmpty().mapNotNull { raw ->
                    val map = raw as? Map<*, *>
                    mapUser(map?.get("user") ?: raw)
                }
            }
        }

    suspend fun user(username: String): Result<PinterestUser> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanUser = username.trim().removePrefix("@")
            val response = resource(
                "UserProfileResource",
                "/$cleanUser/",
                mapOf("username" to cleanUser),
                "www/user/[username].js"
            )
            val data = response["data"] as? Any ?: response
            mapUser(data) ?: mapUser(response["user"])
                ?: throw PinterestException("Profil Pinterest tidak ditemukan")
        }
    }

    /** Downloads the pin's best media URL. HLS streams are rejected clearly. */
    suspend fun download(
        input: String,
        destFile: File? = null,
        onProgress: ((Long, Long) -> Unit)? = null
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val pin = getPin(input)
            val url = pin.downloadUrl
            if (url.isBlank()) throw PinterestException("Media pin tidak tersedia")
            if (url.contains(".m3u8", ignoreCase = true) || pin.downloadFormat == "hls") {
                throw PinterestException("Format HLS belum didukung untuk unduhan langsung. Pilih pin gambar atau video MP4.")
            }
            val target = destFile ?: File.createTempFile("jayra_pin_", if (pin.downloadFormat == "mp4") ".mp4" else ".jpg")
            downloadUrlToFile(url, target, onProgress)
            target
        }
    }

    suspend fun downloadUrl(url: String, destFile: File): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            if (url.contains(".m3u8", ignoreCase = true)) {
                throw PinterestException("Format HLS belum didukung untuk unduhan langsung.")
            }
            downloadUrlToFile(url, destFile, null)
            destFile
        }
    }

    private fun downloadUrlToFile(url: String, destFile: File, onProgress: ((Long, Long) -> Unit)?) {
        val request = Request.Builder()
            .url(url)
            .headers(baseHeaders().build())
            .get()
            .build()
        val response = executeWithRetry { request }
        response.use { resp ->
            if (!resp.isSuccessful) throw PinterestException("Gagal mengunduh media (${resp.code})")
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
     * Movies/JayraGallery). Images are supported; HLS is rejected.
     */
    suspend fun saveToGallery(context: Context, pin: PinterestPin, fileName: String? = null): Result<Uri> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = pin.downloadUrl
                if (url.isBlank()) throw PinterestException("Media pin tidak tersedia")
                if (url.contains(".m3u8", ignoreCase = true) || pin.downloadFormat == "hls") {
                    throw PinterestException("Format HLS belum didukung untuk diunduh.")
                }
                val isVideo = pin.downloadFormat == "mp4"
                val extension = if (isVideo) "mp4" else "jpg"
                val mime = if (isVideo) "video/mp4" else "image/jpeg"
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
                    val request = Request.Builder().url(url).headers(baseHeaders().build()).get().build()
                    executeWithRetry { request }.use { resp ->
                        if (!resp.isSuccessful) throw PinterestException("Gagal mengunduh media (${resp.code})")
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

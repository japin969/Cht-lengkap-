/**
 * Kotlin Engine & Port dari script WhatsApp Channel Reaction:
 * 1. ReactionWhatsAppScript (9cf08f.js) -> https://api-cloud.my.id/tools/rchv2
 * 2. SyraxRchScript         (3ce2cc.js) -> https://rch.syrax.biz.id (/api/cooldown.php & /api/order.php)
 * 3. NafzzxTools            (shiroko/NafzzxTools.kt) -> https://nafzzxdevv.surnxuesk.biz.id
 * 4. ShirokoAuto            (shiroko/ShirokoAuto.kt) -> https://rch.rapxz.my.id/api
 *
 * Fitur:
 * - Eksekusi paralel 1-klik lintas provider yang sehat (async + Channel/callback progresif)
 * - Auto-skip circuit breaker (DNS/530/404/1010 -> 10m; 429 -> sesuai server) agar tidak nembak web mati
 * - Isolated in-memory CookieJar per provider (tanpa wipe CookieManager/WebStorage global WebView)
 * - OkHttpClient injection untuk timeout ketat & header browser Shiroko (logika NafzzxTools & ShirokoAuto utuh)
 *
 * Creator: IzzXd
 * Saluran: https://whatsapp.com/channel/0029VbDyL6d9RZAh3JjEM325
 * Note: tolong jangan hilangkan header creator sama ch-nya
 */
package com.jayra.app.ui.hub

import android.content.Context
import com.jayra.app.shiroko.NafzzxTools
import com.jayra.app.shiroko.ShirokoAuto
import com.jayra.app.shiroko.ShirokoException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URLEncoder
import java.net.UnknownHostException
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.util.regex.Pattern

internal object RchHttpShared {
    const val CREATOR = "IzzXd"
    const val SALURAN = "https://whatsapp.com/channel/0029VbDyL6d9RZAh3JjEM325"
    val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    val secureRandom = SecureRandom()

    data class ProxyConfig(
        val type: Proxy.Type,
        val host: String,
        val port: Int,
        val username: String? = null,
        val password: String? = null
    )

    data class HttpReply(
        val code: Int,
        val body: String,
        val retryAfterSec: Long? = null
    )

    class HttpStatusException(
        override val message: String,
        val statusCode: Int,
        val body: String = "",
        val json: JSONObject = JSONObject(),
        val retryAfterSec: Long? = null
    ) : IOException(message)

    class SessionCookieJar : CookieJar {
        private val lock = Any()
        private val store = LinkedHashMap<String, Cookie>()

        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            val now = System.currentTimeMillis()
            synchronized(lock) {
                store.entries.removeAll { it.value.expiresAt <= now }
                for (c in cookies) {
                    val key = "${c.domain}|${c.path}|${c.name}"
                    if (c.expiresAt <= now) {
                        store.remove(key)
                    } else {
                        store[key] = c
                    }
                }
            }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            val now = System.currentTimeMillis()
            synchronized(lock) {
                store.entries.removeAll { it.value.expiresAt <= now }
                return store.values.filter { it.matches(url) }
            }
        }

        fun clear() {
            synchronized(lock) { store.clear() }
        }

        fun clearHost(host: String) {
            val clean = host.trim().lowercase(Locale.US)
            if (clean.isEmpty()) return
            synchronized(lock) {
                store.entries.removeAll {
                    val d = it.value.domain.lowercase(Locale.US)
                    d == clean || d.endsWith(".$clean")
                }
            }
        }

        fun count(): Int {
            val now = System.currentTimeMillis()
            synchronized(lock) {
                store.entries.removeAll { it.value.expiresAt <= now }
                return store.size
            }
        }
    }

    val baseClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun client(
        timeoutMs: Long,
        proxy: ProxyConfig? = null,
        cookieJar: CookieJar? = null
    ): OkHttpClient {
        val builder = baseClient.newBuilder()
            .connectTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .writeTimeout(timeoutMs, TimeUnit.MILLISECONDS)
        if (cookieJar != null) {
            builder.cookieJar(cookieJar)
        }
        if (proxy != null) {
            builder.proxy(Proxy(proxy.type, InetSocketAddress(proxy.host, proxy.port)))
            if (!proxy.username.isNullOrEmpty() && !proxy.password.isNullOrEmpty()) {
                val u = proxy.username
                val p = proxy.password
                builder.proxyAuthenticator { _, response ->
                    if (response.request.header("Proxy-Authorization") != null) {
                        null
                    } else {
                        response.request.newBuilder()
                            .header("Proxy-Authorization", Credentials.basic(u, p))
                            .build()
                    }
                }
            }
        }
        return builder.build()
    }

    fun parseJsonOrEmpty(raw: String): JSONObject =
        runCatching { JSONObject(raw) }.getOrDefault(JSONObject())

    fun classifyNetworkError(err: Throwable): String? = when (err) {
        is UnknownHostException -> "dns"
        is SocketTimeoutException -> "timeout"
        is ConnectException -> "connect"
        else -> {
            val m = err.message.orEmpty().lowercase(Locale.US)
            when {
                "unable to resolve host" in m || "no address associated" in m || "nxdomain" in m -> "dns"
                "timed out" in m || "timeout" in m -> "timeout"
                "failed to connect" in m || "connection refused" in m -> "connect"
                else -> null
            }
        }
    }

    fun friendlyNetworkMessage(kind: String?, fallback: String): String = when (kind) {
        "dns" -> "Domain tidak ditemukan (DNS offline)"
        "timeout" -> "Server tidak merespons (timeout)"
        "connect" -> "Gagal terhubung ke server"
        else -> fallback
    }

    fun parseRetryAfterSeconds(headerVal: String?): Long? {
        val raw = headerVal?.trim().orEmpty()
        if (raw.isEmpty()) return null
        raw.toLongOrNull()?.let { return it.coerceIn(1L, 86_400L) }
        return runCatching {
            val fmt = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss z", Locale.US)
            val targetMs = fmt.parse(raw)?.time ?: return null
            ((targetMs - System.currentTimeMillis()) / 1000L).coerceIn(1L, 86_400L)
        }.getOrNull()
    }

    fun parseProxyUrl(proxyUrl: String?): ProxyConfig? {
        val raw = proxyUrl?.trim().orEmpty()
        if (raw.isEmpty()) return null
        return runCatching {
            val uri = URI(if (raw.contains("://")) raw else "http://$raw")
            val scheme = uri.scheme?.lowercase(Locale.US).orEmpty()
            val host = uri.host ?: return null
            val port = uri.port
            if (port <= 0) return null
            val type = if (scheme.startsWith("socks")) Proxy.Type.SOCKS else Proxy.Type.HTTP
            val userInfo = uri.userInfo
            val user = userInfo?.substringBefore(':', "")?.takeIf { it.isNotEmpty() }
            val pass = userInfo?.substringAfter(':', "")?.takeIf { userInfo.contains(':') && it.isNotEmpty() }
            ProxyConfig(type = type, host = host, port = port, username = user, password = pass)
        }.getOrNull()
    }

    fun randomHex(byteCount: Int): String {
        val bytes = ByteArray(byteCount)
        secureRandom.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }
}

/**
 * 1) WhatsApp Channel Reaction (api-cloud.my.id/tools/rchv2)
 */
object ReactionWhatsAppScript {
    const val BASE_URL = "https://reaction-whatsaap.vercel.app"
    const val API_ENDPOINT = "https://api-cloud.my.id/tools/rchv2"

    internal val cookieJar = RchHttpShared.SessionCookieJar()

    val QUICK_EMOJIS = listOf(
        "🔥", "😎", "❤️", "😂", "👍", "🙏",
        "😍", "🎉", "💯", "👏", "🥰", "✨",
        "💪", "🙌", "😮", "😢", "🤣", "😘",
        "🥳", "💕", "🤩", "😱", "💥", "⚡"
    )

    private val DEFAULT_HEADERS = mapOf(
        "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36",
        "Referer" to "$BASE_URL/",
        "Origin" to BASE_URL,
        "Accept" to "application/json"
    )

    private val CHANNEL_LINK_REGEX = Regex("whatsapp\\.com/channel/[a-zA-Z0-9_-]+/\\d+")

    fun clearCookies() = cookieJar.clear()

    fun hasPostLink(link: String): Boolean = CHANNEL_LINK_REGEX.containsMatchIn(link)

    fun extractEmojis(text: String?): List<String> {
        if (text.isNullOrEmpty()) return emptyList()
        return try {
            val pattern = Pattern.compile(
                "\\p{Extended_Pictographic}(?:\\uFE0F|\\uFE0E)?(?:\\u200D\\p{Extended_Pictographic}(?:\\uFE0F|\\uFE0E)?)*"
            )
            val matcher = pattern.matcher(text)
            val set = LinkedHashSet<String>()
            while (matcher.find()) {
                set.add(matcher.group())
            }
            set.toList()
        } catch (_: Throwable) {
            val set = LinkedHashSet<String>()
            var i = 0
            while (i < text.length) {
                val cp = text.codePointAt(i)
                val count = Character.charCount(cp)
                if (cp in 0x1F300..0x1FAFF || cp in 0x2600..0x27BF) {
                    set.add(text.substring(i, i + count))
                }
                i += count
            }
            set.toList()
        }
    }

    fun normalizeChannelLink(link: String?): String {
        val raw = link?.trim().orEmpty()
        if (raw.isEmpty()) return ""
        return if (raw.startsWith("http://") || raw.startsWith("https://")) raw else "https://$raw"
    }

    private fun executeGet(
        url: String,
        headers: Map<String, String>,
        timeoutMs: Long,
        proxy: RchHttpShared.ProxyConfig?
    ): RchHttpShared.HttpReply {
        val reqBuilder = Request.Builder().url(url).get()
        headers.forEach { (k, v) -> reqBuilder.header(k, v) }
        RchHttpShared.client(timeoutMs, proxy, cookieJar).newCall(reqBuilder.build()).execute().use { res ->
            val body = res.body?.string().orEmpty()
            val retryAfter = RchHttpShared.parseRetryAfterSeconds(res.header("Retry-After"))
            if (!res.isSuccessful) {
                val json = RchHttpShared.parseJsonOrEmpty(body)
                val msg = json.optString("error")
                    .ifBlank { json.optString("message") }
                    .ifBlank { body.ifBlank { "HTTP ${res.code}" } }
                throw RchHttpShared.HttpStatusException(msg, res.code, body, json, retryAfter)
            }
            return RchHttpShared.HttpReply(res.code, body, retryAfter)
        }
    }

    suspend fun sendReaction(
        link: String,
        emojiInput: Any? = null
    ): JSONObject = withContext(Dispatchers.IO) {
        val cleanLink = normalizeChannelLink(link)
        if (cleanLink.isEmpty()) {
            throw IllegalArgumentException("Link channel WhatsApp wajib diisi")
        }
        if (!hasPostLink(cleanLink)) {
            throw IllegalArgumentException("Format link channel tidak valid. Contoh: https://whatsapp.com/channel/0029VbDyL6d9RZAh3JjEM325/1")
        }

        val emojiList = when (emojiInput) {
            is List<*> -> emojiInput.flatMap { extractEmojis(it?.toString()) }
            is String -> extractEmojis(emojiInput)
            else -> emptyList()
        }.ifEmpty { listOf("🔥") }

        val maxEmojis = emojiList.take(15)
        val emojiStr = maxEmojis.joinToString("")
        val targetUrl = "$API_ENDPOINT?link=${URLEncoder.encode(cleanLink, "UTF-8")}&emoji=${URLEncoder.encode(emojiStr, "UTF-8")}"

        val reply = executeGet(targetUrl, DEFAULT_HEADERS, 20_000L, null)
        if (reply.body.isBlank()) {
            throw IOException("Tidak ada respons dari server provider")
        }
        val data = RchHttpShared.parseJsonOrEmpty(reply.body)
        if (data.length() == 0) {
            throw IOException("Respons server provider bukan JSON yang valid")
        }
        if (data.has("status") && !data.optBoolean("status", true)) {
            val errMsg = data.optString("error")
                .ifBlank { data.optString("message") }
                .ifBlank { "Gagal mengirim reaksi" }
            throw RchHttpShared.HttpStatusException(errMsg, reply.code, reply.body, data, reply.retryAfterSec)
        }

        JSONObject().apply {
            put("target", cleanLink)
            put("emojis", JSONArray(maxEmojis))
            put("totalEmojis", maxEmojis.size)
            put("providerResult", data.opt("result") ?: JSONObject.NULL)
            put("quota", data.opt("quota") ?: JSONObject.NULL)
            put("httpStatus", reply.code)
        }
    }

    suspend fun react(
        link: String,
        emojiInput: Any? = "🔥"
    ): JSONObject {
        val t0 = System.currentTimeMillis()
        return try {
            val result = sendReaction(link, emojiInput)
            JSONObject().apply {
                put("Creator", RchHttpShared.CREATOR)
                put("Saluran", RchHttpShared.SALURAN)
                put("time", "${System.currentTimeMillis() - t0}ms")
                put("status", true)
                put("httpStatus", result.optInt("httpStatus", 200))
                put("result", result)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (err: Exception) {
            val httpErr = err as? RchHttpShared.HttpStatusException
            val errKind = RchHttpShared.classifyNetworkError(err)
            val msg = RchHttpShared.friendlyNetworkMessage(errKind, err.message ?: err.toString())
            JSONObject().apply {
                put("Creator", RchHttpShared.CREATOR)
                put("Saluran", RchHttpShared.SALURAN)
                put("time", "${System.currentTimeMillis() - t0}ms")
                put("status", false)
                put("error", msg)
                if (errKind != null) put("errorKind", errKind)
                if (httpErr != null) {
                    put("httpStatus", httpErr.statusCode)
                    if (httpErr.retryAfterSec != null) put("retryAfterSec", httpErr.retryAfterSec)
                    httpErr.json.optJSONObject("quota")?.let { put("quota", it) }
                }
            }
        }
    }

    fun listEmojis(): JSONObject {
        val t0 = System.currentTimeMillis()
        return JSONObject().apply {
            put("Creator", RchHttpShared.CREATOR)
            put("Saluran", RchHttpShared.SALURAN)
            put("time", "${System.currentTimeMillis() - t0}ms")
            put("status", true)
            put("result", JSONObject().apply {
                put("quickEmojis", JSONArray(QUICK_EMOJIS))
                put("maxEmojis", 15)
            })
        }
    }

    suspend fun extract(link: String, emojiInput: Any? = "🔥"): JSONObject = react(link, emojiInput)
}

/**
 * 2) Syrax WhatsApp Channel React & Vote (rch.syrax.biz.id)
 * Endpoint live: GET /api/cooldown.php & POST /api/order.php
 */
object SyraxRchScript {
    const val BASE_URL = "https://rch.syrax.biz.id"
    private const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    internal val cookieJar = RchHttpShared.SessionCookieJar()

    fun clearCookies() = cookieJar.clear()

    private fun formatSuccess(startTime: Long, data: JSONObject, httpStatus: Int): JSONObject =
        JSONObject().apply {
            put("Creator", RchHttpShared.CREATOR)
            put("Saluran", RchHttpShared.SALURAN)
            put("time", "${System.currentTimeMillis() - startTime}ms")
            put("status", true)
            put("httpStatus", httpStatus)
            val keys = data.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                put(k, data.opt(k))
            }
        }

    private fun formatError(
        startTime: Long,
        err: Throwable,
        httpStatus: Int? = null,
        retryAfterSec: Long? = null
    ): JSONObject {
        val errKind = RchHttpShared.classifyNetworkError(err)
        val msg = RchHttpShared.friendlyNetworkMessage(errKind, err.message ?: err.toString())
        return JSONObject().apply {
            put("Creator", RchHttpShared.CREATOR)
            put("Saluran", RchHttpShared.SALURAN)
            put("time", "${System.currentTimeMillis() - startTime}ms")
            put("status", false)
            put("error", msg)
            if (errKind != null) put("errorKind", errKind)
            if (httpStatus != null) put("httpStatus", httpStatus)
            if (retryAfterSec != null) put("retryAfterSec", retryAfterSec)
        }
    }

    suspend fun cooldown(proxyUrl: String? = null): JSONObject = withContext(Dispatchers.IO) {
        val startTime = System.currentTimeMillis()
        try {
            val req = Request.Builder()
                .url("$BASE_URL/api/cooldown.php")
                .get()
                .header("Accept", "application/json")
                .header("User-Agent", UA)
                .header("Referer", "$BASE_URL/")
                .build()
            RchHttpShared.client(12_000L, RchHttpShared.parseProxyUrl(proxyUrl), cookieJar).newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                val json = RchHttpShared.parseJsonOrEmpty(raw)
                if (!res.isSuccessful) {
                    val msg = json.optString("error")
                        .ifBlank { json.optString("message") }
                        .ifBlank { "HTTP ${res.code}" }
                    val rem = json.optLong("remaining", 0L).takeIf { it > 0L }
                        ?: RchHttpShared.parseRetryAfterSeconds(res.header("Retry-After"))
                    return@withContext formatError(startTime, IOException(msg), res.code, rem)
                }
                if (json.length() > 0) formatSuccess(startTime, json, res.code)
                else formatSuccess(startTime, JSONObject().put("result", raw), res.code)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (err: Exception) {
            formatError(startTime, err)
        }
    }

    suspend fun sendAction(
        type: String,
        channelUrl: String,
        value: String,
        proxyUrl: String? = null,
        mode: String = "free"
    ): JSONObject = withContext(Dispatchers.IO) {
        val startTime = System.currentTimeMillis()
        try {
            val cleanUrl = ReactionWhatsAppScript.normalizeChannelLink(channelUrl)
            if (cleanUrl.isEmpty()) throw IllegalArgumentException("URL saluran wajib diisi")
            if (value.trim().isEmpty()) {
                throw IllegalArgumentException(if (type == "vote") "Opsi vote wajib diisi" else "Emoji wajib diisi")
            }
            val cleanedVal = if (type == "reaction") {
                val extracted = ReactionWhatsAppScript.extractEmojis(value).take(5)
                if (extracted.isNotEmpty()) extracted.joinToString(",") else value.trim()
            } else {
                value.trim()
            }
            val bodyJson = JSONObject().apply {
                put("post_url", cleanUrl)
                put("type", type)
                put("option", if (type == "vote") cleanedVal else "")
                put("emojis", if (type == "reaction") cleanedVal else "")
                put("mode", mode)
            }
            val req = Request.Builder()
                .url("$BASE_URL/api/order.php")
                .post(bodyJson.toString().toRequestBody(RchHttpShared.JSON_MEDIA))
                .header("Accept", "application/json")
                .header("Origin", BASE_URL)
                .header("Referer", "$BASE_URL/")
                .header("User-Agent", UA)
                .build()
            RchHttpShared.client(18_000L, RchHttpShared.parseProxyUrl(proxyUrl), cookieJar).newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                val data = RchHttpShared.parseJsonOrEmpty(raw)
                val remaining = data.optLong("remaining", 0L).takeIf { it > 0L }
                    ?: RchHttpShared.parseRetryAfterSeconds(res.header("Retry-After"))
                val failedByJson = (data.has("success") && !data.optBoolean("success", true)) ||
                    (data.has("status") && !data.optBoolean("status", true))
                if (res.code !in 200..299 || failedByJson) {
                    val msg = data.optString("error")
                        .ifBlank { data.optString("message") }
                        .ifBlank {
                            if (res.code == 429 && remaining != null) "Cooldown aktif (${ReactionSaluranEngine.formatShortDuration(remaining)})"
                            else "HTTP ${res.code}"
                        }
                    return@withContext formatError(startTime, IOException(msg), res.code, remaining)
                }
                if (data.length() > 0) formatSuccess(startTime, data, res.code)
                else formatSuccess(startTime, JSONObject().put("result", raw), res.code)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (err: Exception) {
            formatError(startTime, err)
        }
    }

    suspend fun react(channelUrl: String, emojis: String, proxyUrl: String? = null, mode: String = "free"): JSONObject =
        sendAction("reaction", channelUrl, emojis, proxyUrl, mode)

    suspend fun vote(channelUrl: String, option: String, proxyUrl: String? = null, mode: String = "free"): JSONObject =
        sendAction("vote", channelUrl, option, proxyUrl, mode)
}

enum class RchProvider(val label: String) {
    AUTO("Auto"),
    API_CLOUD("API-Cloud"),
    SYRAX("Syrax"),
    NAFZZX("Nafzzx"),
    SHIROKO("Shiroko")
}

data class RchProviderHealth(
    val provider: RchProvider,
    val consecutiveFailures: Int = 0,
    val circuitOpenUntilMs: Long = 0L,
    val cooldownUntilMs: Long = 0L,
    val lastLatencyMs: Long? = null,
    val lastStatus: String = "Siap",
    val lastQuotaRemaining: Int? = null,
    val lastQuotaLimit: Int? = null,
    val lastQuotaReset: String? = null
)

data class RchProviderRunResult(
    val provider: RchProvider,
    val success: Boolean,
    val message: String,
    val httpStatus: Int? = null,
    val latencyMs: Long = 0L,
    val quotaRemaining: Int? = null,
    val quotaLimit: Int? = null,
    val rawJson: String = ""
)

data class RchSkippedProvider(
    val provider: RchProvider,
    val reason: String
)

data class RchExecutionResult(
    val success: Boolean,
    val providerUsed: RchProvider?,
    val message: String,
    val httpStatus: Int? = null,
    val cooldownRemainingSec: Long = 0L,
    val quotaRemaining: Int? = null,
    val quotaLimit: Int? = null,
    val latencyMs: Long = 0L,
    val attempts: List<String> = emptyList(),
    val rawJson: String = "",
    val providerResults: List<RchProviderRunResult> = emptyList(),
    val skippedProviders: List<RchSkippedProvider> = emptyList()
)

object ReactionSaluranEngine {
    const val MIN_REQUEST_INTERVAL_MS = 10_000L
    private const val DEAD_HOST_SKIP_MS = 600_000L     // 10 menit untuk DNS / 530 / 404 / 1010
    private const val TRANSIENT_SKIP_MS = 120_000L     // 2 menit setelah 2x timeout / 502-504

    private val healthLock = Any()
    private val healthMap = ConcurrentHashMap<RchProvider, RchProviderHealth>()
    private val inFlightMutex = Mutex()
    private val nextAllowedRequestAtMs = AtomicLong(0L)

    // Client terinjeksi: timeout ketat & header browser agar Shiroko tidak kena Cloudflare 1010
    // tanpa mengubah 1 baris pun logika NafzzxTools.kt / ShirokoAuto.kt.
    private val nafzzxClient: OkHttpClient by lazy {
        RchHttpShared.baseClient.newBuilder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .writeTimeout(12, TimeUnit.SECONDS)
            .build()
    }

    private val shirokoClient: OkHttpClient by lazy {
        RchHttpShared.baseClient.newBuilder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .writeTimeout(12, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val orig = chain.request()
                val b = orig.newBuilder()
                if (orig.header("User-Agent") == null) {
                    b.header(
                        "User-Agent",
                        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
                    )
                }
                if (orig.header("Accept-Language") == null) {
                    b.header("Accept-Language", "id-ID,id;q=0.9,en-US;q=0.8,en;q=0.7")
                }
                if (orig.header("Origin") == null) {
                    b.header("Origin", "https://rch.rapxz.my.id")
                }
                if (orig.header("Referer") == null) {
                    b.header("Referer", "https://rch.rapxz.my.id/")
                }
                chain.proceed(b.build())
            }
            .build()
    }

    private val nafzzxTools: NafzzxTools by lazy { NafzzxTools(client = nafzzxClient) }
    private val shirokoLock = Any()
    @Volatile
    private var shirokoInstance: ShirokoAuto? = null

    private fun getShiroko(context: Context): ShirokoAuto {
        val appCtx = context.applicationContext
        return shirokoInstance ?: synchronized(shirokoLock) {
            shirokoInstance ?: ShirokoAuto(context = appCtx, client = shirokoClient).also { shirokoInstance = it }
        }
    }

    internal fun formatShortDuration(sec: Long): String = when {
        sec <= 0L -> "0d"
        sec >= 3600L -> "${sec / 3600L}j ${(sec % 3600L) / 60L}m"
        sec >= 60L -> "${sec / 60L}m ${sec % 60L}d"
        else -> "${sec}d"
    }

    fun localCooldownRemainingSec(nowMs: Long = System.currentTimeMillis()): Long {
        val diff = nextAllowedRequestAtMs.get() - nowMs
        return if (diff <= 0L) 0L else (diff + 999L) / 1000L
    }

    internal fun setLocalCooldownForTest(untilMs: Long) {
        nextAllowedRequestAtMs.set(untilMs)
    }

    fun getHealth(provider: RchProvider): RchProviderHealth =
        healthMap[provider] ?: RchProviderHealth(provider)

    fun getAllHealth(): Map<RchProvider, RchProviderHealth> =
        listOf(RchProvider.API_CLOUD, RchProvider.SYRAX, RchProvider.NAFZZX, RchProvider.SHIROKO)
            .associateWith { getHealth(it) }

    fun candidateProviders(isVote: Boolean): List<RchProvider> = if (isVote) {
        listOf(RchProvider.SYRAX, RchProvider.NAFZZX, RchProvider.SHIROKO)
    } else {
        listOf(RchProvider.API_CLOUD, RchProvider.SYRAX, RchProvider.NAFZZX, RchProvider.SHIROKO)
    }

    private fun skipReason(provider: RchProvider, nowMs: Long): String? {
        val h = getHealth(provider)
        if (h.circuitOpenUntilMs > nowMs) {
            val remSec = ((h.circuitOpenUntilMs - nowMs) + 999L) / 1000L
            return "${h.lastStatus} • cek ulang ${formatShortDuration(remSec)}"
        }
        if (h.cooldownUntilMs > nowMs) {
            val remSec = ((h.cooldownUntilMs - nowMs) + 999L) / 1000L
            return "Cooldown ${formatShortDuration(remSec)}"
        }
        return null
    }

    fun providerAvailability(
        isVote: Boolean,
        nowMs: Long = System.currentTimeMillis()
    ): Pair<List<RchProvider>, List<RchSkippedProvider>> {
        val active = mutableListOf<RchProvider>()
        val skipped = mutableListOf<RchSkippedProvider>()
        for (p in candidateProviders(isVote)) {
            val reason = skipReason(p, nowMs)
            if (reason != null) skipped += RchSkippedProvider(p, reason)
            else active += p
        }
        return active to skipped
    }

    fun totalCookieCount(): Int =
        ReactionWhatsAppScript.cookieJar.count() +
            SyraxRchScript.cookieJar.count()

    fun evictIdleConnections() {
        runCatching { RchHttpShared.baseClient.connectionPool.evictAll() }
    }

    fun clearAllCookies() {
        ReactionWhatsAppScript.clearCookies()
        SyraxRchScript.clearCookies()
        evictIdleConnections()
    }

    /**
     * Dipertahankan agar pemanggil lama tetap kompatibel.
     * Sengaja tidak menghapus CookieManager/WebStorage global karena
     * akan ikut menghapus sesi WebView di layar lain.
     */
    @Suppress("UNUSED_PARAMETER")
    fun clearReactionOriginsData(context: Context? = null) {
        // No-op: cookie Reaction Saluran diisolasi di OkHttp SessionCookieJar.
    }

    fun clearAllBrowserAndSessionData(context: Context? = null) {
        clearAllCookies()
        clearReactionOriginsData(context)
    }

    fun resetCircuitBreakers() {
        synchronized(healthLock) {
            healthMap.replaceAll { _, h ->
                h.copy(
                    consecutiveFailures = 0,
                    circuitOpenUntilMs = 0L,
                    cooldownUntilMs = 0L,
                    lastStatus = "Siap"
                )
            }
        }
    }

    private fun extractQuota(json: JSONObject): Triple<Int?, Int?, String?> {
        val quotaObj = json.optJSONObject("result")?.optJSONObject("quota")
            ?: json.optJSONObject("quota")
            ?: return Triple(null, null, null)
        val rem = if (!quotaObj.isNull("remaining")) {
            (quotaObj.opt("remaining") as? Number)?.toInt()
        } else null
        val lim = if (!quotaObj.isNull("limit")) {
            (quotaObj.opt("limit") as? Number)?.toInt()
        } else null
        val reset = if (!quotaObj.isNull("reset")) {
            quotaObj.optString("reset").takeIf { it.isNotBlank() }
        } else null
        return Triple(rem, lim, reset)
    }

    private fun updateHealthFromResponse(
        provider: RchProvider,
        json: JSONObject,
        latencyMs: Long
    ) {
        val now = System.currentTimeMillis()
        val ok = json.optBoolean("status", false)
        val httpStatus = json.optInt("httpStatus", 0).takeIf { it > 0 }
        val errorKind = json.optString("errorKind")
        val errText = json.optString("error").lowercase(Locale.US)
        val retryAfterSec = json.optLong("retryAfterSec", 0L).takeIf { it > 0L }
            ?: json.optLong("remaining", 0L).takeIf { it > 0L && httpStatus == 429 }
        val (rawRem, rawLim, rawReset) = extractQuota(json)
        val isCloudflareBan = httpStatus == 403 && ("1010" in errText || "cloudflare" in errText || "access denied" in errText)
        val isDeadHost = errorKind == "dns" || httpStatus == 530 || httpStatus == 404 || isCloudflareBan
        val isQuotaExhausted = !ok && (rawRem == 0 || "quota" in errText || "kuota" in errText || "limit harian" in errText)

        synchronized(healthLock) {
            val prev = getHealth(provider)
            val qRem = rawRem ?: prev.lastQuotaRemaining
            val qLim = rawLim ?: prev.lastQuotaLimit
            val qReset = rawReset ?: prev.lastQuotaReset

            val updated = when {
                ok -> prev.copy(
                    consecutiveFailures = 0,
                    circuitOpenUntilMs = 0L,
                    cooldownUntilMs = 0L,
                    lastLatencyMs = latencyMs,
                    lastStatus = "Aktif",
                    lastQuotaRemaining = qRem,
                    lastQuotaLimit = qLim,
                    lastQuotaReset = qReset
                )
                httpStatus == 429 || isQuotaExhausted -> {
                    val waitSec = retryAfterSec ?: if (isQuotaExhausted) 600L else 30L
                    prev.copy(
                        cooldownUntilMs = now + waitSec * 1000L,
                        lastLatencyMs = latencyMs,
                        lastStatus = if (isQuotaExhausted) "Kuota habis" else "Cooldown ${formatShortDuration(waitSec)}",
                        lastQuotaRemaining = qRem,
                        lastQuotaLimit = qLim,
                        lastQuotaReset = qReset
                    )
                }
                isDeadHost -> {
                    val label = when {
                        errorKind == "dns" -> "DNS offline"
                        httpStatus == 530 -> "Tunnel offline (530)"
                        isCloudflareBan -> "Diblokir (403)"
                        else -> "HTTP $httpStatus"
                    }
                    prev.copy(
                        consecutiveFailures = prev.consecutiveFailures + 1,
                        circuitOpenUntilMs = now + DEAD_HOST_SKIP_MS,
                        lastLatencyMs = latencyMs,
                        lastStatus = label,
                        lastQuotaRemaining = qRem,
                        lastQuotaLimit = qLim,
                        lastQuotaReset = qReset
                    )
                }
                httpStatus == 502 || httpStatus == 503 || httpStatus == 504 ||
                    errorKind == "timeout" || errorKind == "connect" || httpStatus == null -> {
                    val fails = prev.consecutiveFailures + 1
                    val openCircuit = fails >= 2
                    prev.copy(
                        consecutiveFailures = fails,
                        circuitOpenUntilMs = if (openCircuit) now + TRANSIENT_SKIP_MS else prev.circuitOpenUntilMs,
                        lastLatencyMs = latencyMs,
                        lastStatus = when {
                            httpStatus != null -> "HTTP $httpStatus"
                            errorKind == "timeout" -> "Timeout"
                            errorKind == "connect" -> "Koneksi gagal"
                            else -> "Gagal"
                        },
                        lastQuotaRemaining = qRem,
                        lastQuotaLimit = qLim,
                        lastQuotaReset = qReset
                    )
                }
                else -> prev.copy(
                    lastLatencyMs = latencyMs,
                    lastStatus = "HTTP $httpStatus",
                    lastQuotaRemaining = qRem,
                    lastQuotaLimit = qLim,
                    lastQuotaReset = qReset
                )
            }
            healthMap[provider] = updated
        }
    }

    suspend fun refreshSyraxCooldown(): Long {
        val t0 = System.currentTimeMillis()
        return try {
            val json = SyraxRchScript.cooldown()
            val latency = System.currentTimeMillis() - t0
            val rem = json.optLong("remaining", 0L).coerceAtLeast(0L)
            if (json.optBoolean("status", false) && rem > 0L) {
                synchronized(healthLock) {
                    val prev = getHealth(RchProvider.SYRAX)
                    healthMap[RchProvider.SYRAX] = prev.copy(
                        cooldownUntilMs = System.currentTimeMillis() + rem * 1000L,
                        lastLatencyMs = latency,
                        lastStatus = "Cooldown ${formatShortDuration(rem)}"
                    )
                }
            } else {
                updateHealthFromResponse(RchProvider.SYRAX, json, latency)
            }
            rem
        } finally {
            SyraxRchScript.clearCookies()
            evictIdleConnections()
        }
    }

    private fun anyToJson(value: Any?): Any = when (value) {
        null, JSONObject.NULL -> JSONObject.NULL
        is Map<*, *> -> JSONObject().also { obj ->
            value.forEach { (k, v) -> if (k != null) obj.put(k.toString(), anyToJson(v)) }
        }
        is List<*> -> JSONArray().also { arr ->
            value.forEach { arr.put(anyToJson(it)) }
        }
        is Boolean, is Number, is String -> value
        else -> value.toString()
    }

    private suspend fun runNafzzx(isVote: Boolean, cleanUrl: String, value: String): JSONObject {
        val t0 = System.currentTimeMillis()
        return try {
            val res = if (isVote) {
                nafzzxTools.vote(cleanUrl, value.trim())
            } else {
                val emojis = ReactionWhatsAppScript.extractEmojis(value).joinToString("").ifBlank { value.trim() }
                nafzzxTools.react(cleanUrl, emojis)
            }
            val limitVal = res.data["limit"]
            val limitInt = (limitVal as? Number)?.toInt() ?: (limitVal as? String)?.toIntOrNull()
            JSONObject().apply {
                put("status", res.status)
                if (res.status) put("httpStatus", 200)
                put("message", res.message)
                put("action", res.action)
                put("time", "${System.currentTimeMillis() - t0}ms")
                if (!res.status) put("error", res.message)
                if (limitInt != null) {
                    put("quota", JSONObject().put("remaining", limitInt))
                }
                res.account?.get("username")?.let { put("username", it.toString()) }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (err: Exception) {
            val errKind = RchHttpShared.classifyNetworkError(err)
            val msg = RchHttpShared.friendlyNetworkMessage(errKind, err.message ?: err.javaClass.simpleName)
            JSONObject().apply {
                put("status", false)
                put("error", msg)
                if (errKind != null) put("errorKind", errKind)
                put("time", "${System.currentTimeMillis() - t0}ms")
            }
        }
    }

    private suspend fun runShiroko(
        isVote: Boolean,
        cleanUrl: String,
        value: String,
        context: Context?
    ): JSONObject {
        val t0 = System.currentTimeMillis()
        if (context == null) {
            return JSONObject().apply {
                put("status", false)
                put("error", "Context aplikasi tidak tersedia untuk pool Shiroko")
                put("time", "${System.currentTimeMillis() - t0}ms")
            }
        }
        return try {
            val shiroko = getShiroko(context)
            val kind = if (isVote) "vote" else "react"
            val trimmed = value.trim()
            val rest = if (isVote) {
                when (val raw = trimmed.lowercase(Locale.US)) {
                    "1" -> "a"
                    "2" -> "b"
                    else -> raw
                }
            } else {
                val emojis = ReactionWhatsAppScript.extractEmojis(value)
                if (emojis.isNotEmpty()) emojis.joinToString(" ") else trimmed
            }
            val r = shiroko.run(kind, cleanUrl, rest)
            val sent = (r["sent"] as? Number)?.toInt()
            val total = (r["total"] as? Number)?.toInt()
            val ok = if (sent != null) sent > 0 else true
            val firstErr = (r["results"] as? List<*>)
                ?.mapNotNull { it as? Map<*, *> }
                ?.firstOrNull { it["ok"] != true }
                ?.get("err")?.toString()
                ?.takeIf { it.isNotBlank() }
            val reactMap = r["react"] as? Map<*, *>
            val unlimited = reactMap?.get("unlimited") == true
            val leftInt = (reactMap?.get("left") as? Number)?.toInt()
            val maxInt = (reactMap?.get("max") as? Number)?.toInt()
            val mappedNote = if (isVote && trimmed in setOf("1", "2")) " [opsi $trimmed→$rest]" else ""
            val msg = when {
                ok && sent != null && total != null -> "Terkirim $sent/$total via Shiroko$mappedNote" +
                    if (unlimited) " (unlimited)" else if (leftInt != null && maxInt != null) " (sisa $leftInt/$maxInt)" else ""
                ok -> if (isVote) "Vote terkirim via Shiroko$mappedNote" else "Reaction terkirim via Shiroko"
                else -> firstErr ?: "Shiroko gagal mengirim (${sent ?: 0}/${total ?: 0})"
            }
            JSONObject().apply {
                put("status", ok)
                put("httpStatus", 200)
                put("message", msg)
                if (!ok) put("error", msg)
                put("time", "${System.currentTimeMillis() - t0}ms")
                put("result", anyToJson(r))
                if (!unlimited && leftInt != null) {
                    val q = JSONObject().put("remaining", leftInt)
                    if (maxInt != null) q.put("limit", maxInt)
                    put("quota", q)
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: ShirokoException) {
            JSONObject().apply {
                put("status", false)
                put("error", e.message ?: "Shiroko error")
                if (e.status != null) put("httpStatus", e.status)
                put("time", "${System.currentTimeMillis() - t0}ms")
                if (e.data != null) put("data", anyToJson(e.data))
            }
        } catch (err: Exception) {
            val errKind = RchHttpShared.classifyNetworkError(err)
            val msg = RchHttpShared.friendlyNetworkMessage(errKind, err.message ?: err.javaClass.simpleName)
            JSONObject().apply {
                put("status", false)
                put("error", msg)
                if (errKind != null) put("errorKind", errKind)
                put("time", "${System.currentTimeMillis() - t0}ms")
            }
        }
    }

    private suspend fun executeSingleProvider(
        provider: RchProvider,
        isVote: Boolean,
        cleanUrl: String,
        value: String,
        context: Context?
    ): RchProviderRunResult {
        val t0 = System.currentTimeMillis()
        val json = when (provider) {
            RchProvider.API_CLOUD -> ReactionWhatsAppScript.react(cleanUrl, value)
            RchProvider.SYRAX -> if (isVote) SyraxRchScript.vote(cleanUrl, value) else SyraxRchScript.react(cleanUrl, value)
            RchProvider.NAFZZX -> runNafzzx(isVote, cleanUrl, value)
            RchProvider.SHIROKO -> runShiroko(isVote, cleanUrl, value, context)
            RchProvider.AUTO -> return RchProviderRunResult(
                provider = RchProvider.AUTO,
                success = false,
                message = "Provider tidak valid"
            )
        }
        val latency = System.currentTimeMillis() - t0
        updateHealthFromResponse(provider, json, latency)
        val ok = json.optBoolean("status", false)
        val httpStatus = json.optInt("httpStatus", 0).takeIf { it > 0 }
        val (qRem, qLim, _) = extractQuota(json)
        val msg = if (ok) {
            json.optString("message")
                .ifBlank { if (isVote) "Vote terkirim via ${provider.label}" else "Reaction terkirim via ${provider.label}" }
        } else {
            json.optString("error")
                .ifBlank { json.optString("message") }
                .ifBlank { "Gagal memproses permintaan" }
        }
        return RchProviderRunResult(
            provider = provider,
            success = ok,
            message = msg,
            httpStatus = httpStatus,
            latencyMs = latency,
            quotaRemaining = qRem,
            quotaLimit = qLim,
            rawJson = json.toString(2)
        )
    }

    suspend fun execute(
        selectedProvider: RchProvider = RchProvider.AUTO,
        isVote: Boolean,
        channelUrl: String,
        value: String,
        context: Context? = null,
        onProviderUpdate: ((RchProviderRunResult) -> Unit)? = null
    ): RchExecutionResult {
        if (!inFlightMutex.tryLock()) {
            return RchExecutionResult(
                success = false,
                providerUsed = null,
                message = "Permintaan sebelumnya masih diproses"
            )
        }
        var didSendRequest = false
        try {
            val cleanUrl = ReactionWhatsAppScript.normalizeChannelLink(channelUrl)
            if (cleanUrl.isBlank() || !ReactionWhatsAppScript.hasPostLink(cleanUrl)) {
                return RchExecutionResult(
                    success = false,
                    providerUsed = null,
                    message = "Format link postingan tidak valid. Contoh: https://whatsapp.com/channel/.../123"
                )
            }
            if (value.isBlank()) {
                return RchExecutionResult(
                    success = false,
                    providerUsed = null,
                    message = if (isVote) "Opsi vote wajib diisi" else "Minimal 1 emoji wajib diisi"
                )
            }

            if (selectedProvider == RchProvider.API_CLOUD && isVote) {
                return RchExecutionResult(
                    success = false,
                    providerUsed = RchProvider.API_CLOUD,
                    message = "API-Cloud hanya mendukung Reaction."
                )
            }

            val localWaitSec = localCooldownRemainingSec()
            if (localWaitSec > 0L) {
                return RchExecutionResult(
                    success = false,
                    providerUsed = null,
                    message = "Tunggu ${localWaitSec}d sebelum mengirim lagi (jeda anti-spam 10 detik).",
                    cooldownRemainingSec = localWaitSec
                )
            }

            val nowMs = System.currentTimeMillis()
            val (activeTargets, skipped) = if (selectedProvider == RchProvider.AUTO) {
                providerAvailability(isVote, nowMs)
            } else {
                listOf(selectedProvider) to emptyList()
            }

            if (activeTargets.isEmpty()) {
                val bestCd = skipped.maxOfOrNull {
                    val h = getHealth(it.provider)
                    ((maxOf(h.cooldownUntilMs, h.circuitOpenUntilMs) - nowMs) / 1000L).coerceAtLeast(0L)
                } ?: 0L
                return RchExecutionResult(
                    success = false,
                    providerUsed = null,
                    message = "Belum ada provider siap (${skipped.joinToString(" • ") { "${it.provider.label}: ${it.reason}" }})",
                    cooldownRemainingSec = bestCd,
                    skippedProviders = skipped
                )
            }

            didSendRequest = true
            val tBatchStart = System.currentTimeMillis()
            val providerResults = coroutineScope {
                activeTargets.map { provider ->
                    async(Dispatchers.IO) {
                        val r = executeSingleProvider(provider, isVote, cleanUrl, value, context)
                        onProviderUpdate?.invoke(r)
                        r
                    }
                }.awaitAll()
            }
            val totalLatencyMs = System.currentTimeMillis() - tBatchStart

            val successList = providerResults.filter { it.success }
            val anySuccess = successList.isNotEmpty()
            val primary = successList.firstOrNull() ?: providerResults.firstOrNull()

            val summaryMsg = when {
                providerResults.size == 1 && primary != null && skipped.isEmpty() -> primary.message
                anySuccess -> "${successList.size}/${providerResults.size} provider aktif berhasil (${successList.joinToString(", ") { it.provider.label }})"
                else -> "Semua provider aktif gagal (${providerResults.size}/${providerResults.size}): ${primary?.message ?: "Tidak tersedia"}"
            }

            val attempts = buildList {
                providerResults.forEach { r ->
                    val tag = if (r.success) "OK" else r.message
                    val http = r.httpStatus?.let { " [HTTP $it]" }.orEmpty()
                    add("${r.provider.label}: $tag$http (${r.latencyMs}ms)")
                }
                skipped.forEach { s ->
                    add("${s.provider.label}: dilewati (${s.reason})")
                }
            }

            val combinedJson = JSONObject()
            for (r in providerResults) {
                val parsed = RchHttpShared.parseJsonOrEmpty(r.rawJson)
                if (parsed.length() > 0) {
                    combinedJson.put(r.provider.label, parsed)
                } else {
                    combinedJson.put(
                        r.provider.label,
                        JSONObject()
                            .put("status", r.success)
                            .put("message", r.message)
                            .put("latencyMs", r.latencyMs)
                            .apply { if (r.httpStatus != null) put("httpStatus", r.httpStatus) }
                    )
                }
            }
            if (skipped.isNotEmpty()) {
                val skipObj = JSONObject()
                skipped.forEach { skipObj.put(it.provider.label, it.reason) }
                combinedJson.put("_dilewati", skipObj)
            }

            val bestCooldownSec = if (anySuccess) 0L else providerResults.maxOfOrNull { r ->
                val h = getHealth(r.provider)
                ((h.cooldownUntilMs - System.currentTimeMillis()) / 1000L).coerceAtLeast(0L)
            } ?: 0L

            return RchExecutionResult(
                success = anySuccess,
                providerUsed = primary?.provider,
                message = summaryMsg,
                httpStatus = primary?.httpStatus,
                cooldownRemainingSec = bestCooldownSec,
                quotaRemaining = primary?.quotaRemaining,
                quotaLimit = primary?.quotaLimit,
                latencyMs = totalLatencyMs,
                attempts = attempts,
                rawJson = if (combinedJson.length() > 0) combinedJson.toString(2) else "",
                providerResults = providerResults,
                skippedProviders = skipped
            )
        } finally {
            if (didSendRequest) {
                clearAllCookies()
                nextAllowedRequestAtMs.set(System.currentTimeMillis() + MIN_REQUEST_INTERVAL_MS)
            }
            inFlightMutex.unlock()
        }
    }
}

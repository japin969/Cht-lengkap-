/**
 * Kotlin Engine & Port dari 3 script WhatsApp Channel Reaction:
 * 1. ReactionWhatsAppScript (9cf08f.js) -> https://api-cloud.my.id/tools/rchv2
 * 2. SyraxRchScript         (3ce2cc.js) -> https://rch.syrax.biz.id (updated to live /api/cooldown.php & /api/order.php)
 * 3. ShirokoRchScript       (97669a.js) -> https://rch.rapxz.my.id/api
 *
 * Fitur tambahan:
 * - Isolated in-memory CookieJar per provider + auto-clear cookie saat reset/ganti akun/401
 * - Session & account switcher untuk Shiroko + single-retry re-login saat token 401
 * - Cooldown tracker (Retry-After / remaining JSON) & circuit breaker (skip HTTP 530/5xx berulang)
 * - Auto-failover antar provider + single-flight Mutex guard
 * - Proxy fallback 9cf08f.js tetap tersedia sebagai opsi opt-in (default false)
 *
 * Creator: IzzXd
 * Saluran: https://whatsapp.com/channel/0029VbDyL6d9RZAh3JjEM325
 * Note: tolong jangan hilangkan header creator sama ch-nya
 */
package com.jayra.app.ui.hub

import android.util.Base64
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebViewDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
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
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URI
import java.net.URLEncoder
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.TimeUnit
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
        "😍", "🎉", "💯", "👏", "🤩", "✨",
        "💪", "🥳", "😮", "😢", "🤣", "😘",
        "🥰", "💕", "🤯", "😱", "💥", "⚡"
    )

    private val DEFAULT_HEADERS = mapOf(
        "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36",
        "Referer" to "$BASE_URL/",
        "Origin" to BASE_URL,
        "Accept" to "application/json"
    )

    private val CHANNEL_LINK_REGEX = Regex("whatsapp\\.com/channel/[a-zA-Z0-9_-]+/\\d+")

    fun clearCookies() = cookieJar.clear()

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

    private fun fetchWithOptionalProxyFallback(
        url: String,
        headers: Map<String, String>,
        timeoutMs: Long = 30_000L,
        useProxyFallback: Boolean = false
    ): RchHttpShared.HttpReply {
        var primaryErr: Exception? = null
        try {
            return executeGet(url, headers, timeoutMs, null)
        } catch (err: Exception) {
            primaryErr = err
            if (!useProxyFallback) throw err
            val status = (err as? RchHttpShared.HttpStatusException)?.statusCode
            if (status != null && status != 429 && status != 403) {
                throw err
            }
        }

        // Opt-in proxy fallback sesuai 9cf08f.js (catatan: proxy publik berisiko MitM).
        val proxySources: List<() -> RchHttpShared.ProxyConfig?> = listOf(
            {
                val raw = executeGet(
                    "https://api.ikyyxd.my.id/v2l/proxy-free/ikyy-xsample",
                    emptyMap(),
                    8_000L,
                    null
                ).body
                val parts = raw.trim().split(":")
                val ip = parts.getOrNull(0)?.trim().orEmpty()
                val port = parts.getOrNull(1)?.trim()?.toIntOrNull()
                if (ip.isNotEmpty() && port != null && port > 0) {
                    val user = parts.getOrNull(2)?.takeIf { it.isNotEmpty() }
                    val pass = parts.getOrNull(3)?.takeIf { it.isNotEmpty() }
                    RchHttpShared.ProxyConfig(
                        type = Proxy.Type.HTTP,
                        host = ip,
                        port = port,
                        username = if (user != null && pass != null) user else null,
                        password = if (user != null && pass != null) pass else null
                    )
                } else null
            },
            {
                val raw = executeGet(
                    "https://api.proxyscrape.com/v4/free-proxy-list/get?request=display_proxies&proxy_format=protocolipport&format=text&protocol=socks5&timeout=5000",
                    emptyMap(),
                    8_000L,
                    null
                ).body
                val lines = raw.trim().split('\n').map { it.trim() }.filter { it.isNotEmpty() }
                if (lines.isNotEmpty()) {
                    val picked = lines[RchHttpShared.secureRandom.nextInt(lines.size)]
                    val normalized = if (picked.startsWith("socks5://")) picked else "socks5://$picked"
                    val uri = URI(normalized)
                    val host = uri.host
                    val port = uri.port
                    if (!host.isNullOrEmpty() && port > 0) {
                        RchHttpShared.ProxyConfig(type = Proxy.Type.SOCKS, host = host, port = port)
                    } else null
                } else null
            }
        )

        for (getProxy in proxySources) {
            try {
                val cfg = getProxy() ?: continue
                return executeGet(url, headers, timeoutMs, cfg)
            } catch (_: Exception) {
            }
        }
        throw primaryErr ?: IOException("Terjadi kesalahan saat memproses permintaan")
    }

    suspend fun sendReaction(
        link: String,
        emojiInput: Any? = null,
        useProxyFallback: Boolean = false
    ): JSONObject = withContext(Dispatchers.IO) {
        val cleanLink = normalizeChannelLink(link)
        if (cleanLink.isEmpty()) {
            throw IllegalArgumentException("Link channel WhatsApp wajib diisi")
        }
        if (!CHANNEL_LINK_REGEX.containsMatchIn(cleanLink)) {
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

        val reply = fetchWithOptionalProxyFallback(targetUrl, DEFAULT_HEADERS, useProxyFallback = useProxyFallback)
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
        emojiInput: Any? = "🔥",
        useProxyFallback: Boolean = false
    ): JSONObject {
        val t0 = System.currentTimeMillis()
        return try {
            val result = sendReaction(link, emojiInput, useProxyFallback)
            JSONObject().apply {
                put("Creator", RchHttpShared.CREATOR)
                put("Saluran", RchHttpShared.SALURAN)
                put("time", "${System.currentTimeMillis() - t0}ms")
                put("status", true)
                put("httpStatus", result.optInt("httpStatus", 200))
                put("result", result)
            }
        } catch (err: Exception) {
            val httpErr = err as? RchHttpShared.HttpStatusException
            JSONObject().apply {
                put("Creator", RchHttpShared.CREATOR)
                put("Saluran", RchHttpShared.SALURAN)
                put("time", "${System.currentTimeMillis() - t0}ms")
                put("status", false)
                put("error", err.message ?: err.toString())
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
 * Diperbarui ke endpoint live hasil pengujian: GET /api/cooldown.php & POST /api/order.php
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
    ): JSONObject = JSONObject().apply {
        put("Creator", RchHttpShared.CREATOR)
        put("Saluran", RchHttpShared.SALURAN)
        put("time", "${System.currentTimeMillis() - startTime}ms")
        put("status", false)
        put("error", err.message ?: err.toString())
        if (httpStatus != null) put("httpStatus", httpStatus)
        if (retryAfterSec != null) put("retryAfterSec", retryAfterSec)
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
            RchHttpShared.client(15_000L, RchHttpShared.parseProxyUrl(proxyUrl), cookieJar).newCall(req).execute().use { res ->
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
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .header("Origin", BASE_URL)
                .header("Referer", "$BASE_URL/")
                .header("User-Agent", UA)
                .build()
            RchHttpShared.client(20_000L, RchHttpShared.parseProxyUrl(proxyUrl), cookieJar).newCall(req).execute().use { res ->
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
                            if (res.code == 429 && remaining != null) "Cooldown aktif (${remaining}d)"
                            else "HTTP ${res.code}"
                        }
                    return@withContext formatError(startTime, IOException(msg), res.code, remaining)
                }
                if (data.length() > 0) formatSuccess(startTime, data, res.code)
                else formatSuccess(startTime, JSONObject().put("result", raw), res.code)
            }
        } catch (err: Exception) {
            formatError(startTime, err)
        }
    }

    suspend fun react(channelUrl: String, emojis: String, proxyUrl: String? = null, mode: String = "free"): JSONObject =
        sendAction("reaction", channelUrl, emojis, proxyUrl, mode)

    suspend fun vote(channelUrl: String, option: String, proxyUrl: String? = null, mode: String = "free"): JSONObject =
        sendAction("vote", channelUrl, option, proxyUrl, mode)
}

/**
 * 3) Shiroko RCH (rch.rapxz.my.id/api)
 * Dilengkapi manajemen sesi, cookie jar terisolasi, daftar akun & auto re-login 1x saat 401.
 * (Catatan: pada HTTP 429 tidak melakukan bypass/rotasi akun massal.)
 */
object ShirokoRchScript {
    const val BASE_API = "https://rch.rapxz.my.id/api"

    internal val cookieJar = RchHttpShared.SessionCookieJar()

    data class Account(
        val username: String,
        val password: String,
        val token: String,
        val name: String,
        val savedAtMs: Long,
        val me: JSONObject? = null
    )

    private val sessionLock = Any()
    private var activeAccount: Account? = null
    private val savedAccounts = LinkedHashMap<String, Account>()

    fun clearCookies() = cookieJar.clear()

    fun currentAccount(): Account? = synchronized(sessionLock) { activeAccount }

    fun listAccounts(): List<Account> = synchronized(sessionLock) { savedAccounts.values.toList() }

    fun switchAccount(username: String): Boolean = synchronized(sessionLock) {
        val target = savedAccounts[username] ?: return@synchronized false
        cookieJar.clear()
        activeAccount = target
        true
    }

    fun removeAccount(username: String) = synchronized(sessionLock) {
        savedAccounts.remove(username)
        if (activeAccount?.username == username) {
            cookieJar.clear()
            activeAccount = savedAccounts.values.lastOrNull()
        }
    }

    fun resetSession() = synchronized(sessionLock) {
        cookieJar.clear()
        savedAccounts.clear()
        activeAccount = null
    }

    private fun activateAccount(account: Account) = synchronized(sessionLock) {
        savedAccounts[account.username] = account
        activeAccount = account
    }

    private fun fmtOut(start: Long, data: JSONObject, httpStatus: Int = 200): JSONObject =
        JSONObject().apply {
            put("Creator", RchHttpShared.CREATOR)
            put("Saluran", RchHttpShared.SALURAN)
            put("time", "${System.currentTimeMillis() - start}ms")
            put("status", true)
            put("httpStatus", httpStatus)
            val keys = data.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                put(k, data.opt(k))
            }
        }

    private fun fmtErr(
        start: Long,
        err: Throwable,
        httpStatus: Int? = null,
        retryAfterSec: Long? = null
    ): JSONObject = JSONObject().apply {
        put("Creator", RchHttpShared.CREATOR)
        put("Saluran", RchHttpShared.SALURAN)
        put("time", "${System.currentTimeMillis() - start}ms")
        put("status", false)
        put("error", err.message ?: err.toString())
        if (httpStatus != null) put("httpStatus", httpStatus)
        if (retryAfterSec != null) put("retryAfterSec", retryAfterSec)
    }

    private suspend fun apiRequest(
        method: String,
        path: String,
        body: JSONObject? = null,
        token: String? = null
    ): JSONObject = withContext(Dispatchers.IO) {
        val reqBuilder = Request.Builder()
            .url("$BASE_API$path")
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
            .header("X-Shiroko", "web")
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
        if (!token.isNullOrBlank()) {
            reqBuilder.header("Authorization", "Bearer $token")
        }
        when (method.uppercase(Locale.US)) {
            "GET" -> reqBuilder.get()
            "POST" -> reqBuilder.post((body?.toString() ?: "{}").toRequestBody(RchHttpShared.JSON_MEDIA))
            else -> reqBuilder.method(method.uppercase(Locale.US), body?.toString()?.toRequestBody(RchHttpShared.JSON_MEDIA))
        }
        RchHttpShared.client(25_000L, cookieJar = cookieJar).newCall(reqBuilder.build()).execute().use { res ->
            val raw = res.body?.string().orEmpty()
            val data = RchHttpShared.parseJsonOrEmpty(raw)
            val retryAfter = RchHttpShared.parseRetryAfterSeconds(res.header("Retry-After"))
            if (!res.isSuccessful) {
                val msg = data.optString("error")
                    .ifBlank { data.optString("message") }
                    .ifBlank { raw.take(180).ifBlank { "HTTP ${res.code}" } }
                throw RchHttpShared.HttpStatusException(msg, res.code, raw, data, retryAfter)
            }
            data
        }
    }

    suspend fun autoRegister(): Account {
        cookieJar.clear()
        val rand = RchHttpShared.randomHex(4)
        val username = "izz_$rand"
        val password = "P@${rand}123"
        val displayName = "Izz $rand"
        val r = apiRequest(
            "POST",
            "/auth/register",
            JSONObject().apply {
                put("username", username)
                put("password", password)
                put("name", displayName)
                put("cf", "")
            }
        )
        val acct = Account(
            username = username,
            password = password,
            token = r.optString("token"),
            name = displayName,
            savedAtMs = System.currentTimeMillis(),
            me = r.optJSONObject("me")
        )
        if (acct.token.isNotBlank()) activateAccount(acct)
        return acct
    }

    private suspend fun ensureActiveToken(explicitToken: String?): Pair<String, Account?> {
        if (!explicitToken.isNullOrBlank()) return explicitToken to null
        val existing = currentAccount()
        if (existing != null && existing.token.isNotBlank()) return existing.token to existing
        val created = autoRegister()
        return created.token to created
    }

    /**
     * Jika token aktif ditolak 401 (kedaluwarsa), bersihkan cookie lalu coba login ulang 1x
     * memakai kredensial akun tersimpan. Tidak pernah membuat akun baru otomatis pada 429.
     */
    private suspend fun authenticatedRequest(
        method: String,
        path: String,
        body: JSONObject? = null,
        explicitToken: String? = null
    ): Pair<JSONObject, Account?> {
        val (tok, acct) = ensureActiveToken(explicitToken)
        return try {
            apiRequest(method, path, body, tok) to acct
        } catch (err: RchHttpShared.HttpStatusException) {
            if (err.statusCode == 401 && explicitToken.isNullOrBlank() && acct != null && acct.password.isNotBlank()) {
                cookieJar.clear()
                val reLogin = try {
                    apiRequest(
                        "POST",
                        "/auth/login",
                        JSONObject().apply {
                            put("username", acct.username)
                            put("password", acct.password)
                        }
                    )
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Exception) {
                    null
                }
                val refreshedToken = reLogin?.optString("token").orEmpty()
                if (refreshedToken.isNotBlank()) {
                    val updated = acct.copy(
                        token = refreshedToken,
                        savedAtMs = System.currentTimeMillis(),
                        me = reLogin?.optJSONObject("me") ?: acct.me
                    )
                    activateAccount(updated)
                    return apiRequest(method, path, body, refreshedToken) to updated
                }
                resetSession()
            }
            throw err
        }
    }

    suspend fun ping(): JSONObject {
        val start = System.currentTimeMillis()
        return try {
            val data = apiRequest("GET", "/ping")
            fmtOut(start, JSONObject().put("data", data))
        } catch (err: Exception) {
            val httpErr = err as? RchHttpShared.HttpStatusException
            fmtErr(start, err, httpErr?.statusCode, httpErr?.retryAfterSec)
        }
    }

    suspend fun register(username: String, password: String, name: String? = null): JSONObject {
        val start = System.currentTimeMillis()
        return try {
            if (username.isBlank() || password.isBlank()) {
                throw IllegalArgumentException("username dan password wajib diisi")
            }
            cookieJar.clear()
            val displayName = if (name.isNullOrBlank()) username else name
            val data = apiRequest(
                "POST",
                "/auth/register",
                JSONObject().apply {
                    put("username", username.trim())
                    put("password", password)
                    put("name", displayName.trim())
                    put("cf", "")
                }
            )
            val tok = data.optString("token")
            if (tok.isNotBlank()) {
                activateAccount(
                    Account(
                        username = username.trim(),
                        password = password,
                        token = tok,
                        name = displayName.trim(),
                        savedAtMs = System.currentTimeMillis(),
                        me = data.optJSONObject("me")
                    )
                )
            }
            fmtOut(start, JSONObject().apply {
                put("username", username.trim())
                put("token", data.opt("token") ?: JSONObject.NULL)
                put("me", data.opt("me") ?: JSONObject.NULL)
            })
        } catch (err: Exception) {
            val httpErr = err as? RchHttpShared.HttpStatusException
            fmtErr(start, err, httpErr?.statusCode, httpErr?.retryAfterSec)
        }
    }

    suspend fun login(username: String, password: String): JSONObject {
        val start = System.currentTimeMillis()
        return try {
            if (username.isBlank() || password.isBlank()) {
                throw IllegalArgumentException("username dan password wajib diisi")
            }
            cookieJar.clear()
            val data = apiRequest(
                "POST",
                "/auth/login",
                JSONObject().apply {
                    put("username", username.trim())
                    put("password", password)
                }
            )
            val tok = data.optString("token")
            if (tok.isNotBlank()) {
                activateAccount(
                    Account(
                        username = username.trim(),
                        password = password,
                        token = tok,
                        name = data.optJSONObject("me")?.optString("name").orEmpty().ifBlank { username.trim() },
                        savedAtMs = System.currentTimeMillis(),
                        me = data.optJSONObject("me")
                    )
                )
            }
            fmtOut(start, JSONObject().apply {
                put("username", username.trim())
                put("token", data.opt("token") ?: JSONObject.NULL)
                put("me", data.opt("me") ?: JSONObject.NULL)
            })
        } catch (err: Exception) {
            val httpErr = err as? RchHttpShared.HttpStatusException
            fmtErr(start, err, httpErr?.statusCode, httpErr?.retryAfterSec)
        }
    }

    suspend fun me(token: String? = null): JSONObject {
        val start = System.currentTimeMillis()
        return try {
            val (data, acct) = authenticatedRequest("GET", "/me", null, token)
            fmtOut(start, JSONObject().apply {
                put("token", acct?.token ?: token ?: "")
                if (acct != null) {
                    put("account", JSONObject().put("username", acct.username))
                }
                put("me", data)
            })
        } catch (err: Exception) {
            val httpErr = err as? RchHttpShared.HttpStatusException
            fmtErr(start, err, httpErr?.statusCode, httpErr?.retryAfterSec)
        }
    }

    suspend fun react(
        link: String,
        emojis: Any? = "👍,❤️,🔥",
        kind: String = "react",
        token: String? = null
    ): JSONObject {
        val start = System.currentTimeMillis()
        return try {
            if (link.isBlank()) throw IllegalArgumentException("link postingan saluran wajib diisi")
            val rest = when (emojis) {
                is List<*> -> emojis.joinToString(",")
                else -> emojis?.toString()?.takeIf { it.isNotBlank() } ?: "👍"
            }
            val (data, acct) = authenticatedRequest(
                "POST",
                "/react",
                JSONObject().apply {
                    put("kind", kind)
                    put("link", ReactionWhatsAppScript.normalizeChannelLink(link))
                    put("rest", rest)
                },
                token
            )
            fmtOut(start, JSONObject().apply {
                put("kind", kind)
                put("link", link)
                put("rest", rest)
                if (acct != null) put("account", JSONObject().put("username", acct.username))
                put("result", data)
            })
        } catch (err: Exception) {
            val httpErr = err as? RchHttpShared.HttpStatusException
            fmtErr(start, err, httpErr?.statusCode, httpErr?.retryAfterSec)
        }
    }

    suspend fun vote(
        link: String,
        choice: String = "A",
        kind: String = "vote",
        token: String? = null
    ): JSONObject {
        val start = System.currentTimeMillis()
        return try {
            if (link.isBlank()) throw IllegalArgumentException("link polling saluran wajib diisi")
            val c = choice.ifBlank { "A" }.uppercase(Locale.US)
            if (c != "A" && c != "B") throw IllegalArgumentException("choice harus A atau B")
            val (data, acct) = authenticatedRequest(
                "POST",
                "/react",
                JSONObject().apply {
                    put("kind", kind)
                    put("link", ReactionWhatsAppScript.normalizeChannelLink(link))
                    put("rest", c)
                },
                token
            )
            fmtOut(start, JSONObject().apply {
                put("kind", kind)
                put("link", link)
                put("choice", c)
                if (acct != null) put("account", JSONObject().put("username", acct.username))
                put("result", data)
            })
        } catch (err: Exception) {
            val httpErr = err as? RchHttpShared.HttpStatusException
            fmtErr(start, err, httpErr?.statusCode, httpErr?.retryAfterSec)
        }
    }

    suspend fun track(imageInput: String, token: String? = null): JSONObject {
        val start = System.currentTimeMillis()
        return try {
            if (imageInput.isBlank()) throw IllegalArgumentException("path file atau data base64 QRIS wajib diisi")
            var image = imageInput
            if (!imageInput.startsWith("data:image")) {
                val f = File(imageInput)
                if (f.exists()) {
                    val b64 = Base64.encodeToString(f.readBytes(), Base64.NO_WRAP)
                    image = "data:image/png;base64,$b64"
                }
            }
            val (data, acct) = authenticatedRequest(
                "POST",
                "/track",
                JSONObject().put("image", image),
                token
            )
            fmtOut(start, JSONObject().apply {
                if (acct != null) put("account", JSONObject().put("username", acct.username))
                put("result", data)
            })
        } catch (err: Exception) {
            val httpErr = err as? RchHttpShared.HttpStatusException
            fmtErr(start, err, httpErr?.statusCode, httpErr?.retryAfterSec)
        }
    }
}

enum class RchProvider(val label: String) {
    AUTO("Auto"),
    API_CLOUD("API-Cloud"),
    SYRAX("Syrax"),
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
    val rawJson: String = ""
)

object ReactionSaluranEngine {
    const val MIN_REQUEST_INTERVAL_MS = 10_000L

    private val healthMap = ConcurrentHashMap<RchProvider, RchProviderHealth>()
    private val inFlightMutex = Mutex()
    private val nextAllowedRequestAtMs = AtomicLong(0L)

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
        listOf(RchProvider.API_CLOUD, RchProvider.SYRAX, RchProvider.SHIROKO)
            .associateWith { getHealth(it) }

    fun totalCookieCount(): Int =
        ReactionWhatsAppScript.cookieJar.count() +
            SyraxRchScript.cookieJar.count() +
            ShirokoRchScript.cookieJar.count()

    private val REACTION_ORIGINS = listOf(
        "https://reaction-whatsaap.vercel.app",
        "https://api-cloud.my.id",
        "https://rch.syrax.biz.id",
        "https://rch.rapxz.my.id",
        "https://react.nexapanel.my.id"
    )

    private fun runOnMainSafe(block: () -> Unit) {
        try {
            val mainLooper = Looper.getMainLooper()
            if (mainLooper == null || Looper.myLooper() == mainLooper) {
                block()
            } else {
                Handler(mainLooper).post {
                    try {
                        block()
                    } catch (_: Throwable) {
                    }
                }
            }
        } catch (_: Throwable) {
        }
    }

    @Suppress("DEPRECATION")
    private fun clearWebViewFormAndAuth(context: Context) {
        runCatching {
            val db = WebViewDatabase.getInstance(context)
            db.clearFormData()
            db.clearHttpAuthUsernamePassword()
        }
    }

    fun evictIdleConnections() {
        runCatching { RchHttpShared.baseClient.connectionPool.evictAll() }
    }

    fun clearAllCookies() {
        ReactionWhatsAppScript.clearCookies()
        SyraxRchScript.clearCookies()
        ShirokoRchScript.clearCookies()
        evictIdleConnections()
    }

    /**
     * Pembersihan otomatis di belakang layar (tanpa klik UI & tidak bergantung Context):
     * seluruh cookie WebView, WebStorage (localStorage/IndexedDB/WebSQL),
     * serta form/auth history WebViewDatabase bila Context tersedia.
     */
    fun clearReactionOriginsData(context: Context? = null) {
        val appCtx = context?.applicationContext
        runOnMainSafe {
            runCatching {
                val cm = CookieManager.getInstance()
                cm.removeAllCookies(null)
                cm.flush()
            }
            runCatching { WebStorage.getInstance().deleteAllData() }
            if (appCtx != null) {
                clearWebViewFormAndAuth(appCtx)
            }
        }
    }

    /**
     * Pembersihan penuh (tombol Reset / Hapus Cookie & Histori):
     * OkHttp jars, connection pool, semua cookie WebView, seluruh WebStorage, & WebViewDatabase.
     */
    fun clearAllBrowserAndSessionData(context: Context? = null) {
        clearAllCookies()
        ShirokoRchScript.resetSession()
        clearReactionOriginsData(context)
    }

    fun resetCircuitBreakers() {
        healthMap.replaceAll { _, h ->
            h.copy(consecutiveFailures = 0, circuitOpenUntilMs = 0L, lastStatus = "Siap")
        }
    }

    private fun updateHealthFromResponse(
        provider: RchProvider,
        json: JSONObject,
        latencyMs: Long
    ) {
        val now = System.currentTimeMillis()
        val prev = getHealth(provider)
        val ok = json.optBoolean("status", false)
        val httpStatus = json.optInt("httpStatus", 0).takeIf { it > 0 }
        val retryAfterSec = json.optLong("retryAfterSec", 0L).takeIf { it > 0L }
            ?: json.optLong("remaining", 0L).takeIf { it > 0L && httpStatus == 429 }

        val quotaObj = json.optJSONObject("result")?.optJSONObject("quota")
            ?: json.optJSONObject("quota")
        val qRem = quotaObj?.let { if (it.has("remaining")) it.optInt("remaining") else null } ?: prev.lastQuotaRemaining
        val qLim = quotaObj?.let { if (it.has("limit")) it.optInt("limit") else null } ?: prev.lastQuotaLimit
        val qReset = quotaObj?.optString("reset")?.takeIf { it.isNotBlank() } ?: prev.lastQuotaReset

        val updated = when {
            ok -> prev.copy(
                consecutiveFailures = 0,
                circuitOpenUntilMs = 0L,
                lastLatencyMs = latencyMs,
                lastStatus = "Aktif",
                lastQuotaRemaining = qRem,
                lastQuotaLimit = qLim,
                lastQuotaReset = qReset
            )
            httpStatus == 429 -> {
                val waitSec = retryAfterSec ?: 30L
                prev.copy(
                    cooldownUntilMs = now + waitSec * 1000L,
                    lastLatencyMs = latencyMs,
                    lastStatus = "Cooldown ${waitSec}d",
                    lastQuotaRemaining = qRem,
                    lastQuotaLimit = qLim,
                    lastQuotaReset = qReset
                )
            }
            httpStatus == 530 || httpStatus == 502 || httpStatus == 503 || httpStatus == 504 || httpStatus == 404 || httpStatus == null -> {
                val fails = prev.consecutiveFailures + 1
                val openCircuit = httpStatus == 530 || httpStatus == 404 || fails >= 2
                prev.copy(
                    consecutiveFailures = fails,
                    circuitOpenUntilMs = if (openCircuit) now + 60_000L else prev.circuitOpenUntilMs,
                    lastLatencyMs = latencyMs,
                    lastStatus = if (httpStatus != null) "HTTP $httpStatus" else "Koneksi gagal",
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

    suspend fun refreshSyraxCooldown(): Long {
        val t0 = System.currentTimeMillis()
        return try {
            val json = SyraxRchScript.cooldown()
            val latency = System.currentTimeMillis() - t0
            val rem = json.optLong("remaining", 0L).coerceAtLeast(0L)
            if (json.optBoolean("status", false) && rem > 0L) {
                val prev = getHealth(RchProvider.SYRAX)
                healthMap[RchProvider.SYRAX] = prev.copy(
                    cooldownUntilMs = System.currentTimeMillis() + rem * 1000L,
                    lastLatencyMs = latency,
                    lastStatus = "Cooldown ${rem}d"
                )
            } else {
                updateHealthFromResponse(RchProvider.SYRAX, json, latency)
            }
            rem
        } finally {
            SyraxRchScript.clearCookies()
            evictIdleConnections()
        }
    }

    suspend fun execute(
        selectedProvider: RchProvider,
        isVote: Boolean,
        channelUrl: String,
        value: String,
        useProxyFallback: Boolean = false,
        context: Context? = null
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
            if (cleanUrl.isBlank() || !cleanUrl.contains("whatsapp.com/channel/")) {
                return RchExecutionResult(
                    success = false,
                    providerUsed = null,
                    message = "Link postingan Saluran WhatsApp tidak valid"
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
                    message = "API-Cloud hanya mendukung Reaction. Pilih Syrax, Shiroko, atau Auto untuk Vote."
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

            didSendRequest = true
            val baseCandidates = when (selectedProvider) {
                RchProvider.AUTO -> if (isVote) listOf(RchProvider.SYRAX, RchProvider.SHIROKO)
                else listOf(RchProvider.API_CLOUD, RchProvider.SYRAX, RchProvider.SHIROKO)
                else -> listOf(selectedProvider)
            }

            val now = System.currentTimeMillis()
            val attempts = mutableListOf<String>()
            var lastJson = JSONObject()
            var lastProvider: RchProvider? = null
            var lastHttp: Int? = null
            var bestCooldownSec = 0L
            var lastMessage = "Semua provider sedang tidak tersedia"

            val ordered = if (selectedProvider == RchProvider.AUTO) {
                val ready = baseCandidates.filter { p ->
                    val h = getHealth(p)
                    h.circuitOpenUntilMs <= now && h.cooldownUntilMs <= now
                }
                if (ready.isNotEmpty()) {
                    baseCandidates.filter { it !in ready }.forEach { p ->
                        val h = getHealth(p)
                        val waitSec = ((maxOf(h.circuitOpenUntilMs, h.cooldownUntilMs) - now) / 1000L).coerceAtLeast(1L)
                        attempts.add("${p.label}: dilewati (${h.lastStatus}, ~${waitSec}d)")
                    }
                    ready
                } else {
                    baseCandidates.sortedBy {
                        val h = getHealth(it)
                        maxOf(h.circuitOpenUntilMs, h.cooldownUntilMs)
                    }
                }
            } else {
                baseCandidates
            }

            for (provider in ordered) {
                val t0 = System.currentTimeMillis()
                val json = when (provider) {
                    RchProvider.API_CLOUD -> ReactionWhatsAppScript.react(cleanUrl, value, useProxyFallback)
                    RchProvider.SYRAX -> if (isVote) SyraxRchScript.vote(cleanUrl, value) else SyraxRchScript.react(cleanUrl, value)
                    RchProvider.SHIROKO -> if (isVote) ShirokoRchScript.vote(cleanUrl, value) else ShirokoRchScript.react(cleanUrl, value)
                    RchProvider.AUTO -> continue
                }
                val latency = System.currentTimeMillis() - t0
                updateHealthFromResponse(provider, json, latency)
                val h = getHealth(provider)
                lastJson = json
                lastProvider = provider
                lastHttp = json.optInt("httpStatus", 0).takeIf { it > 0 }

                if (json.optBoolean("status", false)) {
                    attempts.add("${provider.label}: OK (${latency}ms)")
                    val okMsg = json.optString("message")
                        .ifBlank { if (isVote) "Vote terkirim via ${provider.label}" else "Reaction terkirim via ${provider.label}" }
                    return RchExecutionResult(
                        success = true,
                        providerUsed = provider,
                        message = okMsg,
                        httpStatus = lastHttp,
                        quotaRemaining = h.lastQuotaRemaining,
                        quotaLimit = h.lastQuotaLimit,
                        latencyMs = latency,
                        attempts = attempts,
                        rawJson = json.toString(2)
                    )
                }

                val errMsg = json.optString("error").ifBlank { "Gagal memproses permintaan" }
                attempts.add("${provider.label}: $errMsg (${latency}ms)")
                lastMessage = errMsg
                val cdSec = ((h.cooldownUntilMs - System.currentTimeMillis()) / 1000L).coerceAtLeast(0L)
                if (cdSec > bestCooldownSec) bestCooldownSec = cdSec
            }

            val finalHealth = lastProvider?.let { getHealth(it) }
            return RchExecutionResult(
                success = false,
                providerUsed = lastProvider,
                message = lastMessage,
                httpStatus = lastHttp,
                cooldownRemainingSec = bestCooldownSec,
                quotaRemaining = finalHealth?.lastQuotaRemaining,
                quotaLimit = finalHealth?.lastQuotaLimit,
                attempts = attempts,
                rawJson = if (lastJson.length() > 0) lastJson.toString(2) else ""
            )
        } finally {
            if (didSendRequest) {
                clearAllCookies()
                clearReactionOriginsData(context)
                nextAllowedRequestAtMs.set(System.currentTimeMillis() + MIN_REQUEST_INTERVAL_MS)
            }
            inFlightMutex.unlock()
        }
    }
}

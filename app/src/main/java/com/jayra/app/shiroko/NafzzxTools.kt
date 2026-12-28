package com.jayra.app.shiroko

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.random.Random

const val NAFZZX_BASE_URL = "https://nafzzxdevv.surnxuesk.biz.id"
const val NAFZZX_USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36"
val NAFZZX_JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

/** Error thrown by NafzzxTools, mirrors the JS Error(message) semantics. */
class NafzzxException(message: String) : Exception(message)

data class NafzzxCredentials(val username: String, val password: String)

data class NafzzxAccount(
    val username: String,
    val apiKey: String,
    val limit: Any?,
    val baseUrl: String?
)

data class NafzzxAuth(val apiKey: String, val account: NafzzxAccount?)

data class NafzzxResult(
    val status: Boolean,
    val action: String,
    val message: String,
    val data: Map<String, Any?>,
    val account: Map<String, Any?>?
)

private data class NafzzxResponse(val code: Int, val data: JSONObject)

/**
 * Kotlin port (1:1) of /data/ai-scraper/scripts/nafzzx-tools.js.
 * All network calls are sequential suspend calls backed by OkHttp + coroutines.
 */
class NafzzxTools(
    private val baseUrl: String = NAFZZX_BASE_URL,
    private val client: OkHttpClient = DefaultOkHttpClient
) {
    companion object {
        private val DefaultOkHttpClient: OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    fun generateRandomCredentials(): NafzzxCredentials {
        val randStr = randomBase36(7)                                    // Math.random().toString(36).substring(2, 9)
        val randNum = (100 + Random.nextInt(900)).toString() // Math.floor(100 + Math.random() * 900) -> 100..999
        val username = ("vamz_${randStr}_$randNum".lowercase().replace(Regex("[^a-z0-9_]"), "")).take(20)
        val password = "pass_${randomBase36(10)}"                        // Math.random().toString(36).substring(2, 12) -> 10 chars
        return NafzzxCredentials(username, password)
    }

    private fun randomBase36(length: Int): String {
        val chars = "0123456789abcdefghijklmnopqrstuvwxyz"
        return buildString {
            for (i in 0 until length) append(chars[Random.nextInt(chars.length)])
        }
    }

    private suspend fun request(method: String, url: String, body: JSONObject?, extraHeaders: Map<String, String>): NafzzxResponse {
        return withContext(Dispatchers.IO) {
            val builder = Request.Builder().url(url)
            when (method) {
                "GET" -> builder.get()
                "POST" -> builder.post(body!!.toString().toRequestBody(NAFZZX_JSON_MEDIA))
                else -> throw IllegalArgumentException("unsupported method $method")
            }
            extraHeaders.forEach { (k, v) -> builder.addHeader(k, v) }
            val response = client.newCall(builder.build()).execute()
            val text = response.body?.string().orEmpty()
            NafzzxResponse(response.code, runCatching { JSONObject(text) }.getOrNull() ?: JSONObject())
        }
    }

    suspend fun register(username: String? = null, password: String? = null): NafzzxAccount {
        val creds = if (username != null && password != null) NafzzxCredentials(username, password) else generateRandomCredentials()
        val body = JSONObject().put("username", creds.username).put("password", creds.password)
        val res = request("POST", "$baseUrl/auth/register", body, mapOf("Content-Type" to "application/json", "User-Agent" to NAFZZX_USER_AGENT))
        val data = res.data
        if (res.code !in 200..299 || !data.optBoolean("logged_in", false)) {
            throw NafzzxException(data.optString("message", "Gagal mendaftar akun di Nafzzx Tools"))
        }
        return NafzzxAccount(
            username = data.optString("username"),
            apiKey = data.optString("api_key"),
            limit = data.opt("limit"),
            baseUrl = data.opt("base_url") as? String
        )
    }

    suspend fun login(username: String, password: String): NafzzxAccount {
        val res = request("POST", "$baseUrl/auth/login",
            JSONObject().put("username", username).put("password", password),
            mapOf("Content-Type" to "application/json", "User-Agent" to NAFZZX_USER_AGENT))
        val data = res.data
        if (res.code !in 200..299 || !data.optBoolean("logged_in", false)) {
            throw NafzzxException(data.optString("message", "Gagal login ke Nafzzx Tools"))
        }
        return NafzzxAccount(
            username = data.optString("username"),
            apiKey = data.optString("api_key"),
            limit = data.opt("limit"),
            baseUrl = data.opt("base_url") as? String
        )
    }

    suspend fun ensureApiKey(apiKey: String?): NafzzxAuth {
        if (apiKey != null && apiKey.isNotBlank()) return NafzzxAuth(apiKey, null)
        val account = register()
        return NafzzxAuth(account.apiKey, account)
    }

    suspend fun vote(url: String, option: String, customApiKey: String? = null): NafzzxResult {
        if (url.isBlank() || option.isBlank()) {
            throw NafzzxException("Parameter url dan option wajib diisi!")
        }
        val auth = ensureApiKey(customApiKey)
        val params = ("$baseUrl/api/vote").toHttpUrl()!!.newBuilder()
            .addQueryParameter("key", auth.apiKey)
            .addQueryParameter("url", url.trim())
            .addQueryParameter("pesan", option.trim())
            .build()
        val res = request("GET", params.toString(), null, mapOf("User-Agent" to NAFZZX_USER_AGENT))
        val data = res.data
        val status = data.opt("status") === true
        return NafzzxResult(
            status = status,
            action = "channel_polling_vote",
            message = data.optString("message", "").takeIf { it.isNotBlank() }
                ?: if (status) "Vote berhasil dikirim" else "Gagal mengirim vote",
            data = mapOf(
                "target_url" to url as Any?,
                "selected_option" to option as Any?,
                "limit" to (data.opt("limit") ?: (auth.account?.limit ?: null)) as Any?
            ),
            account = auth.account?.let { mapOf("username" to it.username, "apiKey" to it.apiKey) }
        )
    }

    suspend fun react(url: String, emoji: String, customApiKey: String? = null): NafzzxResult {
        if (url.isBlank() || emoji.isBlank()) {
            throw NafzzxException("Parameter url dan emoji wajib diisi!")
        }
        val auth = ensureApiKey(customApiKey)
        val params = ("$baseUrl/api/rch").toHttpUrl()!!.newBuilder()
            .addQueryParameter("key", auth.apiKey)
            .addQueryParameter("url", url.trim())
            .addQueryParameter("reaction", emoji.trim())
            .build()
        val res = request("GET", params.toString(), null, mapOf("User-Agent" to NAFZZX_USER_AGENT))
        val data = res.data
        val status = data.opt("status") === true
        return NafzzxResult(
            status = status,
            action = "channel_message_reaction",
            message = data.optString("message", "").takeIf { it.isNotBlank() }
                ?: if (status) "Reaction berhasil dikirim" else "Gagal mengirim reaction",
            data = mapOf(
                "target_url" to url as Any?,
                "reaction_emoji" to emoji as Any?,
                "limit" to (data.opt("limit") ?: (auth.account?.limit ?: null)) as Any?
            ),
            account = auth.account?.let { mapOf("username" to it.username, "apiKey" to it.apiKey) }
        )
    }

    suspend fun amGen(customOrderId: String = "NafzzxOrder-VamzSpectre", customApiKey: String? = null): NafzzxResult {
        val auth = ensureApiKey(customApiKey)
        val res = request("POST", "$baseUrl/api/am/generate",
            JSONObject().put("key", auth.apiKey).put("customOrderId", customOrderId.trim()),
            mapOf("Content-Type" to "application/json", "User-Agent" to NAFZZX_USER_AGENT))
        val data = res.data
        val success = data.opt("success") === true
        return NafzzxResult(
            status = success,
            action = "am_account_generate",
            message = data.optString("message", "").takeIf { it.isNotBlank() }
                ?: if (success) "Berhasil generate akun AM" else "Gagal generate akun AM",
            data = mapOf(
                "email" to data.optString("email", null) as Any?,
                "inboxLink" to data.optString("inboxLink", null) as Any?,
                "customOrderId" to customOrderId as Any?,
                "limit" to (data.opt("limit") ?: (auth.account?.limit ?: null)) as Any?
            ),
            account = auth.account?.let { mapOf("username" to it.username, "apiKey" to it.apiKey) }
        )
    }
}

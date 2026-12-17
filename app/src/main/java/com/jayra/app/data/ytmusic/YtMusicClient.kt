package com.jayra.app.data.ytmusic

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Headers
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.Response
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.math.pow
import kotlin.math.min

class YtMusicClient(private val context: Context) {

    private val prefs: SharedPreferences by lazy {
        context.getSharedPreferences("ytmusic_prefs", Context.MODE_PRIVATE)
    }

    private val TAG = "YtMusicClient"

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    // Constants from Node.js script
    private val GL = "ID"
    private val HL = "en"
    private val TIMEOUT = 30000
    private val MAX_ATTEMPTS = 12
    private val FALLBACK_CLIENT_VERSION = "1.20261213.16.00"

    private val UA_DESKTOP = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
    private val UA_IOS = "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)"
    private val MUSIC_API = "https://music.youtube.com/youtubei/v1/"
    private val YT_API = "https://www.youtube.com/youtubei/v1/"

    private var clientVersion: String = FALLBACK_CLIENT_VERSION
    private var sessionReady = false

    // ──────────────────────────────────────────────────────────────
    // Public API
    // ──────────────────────────────────────────────────────────────

    /** Ensure session is initialized (fetch INNERTUBE_CLIENT_VERSION) */
    suspend fun ensureSession() {
        if (sessionReady) return
        try {
            val request = Request.Builder()
                .url("https://music.youtube.com/")
                .header("User-Agent", UA_DESKTOP)
                .header("Accept-Language", "$HL,en;q=0.9")
                .build()
            val response = httpClient.newCall(request).execute()
            if (response.isSuccessful && response.body != null) {
                val html = response.body!!.string()
                // Extract INNERTUBE_CLIENT_VERSION
                val regex = """INNERTUBE_CLIENT_VERSION\\?"\s*:\s*"([\d.]+)"""
                val match = Regex(regex).find(html)
                if (match != null) {
                    clientVersion = match.groupValues[1]
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "ensureSession failed, using fallback", e)
        }
        sessionReady = true
    }

    /** POST to music.youtube.com/youtubei/v1/endpoint with retry/backoff */
    @Throws(Exception::class)
    private suspend fun callMusic(endpoint: String, payload: JSONObject): JSONObject {
        val url = "${MUSIC_API}${endpoint}?prettyPrint=false"
        val headers = mapOf(
            "Content-Type" to "application/json",
            "User-Agent" to UA_DESKTOP,
            "Origin" to "https://music.youtube.com",
            "X-Youtube-Client-Name" to "67",
            "X-Youtube-Client-Version" to clientVersion,
            "Accept-Language" to "$HL,en;q=0.9"
        )

        var lastError: Exception? = null

                for (attempt in 0 until MAX_ATTEMPTS) {
            try {
                val requestBody = payload.toString().toRequestBody("application/json".toMediaType())
                val request = Request.Builder()
                    .url(url)
                    .post(requestBody)
                    .addHeader("Content-Type", "application/json")
                    .addHeader("User-Agent", UA_DESKTOP)
                    .addHeader("Origin", "https://music.youtube.com")
                    .addHeader("X-Youtube-Client-Name", "67")
                    .addHeader("X-Youtube-Client-Version", clientVersion)
                    .addHeader("Accept-Language", "$HL,en;q=0.9")
                    .build()

                val response = httpClient.newCall(request).execute()
                if (response.isSuccessful && response.body != null) {
                    return JSONObject(response.body!!.string())
                }
                lastError = Exception("HTTP ${response.code}")
                if (attempt < MAX_ATTEMPTS - 1) {
                    val status = response.code
                    val shouldRetry = status >= 500 || status == 403 || status == 429 || status == 400
                    if (shouldRetry) {
                        Thread.sleep(min(20000, (1200 * Math.pow(2.0, attempt.toDouble())).toLong()))
                    } else break
                }
            } catch (e: Exception) {
                lastError = e
                if (attempt < MAX_ATTEMPTS - 1) {
                    Thread.sleep(min(20000, (1200 * Math.pow(2.0, attempt.toDouble())).toLong()))
                } else break
            }
        }
        throw lastError ?: IllegalStateException("Request failed after max retries")
    }

    /** Browse endpoint */
    @Throws(Exception::class)
    suspend fun browse(browseId: String, params: JSONObject? = null, continuation: String? = null): JSONObject {
        val body = JSONObject().put("context", webRemixContext()).put("browseId", browseId)
        params?.let { body.put("params", it) }
        continuation?.let { body.put("continuation", it) }
        return callMusic("browse", body)
    }

    /** Search endpoint */
    @Throws(Exception::class)
    suspend fun search(query: String, params: JSONObject? = null, continuation: String? = null): JSONObject {
        val body = JSONObject().put("context", webRemixContext()).put("query", query)
        params?.let { body.put("params", it) }
        continuation?.let { body.put("continuation", it) }
        return callMusic("search", body)
    }

    /** Player probe with multiple clients (IOS, WEB_REMIX, ANDROID_VR) */
    @Throws(Exception::class)
    suspend fun probePlayer(videoId: String): JSONObject? {
        val clients = listOf(
            PlayerClient(
                id = "IOS",
                base = YT_API,
                headers = mapOf(
                    "User-Agent" to UA_IOS,
                    "X-Ios-Bundle-Identifier" to "com.google.ios.youtube"
                ),
                context = mapOf(
                    "context" to mapOf(
                        "client" to mapOf(
                            "clientName" to "IOS",
                            "clientVersion" to "20.10.4",
                            "deviceModel" to "iPhone16,2",
                            "osName" to "iPhone",
                            "osVersion" to "18.3.2.21E236",
                            "hl" to HL,
                            "gl" to GL,
                            "utcOffsetMinutes" to 420,
                            "timeZone" to "Asia/Jakarta"
                        )
                    )
                )
            ),
            PlayerClient(
                id = "WEB_REMIX",
                base = MUSIC_API,
                headers = mapOf(
                    "User-Agent" to UA_DESKTOP,
                    "X-Youtube-Client-Name" to "67",
                    "X-Youtube-Client-Version" to clientVersion
                ),
                context = mapOf(
                    "context" to mapOf(
                        "client" to mapOf(
                            "hl" to HL,
                            "gl" to GL,
                            "clientName" to "WEB_REMIX",
                            "clientVersion" to clientVersion
                        )
                    )
                )
            ),
            PlayerClient(
                id = "ANDROID_VR",
                base = YT_API,
                headers = mapOf(
                    "User-Agent" to "com.google.android.apps.youtube.vr.oculus/1.61.48 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
                ),
                context = mapOf(
                    "context" to mapOf(
                        "client" to mapOf(
                            "clientName" to "ANDROID_VR",
                            "clientVersion" to "1.61.48",
                            "deviceMake" to "Oculus",
                            "deviceModel" to "Quest 3",
                            "osName" to "Android",
                            "osVersion" to "12L",
                            "androidSdkVersion" to 32,
                            "hl" to HL,
                            "gl" to GL
                        )
                    )
                )
            )
        )

        for (client in clients) {
            try {
                if (client.id == "WEB_REMIX") ensureSession()
                val body = JSONObject(client.context).put("videoId", videoId).put("contentCheckOk", true).put("racyCheckOk", true)
                val url = "${client.base}player?prettyPrint=false"
                val requestBody = body.toString().toRequestBody("application/json".toMediaType())
                val builder = Request.Builder()
                    .url(url)
                    .post(requestBody)
                    .header("Content-Type", "application/json")
                    .header("Accept-Language", "$HL,en;q=0.9")
                client.headers.forEach { (k, v) -> builder.addHeader(k, v) }
                val request = builder.build()

                val response = httpClient.newCall(request).execute()
                if (response.isSuccessful && response.body != null) {
                    val data = JSONObject(response.body!!.string())
                    val status = data.optJSONObject("playabilityStatus")?.optString("status") ?: ""
                    val sd = data.optJSONObject("streamingData")
                    val formats = (sd?.optJSONArray("formats") ?: JSONArray()).toList<JSONObject>() + (sd?.optJSONArray("adaptiveFormats") ?: JSONArray()).toList<JSONObject>()
                    if (status == "OK" && formats.isNotEmpty()) {
                        return data
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Probe ${client.id} failed", e)
            }
        }
        return null
    }

    // ──────────────────────────────────────────────────────────────
    // Helpers
    // ──────────────────────────────────────────────────────────────

    private fun webRemixContext(): JSONObject {
        return JSONObject().put("client", JSONObject().put("hl", HL).put("gl", GL).put("clientName", "WEB_REMIX").put("clientVersion", clientVersion))
    }

    private fun JSONArray.toList(): List<JSONObject> {
        val list = mutableListOf<JSONObject>()
        for (i in 0 until length()) {
            list.add(get(i) as JSONObject)
        }
        return list
    }

    // ──────────────────────────────────────────────────────────────
    // Data classes
    // ──────────────────────────────────────────────────────────────

    private data class PlayerClient(
        val id: String,
        val base: String,
        val headers: Map<String, String>,
        val context: Map<String, Any>
    )
}
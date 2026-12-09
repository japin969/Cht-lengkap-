package com.jayra.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.TimeUnit

class JayraAiClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val deviceId: String = UUID.randomUUID().toString()
    private val chatId: String = UUID.randomUUID().toString()
    @Volatile
    private var sessionCookie: String? = null

    suspend fun streamOrFallback(
        prompt: String,
        model: String = "chat-model-reasoning",
        onDelta: suspend (String) -> Unit
    ): String = withContext(Dispatchers.IO) {
        val primary = tryUnlimitedAi(prompt, model, onDelta)
        if (primary.isNotBlank()) return@withContext primary
        val fallback = tryNexaDevFallback(prompt)
        if (fallback.isNotBlank()) {
            onDelta(fallback)
        }
        fallback
    }

    private suspend fun tryUnlimitedAi(
        prompt: String,
        model: String,
        onDelta: suspend (String) -> Unit
    ): String {
        return try {
            val isoFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            val nowIso = isoFormat.format(Date())

            val userMsg = JSONObject().apply {
                put("id", UUID.randomUUID().toString())
                put("role", "user")
                put("content", prompt)
                put("parts", JSONArray().put(JSONObject().put("type", "text").put("text", prompt)))
                put("createdAt", nowIso)
            }
            val assistantMsg = JSONObject().apply {
                put("id", UUID.randomUUID().toString())
                put("role", "assistant")
                put("content", "")
                put("parts", JSONArray().put(JSONObject().put("type", "text").put("text", "")))
                put("createdAt", nowIso)
            }
            val payload = JSONObject().apply {
                put("chatId", chatId)
                put("messages", JSONArray().put(userMsg).put(assistantMsg))
                put("selectedChatModel", model)
                put("selectedCharacter", JSONObject.NULL)
                put("selectedStory", JSONObject.NULL)
                put("deviceId", deviceId)
                put("locale", "id")
            }

            val reqBuilder = Request.Builder()
                .url("https://app.unlimitedai.chat/api/chat")
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .header("Content-Type", "application/json")
                .header("x-next-intl-locale", "id")
                .header("User-Agent", "Mozilla/5.0 (Android 14; Mobile; rv:144.0) Gecko/144.0 Firefox/144.0")
                .header("Referer", "https://app.unlimitedai.chat/id")
                .header("Origin", "https://app.unlimitedai.chat")
                .header("Accept", "application/json")

            sessionCookie?.let { reqBuilder.header("Cookie", it) }

            client.newCall(reqBuilder.build()).execute().use { res ->
                val cookies = res.headers("Set-Cookie")
                if (cookies.isNotEmpty()) {
                    sessionCookie = cookies.joinToString("; ") { it.substringBefore(";") }
                }
                if (!res.isSuccessful) return ""
                val source = res.body?.source() ?: return ""
                val sb = StringBuilder()
                var lastEmitMs = 0L

                while (!source.exhausted()) {
                    val line = source.readUtf8Line() ?: break
                    val trimmed = line.trim()
                    if (trimmed.isEmpty()) continue
                    try {
                        val obj = JSONObject(trimmed)
                        val type = obj.optString("type")
                        if (type == "delta") {
                            val delta = obj.optString("delta")
                            if (delta.isNotEmpty()) {
                                sb.append(delta)
                                val now = System.currentTimeMillis()
                                if (now - lastEmitMs >= 80L) {
                                    lastEmitMs = now
                                    onDelta(sb.toString())
                                }
                            }
                        } else if (type == "complete") {
                            break
                        }
                    } catch (_: Exception) { }
                }
                val finalOut = sb.toString().trim()
                if (finalOut.isNotEmpty()) onDelta(finalOut)
                finalOut
            }
        } catch (_: Exception) {
            ""
        }
    }

    private fun tryNexaDevFallback(prompt: String): String {
        return try {
            val encoded = URLEncoder.encode(prompt, "UTF-8")
            val req = Request.Builder()
                .url("https://api.nexadev.my.id/ai/gpt4?q=$encoded")
                .get()
                .header("User-Agent", "Mozilla/5.0 (Android 14; Mobile; rv:144.0) Gecko/144.0 Firefox/144.0")
                .header("Accept", "application/json")
                .build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return ""
                val raw = res.body?.string()?.trim() ?: return ""
                val obj = JSONObject(raw)
                if (!obj.optBoolean("status", false)) return ""
                val data = obj.optJSONObject("data")
                (data?.optString("message")?.takeIf { it.isNotBlank() }
                    ?: obj.optString("message").takeIf { it.isNotBlank() }
                    ?: "").trim()
            }
        } catch (_: Exception) {
            ""
        }
    }
}

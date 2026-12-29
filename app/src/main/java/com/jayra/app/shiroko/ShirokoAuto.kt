package com.jayra.app.shiroko

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

const val SHIROKO_BASE_DEFAULT = "https://rch.rapxz.my.id"
const val SHIROKO_POOL_FILE_NAME = ".shiroko_pool.json"
const val SHIROKO_MAX_NEW = 3
const val SHIROKO_MAX_POOL = 30
val SHIROKO_COST = mapOf("react" to 1, "react2" to 1, "vote" to 1, "vote2" to 1, "combo" to 2, "combovote" to 2)

private val SHIROKO_JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
private val SecureRandom = SecureRandom()

/** Error thrown by ShirokoAuto, mirrors the JS Error with status + data fields. */
class ShirokoException(message: String, val status: Int? = null, val data: Map<String, Any?>? = null) : Exception(message)

typealias ShirokoAccount = MutableMap<String, Any?>

data class ShirokoReactionResult(
    val ok: Boolean,
    val url: String,
    val emoji: String,
    val data: Map<String, Any?>?,
    val error: String?,
    val durationMs: Long
)

/**
 * Kotlin port (1:1) of /data/ai-scraper/scripts/shiroko-auto.js.
 * Pool persisted to context.filesDir/.shiroko_pool.json (MODE_PRIVATE equivalent).
 */
class ShirokoAuto(
    private val context: Context,
    private val baseUrl: String = SHIROKO_BASE_DEFAULT,
    private val client: OkHttpClient = DefaultClient
) {
    private val api = baseUrl.removeSuffix("/") + "/api"
    private val poolFile = File(context.filesDir, SHIROKO_POOL_FILE_NAME)
    private val maxNew = SHIROKO_MAX_NEW
    private val maxPool = SHIROKO_MAX_POOL
    private val cost = SHIROKO_COST
    private val poolMutex = Mutex()

    companion object {
        private val DefaultClient: OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    private fun toJsonObject(map: Map<String, Any?>): org.json.JSONObject {
        val obj = org.json.JSONObject()
        for ((k, v) in map) {
            when (v) {
                null -> obj.put(k, org.json.JSONObject.NULL)
                is Map<*, *> -> obj.put(k, toJsonObject(v as Map<String, Any?>))
                is List<*> -> obj.put(k, toJsonArray(v))
                is Number, is Boolean, is String -> obj.put(k, v)
                else -> obj.put(k, v.toString())
            }
        }
        return obj
    }

    private fun toJsonArray(list: List<*>): org.json.JSONArray {
        val arr = org.json.JSONArray()
        for (item in list) {
            when (item) {
                null -> arr.put(org.json.JSONObject.NULL)
                is Map<*, *> -> arr.put(toJsonObject(item as Map<String, Any?>))
                is List<*> -> arr.put(toJsonArray(item))
                is Number, is Boolean, is String -> arr.put(item)
                else -> arr.put(item.toString())
            }
        }
        return arr
    }

    private fun unwrapJson(value: Any?): Any? = when (value) {
        null, JSONObject.NULL -> null
        is JSONObject -> value.toMap()
        is JSONArray -> value.toList()
        else -> value
    }

    private fun JSONObject.toMap(): MutableMap<String, Any?> {
        val map = mutableMapOf<String, Any?>()
        val keys = keys()
        while (keys.hasNext()) {
            val k = keys.next()
            map[k] = unwrapJson(this.opt(k))
        }
        return map
    }

    private fun JSONArray.toList(): MutableList<Any?> {
        val list = mutableListOf<Any?>()
        for (i in 0 until length()) {
            list.add(unwrapJson(this.opt(i)))
        }
        return list
    }

    suspend fun loadPool(): MutableList<ShirokoAccount> {
        poolMutex.lock()
        return try {
            try {
                val text = poolFile.readText()
                val arr = JSONArray(text)
                val pool = mutableListOf<ShirokoAccount>()
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    pool.add(obj.toMap().toMutableMap() as ShirokoAccount)
                }
                pool
            } catch (_: Exception) {
                mutableListOf()
            }
        } finally {
            poolMutex.unlock()
        }
    }

    suspend fun savePool(pool: MutableList<ShirokoAccount>) {
        poolMutex.lock()
        try {
            val arr = JSONArray(pool.map { toJsonObject(it) })
            poolFile.bufferedWriter().use { it.write(arr.toString(2)) }
            poolFile.setReadable(true, false)
            poolFile.setWritable(true, false)
        } finally {
            poolMutex.unlock()
        }
    }

    private suspend fun call(method: String, endpoint: String, body: Map<String, Any?>?, token: String?): Map<String, Any?> =
        withContext(Dispatchers.IO) {
            val url = "$api$endpoint"
            val builder = Request.Builder().url(url)
            builder.addHeader("Content-Type", "application/json")
            builder.addHeader("X-Shiroko", "web")
            builder.addHeader("Accept", "application/json")
            token?.let { builder.addHeader("Authorization", "Bearer $it") }
            val requestBody = if (body == null) null else toJsonObject(body!!).toString().toRequestBody(SHIROKO_JSON_MEDIA)
            val req = when (method) {
                "GET" -> builder.get().build()
                "POST" -> builder.post(if (requestBody == null) "".toRequestBody(SHIROKO_JSON_MEDIA) else requestBody).build()
                else -> throw IllegalArgumentException("unsupported method $method")
            }
            val response = client.newCall(req).execute()
            val text = response.body?.string().orEmpty()
            val data = try {
                if (text.isNotBlank()) JSONObject(text).toMap() else emptyMap<String, Any?>()
            } catch (_: Exception) {
                mapOf("raw" to text)
            }
            if (!response.isSuccessful) {
                throw ShirokoException(data["error"]?.toString() ?: "HTTP ${response.code}", response.code, data)
            }
            data
        }

    private suspend fun withRetry(block: suspend () -> Map<String, Any?>): Map<String, Any?> {
        return try {
            block()
        } catch (e: ShirokoException) {
            if (e.status != 429) throw e
            delay(2500)
            block()
        }
    }

    fun genUsername(): String {
        val time = System.currentTimeMillis().toString(36) // Date.now().toString(36)
        val rand = ByteArray(2)
        SecureRandom.nextBytes(rand) // crypto.randomBytes(2).toString('hex')
        val hex = rand.joinToString("") { "%02x".format(it) }
        return ("sw$time$hex").take(20)
    }

    fun genPassword(): String {
        val bytes = ByteArray(12)
        SecureRandom.nextBytes(bytes) // crypto.randomBytes(12).toString('base64url')
        return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    suspend fun loginAccount(acc: ShirokoAccount): ShirokoAccount {
        val r = withRetry { call("POST", "/auth/login", mapOf("username" to acc["username"], "password" to acc["password"]), null) }
        acc["token"] = r["token"]
        acc["me"] = r["me"]
        return acc
    }

    suspend fun refresh(acc: ShirokoAccount): Map<String, Any?>? {
        if (acc["token"] != null) {
            try {
                acc["me"] = call("GET", "/me", null, acc["token"] as? String)
                return acc["me"] as? Map<String, Any?>
            } catch (e: ShirokoException) {
                if (e.status != 401) throw e
                acc["token"] = ""
            }
        }
        return try {
            loginAccount(acc)
            acc["me"] as? Map<String, Any?>
        } catch (e: ShirokoException) {
            if (e.status == 401 || e.status == 403) null else throw e
        }
    }

    suspend fun createAccount(pool: MutableList<ShirokoAccount>): ShirokoAccount {
        val username = genUsername()
        val password = genPassword()
        val r = withRetry { call("POST", "/auth/register", mapOf("username" to username, "password" to password, "name" to username, "cf" to ""), null) }
        val acc: ShirokoAccount = mutableMapOf(
            "username" to username,
            "password" to password,
            "token" to r["token"],
            "me" to r["me"],
            "createdAt" to System.currentTimeMillis()
        )
        pool.add(acc)
        if (pool.size > maxPool) pool.subList(0, pool.size - maxPool).clear()
        savePool(pool)
        println("  + akun baru: @$username")
        return acc
    }

    suspend fun pickAccount(pool: MutableList<ShirokoAccount>, cost: Int, maxNew: Int): ShirokoAccount? {
        var created = 0
        while (true) {
            for (acc in pool.toList()) {
                val me = refresh(acc) ?: continue
                val react = (me["react"] as? Map<*, *>) ?: emptyMap<Any?, Any?>()
                val unlimited = react["unlimited"] == true
                val left = (react["left"] as? Number)?.toInt() ?: 0
                if (unlimited || left >= cost) {
                    savePool(pool)
                    return acc
                }
            }
            if (created >= maxNew) return null
            try {
                createAccount(pool)
            } catch (e: ShirokoException) {
                if (e.status == 429) {
                    println("  ! registrasi akun baru dibatasi server (429), berhenti di sini")
                    return null
                }
                throw e
            }
            created++
        }
    }

    /**
     * 1:1 port of shiroko-auto.js run(kind, link, rest).
     * Per-akun: retry 429 sekali (2500ms), 402 rotasi, 403 buang dari pool, update pool + save.
     */
    suspend fun run(kind: String, link: String, rest: String?): Map<String, Any?> {
        val c = cost[kind] ?: throw ShirokoException("kind harus: ${cost.keys.joinToString(", ")}")
        if (kind.startsWith("vote") && !Regex("(?i)^[ab]$").matches(rest ?: "")) {
            throw ShirokoException("vote butuh a atau b")
        }
        val effectiveRest = rest ?: ""

        val pool = loadPool()
        val maxNew = this.maxNew
        var created = 0

        while (true) {
            val acc = pickAccount(pool, c, maxNew - created)
            if (acc == null) {
                throw ShirokoException("Tidak ada akun dengan $c jatah. Registrasi baru kemungkinan sedang dibatasi (429) — coba lagi nanti.")
            }
            try {
                val r = withRetry { call("POST", "/react", mapOf("kind" to kind, "link" to link, "rest" to effectiveRest), acc["token"] as? String) }
                val me = (acc["me"] as? MutableMap<String, Any?> ?: mutableMapOf<String, Any?>()).apply { put("react", r["react"]) }
                acc["me"] = me
                savePool(pool)
                println("✔ @${acc["username"]} — ${r["sent"]}/${r["total"]} terkirim")
                val results = r["results"]
                if (results is List<*>) {
                    for (x in results) {
                        val xm = x as? Map<*, *>
                        val ok = xm?.get("ok") == true
                        val text = xm?.get("text")?.toString() ?: ""
                        val err = xm?.get("err")
                        println("   ${if (ok) "✔" else "✖"} $text${if (err != null) " — $err" else ""}")
                    }
                }
                val react = (r["react"] as? Map<*, *>) ?: emptyMap<Any?, Any?>()
                val unlimited = react["unlimited"] == true
                val left = react["left"]?.toString()
                val max = react["max"]?.toString()
                println("   sisa: ${if (unlimited) "unlimited" else "$left/$max"}")
                return r
            } catch (e: ShirokoException) {
                when (e.status) {
                    402 -> {
                        if (e.data != null) {
                            val reactData = e.data["react"]
                            if (reactData != null) {
                                val me = (acc["me"] as? MutableMap<String, Any?> ?: mutableMapOf<String, Any?>()).apply { put("react", reactData) }
                                acc["me"] = me
                            }
                        }
                        savePool(pool)
                        println("  ! @${acc["username"]} jatah habis, rotasi…")
                        continue
                    }
                    403 -> {
                        println("  ! @${acc["username"]} diblokir, buang dari pool")
                        val i = pool.indexOfFirst { it === acc }
                        if (i != -1) pool.removeAt(i)
                        savePool(pool)
                        continue
                    }
                    else -> throw e
                }
            }
        }
    }
}

/**
 * Fitur reaction saluran (channel/channel message) — PARALEL.
 * Eksekusi reaction ke banyak akun / banyak target secara concurren (async/await, Dispatchers.IO).
 * Gagalnya satu akun tidak menghentikan task lain; hasil dikumpulkan per akun.
 */
class ChannelReactionRunner(private val shiroko: ShirokoAuto) {
    suspend fun runParallel(targets: List<Pair<String, String>>): List<ShirokoReactionResult> =
        withContext(Dispatchers.IO) {
            coroutineScope {
                targets.map { (url, emoji) ->
                    async {
                        val started = System.currentTimeMillis()
                        try {
                            val data = shiroko.run("react", url, emoji)
                            ShirokoReactionResult(ok = true, url = url, emoji = emoji, data = data, error = null, durationMs = System.currentTimeMillis() - started)
                        } catch (e: Exception) {
                            ShirokoReactionResult(ok = false, url = url, emoji = emoji, data = null, error = e.message, durationMs = System.currentTimeMillis() - started)
                        }
                    }
                }.map { it.await() }
            }
        }

    /** Sequential baseline (for comparison in tests). */
    suspend fun runSequential(targets: List<Pair<String, String>>): List<ShirokoReactionResult> {
        val results = mutableListOf<ShirokoReactionResult>()
        for ((url, emoji) in targets) {
            val started = System.currentTimeMillis()
            try {
                val data = shiroko.run("react", url, emoji)
                results += ShirokoReactionResult(ok = true, url = url, emoji = emoji, data = data, error = null, durationMs = System.currentTimeMillis() - started)
            } catch (e: Exception) {
                results += ShirokoReactionResult(ok = false, url = url, emoji = emoji, data = null, error = e.message, durationMs = System.currentTimeMillis() - started)
            }
        }
        return results
    }
}

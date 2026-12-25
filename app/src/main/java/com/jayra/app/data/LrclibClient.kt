package com.jayra.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class LrcLine(
    val startMs: Long,
    val text: String
)

data class LrcResult(
    val synced: Boolean,
    val lines: List<LrcLine>
)

object LrclibClient {
    private const val BASE = "https://lrclib.net/api"
    private const val UA = "JayraMusic/1.0 (Android)"

    fun cleanTitle(raw: String): String {
        return raw
            .replace(Regex("\\([^)]*\\)|\\[[^]]*\\]"), "")
            .replace(Regex("(?i)\\b(feat|ft)\\.?\\s+.*$"), "")
            .replace(Regex("(?i)\\b(official\\s*(music\\s*)?video|lyric\\s*video|audio|hd|4k)\\b"), "")
            .trim()
    }

    suspend fun fetchLyrics(title: String, artist: String, durationSec: Int = 0): LrcResult? =
        withContext(Dispatchers.IO) {
            val cleanedTitle = cleanTitle(title).ifBlank { title.trim() }
            val cleanedArtist = artist.split(",", "&", "feat.", "ft.").firstOrNull()?.trim().orEmpty()

            // 1. Exact get
            val exact = runCatching {
                val encT = URLEncoder.encode(cleanedTitle, "UTF-8")
                val encA = URLEncoder.encode(cleanedArtist, "UTF-8")
                val durParam = if (durationSec > 0) "&duration=$durationSec" else ""
                val json = getJson("$BASE/get?track_name=$encT&artist_name=$encA$durParam")
                json?.let { parseJsonObject(JSONObject(it)) }
            }.getOrNull()
            if (exact != null && exact.lines.isNotEmpty()) return@withContext exact

            // 2. Fallback search
            val searched = runCatching {
                val encQ = URLEncoder.encode("$cleanedTitle $cleanedArtist".trim(), "UTF-8")
                val raw = getJson("$BASE/search?q=$encQ") ?: return@runCatching null
                val arr = JSONArray(raw)
                var bestPlain: LrcResult? = null
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val parsed = parseJsonObject(obj)
                    if (parsed != null && parsed.synced && parsed.lines.isNotEmpty()) {
                        return@runCatching parsed
                    }
                    if (bestPlain == null && parsed != null && parsed.lines.isNotEmpty()) {
                        bestPlain = parsed
                    }
                }
                bestPlain
            }.getOrNull()
            searched
        }

    private fun parseJsonObject(obj: JSONObject): LrcResult? {
        val synced = obj.optString("syncedLyrics").trim()
        if (synced.isNotEmpty()) {
            val parsed = parseLrc(synced)
            if (parsed.isNotEmpty()) return LrcResult(synced = true, lines = parsed)
        }
        val plain = obj.optString("plainLyrics").trim()
        if (plain.isNotEmpty()) {
            val lines = plain.lines()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .map { LrcLine(startMs = 0L, text = it) }
            if (lines.isNotEmpty()) return LrcResult(synced = false, lines = lines)
        }
        return null
    }

    private fun parseLrc(lrc: String): List<LrcLine> {
        val regex = Regex("\\[(\\d{1,2}):(\\d{2})(?:\\.(\\d{1,3}))?](.*)")
        val out = mutableListOf<LrcLine>()
        for (line in lrc.lines()) {
            val m = regex.find(line.trim()) ?: continue
            val min = m.groupValues[1].toLongOrNull() ?: 0L
            val sec = m.groupValues[2].toLongOrNull() ?: 0L
            val fracRaw = m.groupValues[3]
            val ms = when (fracRaw.length) {
                1 -> (fracRaw.toLongOrNull() ?: 0L) * 100
                2 -> (fracRaw.toLongOrNull() ?: 0L) * 10
                3 -> fracRaw.toLongOrNull() ?: 0L
                else -> 0L
            }
            val text = m.groupValues[4].trim()
            if (text.isNotEmpty()) {
                out.add(LrcLine(startMs = min * 60_000 + sec * 1_000 + ms, text = text))
            }
        }
        return out.sortedBy { it.startMs }
    }

    private fun getJson(urlStr: String): String? {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8000
            readTimeout = 8000
            setRequestProperty("User-Agent", UA)
        }
        return try {
            if (conn.responseCode in 200..299) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else null
        } finally {
            conn.disconnect()
        }
    }
}

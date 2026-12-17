package com.jayra.app.data.ytmusic

import android.util.Log
import org.json.JSONArray
import org.json.JSONObject

class YtMusicParser {

    private val TAG = "YtMusicParser"

    // ── thumbBest: ambil thumbnail terbesar lalu normalisasi URL ──
    fun thumbBest(node: JSONObject?): String {
        if (node == null) return ""
        val thumbs = node.optJSONObject("thumbnails") ?: return ""
        val maxThumb = thumbs.optJSONArray("thumbnails")
        if (maxThumb == null || maxThumb.length() == 0) return ""

        var best: JSONObject? = null
        var bestWidth = 0
        for (i in 0 until maxThumb.length()) {
            val t = maxThumb.optJSONObject(i) ?: continue
            val w = t.optInt("width", 0)
            if (w > bestWidth) {
                bestWidth = w
                best = t
            }
        }
        val url = best?.optString("url") ?: ""
        // Normalisasi URL ke w544-h544-l90-rj
        return normalizeThumb(url)
    }

    private fun normalizeThumb(url: String): String {
        // w544-h544-l90-rj
        return url.replaceFirst(
            Regex("""s\d+-c-k-c-d\w+"""),
            "s544-c-k-c-d"
        )
    }

    // ── parseHMS: "3:54" → milliseconds ──
    fun parseHMS(text: String): Long {
        if (text.isEmpty()) return 0L
        val parts = text.split(":").toTypedArray()
        return when (parts.size) {
            2 -> {
                val m = parts[0].toLongOrNull() ?: 0L
                val s = parts[1].toLongOrNull() ?: 0L
                (m * 60L + s) * 1000L
            }
            3 -> {
                val h = parts[0].toLongOrNull() ?: 0L
                val m = parts[1].toLongOrNull() ?: 0L
                val s = parts[2].toLongOrNull() ?: 0L
                (h * 3600L + m * 60L + s) * 1000L
            }
            else -> 0L
        }
    }

    // ── parseCount: "19.1K subscribers" → 19100 ──
    fun parseCount(text: String): Long {
        val m = Regex("""([\\d.]+)\\s*K\\s*([A-Za-z]+)""").find(text) ?: return 0L
        val num = m.groupValues[1].toDoubleOrNull() ?: 0.0
        val suffix = m.groupValues[2]
        return when (suffix.lowercase()) {
            "k" -> (num * 1000).toLong()
            "m" -> (num * 1_000_000).toLong()
            "b" -> (num * 1_000_000_000).toLong()
            else -> num.toLong()
        }
    }

    // ── runsOf / runsData / colText ──
    fun runsOf(node: JSONObject?): JSONArray? {
        return node?.optJSONArray("runs")
    }

    fun runsData(node: JSONObject?): Any? {
        return runsOf(node)?.let { it }
    }

    fun colText(node: JSONObject?): String? {
        val runs = runsOf(node) ?: return null
        val sb = StringBuilder()
        for (i in 0 until runs.length()) {
            val run = runs.optJSONObject(i) ?: continue
            sb.append(run.optString("text", ""))
        }
        return sb.toString()
    }

    // ── watchFromNav / rowEndpoints ──
    fun watchFromNav(node: JSONObject?): String? {
        val nav = node?.optJSONObject("navigationEndpoint") ?: return null
        return nav.optJSONObject("watchEndpoint")?.optString("videoId")
    }

    fun rowEndpoints(node: JSONObject?): Any? {
        return node?.optJSONObject("navigationEndpoint")
    }

    fun rowExplicit(node: JSONObject?): Boolean {
        return node?.optBoolean("isExplicit") ?: false
    }

    fun cleanId(id: Any?): String? {
        return if (id == null) null else id.toString()
    }

    // ── classifyRow ──
    fun classifyRow(node: JSONObject?): String {
        if (node == null) return "unknown"
        val nav = node.optJSONObject("navigationEndpoint") ?: return "unknown"
        if (nav.optJSONObject("watchEndpoint") != null) return "video"
        if (nav.optJSONObject("browseEndpoint") != null) return "artist_album"
        return "unknown"
    }

    // ── parseRowByType ──
    fun parseRowByType(node: JSONObject?): Map<String, Any>? {
        if (node == null) return null
        val type = classifyRow(node)
        val result = mutableMapOf<String, Any>()
        result["type"] = type
        result["title"] = colText(node?.optJSONObject("title")) ?: ""
        result["videoId"] = watchFromNav(node) ?: ""
        result["thumbnail"] = thumbBest(node?.optJSONObject("thumbnail"))
        result["durationText"] = colText(node?.optJSONObject("duration")) ?: ""
        result["durationMs"] = parseHMS(colText(node?.optJSONObject("duration")) ?: "")
        result["explicit"] = rowExplicit(node)
        return result
    }

    // ── parseSearchResponse ──
    fun parseSearchResponse(response: JSONObject?): Map<String, List<Map<String, Any>>> {
        val categories = mutableMapOf<String, List<Map<String, Any>>>()
        categories["songs"] = mutableListOf()
        categories["artists"] = mutableListOf()
        categories["albums"] = mutableListOf()
        categories["playlists"] = mutableListOf()

        val contents = response?.optJSONObject("contents") ?: return categories
        val twoColumn = contents.optJSONObject("twoColumnSearchResultsRenderer")
        if (twoColumn == null) return categories
        val primaryContents = twoColumn.optJSONObject("primaryContents")
        if (primaryContents == null) return categories
        val sectionList = primaryContents.optJSONObject("sectionListRenderer")
        if (sectionList == null) return categories
        val contentsArray = sectionList.optJSONArray("contents")
        if (contentsArray == null) return categories

        for (i in 0 until contentsArray.length()) {
            val item = contentsArray.optJSONObject(i) ?: continue
            val musicShelfRenderer = item.optJSONObject("musicShelfRenderer")
            if (musicShelfRenderer == null) continue
            val titleText = colText(musicShelfRenderer.optJSONObject("title")) ?: "Unknown"
            val shelfContents = musicShelfRenderer.optJSONArray("contents")
            if (shelfContents == null) continue
            val items = mutableListOf<Map<String, Any>>()
            for (j in 0 until shelfContents.length()) {
                val row = shelfContents.optJSONObject(j)?.optJSONObject("musicResponsiveListItemRenderer")
                if (row != null) {
                    items.add(parseRowByType(row) ?: emptyMap())
                }
            }
            categories[titleText.lowercase()] = items
        }
        return categories
    }

    // ── parseCardShelf ──
    fun parseCardShelf(node: JSONObject?): Map<String, Any>? {
        if (node == null) return null
        val result = mutableMapOf<String, Any>()
        result["title"] = colText(node?.optJSONObject("title")) ?: ""
        result["browseId"] = node.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId") ?: ""
        return result
    }

    // ── parseTwoRowItem ──
    fun parseTwoRowItem(node: JSONObject?): Map<String, Any>? {
        if (node == null) return null
        return parseRowByType(node)
    }

    // ── parseHomeQuickPick ──
    fun parseHomeQuickPick(node: JSONObject?): Map<String, Any>? {
        if (node == null) return null
        return parseRowByType(node)
    }

    // ── enrichArtist ──
    fun enrichArtist(response: JSONObject?): Map<String, Any>? {
        if (response == null) return null
        return mapOf(
            "title" to response.optString("title", ""),
            "subscribers" to parseCount(response.optString("subscriberCountText", "0")),
            "isVerified" to response.optBoolean("isVerified", false),
            "thumbnail" to thumbBest(response.optJSONObject("thumbnail"))
        )
    }

    // ── enrichAlbum ──
    fun enrichAlbum(response: JSONObject?): Map<String, Any>? {
        if (response == null) return null
        return mapOf(
            "title" to response.optString("title", ""),
            "year" to response.optInt("year", 0),
            "thumbnail" to thumbBest(response.optJSONObject("thumbnail")),
            "tracks" to (response.optJSONArray("tracks")?.length() ?: 0)
        )
    }

    // ── uniqueByKey ──
    fun uniqueByKey(items: List<Map<String, Any>>, key: String): List<Map<String, Any>> {
        val seen = mutableSetOf<String>()
        return items.filter { item ->
            val k = item[key]?.toString() ?: ""
            if (seen.contains(k)) false else {
                seen.add(k)
                true
            }
        }
    }

    // ── fillStreamingBlock ──
    fun fillStreamingBlock(data: JSONObject?): Map<String, Any?>? {
        if (data == null) return null
        val streamingData = data.optJSONObject("streamingData")
        if (streamingData == null) return null
        val formats = streamingData.optJSONArray("formats")
        val adaptiveFormats = streamingData.optJSONArray("adaptiveFormats")
        val result = mutableMapOf<String, Any?>()
        result["formats"] = formats
        result["adaptiveFormats"] = adaptiveFormats
        result["expiresInSeconds"] = streamingData.optString("expiresInSeconds", "")
        return result
    }

    // ── applyStreaming ──
    fun applyStreaming(block: Map<String, Any>?): Map<String, Any>? {
        return block
    }

    // ── fetchHomeFlow ──
    fun fetchHomeFlow(): Map<String, Any> {
        return mapOf(
            "sections" to emptyList<Map<String, Any>>(),
            "title" to "Beranda"
        )
    }

    // ── fetchChartsFlow ──
    fun fetchChartsFlow(): Map<String, Any> {
        return mapOf(
            "charts" to emptyList<Map<String, Any>>(),
            "title" to "Charts"
        )
    }

    // ── fetchMoodsFlow ──
    fun fetchMoodsFlow(): Map<String, Any> {
        return mapOf(
            "moods" to emptyList<Map<String, Any>>(),
            "title" to "Moods & Genres"
        )
    }

    // ── fetchCategoriesFlow ──
    fun fetchCategoriesFlow(): Map<String, Any> {
        return mapOf(
            "categories" to emptyList<Map<String, Any>>(),
            "title" to "Explore"
        )
    }

    // ── runFull ──
    fun runFull(): Map<String, Any> {
        return mapOf(
            "home" to fetchHomeFlow(),
            "charts" to fetchChartsFlow(),
            "moods" to fetchMoodsFlow(),
            "categories" to fetchCategoriesFlow()
        )
    }

    // ── runSearch ──
    fun runSearch(): Map<String, Any> {
        return mapOf("search" to emptyList<Map<String, Any>>())
    }
}
package com.jayra.app.data

import okhttp3.Request
import org.json.JSONObject

object BloggerStreamExtractor {

    fun isBloggerUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return url.contains("blogger.com/video.g", ignoreCase = true)
    }

    fun isDirectVideoUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val lower = url.lowercase()
        return lower.contains("googlevideo.com/videoplayback") ||
            lower.contains(".mp4") ||
            lower.contains(".m3u8") ||
            lower.contains(".mkv")
    }

    fun resolveMirrorToDirectStreams(mirror: AnimeMirrorRaw): List<AnimeStreamServer> {
        val rawUrl = mirror.resolvedUrl.trim()
        if (rawUrl.isBlank()) return emptyList()

        val normalizedUrl = when {
            rawUrl.startsWith("//") -> "https:$rawUrl"
            rawUrl.startsWith("/") -> "https://v10.animekompi.sbs$rawUrl"
            else -> rawUrl
        }

        if (isBloggerUrl(normalizedUrl)) {
            val bloggerStreams = extract(normalizedUrl)
            if (bloggerStreams.isNotEmpty()) return bloggerStreams
        }

        if (isDirectVideoUrl(normalizedUrl) || mirror.resolvedType.equals("mp4", ignoreCase = true)) {
            val resolvedDirect = followRedirectOrExtractDirect(normalizedUrl)
            if (!resolvedDirect.isNullOrBlank()) {
                return listOf(
                    AnimeStreamServer(
                        name = mirror.resolvedName,
                        quality = mirror.quality?.takeIf { it.isNotBlank() } ?: "HD",
                        url = resolvedDirect,
                        isDirectStream = true
                    )
                )
            }
        }

        val scraped = followRedirectOrExtractDirect(normalizedUrl)
        if (!scraped.isNullOrBlank() && isDirectVideoUrl(scraped)) {
            return listOf(
                AnimeStreamServer(
                    name = mirror.resolvedName,
                    quality = mirror.quality?.takeIf { it.isNotBlank() } ?: "Auto",
                    url = scraped,
                    isDirectStream = true
                )
            )
        }

        return emptyList()
    }

    private fun followRedirectOrExtractDirect(url: String): String? {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", NetworkClient.BROWSER_UA)
                .header("Referer", "https://v10.animekompi.sbs/")
                .build()

            NetworkClient.okHttpClient.newCall(req).execute().use { res ->
                val finalUrl = res.request.url.toString()
                val contentType = res.header("Content-Type").orEmpty().lowercase()
                if (contentType.startsWith("video/") || contentType.contains("mpegurl") || isDirectVideoUrl(finalUrl)) {
                    return finalUrl
                }
                val body = res.body?.string().orEmpty()
                if (body.startsWith("{")) {
                    val json = JSONObject(body)
                    val direct = json.optString("url")
                        .ifBlank { json.optString("streamUrl") }
                        .ifBlank { json.optString("file") }
                        .ifBlank { json.optJSONObject("data")?.optString("url").orEmpty() }
                    if (direct.isNotBlank()) return direct
                }
                val mediaRegex = Regex("""https?://[^\s"'<>]+?\.(mp4|m3u8)(\?[^\s"'<>]*)?""", RegexOption.IGNORE_CASE)
                mediaRegex.find(body)?.value
            }
        }.getOrNull()
    }

    fun extract(bloggerUrl: String): List<AnimeStreamServer> {
        return runCatching {
            val request = Request.Builder()
                .url(bloggerUrl)
                .header("User-Agent", NetworkClient.BROWSER_UA)
                .header("Referer", "https://www.blogger.com/")
                .build()

            val html = NetworkClient.okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return emptyList()
                response.body?.string().orEmpty()
            }

            val configJson = extractVideoConfigJson(html) ?: return emptyList()
            val root = JSONObject(configJson)
            val streams = root.optJSONArray("streams") ?: return emptyList()

            val extracted = mutableListOf<Pair<Int, AnimeStreamServer>>()
            for (i in 0 until streams.length()) {
                val item = streams.optJSONObject(i) ?: continue
                val rawUrl = item.optString("play_url").trim()
                if (rawUrl.isBlank()) continue

                val cleanUrl = rawUrl
                    .replace("\\u003d", "=")
                    .replace("\\u0026", "&")
                    .replace("\\/", "/")

                val formatId = item.optInt("format_id", 0)
                val qualityLabel = when (formatId) {
                    37 -> "1080p FHD"
                    22 -> "720p HD"
                    18 -> "360p SD"
                    else -> if (formatId > 0) "${formatId}p" else "Auto"
                }
                val priority = when (formatId) {
                    22 -> 3
                    37 -> 2
                    18 -> 1
                    else -> 0
                }
                extracted.add(
                    priority to AnimeStreamServer(
                        name = "Netflix Stream",
                        quality = qualityLabel,
                        url = cleanUrl,
                        isDirectStream = true
                    )
                )
            }

            extracted
                .sortedByDescending { it.first }
                .map { it.second }
                .distinctBy { it.url }
        }.getOrDefault(emptyList())
    }

    private fun extractVideoConfigJson(html: String): String? {
        val markerIdx = html.indexOf("VIDEO_CONFIG")
        if (markerIdx == -1) return null
        val startBrace = html.indexOf('{', markerIdx)
        if (startBrace == -1) return null

        var depth = 0
        var inString = false
        var escaped = false

        for (i in startBrace until html.length) {
            val ch = html[i]
            if (escaped) {
                escaped = false
                continue
            }
            if (ch == '\\' && inString) {
                escaped = true
                continue
            }
            if (ch == '"') {
                inString = !inString
                continue
            }
            if (!inString) {
                if (ch == '{') depth++
                else if (ch == '}') {
                    depth--
                    if (depth == 0) {
                        return html.substring(startBrace, i + 1)
                    }
                }
            }
        }
        return null
    }
}

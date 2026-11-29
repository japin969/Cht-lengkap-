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
            lower.contains("pixeldrain.com/api/file/") ||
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

        val resolvedDirect = followRedirectOrExtractDirect(normalizedUrl)
        if (!resolvedDirect.isNullOrBlank() && isDirectVideoUrl(resolvedDirect)) {
            val cleanName = mirror.resolvedName
                .replace("(Tanpa Iklan)", "", ignoreCase = true)
                .replace("[ADS]", "", ignoreCase = true)
                .replace("[ADS", "", ignoreCase = true)
                .trim()
                .ifBlank { "Native HD" }
            val quality = mirror.quality?.takeIf { it.isNotBlank() }
                ?: when {
                    resolvedDirect.contains("pixeldrain.com", ignoreCase = true) -> "720p HD"
                    resolvedDirect.contains(".m3u8", ignoreCase = true) -> "HLS Auto"
                    else -> "HD"
                }
            return listOf(
                AnimeStreamServer(
                    name = cleanName,
                    quality = quality,
                    url = resolvedDirect,
                    isDirectStream = true
                )
            )
        }

        return emptyList()
    }

    private fun followRedirectOrExtractDirect(url: String): String? {
        if (url.contains("pixeldrain.com/u/", ignoreCase = true)) {
            val fileId = url.substringAfter("/u/").substringBefore("?").substringBefore("/").trim()
            if (fileId.isNotBlank()) {
                return "https://pixeldrain.com/api/file/$fileId"
            }
        }
        if (isDirectVideoUrl(url)) return url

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
                if (finalUrl.contains("pixeldrain.com/u/", ignoreCase = true)) {
                    val fileId = finalUrl.substringAfter("/u/").substringBefore("?").substringBefore("/").trim()
                    if (fileId.isNotBlank()) return "https://pixeldrain.com/api/file/$fileId"
                }

                val body = res.body?.string().orEmpty()
                if (body.trimStart().startsWith(0x7B.toChar())) {
                    val json = JSONObject(body)
                    val direct = json.optString("url")
                        .ifBlank { json.optString("streamUrl") }
                        .ifBlank { json.optString("file") }
                        .ifBlank { json.optJSONObject("data")?.optString("url").orEmpty() }
                    if (direct.isNotBlank()) return direct
                }

                val ogVideoRegex = Regex(
                    """<meta[^>]+property=["']og:video(?::secure_url|:url)?["'][^>]+content=["']([^"']+)["']""",
                    RegexOption.IGNORE_CASE
                )
                ogVideoRegex.find(body)?.groupValues?.getOrNull(1)?.let { ogUrl ->
                    if (ogUrl.isNotBlank()) return ogUrl.replace("&amp;", "&")
                }

                val pixelApiRegex = Regex("""https?://pixeldrain\.com/api/file/[A-Za-z0-9_-]+""", RegexOption.IGNORE_CASE)
                pixelApiRegex.find(body)?.value?.let { return it }

                if (finalUrl.contains("ok.ru", ignoreCase = true)) {
                    extractOkRuStream(body)?.let { return it }
                }

                if (body.contains("eval(function(p,a,c,k,e,")) {
                    val unpacked = unpackDeanEdwards(body)
                    extractMediaUrlFromText(unpacked)?.let { return it }
                }

                extractMediaUrlFromText(body)
            }
        }.getOrNull()
    }

    private fun extractOkRuStream(html: String): String? {
        val decoded = html
            .replace("&quot;", "\"")
            .replace("&amp;", "&")
            .replace("\\u0026", "&")
            .replace("\\/", "/")
        val hlsRegex = Regex("""https?://[^"'\s<>]+?(?:ondemandHls|m3u8)[^"'\s<>]*""", RegexOption.IGNORE_CASE)
        hlsRegex.find(decoded)?.value?.let { return it }
        val mp4Regex = Regex("""https?://[^"'\s<>]+?\.mp4(?:\?[^"'\s<>]*)?""", RegexOption.IGNORE_CASE)
        return mp4Regex.findAll(decoded)
            .map { it.value }
            .firstOrNull { !it.contains("adman", ignoreCase = true) }
    }

    private fun unpackDeanEdwards(html: String): String {
        val packerRegex = Regex(
            """eval\(function\(p,a,c,k,e,[dr]\)\{.*?\}\('(.*?)',\s*(\d+),\s*(\d+),\s*'(.*?)'\.split\('\|'\)""",
            setOf(RegexOption.DOT_MATCHES_ALL)
        )
        val match = packerRegex.find(html) ?: return ""
        val payload = match.groupValues[1]
        val radix = match.groupValues[2].toIntOrNull() ?: return ""
        val count = match.groupValues[3].toIntOrNull() ?: return ""
        val symtab = match.groupValues[4].split("|")

        fun encodeBase(num: Int, base: Int): String {
            val chars = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ"
            if (num == 0) return "0"
            var n = num
            val sb = StringBuilder()
            while (n > 0) {
                sb.append(chars[n % base])
                n /= base
            }
            return sb.reverse().toString()
        }

        val dict = HashMap<String, String>(count)
        for (i in 0 until count) {
            val key = encodeBase(i, radix)
            val word = symtab.getOrNull(i).orEmpty()
            dict[key] = word.ifEmpty { key }
        }

        return Regex("""\b\w+\b""").replace(payload) { m ->
            dict[m.value] ?: m.value
        }
    }

    private fun extractMediaUrlFromText(text: String): String? {
        val normalized = text
            .replace("\\u002F", "/")
            .replace("\\u003d", "=")
            .replace("\\u0026", "&")
            .replace("\\/", "/")
            .replace("&amp;", "&")

        val mediaRegex = Regex("""https?://[^\s"'<>\\]+?\.(?:m3u8|mp4)(?:\?[^\s"'<>\\]*)?""", RegexOption.IGNORE_CASE)
        val candidates = mediaRegex.findAll(normalized)
            .map { it.value }
            .filter { candidate ->
                val l = candidate.lowercase()
                !l.contains("thumbnail") && !l.contains("preview") && !l.contains("ads") && !l.contains("candy.min")
            }
            .toList()

        return candidates.firstOrNull { it.contains(".m3u8", ignoreCase = true) }
            ?: candidates.firstOrNull()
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

            val configJson = extractVideoConfigJson(html)
            if (configJson != null) {
                val root = JSONObject(configJson)
                val streams = root.optJSONArray("streams")
                if (streams != null && streams.length() > 0) {
                    val extracted = mutableListOf<Pair<Int, AnimeStreamServer>>()
                    for (i in 0 until streams.length()) {
                        val item = streams.optJSONObject(i) ?: continue
                        val rawUrl = item.optString("play_url").trim()
                        if (rawUrl.isBlank()) continue
                        val cleanUrl = unescapeGoogleUrl(rawUrl)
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
                                name = "Server GDrive",
                                quality = qualityLabel,
                                url = cleanUrl,
                                isDirectStream = true
                            )
                        )
                    }
                    if (extracted.isNotEmpty()) {
                        return extracted
                            .sortedByDescending { it.first }
                            .map { it.second }
                            .distinctBy { it.url }
                    }
                }
            }

            val gvRegex = Regex("""https?:(?://|\\u002F\\u002F|\\/)[^"'\\\s<>]*googlevideo\.com(?:/|\\u002F|\\/)videoplayback[^"'\\\s<>]*""")
            val gvUrls = gvRegex.findAll(html)
                .map { unescapeGoogleUrl(it.value) }
                .filter { it.contains("expire=") }
                .distinct()
                .toList()

            gvUrls.mapIndexed { idx, streamUrl ->
                val quality = when {
                    streamUrl.contains("itag=37") -> "1080p FHD"
                    streamUrl.contains("itag=22") -> "720p HD"
                    streamUrl.contains("itag=18") -> "360p SD"
                    else -> if (idx == 0) "HD" else "SD #${idx + 1}"
                }
                AnimeStreamServer(
                    name = "Server GDrive",
                    quality = quality,
                    url = streamUrl,
                    isDirectStream = true
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun unescapeGoogleUrl(raw: String): String {
        return raw
            .replace("\\u003d", "=")
            .replace("\\u0026", "&")
            .replace("\\u002F", "/")
            .replace("\\/", "/")
            .replace("&amp;", "&")
            .replace("&quot;", "")
            .trim()
    }

    private fun extractVideoConfigJson(html: String): String? {
        val markerIdx = html.indexOf("VIDEO_CONFIG")
        if (markerIdx == -1) return null
        val startBrace = html.indexOf(0x7B.toChar(), markerIdx)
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
                if (ch == 0x7B.toChar()) depth++
                else if (ch == 0x7D.toChar()) {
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

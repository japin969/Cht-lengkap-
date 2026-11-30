package com.jayra.app.data

import android.net.Uri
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
            lower.contains("vkuser.net/") ||
            lower.contains("okcdn.ru/") ||
            lower.contains("rmbl.ws/") ||
            lower.contains(".mp4") ||
            lower.contains(".m3u8") ||
            lower.contains(".mkv")
    }

    fun resolveMirrorToDirectStreams(mirror: AnimeMirrorRaw): List<AnimeStreamServer> {
        val rawUrl = mirror.resolvedUrl.trim()
        if (rawUrl.isBlank()) return emptyList()

        val normalizedUrl = normalizeEmbedUrl(rawUrl)
        val cleanName = cleanMirrorName(mirror.resolvedName)

        if (isBloggerUrl(normalizedUrl)) {
            val bloggerStreams = extract(normalizedUrl)
            if (bloggerStreams.isNotEmpty()) return bloggerStreams
        }

        if (normalizedUrl.contains("ok.ru/videoembed/", ignoreCase = true) ||
            normalizedUrl.contains("ok.ru/video/", ignoreCase = true)
        ) {
            val okStreams = extractOkRuPage(normalizedUrl, cleanName)
            if (okStreams.isNotEmpty()) return okStreams
        }

        if (normalizedUrl.contains("rumble.com/embed/", ignoreCase = true)) {
            val rumbleStreams = extractRumbleStreams(normalizedUrl, cleanName)
            if (rumbleStreams.isNotEmpty()) return rumbleStreams
        }

        if (normalizedUrl.contains("dailymotion.com/embed/video/", ignoreCase = true)) {
            val dmStreams = extractDailymotionStreams(normalizedUrl, cleanName)
            if (dmStreams.isNotEmpty()) return dmStreams
        }

        val resolvedDirect = followRedirectOrExtractDirect(normalizedUrl, depth = 0)
        if (!resolvedDirect.isNullOrBlank() && isDirectVideoUrl(resolvedDirect)) {
            val quality = mirror.quality?.takeIf { it.isNotBlank() }
                ?: inferQualityLabel(resolvedDirect)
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

    private fun normalizeEmbedUrl(rawUrl: String): String {
        val url = when {
            rawUrl.startsWith("//") -> "https:$rawUrl"
            rawUrl.startsWith("/") -> "https://v11.animekompi.sbs$rawUrl"
            else -> rawUrl
        }
        val parsed = runCatching { Uri.parse(url) }.getOrNull() ?: return url
        val host = parsed.host.orEmpty().lowercase()
        if (host.contains("anichin-player.web.id")) {
            val okId = parsed.getQueryParameter("ok")?.trim().orEmpty()
            if (okId.isNotBlank()) return "https://ok.ru/videoembed/$okId"
            val dmId = parsed.getQueryParameter("video")?.trim().orEmpty()
            if (dmId.isNotBlank()) return "https://www.dailymotion.com/embed/video/$dmId"
        }
        return url
    }

    private fun cleanMirrorName(raw: String): String {
        return raw
            .replace("(Tanpa Iklan)", "", ignoreCase = true)
            .replace("[Setting DNS]", "", ignoreCase = true)
            .replace("[ADS]", "", ignoreCase = true)
            .replace("[ADS", "", ignoreCase = true)
            .replace("[Ads]", "", ignoreCase = true)
            .trim()
            .ifBlank { "Native HD" }
    }

    private fun inferQualityLabel(url: String): String {
        val lower = url.lowercase()
        return when {
            lower.contains("pixeldrain.com") -> "720p HD"
            lower.contains(".m3u8") -> "HLS Auto"
            lower.contains("1080") -> "1080p FHD"
            lower.contains("720") -> "720p HD"
            else -> "HD"
        }
    }

    private fun fetchHtml(url: String, referer: String): Pair<String, String>? {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", NetworkClient.BROWSER_UA)
                .header("Referer", referer)
                .build()
            NetworkClient.okHttpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use null
                val finalUrl = res.request.url.toString()
                val body = res.body?.string().orEmpty()
                finalUrl to body
            }
        }.getOrNull()
    }

    private fun extractOkRuPage(url: String, serverLabel: String): List<AnimeStreamServer> {
        val (_, html) = fetchHtml(url, "https://ok.ru/") ?: return emptyList()
        return extractOkRuStreams(html, serverLabel)
    }

    private fun extractOkRuStreams(html: String, serverLabel: String): List<AnimeStreamServer> {
        val decoded = decodeEscapes(html)
        val results = mutableListOf<AnimeStreamServer>()

        val hlsRegex = Regex("""https?://[^"'\s<>\\]+?(?:ondemandHls|video\.m3u8|\.m3u8)[^"'\s<>\\]*""", RegexOption.IGNORE_CASE)
        hlsRegex.find(decoded)?.value?.let { hlsUrl ->
            if (!hlsUrl.contains("adman", ignoreCase = true)) {
                results.add(
                    AnimeStreamServer(
                        name = "$serverLabel HLS",
                        quality = "Auto HLS",
                        url = hlsUrl,
                        isDirectStream = true
                    )
                )
            }
        }

        val optionsRegex = Regex("""data-options="([^"]+)"""")
        val optionsRaw = optionsRegex.find(html)?.groupValues?.getOrNull(1)
        if (!optionsRaw.isNullOrBlank()) {
            val unescaped = optionsRaw
                .replace("&quot;", "\"")
                .replace("&amp;", "&")
            runCatching {
                val root = JSONObject(unescaped)
                val metadataStr = root.optJSONObject("flashvars")?.optString("metadata")
                if (!metadataStr.isNullOrBlank()) {
                    val meta = JSONObject(metadataStr)
                    val hlsManifest = meta.optString("hlsManifestUrl").trim()
                    if (hlsManifest.isNotBlank() && results.none { it.url == hlsManifest }) {
                        results.add(
                            AnimeStreamServer(
                                name = "$serverLabel HLS",
                                quality = "Auto HLS",
                                url = hlsManifest,
                                isDirectStream = true
                            )
                        )
                    }
                    val videos = meta.optJSONArray("videos")
                    if (videos != null) {
                        val qualityMap = mapOf(
                            "full" to ("1080p FHD" to 4),
                            "hd" to ("720p HD" to 3),
                            "sd" to ("480p SD" to 2),
                            "low" to ("360p" to 1)
                        )
                        val ranked = mutableListOf<Pair<Int, AnimeStreamServer>>()
                        for (i in 0 until videos.length()) {
                            val item = videos.optJSONObject(i) ?: continue
                            if (item.optBoolean("disallowed", false)) continue
                            val qName = item.optString("name").lowercase()
                            val vUrl = item.optString("url").trim()
                            val mapped = qualityMap[qName] ?: continue
                            if (vUrl.isNotBlank()) {
                                ranked.add(
                                    mapped.second to AnimeStreamServer(
                                        name = serverLabel,
                                        quality = mapped.first,
                                        url = vUrl,
                                        isDirectStream = true
                                    )
                                )
                            }
                        }
                        ranked.sortedByDescending { it.first }.forEach { (_, srv) ->
                            if (results.none { it.url == srv.url }) results.add(srv)
                        }
                    }
                }
            }
        }

        if (results.isEmpty()) {
            val mp4Regex = Regex("""https?://[^"'\s<>\\]+?\.mp4(?:\?[^"'\s<>\\]*)?""", RegexOption.IGNORE_CASE)
            mp4Regex.findAll(decoded)
                .map { it.value }
                .firstOrNull { !it.contains("adman", ignoreCase = true) }
                ?.let { mp4Url ->
                    results.add(
                        AnimeStreamServer(
                            name = serverLabel,
                            quality = "HD",
                            url = mp4Url,
                            isDirectStream = true
                        )
                    )
                }
        }

        return results.distinctBy { it.url }
    }

    private fun extractRumbleStreams(embedUrl: String, serverLabel: String): List<AnimeStreamServer> {
        val videoId = Regex("""rumble\.com/embed/([A-Za-z0-9]+)""", RegexOption.IGNORE_CASE)
            .find(embedUrl)?.groupValues?.getOrNull(1)
            ?.takeIf { it.isNotBlank() }
            ?: return emptyList()

        val apiUrl = "https://rumble.com/embedJS/u3/?request=video&ver=2&v=$videoId"
        val (_, jsonStr) = fetchHtml(apiUrl, "https://rumble.com/") ?: return emptyList()
        if (!jsonStr.trimStart().startsWith("{")) return emptyList()

        return runCatching {
            val root = JSONObject(jsonStr)
            val ua = root.optJSONObject("ua") ?: root.optJSONObject("u") ?: return emptyList()
            val results = mutableListOf<Pair<Int, AnimeStreamServer>>()

            val mp4Obj = ua.optJSONObject("mp4")
            if (mp4Obj != null) {
                val keys = mp4Obj.keys()
                while (keys.hasNext()) {
                    val resKey = keys.next()
                    val streamUrl = mp4Obj.optJSONObject(resKey)?.optString("url")?.trim().orEmpty()
                    if (streamUrl.isNotBlank()) {
                        val height = resKey.toIntOrNull() ?: 480
                        results.add(
                            height to AnimeStreamServer(
                                name = serverLabel,
                                quality = "${height}p",
                                url = streamUrl,
                                isDirectStream = true
                            )
                        )
                    }
                }
            }

            val hlsObj = ua.optJSONObject("hls")
            if (hlsObj != null) {
                val hlsUrl = hlsObj.optJSONObject("auto")?.optString("url")
                    ?.ifBlank { hlsObj.optString("url") }
                    ?.trim().orEmpty()
                if (hlsUrl.isNotBlank()) {
                    results.add(
                        900 to AnimeStreamServer(
                            name = "$serverLabel HLS",
                            quality = "Auto HLS",
                            url = hlsUrl,
                            isDirectStream = true
                        )
                    )
                }
            }

            results.sortedByDescending { it.first }
                .map { it.second }
                .distinctBy { it.url }
        }.getOrDefault(emptyList())
    }

    private fun extractDailymotionStreams(embedUrl: String, serverLabel: String): List<AnimeStreamServer> {
        val videoId = Regex("""/video/([A-Za-z0-9]+)""", RegexOption.IGNORE_CASE)
            .find(embedUrl)?.groupValues?.getOrNull(1)
            ?.takeIf { it.isNotBlank() }
            ?: return emptyList()

        val metaUrl = "https://www.dailymotion.com/player/metadata/video/$videoId"
        val (_, jsonStr) = fetchHtml(metaUrl, "https://www.dailymotion.com/") ?: return emptyList()
        if (!jsonStr.trimStart().startsWith("{")) return emptyList()

        return runCatching {
            val qualities = JSONObject(jsonStr).optJSONObject("qualities") ?: return emptyList()
            val autoArr = qualities.optJSONArray("auto") ?: return emptyList()
            val results = mutableListOf<AnimeStreamServer>()
            for (i in 0 until autoArr.length()) {
                val item = autoArr.optJSONObject(i) ?: continue
                val url = item.optString("url").trim()
                if (url.isNotBlank()) {
                    results.add(
                        AnimeStreamServer(
                            name = serverLabel,
                            quality = "Auto HLS",
                            url = url,
                            isDirectStream = true
                        )
                    )
                }
            }
            results.distinctBy { it.url }
        }.getOrDefault(emptyList())
    }

    private fun followRedirectOrExtractDirect(url: String, depth: Int): String? {
        if (depth > 2) return null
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
                .header("Referer", "https://v11.animekompi.sbs/")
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
                if (body.trimStart().startsWith("{")) {
                    val json = JSONObject(body)
                    val direct = json.optString("url")
                        .ifBlank { json.optString("streamUrl") }
                        .ifBlank { json.optString("file") }
                        .ifBlank { json.optJSONObject("data")?.optString("url").orEmpty() }
                    if (direct.isNotBlank()) return normalizeProtocolRelative(direct)
                }

                val ogVideoRegex = Regex(
                    """<meta[^>]+property=["']og:video(?::secure_url|:url)?["'][^>]+content=["']([^"']+)["']""",
                    RegexOption.IGNORE_CASE
                )
                ogVideoRegex.find(body)?.groupValues?.getOrNull(1)?.let { ogUrl ->
                    if (ogUrl.isNotBlank()) return normalizeProtocolRelative(ogUrl.replace("&amp;", "&"))
                }

                val pixelApiRegex = Regex("""https?://pixeldrain\.com/api/file/[A-Za-z0-9_-]+""", RegexOption.IGNORE_CASE)
                pixelApiRegex.find(body)?.value?.let { return it }

                if (finalUrl.contains("ok.ru", ignoreCase = true)) {
                    extractOkRuStreams(body, "OK.ru").firstOrNull()?.url?.let { return it }
                }

                if (body.contains("eval(function(p,a,c,k,e,")) {
                    val unpacked = unpackDeanEdwards(body)
                    extractMediaUrlFromText(unpacked)?.let { return it }
                }

                extractMediaUrlFromText(body)?.let { return it }

                val iframeRegex = Regex("""<iframe[^>]+src=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                val nestedSrc = iframeRegex.find(body)?.groupValues?.getOrNull(1)
                if (!nestedSrc.isNullOrBlank() && nestedSrc != url) {
                    val nestedUrl = normalizeEmbedUrl(nestedSrc)
                    if (isDirectVideoUrl(nestedUrl)) return nestedUrl
                    return followRedirectOrExtractDirect(nestedUrl, depth + 1)
                }
                null
            }
        }.getOrNull()
    }

    private fun unpackDeanEdwards(html: String): String {
        val headerRegex = Regex("""eval\(function\(p,a,c,k,e,[dr]\)\{""")
        val match = headerRegex.find(html) ?: return ""
        val callStart = html.indexOf("}('", match.range.last)
        if (callStart == -1) return ""

        val payloadStart = callStart + 3
        val payloadEnd = findUnescapedQuote(html, payloadStart)
        if (payloadEnd == -1) return ""
        val payload = unescapeJsSingleQuoted(html.substring(payloadStart, payloadEnd))

        val metaRegex = Regex("""^',\s*(\d+),\s*(\d+),\s*'""")
        val metaMatch = metaRegex.find(html.substring(payloadEnd)) ?: return ""
        val radix = metaMatch.groupValues[1].toIntOrNull() ?: return ""
        val count = metaMatch.groupValues[2].toIntOrNull() ?: return ""

        val symStart = payloadEnd + metaMatch.range.last + 1
        val symEnd = findUnescapedQuote(html, symStart)
        if (symEnd == -1) return ""
        val symtab = html.substring(symStart, symEnd).split("|")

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

    private fun findUnescapedQuote(text: String, startIndex: Int): Int {
        var escaped = false
        for (i in startIndex until text.length) {
            val ch = text[i]
            if (escaped) {
                escaped = false
                continue
            }
            if (ch == '\\') {
                escaped = true
                continue
            }
            if (ch == '\'') return i
        }
        return -1
    }

    private fun unescapeJsSingleQuoted(raw: String): String {
        return raw
            .replace("\\'", "'")
            .replace("\\\"", "\"")
            .replace("\\\\", "\\")
    }

    private fun encodeBase(num: Int, base: Int): String {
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

    private fun decodeEscapes(text: String): String {
        return text
            .replace("&quot;", "\"")
            .replace("&amp;", "&")
            .replace("\\u003d", "=")
            .replace("\\u0026", "&")
            .replace("\\u002F", "/")
            .replace("\\/", "/")
    }

    private fun normalizeProtocolRelative(url: String): String {
        val trimmed = url.trim()
        return if (trimmed.startsWith("//")) "https:$trimmed" else trimmed
    }

    private fun extractMediaUrlFromText(text: String): String? {
        val normalized = decodeEscapes(text)
        val mediaRegex = Regex(
            """(?:https?:)?//[A-Za-z0-9.-]+(?:/[^\s"'<>\\]*?)?\.(?:m3u8|mp4)(?:\?[^\s"'<>\\]*)?""",
            RegexOption.IGNORE_CASE
        )
        val candidates = mediaRegex.findAll(normalized)
            .map { normalizeProtocolRelative(it.value) }
            .filter { candidate ->
                val l = candidate.lowercase()
                !l.contains("thumbnail") &&
                    !l.contains("preview") &&
                    !l.contains("ads") &&
                    !l.contains("candy.min")
            }
            .toList()

        return candidates.firstOrNull { it.contains(".m3u8", ignoreCase = true) }
            ?: candidates.firstOrNull()
    }

    fun extract(bloggerUrl: String): List<AnimeStreamServer> {
        return runCatching {
            val (_, html) = fetchHtml(bloggerUrl, "https://www.blogger.com/") ?: return emptyList()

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
                        if (cleanUrl.contains("sabr", ignoreCase = true)) continue
                        val formatId = item.optInt("format_id", 0)
                        val qualityLabel = when (formatId) {
                            37 -> "1080p FHD"
                            22 -> "720p HD"
                            59 -> "480p SD"
                            18 -> "360p SD"
                            else -> if (formatId > 0) "${formatId}p" else "Auto"
                        }
                        val priority = when (formatId) {
                            22 -> 4
                            37 -> 3
                            59 -> 2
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

            // Blogger WIZ_global_data encodes quotes as &quot; and \" with \u003d/\u0026/\u002F.
            // Decode entities first so regex stops cleanly at quote boundaries and never captures JS/HTML.
            val decodedHtml = unescapeGoogleUrl(html)
            val gvRegex = Regex("""https://[^"'\s<>\\]+googlevideo\.com/videoplayback\?[^"'\s<>\\]+""")
            val gvUrls = gvRegex.findAll(decodedHtml)
                .map { it.value.trim() }
                .filter { url ->
                    val lower = url.lowercase()
                    lower.contains("expire=") &&
                        lower.contains("itag=") &&
                        !lower.contains("sabr") &&
                        !lower.contains("serverabr") &&
                        !lower.contains("mime=audio")
                }
                .distinct()
                .toList()

            gvUrls.mapIndexed { idx, streamUrl ->
                val itagPriority = when {
                    streamUrl.contains("itag=22") -> 4 to "720p HD"
                    streamUrl.contains("itag=37") -> 3 to "1080p FHD"
                    streamUrl.contains("itag=59") -> 2 to "480p SD"
                    streamUrl.contains("itag=18") -> 1 to "360p SD"
                    else -> 0 to (if (idx == 0) "HD" else "SD #${idx + 1}")
                }
                itagPriority.first to AnimeStreamServer(
                    name = "Server GDrive",
                    quality = itagPriority.second,
                    url = streamUrl,
                    isDirectStream = true
                )
            }
                .sortedByDescending { it.first }
                .map { it.second }
        }.getOrDefault(emptyList())
    }

    private fun unescapeGoogleUrl(raw: String): String {
        return raw
            .replace("&quot;", "\"")
            .replace("&#34;", "\"")
            .replace("\\\"", "\"")
            .replace("\\u003d", "=")
            .replace("\\u0026", "&")
            .replace("\\u002F", "/")
            .replace("\\/", "/")
            .replace("&amp;", "&")
            .trim()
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

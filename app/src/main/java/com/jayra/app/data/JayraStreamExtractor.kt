package com.jayra.app.data

import android.net.Uri
import android.util.Base64
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okio.Buffer
import org.json.JSONObject
import java.util.ArrayDeque

/**
 * Single reusable multi-host video extractor (yt-dlp style, pure Kotlin, Zero WebView).
 * Any streaming API module (Anime, Winbu, Donghua, Drama, etc.) can call [extract] directly.
 */
object JayraStreamExtractor {

    private const val MAX_HTML_BYTES = 1_500_000L
    private const val MAX_BFS_DEPTH = 4
    private const val MAX_VISITED_URLS = 14

    private val SUPPORTED_MEDIA_EXT_REGEX = Regex(
        """\.(?:mp4|m3u8|mpd|webm|mkv|mov|avi|flv|m4v|3gp|wmv)(?:[?#&]|$)""",
        RegexOption.IGNORE_CASE
    )

    private val DEAD_UPSTREAM_HOSTS = listOf(
        "uploads.mobi", "survey-twist.com", "suzihaza.com",
        "fembed.com", "femax20.com", "feurl.com", "embedsito.com", "diasfem.com"
    )

    private val AD_OR_TRACKER_HOSTS = listOf(
        "doubleclick.net", "googlesyndication.com", "googletagmanager.com",
        "google-analytics.com", "histats.com", "disqus.com", "recaptcha.net",
        "adsterra", "popads", "popcash", "exoclick", "propellerads",
        "juicyads", "trafficjunky", "tsyndicate", "acscdn", "clarity.ms",
        "facebook.com/plugins", "platform.twitter.com", "ads.", "/ads/"
    )

    private data class FetchedPage(
        val finalUrl: String,
        val body: String,
        val isDirectMedia: Boolean = false
    )

    fun isBloggerUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return url.contains("blogger.com/video.g", ignoreCase = true)
    }

    fun isDirectVideoUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val lower = url.lowercase().trim()
        if (lower.startsWith("javascript:") || lower.startsWith("data:") || lower.startsWith("blob:")) {
            return false
        }
        return lower.contains("googlevideo.com/videoplayback") ||
            lower.contains("pixeldrain.com/api/file/") ||
            lower.contains("vkuser.net/") ||
            lower.contains("okcdn.ru/") ||
            lower.contains("rmbl.ws/") ||
            lower.contains("/get_video?") ||
            SUPPORTED_MEDIA_EXT_REGEX.containsMatchIn(lower)
    }


    fun extractFromRawHtml(
        html: String,
        pageUrl: String,
        serverLabel: String = "Native HD",
        defaultQuality: String? = null
    ): List<AnimeStreamServer> {
        if (html.isBlank()) return emptyList()
        val client = createSessionClient()
        val direct = extractFromHtmlAndScripts(client, html, pageUrl, serverLabel, defaultQuality)
        if (direct.isNotEmpty()) return direct.sortedByDescending { rankStreamServer(it) }
        val iframes = extractCandidateIframes(html, pageUrl)
        for (iframe in iframes) {
            val found = extract(iframe, serverLabel, defaultQuality, referer = pageUrl)
            if (found.isNotEmpty()) return found
        }
        return emptyList()
    }

    fun resolveMirrorToDirectStreams(
        mirror: AnimeMirrorRaw,
        defaultReferer: String? = null
    ): List<AnimeStreamServer> {
        return extract(
            rawUrl = mirror.resolvedUrl,
            serverName = mirror.resolvedName,
            quality = mirror.quality,
            referer = defaultReferer
        )
    }

    fun extract(
        rawUrl: String,
        serverName: String = "Native HD",
        quality: String? = null,
        referer: String? = null
    ): List<AnimeStreamServer> {
        val trimmedUrl = rawUrl.trim()
        if (trimmedUrl.isBlank()) return emptyList()

        val cleanName = cleanMirrorName(serverName)
        val defaultQuality = quality?.takeIf { it.isNotBlank() }
        val normalizedUrl = normalizeEmbedUrl(trimmedUrl, referer)
        val sessionClient = createSessionClient()

        val visited = HashSet<String>()
        val queue = ArrayDeque<Pair<String, Int>>()
        val queuedSet = HashSet<String>()

        fun enqueue(url: String, depth: Int) {
            val clean = normalizeProtocolRelative(url).trim()
            if (clean.isBlank() || depth > MAX_BFS_DEPTH) return
            if (!clean.startsWith("http://") && !clean.startsWith("https://")) return
            if (isAdOrTrackerUrl(clean) || isDeadUpstreamHost(clean)) return
            if (visited.contains(clean) || !queuedSet.add(clean)) return
            queue.addLast(clean to depth)
        }

        enqueue(normalizedUrl, 0)

        val collected = mutableListOf<AnimeStreamServer>()
        var lastReferer = referer?.takeIf { it.isNotBlank() }
            ?: inferOriginReferer(normalizedUrl)
            ?: "https://v11.animekompi.sbs/"

        while (queue.isNotEmpty() && visited.size < MAX_VISITED_URLS) {
            val (currentUrl, depth) = queue.removeFirst()
            if (!visited.add(currentUrl)) continue

            val byHost = dispatchHostExtractor(
                client = sessionClient,
                url = currentUrl,
                serverLabel = cleanName,
                defaultQuality = defaultQuality,
                referer = lastReferer
            )
            if (byHost.isNotEmpty()) {
                collected.addAll(byHost)
                break
            }

            if (isDirectVideoUrl(currentUrl)) {
                collected.add(
                    makeServer(
                        name = cleanName,
                        quality = defaultQuality ?: inferQualityLabel(currentUrl),
                        url = currentUrl,
                        referer = lastReferer
                    )
                )
                break
            }

            val page = downloadWebpage(sessionClient, currentUrl, lastReferer) ?: continue
            val pageReferer = inferOriginReferer(page.finalUrl) ?: lastReferer
            lastReferer = page.finalUrl

            if (page.isDirectMedia || isDirectVideoUrl(page.finalUrl)) {
                collected.add(
                    makeServer(
                        name = cleanName,
                        quality = defaultQuality ?: inferQualityLabel(page.finalUrl),
                        url = page.finalUrl,
                        referer = pageReferer
                    )
                )
                break
            }

            if (page.finalUrl != currentUrl) {
                val postRedirect = dispatchHostExtractor(
                    client = sessionClient,
                    url = page.finalUrl,
                    serverLabel = cleanName,
                    defaultQuality = defaultQuality,
                    referer = pageReferer
                )
                if (postRedirect.isNotEmpty()) {
                    collected.addAll(postRedirect)
                    break
                }
            }

            val fromHtml = extractFromHtmlAndScripts(
                client = sessionClient,
                html = page.body,
                pageUrl = page.finalUrl,
                serverLabel = cleanName,
                defaultQuality = defaultQuality
            )
            if (fromHtml.isNotEmpty()) {
                collected.addAll(fromHtml)
                break
            }

            if (depth < MAX_BFS_DEPTH) {
                extractCandidateIframes(page.body, page.finalUrl).forEach { childUrl ->
                    enqueue(childUrl, depth + 1)
                }
            }
        }

        return collected
            .distinctBy { it.url }
            .filter { srv ->
                val u = srv.url.lowercase()
                if (u.contains(".m3u8")) isValidHlsManifest(sessionClient, srv.url, srv.headers["Referer"].orEmpty()) else true
            }
            .sortedByDescending { rankStreamServer(it) }
    }

    private fun dispatchHostExtractor(
        client: OkHttpClient,
        url: String,
        serverLabel: String,
        defaultQuality: String?,
        referer: String
    ): List<AnimeStreamServer> {
        val lower = url.lowercase()
        return when {
            isBloggerUrl(url) -> extractBlogger(url, client)
            lower.contains("drive.google.com/") -> extractGoogleDrive(url, serverLabel, defaultQuality)
            lower.contains("pixeldrain.com/") -> extractPixeldrain(url, serverLabel, defaultQuality)
            lower.contains("filedon.co/") -> extractFiledon(client, url, serverLabel, defaultQuality, referer)
            lower.contains("strp2p.com/") -> extractStrp2p(client, url, serverLabel, defaultQuality)
            lower.contains("mega.nz/embed/") || lower.contains("mega.nz/file/") -> extractMega(url, serverLabel, defaultQuality)
            lower.contains("gofile.io/d/") -> extractGofile(client, url, serverLabel, defaultQuality)
            lower.contains("ok.ru/videoembed/") || lower.contains("ok.ru/video/") ||
                lower.contains("odnoklassniki.ru/video") -> extractOkRuPage(client, url, serverLabel)
            lower.contains("rumble.com/embed/") -> extractRumbleStreams(client, url, serverLabel)
            lower.contains("dailymotion.com/embed/video/") || lower.contains("dailymotion.com/video/") || lower.contains("dailymotion.com/player/") || lower.contains("dai.ly/") ->
                extractDailymotionStreams(client, url, serverLabel)
            isStreamtapeHost(lower) -> extractStreamtape(client, url, serverLabel, defaultQuality, referer)
            isDoodHost(lower) -> extractDoodStream(client, url, serverLabel, defaultQuality, referer)
            (lower.contains("krakenfiles.com/view/") || lower.contains("krakenfiles.com/embed-video/")) -> extractKrakenfiles(client, url, serverLabel, defaultQuality)
            lower.contains("mp4upload.com/") -> extractMp4upload(client, url, serverLabel, defaultQuality)
            lower.contains("yourupload.com/") -> extractYourUpload(client, url, serverLabel, defaultQuality)
            isMixdropHost(lower) -> extractMixdrop(client, url, serverLabel, defaultQuality, referer)
            isVidaraHost(lower) -> extractVidara(client, url, serverLabel, defaultQuality, referer)
            isVidhideFamilyHost(lower) -> extractVidhideFamily(client, url, serverLabel, defaultQuality, referer)
            isDtubeHost(lower) -> extractDtube(client, url, serverLabel, defaultQuality, referer)
            lower.contains("buzzheavier.com") || lower.contains("bzzhr.co") ->
                extractBuzzHeavier(client, url, serverLabel, defaultQuality)
            lower.contains("abysscdn.com") || lower.contains("short.icu") || lower.contains("hydrax") ->
                extractHydraxAbyss(client, url, serverLabel, defaultQuality, referer)
            else -> emptyList()
        }
    }


    private fun extractGoogleDrive(url: String, serverLabel: String, defaultQuality: String?): List<AnimeStreamServer> {
        val id = Regex("""(?:/d/|id=)([A-Za-z0-9_-]{15,})""").find(url)?.groupValues?.getOrNull(1) ?: return emptyList()
        return listOf(
            makeServer(
                name = serverLabel.ifBlank { "Google Drive" },
                quality = defaultQuality ?: "720p HD",
                url = "https://drive.usercontent.google.com/download?id=$id&export=download&confirm=t",
                referer = "https://drive.google.com/"
            )
        )
    }

    private fun extractFiledon(
        client: OkHttpClient,
        url: String,
        serverLabel: String,
        defaultQuality: String?,
        referer: String
    ): List<AnimeStreamServer> {
        val targetUrl = url.replace("/view/", "/embed/", ignoreCase = true)
        val page = downloadWebpage(client, targetUrl, referer) ?: return emptyList()
        val m = Regex("""data-page=["']([^"']+)["']""").find(page.body) ?: return emptyList()
        val rawJson = org.jsoup.parser.Parser.unescapeEntities(m.groupValues[1], false)
        val props = runCatching { JSONObject(rawJson).optJSONObject("props") }.getOrNull() ?: return emptyList()
        val directUrl = props.optString("url").trim().takeIf { it.startsWith("http") }
        val media = props.optJSONObject("media")
        val hlsUrl = media?.optString("hls_url")?.trim()?.takeIf { it.startsWith("http") }
        val previewUrl = media?.optString("preview_url")?.trim()?.takeIf { it.startsWith("http") }
        val out = mutableListOf<AnimeStreamServer>()
        if (directUrl != null) {
            out.add(makeServer(serverLabel.ifBlank { "Filedon" }, defaultQuality ?: inferQualityLabel(directUrl), directUrl, "https://filedon.co/"))
        }
        if (hlsUrl != null) {
            out.add(makeServer(serverLabel.ifBlank { "Filedon HLS" }, defaultQuality ?: "HD", hlsUrl, "https://filedon.co/"))
        }
        if (out.isEmpty() && previewUrl != null) {
            out.add(makeServer(serverLabel.ifBlank { "Filedon" }, defaultQuality ?: "HD", previewUrl, "https://filedon.co/"))
        }
        return out
    }

    private fun extractStrp2p(
        client: OkHttpClient,
        url: String,
        serverLabel: String,
        defaultQuality: String?
    ): List<AnimeStreamServer> {
        val parsed = runCatching { Uri.parse(url) }.getOrNull() ?: return emptyList()
        val file1 = parsed.fragment?.trim()?.takeIf { it.isNotEmpty() } ?: return emptyList()
        val scheme = parsed.scheme ?: "https"
        val host = parsed.host ?: return emptyList()
        val origin = "$scheme://$host/"
        val apiUrl = "${origin}api/public/resolve?file1=${Uri.encode(file1)}"
        val req = Request.Builder()
            .url(apiUrl)
            .header("User-Agent", NetworkClient.BROWSER_UA)
            .header("Referer", origin)
            .header("Origin", origin.trimEnd('/'))
            .header("Accept", "application/json, */*")
            .build()
        val body = runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) null else resp.body?.string()
            }
        }.getOrNull() ?: return emptyList()
        val resolved = runCatching {
            val j = JSONObject(body)
            val dataObj = j.optJSONObject("data")
            listOf(
                j.optString("url"),
                j.optString("file"),
                j.optString("stream"),
                j.optString("hls"),
                j.optString("video_url"),
                j.optString("videoUrl"),
                j.optString("link"),
                dataObj?.optString("url").orEmpty(),
                dataObj?.optString("file").orEmpty(),
                dataObj?.optString("stream").orEmpty(),
                j.optJSONArray("sources")?.optJSONObject(0)?.optString("file").orEmpty(),
                j.optJSONArray("sources")?.optJSONObject(0)?.optString("url").orEmpty()
            ).firstOrNull { it.trim().startsWith("http") }
        }.getOrNull()?.trim().orEmpty()
        if (resolved.isBlank()) {
            val fromRaw = extractFromHtmlAndScripts(client, body, origin, serverLabel, defaultQuality)
            if (fromRaw.isNotEmpty()) return fromRaw
        }
        if (!resolved.startsWith("http")) return emptyList()
        return if (isDirectVideoUrl(resolved)) {
            listOf(makeServer(serverLabel.ifBlank { "P2P" }, defaultQuality ?: inferQualityLabel(resolved), resolved, origin))
        } else {
            extract(resolved, serverLabel, defaultQuality, referer = origin)
        }
    }

    private fun extractMega(
        url: String,
        serverLabel: String,
        defaultQuality: String?
    ): List<AnimeStreamServer> {
        val localUrl = MegaStreamProxy.resolveToPlayableUrl(url) ?: return emptyList()
        return listOf(
            makeServer(
                name = serverLabel.ifBlank { "MEGA" },
                quality = defaultQuality ?: "HD",
                url = localUrl,
                referer = "https://mega.nz/"
            )
        )
    }

    private fun extractGofile(
        client: OkHttpClient,
        url: String,
        serverLabel: String,
        defaultQuality: String?
    ): List<AnimeStreamServer> {
        val contentId = Regex("""gofile\.io/d/([A-Za-z0-9_-]+)""", RegexOption.IGNORE_CASE)
            .find(url)?.groupValues?.getOrNull(1) ?: return emptyList()
        val accReq = Request.Builder()
            .url("https://api.gofile.io/accounts")
            .post(okhttp3.RequestBody.create(null, ByteArray(0)))
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36")
            .build()
        val token = runCatching {
            client.newCall(accReq).execute().use { r ->
                val txt = r.body?.string().orEmpty()
                JSONObject(txt).optJSONObject("data")?.optString("token").orEmpty()
            }
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: return emptyList()

        val cReq = Request.Builder()
            .url("https://api.gofile.io/contents/$contentId?wt=4fd6sg89d7s6")
            .header("Authorization", "Bearer $token")
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36")
            .build()
        val cBody = runCatching {
            client.newCall(cReq).execute().use { r -> if (r.isSuccessful) r.body?.string() else null }
        }.getOrNull() ?: return emptyList()

        val children = runCatching {
            JSONObject(cBody).optJSONObject("data")?.optJSONObject("children")
        }.getOrNull() ?: return emptyList()

        val out = mutableListOf<AnimeStreamServer>()
        val keys = children.keys()
        while (keys.hasNext()) {
            val child = children.optJSONObject(keys.next()) ?: continue
            val link = child.optString("link").trim()
            val name = child.optString("name").trim()
            if (link.startsWith("http")) {
                out.add(
                    AnimeStreamServer(
                        name = serverLabel.ifBlank { "Gofile" },
                        quality = defaultQuality ?: inferQualityLabel(name.ifBlank { link }),
                        url = link,
                        isDirectStream = true,
                        headers = buildStreamHeaders("https://gofile.io/") + ("Cookie" to "accountToken=$token")
                    )
                )
            }
        }
        return out
    }

    private fun extractPixeldrain(
        url: String,
        serverLabel: String,
        defaultQuality: String?
    ): List<AnimeStreamServer> {
        val apiRegex = Regex("""pixeldrain\.com/(?:u|file|api/file)/([A-Za-z0-9_-]+)""", RegexOption.IGNORE_CASE)
        val fileId = apiRegex.find(url)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() } ?: return emptyList()
        return listOf(
            makeServer(
                name = serverLabel.ifBlank { "Pixeldrain" },
                quality = defaultQuality ?: "720p HD",
                url = "https://pixeldrain.com/api/file/$fileId",
                referer = "https://pixeldrain.com/"
            )
        )
    }

    private fun extractStreamtape(
        client: OkHttpClient,
        url: String,
        serverLabel: String,
        defaultQuality: String?,
        referer: String
    ): List<AnimeStreamServer> {
        val page = downloadWebpage(client, url, referer) ?: return emptyList()
        val html = page.body
        val tokenRegex = Regex(
            """(?:id\s*=\s*["'](?:no)?robotlink["'][^>]*>|getElementById\(['"](?:no)?robotlink['"]\)\.innerHTML\s*=)\s*([^<\n;]+)""",
            RegexOption.IGNORE_CASE
        )
        for (match in tokenRegex.findAll(html)) {
            val assembled = evaluateStreamtapeExpr(match.groupValues[1])
            if (!assembled.isNullOrBlank() && assembled.contains("get_video")) {
                val finalMedia = normalizeProtocolRelative(assembled.replace("&amp;", "&"))
                val fullUrl = if (finalMedia.startsWith("http")) finalMedia else "https:$finalMedia"
                return listOf(
                    makeServer(
                        name = serverLabel.ifBlank { "Streamtape" },
                        quality = defaultQuality ?: "720p HD",
                        url = fullUrl,
                        referer = page.finalUrl
                    )
                )
            }
        }
        val directRegex = Regex("""(//[^"'\s<>]+/get_video\?[^"'\s<>]+)""")
        val fallback = directRegex.find(html)?.groupValues?.getOrNull(1)
        if (!fallback.isNullOrBlank()) {
            return listOf(
                makeServer(
                    name = serverLabel.ifBlank { "Streamtape" },
                    quality = defaultQuality ?: "HD",
                    url = normalizeProtocolRelative(fallback.replace("&amp;", "&")),
                    referer = page.finalUrl
                )
            )
        }
        return emptyList()
    }

    private fun evaluateStreamtapeExpr(expr: String): String? {
        val partRegex = Regex("""['"]([^'"]+)['"](?:\.substring\((\d+)(?:,\s*(\d+))?\))?""")
        val sb = StringBuilder()
        var found = false
        for (m in partRegex.findAll(expr)) {
            found = true
            var str = m.groupValues[1]
            val start = m.groupValues[2].toIntOrNull()
            val end = m.groupValues[3].toIntOrNull()
            if (start != null) {
                str = if (start < str.length) {
                    if (end != null && end in start..str.length) str.substring(start, end)
                    else str.substring(start)
                } else {
                    ""
                }
            }
            sb.append(str)
        }
        val result = sb.toString().trim()
        return if (found && (result.contains("streamtape", ignoreCase = true) || result.contains("/get_video?"))) {
            result
        } else {
            null
        }
    }

    private fun extractDoodStream(
        client: OkHttpClient,
        url: String,
        serverLabel: String,
        defaultQuality: String?,
        referer: String
    ): List<AnimeStreamServer> {
        val page = downloadWebpage(client, url, referer) ?: return emptyList()
        val html = page.body
        val passMatch = Regex("""['"](/pass_md5/([^'"]+))['"]""").find(html) ?: return emptyList()
        val passPath = passMatch.groupValues[1]
        val token = Regex("""token=([A-Za-z0-9_-]+)""").find(html)?.groupValues?.getOrNull(1)
            ?: passPath.substringAfterLast("/").takeIf { it.isNotBlank() }
            ?: return emptyList()

        val baseOrigin = inferOriginReferer(page.finalUrl)?.trimEnd('/') ?: return emptyList()
        val passPage = downloadWebpage(client, "$baseOrigin$passPath", page.finalUrl) ?: return emptyList()
        val prefix = passPage.body.trim()
        if (!prefix.startsWith("http")) return emptyList()

        val finalUrl = "$prefix${randomAlphaNumeric(10)}?token=$token&expiry=${System.currentTimeMillis()}"
        return listOf(
            makeServer(
                name = serverLabel.ifBlank { "DoodStream" },
                quality = defaultQuality ?: "720p HD",
                url = finalUrl,
                referer = "$baseOrigin/"
            )
        )
    }

    private fun extractKrakenfiles(
        client: OkHttpClient,
        url: String,
        serverLabel: String,
        defaultQuality: String?
    ): List<AnimeStreamServer> {
        val page = downloadWebpage(client, url, "https://krakenfiles.com/") ?: return emptyList()
        val html = page.body
        val action = Regex("""action=["']([^"']*download[^"']*)["']""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1)
        val token = Regex("""name=["']token["'][^>]*value=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1)

        if (!action.isNullOrBlank() && !token.isNullOrBlank()) {
            val postUrl = resolveRelativeUrl(page.finalUrl, action)
            val body = FormBody.Builder().add("token", token).build()
            val jsonStr = runCatching {
                val req = Request.Builder()
                    .url(postUrl)
                    .post(body)
                    .header("User-Agent", NetworkClient.BROWSER_UA)
                    .header("Referer", page.finalUrl)
                    .header("X-Requested-With", "XMLHttpRequest")
                    .build()
                client.newCall(req).execute().use { res ->
                    if (res.isSuccessful) safeReadText(res) else ""
                }
            }.getOrDefault("")
            if (jsonStr.trimStart().startsWith("{")) {
                val mediaUrl = runCatching { JSONObject(jsonStr).optString("url").trim() }.getOrNull()
                if (!mediaUrl.isNullOrBlank()) {
                    return listOf(
                        makeServer(
                            name = serverLabel.ifBlank { "Krakenfiles" },
                            quality = defaultQuality ?: "720p HD",
                            url = normalizeProtocolRelative(mediaUrl),
                            referer = page.finalUrl
                        )
                    )
                }
            }
        }
        return extractFromHtmlAndScripts(client, html, page.finalUrl, serverLabel, defaultQuality)
    }

    private fun extractMp4upload(
        client: OkHttpClient,
        url: String,
        serverLabel: String,
        defaultQuality: String?
    ): List<AnimeStreamServer> {
        val page = downloadWebpage(client, url, "https://www.mp4upload.com/") ?: return emptyList()
        val unpacked = unpackAllDeanEdwards(page.body)
        val combined = "${page.body}\n$unpacked"
        val srcRegex = Regex(
            """(?:src|file)\s*[:(]\s*["'](https?://[^"']+\.(?:mp4|m3u8|mpd|mkv|mov)[^"']*)["']""",
            RegexOption.IGNORE_CASE
        )
        val mediaUrl = srcRegex.find(combined)?.groupValues?.getOrNull(1)
            ?: extractAllMediaUrlsFromText(combined).firstOrNull()
            ?: return emptyList()
        return listOf(
            makeServer(
                name = serverLabel.ifBlank { "Mp4upload" },
                quality = defaultQuality ?: inferQualityLabel(mediaUrl),
                url = mediaUrl,
                referer = "https://www.mp4upload.com/"
            )
        )
    }

    private fun extractYourUpload(
        client: OkHttpClient,
        url: String,
        serverLabel: String,
        defaultQuality: String?
    ): List<AnimeStreamServer> {
        val page = downloadWebpage(client, url, "https://www.yourupload.com/") ?: return emptyList()
        val rawFile = Regex("""file\s*:\s*['"]([^'"]+)['"]""", RegexOption.IGNORE_CASE)
            .find(page.body)?.groupValues?.getOrNull(1) ?: return emptyList()
        val candidateUrl = resolveRelativeUrl(page.finalUrl, rawFile)
        val resolved = resolveFinalMediaRedirect(client, candidateUrl, page.finalUrl) ?: candidateUrl
        return listOf(
            makeServer(
                name = serverLabel.ifBlank { "YourUpload" },
                quality = defaultQuality ?: inferQualityLabel(resolved),
                url = resolved,
                referer = "https://www.yourupload.com/"
            )
        )
    }

    private fun extractMixdrop(
        client: OkHttpClient,
        url: String,
        serverLabel: String,
        defaultQuality: String?,
        referer: String
    ): List<AnimeStreamServer> {
        val page = downloadWebpage(client, url, referer) ?: return emptyList()
        val unpacked = unpackAllDeanEdwards(page.body)
        val combined = "${page.body}\n$unpacked"
        val wurl = Regex("""MDCore\.wurl\s*=\s*["']([^"']+)["']""")
            .find(combined)?.groupValues?.getOrNull(1)
        if (!wurl.isNullOrBlank()) {
            return listOf(
                makeServer(
                    name = serverLabel.ifBlank { "Mixdrop" },
                    quality = defaultQuality ?: "720p HD",
                    url = normalizeProtocolRelative(wurl),
                    referer = page.finalUrl
                )
            )
        }
        return extractFromHtmlAndScripts(client, combined, page.finalUrl, serverLabel, defaultQuality)
    }

    private fun extractOkRuPage(client: OkHttpClient, url: String, serverLabel: String): List<AnimeStreamServer> {
        val page = downloadWebpage(client, url, "https://ok.ru/") ?: return emptyList()
        return extractOkRuStreams(page.body, serverLabel)
    }

    private fun extractOkRuStreams(html: String, serverLabel: String): List<AnimeStreamServer> {
        val decoded = decodeEscapes(html)
        val results = mutableListOf<AnimeStreamServer>()
        val okHeaders = buildStreamHeaders("https://ok.ru/", "https://ok.ru")

        val hlsRegex = Regex("""https?://[^"'\s<>\\]+?(?:ondemandHls|video\.m3u8|\.m3u8)[^"'\s<>\\]*""", RegexOption.IGNORE_CASE)
        hlsRegex.find(decoded)?.value?.let { hlsUrl ->
            if (!hlsUrl.contains("adman", ignoreCase = true)) {
                results.add(
                    AnimeStreamServer(
                        name = "$serverLabel HLS",
                        quality = "Auto HLS",
                        url = hlsUrl,
                        isDirectStream = true,
                        headers = okHeaders
                    )
                )
            }
        }

        val optionsRaw = Regex("""data-options="([^"]+)"""").find(html)?.groupValues?.getOrNull(1)
        if (!optionsRaw.isNullOrBlank()) {
            val unescaped = optionsRaw.replace("&quot;", "\"").replace("&amp;", "&")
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
                                isDirectStream = true,
                                headers = okHeaders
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
                                        isDirectStream = true,
                                        headers = okHeaders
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
                            isDirectStream = true,
                            headers = okHeaders
                        )
                    )
                }
        }

        return results.distinctBy { it.url }
    }

    private fun extractRumbleStreams(client: OkHttpClient, embedUrl: String, serverLabel: String): List<AnimeStreamServer> {
        val videoId = Regex("""rumble\.com/embed/([A-Za-z0-9]+)""", RegexOption.IGNORE_CASE)
            .find(embedUrl)?.groupValues?.getOrNull(1)
            ?.takeIf { it.isNotBlank() }
            ?: return emptyList()

        val apiUrl = "https://rumble.com/embedJS/u3/?request=video&ver=2&v=$videoId"
        val jsonStr = downloadWebpage(client, apiUrl, "https://rumble.com/")?.body ?: return emptyList()
        if (!jsonStr.trimStart().startsWith("{")) return emptyList()
        val rumbleHeaders = buildStreamHeaders("https://rumble.com/", "https://rumble.com")

        return runCatching {
            val root = JSONObject(jsonStr)
            val ua = root.optJSONObject("ua") ?: root.optJSONObject("u") ?: return emptyList()
            val results = mutableListOf<Pair<Int, AnimeStreamServer>>()

            val mp4Obj = ua.optJSONObject("mp4")
            if (mp4Obj != null) {
                val keys = mp4Obj.keys()
                while (keys.hasNext()) {
                    val resKey = keys.next()
                    val entry = mp4Obj.optJSONObject(resKey) ?: continue
                    val vUrl = entry.optString("url").trim()
                    if (vUrl.isNotBlank()) {
                        val height = resKey.toIntOrNull() ?: 480
                        val priority = when (height) {
                            720 -> 10
                            1080 -> 9
                            480 -> 7
                            else -> 5
                        }
                        results.add(
                            priority to AnimeStreamServer(
                                name = serverLabel,
                                quality = "${height}p",
                                url = vUrl,
                                isDirectStream = true,
                                headers = rumbleHeaders
                            )
                        )
                    }
                }
            }

            val hlsObj = ua.optJSONObject("hls")
            val hlsUrl = hlsObj?.optJSONObject("auto")?.optString("url")?.trim()
                ?: hlsObj?.optString("url")?.trim()
            if (!hlsUrl.isNullOrBlank()) {
                results.add(
                    8 to AnimeStreamServer(
                        name = "$serverLabel HLS",
                        quality = "Auto HLS",
                        url = hlsUrl,
                        isDirectStream = true,
                        headers = rumbleHeaders
                    )
                )
            }

            results.sortedByDescending { it.first }.map { it.second }.distinctBy { it.url }
        }.getOrDefault(emptyList())
    }

    private fun extractDailymotionStreams(client: OkHttpClient, embedUrl: String, serverLabel: String): List<AnimeStreamServer> {
        val videoId = Regex("""(?:dailymotion\.com/(?:embed/)?video/|dai\.ly/|dailymotion\.com/player/[^?]*\?(?:[^#]*&)?video=)([A-Za-z0-9]+)""", RegexOption.IGNORE_CASE)
            .find(embedUrl)?.groupValues?.getOrNull(1)
            ?.takeIf { it.isNotBlank() }
            ?: return emptyList()

        val metaUrl = "https://www.dailymotion.com/player/metadata/video/$videoId"
        val jsonStr = downloadWebpage(client, metaUrl, "https://www.dailymotion.com/")?.body ?: return emptyList()
        if (!jsonStr.trimStart().startsWith("{")) return emptyList()
        val dmHeaders = buildStreamHeaders("https://www.dailymotion.com/", "https://www.dailymotion.com")

        return runCatching {
            val root = JSONObject(jsonStr)
            val qualities = root.optJSONObject("qualities") ?: return emptyList()
            val results = mutableListOf<AnimeStreamServer>()
            val keys = qualities.keys()
            while (keys.hasNext()) {
                val qKey = keys.next()
                val arr = qualities.optJSONArray(qKey) ?: continue
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val streamUrl = obj.optString("url").trim()
                    if (streamUrl.isNotBlank()) {
                        val label = if (qKey.equals("auto", ignoreCase = true)) "Auto HLS" else "${qKey}p"
                        results.add(
                            AnimeStreamServer(
                                name = serverLabel,
                                quality = label,
                                url = streamUrl,
                                isDirectStream = true,
                                headers = dmHeaders
                            )
                        )
                    }
                }
            }
            results.distinctBy { it.url }
        }.getOrDefault(emptyList())
    }

    private fun extractFromHtmlAndScripts(
        client: OkHttpClient,
        html: String,
        pageUrl: String,
        serverLabel: String,
        defaultQuality: String?
    ): List<AnimeStreamServer> {
        val trimmed = html.trimStart()
        val referer = inferOriginReferer(pageUrl) ?: pageUrl

        if (trimmed.startsWith("{")) {
            val fromJson = extractFromJsonPayload(trimmed, serverLabel, defaultQuality, referer)
            if (fromJson.isNotEmpty()) return fromJson
        }

        val unpacked = unpackAllDeanEdwards(html)
        val decodedB64 = decodeBase64Snippets(html)
        val combined = buildString {
            append(html)
            if (unpacked.isNotBlank()) append('\n').append(unpacked)
            if (decodedB64.isNotBlank()) append('\n').append(decodedB64)
        }

        val candidates = LinkedHashSet<String>()

        Regex("""<meta[^>]+property=["']og:video(?::secure_url|:url)?["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .findAll(combined)
            .forEach { m -> candidates.add(m.groupValues[1]) }

        Regex("""https?://pixeldrain\.com/(?:u|api/file)/[A-Za-z0-9_-]+""", RegexOption.IGNORE_CASE)
            .findAll(combined)
            .forEach { m ->
                val v = m.value
                if (v.contains("/u/")) {
                    val id = v.substringAfterLast("/").substringBefore("?")
                    candidates.add("https://pixeldrain.com/api/file/$id")
                } else {
                    candidates.add(v)
                }
            }

        val jwRegex = Regex(
            """(?:sources\s*:\s*\[\s*\{[^}]*?(?:file|src|url)\s*:\s*|["']?(?:file|hls|hls2|hls3|hls4|dash|mpd|hlsManifestUrl|streamUrl|stream_url|videoUrl|video_url|mp4Url|src)["']?\s*[:=]\s*)["']([^"']+)["']""",
            RegexOption.IGNORE_CASE
        )
        jwRegex.findAll(combined).forEach { m ->
            val raw = decodeEscapes(m.groupValues[1])
            if (isLikelyPlayableCandidate(raw)) {
                candidates.add(resolveRelativeUrl(pageUrl, raw))
            }
        }

        Regex("""<source[^>]+src=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .findAll(combined)
            .forEach { m ->
                val raw = decodeEscapes(m.groupValues[1])
                if (isLikelyPlayableCandidate(raw)) {
                    candidates.add(resolveRelativeUrl(pageUrl, raw))
                }
            }

        extractAllMediaUrlsFromText(combined).forEach { candidates.add(it) }

        return candidates
            .map { normalizeProtocolRelative(decodeEscapes(it)).trim() }
            .filter { it.startsWith("http") && !isAdOrTrackerUrl(it) && isLikelyPlayableCandidate(it) }
            .distinct()
            .map { mediaUrl ->
                val resolvedMedia = if (mediaUrl.contains("yourupload.com", ignoreCase = true) ||
                    mediaUrl.contains("/redirector", ignoreCase = true)
                ) {
                    resolveFinalMediaRedirect(client, mediaUrl, pageUrl) ?: mediaUrl
                } else {
                    mediaUrl
                }
                makeServer(
                    name = serverLabel,
                    quality = defaultQuality ?: inferQualityLabel(resolvedMedia),
                    url = resolvedMedia,
                    referer = pageUrl
                )
            }
            .distinctBy { it.url }
    }

    private fun extractFromJsonPayload(
        jsonText: String,
        serverLabel: String,
        defaultQuality: String?,
        referer: String
    ): List<AnimeStreamServer> {
        val out = mutableListOf<AnimeStreamServer>()
        runCatching {
            val root = JSONObject(jsonText)
            val directKeys = listOf("url", "streamUrl", "file", "hls", "mpd", "dash", "mp4", "src")
            directKeys.forEach { key ->
                val v = root.optString(key).trim()
                if (v.isNotBlank() && isLikelyPlayableCandidate(v)) {
                    out.add(
                        makeServer(
                            name = serverLabel,
                            quality = defaultQuality ?: inferQualityLabel(v),
                            url = normalizeProtocolRelative(v),
                            referer = referer
                        )
                    )
                }
            }
            val dataObj = root.optJSONObject("data")
            if (dataObj != null) {
                directKeys.forEach { key ->
                    val v = dataObj.optString(key).trim()
                    if (v.isNotBlank() && isLikelyPlayableCandidate(v)) {
                        out.add(
                            makeServer(
                                name = serverLabel,
                                quality = defaultQuality ?: inferQualityLabel(v),
                                url = normalizeProtocolRelative(v),
                                referer = referer
                            )
                        )
                    }
                }
            }
            val sourcesArr = root.optJSONArray("sources") ?: dataObj?.optJSONArray("sources")
            if (sourcesArr != null) {
                for (i in 0 until sourcesArr.length()) {
                    val item = sourcesArr.optJSONObject(i) ?: continue
                    val v = item.optString("file").ifBlank { item.optString("url") }.ifBlank { item.optString("src") }.trim()
                    val q = item.optString("label").ifBlank { item.optString("quality") }.ifBlank { defaultQuality.orEmpty() }
                    if (v.isNotBlank() && isLikelyPlayableCandidate(v)) {
                        out.add(
                            makeServer(
                                name = serverLabel,
                                quality = q.ifBlank { inferQualityLabel(v) },
                                url = normalizeProtocolRelative(v),
                                referer = referer
                            )
                        )
                    }
                }
            }
        }
        return out.distinctBy { it.url }
    }

    private fun extractCandidateIframes(html: String, baseUrl: String): List<String> {
        val results = LinkedHashSet<String>()
        val iframeRegex = Regex("""<iframe[^>]+(?:src|data-src|data-lazy-src)=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        iframeRegex.findAll(html).forEach { m ->
            val raw = m.groupValues[1].trim()
            if (raw.isNotBlank() && !raw.startsWith("about:") && !raw.startsWith("javascript:")) {
                val resolved = normalizeEmbedUrl(resolveRelativeUrl(baseUrl, raw))
                if (!isAdOrTrackerUrl(resolved)) results.add(resolved)
            }
        }
        val metaRefresh = Regex("""<meta[^>]+http-equiv=["']refresh["'][^>]+content=["'][^"']*url=([^"';\s]+)""", RegexOption.IGNORE_CASE)
        metaRefresh.find(html)?.groupValues?.getOrNull(1)?.let { raw ->
            val resolved = normalizeEmbedUrl(resolveRelativeUrl(baseUrl, raw))
            if (!isAdOrTrackerUrl(resolved)) results.add(resolved)
        }
        val jsRedirect = Regex("""(?:window\.location(?:\.href)?|location\.replace)\s*(?:=|\()\s*["']([^"']+)["']""")
        jsRedirect.find(html)?.groupValues?.getOrNull(1)?.let { raw ->
            val resolved = normalizeEmbedUrl(resolveRelativeUrl(baseUrl, raw))
            if (!isAdOrTrackerUrl(resolved)) results.add(resolved)
        }
        return results.take(5)
    }

    private fun normalizeEmbedUrl(rawUrl: String, referer: String? = null): String {
        val shortIcu = Regex("""^https?://(?:www\.)?short\.icu/([A-Za-z0-9_-]+)""", RegexOption.IGNORE_CASE).find(rawUrl.trim())
        if (shortIcu != null) {
            return "https://abysscdn.com/?v=${shortIcu.groupValues[1]}"
        }
        val baseOrigin = referer?.let { inferOriginReferer(it)?.trimEnd('/') } ?: "https://v11.animekompi.sbs"
        val url = when {
            rawUrl.startsWith("//") -> "https:$rawUrl"
            rawUrl.startsWith("/") -> "$baseOrigin$rawUrl"
            else -> rawUrl
        }
        val parsed = runCatching { Uri.parse(url) }.getOrNull() ?: return url
        val host = parsed.host.orEmpty().lowercase()
        if (host.contains("anichin-player.web.id") || host.contains("animekompi")) {
            val okId = parsed.getQueryParameter("ok")?.trim().orEmpty()
            if (okId.isNotBlank()) return "https://ok.ru/videoembed/$okId"
            val dmId = parsed.getQueryParameter("video")?.trim().orEmpty()
            if (dmId.isNotBlank()) return "https://www.dailymotion.com/embed/video/$dmId"
            val rawTarget = parsed.getQueryParameter("url")?.trim()
                ?: parsed.getQueryParameter("link")?.trim()
                ?: parsed.getQueryParameter("id")?.trim()
            if (!rawTarget.isNullOrBlank()) {
                val maybeDecoded = decodeMaybeBase64Url(rawTarget)
                if (maybeDecoded.startsWith("http")) return maybeDecoded
            }
        }
        return url
    }

    private fun decodeMaybeBase64Url(value: String): String {
        if (value.startsWith("http://") || value.startsWith("https://")) return value
        return runCatching {
            val decoded = String(Base64.decode(value, Base64.URL_SAFE or Base64.NO_WRAP), Charsets.UTF_8).trim()
            if (decoded.startsWith("http://") || decoded.startsWith("https://")) decoded else value
        }.getOrDefault(value)
    }

    private fun decodeBase64Snippets(text: String): String {
        val out = StringBuilder()
        val atobRegex = Regex("""atob\(\s*["']([A-Za-z0-9+/=_-]{12,})["']\s*\)""")
        for (m in atobRegex.findAll(text)) {
            val decoded = runCatching {
                String(Base64.decode(m.groupValues[1], Base64.DEFAULT), Charsets.UTF_8)
            }.getOrNull()
            if (!decoded.isNullOrBlank()) out.append(decoded).append('\n')
        }
        return out.toString()
    }

    private fun unpackAllDeanEdwards(html: String): String {
        val combined = StringBuilder()
        var currentInput = html
        repeat(3) {
            val passOut = StringBuilder()
            val headerRegex = Regex("""eval\(\s*function\(\s*p\s*,\s*a\s*,\s*c\s*,\s*k\s*,\s*e\s*,\s*[dr]\s*\)\s*\{""")
            val matches = headerRegex.findAll(currentInput).toList()
            if (matches.isEmpty()) return combined.toString()
            for (match in matches) {
                val unpacked = unpackSingleDeanEdwards(currentInput, match.range.last)
                if (unpacked.isNotBlank()) {
                    passOut.append(unpacked).append('\n')
                    combined.append(unpacked).append('\n')
                }
            }
            if (passOut.isEmpty()) return combined.toString()
            currentInput = passOut.toString()
        }
        return combined.toString()
    }

    private fun unpackSingleDeanEdwards(html: String, headerEndIdx: Int): String {
        val callMatch = Regex("""\}\s*\(\s*['"]""").find(html, headerEndIdx) ?: return ""
        val callStart = callMatch.range.first
        val quoteChar = html[callMatch.range.last]
        if (callStart == -1) return ""

        val payloadStart = callMatch.range.last + 1
        val payloadEnd = findUnescapedQuote(html, payloadStart, quoteChar)
        if (payloadEnd == -1) return ""
        val payload = unescapeJsSingleQuoted(html.substring(payloadStart, payloadEnd))

        val metaRegex = Regex("""^['"],\s*(\d+),\s*(\d+),\s*['"]""")
        val metaMatch = metaRegex.find(html.substring(payloadEnd)) ?: return ""
        val radix = metaMatch.groupValues[1].toIntOrNull() ?: return ""
        val count = metaMatch.groupValues[2].toIntOrNull() ?: return ""
        if (radix !in 2..62 || count <= 0 || count > 20_000) return ""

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

    private fun findUnescapedQuote(text: String, startIndex: Int, quoteChar: Char = '\''): Int {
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
            if (ch == quoteChar) return i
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
        if (base !in 2..chars.length) return num.toString()
        if (num == 0) return "0"
        var n = num
        val sb = StringBuilder()
        while (n > 0) {
            sb.append(chars[n % base])
            n /= base
        }
        return sb.reverse().toString()
    }

    private fun createSessionClient(): OkHttpClient {
        val cookieStore = HashMap<String, MutableList<Cookie>>()
        val jar = object : CookieJar {
            override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
                synchronized(cookieStore) {
                    val list = cookieStore.getOrPut(url.host) { mutableListOf() }
                    cookies.forEach { newC ->
                        list.removeAll { it.name == newC.name }
                        list.add(newC)
                    }
                }
            }

            override fun loadForRequest(url: HttpUrl): List<Cookie> {
                val now = System.currentTimeMillis()
                synchronized(cookieStore) {
                    val list = cookieStore[url.host] ?: return emptyList()
                    list.removeAll { it.expiresAt < now }
                    return list.toList()
                }
            }
        }
        return NetworkClient.createVideoExtractorClient(jar)
    }

    private fun downloadWebpage(client: OkHttpClient, url: String, referer: String): FetchedPage? {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", NetworkClient.BROWSER_UA)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "id-ID,id;q=0.9,en-US;q=0.8,en;q=0.7")
                .apply {
                    if (referer.isNotBlank()) header("Referer", referer)
                }
                .build()

            client.newCall(req).execute().use { res ->
                if (res.code == 404 || res.code == 410 || res.code >= 500) return@use null
                val finalUrl = res.request.url.toString()
                val contentType = res.header("Content-Type").orEmpty().lowercase()
                val contentLength = res.header("Content-Length")?.toLongOrNull() ?: -1L

                val isVideoMime = contentType.startsWith("video/") ||
                    contentType.contains("mpegurl") ||
                    contentType.contains("dash+xml") ||
                    contentType.contains("x-flv") ||
                    contentType.contains("x-matroska") ||
                    contentType.contains("quicktime") ||
                    (contentType.contains("octet-stream") && (isDirectVideoUrl(finalUrl) || contentLength > MAX_HTML_BYTES))

                if (isVideoMime) {
                    return@use FetchedPage(finalUrl = finalUrl, body = "", isDirectMedia = true)
                }

                if (contentLength > MAX_HTML_BYTES * 2 && !contentType.contains("text") && !contentType.contains("json")) {
                    return@use null
                }

                val htmlBody = safeReadText(res)
                if (isDeadPageContent(htmlBody)) return@use null
                FetchedPage(finalUrl = finalUrl, body = htmlBody, isDirectMedia = false)
            }
        }.getOrNull()
    }

    private fun resolveFinalMediaRedirect(client: OkHttpClient, url: String, referer: String): String? {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .head()
                .header("User-Agent", NetworkClient.BROWSER_UA)
                .header("Referer", referer)
                .build()
            client.newCall(req).execute().use { res ->
                if (res.code == 404 || res.code == 410 || res.code >= 500) return@use null
                val finalUrl = res.request.url.toString()
                if (finalUrl.startsWith("http")) finalUrl else null
            }
        }.getOrNull()
    }


    private fun isValidHlsManifest(client: OkHttpClient, url: String, referer: String): Boolean {
        return runCatching {
            val origin = inferOriginReferer(referer.ifBlank { url })?.trimEnd('/')
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", NetworkClient.BROWSER_UA)
                .header("Accept", "*/*")
                .apply {
                    if (referer.isNotBlank()) header("Referer", referer)
                    if (!origin.isNullOrBlank()) header("Origin", origin)
                }
                .build()
            client.newCall(req).execute().use { res ->
                if (res.code == 404 || res.code == 410) return@use false
                if (!res.isSuccessful) return@use true
                val src = res.body?.source() ?: return@use true
                val buf = Buffer()
                src.read(buf, 4096L)
                val text = buf.readUtf8().trimStart()
                if (text.startsWith("<!DOCTYPE", true) || text.startsWith("<html", true)) return@use false
                if (text.isNotEmpty() && !text.startsWith("#EXTM3U")) return@use false
                true
            }
        }.getOrDefault(true)
    }

    private fun safeReadText(res: Response): String {
        val source = res.body?.source() ?: return ""
        val buffer = Buffer()
        var total = 0L
        while (total < MAX_HTML_BYTES) {
            val read = source.read(buffer, minOf(8192L, MAX_HTML_BYTES - total))
            if (read == -1L) break
            total += read
        }
        return buffer.readUtf8()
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
            lower.contains(".mpd") -> "DASH Auto"
            lower.contains("1080") -> "1080p FHD"
            lower.contains("720") -> "720p HD"
            lower.contains("480") -> "480p SD"
            else -> "HD"
        }
    }

    private fun decodeEscapes(text: String): String {
        val basic = text
            .replace("&quot;", "\"")
            .replace("&#34;", "\"")
            .replace("&#39;", "'")
            .replace("&amp;", "&")
            .replace("\\u003d", "=")
            .replace("\\u0026", "&")
            .replace("\\u002F", "/")
            .replace("\\u002f", "/")
            .replace("\\/", "/")
        return Regex("""\\x([0-9A-Fa-f]{2})""").replace(basic) { m ->
            m.groupValues[1].toIntOrNull(16)?.toChar()?.toString() ?: m.value
        }
    }

    private fun normalizeProtocolRelative(url: String): String {
        val trimmed = url.trim()
        return if (trimmed.startsWith("//")) "https:$trimmed" else trimmed
    }

    private fun resolveRelativeUrl(baseUrl: String, relative: String): String {
        val clean = normalizeProtocolRelative(relative)
        if (clean.startsWith("http://") || clean.startsWith("https://")) return clean
        val origin = inferOriginReferer(baseUrl)?.trimEnd('/') ?: return clean
        return if (clean.startsWith("/")) "$origin$clean" else "$origin/$clean"
    }

    private fun inferOriginReferer(url: String): String? {
        val parsed = runCatching { Uri.parse(url) }.getOrNull() ?: return null
        val scheme = parsed.scheme ?: return null
        val host = parsed.host ?: return null
        return "$scheme://$host/"
    }

    private fun buildStreamHeaders(referer: String?, origin: String? = null): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        if (!referer.isNullOrBlank()) map["Referer"] = referer
        val resolvedOrigin = origin ?: referer?.let { inferOriginReferer(it)?.trimEnd('/') }
        if (!resolvedOrigin.isNullOrBlank()) map["Origin"] = resolvedOrigin
        return map
    }

    private fun makeServer(
        name: String,
        quality: String,
        url: String,
        referer: String
    ): AnimeStreamServer {
        return AnimeStreamServer(
            name = name,
            quality = quality,
            url = url,
            isDirectStream = true,
            headers = buildStreamHeaders(referer)
        )
    }

    private fun isAdOrTrackerUrl(url: String): Boolean {
        val lower = url.lowercase()
        return AD_OR_TRACKER_HOSTS.any { lower.contains(it) }
    }

    private fun isLikelyPlayableCandidate(url: String): Boolean {
        val lower = url.lowercase()
        if (lower.startsWith("javascript:") || lower.startsWith("data:") || lower.startsWith("blob:")) return false
        if (lower.contains(".js") && !SUPPORTED_MEDIA_EXT_REGEX.containsMatchIn(lower)) return false
        if (lower.contains(".css") || lower.contains(".png") || lower.contains(".jpg") ||
            lower.contains(".jpeg") || lower.contains(".webp") || lower.contains(".svg") ||
            lower.contains(".vtt") || lower.contains(".srt")
        ) return false
        if (lower.contains("thumbnail") || lower.contains("preview") || lower.contains("sprite")) return false
        return isDirectVideoUrl(lower) || lower.contains("master.txt") || lower.contains("playlist") || lower.contains("/hls/") || lower.contains("/m3u8/")
    }

    private fun extractAllMediaUrlsFromText(text: String): List<String> {
        val normalized = decodeEscapes(text)
        val mediaRegex = Regex(
            """(?:https?:)?//[A-Za-z0-9.-]+(?:/[^\s"'<>\\]*?)?\.(?:mp4|m3u8|mpd|webm|mkv|mov|avi|flv|m4v|3gp|wmv)(?:\?[^\s"'<>\\]*)?""",
            RegexOption.IGNORE_CASE
        )
        return mediaRegex.findAll(normalized)
            .map { normalizeProtocolRelative(it.value) }
            .filter { !isAdOrTrackerUrl(it) && isLikelyPlayableCandidate(it) }
            .distinct()
            .toList()
    }

    private fun rankStreamServer(server: AnimeStreamServer): Int {
        val lower = server.url.lowercase()
        val q = server.quality.orEmpty().lowercase()
        val hostScore = when {
            lower.contains("googlevideo.com") || lower.contains("drive.google.com") || lower.contains("googleusercontent.com") -> 50
            lower.contains(".m3u8") -> 45
            lower.contains(".mpd") -> 42
            lower.contains("pixeldrain.com") -> 38
            lower.contains("vkuser.net") || lower.contains("okcdn.ru") -> 32
            lower.contains(".mp4") || lower.contains(".mkv") || lower.contains(".webm") || lower.contains(".mov") -> 28
            else -> 20
        }
        val qScore = when {
            q.contains("1080") -> 10
            q.contains("720") -> 8
            q.contains("auto") -> 7
            q.contains("480") -> 5
            else -> 2
        }
        return hostScore + qScore
    }

    private fun isStreamtapeHost(lower: String): Boolean {
        return lower.contains("streamtape.") || lower.contains("strtape.") ||
            lower.contains("streamta.pe") || lower.contains("shavetape.") ||
            lower.contains("adblocktape.") || lower.contains("tapebadger.")
    }

    private fun isDoodHost(lower: String): Boolean {
        return lower.contains("dood.") || lower.contains("d000d.") ||
            lower.contains("d0o0d.") || lower.contains("do0od.") ||
            lower.contains("ds2play.") || lower.contains("doods.") ||
            lower.contains("vidply.") || lower.contains("myvidplay.")
    }


    private fun extractVidara(
        client: OkHttpClient,
        url: String,
        serverLabel: String,
        defaultQuality: String?,
        referer: String
    ): List<AnimeStreamServer> {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return emptyList()
        val host = uri.host?.takeIf { it.isNotBlank() } ?: return emptyList()
        val scheme = uri.scheme?.takeIf { it.isNotBlank() } ?: "https"
        val origin = "$scheme://$host"
        val filecode = uri.pathSegments.lastOrNull { it.isNotBlank() }
            ?: uri.getQueryParameter("filecode")
            ?: return emptyList()

        val jsonPayload = JSONObject().apply {
            put("filecode", filecode)
            put("device", "android")
            put("codecs", org.json.JSONArray(listOf("av1", "h265")))
        }.toString()

        val mediaType = "application/json; charset=utf-8".toMediaTypeOrNull()
            ?: return emptyList()
        val body = okhttp3.RequestBody.create(mediaType, jsonPayload)
        val req = Request.Builder()
            .url("$origin/api/stream")
            .post(body)
            .header("User-Agent", NetworkClient.BROWSER_UA)
            .header("Content-Type", "application/json")
            .header("Origin", origin)
            .header("Referer", url)
            .build()

        val streamUrl = runCatching {
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use null
                val raw = safeReadText(res)
                val obj = JSONObject(raw)
                obj.optString("streaming_url").trim().takeIf { it.startsWith("http") }
            }
        }.getOrNull() ?: return emptyList()

        return listOf(
            makeServer(
                name = serverLabel.ifBlank { "Vidara" },
                quality = defaultQuality ?: inferQualityLabel(streamUrl),
                url = streamUrl,
                referer = "$origin/"
            )
        )
    }

    private fun extractVidhideFamily(
        client: OkHttpClient,
        url: String,
        serverLabel: String,
        defaultQuality: String?,
        referer: String
    ): List<AnimeStreamServer> {
        val candidateUrls = LinkedHashSet<String>()
        candidateUrls.add(url)
        candidateUrls.add(
            url.replace("/f/", "/v/")
                .replace("/d/", "/v/")
                .replace("/download/", "/v/")
        )
        candidateUrls.add(
            url.replace("/v/", "/e/")
                .replace("/f/", "/e/")
                .replace("/d/", "/e/")
        )

        for (target in candidateUrls) {
            val page = downloadWebpage(client, target, referer) ?: continue
            val origin = inferOriginReferer(page.finalUrl) ?: referer
            val unpacked = unpackAllDeanEdwards(page.body)
            val decodedB64 = decodeBase64Snippets(page.body)
            val combined = buildString {
                append(page.body)
                if (unpacked.isNotBlank()) append('\n').append(unpacked)
                if (decodedB64.isNotBlank()) append('\n').append(decodedB64)
            }

            val foundUrls = LinkedHashSet<String>()
            val keyRegex = Regex(
                """["\']?(?:hls4|hls3|hls2|hls|file|src|url|mp4)["\']?\s*[:=]\s*["\']([^"\']+\.(?:m3u8|mp4|txt)[^"\']*)["\']""",
                RegexOption.IGNORE_CASE
            )
            keyRegex.findAll(combined).forEach { m ->
                val clean = normalizeProtocolRelative(decodeEscapes(m.groupValues[1])).trim()
                if (clean.startsWith("http") && !isAdOrTrackerUrl(clean)) {
                    foundUrls.add(clean)
                }
            }
            extractAllMediaUrlsFromText(combined).forEach { foundUrls.add(it) }

            if (foundUrls.isNotEmpty()) {
                return foundUrls
                    .filter { isLikelyPlayableCandidate(it) }
                    .map { mediaUrl ->
                        makeServer(
                            name = serverLabel.ifBlank { "Vidhide" },
                            quality = defaultQuality ?: inferQualityLabel(mediaUrl),
                            url = mediaUrl,
                            referer = origin
                        )
                    }
                    .distinctBy { it.url }
            }
        }
        return emptyList()
    }

    private fun extractDtube(
        client: OkHttpClient,
        url: String,
        serverLabel: String,
        defaultQuality: String?,
        referer: String
    ): List<AnimeStreamServer> {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return emptyList()
        val videoId = uri.getQueryParameter("v")?.trim()
            ?: uri.pathSegments.lastOrNull { it.isNotBlank() }
            ?: return emptyList()

        val apiCandidates = listOf(
            "https://api.d.tube/video/$videoId",
            "https://api.d.tube/v1/video/$videoId"
        )
        for (apiUrl in apiCandidates) {
            val page = downloadWebpage(client, apiUrl, "https://play.d.tube/") ?: continue
            val direct = extractAllMediaUrlsFromText(page.body)
            if (direct.isNotEmpty()) {
                return direct.map { mediaUrl ->
                    makeServer(
                        name = serverLabel.ifBlank { "D-Tube" },
                        quality = defaultQuality ?: inferQualityLabel(mediaUrl),
                        url = mediaUrl,
                        referer = "https://play.d.tube/"
                    )
                }.distinctBy { it.url }
            }
            val hashMatch = Regex("""["\'](?:hash|ipfs|videohash|src)["\']\s*:\s*["\']([A-Za-z0-9]{32,})["\']""")
                .find(page.body)?.groupValues?.getOrNull(1)
            if (!hashMatch.isNullOrBlank()) {
                val gwUrl = "https://nas1.d.tube/ipfs/$hashMatch"
                return listOf(
                    makeServer(
                        name = serverLabel.ifBlank { "D-Tube" },
                        quality = defaultQuality ?: "HD",
                        url = gwUrl,
                        referer = "https://play.d.tube/"
                    )
                )
            }
        }
        return emptyList()
    }

    private fun isDeadUpstreamHost(url: String): Boolean {
        val lower = url.lowercase()
        return DEAD_UPSTREAM_HOSTS.any { lower.contains(it) }
    }

    private fun isDeadPageContent(html: String): Boolean {
        if (html.isBlank()) return true
        val lower = html.lowercase()
        return lower.contains("file is no longer available") ||
            lower.contains("expired or has been deleted") ||
            lower.contains("video you\u2019re looking for could not be found") ||
            lower.contains("video you're looking for could not be found") ||
            lower.contains("this domain may be for sale") ||
            lower.contains("file was deleted")
    }

    private fun isVidaraHost(lower: String): Boolean {
        return lower.contains("vidara.") || lower.contains("vabiou.")
    }

    private fun isDtubeHost(lower: String): Boolean {
        return lower.contains("play.d.tube") || lower.contains("d.tube/watch")
    }

    private fun isVidhideFamilyHost(lower: String): Boolean {
        return lower.contains("vidhide") || lower.contains("morencius.") ||
            lower.contains("callistanise.") || lower.contains("earnvid") ||
            lower.contains("filelions") || lower.contains("ryderjet") ||
            lower.contains("dhtpre") || lower.contains("peytonepre") ||
            lower.contains("dinisglows") || lower.contains("streamwish") ||
            lower.contains("swishsrv") || lower.contains("hlswish") ||
            lower.contains("wishfast") || lower.contains("embedwish") ||
            lower.contains("cybervynx") || lower.contains("hglink.") ||
            lower.contains("haxloppd.") || lower.contains("uasopt.") ||
            lower.contains("dumbalag.") || lower.contains("taylorplayer.") ||
            lower.contains("vinovo.")
    }

    private fun isMixdropHost(lower: String): Boolean {
        return lower.contains("mixdrop.") || lower.contains("mixdroop.") ||
            lower.contains("mdy48tn97.") || lower.contains("mdfx9dc8n.")
    }

    private fun randomAlphaNumeric(length: Int): String {
        val chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
        return buildString(length) {
            repeat(length) { append(chars.random()) }
        }
    }

    fun extractBlogger(bloggerUrl: String, sharedClient: OkHttpClient? = null): List<AnimeStreamServer> {
        return runCatching {
            val client = sharedClient ?: createSessionClient()
            val page = downloadWebpage(client, bloggerUrl, "https://www.blogger.com/") ?: return emptyList()
            val html = page.body
            val bloggerHeaders = mapOf("Referer" to "https://www.blogger.com/")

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
                                isDirectStream = true,
                                headers = bloggerHeaders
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
                    isDirectStream = true,
                    headers = bloggerHeaders
                )
            }
                .sortedByDescending { it.first }
                .map { it.second }
        }.getOrDefault(emptyList())
    }

    private fun unescapeGoogleUrl(raw: String): String {
        return raw
            .replace("\\u003d", "=")
            .replace("\\u0026", "&")
            .replace("\\u002F", "/")
            .replace("\\u002f", "/")
            .replace("\\/", "/")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
    }

    private fun extractVideoConfigJson(html: String): String? {
        val marker = "VIDEO_CONFIG"
        val idx = html.indexOf(marker)
        if (idx == -1) return null
        val braceStart = html.indexOf('{', idx)
        if (braceStart == -1) return null
        var depth = 0
        var inString = false
        var escaped = false
        for (i in braceStart until html.length) {
            val ch = html[i]
            if (escaped) {
                escaped = false
                continue
            }
            if (ch == '\\') {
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
                    if (depth == 0) return html.substring(braceStart, i + 1)
                }
            }
        }
        return null
    }

    private fun extractHydraxAbyss(
        client: OkHttpClient,
        url: String,
        serverLabel: String,
        defaultQuality: String?,
        referer: String
    ): List<AnimeStreamServer> {
        val page = downloadWebpage(client, url, referer) ?: return emptyList()
        val origin = inferOriginReferer(page.finalUrl) ?: referer
        val fromDirect = extractFromHtmlAndScripts(client, page.body, page.finalUrl, serverLabel, defaultQuality)
        if (fromDirect.isNotEmpty()) return fromDirect
        val decoded = decodeBase64Snippets(page.body)
        if (decoded.isNotBlank()) {
            val fromDecoded = extractFromHtmlAndScripts(client, decoded, page.finalUrl, serverLabel, defaultQuality)
            if (fromDecoded.isNotEmpty()) return fromDecoded
        }
        val slug = Regex("""[?&]v=([A-Za-z0-9_-]+)""").find(page.finalUrl)?.groupValues?.getOrNull(1)
            ?: page.finalUrl.trimEnd('/').substringAfterLast('/').takeIf { it.isNotBlank() }
            ?: return emptyList()
        val apiCandidates = listOf(
            "https://api.abysscdn.com/v1/video/$slug",
            "https://abysscdn.com/api/video/$slug"
        )
        for (apiUrl in apiCandidates) {
            val apiPage = downloadWebpage(client, apiUrl, origin) ?: continue
            val found = extractFromHtmlAndScripts(client, apiPage.body, apiUrl, serverLabel, defaultQuality)
            if (found.isNotEmpty()) return found
        }
        return emptyList()
    }

    private fun extractBuzzHeavier(
        client: OkHttpClient,
        url: String,
        serverLabel: String,
        defaultQuality: String?
    ): List<AnimeStreamServer> {
        val clean = url.trim().trimEnd('/')
        val dlUrl = if (clean.endsWith("/download")) clean else "$clean/download"
        val req = Request.Builder()
            .url(dlUrl)
            .header("User-Agent", NetworkClient.BROWSER_UA)
            .header("Referer", clean)
            .header("hx-request", "true")
            .header("hx-current-url", clean)
            .build()
        val redirectUrl = runCatching {
            client.newBuilder().followRedirects(false).build().newCall(req).execute().use { res ->
                res.header("hx-redirect")?.trim()?.takeIf { it.startsWith("http") }
                    ?: res.header("Location")?.trim()?.takeIf { it.startsWith("http") }
            }
        }.getOrNull() ?: return emptyList()
        return listOf(
            makeServer(
                name = serverLabel.ifBlank { "BuzzHeavier" },
                quality = defaultQuality ?: inferQualityLabel(redirectUrl),
                url = redirectUrl,
                referer = clean
            )
        )
    }
}

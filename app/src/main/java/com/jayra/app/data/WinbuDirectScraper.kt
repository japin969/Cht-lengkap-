package com.jayra.app.data

import okhttp3.FormBody
import okhttp3.Request
import org.jsoup.Jsoup

object WinbuDirectScraper {

    private const val BASE = "https://winbu.org"
    private val client by lazy { NetworkClient.createVideoExtractorClient(okhttp3.CookieJar.NO_COOKIES) }

    private fun fetchHtml(url: String, referer: String = "$BASE/"): String? {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", NetworkClient.BROWSER_UA)
                .header("Referer", referer)
                .header("Accept", "text/html,application/xhtml+xml,*/*;q=0.8")
                .build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use null
                res.body?.string()?.takeIf { it.isNotBlank() && !it.contains("cf-turnstile") }
            }
        }.getOrNull()
    }

    private fun normalizeUrl(raw: String?): String? {
        val t = raw?.trim()?.takeIf { it.isNotBlank() } ?: return null
        return when {
            t.startsWith("//") -> "https:$t"
            t.startsWith("/") -> "$BASE$t"
            else -> t
        }
    }

    private fun slugFromUrl(url: String): String =
        url.trimEnd('/').substringAfterLast('/').substringBefore('?').trim()

    fun fetchHomeFallback(): WinbuHomeData? {
        val html = fetchHtml("$BASE/") ?: return null
        val doc = Jsoup.parse(html, BASE)
        val seen = HashSet<String>()
        val items = mutableListOf<WinbuItem>()

        for (a in doc.select("a[href]")) {
            val href = a.absUrl("href").ifBlank { a.attr("href") }
            if (!href.contains("/anime/") && !href.contains("/film/") && !href.contains("/series/")) continue
            val slug = slugFromUrl(href)
            if (slug.isBlank() || !seen.add(slug)) continue
            val imgEl = a.selectFirst("img") ?: a.parent()?.selectFirst("img")
            val img = imgEl?.let { it.absUrl("data-src").ifBlank { it.absUrl("data-lazy-src") }.ifBlank { it.absUrl("src") } }
            val title = a.attr("title").ifBlank {
                a.selectFirst("h2,h3,h4,.title,.judul")?.text() ?: imgEl?.attr("alt") ?: a.text()
            }.trim()
            if (title.length < 2) continue
            val kind = when {
                href.contains("/film/", true) -> "film"
                href.contains("/series/", true) -> "series"
                else -> "anime"
            }
            items.add(WinbuItem(title = title, id = slug, slug = slug, type = kind, image = normalizeUrl(img), url = href))
            if (items.size >= 40) break
        }
        if (items.isEmpty()) return null
        val films = items.filter { it.type == "film" }
        val series = items.filter { it.type == "series" }
        val animes = items.filter { it.type == "anime" }.ifEmpty { items }
        return WinbuHomeData(
            top10Anime = animes.take(10),
            top10Film = films.take(10),
            latestAnime = animes.take(18),
            latestFilm = films.take(12),
            latestSeries = series.take(12)
        )
    }

    fun fetchDetailFallback(id: String, kindHint: String): WinbuDetailData? {
        val cleanId = id.trim().trim('/')
        if (cleanId.isBlank()) return null
        val lower = kindHint.lowercase()
        val urls = when {
            lower.contains("film") || lower.contains("movie") ->
                listOf("$BASE/film/$cleanId/", "$BASE/$cleanId/", "$BASE/anime/$cleanId/", "$BASE/series/$cleanId/")
            lower.contains("series") || lower.contains("tv") ->
                listOf("$BASE/series/$cleanId/", "$BASE/anime/$cleanId/", "$BASE/$cleanId/")
            else ->
                listOf("$BASE/anime/$cleanId/", "$BASE/series/$cleanId/", "$BASE/film/$cleanId/", "$BASE/$cleanId/")
        }
        val html = urls.firstNotNullOfOrNull { fetchHtml(it) } ?: return null
        val doc = Jsoup.parse(html, BASE)

        val title = doc.selectFirst("h1")?.text()?.trim()?.takeIf { it.isNotBlank() }
            ?: doc.selectFirst("meta[property=og:title]")?.attr("content")?.trim()
            ?: cleanId.replace('-', ' ')
        val image = normalizeUrl(
            doc.selectFirst("meta[property=og:image]")?.attr("content")
                ?: doc.selectFirst(".thumb img, .poster img, article img")?.absUrl("src")
        )
        val synopsis = doc.selectFirst(".sinopsis, .synopsis, .entry-content p, meta[name=description]")?.let {
            if (it.tagName() == "meta") it.attr("content") else it.text()
        }?.trim()?.takeIf { it.isNotBlank() }

        val seenEp = HashSet<String>()
        val episodes = doc.select("a[href]").mapNotNull { a ->
            val href = a.absUrl("href")
            if (!href.contains("episode", true)) return@mapNotNull null
            val epId = slugFromUrl(href)
            if (epId.isBlank() || !seenEp.add(epId)) return@mapNotNull null
            WinbuEpisodeRef(title = a.text().trim().ifBlank { epId.replace('-', ' ') }, id = epId, slug = epId, url = href)
        }

        val streamOpts = parseStreamEntries(doc)
            .groupBy { it.resolution ?: "HD" }
            .mapValues { (_, list) ->
                list.map { WinbuFilmStreamOption(server = it.server, post = it.data?.post, nume = it.data?.nume, type = it.data?.type) }
            }.takeIf { it.isNotEmpty() }

        return WinbuDetailData(
            title = title,
            image = image,
            synopsis = synopsis,
            info = WinbuDetailInfo(type = kindHint),
            episodes = episodes.takeIf { it.isNotEmpty() },
            downloads = parseDownloads(doc).takeIf { it.isNotEmpty() },
            streamOptions = streamOpts
        )
    }

    fun fetchEpisodeFallback(episodeId: String): WinbuEpisodeData? {
        val cleanId = episodeId.trim().trim('/')
        if (cleanId.isBlank()) return null
        val html = fetchHtml("$BASE/$cleanId/") ?: fetchHtml("$BASE/episode/$cleanId/") ?: return null
        val doc = Jsoup.parse(html, BASE)
        val title = doc.selectFirst("h1")?.text()?.trim().orEmpty().ifBlank { cleanId.replace('-', ' ') }
        return WinbuEpisodeData(
            title = title,
            downloads = parseDownloads(doc).takeIf { it.isNotEmpty() },
            streams = parseStreamEntries(doc).takeIf { it.isNotEmpty() }
        )
    }

    fun fetchEmbedFallback(post: String, nume: String, type: String): String? {
        for (action in listOf("doo_player_ajax", "player_ajax", "winbu_player_ajax")) {
            val html = runCatching {
                val body = FormBody.Builder().add("action", action).add("post", post).add("nume", nume).add("type", type).build()
                val req = Request.Builder()
                    .url("$BASE/wp-admin/admin-ajax.php")
                    .post(body)
                    .header("User-Agent", NetworkClient.BROWSER_UA)
                    .header("Referer", "$BASE/")
                    .header("X-Requested-With", "XMLHttpRequest")
                    .build()
                client.newCall(req).execute().use { res ->
                    if (res.isSuccessful) res.body?.string().orEmpty() else ""
                }
            }.getOrDefault("")
            if (html.isBlank()) continue
            val doc = Jsoup.parse(html, BASE)
            val url = doc.selectFirst("iframe")?.let { it.attr("src").ifBlank { it.attr("data-src") } }
                ?: Regex("""https?://[^\s"'<>\\]+""").find(html)?.value
            if (!url.isNullOrBlank() && !url.contains("winbu.org/wp-", true)) {
                return normalizeUrl(url)
            }
        }
        return null
    }

    private fun parseStreamEntries(doc: org.jsoup.nodes.Document): List<WinbuStreamEntry> {
        return doc.select("[data-post][data-nume]").mapNotNull { el ->
            val post = el.attr("data-post").trim()
            val nume = el.attr("data-nume").trim()
            if (post.isBlank() || nume.isBlank()) return@mapNotNull null
            val type = el.attr("data-type").trim().ifBlank { "schtml" }
            val label = el.text().trim().ifBlank { "Server $nume" }
            val res = Regex("""(1080p|720p|480p|360p)""", RegexOption.IGNORE_CASE).find(label)?.value ?: "HD"
            WinbuStreamEntry(resolution = res, server = label, data = WinbuStreamDataParam(post = post, nume = nume, type = type))
        }
    }

    private fun parseDownloads(doc: org.jsoup.nodes.Document): List<WinbuDownloadGroup> {
        val hostMap = listOf(
            "pixeldrain.com" to "Pixeldrain",
            "filedon.co" to "Filedon",
            "gofile.io" to "Gofile",
            "mega.nz" to "Mega",
            "drive.google.com" to "GDrive",
            "blogger.com" to "Blogger",
            "krakenfiles.com" to "Krakenfiles",
            "vidhide" to "Vidhide",
            "filelions" to "Filelions",
            "streamwish" to "Streamwish",
            "mp4upload.com" to "Mp4upload",
            "yourupload.com" to "YourUpload",
            "streamtape" to "Streamtape",
            "dood" to "DoodStream",
            "mixdrop" to "Mixdrop",
            "acefile.co" to "Acefile",
            "fileditch" to "Fileditch",
            "ok.ru" to "OK.ru",
            "rumble.com" to "Rumble",
            "dailymotion.com" to "Dailymotion"
        )
        val links = doc.select("a[href]").mapNotNull { el ->
            val href = el.absUrl("href").trim()
            if (href.isBlank()) return@mapNotNull null
            val lower = href.lowercase()
            val matched = hostMap.firstOrNull { lower.contains(it.first) }?.second
                ?: if (lower.contains(".mp4") || lower.contains(".m3u8")) "Direct" else null
            matched?.let { WinbuDownloadLink(server = el.text().trim().ifBlank { it }, url = href) }
        }.distinctBy { it.url }
        return if (links.isEmpty()) emptyList() else listOf(WinbuDownloadGroup(resolution = "HD", links = links))
    }
}

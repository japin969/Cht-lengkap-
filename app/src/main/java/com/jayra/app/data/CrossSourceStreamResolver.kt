package com.jayra.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import org.jsoup.Jsoup
import java.net.URLEncoder

object CrossSourceStreamResolver {

    private val animeApi by lazy { AnimeApi.create() }
    private val donghuaApi by lazy { DonghuaApiClient.service }
    private val httpClient by lazy { NetworkClient.createVideoExtractorClient(okhttp3.CookieJar.NO_COOKIES) }

    suspend fun resolveFromOtherSources(
        rawTitle: String,
        episodeHint: String?,
        excludeProvider: String
    ): List<AnimeStreamServer> = withContext(Dispatchers.IO) {
        val cleanTitle = normalizeTitle(rawTitle)
        if (cleanTitle.length < 2) return@withContext emptyList()
        val targetEp = extractEpisodeNumber(episodeHint) ?: extractEpisodeNumber(rawTitle)

        coroutineScope {
            val tasks = buildList {
                if (!excludeProvider.equals("animekompi", ignoreCase = true)) {
                    add(async {
                        runCatching {
                            withTimeoutOrNull(14_000L) { searchAnimeKompi(cleanTitle, targetEp) }.orEmpty()
                        }.getOrDefault(emptyList())
                    })
                }
                if (!excludeProvider.equals("donghua", ignoreCase = true)) {
                    add(async {
                        runCatching {
                            withTimeoutOrNull(14_000L) { searchDonghua(cleanTitle, targetEp) }.orEmpty()
                        }.getOrDefault(emptyList())
                    })
                }
                if (!excludeProvider.equals("winbu", ignoreCase = true)) {
                    add(async {
                        runCatching {
                            withTimeoutOrNull(14_000L) { searchWinbu(cleanTitle, targetEp) }.orEmpty()
                        }.getOrDefault(emptyList())
                    })
                }
            }
            for (job in tasks) {
                val streams = job.await()
                if (streams.isNotEmpty()) return@coroutineScope streams
            }
            emptyList()
        }
    }

    private suspend fun searchAnimeKompi(title: String, targetEp: Int?): List<AnimeStreamServer> {
        val items = animeApi.search(title, 1).body()?.data?.resolveItems().orEmpty()
        val best = items.firstOrNull { isTitleMatch(title, it.displayTitle) } ?: items.firstOrNull() ?: return emptyList()
        val detail = animeApi.getDetail(best.resolvedSlug).body()?.data ?: return emptyList()
        val eps = detail.episodes.orEmpty()
        val epItem = if (targetEp != null) {
            eps.firstOrNull { extractEpisodeNumber(it.title ?: it.resolvedSlug) == targetEp }
        } else {
            eps.firstOrNull()
        } ?: return emptyList()

        val epData = animeApi.getEpisode(epItem.resolvedSlug).body()?.data
        val mirrors = buildList {
            epData?.mirrors?.let { addAll(it) }
            if (isEmpty()) {
                addAll(animeApi.getEpisodeMirrors(epItem.resolvedSlug).body()?.data?.mirrors.orEmpty())
            }
            epData?.defaultIframe?.takeIf { it.isNotBlank() }?.let { iframe ->
                if (none { it.resolvedUrl == iframe }) {
                    add(AnimeMirrorRaw(name = "AnimeKompi Alt", url = iframe, type = "embed"))
                }
            }
        }
        for (m in mirrors) {
            val streams = JayraStreamExtractor.resolveMirrorToDirectStreams(m, "https://v11.animekompi.sbs/")
            if (streams.isNotEmpty()) {
                return streams.map { it.copy(name = "${it.name} (Alt)") }
            }
        }
        return emptyList()
    }

    private suspend fun searchDonghua(title: String, targetEp: Int?): List<AnimeStreamServer> {
        val items = donghuaApi.search(title, 1).resolveItems()
        val best = items.firstOrNull { isTitleMatch(title, it.displayTitle) } ?: items.firstOrNull() ?: return emptyList()
        val detail = donghuaApi.getDetail(best.resolvedSlug)
        val eps = detail.episodesList.orEmpty()
        val epItem = if (targetEp != null) {
            eps.firstOrNull {
                (it.episodeNumber?.trim()?.toIntOrNull() == targetEp) ||
                    (extractEpisodeNumber(it.episode ?: it.slug) == targetEp)
            }
        } else {
            eps.firstOrNull()
        } ?: return emptyList()
        val epSlug = epItem.slug?.takeIf { it.isNotBlank() } ?: return emptyList()

        val epData = donghuaApi.getEpisode(epSlug)
        val servers = buildList {
            epData.streaming?.mainUrl?.let { if (!it.url.isNullOrBlank()) add(it) }
            epData.streaming?.servers.orEmpty().forEach { s ->
                if (!s.url.isNullOrBlank() && none { it.url == s.url }) add(s)
            }
        }
        for (srv in servers) {
            val u = srv.url?.trim().orEmpty()
            val streams = JayraStreamExtractor.extract(u, "${srv.name ?: "Donghua"} (Alt)", "HD", "https://anichin.moe/")
            if (streams.isNotEmpty()) return streams
        }
        return emptyList()
    }

    private fun searchWinbu(title: String, targetEp: Int?): List<AnimeStreamServer> {
        val q = URLEncoder.encode(title, "UTF-8")
        val searchHtml = fetchHtml("https://winbu.org/?s=$q") ?: return emptyList()
        val doc = Jsoup.parse(searchHtml, "https://winbu.org")
        val link = doc.select("a[href]").firstOrNull { a ->
            val href = a.absUrl("href")
            val text = a.attr("title").ifBlank { a.text() }
            (href.contains("/anime/") || href.contains("/film/") || href.contains("/series/")) &&
                isTitleMatch(title, text)
        }?.absUrl("href") ?: return emptyList()

        val slug = link.trimEnd('/').substringAfterLast('/')
        val kind = when {
            link.contains("/film/") -> "film"
            link.contains("/series/") -> "series"
            else -> "anime"
        }
        val detail = WinbuDirectScraper.fetchDetailFallback(slug, kind) ?: return emptyList()
        val targetUrl = if (targetEp != null && !detail.episodes.isNullOrEmpty()) {
            detail.episodes.firstOrNull { extractEpisodeNumber(it.title ?: it.slug) == targetEp }?.url
        } else {
            detail.episodes?.firstOrNull()?.url ?: link
        } ?: return emptyList()

        val epHtml = fetchHtml(targetUrl) ?: return emptyList()
        return JayraStreamExtractor.extractFromRawHtml(epHtml, targetUrl, "Winbu Alt", "HD")
    }

    private fun fetchHtml(url: String): String? = runCatching {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", NetworkClient.BROWSER_UA)
            .header("Referer", "https://winbu.org/")
            .build()
        httpClient.newCall(req).execute().use { res ->
            if (!res.isSuccessful) null else res.body?.string()
        }
    }.getOrNull()

    fun normalizeTitle(raw: String): String {
        return raw
            .replace(Regex("""\b(?:episode|eps?|ep)\s*0*\d+.*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\b(?:subtitle\s+indonesia|sub\s+indo|batch|bd|ova|movie|season\s*\d+|s\d+)\b""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\[(?:480p|720p|1080p|hd|sd|mp4|mkv|indo)[^\]]*\]""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""[^A-Za-z0-9\s:-]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    fun extractEpisodeNumber(text: String?): Int? {
        if (text.isNullOrBlank()) return null
        val m = Regex("""(?:episode|eps?|ep|-)\s*0*(\d{1,4})(?:\b|[^0-9])""", RegexOption.IGNORE_CASE).find(text)
            ?: Regex("""\b0*(\d{1,4})\b""").find(text)
        return m?.groupValues?.getOrNull(1)?.toIntOrNull()
    }

    private fun isTitleMatch(query: String, candidate: String): Boolean {
        val qWords = query.lowercase().split(" ").filter { it.length >= 3 }.toSet()
        if (qWords.isEmpty()) return candidate.contains(query, ignoreCase = true)
        val cLower = candidate.lowercase()
        val hits = qWords.count { cLower.contains(it) }
        return hits * 2 >= qWords.size
    }
}

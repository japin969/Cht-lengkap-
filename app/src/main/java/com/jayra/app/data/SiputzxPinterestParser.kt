package com.jayra.app.data

import java.net.URLEncoder

/** Pure data models mirroring the Node scraper output. */
data class SiputzxPinner(
    val username: String = "",
    val name: String = ""
)

data class SiputzxBoard(
    val id: String = "",
    val name: String = ""
)

data class SiputzxPin(
    val id: String = "",
    val title: String = "",
    val description: String = "",
    val pin: String = "",
    val type: String = "image",
    val image: String = "",
    val video: String = "",
    val pinner: SiputzxPinner = SiputzxPinner(),
    val board: SiputzxBoard = SiputzxBoard()
)

data class SiputzxSearchResult(
    val query: String = "",
    val total: Int = 0,
    val results: List<SiputzxPin> = emptyList()
)

data class SiputzxDownloadResult(
    val title: String = "",
    val description: String = "",
    val url: String = "",
    val mediaType: String = "image",
    val result: SiputzxDownloadMedia = SiputzxDownloadMedia()
)

data class SiputzxDownloadMedia(
    val video: String = "",
    val image: String = "",
    val allVideos: List<String> = emptyList()
)

/**
 * Pure Kotlin port of the Node Pinterest scraper (siputzx API + HTML download).
 * Network calls live elsewhere; these helpers are fully unit-testable.
 */
object SiputzxPinterestParser {

    const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"

    /** Mirrors Node: rawImg.replace(/\/\d+x\d*([_\/])/, '/originals$1').replace(/\/\d+x\//, '/originals/') */
    fun cleanImageUrl(raw: String): String {
        if (raw.isBlank()) return ""
        return raw
            .replace(Regex("""/\d+x\d*([_/])"""), "/originals$1")
            .replace(Regex("""/\d+x/"""), "/originals/")
    }

    fun isUrl(input: String): Boolean =
        input.trim().startsWith("http://") || input.trim().startsWith("https://")

    @Suppress("UNCHECKED_CAST")
    fun mapSearchItem(item: Any?): SiputzxPin? {
        val map = item as? Map<*, *> ?: return null
        val id = map["id"]?.toString().orEmpty()
        val rawImg = (map["image_url"] as? String)
            ?: (map["image"] as? String)
            ?: ((map["images"] as? Map<*, *>)?.get("orig") as? Map<*, *>)?.get("url") as? String
            ?: ""
        val cleanImg = cleanImageUrl(rawImg)
        val title = (map["grid_title"] as? String) ?: (map["title"] as? String) ?: ""
        val description = (map["description"] as? String).orEmpty().trim()
        val pin = (map["pin"] as? String)
            ?: if (id.isNotBlank()) "https://www.pinterest.com/pin/$id/" else ""
        val type = (map["type"] as? String)?.takeIf { it.isNotBlank() } ?: "image"
        val video = (map["video_url"] as? String).orEmpty()
        val pinnerMap = map["pinner"] as? Map<*, *>
        val pinner = SiputzxPinner(
            username = pinnerMap?.get("username")?.toString().orEmpty(),
            name = pinnerMap?.get("name")?.toString().orEmpty()
        )
        val boardMap = map["board"] as? Map<*, *>
        val board = SiputzxBoard(
            id = boardMap?.get("id")?.toString().orEmpty(),
            name = boardMap?.get("name")?.toString().orEmpty()
        )
        return SiputzxPin(
            id = id,
            title = title,
            description = description,
            pin = pin,
            type = type,
            image = cleanImg,
            video = video,
            pinner = pinner,
            board = board
        )
    }

    @Suppress("UNCHECKED_CAST")
    fun mapSearchResponse(query: String, raw: Any?, limit: Int): SiputzxSearchResult {
        val list: List<*> = when (raw) {
            is List<*> -> raw
            is Map<*, *> -> (raw["data"] as? List<*>) ?: (raw["results"] as? List<*>) ?: emptyList()
            else -> emptyList()
        }
        val safeLimit = if (limit <= 0) list.size else limit.coerceAtMost(list.size)
        val sliced = list.take(safeLimit)
        val results = sliced.mapNotNull { mapSearchItem(it) }
        return SiputzxSearchResult(query = query, total = results.size, results = results)
    }

    /** Picks the best video URL: 720w, 540w, 360w, then first. */
    fun bestVideo(urls: List<String>): String {
        if (urls.isEmpty()) return ""
        val decoded = urls.map { it.replace("&amp;", "&") }
        val pick = listOf("720w", "540w", "360w").firstNotNullOfOrNull { q ->
            decoded.firstOrNull { it.contains(q, ignoreCase = true) }
        }
        return pick ?: decoded.first()
    }

    /** Collects unique .mp4 urls from HTML, decoded, filtered to pinimg.com. */
    fun collectVideoUrls(html: String): List<String> {
        val regex = Regex("""https?://[^"'\s<>]+\.mp4[^"'\s<>]*""", RegexOption.IGNORE_CASE)
        val found = regex.findAll(html).map { it.value }.toList()
        val decoded = found.map { it.replace("&amp;", "&") }
        return decoded.filter { it.contains("pinimg.com", ignoreCase = true) }.distinct()
    }

    private val IMAGE_HASH_REGEX = Regex("""/([0-9a-f]{2}/[0-9a-f]{2}/[0-9a-f]{2}/[0-9a-f]{32}\.(?:jpg|jpeg|png|webp))""", RegexOption.IGNORE_CASE)
    private const val BAD_HASH = "d53b014d86a6b6761bf649a0ed813c2b"

    /** Extracts the first valid image hash and returns full original URL. */
    fun extractImageHash(html: String): String {
        val matches = IMAGE_HASH_REGEX.findAll(html).map { it.groupValues[1] }.distinct().toList()
        val chosen = matches.firstOrNull { !it.contains(BAD_HASH, ignoreCase = true) }
        return if (chosen.isNullOrBlank()) "" else "https://i.pinimg.com/originals/$chosen"
    }

    private fun titleFromHtml(html: String): String {
        val m = Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).find(html)
        val raw = m?.groupValues?.get(1).orEmpty()
        return raw.replace(Regex("""\s*\|\s*Pinterest.*""", RegexOption.IGNORE_CASE), "").trim()
    }

    private fun descriptionFromHtml(html: String): String {
        val m = Regex("""<meta[^>]+name=["']description["'][^>]+content=["']([^"']*)["']""", RegexOption.IGNORE_CASE).find(html)
            ?: Regex("""<meta[^>]+content=["']([^"']*)["'][^>]+name=["']description["']""", RegexOption.IGNORE_CASE).find(html)
        return m?.groupValues?.get(1).orEmpty().trim()
    }

    fun parseDownload(html: String, finalUrl: String): SiputzxDownloadResult {
        val title = titleFromHtml(html)
        val description = descriptionFromHtml(html)
        val videos = collectVideoUrls(html)
        val best = bestVideo(videos)
        val image = extractImageHash(html)
        val mediaType = if (best.isNotBlank()) "video" else "image"
        val url = if (mediaType == "video") best else image.ifBlank { finalUrl }
        return SiputzxDownloadResult(
            title = title,
            description = description,
            url = url,
            mediaType = mediaType,
            result = SiputzxDownloadMedia(video = best, image = image, allVideos = videos)
        )
    }

    fun encodeQuery(query: String): String = URLEncoder.encode(query, "UTF-8")
}
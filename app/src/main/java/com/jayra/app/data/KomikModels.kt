package com.jayra.app.data

import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject

@Immutable
data class KomikItem(
    val title: String = "",
    val slug: String = "",
    val link: String = "",
    val cover: String = "",
    val type: String = "",
    val genre: String = "",
    val latestChapter: String = "",
    val rating: String = "",
    val timeAgo: String = "",
    val synopsis: String = ""
) {
    val cleanTitle: String
        get() = title.removePrefix("Komik ").trim().ifBlank { "Tanpa Judul" }

    val resolvedSlug: String
        get() = slug.trim().trimEnd('/').substringAfterLast('/').takeIf { it.isNotBlank() }
            ?: link.trim().trimEnd('/').substringAfterLast('/').trim()

    val resolvedCover: String
        get() {
            val raw = cover.trim()
            return when {
                raw.startsWith("//") -> "https:$raw"
                raw.startsWith("/") -> "https://komiku.org$raw"
                raw.startsWith("http://") -> raw.replaceFirst("http://", "https://")
                else -> raw
            }
        }
}

@Immutable
data class KomikGenre(
    val name: String,
    val value: String
)

@Immutable
data class KomikChapter(
    val title: String = "",
    val slug: String = "",
    val link: String = "",
    val date: String = ""
) {
    val resolvedSlug: String
        get() = slug.trim().trimEnd('/').substringAfterLast('/').takeIf { it.isNotBlank() }
            ?: link.trim().trimEnd('/').substringAfterLast('/').trim()
}

@Immutable
data class KomikDetail(
    val slug: String = "",
    val title: String = "",
    val indonesianTitle: String = "",
    val cover: String = "",
    val author: String = "",
    val type: String = "",
    val status: String = "",
    val rating: String = "",
    val synopsis: String = "",
    val genres: List<String> = emptyList(),
    val chapters: List<KomikChapter> = emptyList()
)

@Immutable
data class KomikChapterPage(
    val chapterTitle: String = "",
    val mangaTitle: String = "",
    val images: List<String> = emptyList(),
    val proxyImages: List<String> = emptyList(),
    val prevSlug: String? = null,
    val nextSlug: String? = null,
    val comicSlug: String? = null
)

@Immutable
data class KomikSystemReport(
    val health: String = "",
    val stats: String = "",
    val fullStats: String = "",
    val analytics: String = "",
    val comparison: String = "",
    val docs: String = ""
)

object KomikJsonParser {

    fun extractSlug(raw: String?): String {
        val t = raw?.trim().orEmpty()
        if (t.isBlank() || t == "null") return ""
        return t.trimEnd('/').substringAfterLast('/').substringBefore('?').trim()
    }

    fun parseItemList(rawJson: String): List<KomikItem> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: run {
            val arr = runCatching { JSONArray(rawJson) }.getOrNull() ?: return emptyList()
            return parseArray(arr)
        }
        val keys = listOf(
            "comics", "results", "data", "trending", "popular", "latest",
            "ranking", "recommendations", "sample_data", "items", "list"
        )
        for (k in keys) {
            val arr = root.optJSONArray(k)
            if (arr != null && arr.length() > 0) {
                return parseArray(arr)
            }
        }
        val dataObj = root.optJSONObject("data")
        if (dataObj != null) {
            for (k in keys) {
                val arr = dataObj.optJSONArray(k)
                if (arr != null && arr.length() > 0) return parseArray(arr)
            }
            if (dataObj.has("title") || dataObj.has("slug")) {
                return listOfNotNull(parseSingleItem(dataObj))
            }
        }
        if (root.has("title") && (root.has("slug") || root.has("link") || root.has("url"))) {
            return listOfNotNull(parseSingleItem(root))
        }
        val comicObj = root.optJSONObject("comic") ?: root.optJSONObject("random")
        if (comicObj != null) {
            return listOfNotNull(parseSingleItem(comicObj))
        }
        return emptyList()
    }

    fun parseHomepageBundles(rawJson: String): Triple<List<KomikItem>, List<KomikItem>, List<KomikItem>> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull()
            ?: return Triple(emptyList(), emptyList(), emptyList())
        val popular = parseArray(root.optJSONArray("popular"))
        val latest = parseArray(root.optJSONArray("latest"))
        val ranking = parseArray(root.optJSONArray("ranking"))
        return Triple(popular, latest, ranking)
    }

    private fun parseArray(arr: JSONArray?): List<KomikItem> {
        if (arr == null) return emptyList()
        val out = ArrayList<KomikItem>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            parseSingleItem(obj)?.let { out.add(it) }
        }
        return out.distinctBy { it.resolvedSlug.ifBlank { it.cleanTitle } }
    }

    fun parseSingleItem(obj: JSONObject): KomikItem? {
        val title = obj.optString("title").ifBlank { obj.optString("name") }.trim()
        val link = listOf("link", "url", "href", "detailUrl")
            .firstNotNullOfOrNull { k -> obj.optString(k).trim().takeIf { it.isNotBlank() && it != "null" } }
            .orEmpty()
        val slug = obj.optString("slug").trim().takeIf { it.isNotBlank() && it != "null" }
            ?: extractSlug(link)
        if (title.isBlank() && slug.isBlank()) return null
        val cover = listOf("image", "thumbnail", "cover", "poster", "img")
            .firstNotNullOfOrNull { k -> obj.optString(k).trim().takeIf { it.isNotBlank() && it != "null" } }
            .orEmpty()
        val chapter = listOf("chapter", "latestChapter", "latest_chapter", "last_chapter")
            .firstNotNullOfOrNull { k -> obj.optString(k).trim().takeIf { it.isNotBlank() && it != "null" } }
            .orEmpty()
        val type = obj.optString("type").trim().takeIf { it != "null" }.orEmpty()
        val genre = obj.optString("genre").trim().takeIf { it != "null" }.orEmpty()
        val rating = obj.optString("rating").ifBlank { obj.optString("score") }.trim().takeIf { it != "null" }.orEmpty()
        val timeAgo = obj.optString("time_ago").ifBlank { obj.optString("updatedAt") }.trim().takeIf { it != "null" }.orEmpty()
        val synopsis = obj.optString("description").ifBlank { obj.optString("synopsis") }.trim().takeIf { it != "null" }.orEmpty()
        return KomikItem(
            title = title,
            slug = slug,
            link = link,
            cover = cover,
            type = type,
            genre = genre,
            latestChapter = chapter,
            rating = rating,
            timeAgo = timeAgo,
            synopsis = synopsis
        )
    }

    fun parseGenres(rawJson: String): List<KomikGenre> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val arr = root.optJSONArray("data") ?: root.optJSONArray("genres") ?: return emptyList()
        val out = mutableListOf<KomikGenre>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val name = obj.optString("name").ifBlank { obj.optString("title") }.trim()
            val value = obj.optString("value").ifBlank { obj.optString("slug") }.ifBlank { name.lowercase().replace(" ", "-") }.trim()
            if (name.isNotBlank() && value.isNotBlank()) {
                out.add(KomikGenre(name = name, value = value))
            }
        }
        return out
    }

    fun parseDetail(rawJson: String, fallbackSlug: String): KomikDetail? {
        val root0 = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
        val root = root0.optJSONObject("data") ?: root0
        val title = root.optString("title").trim()
        if (title.isBlank() && root.optJSONArray("chapters") == null) return null
        val info = root.optJSONObject("info") ?: root.optJSONObject("metadata")
        val cover = listOf("image", "thumbnail", "cover", "poster")
            .firstNotNullOfOrNull { k -> root.optString(k).trim().takeIf { it.isNotBlank() && it != "null" } }
            .orEmpty()
        val genresList = mutableListOf<String>()
        val gArr = root.optJSONArray("genres") ?: info?.optJSONArray("genres")
        if (gArr != null) {
            for (i in 0 until gArr.length()) {
                val item = gArr.opt(i)
                val gName = when (item) {
                    is JSONObject -> item.optString("name").ifBlank { item.optString("title") }
                    is String -> item
                    else -> ""
                }.trim()
                if (gName.isNotBlank()) genresList.add(gName)
            }
        }
        val chArr = root.optJSONArray("chapters") ?: root.optJSONArray("chapter_list") ?: JSONArray()
        val chapters = mutableListOf<KomikChapter>()
        for (i in 0 until chArr.length()) {
            val cObj = chArr.optJSONObject(i) ?: continue
            val cTitle = cObj.optString("title").ifBlank { cObj.optString("chapter") }.ifBlank { cObj.optString("name") }.trim()
            val cLink = cObj.optString("link").ifBlank { cObj.optString("url") }.trim()
            val cSlug = cObj.optString("slug").trim().takeIf { it.isNotBlank() && it != "null" } ?: extractSlug(cLink)
            val cDate = cObj.optString("date").ifBlank { cObj.optString("release") }.ifBlank { cObj.optString("time") }.trim().takeIf { it != "null" }.orEmpty()
            if (cSlug.isNotBlank() || cTitle.isNotBlank()) {
                chapters.add(KomikChapter(title = cTitle.ifBlank { cSlug }, slug = cSlug, link = cLink, date = cDate))
            }
        }
        return KomikDetail(
            slug = root.optString("slug").takeIf { it.isNotBlank() && it != "null" } ?: fallbackSlug,
            title = title.ifBlank { fallbackSlug.replace("-", " ") },
            indonesianTitle = root.optString("title_indonesian").takeIf { it != "null" }.orEmpty(),
            cover = cover,
            author = root.optString("author").ifBlank { info?.optString("author").orEmpty() }.takeIf { it != "null" }.orEmpty(),
            type = root.optString("type").ifBlank { info?.optString("type").orEmpty() }.takeIf { it != "null" }.orEmpty(),
            status = root.optString("status").ifBlank { info?.optString("status").orEmpty() }.takeIf { it != "null" }.orEmpty(),
            rating = root.optString("rating").ifBlank { info?.optString("rating").orEmpty() }.takeIf { it != "null" }.orEmpty(),
            synopsis = root.optString("synopsis").ifBlank { root.optString("description") }.takeIf { it != "null" }.orEmpty(),
            genres = genresList,
            chapters = chapters
        )
    }

    fun parseChapter(rawJson: String, navJson: String?): KomikChapterPage? {
        val root0 = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
        val root = root0.optJSONObject("data") ?: root0
        val imgArr = root.optJSONArray("images") ?: root.optJSONArray("pages") ?: JSONArray()
        val proxyArr = root.optJSONArray("imagesproxy") ?: JSONArray()
        val imgs = mutableListOf<String>()
        for (i in 0 until imgArr.length()) {
            val raw = imgArr.optString(i).trim()
            if (raw.startsWith("http")) imgs.add(raw)
        }
        val proxies = mutableListOf<String>()
        for (i in 0 until proxyArr.length()) {
            val raw = proxyArr.optString(i).trim()
            if (raw.startsWith("http")) proxies.add(raw)
        }
        val finalImgs = if (imgs.isNotEmpty()) imgs else proxies
        val navObj = root.optJSONObject("navigation")
        val extNav = navJson?.let { runCatching { JSONObject(it) }.getOrNull() }
        val prev = extractSlug(extNav?.optString("previousChapter"))
            .ifBlank { extractSlug(navObj?.optString("previousChapter")) }
            .ifBlank { extractSlug(navObj?.optString("prev")) }
            .takeIf { it.isNotBlank() }
        val next = extractSlug(extNav?.optString("nextChapter"))
            .ifBlank { extractSlug(navObj?.optString("nextChapter")) }
            .ifBlank { extractSlug(navObj?.optString("next")) }
            .takeIf { it.isNotBlank() }
        val comicSlug = extractSlug(extNav?.optString("chapterList"))
            .ifBlank { extractSlug(navObj?.optString("chapterList")) }
            .takeIf { it.isNotBlank() }
        return KomikChapterPage(
            chapterTitle = root.optString("chapter_title").ifBlank { extNav?.optString("currentChapter").orEmpty() }.ifBlank { "Chapter" },
            mangaTitle = root.optString("manga_title").ifBlank { root.optString("comic_title") },
            images = finalImgs,
            proxyImages = proxies,
            prevSlug = prev,
            nextSlug = next,
            comicSlug = comicSlug
        )
    }
}

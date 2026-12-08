package com.jayra.app.data

import androidx.compose.runtime.Immutable
import okhttp3.ResponseBody
import org.json.JSONArray
import org.json.JSONObject
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Path

interface DonghubApiService {
    @GET("anime/donghub/home")
    suspend fun getHome(): Response<ResponseBody>

    @GET("anime/donghub/latest")
    suspend fun getLatest(): Response<ResponseBody>

    @GET("anime/donghub/popular")
    suspend fun getPopular(): Response<ResponseBody>

    @GET("anime/donghub/movie")
    suspend fun getMovie(): Response<ResponseBody>

    @GET("anime/donghub/schedule")
    suspend fun getSchedule(): Response<ResponseBody>

    @GET("anime/donghub/search/{query}")
    suspend fun search(@Path("query") query: String): Response<ResponseBody>

    @GET("anime/donghub/genre/{slug}")
    suspend fun getByGenre(@Path("slug") slug: String): Response<ResponseBody>

    @GET("anime/donghub/list")
    suspend fun getList(): Response<ResponseBody>

    @GET("anime/donghub/detail/{slug}")
    suspend fun getDetail(@Path("slug") slug: String): Response<ResponseBody>

    @GET("anime/donghub/episode/{slug}")
    suspend fun getEpisode(@Path("slug") slug: String): Response<ResponseBody>
}

object DonghubApiClient {
    const val BASE_URL = "https://www.sankavollerei.web.id/"

    val service: DonghubApiService by lazy {
        NetworkClient.createRetrofit(BASE_URL).create(DonghubApiService::class.java)
    }
}

@Immutable
data class DonghubItem(
    val title: String = "",
    val slug: String = "",
    val poster: String = "",
    val episode: String = "",
    val type: String = "",
    val status: String = "",
    val rating: String = ""
) {
    val cleanTitle: String
        get() = title.split("\t").firstOrNull()?.trim().orEmpty().ifBlank { "Donghub" }

    val resolvedSlug: String
        get() = slug.trim().trimEnd('/').substringAfterLast('/').trim()
}

@Immutable
data class DonghubEpisodeItem(
    val episode: String = "",
    val title: String = "",
    val slug: String = "",
    val date: String = ""
)

@Immutable
data class DonghubGenreItem(
    val name: String = "",
    val slug: String = ""
)

@Immutable
data class DonghubDetail(
    val slug: String = "",
    val title: String = "",
    val poster: String = "",
    val rating: String = "",
    val synopsis: String = "",
    val duration: String = "",
    val status: String = "",
    val genres: List<DonghubGenreItem> = emptyList(),
    val episodes: List<DonghubEpisodeItem> = emptyList(),
    val recommendations: List<DonghubItem> = emptyList()
)

@Immutable
data class DonghubStreamRaw(
    val server: String,
    val url: String
)

@Immutable
data class DonghubEpisodeData(
    val title: String = "",
    val releaseDate: String = "",
    val prevSlug: String? = null,
    val nextSlug: String? = null,
    val streams: List<DonghubStreamRaw> = emptyList()
)

object DonghubJsonParser {
    private fun cleanSlug(raw: String?): String {
        val t = raw?.trim().orEmpty()
        if (t.isBlank() || t == "null") return ""
        return t.trimEnd('/').substringAfterLast('/').substringBefore('?').trim()
    }

    private fun parseArray(arr: JSONArray?): List<DonghubItem> {
        if (arr == null) return emptyList()
        val out = ArrayList<DonghubItem>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val title = o.optString("title").trim()
            val slug = cleanSlug(o.optString("slug").ifBlank { o.optString("url") })
            if (title.isBlank() && slug.isBlank()) continue
            val poster = o.optString("poster").ifBlank { o.optString("image") }.ifBlank { o.optString("thumbnail") }.trim()
            out.add(
                DonghubItem(
                    title = title,
                    slug = slug,
                    poster = poster,
                    episode = o.optString("episode").ifBlank { o.optString("current_episode") }.takeIf { it != "null" }.orEmpty(),
                    type = o.optString("type").takeIf { it != "null" }.orEmpty(),
                    status = o.optString("status").takeIf { it != "null" }.orEmpty(),
                    rating = o.optString("rating").takeIf { it != "null" }.orEmpty()
                )
            )
        }
        return out.distinctBy { it.resolvedSlug.ifBlank { it.cleanTitle } }
    }

    fun parseHome(raw: String): Triple<List<DonghubItem>, List<DonghubItem>, List<DonghubItem>> {
        val d = JSONObject(raw).optJSONObject("data") ?: return Triple(emptyList(), emptyList(), emptyList())
        return Triple(
            parseArray(d.optJSONArray("slider")),
            parseArray(d.optJSONArray("popular")),
            parseArray(d.optJSONArray("latest"))
        )
    }

    fun parseList(raw: String): List<DonghubItem> {
        val root = JSONObject(raw)
        return parseArray(root.optJSONArray("data"))
    }

    fun parseSchedule(raw: String): Map<String, List<DonghubItem>> {
        val d = JSONObject(raw).optJSONObject("data") ?: return emptyMap()
        val map = LinkedHashMap<String, List<DonghubItem>>()
        val keys = d.keys()
        while (keys.hasNext()) {
            val day = keys.next()
            val arr = d.optJSONArray(day)
            val items = parseArray(arr)
            if (items.isNotEmpty()) map[day] = items
        }
        return map
    }

    fun parseDetail(raw: String, fallbackSlug: String): DonghubDetail? {
        val d = JSONObject(raw).optJSONObject("data") ?: return null
        val info = d.optJSONObject("info")
        val gArr = d.optJSONArray("genres") ?: JSONArray()
        val genres = (0 until gArr.length()).mapNotNull { i ->
            val g = gArr.optJSONObject(i) ?: return@mapNotNull null
            val name = g.optString("name").ifBlank { g.optString("title") }.trim()
            val slug = cleanSlug(g.optString("slug").ifBlank { name.lowercase().replace(" ", "-") })
            if (name.isBlank()) null else DonghubGenreItem(name, slug)
        }
        val epArr = d.optJSONArray("episodes") ?: JSONArray()
        val episodes = (0 until epArr.length()).mapNotNull { i ->
            val e = epArr.optJSONObject(i) ?: return@mapNotNull null
            val epSlug = cleanSlug(e.optString("slug").ifBlank { e.optString("url") })
            if (epSlug.isBlank()) null else DonghubEpisodeItem(
                episode = e.optString("episode").takeIf { it != "null" }.orEmpty(),
                title = e.optString("title").ifBlank { "Episode ${e.optString("episode")}" }.trim(),
                slug = epSlug,
                date = e.optString("date").takeIf { it != "null" }.orEmpty()
            )
        }
        return DonghubDetail(
            slug = fallbackSlug,
            title = d.optString("title").trim(),
            poster = d.optString("poster").ifBlank { d.optString("image") }.trim(),
            rating = d.optString("rating").takeIf { it != "null" }.orEmpty(),
            synopsis = d.optString("synopsis").takeIf { it != "null" }.orEmpty(),
            duration = info?.optString("duration")?.takeIf { it != "null" }.orEmpty(),
            status = info?.optString("status")?.takeIf { it != "null" }.orEmpty(),
            genres = genres,
            episodes = episodes,
            recommendations = parseArray(d.optJSONArray("recommendations"))
        )
    }

    fun parseEpisode(raw: String): DonghubEpisodeData? {
        val d = JSONObject(raw).optJSONObject("data") ?: return null
        val nav = d.optJSONObject("navigation")
        val sArr = d.optJSONArray("streams") ?: JSONArray()
        val streams = (0 until sArr.length()).mapNotNull { i ->
            val s = sArr.optJSONObject(i) ?: return@mapNotNull null
            val url = s.optString("url").trim()
            if (url.isBlank()) null else DonghubStreamRaw(
                server = s.optString("server").ifBlank { "Server ${i + 1}" }.trim(),
                url = url
            )
        }
        return DonghubEpisodeData(
            title = d.optString("title").trim(),
            releaseDate = d.optString("release_date").takeIf { it != "null" }.orEmpty(),
            prevSlug = cleanSlug(nav?.optString("prev_slug")).takeIf { it.isNotBlank() },
            nextSlug = cleanSlug(nav?.optString("next_slug")).takeIf { it.isNotBlank() },
            streams = streams
        )
    }
}

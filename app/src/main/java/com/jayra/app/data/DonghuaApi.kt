package com.jayra.app.data

import com.squareup.moshi.Json
import retrofit2.http.GET
import retrofit2.http.Path

data class DonghuaItem(
    @Json(name = "title") val title: String? = null,
    @Json(name = "slug") val slug: String? = null,
    @Json(name = "poster") val poster: String? = null,
    @Json(name = "status") val status: String? = null,
    @Json(name = "type") val type: String? = null,
    @Json(name = "current_episode") val currentEpisode: String? = null,
    @Json(name = "sub") val sub: String? = null,
    @Json(name = "href") val href: String? = null
) {
    val resolvedSlug: String
        get() = slug?.trim()?.takeIf { it.isNotBlank() }?.trimEnd('/')?.substringAfterLast('/')
            ?: href?.trim()?.trimEnd('/')?.substringAfterLast('/')?.trim().orEmpty()
    val displayTitle: String get() = title?.trim()?.ifBlank { "Donghua" } ?: "Donghua"
    val resolvedPoster: String
        get() {
            val raw = poster?.trim().orEmpty()
            return when {
                raw.startsWith("//") -> "https:$raw"
                raw.startsWith("/") -> "https://anichin.moe$raw"
                else -> raw
            }
        }
}

data class DonghuaPagination(
    @Json(name = "current_page") val currentPage: Int? = null,
    @Json(name = "total_pages") val totalPages: Int? = null,
    @Json(name = "has_next_page") val hasNextPage: Boolean? = null
)

data class DonghuaHomeResponse(
    @Json(name = "status") val status: String? = null,
    @Json(name = "latest_release") val latestRelease: List<DonghuaItem>? = null,
    @Json(name = "completed_donghua") val completedDonghua: List<DonghuaItem>? = null
)

data class DonghuaListResponse(
    @Json(name = "status") val status: String? = null,
    @Json(name = "ongoing_donghua") val ongoingDonghua: List<DonghuaItem>? = null,
    @Json(name = "completed_donghua") val completedDonghua: List<DonghuaItem>? = null,
    @Json(name = "latest_donghua") val latestDonghua: List<DonghuaItem>? = null,
    @Json(name = "donghua_list") val donghuaList: List<DonghuaItem>? = null,
    @Json(name = "data") val data: List<DonghuaItem>? = null,
    @Json(name = "az_list_letters") val azListLetters: List<String>? = null,
    @Json(name = "pagination") val pagination: DonghuaPagination? = null
) {
    fun resolveItems(): List<DonghuaItem> =
        ongoingDonghua ?: completedDonghua ?: latestDonghua ?: donghuaList ?: data ?: emptyList()
}

data class DonghuaScheduleDay(
    @Json(name = "day") val day: String? = null,
    @Json(name = "donghua_list") val donghuaList: List<DonghuaItem>? = null
)

data class DonghuaScheduleResponse(
    @Json(name = "status") val status: String? = null,
    @Json(name = "schedule") val schedule: List<DonghuaScheduleDay>? = null
)

data class DonghuaGenreItem(
    @Json(name = "name") val name: String? = null,
    @Json(name = "slug") val slug: String? = null
)

data class DonghuaGenresResponse(
    @Json(name = "data") val data: List<DonghuaGenreItem>? = null
)

data class DonghuaEpisodeRef(
    @Json(name = "episode") val episode: String? = null,
    @Json(name = "episode_number") val episodeNumber: String? = null,
    @Json(name = "sub") val sub: String? = null,
    @Json(name = "release_date") val releaseDate: String? = null,
    @Json(name = "slug") val slug: String? = null
)

data class DonghuaDetailResponse(
    @Json(name = "status") val status: String? = null,
    @Json(name = "title") val title: String? = null,
    @Json(name = "alter_title") val alterTitle: String? = null,
    @Json(name = "poster") val poster: String? = null,
    @Json(name = "cover") val cover: String? = null,
    @Json(name = "rating") val rating: String? = null,
    @Json(name = "followers") val followers: String? = null,
    @Json(name = "studio") val studio: String? = null,
    @Json(name = "network") val network: String? = null,
    @Json(name = "released") val released: String? = null,
    @Json(name = "duration") val duration: String? = null,
    @Json(name = "type") val type: String? = null,
    @Json(name = "episodes_count") val episodesCount: String? = null,
    @Json(name = "season") val season: String? = null,
    @Json(name = "country") val country: String? = null,
    @Json(name = "genres") val genres: List<DonghuaGenreItem>? = null,
    @Json(name = "synopsis") val synopsis: String? = null,
    @Json(name = "recommendations") val recommendations: List<DonghuaItem>? = null,
    @Json(name = "episodes_list") val episodesList: List<DonghuaEpisodeRef>? = null
)

data class DonghuaStreamSource(
    @Json(name = "name") val name: String? = null,
    @Json(name = "url") val url: String? = null
)

data class DonghuaStreamingBlock(
    @Json(name = "main_url") val mainUrl: DonghuaStreamSource? = null,
    @Json(name = "servers") val servers: List<DonghuaStreamSource>? = null
)

data class DonghuaNavRef(
    @Json(name = "slug") val slug: String? = null,
    @Json(name = "episode") val episode: String? = null
)

data class DonghuaNavigation(
    @Json(name = "previous_episode") val previousEpisode: DonghuaNavRef? = null,
    @Json(name = "next_episode") val nextEpisode: DonghuaNavRef? = null
)

data class DonghuaEpisodeResponse(
    @Json(name = "status") val status: String? = null,
    @Json(name = "episode") val episode: String? = null,
    @Json(name = "streaming") val streaming: DonghuaStreamingBlock? = null,
    @Json(name = "navigation") val navigation: DonghuaNavigation? = null,
    @Json(name = "episodes_list") val episodesList: List<DonghuaEpisodeRef>? = null
)

interface DonghuaApiService {
    @GET("anime/donghua/home/{page}")
    suspend fun getHome(@Path("page") page: Int = 1): DonghuaHomeResponse

    @GET("anime/donghua/ongoing/{page}")
    suspend fun getOngoing(@Path("page") page: Int = 1): DonghuaListResponse

    @GET("anime/donghua/completed/{page}")
    suspend fun getCompleted(@Path("page") page: Int = 1): DonghuaListResponse

    @GET("anime/donghua/latest/{page}")
    suspend fun getLatest(@Path("page") page: Int = 1): DonghuaListResponse

    @GET("anime/donghua/schedule")
    suspend fun getSchedule(): DonghuaScheduleResponse

    @GET("anime/donghua/az-list/{slug}/{page}")
    suspend fun getAzList(@Path("slug") slug: String, @Path("page") page: Int = 1): DonghuaListResponse

    @GET("anime/donghua/genres")
    suspend fun getGenres(): DonghuaGenresResponse

    @GET("anime/donghua/genres/{slug}/{page}")
    suspend fun getByGenre(@Path("slug") slug: String, @Path("page") page: Int = 1): DonghuaListResponse

    @GET("anime/donghua/seasons/{year}")
    suspend fun getBySeason(@Path("year") year: String): DonghuaListResponse

    @GET("anime/donghua/search/{keyword}/{page}")
    suspend fun search(@Path("keyword") keyword: String, @Path("page") page: Int = 1): DonghuaListResponse

    @GET("anime/donghua/detail/{slug}")
    suspend fun getDetail(@Path("slug") slug: String): DonghuaDetailResponse

    @GET("anime/donghua/episode/{slug}")
    suspend fun getEpisode(@Path("slug") slug: String): DonghuaEpisodeResponse
}

object DonghuaApiClient {
    val service: DonghuaApiService by lazy {
        NetworkClient.createRetrofit("https://www.sankavollerei.web.id/").create(DonghuaApiService::class.java)
    }
}

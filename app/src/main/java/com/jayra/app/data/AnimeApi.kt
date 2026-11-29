package com.jayra.app.data

import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

interface AnimeApi {

    @GET("anime/animekompi/home")
    suspend fun getHome(): Response<AnimeApiEnvelope<AnimeHomeData>>

    @GET("anime/animekompi/terbaru")
    suspend fun getTerbaru(@Query("page") page: Int = 1): Response<AnimeApiEnvelope<AnimeCatalogData>>

    @GET("anime/animekompi/batch")
    suspend fun getBatch(@Query("page") page: Int = 1): Response<AnimeApiEnvelope<AnimeCatalogData>>

    @GET("anime/animekompi/movie")
    suspend fun getMovie(@Query("page") page: Int = 1): Response<AnimeApiEnvelope<AnimeCatalogData>>

    @GET("anime/animekompi/live-action")
    suspend fun getLiveAction(@Query("page") page: Int = 1): Response<AnimeApiEnvelope<AnimeCatalogData>>

    @GET("anime/animekompi/donghua")
    suspend fun getDonghua(@Query("page") page: Int = 1): Response<AnimeApiEnvelope<AnimeCatalogData>>

    @GET("anime/animekompi/tokusatsu")
    suspend fun getTokusatsu(@Query("page") page: Int = 1): Response<AnimeApiEnvelope<AnimeCatalogData>>

    @GET("anime/animekompi/upcoming")
    suspend fun getUpcoming(@Query("page") page: Int = 1): Response<AnimeApiEnvelope<AnimeCatalogData>>

    @GET("anime/animekompi/schedule")
    suspend fun getSchedule(): Response<AnimeApiEnvelope<AnimeScheduleData>>

    @GET("anime/animekompi/list")
    suspend fun getList(@Query("page") page: Int = 1): Response<AnimeApiEnvelope<AnimeCatalogData>>

    @GET("anime/animekompi/az")
    suspend fun getAz(
        @Query("letter") letter: String? = null,
        @Query("page") page: Int = 1
    ): Response<AnimeApiEnvelope<AnimeCatalogData>>

    @GET("anime/animekompi/search")
    suspend fun search(
        @Query("q") q: String,
        @Query("page") page: Int = 1
    ): Response<AnimeApiEnvelope<AnimeCatalogData>>

    @GET("anime/animekompi/search/suggest")
    suspend fun searchSuggest(@Query("q") q: String): Response<AnimeApiEnvelope<AnimeCatalogData>>

    @GET("anime/animekompi/filter")
    suspend fun filter(
        @Query("genre") genre: String? = null,
        @Query("season") season: String? = null,
        @Query("studio") studio: String? = null,
        @Query("status") status: String? = null,
        @Query("type") type: String? = null,
        @Query("order") order: String? = null,
        @Query("page") page: Int = 1
    ): Response<AnimeApiEnvelope<AnimeCatalogData>>

    @GET("anime/animekompi/filterlist")
    suspend fun getFilterList(): Response<AnimeApiEnvelope<AnimeFilterListData>>

    @GET("anime/animekompi/genres")
    suspend fun getGenres(): Response<AnimeApiEnvelope<List<AnimeTaxonomyItem>>>

    @GET("anime/animekompi/seasons")
    suspend fun getSeasons(): Response<AnimeApiEnvelope<List<AnimeTaxonomyItem>>>

    @GET("anime/animekompi/studios")
    suspend fun getStudios(): Response<AnimeApiEnvelope<List<AnimeTaxonomyItem>>>

    @GET("anime/animekompi/status")
    suspend fun getStatus(): Response<AnimeApiEnvelope<List<AnimeTaxonomyItem>>>

    @GET("anime/animekompi/types")
    suspend fun getTypes(): Response<AnimeApiEnvelope<List<AnimeTaxonomyItem>>>

    @GET("anime/animekompi/orders")
    suspend fun getOrders(): Response<AnimeApiEnvelope<List<AnimeTaxonomyItem>>>

    @GET("anime/animekompi/genre/{slug}")
    suspend fun getByGenre(
        @Path("slug") slug: String,
        @Query("page") page: Int = 1
    ): Response<AnimeApiEnvelope<AnimeCatalogData>>

    @GET("anime/animekompi/genre-detail/{slug}")
    suspend fun getGenreDetail(@Path("slug") slug: String): Response<AnimeApiEnvelope<AnimeGenreDetailData>>

    @GET("anime/animekompi/season/{slug}")
    suspend fun getBySeason(
        @Path("slug") slug: String,
        @Query("page") page: Int = 1
    ): Response<AnimeApiEnvelope<AnimeCatalogData>>

    @GET("anime/animekompi/studio/{slug}")
    suspend fun getByStudio(
        @Path("slug") slug: String,
        @Query("page") page: Int = 1
    ): Response<AnimeApiEnvelope<AnimeCatalogData>>

    @GET("anime/animekompi/status/{slug}")
    suspend fun getByStatus(
        @Path("slug") slug: String,
        @Query("page") page: Int = 1
    ): Response<AnimeApiEnvelope<AnimeCatalogData>>

    @GET("anime/animekompi/type/{slug}")
    suspend fun getByType(
        @Path("slug") slug: String,
        @Query("page") page: Int = 1
    ): Response<AnimeApiEnvelope<AnimeCatalogData>>

    @GET("anime/animekompi/order/{slug}")
    suspend fun getByOrder(
        @Path("slug") slug: String,
        @Query("page") page: Int = 1
    ): Response<AnimeApiEnvelope<AnimeCatalogData>>

    @GET("anime/animekompi/detail/{slug}")
    suspend fun getDetail(@Path("slug") slug: String): Response<AnimeApiEnvelope<AnimeDetailData>>

    @GET("anime/animekompi/tooltip/{slug}")
    suspend fun getTooltip(@Path("slug") slug: String): Response<AnimeApiEnvelope<AnimeTooltipData>>

    @GET("anime/animekompi/episode/{slug}")
    suspend fun getEpisode(@Path("slug") slug: String): Response<AnimeApiEnvelope<AnimeEpisodeStreamData>>

    @GET("anime/animekompi/episode/{slug}/mirrors")
    suspend fun getEpisodeMirrors(@Path("slug") slug: String): Response<AnimeApiEnvelope<AnimeMirrorsWrapper>>

    @GET("anime/animekompi/episode/{slug}/danmaku")
    suspend fun getEpisodeDanmaku(@Path("slug") slug: String): Response<AnimeApiEnvelope<List<AnimeDanmakuItem>>>

    @GET("anime/animekompi/episode/{slug}/comments")
    suspend fun getEpisodeComments(@Path("slug") slug: String): Response<AnimeApiEnvelope<List<AnimeCommentItem>>>

    @GET("anime/animekompi/episode/{slug}/reactions")
    suspend fun getEpisodeReactions(@Path("slug") slug: String): Response<AnimeApiEnvelope<AnimeReactionsData>>

    @GET("anime/animekompi/settings")
    suspend fun getSettings(): Response<AnimeApiEnvelope<AnimeSettingsData>>

    companion object {
        const val BASE_URL = "https://www.sankavollerei.web.id/"

        fun create(): AnimeApi {
            return NetworkClient.createRetrofit(BASE_URL).create(AnimeApi::class.java)
        }
    }
}

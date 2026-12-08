package com.jayra.app.data

import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.QueryMap

interface KomikApi {

    // Home & Discovery
    @GET("comic/homepage")
    suspend fun getHomepage(): Response<ResponseBody>

    @GET("comic/terbaru")
    suspend fun getTerbaru(): Response<ResponseBody>

    @GET("comic/populer")
    suspend fun getPopuler(): Response<ResponseBody>

    @GET("comic/trending")
    suspend fun getTrending(): Response<ResponseBody>

    @GET("comic/recommendations")
    suspend fun getRecommendations(): Response<ResponseBody>

    @GET("comic/random")
    suspend fun getRandom(): Response<ResponseBody>

    @GET("comic/pustaka/{page}")
    suspend fun getPustaka(@Path("page") page: Int = 1): Response<ResponseBody>

    @GET("comic/berwarna/{page}")
    suspend fun getBerwarna(@Path("page") page: Int = 1): Response<ResponseBody>

    // Crawling & Pagination
    @GET("comic/unlimited")
    suspend fun getUnlimited(@Query("page") page: Int? = null): Response<ResponseBody>

    @GET("comic/realtime")
    suspend fun getRealtime(): Response<ResponseBody>

    @GET("comic/scroll")
    suspend fun getScroll(@Query("page") page: Int? = null): Response<ResponseBody>

    @GET("comic/infinite")
    suspend fun getInfinite(@Query("page") page: Int? = null): Response<ResponseBody>

    // Search, Genre & Filter
    @GET("comic/search")
    suspend fun search(@Query("q") query: String): Response<ResponseBody>

    @GET("comic/advanced-search")
    suspend fun advancedSearch(@QueryMap params: Map<String, String>): Response<ResponseBody>

    @GET("comic/browse")
    suspend fun browse(@QueryMap params: Map<String, String> = emptyMap()): Response<ResponseBody>

    @GET("comic/genres")
    suspend fun getGenres(): Response<ResponseBody>

    @GET("comic/genre/{genre}")
    suspend fun getByGenre(
        @Path("genre") genre: String,
        @Query("page") page: Int? = null
    ): Response<ResponseBody>

    @GET("comic/type/{type}")
    suspend fun getByType(
        @Path("type") type: String,
        @Query("page") page: Int? = null
    ): Response<ResponseBody>

    // Detail, Read & User
    @GET("comic/comic/{slug}")
    suspend fun getComicDetail(@Path("slug") slug: String): Response<ResponseBody>

    @GET("comic/chapter/{slug}")
    suspend fun getChapter(@Path("slug") slug: String): Response<ResponseBody>

    @GET("comic/chapter/{slug}/navigation")
    suspend fun getChapterNavigation(@Path("slug") slug: String): Response<ResponseBody>

    @GET("comic/favorites")
    suspend fun getFavorites(): Response<ResponseBody>

    // System, Docs & Statistics
    @GET("comic/docs")
    suspend fun getDocs(): Response<ResponseBody>

    @GET("comic/health")
    suspend fun getHealth(): Response<ResponseBody>

    @GET("comic/stats")
    suspend fun getStats(): Response<ResponseBody>

    @GET("comic/fullstats")
    suspend fun getFullStats(): Response<ResponseBody>

    @GET("comic/analytics")
    suspend fun getAnalytics(): Response<ResponseBody>

    @GET("comic/comparison")
    suspend fun getComparison(): Response<ResponseBody>

    companion object {
        const val BASE_URL = "https://www.sankavollerei.web.id/"

        fun create(): KomikApi {
            return NetworkClient.createRetrofit(BASE_URL).create(KomikApi::class.java)
        }
    }
}

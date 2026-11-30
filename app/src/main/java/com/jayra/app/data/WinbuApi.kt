package com.jayra.app.data

import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

interface WinbuApiService {

    @GET("anime/winbu/home")
    suspend fun getHome(): WinbuHomeEnvelope

    @GET("anime/winbu/search")
    suspend fun search(
        @Query("q") query: String,
        @Query("page") page: Int? = null
    ): WinbuListEnvelope

    @GET("anime/winbu/catalog")
    suspend fun getCatalog(
        @Query("page") page: Int? = null
    ): WinbuListEnvelope

    @GET("anime/winbu/schedule")
    suspend fun getSchedule(
        @Query("day") day: String? = null
    ): WinbuListEnvelope

    @GET("anime/winbu/animedonghua")
    suspend fun getAnimeDonghua(
        @Query("page") page: Int? = null
    ): WinbuListEnvelope

    @GET("anime/winbu/film")
    suspend fun getFilm(
        @Query("page") page: Int? = null
    ): WinbuListEnvelope

    @GET("anime/winbu/series")
    suspend fun getSeries(
        @Query("page") page: Int? = null
    ): WinbuListEnvelope

    @GET("anime/winbu/tvshow")
    suspend fun getTvShow(
        @Query("page") page: Int? = null
    ): WinbuListEnvelope

    @GET("anime/winbu/others")
    suspend fun getOthers(
        @Query("page") page: Int? = null
    ): WinbuListEnvelope

    @GET("anime/winbu/update")
    suspend fun getUpdate(
        @Query("page") page: Int? = null
    ): WinbuListEnvelope

    @GET("anime/winbu/latest")
    suspend fun getLatest(
        @Query("page") page: Int? = null
    ): WinbuListEnvelope

    @GET("anime/winbu/ongoing")
    suspend fun getOngoing(
        @Query("page") page: Int? = null
    ): WinbuListEnvelope

    @GET("anime/winbu/completed")
    suspend fun getCompleted(
        @Query("page") page: Int? = null
    ): WinbuListEnvelope

    @GET("anime/winbu/populer")
    suspend fun getPopuler(
        @Query("page") page: Int? = null
    ): WinbuListEnvelope

    @GET("anime/winbu/all-anime")
    suspend fun getAllAnime(
        @Query("page") page: Int? = null
    ): WinbuListEnvelope

    @GET("anime/winbu/all-anime-reverse")
    suspend fun getAllAnimeReverse(
        @Query("page") page: Int? = null
    ): WinbuListEnvelope

    @GET("anime/winbu/list")
    suspend fun getList(
        @Query("page") page: Int? = null
    ): WinbuListEnvelope

    @GET("anime/winbu/genres")
    suspend fun getGenres(): WinbuGenresEnvelope

    @GET("anime/winbu/genre/{slug}")
    suspend fun getByGenre(
        @Path("slug") slug: String,
        @Query("page") page: Int? = null
    ): WinbuListEnvelope

    @GET("anime/winbu/anime/{id}")
    suspend fun getAnimeDetail(
        @Path("id") id: String
    ): WinbuDetailEnvelope

    @GET("anime/winbu/series/{id}")
    suspend fun getSeriesDetail(
        @Path("id") id: String
    ): WinbuDetailEnvelope

    @GET("anime/winbu/film/{id}")
    suspend fun getFilmDetail(
        @Path("id") id: String
    ): WinbuDetailEnvelope

    @GET("anime/winbu/episode/{id}")
    suspend fun getEpisodeDetail(
        @Path("id") id: String
    ): WinbuEpisodeEnvelope

    @GET("anime/winbu/server")
    suspend fun getServerEmbed(
        @Query("post") post: String,
        @Query("nume") nume: String,
        @Query("type") type: String = "schtml"
    ): WinbuServerResponse
}

object WinbuApiClient {
    private const val BASE_URL = "https://www.sankavollerei.web.id/"

    val service: WinbuApiService by lazy {
        NetworkClient.createRetrofit(BASE_URL).create(WinbuApiService::class.java)
    }
}

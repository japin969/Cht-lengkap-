package com.jayra.app.data

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.OkHttpClient
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

interface SiputzxApi {

    @GET("api/s/applemusic")
    suspend fun searchAppleMusic(
        @Query("query") query: String,
        @Query("region") region: String = "id"
    ): Response<AppleMusicResponse>

    @GET("api/s/pinterest")
    suspend fun searchPinterest(
        @Query("query") query: String
    ): Response<PinterestResponse>

    @GET("api/ai/gptoss120b")
    suspend fun askGptOss(
        @Query("prompt") prompt: String,
        @Query("system") system: String = "You are a helpful assistant.",
        @Query("temperature") temperature: Float = 0.7f
    ): Response<AIResponse>

    @GET("api/ai/deepseekr1")
    suspend fun askDeepseekR1(
        @Query("prompt") prompt: String,
        @Query("system") system: String = "You are a helpful assistant.",
        @Query("temperature") temperature: Float = 0.7f
    ): Response<AIResponse>

    // ── Apple Music Search ──────────────────────────────────────────
    // Expand results: panggil method ini beberapa kali dengan region
    // berbeda (id, us, my, sg) secara paralel dari ViewModel.
    @GET("api/s/applemusic")
    suspend fun searchAppleMusic(
        @Query("query") query: String,
        @Query("region") region: String
    ): Response<AppleMusicResponse>

    companion object {
        private const val AI_BASE_URL = "https://api.siputzx.my.id/"
        private const val BROWSER_UA =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

        fun create(): SiputzxApi {
            val okHttpClient = OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(45, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .addInterceptor { chain ->
                    val req = chain.request().newBuilder()
                        .header("User-Agent", BROWSER_UA)
                        .header("Accept", "application/json")
                        .build()
                    chain.proceed(req)
                }
                .build()

            val moshi = Moshi.Builder()
                .addLast(KotlinJsonAdapterFactory())
                .build()

            return Retrofit.Builder()
                .baseUrl(AI_BASE_URL)
                .client(okHttpClient)
                .addConverterFactory(MoshiConverterFactory.create(moshi))
                .build()
                .create(SiputzxApi::class.java)
        }
    }
}

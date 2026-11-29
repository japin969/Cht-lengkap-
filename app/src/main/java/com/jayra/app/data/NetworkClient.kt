package com.jayra.app.data

import android.content.Context
import android.graphics.Bitmap
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.net.InetAddress
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

object NetworkClient {
    const val BROWSER_UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    private data class DnsCacheEntry(
        val addresses: List<InetAddress>,
        val expiresAtMillis: Long
    )

    private val dnsCache = ConcurrentHashMap<String, DnsCacheEntry>()

    private val dohBootstrapClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .build()
    }

    private fun shouldUseDoh(hostname: String): Boolean {
        val h = hostname.lowercase()
        return h.endsWith("animekompi.sbs") ||
            h.endsWith("sankavollerei.web.id") ||
            h.endsWith("pixeldrain.com") ||
            h.endsWith("mp4upload.com") ||
            h.contains("vidhide") ||
            h.contains("abyssplayer") ||
            h.contains("filelions") ||
            h.contains("streamwish") || h.contains("mecdn") || h.contains("ok.ru") || h.contains("okcdn.ru") || h.contains("dailymotion")
    }

    private fun fallbackCloudflareAddresses(hostname: String): List<InetAddress> {
        val h = hostname.lowercase()
        return if (h.endsWith("animekompi.sbs")) {
            listOf("104.21.94.207", "172.67.140.12").mapNotNull { ip ->
                runCatching {
                    InetAddress.getByAddress(hostname, InetAddress.getByName(ip).address)
                }.getOrNull()
            }
        } else {
            emptyList()
        }
    }

    private fun resolveViaDoh(hostname: String): List<InetAddress> {
        val now = System.currentTimeMillis()
        dnsCache[hostname]?.let { cached ->
            if (cached.expiresAtMillis > now && cached.addresses.isNotEmpty()) {
                return cached.addresses
            }
        }

        val encoded = URLEncoder.encode(hostname, "UTF-8")
        val dohEndpoints = listOf(
            "https://1.0.0.1/dns-query?name=$encoded&type=A",
            "https://1.1.1.1/dns-query?name=$encoded&type=A",
            "https://8.8.8.8/resolve?name=$encoded&type=A",
            "https://9.9.9.9:5053/dns-query?name=$encoded&type=A"
        )

        for (endpoint in dohEndpoints) {
            val resolved = runCatching {
                val req = Request.Builder()
                    .url(endpoint)
                    .header("Accept", "application/dns-json")
                    .header("User-Agent", BROWSER_UA)
                    .build()
                dohBootstrapClient.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) return@use emptyList()
                    val body = res.body?.string().orEmpty()
                    val json = JSONObject(body)
                    val answers = json.optJSONArray("Answer") ?: return@use emptyList()
                    val list = mutableListOf<InetAddress>()
                    for (i in 0 until answers.length()) {
                        val ans = answers.optJSONObject(i) ?: continue
                        if (ans.optInt("type") == 1) {
                            val ip = ans.optString("data").trim()
                            if (ip.isNotBlank()) {
                                list.add(InetAddress.getByAddress(hostname, InetAddress.getByName(ip).address))
                            }
                        }
                    }
                    list
                }
            }.getOrDefault(emptyList())

            if (resolved.isNotEmpty()) {
                dnsCache[hostname] = DnsCacheEntry(
                    addresses = resolved,
                    expiresAtMillis = now + TimeUnit.MINUTES.toMillis(20)
                )
                return resolved
            }
        }

        val cfFallback = fallbackCloudflareAddresses(hostname)
        if (cfFallback.isNotEmpty()) {
            dnsCache[hostname] = DnsCacheEntry(
                addresses = cfFallback,
                expiresAtMillis = now + TimeUnit.MINUTES.toMillis(10)
            )
            return cfFallback
        }

        return emptyList()
    }

    private val smartDns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            if (shouldUseDoh(hostname)) {
                val dohAddresses = resolveViaDoh(hostname)
                if (dohAddresses.isNotEmpty()) {
                    return dohAddresses
                }
            }
            return Dns.SYSTEM.lookup(hostname)
        }
    }

    val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(smartDns)
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(35, TimeUnit.SECONDS)
            .writeTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .addInterceptor { chain ->
                val original = chain.request()
                val host = original.url.host.lowercase()
                val reqBuilder = original.newBuilder()
                    .header("User-Agent", BROWSER_UA)
                if (original.header("Accept") == null) {
                    reqBuilder.header("Accept", "*/*")
                }
                if (host.endsWith("animekompi.sbs") && original.header("Referer") == null) {
                    reqBuilder.header("Referer", "https://v10.animekompi.sbs/")
                } else if (host.endsWith("pixeldrain.com") && original.header("Referer") == null) {
                    reqBuilder.header("Referer", "https://pixeldrain.com/")
                }
                chain.proceed(reqBuilder.build())
            }
            .build()
    }


    @Volatile
    private var sharedImageLoader: ImageLoader? = null

    fun imageLoader(context: Context): ImageLoader {
        sharedImageLoader?.let { return it }
        return synchronized(this) {
            sharedImageLoader ?: ImageLoader.Builder(context.applicationContext)
                .okHttpClient(okHttpClient)
                .bitmapConfig(Bitmap.Config.RGB_565)
                .allowRgb565(true)
                .crossfade(180)
                .memoryCache {
                    MemoryCache.Builder(context.applicationContext)
                        .maxSizePercent(0.20)
                        .build()
                }
                .diskCache {
                    DiskCache.Builder()
                        .directory(context.applicationContext.cacheDir.resolve("anime_image_cache"))
                        .maxSizeBytes(48L * 1024L * 1024L)
                        .build()
                }
                .build()
                .also { sharedImageLoader = it }
        }
    }

    val moshi: Moshi by lazy {
        Moshi.Builder()
            .add(AnimeUniversalJsonFactory())
            .addLast(KotlinJsonAdapterFactory())
            .build()
    }

    fun createRetrofit(baseUrl: String): Retrofit {
        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
    }
}

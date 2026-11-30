package com.jayra.app.data

import android.content.Context
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Protocol
import java.net.Inet4Address
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.io.IOException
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
    private val dohLocks = HashMap<String, Any>()
    private val redirectHostCache = ConcurrentHashMap<String, String>()

    private val dohBootstrapClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(4000, TimeUnit.MILLISECONDS)
            .readTimeout(4000, TimeUnit.MILLISECONDS)
            .connectionPool(ConnectionPool(4, 2, TimeUnit.MINUTES))
            .build()
    }

    private fun shouldUseDohFirst(hostname: String): Boolean {
        val h = hostname.lowercase()
        return h.endsWith("animekompi.sbs") ||
            h.endsWith("pixeldrain.com") ||
            h.endsWith("mp4upload.com") ||
            h.endsWith("anichin-player.web.id") ||
            h.contains("vidhide") ||
            h.contains("abyssplayer") ||
            h.contains("filelions") ||
            h.contains("streamwish") ||
            h.contains("mecdn") ||
            h.contains("ok.ru") ||
            h.contains("okcdn.ru") ||
            h.contains("vkuser.net") ||
            h.contains("vk.com") ||
            h.contains("rumble.com") ||
            h.contains("rmbl.ws") ||
            h.contains("dailymotion") ||
            h.contains("dmcdn.net") ||
            h.contains("krakenfiles") ||
            h.contains("fileditch") ||
            h.contains("desustream") ||
            h.contains("yourupload")
    }

    private fun fallbackCloudflareAddresses(hostname: String): List<InetAddress> {
        val h = hostname.lowercase()
        val ips = when {
            h.endsWith("animekompi.sbs") -> listOf("104.21.94.207", "172.67.140.12")
            h.endsWith("sankavollerei.web.id") -> listOf("104.21.83.19", "172.67.166.251")
            h.endsWith("rumble.com") -> listOf("162.159.142.19", "172.66.2.15")
            else -> emptyList()
        }
        return ips.mapNotNull { ip ->
            runCatching {
                InetAddress.getByAddress(hostname, InetAddress.getByName(ip).address)
            }.getOrNull()
        }
    }

    private fun getHostLock(hostname: String): Any {
        synchronized(dohLocks) {
            return dohLocks.getOrPut(hostname) { Any() }
        }
    }

    private fun resolveViaDoh(hostname: String): List<InetAddress> {
        val key = hostname.lowercase()
        val now = System.currentTimeMillis()
        dnsCache[key]?.let { cached ->
            if (cached.expiresAtMillis > now && cached.addresses.isNotEmpty()) {
                return cached.addresses
            }
        }

        synchronized(getHostLock(key)) {
            val recheckNow = System.currentTimeMillis()
            dnsCache[key]?.let { cached ->
                if (cached.expiresAtMillis > recheckNow && cached.addresses.isNotEmpty()) {
                    return cached.addresses
                }
            }

            val encoded = URLEncoder.encode(key, "UTF-8")
            val dohEndpoints = listOf(
                "https://1.0.0.1/dns-query?name=$encoded&type=A",
                "https://1.1.1.1/dns-query?name=$encoded&type=A",
                "https://8.8.8.8/resolve?name=$encoded&type=A",
                "https://cloudflare-dns.com/dns-query?name=$encoded&type=A"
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
                    dnsCache[key] = DnsCacheEntry(
                        addresses = resolved,
                        expiresAtMillis = System.currentTimeMillis() + TimeUnit.MINUTES.toMillis(20)
                    )
                    return resolved
                }
            }

            val cfFallback = fallbackCloudflareAddresses(key)
            if (cfFallback.isNotEmpty()) {
                dnsCache[key] = DnsCacheEntry(
                    addresses = cfFallback,
                    expiresAtMillis = System.currentTimeMillis() + TimeUnit.MINUTES.toMillis(10)
                )
                return cfFallback
            }

            return emptyList()
        }
    }

    private val smartDns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            if (shouldUseDohFirst(hostname)) {
                val dohAddresses = resolveViaDoh(hostname)
                if (dohAddresses.isNotEmpty()) {
                    return dohAddresses
                }
                val cfFallback = fallbackCloudflareAddresses(hostname)
                if (cfFallback.isNotEmpty()) {
                    return cfFallback
                }
            }
            return try {
                val sys = Dns.SYSTEM.lookup(hostname)
                val ipv4First = sys.sortedBy { if (it is Inet4Address) 0 else 1 }
                ipv4First.ifEmpty { resolveViaDoh(hostname) }
            } catch (e: Exception) {
                val dohAddresses = resolveViaDoh(hostname)
                if (dohAddresses.isNotEmpty()) {
                    dohAddresses
                } else {
                    fallbackCloudflareAddresses(hostname).ifEmpty { throw e }
                }
            }
        }
    }

    private fun isRetryableStatus(code: Int): Boolean {
        return code == 429 || code == 502 || code == 503 || code == 504 || code in 520..530
    }

    private fun buildClient(
        maxRequestsPerHost: Int,
        connectTimeoutSec: Long,
        readTimeoutSec: Long,
        defaultAccept: String,
        enableImageProxyFallback: Boolean = false
    ): OkHttpClient {
        val dispatcher = Dispatcher().apply {
            maxRequests = 48
            this.maxRequestsPerHost = maxRequestsPerHost
        }
        return OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectionPool(ConnectionPool(8, 5, TimeUnit.MINUTES))
            .dns(smartDns)
            .connectTimeout(connectTimeoutSec, TimeUnit.SECONDS)
            .readTimeout(readTimeoutSec, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .addInterceptor { chain ->
                val original = chain.request()
                val origUrlStr = original.url.toString()
                val origHost = original.url.host.lowercase()
                val mappedHost = redirectHostCache[origHost] ?: origHost
                val targetUrl = if (mappedHost != origHost) {
                    original.url.newBuilder().host(mappedHost).build()
                } else {
                    original.url
                }

                val reqBuilder = original.newBuilder()
                    .url(targetUrl)
                    .header("User-Agent", BROWSER_UA)
                if (original.header("Accept") == null) {
                    reqBuilder.header("Accept", defaultAccept)
                }
                if (mappedHost.endsWith("animekompi.sbs") && original.header("Referer") == null) {
                    reqBuilder.header("Referer", "https://$mappedHost/")
                } else if (mappedHost.endsWith("pixeldrain.com") && original.header("Referer") == null) {
                    reqBuilder.header("Referer", "https://pixeldrain.com/")
                }

                val request = reqBuilder.build()
                val canRetry = request.method.equals("GET", ignoreCase = true)
                val maxAttempts = if (canRetry) 2 else 1
                var lastException: IOException? = null
                var response: Response? = null

                for (attempt in 1..maxAttempts) {
                    if (chain.call().isCanceled()) break
                    try {
                        response?.close()
                        val res = chain.proceed(request)
                        if (!isRetryableStatus(res.code) || attempt == maxAttempts) {
                            response = res
                            break
                        }
                        res.close()
                    } catch (e: IOException) {
                        lastException = e
                        if (attempt == maxAttempts && !enableImageProxyFallback) throw e
                    }
                    runCatching { Thread.sleep(300L * attempt) }
                }

                if (enableImageProxyFallback &&
                    (response == null || !response.isSuccessful) &&
                    !origHost.contains("wsrv.nl") &&
                    origUrlStr.startsWith("http")
                ) {
                    response?.close()
                    val encodedUrl = URLEncoder.encode(origUrlStr, "UTF-8")
                    val proxyUrl = "https://wsrv.nl/?url=$encodedUrl&w=480&output=jpg"
                    val proxyReq = Request.Builder()
                        .url(proxyUrl)
                        .header("User-Agent", BROWSER_UA)
                        .header("Accept", "image/jpeg,image/webp,*/*")
                        .build()
                    return@addInterceptor chain.proceed(proxyReq)
                }

                val finalResponse = response ?: throw (lastException ?: IOException("Request failed"))
                val finalHost = finalResponse.request.url.host.lowercase()
                if (origHost.endsWith("animekompi.sbs") &&
                    finalHost.endsWith("animekompi.sbs") &&
                    finalHost != origHost
                ) {
                    redirectHostCache[origHost] = finalHost
                }
                finalResponse
            }
            .build()
    }

    val okHttpClient: OkHttpClient by lazy {
        buildClient(
            maxRequestsPerHost = 4,
            connectTimeoutSec = 18,
            readTimeoutSec = 30,
            defaultAccept = "*/*"
        )
    }

    val videoOkHttpClient: OkHttpClient by lazy {
        val dispatcher = Dispatcher().apply {
            maxRequests = 32
            maxRequestsPerHost = 12
        }
        OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectionPool(ConnectionPool(8, 5, TimeUnit.MINUTES))
            .protocols(listOf(Protocol.HTTP_1_1))
            .dns(smartDns)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .addInterceptor { chain ->
                val original = chain.request()
                val host = original.url.host.lowercase()
                val reqBuilder = original.newBuilder()
                if (original.header("User-Agent") == null) {
                    reqBuilder.header("User-Agent", BROWSER_UA)
                }
                if (original.header("Referer") == null) {
                    when {
                        host.endsWith("pixeldrain.com") -> reqBuilder.header("Referer", "https://pixeldrain.com/")
                        host.contains("okcdn.ru") || host.contains("vkuser.net") || host.contains("ok.ru") ->
                            reqBuilder.header("Referer", "https://ok.ru/")
                        host.contains("rmbl.ws") || host.contains("rumble.com") ->
                            reqBuilder.header("Referer", "https://rumble.com/")
                        host.contains("mecdn") -> reqBuilder.header("Referer", "https://vip69.mecdn.website/")
                        host.endsWith("animekompi.sbs") -> reqBuilder.header("Referer", "https://$host/")
                    }
                }
                chain.proceed(reqBuilder.build())
            }
            .build()
    }

    private val imageOkHttpClient: OkHttpClient by lazy {
        buildClient(
            maxRequestsPerHost = 12,
            connectTimeoutSec = 10,
            readTimeoutSec = 15,
            defaultAccept = "image/webp,image/jpeg,image/png,*/*;q=0.8",
            enableImageProxyFallback = true
        )
    }

    @Volatile
    private var sharedImageLoader: ImageLoader? = null

    fun imageLoader(context: Context): ImageLoader {
        sharedImageLoader?.let { return it }
        return synchronized(this) {
            sharedImageLoader ?: ImageLoader.Builder(context.applicationContext)
                .okHttpClient(imageOkHttpClient)
                .crossfade(160)
                .memoryCache {
                    MemoryCache.Builder(context.applicationContext)
                        .maxSizePercent(0.18)
                        .build()
                }
                .diskCache {
                    DiskCache.Builder()
                        .directory(context.applicationContext.cacheDir.resolve("anime_image_cache_v2"))
                        .maxSizeBytes(64L * 1024L * 1024L)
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

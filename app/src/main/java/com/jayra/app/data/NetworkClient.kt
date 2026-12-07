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
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.io.IOException
import java.net.InetAddress
import java.net.URLEncoder
import java.security.KeyStore
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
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
    private data class CachedHttpResponse(val code: Int, val mediaType: String?, val body: ByteArray, val expiresAt: Long)
    private val sankaGetCache = object : LinkedHashMap<String, CachedHttpResponse>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedHttpResponse>?) = size > 40
    }
    private val sankaTimestamps = ArrayDeque<Long>()

    private fun acquireSankaRateSlot() {
        while (true) {
            val waitMs: Long
            synchronized(sankaTimestamps) {
                val now = System.currentTimeMillis()
                while (sankaTimestamps.isNotEmpty() && now - sankaTimestamps.first() >= 60_000L) {
                    sankaTimestamps.removeFirst()
                }
                if (sankaTimestamps.size < 38) {
                    sankaTimestamps.addLast(now)
                    return
                }
                waitMs = (60_000L - (now - sankaTimestamps.first()) + 60L).coerceIn(100L, 5_000L)
            }
            runCatching { Thread.sleep(waitMs) }
        }
    }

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
            h.contains("filedon") ||
            h.contains("wibufile") ||
            h.contains("guccihide") ||
            h.contains("lvturbo") ||
            h.contains("short.ink") ||
            h.contains("abysscdn") ||
            h.contains("strp2p") ||
            h.contains("short.icu") ||
            h.endsWith("r2.cloudflarestorage.com") ||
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
            h.contains("yourupload") ||
            h.contains("anichin") ||
            h.contains("donghub") ||
            h.contains("1a-1791.com") ||
            h.contains("filemoon") ||
            h.contains("lulustream") ||
            h.contains("earnvids") ||
            h.contains("googlevideo.com") ||
            h.contains("googleusercontent.com") ||
            h.contains("blogger.com") ||
            h.contains("winbu.org")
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
                val sys = Dns.SYSTEM.lookup(hostname).filter {
                    !it.isLoopbackAddress && !it.isAnyLocalAddress && !it.isSiteLocalAddress
                }
                val ipv4First = sys.filterIsInstance<Inet4Address>().ifEmpty { sys }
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

    private val dohFirstDns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            val doh = resolveViaDoh(hostname)
            if (doh.isNotEmpty()) return doh
            val sys = runCatching {
                Dns.SYSTEM.lookup(hostname).filter {
                    !it.isLoopbackAddress && !it.isAnyLocalAddress && !it.isSiteLocalAddress
                }
            }.getOrDefault(emptyList())
            val ipv4First = sys.filterIsInstance<Inet4Address>().ifEmpty { sys }
            return ipv4First.ifEmpty {
                fallbackCloudflareAddresses(hostname).ifEmpty { Dns.SYSTEM.lookup(hostname) }
            }
        }
    }

    private fun createVideoTrustManager(): X509TrustManager {
        val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        factory.init(null as KeyStore?)
        val systemTm = factory.trustManagers.filterIsInstance<X509TrustManager>().first()
        return object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                systemTm.checkClientTrusted(chain, authType)
            }
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                if (chain.isNullOrEmpty()) throw CertificateException("Empty certificate chain")
                try {
                    systemTm.checkServerTrusted(chain, authType)
                } catch (e: CertificateException) {
                    // Fallback for older Android devices missing newer CDN root CAs (e.g. ISRG Root X1)
                    chain[0].checkValidity()
                }
            }
            override fun getAcceptedIssuers(): Array<X509Certificate> = systemTm.acceptedIssuers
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
                val isSanka = !enableImageProxyFallback && mappedHost.endsWith("sankavollerei.web.id")
                val cacheKey = if (isSanka && request.method.equals("GET", ignoreCase = true)) request.url.toString() else null
                if (cacheKey != null) {
                    val hit = synchronized(sankaGetCache) {
                        sankaGetCache[cacheKey]?.takeIf { it.expiresAt > System.currentTimeMillis() }
                    }
                    if (hit != null) {
                        return@addInterceptor Response.Builder()
                            .request(request)
                            .protocol(Protocol.HTTP_1_1)
                            .code(hit.code)
                            .message("OK (Cached)")
                            .body(hit.body.toResponseBody(hit.mediaType?.toMediaTypeOrNull()))
                            .build()
                    }
                }

                val canRetry = request.method.equals("GET", ignoreCase = true)
                val maxAttempts = if (canRetry) (if (isSanka) 3 else 2) else 1
                var lastException: IOException? = null
                var response: Response? = null

                for (attempt in 1..maxAttempts) {
                    if (chain.call().isCanceled()) break
                    var retryDelayMs = 350L * attempt
                    try {
                        if (isSanka) acquireSankaRateSlot()
                        response?.close()
                        val res = chain.proceed(request)
                        if (!isRetryableStatus(res.code) || attempt == maxAttempts) {
                            response = res
                            break
                        }
                        if (res.code == 429) {
                            val ra = res.header("Retry-After")?.toLongOrNull()
                            retryDelayMs = if (ra != null) (ra * 1000L).coerceIn(1_000L, 8_000L) else 2_200L * attempt
                        }
                        res.close()
                    } catch (e: IOException) {
                        lastException = e
                        if (attempt == maxAttempts && !enableImageProxyFallback) throw e
                    }
                    runCatching { Thread.sleep(retryDelayMs) }
                }

                if (cacheKey != null && response != null && response.isSuccessful) {
                    val rawBytes = runCatching { response.body?.bytes() }.getOrNull()
                    if (rawBytes != null) {
                        val mt = response.body?.contentType()?.toString()
                        val ttl = if (cacheKey.contains("/server") || cacheKey.contains("/episode/")) 90_000L else 180_000L
                        synchronized(sankaGetCache) {
                            sankaGetCache[cacheKey] = CachedHttpResponse(response.code, mt, rawBytes, System.currentTimeMillis() + ttl)
                        }
                        response = response.newBuilder().body(rawBytes.toResponseBody(mt?.toMediaTypeOrNull())).build()
                    }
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


    fun createVideoExtractorClient(cookieJar: okhttp3.CookieJar): OkHttpClient {
        return okHttpClient.newBuilder()
            .cookieJar(cookieJar)
            .dns(dohFirstDns)
            .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
            .followRedirects(true)
            .followSslRedirects(true)
            .apply {
                runCatching {
                    val tm = createVideoTrustManager()
                    val ssl = SSLContext.getInstance("TLS").apply {
                        init(null, arrayOf(tm), SecureRandom())
                    }
                    sslSocketFactory(ssl.socketFactory, tm)
                }
            }
            .build()
    }

    val videoOkHttpClient: OkHttpClient by lazy {
        val dispatcher = Dispatcher().apply {
            maxRequests = 32
            maxRequestsPerHost = 12
        }
        OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectionPool(ConnectionPool(8, 5, TimeUnit.MINUTES))
            .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
            .dns(dohFirstDns)
            .apply {
                runCatching {
                    val tm = createVideoTrustManager()
                    val ssl = SSLContext.getInstance("TLS").apply {
                        init(null, arrayOf(tm), SecureRandom())
                    }
                    sslSocketFactory(ssl.socketFactory, tm)
                }
            }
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

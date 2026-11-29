package com.jayra.app.data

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
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    private fun shouldUseDoh(hostname: String): Boolean {
        val h = hostname.lowercase()
        return h.endsWith("animekompi.sbs") ||
            h.endsWith("sankavollerei.web.id") ||
            h.contains("vidhide") ||
            h.contains("abyssplayer") ||
            h.contains("filelions") ||
            h.contains("streamwish")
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
            "https://1.1.1.1/dns-query?name=$encoded&type=A",
            "https://dns.google/resolve?name=$encoded&type=A"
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
                    expiresAtMillis = now + TimeUnit.MINUTES.toMillis(15)
                )
                return resolved
            }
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
                }
                chain.proceed(reqBuilder.build())
            }
            .build()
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

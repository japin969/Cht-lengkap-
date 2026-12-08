package com.jayra.app.data

import android.net.Uri
import android.util.Base64
import androidx.media3.common.C
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSpec
import okhttp3.CookieJar
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

object MegaStreamProxy {
    data class MegaMeta(
        val downloadUrl: String,
        val size: Long,
        val fetchedAtMs: Long
    )

    private val client by lazy { NetworkClient.createVideoExtractorClient(CookieJar.NO_COOKIES) }
    private val metaCache = ConcurrentHashMap<String, MegaMeta>()
    private val megaRegex = Regex("""mega\.nz/(?:embed|file)/([A-Za-z0-9_-]+)[#!]([A-Za-z0-9_-]+)""", RegexOption.IGNORE_CASE)
    private val megaConcatRegex = Regex("""mega\.nz/(?:embed|file)/([A-Za-z0-9_-]{8})([A-Za-z0-9_-]{43})(?:$|[/?#])""", RegexOption.IGNORE_CASE)

    fun resolveToPlayableUrl(megaUrl: String): String? {
        val m = megaRegex.find(megaUrl) ?: megaConcatRegex.find(megaUrl) ?: return null
        val fileId = m.groupValues[1]
        val key = m.groupValues[2]
        if (decodeKey(key) == null) return null
        val meta = fetchMeta(fileId) ?: return null
        if (meta.downloadUrl.isBlank() || meta.size <= 0L) return null
        return "mega://mega/$fileId/$key"
    }

    fun fetchMeta(fileId: String): MegaMeta? {
        val now = System.currentTimeMillis()
        metaCache[fileId]?.let {
            if (now - it.fetchedAtMs < 600_000L) return it
        }
        val payload = JSONArray().put(JSONObject().put("a", "g").put("g", 1).put("p", fileId)).toString()
        val req = Request.Builder()
            .url("https://g.api.mega.co.nz/cs")
            .post(payload.toRequestBody("application/json".toMediaType()))
            .header("User-Agent", NetworkClient.BROWSER_UA)
            .build()
        val body = runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) null else resp.body?.string()
            }
        }.getOrNull() ?: return null
        val obj = runCatching { JSONArray(body).optJSONObject(0) }.getOrNull() ?: return null
        val dl = obj.optString("g").trim()
        val size = obj.optLong("s", -1L)
        if (!dl.startsWith("http") || size <= 0L) return null
        return MegaMeta(dl, size, now).also { metaCache[fileId] = it }
    }

    fun decodeKey(rawKey: String): Pair<ByteArray, Long>? {
        return runCatching {
            val padded = rawKey + "=".repeat((4 - rawKey.length % 4) % 4)
            val bytes = Base64.decode(padded, Base64.URL_SAFE or Base64.NO_WRAP)
            if (bytes.size < 32) return null
            val bb = ByteBuffer.wrap(bytes)
            val k = IntArray(8) { bb.int }
            val keyBuf = ByteBuffer.allocate(16)
                .putInt(k[0] xor k[4])
                .putInt(k[1] xor k[5])
                .putInt(k[2] xor k[6])
                .putInt(k[3] xor k[7])
                .array()
            val nonceLong = ((k[4].toLong() and 0xFFFFFFFFL) shl 32) or (k[5].toLong() and 0xFFFFFFFFL)
            keyBuf to nonceLong
        }.getOrNull()
    }
}

class MegaDataSource(private val okClient: OkHttpClient) : BaseDataSource(true) {
    private var currentUri: Uri? = null
    private var upstreamResp: Response? = null
    private var upstreamStream: InputStream? = null
    private var cipher: Cipher? = null
    private var skipRemaining: Int = 0
    private var bytesRemaining: Long = 0L
    private var opened: Boolean = false

    override fun open(dataSpec: DataSpec): Long {
        currentUri = dataSpec.uri
        transferInitializing(dataSpec)
        val segs = dataSpec.uri.pathSegments
        val fileId = segs.getOrNull(0).orEmpty()
        val keyStr = segs.getOrNull(1).orEmpty()
        val keyPair = MegaStreamProxy.decodeKey(keyStr) ?: throw IOException("Invalid MEGA key")
        val meta = MegaStreamProxy.fetchMeta(fileId) ?: throw IOException("MEGA metadata unavailable")

        val total = meta.size
        val start = dataSpec.position.coerceAtLeast(0L)
        if (start >= total) throw IOException("MEGA EOF start=$start total=$total")
        val end = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
            minOf(total - 1L, start + dataSpec.length - 1L)
        } else {
            total - 1L
        }
        val toRead = end - start + 1L
        val blockIndex = start / 16L
        skipRemaining = (start % 16L).toInt()
        val alignedStart = blockIndex * 16L

        val iv = ByteBuffer.allocate(16).putLong(keyPair.second).putLong(blockIndex).array()
        cipher = Cipher.getInstance("AES/CTR/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, SecretKeySpec(keyPair.first, "AES"), IvParameterSpec(iv))
        }

        val req = Request.Builder()
            .url(meta.downloadUrl)
            .header("Range", "bytes=$alignedStart-$end")
            .header("User-Agent", NetworkClient.BROWSER_UA)
            .build()
        val resp = okClient.newCall(req).execute()
        if (!resp.isSuccessful) {
            resp.close()
            throw IOException("MEGA upstream HTTP ${resp.code}")
        }
        upstreamResp = resp
        upstreamStream = resp.body?.byteStream() ?: throw IOException("MEGA empty body")
        bytesRemaining = toRead
        opened = true
        transferStarted(dataSpec)
        return toRead
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
        val stream = upstreamStream ?: return C.RESULT_END_OF_INPUT
        val c = cipher ?: return C.RESULT_END_OF_INPUT

        val maxRead = minOf(length.toLong(), bytesRemaining + skipRemaining).toInt().coerceAtLeast(1)
        val tmp = ByteArray(maxRead)
        val n = stream.read(tmp, 0, maxRead)
        if (n <= 0) return C.RESULT_END_OF_INPUT

        val dec = c.update(tmp, 0, n) ?: return 0
        val skip = minOf(skipRemaining, dec.size)
        skipRemaining -= skip
        val avail = dec.size - skip
        if (avail <= 0) return read(buffer, offset, length)

        val copyLen = minOf(avail.toLong(), minOf(length.toLong(), bytesRemaining)).toInt()
        System.arraycopy(dec, skip, buffer, offset, copyLen)
        bytesRemaining -= copyLen
        bytesTransferred(copyLen)
        return copyLen
    }

    override fun getUri(): Uri? = currentUri

    override fun close() {
        currentUri = null
        runCatching { upstreamStream?.close() }
        runCatching { upstreamResp?.close() }
        upstreamStream = null
        upstreamResp = null
        cipher = null
        if (opened) {
            opened = false
            transferEnded()
        }
    }
}

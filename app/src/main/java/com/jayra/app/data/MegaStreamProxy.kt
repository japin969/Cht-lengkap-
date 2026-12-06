package com.jayra.app.data

import android.net.Uri
import android.util.Base64
import okhttp3.CookieJar
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

object MegaStreamProxy {
    private data class MegaMeta(
        val downloadUrl: String,
        val size: Long,
        val fetchedAtMs: Long
    )

    private val client by lazy { NetworkClient.createVideoExtractorClient(CookieJar.NO_COOKIES) }
    private val metaCache = ConcurrentHashMap<String, MegaMeta>()
    private val executor = Executors.newCachedThreadPool()
    private val megaRegex = Regex("""mega\.nz/(?:embed|file)/([A-Za-z0-9_-]+)[#!]([A-Za-z0-9_-]+)""", RegexOption.IGNORE_CASE)

    @Volatile
    private var serverPort: Int = -1

    @Synchronized
    private fun ensureServerStarted(): Int {
        if (serverPort > 0) return serverPort
        val ss = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        serverPort = ss.localPort
        val t = Thread {
            while (!ss.isClosed) {
                runCatching {
                    val sock = ss.accept()
                    executor.execute { runCatching { handleClient(sock) } }
                }
            }
        }
        t.isDaemon = true
        t.name = "MegaStreamProxy"
        t.start()
        return serverPort
    }

    fun resolveToPlayableUrl(megaUrl: String): String? {
        val m = megaRegex.find(megaUrl) ?: return null
        val fileId = m.groupValues[1]
        val key = m.groupValues[2]
        if (decodeKey(key) == null) return null
        val meta = fetchMeta(fileId) ?: return null
        if (meta.downloadUrl.isBlank() || meta.size <= 0L) return null
        val port = ensureServerStarted()
        return "http://127.0.0.1:$port/mega?id=${Uri.encode(fileId)}&key=${Uri.encode(key)}"
    }

    private fun fetchMeta(fileId: String): MegaMeta? {
        val now = System.currentTimeMillis()
        metaCache[fileId]?.let {
            if (now - it.fetchedAtMs < 600_000L) return it
        }
        val payload = JSONArray().put(JSONObject().put("a", "g").put("g", 1).put("p", fileId)).toString()
        val req = Request.Builder()
            .url("https://g.api.mega.co.nz/cs")
            .post(payload.toRequestBody("application/json".toMediaType()))
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36")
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

    private fun decodeKey(rawKey: String): Pair<ByteArray, Long>? {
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

    private fun handleClient(socket: Socket) {
        socket.use { sock ->
            val reader = sock.getInputStream().bufferedReader()
            val reqLine = reader.readLine() ?: return
            val parts = reqLine.split(" ")
            if (parts.size < 2) return
            val uri = Uri.parse("http://127.0.0.1${parts[1]}")
            val fileId = uri.getQueryParameter("id").orEmpty()
            val keyStr = uri.getQueryParameter("key").orEmpty()
            var rangeHeader: String? = null
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isBlank()) break
                if (line.startsWith("Range:", ignoreCase = true)) {
                    rangeHeader = line.substringAfter(":").trim()
                }
            }
            val out = BufferedOutputStream(sock.getOutputStream())
            val keyPair = decodeKey(keyStr)
            val meta = if (fileId.isNotBlank()) fetchMeta(fileId) else null
            if (keyPair == null || meta == null) {
                out.write("HTTP/1.1 404 Not Found\r\nConnection: close\r\n\r\n".toByteArray())
                out.flush()
                return
            }
            val total = meta.size
            var start = 0L
            var end = total - 1L
            var isPartial = false
            if (!rangeHeader.isNullOrBlank() && rangeHeader.startsWith("bytes=", ignoreCase = true)) {
                isPartial = true
                val spec = rangeHeader.substringAfter("=").trim()
                val sStr = spec.substringBefore("-")
                val eStr = spec.substringAfter("-", "")
                start = sStr.toLongOrNull() ?: 0L
                end = eStr.toLongOrNull()?.coerceAtMost(total - 1L) ?: (total - 1L)
            }
            if (start < 0L || start >= total || end < start) {
                out.write("HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */$total\r\nConnection: close\r\n\r\n".toByteArray())
                out.flush()
                return
            }
            val blockIndex = start / 16L
            val skipInBlock = (start % 16L).toInt()
            val alignedStart = blockIndex * 16L
            val contentLen = end - start + 1L

            val upReq = Request.Builder()
                .url(meta.downloadUrl)
                .header("Range", "bytes=$alignedStart-$end")
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36")
                .build()

            client.newCall(upReq).execute().use { upResp ->
                if (!upResp.isSuccessful) {
                    out.write("HTTP/1.1 502 Bad Gateway\r\nConnection: close\r\n\r\n".toByteArray())
                    out.flush()
                    return
                }
                val body = upResp.body ?: return
                val hdr = StringBuilder()
                hdr.append(if (isPartial) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
                hdr.append("Content-Type: video/mp4\r\n")
                hdr.append("Accept-Ranges: bytes\r\n")
                hdr.append("Content-Length: $contentLen\r\n")
                if (isPartial) hdr.append("Content-Range: bytes $start-$end/$total\r\n")
                hdr.append("Connection: close\r\n\r\n")
                out.write(hdr.toString().toByteArray())

                if (parts[0].equals("HEAD", ignoreCase = true)) {
                    out.flush()
                    return
                }

                val iv = ByteBuffer.allocate(16).putLong(keyPair.second).putLong(blockIndex).array()
                val cipher = Cipher.getInstance("AES/CTR/NoPadding").apply {
                    init(Cipher.DECRYPT_MODE, SecretKeySpec(keyPair.first, "AES"), IvParameterSpec(iv))
                }
                val buf = ByteArray(64 * 1024)
                val stream = body.byteStream()
                var toSkip = skipInBlock
                var remaining = contentLen
                while (remaining > 0L) {
                    val n = stream.read(buf)
                    if (n <= 0) break
                    val dec = cipher.update(buf, 0, n) ?: continue
                    val offset = if (toSkip > 0) minOf(toSkip, dec.size) else 0
                    toSkip -= offset
                    val avail = dec.size - offset
                    if (avail > 0) {
                        val toWrite = minOf(avail.toLong(), remaining).toInt()
                        out.write(dec, offset, toWrite)
                        remaining -= toWrite
                    }
                }
                out.flush()
            }
        }
    }
}

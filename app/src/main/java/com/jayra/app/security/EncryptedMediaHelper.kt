package com.jayra.app.security

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class EncryptedMediaPayload(
    val type: String, // "image", "video", "audio", "file"
    val url: String,
    val keyBase64: String,
    val ivBase64: String,
    val mime: String,
    val fileName: String = "",
    val sizeBytes: Long = 0L,
    val encVersion: Int = 1
)

sealed class MediaUploadResult {
    data class Success(val payloadJson: String) : MediaUploadResult()
    data class Error(val message: String) : MediaUploadResult()
}

object EncryptedMediaHelper {

    private const val TAG = "EncryptedMedia"
    private const val CATBOX_UPLOAD_URL = "https://catbox.moe/user/api.php"
    private const val LITTERBOX_UPLOAD_URL = "https://litterbox.catbox.moe/resources/internals/api.php"
    private const val CATBOX_MAX_BYTES: Long = 195L * 1024L * 1024L
    private const val LITTERBOX_MAX_BYTES: Long = 900L * 1024L * 1024L

    // Let's Encrypt ISRG Root X1 (bundled agar TLS catbox valid di Android lama yang belum punya root ini)
    private const val ISRG_ROOT_X1_PEM = """-----BEGIN CERTIFICATE-----
MIIFazCCA1OgAwIBAgIRAIIQz7DSQONZRGPgu2OCiwAwDQYJKoZIhvcNAQELBQAw
TzELMAkGA1UEBhMCVVMxKTAnBgNVBAoTIEludGVybmV0IFNlY3VyaXR5IFJlc2Vh
cmNoIEdyb3VwMRUwEwYDVQQDEwxJU1JHIFJvb3QgWDEwHhcNMTUwNjA0MTEwNDM4
WhcNMzUwNjA0MTEwNDM4WjBPMQswCQYDVQQGEwJVUzEpMCcGA1UEChMgSW50ZXJu
ZXQgU2VjdXJpdHkgUmVzZWFyY2ggR3JvdXAxFTATBgNVBAMTDElTUkcgUm9vdCBY
MTCCAiIwDQYJKoZIhvcNAQEBBQADggIPADCCAgoCggIBAK3oJHP0FDfzm54rVygc
h77ct984kIxuPOZXoHj3dcKi/vVqbvYATyjb3miGbESTtrFj/RQSa78f0uoxmyF+
0TM8ukj13Xnfs7j/EvEhmkvBioZxaUpmZmyPfjxwv60pIgbz5MDmgK7iS4+3mX6U
A5/TR5d8mUgjU+g4rk8Kb4Mu0UlXjIB0ttov0DiNewNwIRt18jA8+o+u3dpjq+sW
T8KOEUt+zwvo/7V3LvSye0rgTBIlDHCNAymg4VMk7BPZ7hm/ELNKjD+Jo2FR3qyH
B5T0Y3HsLuJvW5iB4YlcNHlsdu87kGJ55tukmi8mxdAQ4Q7e2RCOFvu396j3x+UC
B5iPNgiV5+I3lg02dZ77DnKxHZu8A/lJBdiB3QW0KtZB6awBdpUKD9jf1b0SHzUv
KBds0pjBqAlkd25HN7rOrFleaJ1/ctaJxQZBKT5ZPt0m9STJEadao0xAH0ahmbWn
OlFuhjuefXKnEgV4We0+UXgVCwOPjdAvBbI+e0ocS3MFEvzG6uBQE3xDk3SzynTn
jh8BCNAw1FtxNrQHusEwMFxIt4I7mKZ9YIqioymCzLq9gwQbooMDQaHWBfEbwrbw
qHyGO0aoSCqI3Haadr8faqU9GY/rOPNk3sgrDQoo//fb4hVC1CLQJ13hef4Y53CI
rU7m2Ys6xt0nUW7/vGT1M0NPAgMBAAGjQjBAMA4GA1UdDwEB/wQEAwIBBjAPBgNV
HRMBAf8EBTADAQH/MB0GA1UdDgQWBBR5tFnme7bl5AFzgAiIyBpY9umbbjANBgkq
hkiG9w0BAQsFAAOCAgEAVR9YqbyyqFDQDLHYGmkgJykIrGF1XIpu+ILlaS/V9lZL
ubhzEFnTIZd+50xx+7LSYK05qAvqFyFWhfFQDlnrzuBZ6brJFe+GnY+EgPbk6ZGQ
3BebYhtF8GaV0nxvwuo77x/Py9auJ/GpsMiu/X1+mvoiBOv/2X/qkSsisRcOj/KK
NFtY2PwByVS5uCbMiogziUwthDyC3+6WVwW6LLv3xLfHTjuCvjHIInNzktHCgKQ5
ORAzI4JMPJ+GslWYHb4phowim57iaztXOoJwTdwJx4nLCgdNbOhdjsnvzqvHu7Ur
TkXWStAmzOVyyghqpZXjFaH3pO3JLF+l+/+sKAIuvtd7u+Nxe5AW0wdeRlN8NwdC
jNPElpzVmbUq4JUagEiuTDkHzsxHpFKVK7q4+63SM1N95R1NbdWhscdCb+ZAJzVc
oyi3B43njTOQ5yOf+1CceWxG1bQVs5ZufpsMljq4Ui0/1lvh+wjChP4kqKOJ2qxq
4RgqsahDYVvTH9w7jXbyLeiNdd8XM2w9U/t7y0Ff/9yi0GE44Za4rF2LN9d11TPA
mRGunUHBcnWEvgJBQl9nJEiU0Zsnvgc/ubhPgXRR4Xq37Z0j4r7g1SgEEzwxA57d
emyPxgcYxn/eR44/KJ4EBs+lVDR3veyJm+kXQ99b21/+jh5Xos1AnX5iItreGCc=
-----END CERTIFICATE-----
"""
    private const val UA = "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/147.0.0.0 Mobile Safari/537.36"
    private const val BUFFER_SIZE = 64 * 1024
    private const val CHUNK_SIZE = 1024 * 1024 // 1 MB per chunk -> aman di RAM 3 GB
    private const val MAGIC = "JYG2"

    const val MAX_IMAGE_BYTES: Long = 300L * 1024L * 1024L   // 300 MB
    const val MAX_VIDEO_BYTES: Long = 500L * 1024L * 1024L   // 500 MB
    const val MAX_FILE_BYTES: Long = 1024L * 1024L * 1024L   // 1 GB

    private const val MAX_CACHE_BYTES: Long = 250L * 1024L * 1024L
    private val RISKY_EXTS = setOf("apk", "xapk", "apks", "apkm", "dex", "sh", "bat", "cmd", "exe", "msi", "jar")

    private fun createTrustManager(): javax.net.ssl.X509TrustManager {
        val cf = java.security.cert.CertificateFactory.getInstance("X.509")
        val ca = cf.generateCertificate(ISRG_ROOT_X1_PEM.byteInputStream())
        val keyStore = java.security.KeyStore.getInstance(java.security.KeyStore.getDefaultType()).apply {
            load(null, null)
            setCertificateEntry("isrgrootx1", ca)
        }
        val systemFactory = javax.net.ssl.TrustManagerFactory.getInstance(javax.net.ssl.TrustManagerFactory.getDefaultAlgorithm())
        systemFactory.init(null as java.security.KeyStore?)
        val systemTm = systemFactory.trustManagers.filterIsInstance<javax.net.ssl.X509TrustManager>().first()
        val customFactory = javax.net.ssl.TrustManagerFactory.getInstance(javax.net.ssl.TrustManagerFactory.getDefaultAlgorithm())
        customFactory.init(keyStore)
        val customTm = customFactory.trustManagers.filterIsInstance<javax.net.ssl.X509TrustManager>().first()
        return object : javax.net.ssl.X509TrustManager {
            override fun checkClientTrusted(chain: Array<out java.security.cert.X509Certificate>?, authType: String?) {
                systemTm.checkClientTrusted(chain, authType)
            }
            override fun checkServerTrusted(chain: Array<out java.security.cert.X509Certificate>?, authType: String?) {
                try {
                    systemTm.checkServerTrusted(chain, authType)
                } catch (_: Exception) {
                    customTm.checkServerTrusted(chain, authType)
                }
            }
            override fun getAcceptedIssuers(): Array<java.security.cert.X509Certificate> =
                systemTm.acceptedIssuers + customTm.acceptedIssuers
        }
    }

    private val client = run {
        val tm = createTrustManager()
        val ssl = javax.net.ssl.SSLContext.getInstance("TLS").apply {
            init(null, arrayOf(tm), java.security.SecureRandom())
        }
        OkHttpClient.Builder()
            .sslSocketFactory(ssl.socketFactory, tm)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.MINUTES)
            .writeTimeout(15, TimeUnit.MINUTES)
            .followSslRedirects(false)
            .build()
    }

    fun maxBytesForType(type: String): Long = when (type) {
        "image" -> MAX_IMAGE_BYTES
        "video" -> MAX_VIDEO_BYTES
        else -> MAX_FILE_BYTES
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return ""
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
            bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
            bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
            else -> "$bytes B"
        }
    }

    fun getCachedFile(context: Context, payload: EncryptedMediaPayload): File? {
        val ext = extensionFor(payload.type, payload.fileName)
        val f = cacheFileForUrl(context, payload.url, ext)
        return if (f.exists() && f.length() > 0L) f else null
    }

    private fun jsonStringField(json: String, field: String): String? {
        val m = Regex(""""$field"\s*:\s*"((?:\\.|[^"\\])*)"""").find(json) ?: return null
        return m.groupValues[1]
            .replace("\\\"", "\"")
            .replace("\\\\", "\\")
            .replace("\\/", "/")
    }

    private fun jsonLongField(json: String, field: String): Long? {
        val m = Regex(""""$field"\s*:\s*(-?\d+)""").find(json) ?: return null
        return m.groupValues[1].toLongOrNull()
    }

    private fun decodeBase64Strict(b64: String): ByteArray? = try {
        java.util.Base64.getDecoder().decode(b64)
    } catch (_: IllegalArgumentException) {
        null
    }

    fun formatMediaPreview(text: String): String {
        val trimmed = text.trim()
        val payload = parseMediaPayload(text) ?: return when {
            trimmed.startsWith("{") || trimmed.startsWith("[") && trimmed.endsWith("]") && trimmed.contains("\"") -> "Media"
            trimmed.startsWith("[Voice Note") || trimmed.contains("[Voice Note") -> "Voice Note"
            trimmed.startsWith("Poling:") || trimmed.contains("Poling:") || trimmed.startsWith("Kuis:") || trimmed.contains("Kuis:") -> "Polling"
            trimmed.contains("Daftar Tugas", ignoreCase = true) -> "Daftar Tugas"
            trimmed.contains("[Dokumen]") -> "Dokumen"
            else -> text
        }
        return when (payload.type.lowercase(Locale.US)) {
            "audio", "voice", "vn" -> "Voice Note"
            "image", "photo" -> "Foto"
            "video" -> "Video"
            "document", "file" -> "Dokumen"
            "sticker" -> "Stiker"
            else -> "Media"
        }
    }

    fun parseMediaPayload(text: String): EncryptedMediaPayload? {
        val t = text.trim()
        if (!t.startsWith("{") || !t.endsWith("}") || !t.contains("\"jayra_media\"")) return null
        return try {
            val marker = jsonLongField(t, "jayra_media") ?: return null
            if (marker != 1L) return null
            val url = jsonStringField(t, "url") ?: return null
            val key = jsonStringField(t, "key") ?: return null
            val iv = jsonStringField(t, "iv") ?: return null
            if (url.isBlank() || key.isBlank() || iv.isBlank()) return null

            val keyBytes = decodeBase64Strict(key) ?: return null
            val ivBytes = decodeBase64Strict(iv) ?: return null
            if (keyBytes.size != 32 || ivBytes.size != 12) return null

            val type = jsonStringField(t, "type")?.takeIf { it.isNotBlank() } ?: "image"
            val defaultMime = when (type) {
                "video" -> "video/mp4"
                "image" -> "image/jpeg"
                else -> "application/octet-stream"
            }
            val mime = jsonStringField(t, "mime")?.takeIf { it.isNotBlank() } ?: defaultMime

            EncryptedMediaPayload(
                type = type,
                url = url,
                keyBase64 = key,
                ivBase64 = iv,
                mime = mime,
                fileName = jsonStringField(t, "fileName") ?: "",
                sizeBytes = jsonLongField(t, "size") ?: 0L,
                encVersion = jsonLongField(t, "v")?.toInt() ?: 1
            )
        } catch (_: Exception) {
            null
        }
    }

    suspend fun encryptAndUpload(
        context: Context,
        uri: Uri,
        isVideo: Boolean
    ): String? = when (
        val res = encryptAndUploadAttachmentWithResult(
            context = context,
            uri = uri,
            type = if (isVideo) "video" else "image"
        )
    ) {
        is MediaUploadResult.Success -> res.payloadJson
        is MediaUploadResult.Error -> null
    }

    suspend fun encryptAndUploadAttachment(
        context: Context,
        uri: Uri,
        type: String
    ): String? = when (val res = encryptAndUploadAttachmentWithResult(context, uri, type)) {
        is MediaUploadResult.Success -> res.payloadJson
        is MediaUploadResult.Error -> null
    }

    suspend fun encryptAndUploadAttachmentWithResult(
        context: Context,
        uri: Uri,
        type: String,
        onProgress: ((stage: String, percent: Int) -> Unit)? = null
    ): MediaUploadResult = withContext(Dispatchers.IO) {
        val maxBytes = maxBytesForType(type)
        val cr = context.contentResolver
        val declaredSize = getDeclaredSize(cr, uri)
        if (declaredSize > maxBytes) {
            return@withContext MediaUploadResult.Error(
                "File melebihi batas (${formatFileSize(maxBytes)})"
            )
        }
        if (declaredSize > 0L && context.cacheDir.usableSpace < declaredSize + 16L * 1024L * 1024L) {
            return@withContext MediaUploadResult.Error("Ruang penyimpanan HP tidak cukup")
        }

        val encTmpFile = File.createTempFile("jayra_enc_", ".tmp", context.cacheDir)
        try {
            val mime = cr.getType(uri) ?: when (type) {
                "video" -> "video/mp4"
                "audio" -> "audio/mp4"
                "image" -> "image/jpeg"
                else -> "application/octet-stream"
            }
            val name = cr.query(
                uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null
            )?.use { c -> if (c.moveToFirst()) c.getString(0)?.takeIf { it.isNotBlank() } else null }
                ?: "file_${System.currentTimeMillis()}"
            val ext = extensionFor(type, name)

            val keyBytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
            val ivBytes = ByteArray(12).also { SecureRandom().nextBytes(it) }
            val secretKey = SecretKeySpec(keyBytes, "AES")

            var totalRead = 0L
            var lastEncPct = -1
            val src = cr.openInputStream(uri)
                ?: return@withContext MediaUploadResult.Error("Gagal membaca file yang dipilih")

            onProgress?.invoke("Mengenkripsi", if (declaredSize > 0L) 0 else -1)
            src.use { input ->
                DataOutputStream(encTmpFile.outputStream().buffered(BUFFER_SIZE)).use { dos ->
                    dos.write(MAGIC.toByteArray(Charsets.US_ASCII))
                    dos.writeInt(CHUNK_SIZE)

                    val buf = ByteArray(CHUNK_SIZE)
                    val nextBuf = ByteArray(CHUNK_SIZE)
                    var pendingLen = readChunk(input, buf)
                    if (pendingLen == 0) {
                        return@withContext MediaUploadResult.Error("File kosong (0 byte)")
                    }
                    var chunkIndex = 0
                    while (pendingLen > 0) {
                        currentCoroutineContext().ensureActive()
                        totalRead += pendingLen
                        if (totalRead > maxBytes) {
                            return@withContext MediaUploadResult.Error(
                                "File melebihi batas (${formatFileSize(maxBytes)})"
                            )
                        }
                        val nextLen = readChunk(input, nextBuf)
                        val isLast = (nextLen == 0)
                        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                        cipher.init(
                            Cipher.ENCRYPT_MODE,
                            secretKey,
                            GCMParameterSpec(128, deriveChunkIv(ivBytes, chunkIndex))
                        )
                        cipher.updateAAD(makeAad(chunkIndex, isLast))
                        val enc = cipher.doFinal(buf, 0, pendingLen)
                        dos.writeByte(if (isLast) 1 else 0)
                        dos.writeInt(enc.size)
                        dos.write(enc)

                        if (declaredSize > 0L) {
                            val pct = ((totalRead * 100L) / declaredSize).toInt().coerceIn(0, 100)
                            if (pct != lastEncPct) {
                                lastEncPct = pct
                                onProgress?.invoke("Mengenkripsi", pct)
                            }
                        }
                        if (nextLen > 0) System.arraycopy(nextBuf, 0, buf, 0, nextLen)
                        pendingLen = nextLen
                        chunkIndex++
                    }
                }
            }

            currentCoroutineContext().ensureActive()
            val uploadJob = currentCoroutineContext()[kotlinx.coroutines.Job]
            val isActive = { uploadJob?.isActive != false }
            val (directUrl, uploadErr) = uploadEncryptedFile(encTmpFile, onProgress, isActive)
            if (directUrl.isNullOrBlank()) {
                return@withContext MediaUploadResult.Error(uploadErr ?: "Upload gagal di semua server")
            }

            // Simpan salinan lokal ke cache secara atomic agar pengirim langsung bisa buka tanpa download ulang
            if (context.cacheDir.usableSpace > totalRead + 64L * 1024L * 1024L) {
                val localCache = cacheFileForUrl(context, directUrl, ext)
                localCache.parentFile?.mkdirs()
                val cacheTmp = File.createTempFile("jayra_copy_", ".tmp", localCache.parentFile)
                runCatching {
                    cr.openInputStream(uri)?.use { input ->
                        cacheTmp.outputStream().use { out -> input.copyTo(out, BUFFER_SIZE) }
                    }
                    if (localCache.exists()) localCache.delete()
                    if (!cacheTmp.renameTo(localCache)) {
                        cacheTmp.copyTo(localCache, overwrite = true)
                    }
                }.onFailure { cacheTmp.delete() }
                cacheTmp.delete()
            }

            val json = JSONObject().apply {
                put("jayra_media", 1)
                put("v", 2)
                put("type", type)
                put("url", directUrl)
                put("key", Base64.encodeToString(keyBytes, Base64.NO_WRAP))
                put("iv", Base64.encodeToString(ivBytes, Base64.NO_WRAP))
                put("mime", mime)
                put("fileName", sanitizeFileName(name))
                put("size", totalRead)
            }.toString()
            MediaUploadResult.Success(json)
        } catch (e: IOException) {
            Log.e(TAG, "encryptAndUpload IO error", e)
            MediaUploadResult.Error("Koneksi/penyimpanan error: ${e.message ?: "timeout"}")
        } catch (e: Exception) {
            Log.e(TAG, "encryptAndUpload error", e)
            MediaUploadResult.Error("Gagal mengirim: ${e.message ?: "error tidak dikenal"}")
        } finally {
            encTmpFile.delete()
        }
    }

    suspend fun downloadAndDecrypt(
        context: Context,
        payload: EncryptedMediaPayload,
        onProgress: ((stage: String, percent: Int) -> Unit)? = null
    ): File? = withContext(Dispatchers.IO) {
        if (!isSafeHttpsUrl(payload.url)) {
            Log.e(TAG, "URL media ditolak karena tidak aman / bukan HTTPS")
            return@withContext null
        }
        val ext = extensionFor(payload.type, payload.fileName)
        val target = cacheFileForUrl(context, payload.url, ext)
        if (target.exists() && target.length() > 0L) {
            target.setLastModified(System.currentTimeMillis())
            return@withContext target
        }

        target.parentFile?.mkdirs()
        val encTmpFile = File.createTempFile("jayra_dl_", ".tmp", context.cacheDir)
        val decTmpFile = File.createTempFile("jayra_dec_", ".tmp", target.parentFile)
        try {
            val req = Request.Builder()
                .url(payload.url)
                .get()
                .header("Accept", "*/*")
                .header("User-Agent", UA)
                .build()

            onProgress?.invoke("Mengunduh", 0)
            val downloaded = client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) {
                    Log.e(TAG, "Download gagal HTTP ${res.code}")
                    return@withContext null
                }
                val respBody = res.body ?: return@withContext null
                val contentLength = respBody.contentLength()
                var total = 0L
                var lastPct = -1
                val maxAllowed = maxBytesForType(payload.type) + 8L * 1024L * 1024L
                respBody.byteStream().use { input ->
                    encTmpFile.outputStream().use { out ->
                        val buf = ByteArray(BUFFER_SIZE)
                        var r = input.read(buf)
                        while (r != -1) {
                            if (r > 0) {
                                total += r
                                if (total > maxAllowed) {
                                    Log.w(TAG, "Download melebihi batas: $total")
                                    return@withContext null
                                }
                                out.write(buf, 0, r)
                                if (contentLength > 0L) {
                                    val pct = ((total * 100L) / contentLength).toInt().coerceIn(0, 100)
                                    if (pct != lastPct) {
                                        lastPct = pct
                                        onProgress?.invoke("Mengunduh", pct)
                                    }
                                }
                            }
                            r = input.read(buf)
                        }
                    }
                }
                total > 0L
            }
            if (!downloaded) return@withContext null

            onProgress?.invoke("Mendekripsi", 0)
            val keyBytes = Base64.decode(payload.keyBase64, Base64.NO_WRAP)
            val ivBytes = Base64.decode(payload.ivBase64, Base64.NO_WRAP)
            if (keyBytes.size != 32 || ivBytes.size != 12) {
                Log.e(TAG, "Panjang key/iv E2EE tidak valid")
                return@withContext null
            }
            val secretKey = SecretKeySpec(keyBytes, "AES")
            val magicBytes = MAGIC.toByteArray(Charsets.US_ASCII)
            val isChunked = payload.encVersion >= 2 || hasMagicHeader(encTmpFile, magicBytes)

            if (isChunked) {
                val encSize = encTmpFile.length().coerceAtLeast(1L)
                var processed = 8L
                var lastPct = -1
                var sawLast = false
                DataInputStream(encTmpFile.inputStream().buffered(BUFFER_SIZE)).use { dis ->
                    val head = ByteArray(magicBytes.size)
                    dis.readFully(head)
                    if (!head.contentEquals(magicBytes)) throw IOException("Header E2EE tidak cocok")
                    val chunkSize = dis.readInt()
                    if (chunkSize !in 1024..(16 * 1024 * 1024)) throw IOException("Ukuran chunk invalid")
                    decTmpFile.outputStream().buffered(BUFFER_SIZE).use { out ->
                        var chunkIndex = 0
                        while (true) {
                            val flag = dis.read()
                            if (flag == -1) break
                            val isLast = (flag == 1)
                            val encLen = dis.readInt()
                            if (encLen < 16 || encLen > chunkSize + 1024) {
                                throw IOException("Panjang chunk tidak valid: $encLen")
                            }
                            val encBuf = ByteArray(encLen)
                            dis.readFully(encBuf)
                            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                            cipher.init(
                                Cipher.DECRYPT_MODE,
                                secretKey,
                                GCMParameterSpec(128, deriveChunkIv(ivBytes, chunkIndex))
                            )
                            cipher.updateAAD(makeAad(chunkIndex, isLast))
                            out.write(cipher.doFinal(encBuf))
                            processed += 5L + encLen
                            val pct = ((processed * 100L) / encSize).toInt().coerceIn(0, 100)
                            if (pct != lastPct) {
                                lastPct = pct
                                onProgress?.invoke("Mendekripsi", pct)
                            }
                            chunkIndex++
                            if (isLast) {
                                sawLast = true
                                if (dis.read() != -1) throw IOException("Data korup di akhir stream")
                                break
                            }
                        }
                    }
                }
                if (!sawLast) throw IOException("File terenkripsi terpotong")
            } else {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(128, ivBytes))
                encTmpFile.inputStream().use { input ->
                    decTmpFile.outputStream().use { out ->
                        val buf = ByteArray(BUFFER_SIZE)
                        var r = input.read(buf)
                        while (r != -1) {
                            if (r > 0) {
                                val dec = cipher.update(buf, 0, r)
                                if (dec != null && dec.isNotEmpty()) out.write(dec)
                            }
                            r = input.read(buf)
                        }
                        val finalBytes = cipher.doFinal()
                        if (finalBytes != null && finalBytes.isNotEmpty()) out.write(finalBytes)
                    }
                }
            }

            if (target.exists()) target.delete()
            if (!decTmpFile.renameTo(target)) {
                decTmpFile.copyTo(target, overwrite = true)
            }
            target.setLastModified(System.currentTimeMillis())
            pruneCache(context)
            target
        } catch (e: Exception) {
            Log.e(TAG, "downloadAndDecrypt error", e)
            null
        } finally {
            encTmpFile.delete()
            decTmpFile.delete()
        }
    }

    private fun uploadEncryptedFile(
        encTmpFile: File,
        onProgress: ((stage: String, percent: Int) -> Unit)?,
        isActive: () -> Boolean = { true }
    ): Pair<String?, String?> {
        val errors = mutableListOf<String>()
        val fileLen = encTmpFile.length()
        val binName = "jayra_${System.currentTimeMillis()}.bin"

        fun makeProgressBody() = ProgressFileRequestBody(
            file = encTmpFile,
            contentType = "application/octet-stream".toMediaType(),
            onProgress = { pct -> onProgress?.invoke("Mengunggah", pct) },
            isActive = isActive
        )

        // 1) Prioritas utama: Catbox.moe (permanen, maks 200 MB) — pakai .bin untuk hindari filter ekstensi tak dikenal
        // TLS diperkuat dengan bundling ISRG Root X1 agar valid di Android lama.
        if (!isActive()) throw kotlinx.coroutines.CancellationException("Upload dibatalkan")
        if (fileLen <= CATBOX_MAX_BYTES) {
            try {
                onProgress?.invoke("Mengunggah", 0)
                val body = MultipartBody.Builder()
                    .setType(MultipartBody.FORM)
                    .addFormDataPart("reqtype", "fileupload")
                    .addFormDataPart("fileToUpload", binName, makeProgressBody())
                    .build()
                val req = Request.Builder()
                    .url(CATBOX_UPLOAD_URL)
                    .post(body)
                    .header("Accept", "text/plain,*/*")
                    .header("User-Agent", UA)
                    .build()
                client.newCall(req).execute().use { res ->
                    val raw = res.body?.string().orEmpty().trim()
                    if (res.isSuccessful && raw.startsWith("https://") && isSafeHttpsUrl(raw)) {
                        return raw to null
                    }
                    errors += "catbox HTTP ${res.code}: ${raw.take(60)}"
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isActive()) throw kotlinx.coroutines.CancellationException("Upload dibatalkan")
                errors += "catbox: ${e.message ?: "error"}"
            }
        }

        // 2) Fallback: Litterbox (sementara 72 jam, maks 1 GB)
        if (!isActive()) throw kotlinx.coroutines.CancellationException("Upload dibatalkan")
        if (fileLen <= LITTERBOX_MAX_BYTES) {
            try {
                onProgress?.invoke("Mengunggah", 0)
                val body = MultipartBody.Builder()
                    .setType(MultipartBody.FORM)
                    .addFormDataPart("reqtype", "fileupload")
                    .addFormDataPart("time", "72h")
                    .addFormDataPart("fileToUpload", binName, makeProgressBody())
                    .build()
                val req = Request.Builder()
                    .url(LITTERBOX_UPLOAD_URL)
                    .post(body)
                    .header("Accept", "text/plain,*/*")
                    .header("User-Agent", UA)
                    .build()
                client.newCall(req).execute().use { res ->
                    val raw = res.body?.string().orEmpty().trim()
                    if (res.isSuccessful && raw.startsWith("https://") && isSafeHttpsUrl(raw)) {
                        return raw to null
                    }
                    errors += "litterbox HTTP ${res.code}: ${raw.take(60)}"
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isActive()) throw kotlinx.coroutines.CancellationException("Upload dibatalkan")
                errors += "litterbox: ${e.message ?: "error"}"
            }
        }

        val summary = errors.joinToString(" | ")
        Log.e(TAG, "Semua host upload gagal: $summary")
        return null to "Upload gagal ($summary)"
    }

    private fun hasMagicHeader(file: File, magic: ByteArray): Boolean {
        if (file.length() < magic.size.toLong()) return false
        val head = ByteArray(magic.size)
        file.inputStream().use { if (it.read(head) != head.size) return false }
        return head.contentEquals(magic)
    }

    private fun readChunk(input: InputStream, buf: ByteArray): Int {
        var offset = 0
        while (offset < buf.size) {
            val r = input.read(buf, offset, buf.size - offset)
            if (r == -1) break
            offset += r
        }
        return offset
    }

    private fun makeAad(chunkIndex: Int, isLast: Boolean): ByteArray = ByteArray(5).apply {
        this[0] = ((chunkIndex ushr 24) and 0xFF).toByte()
        this[1] = ((chunkIndex ushr 16) and 0xFF).toByte()
        this[2] = ((chunkIndex ushr 8) and 0xFF).toByte()
        this[3] = (chunkIndex and 0xFF).toByte()
        this[4] = if (isLast) 1 else 0
    }

    private fun deriveChunkIv(baseIv: ByteArray, chunkIndex: Int): ByteArray = baseIv.copyOf().apply {
        this[8] = (this[8].toInt() xor ((chunkIndex ushr 24) and 0xFF)).toByte()
        this[9] = (this[9].toInt() xor ((chunkIndex ushr 16) and 0xFF)).toByte()
        this[10] = (this[10].toInt() xor ((chunkIndex ushr 8) and 0xFF)).toByte()
        this[11] = (this[11].toInt() xor (chunkIndex and 0xFF)).toByte()
    }

    private fun getDeclaredSize(cr: android.content.ContentResolver, uri: Uri): Long {
        return runCatching {
            cr.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else -1L
            } ?: -1L
        }.getOrDefault(-1L)
    }

    private fun extensionFor(type: String, fileName: String): String {
        val cleanExt = fileName.substringAfterLast('.', "").lowercase()
            .takeIf { it.isNotBlank() && it.length <= 8 && it.all(Char::isLetterOrDigit) }
        return when (type) {
            "video" -> cleanExt ?: "mp4"
            "image" -> cleanExt ?: "jpg"
            "audio" -> cleanExt ?: "m4a"
            else -> cleanExt ?: "bin"
        }
    }

    private fun cacheFileForUrl(context: Context, url: String, ext: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(url.toByteArray())
        val hex = digest.joinToString("") { "%02x".format(it) }.take(24)
        return File(File(context.cacheDir, "jayra_media"), "$hex.$ext")
    }

    fun sanitizeFileName(raw: String): String {
        val stripped = raw.replace(Regex("[\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069\\u061C\\p{Cntrl}/\\\\]"), "_")
            .trim()
        return stripped.take(120).ifBlank { "file" }
    }

    fun isRiskyExecutable(fileName: String, mime: String): Boolean {
        val ext = sanitizeFileName(fileName).substringAfterLast('.', "").lowercase()
        val m = mime.lowercase()
        return ext in RISKY_EXTS || m == "application/vnd.android.package-archive" || m.contains("x-sh")
    }

    fun clearMediaCache(context: Context) {
        runCatching {
            val dir = File(context.cacheDir, "jayra_media")
            if (dir.exists()) dir.deleteRecursively()
        }
    }

    fun pruneCache(context: Context, maxBytes: Long = MAX_CACHE_BYTES) {
        runCatching {
            val dir = File(context.cacheDir, "jayra_media")
            val files = dir.listFiles()?.filter { it.isFile }?.sortedBy { it.lastModified() } ?: return
            var total = files.sumOf { it.length() }
            for (f in files) {
                if (total <= maxBytes) break
                val len = f.length()
                if (f.delete()) total -= len
            }
        }
    }

    private fun isSafeHttpsUrl(rawUrl: String): Boolean {
        val httpUrl = runCatching { rawUrl.toHttpUrlOrNull() }.getOrNull() ?: return false
        if (httpUrl.scheme != "https") return false
        if (httpUrl.username.isNotEmpty() || httpUrl.password.isNotEmpty()) return false
        val host = httpUrl.host.lowercase()
        if (host.isBlank() || host == "localhost" || host.endsWith(".local") || host.endsWith(".internal")) return false
        return runCatching {
            val addrs = java.net.InetAddress.getAllByName(host)
            if (addrs.isEmpty()) return@runCatching false
            addrs.none { addr ->
                val b = addr.address
                val isCgnat = b.size == 4 && (b[0].toInt() and 0xFF) == 100 && (b[1].toInt() and 0xC0) == 64
                val isUla = b.size == 16 && (b[0].toInt() and 0xFE) == 0xFC
                addr.isLoopbackAddress || addr.isAnyLocalAddress || addr.isLinkLocalAddress ||
                    addr.isSiteLocalAddress || addr.isMulticastAddress || isCgnat || isUla
            }
        }.getOrDefault(false)
    }

    /** Copies decrypted image/video into the device gallery when the contact enabled auto-save. */
    fun autoSaveToGalleryIfEnabled(context: Context, chatId: String, file: File, type: String) {
        if (type != "image" && type != "video") return
        val enabled = runCatching {
            com.jayra.app.di.AppModule.contactRepository.getContactById(chatId).saveToCamera
        }.getOrDefault(false)
        if (!enabled) return
        runCatching {
            val resolver = context.contentResolver
            val isVideo = type == "video"
            val mime = if (isVideo) "video/mp4" else "image/jpeg"
            val values = android.content.ContentValues().apply {
                put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, file.name)
                put(android.provider.MediaStore.MediaColumns.MIME_TYPE, mime)
                put(
                    android.provider.MediaStore.MediaColumns.RELATIVE_PATH,
                    (if (isVideo) android.os.Environment.DIRECTORY_MOVIES else android.os.Environment.DIRECTORY_PICTURES) + "/Jayra"
                )
            }
            val collection = if (isVideo) {
                android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            } else {
                android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            }
            val uri = resolver.insert(collection, values) ?: return@runCatching
            resolver.openOutputStream(uri)?.use { out ->
                file.inputStream().use { input -> input.copyTo(out) }
            }
        }
    }

    private class ProgressFileRequestBody(
        private val file: File,
        private val contentType: MediaType,
        private val onProgress: ((percent: Int) -> Unit)?,
        private val isActive: () -> Boolean = { true }
    ) : RequestBody() {
        override fun contentType(): MediaType = contentType
        override fun contentLength(): Long = file.length()
        override fun writeTo(sink: BufferedSink) {
            val total = file.length().coerceAtLeast(1L)
            var sent = 0L
            var lastPct = -1
            val buf = ByteArray(BUFFER_SIZE)
            file.inputStream().use { input ->
                var read = input.read(buf)
                while (read != -1) {
                    if (!isActive()) throw java.io.IOException("Upload dibatalkan")
                    if (read > 0) {
                        sink.write(buf, 0, read)
                        sent += read
                        val pct = ((sent * 100L) / total).toInt().coerceIn(0, 100)
                        if (pct != lastPct) {
                            lastPct = pct
                            onProgress?.invoke(pct)
                        }
                    }
                    read = input.read(buf)
                }
            }
        }
    }
}

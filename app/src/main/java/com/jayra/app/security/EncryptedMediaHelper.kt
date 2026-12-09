package com.jayra.app.security

import android.content.Context
import android.net.Uri
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class EncryptedMediaPayload(
    val type: String, // "image" or "video"
    val url: String,
    val keyBase64: String,
    val ivBase64: String,
    val mime: String
)

object EncryptedMediaHelper {

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(90, TimeUnit.SECONDS)
        .build()

    fun parseMediaPayload(text: String): EncryptedMediaPayload? {
        val t = text.trim()
        if (!t.startsWith("{\"jayra_media\"") && !t.contains("\"jayra_media\"")) return null
        return try {
            val obj = JSONObject(t)
            if (obj.optInt("jayra_media", 0) != 1) return null
            val url = obj.optString("url")
            val key = obj.optString("key")
            val iv = obj.optString("iv")
            if (url.isBlank() || key.isBlank() || iv.isBlank()) return null
            EncryptedMediaPayload(
                type = obj.optString("type", "image"),
                url = url,
                keyBase64 = key,
                ivBase64 = iv,
                mime = obj.optString("mime", "image/jpeg")
            )
        } catch (_: Exception) {
            null
        }
    }

    suspend fun encryptAndUpload(
        context: Context,
        uri: Uri,
        isVideo: Boolean
    ): String? = withContext(Dispatchers.IO) {
        try {
            val mime = context.contentResolver.getType(uri) ?: if (isVideo) "video/mp4" else "image/jpeg"
            val plainBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@withContext null
            if (plainBytes.isEmpty()) return@withContext null

            val keyBytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
            val ivBytes = ByteArray(12).also { SecureRandom().nextBytes(it) }

            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(128, ivBytes))
            val encryptedBytes = cipher.doFinal(plainBytes)

            val ext = if (isVideo) "mp4" else "jpg"
            val encName = "jayra_${System.currentTimeMillis()}.enc"
            val body = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart(
                    "file",
                    encName,
                    encryptedBytes.toRequestBody("application/octet-stream".toMediaType())
                )
                .addFormDataPart("expire", "172800")
                .build()

            val req = Request.Builder()
                .url("https://tmpfiles.org/api/v1/upload")
                .post(body)
                .header("Accept", "application/json")
                .header("User-Agent", "Mozilla/5.0")
                .build()

            val rawUrl = client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@withContext null
                val raw = res.body?.string() ?: return@withContext null
                val obj = JSONObject(raw)
                if (obj.optString("status") != "success") return@withContext null
                obj.optJSONObject("data")?.optString("url") ?: return@withContext null
            }

            val directUrl = rawUrl
                .replace("https://tmpfiles.org/", "https://tmpfiles.org/dl/")
                .replace("http://tmpfiles.org/", "https://tmpfiles.org/dl/")

            // Simpan juga copy lokal di cache supaya pengirim langsung lihat tanpa download ulang
            val payload = EncryptedMediaPayload(
                type = if (isVideo) "video" else "image",
                url = directUrl,
                keyBase64 = Base64.encodeToString(keyBytes, Base64.NO_WRAP),
                ivBase64 = Base64.encodeToString(ivBytes, Base64.NO_WRAP),
                mime = mime
            )
            cacheFileForUrl(context, directUrl, ext).apply {
                parentFile?.mkdirs()
                writeBytes(plainBytes)
            }

            JSONObject().apply {
                put("jayra_media", 1)
                put("type", payload.type)
                put("url", payload.url)
                put("key", payload.keyBase64)
                put("iv", payload.ivBase64)
                put("mime", payload.mime)
            }.toString()
        } catch (_: Exception) {
            null
        }
    }

    suspend fun downloadAndDecrypt(
        context: Context,
        payload: EncryptedMediaPayload
    ): File? = withContext(Dispatchers.IO) {
        try {
            val ext = if (payload.type == "video") "mp4" else "jpg"
            val target = cacheFileForUrl(context, payload.url, ext)
            if (target.exists() && target.length() > 0L) return@withContext target

            val req = Request.Builder()
                .url(payload.url)
                .get()
                .header("User-Agent", "Mozilla/5.0")
                .build()

            val encBytes = client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@withContext null
                res.body?.bytes() ?: return@withContext null
            }

            val keyBytes = Base64.decode(payload.keyBase64, Base64.NO_WRAP)
            val ivBytes = Base64.decode(payload.ivBase64, Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(128, ivBytes))
            val plainBytes = cipher.doFinal(encBytes)

            target.parentFile?.mkdirs()
            target.writeBytes(plainBytes)
            target
        } catch (_: Exception) {
            null
        }
    }

    private fun cacheFileForUrl(context: Context, url: String, ext: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(url.toByteArray())
        val hex = digest.joinToString("") { "%02x".format(it) }.take(24)
        return File(File(context.cacheDir, "jayra_media"), "$hex.$ext")
    }
}

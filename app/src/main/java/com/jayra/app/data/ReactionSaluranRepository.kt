package com.jayra.app.data

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Reaction Saluran client (amba-react protocol):
 * 1. GET /api/config to fetch the HMAC `secret`.
 * 2. Serialize the react payload to the exact JSON string that will be sent.
 * 3. Sign `timestamp + payloadString` with HMAC-SHA256 (hex).
 * 4. POST /api/react with X-Timestamp (Unix ms) + X-Signature headers,
 *    sending the signed payload byte-for-byte as the request body.
 *
 * [moshi] and [clock] are injectable for tests. Note: as of the last live
 * probe the amba-react deployment returns 404 DEPLOYMENT_NOT_FOUND; failures
 * are surfaced to the caller as Result.failure with a readable reason.
 */
class ReactionSaluranRepository(
    private val api: ReactionSaluranApiService = ReactionSaluranApiClient.service,
    private val moshi: Moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build(),
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    suspend fun submit(url: String, emojis: String): Result<String> {
        val cleanUrl = url.trim()
        val cleanEmojis = emojis.trim()
        if (cleanUrl.isBlank()) return Result.failure(IllegalArgumentException("Link Saluran WA wajib diisi"))
        if (cleanEmojis.isBlank()) return Result.failure(IllegalArgumentException("Emoji wajib diisi"))

        return try {
            val secret = fetchSecret()
                ?: return Result.failure(IllegalStateException("Konfigurasi API tidak tersedia (secret kosong)"))

            val payload = moshi.adapter(ReactionSaluranRequest::class.java).toJson(
                ReactionSaluranRequest(mode = "1", link = cleanUrl, emoji = cleanEmojis, count = 1)
            )
            val timestamp = clock().toString()
            val signature = ReactionSaluranSigner.sign(secret, timestamp, payload)
            val body = payload.toRequestBody("application/json".toMediaType())

            val response = api.submitReaction(
                contentType = "application/json",
                timestamp = timestamp,
                signature = signature,
                body = body
            )
            val parsed = response.body()
            val serverRejected = parsed?.success == false || parsed?.status == false
            when {
                response.isSuccessful && !serverRejected ->
                    Result.success(parsed?.displayMessage?.takeIf { it.isNotBlank() } ?: "Reaction berhasil dikirim")
                else -> {
                    val reason = parsed?.displayMessage
                        ?: response.errorBody()?.string()?.take(200)?.takeIf { it.isNotBlank() }
                        ?: "Server error ${response.code()}"
                    Result.failure(IllegalStateException(reason))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun fetchSecret(): String? {
        val response = runCatching { api.getConfig() }.getOrNull() ?: return null
        if (!response.isSuccessful) return null
        return response.body()?.secret?.takeIf { it.isNotBlank() }
    }
}

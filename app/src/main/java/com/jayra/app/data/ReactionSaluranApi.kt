package com.jayra.app.data

import com.squareup.moshi.JsonClass
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST
import java.security.SecureRandom

/**
 * Request body for POST /api/react (Reaction Saluran).
 */
@JsonClass(generateAdapter = true)
data class ReactionSaluranRequest(
    val url: String,
    val deviceFingerprint: String,
    val emojis: String,
    val turnstileToken: String
)

/**
 * Response of POST /api/react. The service schema is not published, so all
 * fields are optional and unknown fields are ignored by the Moshi adapter.
 */
@JsonClass(generateAdapter = true)
data class ReactionSaluranResponse(
    val success: Boolean? = null,
    val status: Boolean? = null,
    val message: String? = null,
    val msg: String? = null
) {
    /** Human-readable server message, whichever key the service used. */
    val displayMessage: String? get() = message?.takeIf { it.isNotBlank() } ?: msg
}

interface ReactionSaluranApiService {
    @POST("api/react")
    suspend fun submitReaction(
        @Header("Content-Type") contentType: String,
        @Header("X-Device-Fingerprint") deviceFingerprint: String,
        @Body body: ReactionSaluranRequest
    ): Response<ReactionSaluranResponse>
}

/**
 * Generators for the per-request device fingerprint and dummy Turnstile
 * token expected by the Reaction Saluran endpoint. The same fingerprint
 * value must be sent in the `X-Device-Fingerprint` header and in the
 * `deviceFingerprint` body field.
 */
object ReactionSaluranTokens {
    private val secureRandom = SecureRandom()

    fun randomHex(byteCount: Int): String {
        require(byteCount > 0) { "byteCount must be positive" }
        val bytes = ByteArray(byteCount)
        secureRandom.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    /** 16 random bytes rendered as 32 lowercase hex chars. */
    fun generateDeviceFingerprint(): String = randomHex(16)

    /** Dummy token in HEX.HEX.HEX shape (three random hex segments). */
    fun generateTurnstileToken(): String =
        "${randomHex(20)}.${randomHex(20)}.${randomHex(10)}"
}

object ReactionSaluranApiClient {
    const val BASE_URL = "https://keyyss-react.web.id/"

    val service: ReactionSaluranApiService by lazy {
        NetworkClient.createRetrofit(BASE_URL).create(ReactionSaluranApiService::class.java)
    }
}

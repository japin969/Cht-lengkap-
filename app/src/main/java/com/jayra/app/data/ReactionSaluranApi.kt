package com.jayra.app.data

import com.squareup.moshi.JsonClass
import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * GET https://amba-react-pi.vercel.app/api/config response. The [secret]
 * field is the HMAC key for signing react requests.
 */
@JsonClass(generateAdapter = true)
data class ReactionConfigResponse(
    val secret: String? = null,
    val success: Boolean? = null,
    val message: String? = null
)

/**
 * POST /api/react body: {"mode":"1","link":"...","emoji":"...","count":1}
 */
@JsonClass(generateAdapter = true)
data class ReactionSaluranRequest(
    val mode: String = "1",
    val link: String,
    val emoji: String,
    val count: Int = 1
)

/**
 * POST /api/react response. Schema is not published; all fields optional
 * and unknown fields are ignored by the Moshi adapter.
 */
@JsonClass(generateAdapter = true)
data class ReactionSaluranResponse(
    val success: Boolean? = null,
    val status: Boolean? = null,
    val message: String? = null,
    val msg: String? = null
) {
    val displayMessage: String? get() = message?.takeIf { it.isNotBlank() } ?: msg
}

interface ReactionSaluranApiService {
    @GET("api/config")
    suspend fun getConfig(): Response<ReactionConfigResponse>

    /**
     * [body] must be the exact payload string that was signed (the
     * X-Signature is HMAC-SHA256 of `timestamp + payloadString`).
     */
    @POST("api/react")
    suspend fun submitReaction(
        @Header("Content-Type") contentType: String,
        @Header("X-Timestamp") timestamp: String,
        @Header("X-Signature") signature: String,
        @Body body: RequestBody
    ): Response<ReactionSaluranResponse>
}

/**
 * HMAC-SHA256 signing for the amba-react API:
 * `X-Signature = hex(HMAC-SHA256(secret, timestamp + payloadString))`
 * where timestamp is Unix epoch milliseconds as a decimal string (the same
 * value sent in the X-Timestamp header).
 */
object ReactionSaluranSigner {
    fun hmacSha256Hex(secret: String, data: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        return mac.doFinal(data.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

    fun sign(secret: String, timestampMs: String, payload: String): String =
        hmacSha256Hex(secret, timestampMs + payload)
}

object ReactionSaluranApiClient {
    const val BASE_URL = "https://amba-react-pi.vercel.app/"

    val service: ReactionSaluranApiService by lazy {
        NetworkClient.createRetrofit(BASE_URL).create(ReactionSaluranApiService::class.java)
    }
}

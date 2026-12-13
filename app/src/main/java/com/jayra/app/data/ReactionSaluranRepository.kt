package com.jayra.app.data

/**
 * Repository for the Reaction Saluran feature. Builds one faked device
 * fingerprint + dummy Turnstile token per submit and calls
 * POST https://keyyss-react.web.id/api/react.
 *
 * [fingerprintGenerator] and [tokenGenerator] are injectable for tests;
 * production defaults come from [ReactionSaluranTokens].
 */
class ReactionSaluranRepository(
    private val api: ReactionSaluranApiService = ReactionSaluranApiClient.service,
    private val fingerprintGenerator: () -> String = { ReactionSaluranTokens.generateDeviceFingerprint() },
    private val tokenGenerator: () -> String = { ReactionSaluranTokens.generateTurnstileToken() }
) {
    /**
     * @return success with the server message (or a default success text),
     * or failure with a human-readable reason.
     */
    suspend fun submit(url: String, emojis: String): Result<String> {
        val cleanUrl = url.trim()
        val cleanEmojis = emojis.trim()
        if (cleanUrl.isBlank()) return Result.failure(IllegalArgumentException("Link Saluran WA wajib diisi"))
        if (cleanEmojis.isBlank()) return Result.failure(IllegalArgumentException("Emoji wajib diisi"))

        val fingerprint = fingerprintGenerator()
        val body = ReactionSaluranRequest(
            url = cleanUrl,
            deviceFingerprint = fingerprint,
            emojis = cleanEmojis,
            turnstileToken = tokenGenerator()
        )
        return try {
            val response = api.submitReaction(
                contentType = "application/json",
                deviceFingerprint = fingerprint,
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
}

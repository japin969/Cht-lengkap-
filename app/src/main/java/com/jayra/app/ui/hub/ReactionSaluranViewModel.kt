package com.jayra.app.ui.hub

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

sealed interface ReactionSaluranUiState {
    data object Idle : ReactionSaluranUiState
    data object Loading : ReactionSaluranUiState
    data class Success(val message: String) : ReactionSaluranUiState
    data class Error(val message: String) : ReactionSaluranUiState
}

/**
 * State holder for the Smart Hybrid Reaction Saluran flow:
 * the WebView obtains a Cloudflare Turnstile token, [onTurnstileSuccess]
 * enables the submit button, the screen then runs fetch() inside the
 * WebView, and the result returns through [onApiSuccess] / [onApiError].
 * Turnstile tokens are single-use, so any completed submit attempt
 * (success or error) consumes the token and requires a fresh verification.
 */
class ReactionSaluranViewModel : ViewModel() {

    private val _uiState = MutableStateFlow<ReactionSaluranUiState>(ReactionSaluranUiState.Idle)
    val uiState: StateFlow<ReactionSaluranUiState> = _uiState.asStateFlow()

    private val _canSubmit = MutableStateFlow(false)
    val canSubmit: StateFlow<Boolean> = _canSubmit.asStateFlow()

    private var turnstileToken: String? = null

    /** Called from the JavascriptInterface when Turnstile yields a token. */
    fun onTurnstileSuccess(token: String) {
        if (token.isBlank()) return
        turnstileToken = token
        _canSubmit.value = true
    }

    /**
     * Validates inputs + token and moves to Loading. The screen executes the
     * actual fetch inside the WebView when this returns true.
     */
    fun beginSubmit(url: String, emojis: String): Boolean {
        if (_uiState.value is ReactionSaluranUiState.Loading) return false
        if (url.isBlank() || emojis.isBlank()) {
            _uiState.value = ReactionSaluranUiState.Error("Link Saluran WA dan Emoji wajib diisi")
            return false
        }
        if (turnstileToken.isNullOrBlank()) {
            _uiState.value = ReactionSaluranUiState.Error("Selesaikan verifikasi Turnstile terlebih dahulu")
            return false
        }
        _uiState.value = ReactionSaluranUiState.Loading
        return true
    }

    /** Bridge callback for a resolved fetch() inside the WebView. */
    fun onApiSuccess(dataJson: String) {
        consumeToken()
        parseReactionApiResult(dataJson)
            .onSuccess { message -> _uiState.value = ReactionSaluranUiState.Success(message) }
            .onFailure { error ->
                _uiState.value = ReactionSaluranUiState.Error(formatApiError(error.message))
            }
    }

    /** Bridge callback for a rejected fetch() inside the WebView. */
    fun onApiError(message: String) {
        consumeToken()
        _uiState.value = ReactionSaluranUiState.Error(formatApiError(message))
    }

    /** Ensures the raw API error is shown verbatim as "API Error: …". */
    private fun formatApiError(raw: String?): String {
        val message = raw?.takeIf { it.isNotBlank() } ?: return "API Error: Gagal mengirim reaction. Coba lagi."
        return if (message.startsWith("API Error:")) message else "API Error: $message"
    }

    private fun consumeToken() {
        turnstileToken = null
        _canSubmit.value = false
    }

    /** Clears a shown Success/Error so the snackbar is not repeated on recomposition. */
    fun consumeResult() {
        if (_uiState.value !is ReactionSaluranUiState.Loading) {
            _uiState.value = ReactionSaluranUiState.Idle
        }
    }
}

/**
 * Interprets the JSON the WebView fetch resolved with. A body that parses
 * and does not explicitly report failure counts as success; the server
 * message (message/msg/error) is surfaced when present.
 */
internal fun parseReactionApiResult(dataJson: String): Result<String> {
    val trimmed = dataJson.trim()
    if (trimmed.isEmpty() || trimmed == "null") {
        return Result.success("Reaction berhasil dikirim")
    }
    return runCatching {
        val obj = JSONObject(trimmed)
        val serverMessage = listOf("message", "msg", "error")
            .firstNotNullOfOrNull { key -> obj.optString(key).takeIf { it.isNotBlank() } }
        val rejected = (obj.has("success") && !obj.optBoolean("success", true)) ||
            (obj.has("status") && obj.opt("status") == false)
        if (rejected) {
            throw IllegalStateException(serverMessage ?: "Reaction gagal dikirim")
        }
        serverMessage ?: "Reaction berhasil dikirim"
    }.recoverCatching { error ->
        // Non-object JSON (e.g. a bare string) from a 2xx response still
        // means the fetch itself succeeded.
        if (error is IllegalStateException) throw error
        "Reaction berhasil dikirim"
    }
}

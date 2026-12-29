package com.jayra.app.ui.hub

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

sealed interface ReactionSaluranUiState {
    data object Idle : ReactionSaluranUiState
    data object Loading : ReactionSaluranUiState
    data class Success(val message: String) : ReactionSaluranUiState
    data class Error(val message: String) : ReactionSaluranUiState
}

data class ApiCloudQuotaState(
    val remaining: Int? = null,
    val limit: Int? = null,
    val resetAt: String? = null,
    val lastSyncedAtMs: Long = 0L,
    val lastHttpStatus: Int? = null,
    val lastLatencyMs: Long = 0L,
    val statusLabel: String = "Belum disinkronkan"
)

data class ReactionUserProfile(
    val displayName: String = "Pengguna Jayra",
    val subtitle: String = "Akun lokal",
    val initials: String = "PJ",
    val isSignedIn: Boolean = false
)

data class ApiCloudRunResult(
    val success: Boolean,
    val message: String,
    val httpStatus: Int? = null,
    val latencyMs: Long = 0L,
    val totalEmojis: Int = 0,
    val target: String = "",
    val rawJson: String = "",
    val timestampMs: Long = 0L
)

class ReactionSaluranViewModel : ViewModel() {

    private val _uiState = MutableStateFlow<ReactionSaluranUiState>(ReactionSaluranUiState.Idle)
    val uiState: StateFlow<ReactionSaluranUiState> = _uiState.asStateFlow()

    private val _canSubmit = MutableStateFlow(false)
    val canSubmit: StateFlow<Boolean> = _canSubmit.asStateFlow()

    private var turnstileToken: String? = null

    private val _linkInput = MutableStateFlow("")
    val linkInput: StateFlow<String> = _linkInput.asStateFlow()

    private val _emojiInput = MutableStateFlow("")
    val emojiInput: StateFlow<String> = _emojiInput.asStateFlow()

    private val _isSubmitting = MutableStateFlow(false)
    val isSubmitting: StateFlow<Boolean> = _isSubmitting.asStateFlow()

    private val _quotaState = MutableStateFlow(ApiCloudQuotaState())
    val quotaState: StateFlow<ApiCloudQuotaState> = _quotaState.asStateFlow()

    private val _userProfile = MutableStateFlow(ReactionUserProfile())
    val userProfile: StateFlow<ReactionUserProfile> = _userProfile.asStateFlow()

    private val _lastResult = MutableStateFlow<ApiCloudRunResult?>(null)
    val lastResult: StateFlow<ApiCloudRunResult?> = _lastResult.asStateFlow()

    private val _cooldownUntilMs = MutableStateFlow(0L)
    val cooldownUntilMs: StateFlow<Long> = _cooldownUntilMs.asStateFlow()

    private val _toastEvent = MutableStateFlow<Pair<String, Boolean>?>(null)
    val toastEvent: StateFlow<Pair<String, Boolean>?> = _toastEvent.asStateFlow()

    private var initialized = false

    fun initSession(context: Context) {
        if (initialized) return
        initialized = true
        val appCtx = context.applicationContext
        ReactionWhatsAppScript.clearCookies()
        _quotaState.value = loadCachedQuota(appCtx)
        refreshProfile()
    }

    fun onLinkChange(value: String) {
        _linkInput.value = value
    }

    fun onEmojiChange(value: String) {
        _emojiInput.value = value
    }

    fun showToast(message: String, isError: Boolean = false) {
        _toastEvent.value = message to isError
    }

    fun consumeToast() {
        _toastEvent.value = null
    }

    fun refreshProfile() {
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    val user = FirebaseAuth.getInstance().currentUser
                    if (user == null) {
                        ReactionUserProfile()
                    } else {
                        var name = user.displayName?.takeIf { it.isNotBlank() }
                        val sub = user.email?.takeIf { it.isNotBlank() }
                            ?: user.phoneNumber?.takeIf { it.isNotBlank() }
                            ?: "ID: ${user.uid.take(8)}"
                        runCatching {
                            val snap = Tasks.await(
                                FirebaseFirestore.getInstance()
                                    .collection("users")
                                    .document(user.uid)
                                    .get()
                            )
                            val docName = snap.getString("name")?.takeIf { it.isNotBlank() }
                                ?: snap.getString("username")?.takeIf { it.isNotBlank() }
                            if (docName != null) name = docName
                        }
                        val resolvedName = name ?: "Pengguna Jayra"
                        ReactionUserProfile(
                            displayName = resolvedName,
                            subtitle = sub,
                            initials = computeInitials(resolvedName),
                            isSignedIn = true
                        )
                    }
                }.getOrDefault(ReactionUserProfile())
            }
            _userProfile.value = loaded
        }
    }

    fun resetSession(context: Context) {
        if (_isSubmitting.value) return
        val appCtx = context.applicationContext
        ReactionSaluranEngine.clearAllBrowserAndSessionData(appCtx)
        ReactionSaluranEngine.resetCircuitBreakers()
        runCatching {
            appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().clear().apply()
        }
        _quotaState.value = ApiCloudQuotaState()
        _lastResult.value = null
        _cooldownUntilMs.value = 0L
        _uiState.value = ReactionSaluranUiState.Idle
        showToast("Sesi dan cache kuota API-Cloud direset")
    }

    fun submitReaction(context: Context) {
        if (_isSubmitting.value) return
        val now = System.currentTimeMillis()
        if (now < _cooldownUntilMs.value) {
            val waitSec = ((_cooldownUntilMs.value - now) + 999L) / 1000L
            showToast("Jeda anti-spam aktif (${waitSec}d)", true)
            return
        }
        val cleanLink = ReactionWhatsAppScript.normalizeChannelLink(_linkInput.value)
        if (!ReactionWhatsAppScript.hasPostLink(cleanLink)) {
            showToast("Format link postingan saluran WA tidak valid", true)
            return
        }
        val emojis = ReactionWhatsAppScript.extractEmojis(_emojiInput.value)
        if (emojis.isEmpty()) {
            showToast("Masukkan minimal 1 emoji reaksi", true)
            return
        }
        if (emojis.size > 15) {
            showToast("Maksimal 15 emoji per permintaan", true)
            return
        }

        val appCtx = context.applicationContext
        val limited = emojis.take(15)
        viewModelScope.launch {
            _isSubmitting.value = true
            _uiState.value = ReactionSaluranUiState.Loading
            val t0 = System.currentTimeMillis()
            try {
                val json = ReactionWhatsAppScript.react(cleanLink, limited)
                val latency = (System.currentTimeMillis() - t0).coerceAtLeast(0L)
                val ok = json.optBoolean("status", false)
                val httpStatus = json.optInt("httpStatus", 0).takeIf { it > 0 }
                val retryAfterSec = json.optLong("retryAfterSec", 0L).takeIf { it > 0L }
                val rawPretty = runCatching { json.toString(2) }.getOrDefault(json.toString())

                val quota = parseQuotaFromJson(json)
                val errMsg = json.optString("error").ifBlank { "Gagal mengirim reaction" }
                val isQuotaZero = quota?.remaining == 0 ||
                    (!ok && (errMsg.contains("quota", true) || errMsg.contains("kuota", true) || errMsg.contains("limit", true)))

                val prevQ = _quotaState.value
                val newStatus = when {
                    ok -> "Aktif"
                    httpStatus == 429 || isQuotaZero -> if (isQuotaZero) "Kuota habis" else "Cooldown"
                    else -> "Gangguan"
                }
                val updatedQuota = ApiCloudQuotaState(
                    remaining = quota?.remaining ?: prevQ.remaining,
                    limit = quota?.limit ?: prevQ.limit,
                    resetAt = quota?.resetAt ?: prevQ.resetAt,
                    lastSyncedAtMs = System.currentTimeMillis(),
                    lastHttpStatus = httpStatus,
                    lastLatencyMs = latency,
                    statusLabel = newStatus
                )
                _quotaState.value = updatedQuota
                saveCachedQuota(appCtx, updatedQuota)

                val waitMs = when {
                    retryAfterSec != null -> retryAfterSec * 1000L
                    httpStatus == 429 -> 30_000L
                    else -> ReactionSaluranEngine.MIN_REQUEST_INTERVAL_MS
                }
                _cooldownUntilMs.value = System.currentTimeMillis() + waitMs

                val resultMsg = if (ok) {
                    "Reaction terkirim (${limited.size} emoji)"
                } else {
                    errMsg
                }
                _lastResult.value = ApiCloudRunResult(
                    success = ok,
                    message = resultMsg,
                    httpStatus = httpStatus,
                    latencyMs = latency,
                    totalEmojis = limited.size,
                    target = cleanLink,
                    rawJson = rawPretty,
                    timestampMs = System.currentTimeMillis()
                )
                _uiState.value = if (ok) {
                    ReactionSaluranUiState.Success(resultMsg)
                } else {
                    ReactionSaluranUiState.Error(resultMsg)
                }
                showToast(resultMsg, !ok)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                val msg = e.message?.takeIf { it.isNotBlank() } ?: "Gagal menghubungi API-Cloud"
                _lastResult.value = ApiCloudRunResult(
                    success = false,
                    message = msg,
                    latencyMs = (System.currentTimeMillis() - t0).coerceAtLeast(0L),
                    totalEmojis = limited.size,
                    target = cleanLink,
                    timestampMs = System.currentTimeMillis()
                )
                _uiState.value = ReactionSaluranUiState.Error(msg)
                showToast(msg, true)
            } finally {
                _isSubmitting.value = false
            }
        }
    }

    private fun parseQuotaFromJson(json: JSONObject): ApiCloudQuotaState? {
        val q = json.optJSONObject("result")?.optJSONObject("quota")
            ?: json.optJSONObject("quota")
            ?: return null
        fun readInt(vararg keys: String): Int? = keys.firstNotNullOfOrNull { k ->
            if (!q.has(k) || q.isNull(k)) null
            else when (val v = q.opt(k)) {
                is Number -> v.toInt()
                is String -> v.trim().toIntOrNull()
                else -> null
            }
        }
        fun readStr(vararg keys: String): String? = keys.firstNotNullOfOrNull { k ->
            if (!q.has(k) || q.isNull(k)) null
            else q.optString(k).trim().takeIf { it.isNotBlank() }
        }
        val rem = readInt("remaining", "sisa", "left")
        val lim = readInt("limit", "max", "total")
        val reset = readStr("reset", "resetAt", "reset_at")
        if (rem == null && lim == null && reset == null) return null
        return ApiCloudQuotaState(remaining = rem, limit = lim, resetAt = reset)
    }

    private fun saveCachedQuota(context: Context, q: ApiCloudQuotaState) {
        runCatching {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            if (q.remaining != null) prefs.putInt("remaining", q.remaining) else prefs.remove("remaining")
            if (q.limit != null) prefs.putInt("limit", q.limit) else prefs.remove("limit")
            if (q.resetAt != null) prefs.putString("resetAt", q.resetAt) else prefs.remove("resetAt")
            prefs.putLong("lastSyncedAtMs", q.lastSyncedAtMs)
            if (q.lastHttpStatus != null) prefs.putInt("lastHttpStatus", q.lastHttpStatus) else prefs.remove("lastHttpStatus")
            prefs.putLong("lastLatencyMs", q.lastLatencyMs)
            prefs.putString("statusLabel", q.statusLabel)
            prefs.apply()
        }
    }

    private fun loadCachedQuota(context: Context): ApiCloudQuotaState {
        return runCatching {
            val p = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val synced = p.getLong("lastSyncedAtMs", 0L)
            if (synced == 0L) ApiCloudQuotaState()
            else ApiCloudQuotaState(
                remaining = if (p.contains("remaining")) p.getInt("remaining", 0) else null,
                limit = if (p.contains("limit")) p.getInt("limit", 0) else null,
                resetAt = p.getString("resetAt", null),
                lastSyncedAtMs = synced,
                lastHttpStatus = if (p.contains("lastHttpStatus")) p.getInt("lastHttpStatus", 0) else null,
                lastLatencyMs = p.getLong("lastLatencyMs", 0L),
                statusLabel = p.getString("statusLabel", "Belum disinkronkan") ?: "Belum disinkronkan"
            )
        }.getOrDefault(ApiCloudQuotaState())
    }

    private fun computeInitials(name: String): String {
        val parts = name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        return when {
            parts.isEmpty() -> "PJ"
            parts.size == 1 -> parts[0].take(2).uppercase()
            else -> "${parts[0].first()}${parts[1].first()}".uppercase()
        }
    }

    // Legacy Turnstile bridge callbacks (dipertahankan untuk ReactionTurnstileTest)
    fun onTurnstileSuccess(token: String) {
        if (token.isBlank()) return
        turnstileToken = token
        _canSubmit.value = true
    }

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

    fun onApiSuccess(dataJson: String) {
        consumeToken()
        parseReactionApiResult(dataJson)
            .onSuccess { message -> _uiState.value = ReactionSaluranUiState.Success(message) }
            .onFailure { error ->
                _uiState.value = ReactionSaluranUiState.Error(formatApiError(error.message))
            }
    }

    fun onApiError(message: String) {
        consumeToken()
        _uiState.value = ReactionSaluranUiState.Error(formatApiError(message))
    }

    private fun formatApiError(raw: String?): String {
        val message = raw?.takeIf { it.isNotBlank() } ?: return "API Error: Gagal mengirim reaction. Coba lagi."
        return if (message.startsWith("API Error:")) message else "API Error: $message"
    }

    private fun consumeToken() {
        turnstileToken = null
        _canSubmit.value = false
    }

    fun consumeResult() {
        if (_uiState.value !is ReactionSaluranUiState.Loading) {
            _uiState.value = ReactionSaluranUiState.Idle
        }
    }

    companion object {
        private const val PREFS_NAME = "jayra_reaction_apicloud"
    }
}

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
        if (error is IllegalStateException) throw error
        "Reaction berhasil dikirim"
    }
}

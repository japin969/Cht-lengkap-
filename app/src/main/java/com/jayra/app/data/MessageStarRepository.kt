package com.jayra.app.data

import android.content.Context
import android.content.SharedPreferences
import com.jayra.app.JayraApp
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Persists starred ("Pesan Berbintang") message ids per account + chat.
 * Real local data used by the chat bubble menu and Contact Info.
 */
object MessageStarRepository {
    private const val PREFS = "jayra_message_stars"
    private const val SEPARATOR = "\u001F"

    private val auth: FirebaseAuth? = try { FirebaseAuth.getInstance() } catch (_: Exception) { null }

    private val _stars = MutableStateFlow<Map<String, Set<String>>>(emptyMap())
    val stars: StateFlow<Map<String, Set<String>>> = _stars.asStateFlow()

    private fun uid(): String = auth?.currentUser?.uid ?: "guest"

    private fun prefs(): SharedPreferences? {
        val ctx = JayraApp.appContextOrNull() ?: return null
        return runCatching { ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }.getOrNull()
    }

    private fun key(chatId: String): String = "stars_${uid()}_$chatId"

    fun idsFor(chatId: String): Set<String> {
        val cached = _stars.value[chatId]
        if (cached != null) return cached
        val raw = prefs()?.getString(key(chatId), "") ?: ""
        val parsed = raw.split(SEPARATOR).map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        _stars.value = _stars.value + (chatId to parsed)
        return parsed
    }

    fun isStarred(chatId: String, messageId: String): Boolean =
        messageId.isNotBlank() && idsFor(chatId).contains(messageId)

    fun toggle(chatId: String, messageId: String): Boolean {
        if (chatId.isBlank() || messageId.isBlank()) return false
        val current = idsFor(chatId)
        val next = if (current.contains(messageId)) current - messageId else current + messageId
        _stars.value = _stars.value + (chatId to next)
        prefs()?.edit()?.putString(key(chatId), next.joinToString(SEPARATOR))?.apply()
        return next.contains(messageId)
    }

    fun clearForAccountSwitch() {
        _stars.value = emptyMap()
    }
}

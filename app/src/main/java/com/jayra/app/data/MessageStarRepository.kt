package com.jayra.app.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.jayra.app.JayraApp
import com.jayra.app.di.AppModule
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Starred ("Pesan Berbintang") messages, stored per user in Firestore at
 * `users/{uid}/starred_messages/{messageId}` with fields `chatId`, `messageId`.
 * The owner-only rule keeps each user's stars private to that account.
 * A local SharedPreferences mirror keeps stars available offline.
 */
object MessageStarRepository {
    private const val PREFS = "jayra_message_stars"
    private const val SEPARATOR = "\u001F"
    private const val COLLECTION = "starred_messages"

    private val auth: FirebaseAuth? = try { FirebaseAuth.getInstance() } catch (_: Exception) { null }
    private val firestore: FirebaseFirestore? get() = AppModule.firestore
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _stars = MutableStateFlow<Map<String, Set<String>>>(emptyMap())
    val stars: StateFlow<Map<String, Set<String>>> = _stars.asStateFlow()

    private var listener: ListenerRegistration? = null
    private var listeningUid: String? = null

    private fun uid(): String? = runCatching { auth?.currentUser?.uid }.getOrNull()?.takeIf { it.isNotBlank() }

    private fun prefs(): SharedPreferences? {
        val ctx = JayraApp.appContextOrNull() ?: return null
        return runCatching { ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }.getOrNull()
    }

    private fun key(chatId: String): String = "stars_${uid() ?: "guest"}_$chatId"

    /** Starts the realtime Firestore listener for the signed-in account once. */
    fun start() {
        val current = uid() ?: return
        if (listeningUid == current && listener != null) return
        listener?.remove()
        listeningUid = current
        val db = firestore
        if (db == null) return
        listener = try {
            db.collection("users").document(current).collection(COLLECTION)
                .addSnapshotListener { snapshot, error ->
                    if (error != null || snapshot == null) {
                        Log.e("FirebaseError", error?.message ?: "starred listener failed")
                        return@addSnapshotListener
                    }
                    val grouped = mutableMapOf<String, MutableSet<String>>()
                    snapshot.documents.forEach { doc ->
                        val chatId = doc.getString("chatId").orEmpty()
                        val messageId = doc.getString("messageId")?.takeIf { it.isNotBlank() } ?: doc.id
                        if (chatId.isNotBlank() && messageId.isNotBlank()) {
                            grouped.getOrPut(chatId) { mutableSetOf() }.add(messageId)
                        }
                    }
                    _stars.value = grouped.mapValues { it.value.toSet() }
                }
        } catch (e: Exception) {
            Log.e("FirebaseError", e.message ?: e.toString(), e)
            null
        }
    }

    fun idsFor(chatId: String): Set<String> {
        val cached = _stars.value[chatId]
        if (cached != null) return cached
        if (listeningUid == null) start()
        _stars.value[chatId]?.let { return it }
        val raw = prefs()?.getString(key(chatId), "") ?: ""
        val parsed = raw.split(SEPARATOR).map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        if (parsed.isNotEmpty()) {
            _stars.value = _stars.value + (chatId to parsed)
        }
        return parsed
    }

    fun isStarred(chatId: String, messageId: String): Boolean =
        messageId.isNotBlank() && idsFor(chatId).contains(messageId)

    /** All starred entries, realtime from Firestore (plus local cache). */
    fun allEntries(): List<StarEntry> =
        _stars.value.flatMap { (chatId, ids) -> ids.map { StarEntry(chatId, it) } }

    fun toggle(chatId: String, messageId: String): Boolean {
        if (chatId.isBlank() || messageId.isBlank()) return false
        val current = idsFor(chatId)
        val nowStarred = !current.contains(messageId)
        val next = if (nowStarred) current + messageId else current - messageId
        _stars.value = _stars.value + (chatId to next)
        prefs()?.edit()?.putString(key(chatId), next.joinToString(SEPARATOR))?.apply()
        val currentUid = uid()
        val db = firestore
        if (currentUid != null && db != null) {
            scope.launch {
                runCatching {
                    val doc = db.collection("users").document(currentUid)
                        .collection(COLLECTION).document(messageId)
                    if (nowStarred) {
                        doc.set(
                            mapOf(
                                "messageId" to messageId,
                                "chatId" to chatId,
                                "createdAt" to FieldValue.serverTimestamp()
                            )
                        )
                    } else {
                        doc.delete()
                    }
                }.onFailure {
                    Log.e("FirebaseError", it.message ?: it.toString(), it)
                }
            }
        }
        return nowStarred
    }

    fun clearForAccountSwitch() {
        listener?.remove()
        listener = null
        listeningUid = null
        _stars.value = emptyMap()
    }

    data class StarEntry(val chatId: String, val messageId: String)
}

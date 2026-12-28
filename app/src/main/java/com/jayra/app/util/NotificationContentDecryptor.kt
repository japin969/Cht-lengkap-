package com.jayra.app.util

import android.content.Context
import android.util.Log
import com.jayra.app.data.ChatRepository
import com.jayra.app.security.JayraSignalManager
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * Background-safe decryption of incoming chat messages before they are shown
 * in a notification.
 *
 * Contract:
 * - Returns a [DecryptedMessage] with real plaintext when it can be decrypted.
 * - Returns null when the vault is locked, the sender key is unavailable, the
 *   ciphertext is malformed, or the server cannot confirm the message. The
 *   caller MUST then show a non-sensitive generic notification — never the
 *   ciphertext and never a raw exception.
 * - Never logs plaintext.
 */
data class DecryptedMessage(
    val text: String,
    val senderName: String?,
    val hasMedia: Boolean
)

object NotificationContentDecryptor {

    private const val TAG = "JayraNotifDecrypt"
    private const val FIRESTORE_TIMEOUT_SECONDS = 5L

    /**
     * Resolves the plaintext for an incoming message identified by its Firestore
     * document id. Strategy (in order):
     * 1. Local Room inbox already holds the ciphertext + key -> decrypt (fast,
     *    no network, works when the app was killed but a previous sync ran).
     * 2. Firestore -> read the ciphertext envelope, decrypt with Signal.
     * 3. Fall back to the FCM text only if it is not ciphertext-looking and
     *    carries no signal markers (legacy/simple server), and is not empty.
     */
    suspend fun resolveIncomingMessage(
        appContext: Context,
        myUid: String,
        senderUid: String,
        messageId: String,
        fcmText: String
    ): DecryptedMessage? = withContext(Dispatchers.IO) {
        val uid = myUid
        if (uid.isBlank() || senderUid.isBlank() || messageId.isBlank()) return@withContext null

        // 1) Local cache: the message may already have been decrypted by a
        //    background sync before the process was killed.
        val cached = try {
            ChatRepository.currentForUid(appContext, uid)?.getMessagesByRemoteId(messageId)
        } catch (e: Exception) {
            Log.d(TAG, "Cache lookup gagal: ${e.message}")
            null
        }?.firstOrNull()
        val fromCache = cached?.let {
            if (it.text.isNotBlank() && !it.text.startsWith("[Pesan")) {
                DecryptedMessage(
                    text = it.text,
                    senderName = it.senderName,
                    hasMedia = EncryptedMediaHelper.parseMediaPayload(it.text) != null
                )
            } else null
        }
        if (fromCache != null) return@withContext fromCache

        // 2) Firestore: read the ciphertext envelope and decrypt it.
        val firestore = try {
            com.jayra.app.di.AppModule.firestore
        } catch (e: Exception) {
            null
        }
        if (firestore != null) {
            val snap = try {
                withTimeoutOrNull(FIRESTORE_TIMEOUT_SECONDS * 1000L) {
                    firestore.collection("chats").document(chatIdFor(appContext, uid, senderUid, messageId))
                        .collection("messages").document(messageId).get(Source.SERVER)
                        .await()
                }
            } catch (e: Exception) {
                Log.w(TAG, "Firestore read gagal: ${e.message}")
                null
            }
            if (snap != null && snap.exists()) {
                val decrypted = decryptDocument(snap, appContext, uid, senderUid)
                if (decrypted != null) {
                    return@withContext DecryptedMessage(
                        text = decrypted,
                        senderName = snap.getString("senderName")?.takeIf { it.isNotBlank() },
                        hasMedia = EncryptedMediaHelper.parseMediaPayload(decrypted) != null
                    )
                }
            }
        }

        // 3) Last resort: FCM text only if it is plain text (no Signal markers).
        //    Server-enqueued ciphertext must never be shown as notification text.
        val looksLikeCiphertext = fcmText.startsWith("signal:") ||
            fcmText.startsWith("[Pesan") ||
            fcmText.contains("cipherText") ||
            fcmText.length > 4000 && fcmText.any { it.code > 127 && !it.isWhitespace() }
        if (!looksLikeCiphertext && fcmText.isNotBlank()) {
            return@withContext DecryptedMessage(
                text = fcmText,
                senderName = null,
                hasMedia = EncryptedMediaHelper.parseMediaPayload(fcmText) != null
            )
        }
        Log.w(TAG, "Tidak dapat mendekripsi pesan $messageId dari $senderUid")
        null
    }

    private fun chatIdFor(appContext: Context, myUid: String, senderUid: String, messageId: String): String {
        // Chat ids in this app are canonical (`dm_<sorted uids>`); the message
        // document itself is authoritative, so ask the repository to resolve it
        // when possible, and fall back to the deterministic DM id.
        val repo = runCatching { ChatRepository.currentForUid(appContext, myUid) }.getOrNull()
        val resolved = repo?.resolveChatIdForMessage(myUid, senderUid, messageId)
        if (!resolved.isNullOrBlank()) return resolved
        return listOf(myUid, senderUid).sorted().joinToString("_", prefix = "dm_")
    }

    private suspend fun decryptDocument(
        snap: DocumentSnapshot,
        appContext: Context,
        myUid: String,
        senderUid: String
    ): String? {
        val iv = snap.getString("iv").orEmpty()
        val cipher = snap.getString("cipherText")?.takeIf { it.isNotBlank() }
            ?: snap.getString("text")?.takeIf { it.isNotBlank() }
            ?: return null
        if (!iv.startsWith("signal:")) {
            // Not Signal (e.g. same-device account / legacy). Try the app
            // local key only when this device owns the message; for remote
            // senders that path is not authentic, so treat as locked.
            return null
        }
        val type = iv.removePrefix("signal:").toIntOrNull() ?: return null
        return try {
            JayraSignalManager.decryptFromUser(
                context = appContext,
                myUid = myUid,
                senderUid = senderUid,
                cipherBase64 = cipher,
                signalType = type,
                firestore = FirebaseFirestore.getInstance(
                    appContext.getString(com.jayra.app.R.string.firestore_database_id)
                )
            )
        } catch (e: Exception) {
            Log.d(TAG, "Decrypt background gagal: ${e.message}")
            null
        }
    }
}

private suspend fun <T> withTimeoutOrNull(timeoutMs: Long, block: suspend () -> T): T? {
    return try {
        withTimeout(timeoutMs) { block() }
    } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
        null
    }
}
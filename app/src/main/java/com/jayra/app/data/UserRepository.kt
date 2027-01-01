package com.jayra.app.data

import android.util.Log

import android.content.Context
import com.jayra.app.JayraApp
import com.jayra.app.model.NotificationSettings
import com.jayra.app.model.PrivacySettings
import com.jayra.app.model.User
import com.jayra.app.security.EncryptionHelper
import com.google.firebase.auth.FirebaseAuth
import com.google.android.gms.tasks.Tasks
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class UserRepository(
    private val firestore: FirebaseFirestore? = com.jayra.app.di.AppModule.firestore,
    private val auth: FirebaseAuth? = try { FirebaseAuth.getInstance() } catch (_: Exception) { null }
) {
    val currentUserId: String
        get() = auth?.currentUser?.uid ?: "user_telegram_me"

    private val _currentUser = MutableStateFlow(
        User(
            id = "",
            disappearingDuration = "Mati",
            isAppLockEnabled = true,
            language = "Indonesia"
        )
    )

    private val _privacySettings = MutableStateFlow(
        PrivacySettings(
            isAppLockEnabled = true,
            phoneNumberPrivacy = "Semua Orang",
            lastSeenPrivacy = "Kontak Saya",
            profilePhotoPrivacy = "Semua Orang",
            disappearingDuration = "Mati",
            isTwoStepVerificationEnabled = true,
            activeDevicesCount = 3
        )
    )

    private val _notificationSettings = MutableStateFlow(
        NotificationSettings(
            isPrivateChatNotificationsEnabled = true,
            isGroupNotificationsEnabled = true,
            isChannelNotificationsEnabled = true,
            sound = "Default",
            vibrate = "Default",
            isPriorityMessageEnabled = true,
            isDeletedMessageNoticeEnabled = false,
            isMessagePreviewEnabled = true
        )
    )

    private val _appTheme = MutableStateFlow("System")

    fun syncAuthenticatedUser(
        uid: String,
        email: String = "",
        username: String = "",
        name: String = "",
        phoneNumber: String = "",
        jayraId: String = ""
    ) {
        if (uid.isBlank()) return
        _currentUser.update { current ->
            val sameUser = current.id == uid
            val cleanUsername = username.trim().removePrefix("@").lowercase()
                .ifBlank { if (sameUser) current.username else "" }
                .ifBlank { if (email.isNotBlank()) deriveUsernameFromEmail(email) else "" }
            val cleanName = name.trim()
                .ifBlank { if (sameUser) current.name else "" }
                .ifBlank { cleanUsername }
            val cleanPhone = phoneNumber.trim()
                .ifBlank { if (sameUser) current.phoneNumber else "" }
            val cleanJayraId = jayraId.trim()
                .ifBlank { if (sameUser) current.telegramId else "" }
                .ifBlank { deriveJayraId(uid) }
            current.copy(
                id = uid,
                username = cleanUsername,
                name = cleanName,
                phoneNumber = cleanPhone,
                telegramId = cleanJayraId,
                bio = if (sameUser) current.bio else "",
                avatarUrl = if (sameUser) current.avatarUrl else ""
            )
        }
    }

    // Profile prefs are namespaced per account (`<base>_<uid>`) so one account's
    // name/username/phone never leaks into another after a switch. The legacy
    // global keys remain as a read fallback for installs predating scoping.
    private fun sessionKey(base: String, uid: String) = "${base}_$uid"

    private fun readSessionPref(appCtx: Context, base: String, uid: String): String? =
        EncryptionHelper.getEncryptedPref(appCtx, sessionKey(base, uid))
            ?: EncryptionHelper.getEncryptedPref(appCtx, base)

    suspend fun hydrateSessionFromPrefs(context: Context) = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val firebaseUser = auth?.currentUser
        val uid = firebaseUser?.uid
            ?: EncryptionHelper.getEncryptedPref(appCtx, KEY_SESSION_UID)
            ?: return@withContext
        if (uid.isBlank() || uid == "user_telegram_me") return@withContext
        val storedEmail = readSessionPref(appCtx, KEY_SESSION_EMAIL, uid).orEmpty()
        val email = firebaseUser?.email?.takeIf { it.isNotBlank() } ?: storedEmail
        val username = readSessionPref(appCtx, KEY_SESSION_USERNAME, uid).orEmpty()
        val name = readSessionPref(appCtx, KEY_SESSION_NAME, uid)
            ?: firebaseUser?.displayName.orEmpty()
        val phone = readSessionPref(appCtx, KEY_SESSION_PHONE, uid).orEmpty()
        val jayraId = readSessionPref(appCtx, KEY_SESSION_JAYRA_ID, uid).orEmpty()
        syncAuthenticatedUser(
            uid = uid,
            email = email,
            username = username,
            name = name,
            phoneNumber = phone,
            jayraId = jayraId
        )
    }

    fun clearAuthenticatedSession() {
        _currentUser.value = User(
            disappearingDuration = "Mati",
            isAppLockEnabled = true,
            language = "Indonesia"
        )
    }

    fun getUserProfile(): Flow<User> = callbackFlow {
        val firebaseUser = auth?.currentUser
        val targetUid = firebaseUser?.uid ?: currentUserId

        if (firebaseUser != null && _currentUser.value.id != firebaseUser.uid) {
            val fallbackEmail = firebaseUser.email.orEmpty()
            val fallbackUsername = if (fallbackEmail.isNotBlank()) deriveUsernameFromEmail(fallbackEmail) else ""
            val fallbackName = firebaseUser.displayName?.takeIf { it.isNotBlank() } ?: fallbackUsername
            _currentUser.update {
                it.copy(
                    id = firebaseUser.uid,
                    username = fallbackUsername,
                    name = fallbackName,
                    telegramId = deriveJayraId(firebaseUser.uid)
                )
            }
        }

        val localJob = launch {
            _currentUser.collect { user ->
                trySend(user)
            }
        }

        val listener = if (firestore != null && targetUid != "user_telegram_me") {
            firestore.collection("users").document(targetUid)
                .addSnapshotListener { snapshot, error ->
                    if (error != null || snapshot == null || !snapshot.exists()) {
                        return@addSnapshotListener
                    }
                    val remote = runCatching { snapshot.toObject(User::class.java) }
                        .onFailure { Log.e("FirebaseError", it.message ?: it.toString(), it) }
                        .getOrNull() ?: return@addSnapshotListener
                    _currentUser.update { cached ->
                        val sameUser = cached.id == snapshot.id
                        val resolvedUsername = remote.username.trim().removePrefix("@").lowercase()
                            .ifBlank { if (sameUser) cached.username else "" }
                            .ifBlank {
                                val email = firebaseUser?.email.orEmpty()
                                if (email.isNotBlank()) deriveUsernameFromEmail(email) else ""
                            }
                        val resolvedName = remote.name.trim()
                            .ifBlank { if (sameUser) cached.name else "" }
                            .ifBlank { firebaseUser?.displayName?.takeIf { it.isNotBlank() }.orEmpty() }
                            .ifBlank { resolvedUsername }
                        val resolvedPhone = remote.phoneNumber.trim()
                            .ifBlank { if (sameUser) cached.phoneNumber else "" }
                        val resolvedJayraId = remote.telegramId.trim()
                            .ifBlank { if (sameUser) cached.telegramId else "" }
                            .ifBlank { deriveJayraId(snapshot.id) }

                        remote.copy(
                            id = snapshot.id,
                            username = resolvedUsername,
                            name = resolvedName,
                            phoneNumber = resolvedPhone,
                            telegramId = resolvedJayraId,
                            isAppLockEnabled = cached.isAppLockEnabled,
                            language = remote.language.ifBlank { cached.language }
                        )
                    }
                }
        } else {
            null
        }

        awaitClose {
            localJob.cancel()
            listener?.remove()
        }
    }

    companion object {
        private const val KEY_SESSION_UID = "auth_session_uid"

        // (Public profile snapshot lives at top level of this file.)
        private const val KEY_SESSION_USERNAME = "auth_session_username"
        private const val KEY_SESSION_NAME = "auth_session_name"
        private const val KEY_SESSION_PHONE = "auth_session_phone"
        private const val KEY_SESSION_JAYRA_ID = "auth_session_jayra_id"
        private const val KEY_SESSION_EMAIL = "auth_session_email"

        fun deriveJayraId(uid: String): String {
            if (uid.isBlank() || uid == "user_telegram_me") return ""
            return try {
                val digest = MessageDigest.getInstance("SHA-256").digest(uid.toByteArray(Charsets.UTF_8))
                val raw = ((digest[0].toLong() and 0xFFL) shl 24) or
                    ((digest[1].toLong() and 0xFFL) shl 16) or
                    ((digest[2].toLong() and 0xFFL) shl 8) or
                    (digest[3].toLong() and 0xFFL)
                val eightDigits = (raw % 90_000_000L) + 10_000_000L
                eightDigits.toString()
            } catch (_: Exception) {
                val positive = (uid.hashCode().toLong() and 0x7FFFFFFFL) % 90_000_000L + 10_000_000L
                positive.toString()
            }
        }

        fun deriveUsernameFromEmail(email: String): String {
            val prefix = email.substringBefore("@").lowercase()
                .replace(Regex("[^a-z0-9_.]"), "")
                .take(32)
            return if (prefix.length >= 3) prefix else "jayra_${prefix.ifBlank { "user" }}".take(32)
        }
    }

    /**
     * Watches another user's public profile document in realtime so display
     * name, bio and birthday changes show up without reopening the screen.
     */
    fun observePublicProfile(uid: String): Flow<PublicProfile?> = callbackFlow {
        if (uid.isBlank() || uid == "user_telegram_me") {
            trySend(null)
            awaitClose { }
            return@callbackFlow
        }
        val db = firestore
        if (db == null) {
            trySend(null)
            awaitClose { }
            return@callbackFlow
        }
        val listener = db.collection("users").document(uid)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null || !snapshot.exists()) {
                    trySend(null)
                    return@addSnapshotListener
                }
                val data = snapshot.data ?: emptyMap()
                val displayName = (data["name"] as? String).orEmpty().trim()
                val username = (data["username"] as? String).orEmpty().trim().removePrefix("@")
                val bio = (data["bio"] as? String).orEmpty()
                val birthdayMillis = (data["birthdayMillis"] as? Number)?.toLong() ?: 0L
                val birthdayPrivacy = (data["birthdayPrivacy"] as? String)
                    ?.takeIf { it.isNotBlank() } ?: "Kontak Saya"
                val avatarUrl = (data["avatarUrl"] as? String).orEmpty()
                val jayraId = (data["telegramId"] as? String)
                    ?.takeIf { it.isNotBlank() } ?: deriveJayraId(uid)
                trySend(
                    PublicProfile(
                        uid = uid,
                        displayName = displayName.ifBlank { username },
                        username = username,
                        bio = bio,
                        birthdayMillis = birthdayMillis,
                        birthdayPrivacy = birthdayPrivacy,
                        avatarUrl = avatarUrl,
                        jayraId = jayraId
                    )
                )
            }
        awaitClose { listener.remove() }
    }

    /** Updates only the `name` field of the signed-in user's profile. */
    suspend fun updateDisplayName(rawName: String): Boolean {
        val cleanName = rawName.trim().replace(Regex("\\s+"), " ").take(80)
        if (cleanName.isEmpty()) return false
        val uid = currentUserId
        val db = firestore
        if (uid == "user_telegram_me" || db == null || auth?.currentUser == null) {
            _currentUser.update { it.copy(name = cleanName) }
            return true
        }
        val ok = runCatching {
            withContext(Dispatchers.IO) {
                Tasks.await(
                    db.collection("users").document(uid).update(
                        mapOf(
                            "name" to cleanName,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                )
            }
        }.onFailure { Log.e("FirebaseError", it.message ?: it.toString(), it) }.isSuccess
        if (!ok) return false
        _currentUser.update { it.copy(name = cleanName) }
        runCatching { com.jayra.app.di.AppModule.chatRepository.setMyDisplayName(uid, cleanName) }
        // Keep participantProfiles fallback in DM chat docs fresh for other devices.
        runCatching {
            withContext(Dispatchers.IO) {
                val chatDocs = Tasks.await(
                    db.collection("chats").whereArrayContains("participants", uid).get()
                )
                val batch = db.batch()
                var count = 0
                for (doc in chatDocs.documents) {
                    if (doc.getBoolean("isGroup") == true) continue
                    batch.set(
                        doc.reference,
                        mapOf("participantProfiles" to mapOf(uid to mapOf("name" to cleanName))),
                        com.google.firebase.firestore.SetOptions.merge()
                    )
                    count++
                    if (count >= 450) break
                }
                if (count > 0) Tasks.await(batch.commit())
            }
        }.onFailure { Log.w("UserRepo", "batch participantProfiles update gagal: ${it.message}") }
        JayraApp.appContextOrNull()?.let { ctx ->
            withContext(Dispatchers.IO) {
                EncryptionHelper.saveEncryptedPref(ctx, sessionKey(KEY_SESSION_NAME, uid), cleanName)
            }
        }
        runCatching {
            auth?.currentUser?.let { user ->
                val profile = com.google.firebase.auth.UserProfileChangeRequest.Builder()
                    .setDisplayName(cleanName)
                    .build()
                user.updateProfile(profile)
            }
        }
        return true
    }

    /** Updates only the `bio` field of the signed-in user's profile. */
    suspend fun updateBio(rawBio: String): Boolean {
        val cleanBio = rawBio.trim().take(300)
        val uid = currentUserId
        val db = firestore
        if (uid != "user_telegram_me" && db != null && auth?.currentUser != null) {
            val ok = runCatching {
                withContext(Dispatchers.IO) {
                    Tasks.await(
                        db.collection("users").document(uid).update(
                            mapOf(
                                "bio" to cleanBio,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    )
                }
            }.onFailure { Log.e("FirebaseError", it.message ?: it.toString(), it) }.isSuccess
            if (!ok) return false
        }
        _currentUser.update { it.copy(bio = cleanBio) }
        return true
    }

    /** Updates only the birthday fields of the signed-in user's profile. */
    suspend fun updateBirthday(birthdayMillis: Long?, privacy: String): Boolean {
        val cleanPrivacy = when (privacy) {
            "Semua Orang", "Kontak Saya", "Hanya Saya" -> privacy
            else -> "Kontak Saya"
        }
        val millis = birthdayMillis?.takeIf { it > 0L } ?: 0L
        val uid = currentUserId
        val db = firestore
        if (uid != "user_telegram_me" && db != null && auth?.currentUser != null) {
            val ok = runCatching {
                withContext(Dispatchers.IO) {
                    Tasks.await(
                        db.collection("users").document(uid).update(
                            mapOf(
                                "birthdayMillis" to millis,
                                "birthdayPrivacy" to cleanPrivacy,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    )
                }
            }.onFailure { Log.e("FirebaseError", it.message ?: it.toString(), it) }.isSuccess
            if (!ok) return false
        }
        _currentUser.update { it.copy(birthdayMillis = millis, birthdayPrivacy = cleanPrivacy) }
        return true
    }

    fun getPrivacySettings(): Flow<PrivacySettings> = _privacySettings.asStateFlow()

    fun getNotificationSettings(): Flow<NotificationSettings> = _notificationSettings.asStateFlow()

    fun getAppTheme(): Flow<String> = _appTheme.asStateFlow()

    suspend fun updateProfile(name: String, bio: String, username: String) {
        // Username (and Jayra ID) are immutable once set; only name + bio are editable.
        val cleanUsername = _currentUser.value.username.trim().removePrefix("@").lowercase().take(64)
            .ifBlank { username.trim().removePrefix("@").lowercase().take(64) }
        val cleanName = name.trim().ifBlank { cleanUsername }.take(100)
        val cleanBio = bio.trim().take(300)
        _currentUser.update {
            it.copy(name = cleanName, bio = cleanBio, username = cleanUsername)
        }
        JayraApp.appContextOrNull()?.let { ctx ->
            withContext(Dispatchers.IO) {
                if (cleanUsername.isNotEmpty()) {
                    EncryptionHelper.saveEncryptedPref(ctx, sessionKey(KEY_SESSION_USERNAME, currentUserId), cleanUsername)
                }
                if (cleanName.isNotEmpty()) {
                    EncryptionHelper.saveEncryptedPref(ctx, sessionKey(KEY_SESSION_NAME, currentUserId), cleanName)
                }
            }
        }
        if (currentUserId != "user_telegram_me") {
            try {
                firestore?.collection("users")?.document(currentUserId)?.update(
                    mapOf(
                        "name" to cleanName,
                        "bio" to cleanBio,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } catch (e: Exception) { Log.e("FirebaseError", e.message ?: e.toString(), e) }
        }
    }

    suspend fun updateAvatar(photoUrl: String) {
        _currentUser.update { it.copy(avatarUrl = photoUrl) }
        try {
            firestore?.collection("users")?.document(currentUserId)?.update("avatarUrl", photoUrl)
        } catch (e: Exception) { Log.e("FirebaseError", e.message ?: e.toString(), e) }
    }

    fun setAppLock(enabled: Boolean) {
        _currentUser.update { it.copy(isAppLockEnabled = enabled) }
        _privacySettings.update { it.copy(isAppLockEnabled = enabled) }
    }

    fun updatePhoneNumberPrivacy(privacy: String) {
        _privacySettings.update { it.copy(phoneNumberPrivacy = privacy) }
    }

    fun updateLastSeenPrivacy(privacy: String) {
        _privacySettings.update { it.copy(lastSeenPrivacy = privacy) }
    }

    fun updateProfilePhotoPrivacy(privacy: String) {
        _privacySettings.update { it.copy(profilePhotoPrivacy = privacy) }
    }

    suspend fun updateDisappearingDuration(duration: String) {
        _currentUser.update { it.copy(disappearingDuration = duration) }
        _privacySettings.update { it.copy(disappearingDuration = duration) }
        try {
            firestore?.collection("users")?.document(currentUserId)?.update("disappearingDuration", duration)
        } catch (e: Exception) { Log.e("FirebaseError", e.message ?: e.toString(), e) }
    }

    fun updateLanguage(language: String) {
        _currentUser.update { it.copy(language = language) }
    }

    fun updateAppTheme(theme: String) {
        _appTheme.update { theme }
    }

    fun updatePrivateNotifications(enabled: Boolean) {
        _notificationSettings.update { it.copy(isPrivateChatNotificationsEnabled = enabled) }
    }

    fun updateGroupNotifications(enabled: Boolean) {
        _notificationSettings.update { it.copy(isGroupNotificationsEnabled = enabled) }
    }

    fun updateChannelNotifications(enabled: Boolean) {
        _notificationSettings.update { it.copy(isChannelNotificationsEnabled = enabled) }
    }

    fun updateSound(sound: String) {
        _notificationSettings.update { it.copy(sound = sound) }
    }

    fun updateVibrate(vibrate: String) {
        _notificationSettings.update { it.copy(vibrate = vibrate) }
    }

    fun updatePriorityMessage(enabled: Boolean) {
        _notificationSettings.update { it.copy(isPriorityMessageEnabled = enabled) }
    }

    fun updateDeletedNotice(enabled: Boolean) {
        _notificationSettings.update { it.copy(isDeletedMessageNoticeEnabled = enabled) }
    }

    fun updateMessagePreview(enabled: Boolean) {
        _notificationSettings.update { it.copy(isMessagePreviewEnabled = enabled) }
    }
}


/** Public profile snapshot of another Jayra user (read-only fields). */
data class PublicProfile(
    val uid: String = "",
    val displayName: String = "",
    val username: String = "",
    val bio: String = "",
    val birthdayMillis: Long = 0L,
    val birthdayPrivacy: String = "Kontak Saya",
    val avatarUrl: String = "",
    val jayraId: String = ""
)

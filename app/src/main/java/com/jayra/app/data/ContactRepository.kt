package com.jayra.app.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import android.widget.Toast
import com.jayra.app.di.AppModule
import com.jayra.app.model.Contact
import com.jayra.app.model.User
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class ContactRepository(
    private val firestore: FirebaseFirestore? = AppModule.firestore,
    private val auth: FirebaseAuth? = try { FirebaseAuth.getInstance() } catch (_: Exception) { null }
) {
    val currentUserId: String
        get() = auth?.currentUser?.uid ?: "user_telegram_me"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Backward compatibility contacts for ChatRoom and ContactInfo
    private val _contacts = MutableStateFlow<Map<String, Contact>>(emptyMap())

    // Full User Contacts list for ContactsScreen
    private val _userContacts = MutableStateFlow<List<User>>(emptyList())

    private fun prefs(): SharedPreferences? {
        val ctx = com.jayra.app.JayraApp.appContextOrNull() ?: return null
        return runCatching {
            ctx.getSharedPreferences("jayra_contact_prefs", Context.MODE_PRIVATE)
        }.getOrNull()
    }

    private fun prefKey(contactId: String, field: String): String {
        // Normalize peer-uid and dm_... identifiers to one canonical key so
        // notifications, chat room and Contact Info read the same settings.
        val resolved = runCatching {
            AppModule.chatRepository.resolveCanonicalChatId(contactId)
        }.getOrDefault(contactId)
        return "c_${currentUserId}_${resolved}_$field"
    }

    private fun readPrefString(contactId: String, field: String): String? =
        prefs()?.getString(prefKey(contactId, field), null)

    private fun readPrefBool(contactId: String, field: String, default: Boolean): Boolean =
        prefs()?.getBoolean(prefKey(contactId, field), default) ?: default

    private fun applyPrefs(base: Contact): Contact {
        val id = base.id
        if (id.isBlank()) return base
        val alias = readPrefString(id, "name")?.takeIf { it.isNotBlank() }
        return base.copy(
            name = alias ?: base.name,
            hasLocalAlias = !alias.isNullOrBlank(),
            phone = "",
            wallpaper = readPrefString(id, "wallpaper") ?: base.wallpaper,
            wallpaperFit = readPrefBool(id, "wallpaper_fit", base.wallpaperFit),
            sound = (readPrefString(id, "sound") ?: base.sound).let { if (it == "Senyap") "Senyap" else "Default" },
            disappearingDuration = readPrefString(id, "disappearing") ?: base.disappearingDuration,
            screenCaptureBlocker = readPrefBool(id, "screen_capture", base.screenCaptureBlocker),
            saveToCamera = readPrefBool(id, "save_camera", base.saveToCamera),
            isMuted = runCatching { AppModule.chatRepository.isChatMuted(id) }
                .getOrDefault(readPrefBool(id, "muted", base.isMuted))
        )
    }

    private fun updateContactState(contactId: String, transform: (Contact) -> Contact) {
        if (contactId.isBlank()) return
        _contacts.update { map ->
            val current = map[contactId] ?: applyPrefs(getContactByIdInternal(contactId))
            map + (contactId to transform(current))
        }
    }

    private fun writePrefString(contactId: String, field: String, value: String) {
        prefs()?.edit()?.putString(prefKey(contactId, field), value)?.apply()
    }

    private fun writePrefBool(contactId: String, field: String, value: Boolean) {
        prefs()?.edit()?.putBoolean(prefKey(contactId, field), value)?.apply()
    }

    private fun syncFirestoreContact(contactId: String, fields: Map<String, Any>) {
        val uid = auth?.currentUser?.uid ?: return
        val db = firestore ?: return
        runCatching {
            db.collection("users").document(uid)
                .collection("contacts").document(contactId)
                .set(fields, SetOptions.merge())
        }.onFailure { Log.e("FirebaseError", it.message ?: it.toString(), it) }
    }

    /**
     * Clears cached contacts of the previous account after a switch.
     */
    fun resetForAccountSwitch() {
        _contacts.value = emptyMap()
        _userContacts.value = emptyList()
    }

    fun getContacts(): Flow<List<User>> = callbackFlow {
        val uid = auth?.currentUser?.uid
        if (firestore != null && !uid.isNullOrBlank()) {
            // Realtime profile listeners keep contact names/bios in sync with
            // edits made on the other user's device (no stale contact cache).
            val profileListeners = mutableMapOf<String, com.google.firebase.firestore.ListenerRegistration>()
            fun updateContactFromProfile(contactId: String, profile: Map<String, Any?>) {
                val newName = (profile["name"] as? String)?.trim().orEmpty()
                    .ifBlank { (profile["username"] as? String)?.trim().orEmpty() }
                val newAvatar = (profile["avatarUrl"] as? String).orEmpty()
                val newBio = (profile["bio"] as? String).orEmpty()
                if (newName.isBlank() && newAvatar.isBlank() && newBio.isBlank()) return
                val updated = _userContacts.value.map { user ->
                    if (user.id != contactId) user else user.copy(
                        name = newName.ifBlank { user.name },
                        avatarUrl = newAvatar.ifBlank { user.avatarUrl },
                        bio = newBio.ifBlank { user.bio }
                    )
                }
                _userContacts.value = updated
                trySend(updated)
                updateContactState(contactId) {
                    it.copy(
                        name = newName.ifBlank { it.name },
                        avatarUrl = newAvatar.ifBlank { it.avatarUrl },
                        bio = newBio.ifBlank { it.bio }
                    )
                }
            }
            val listener = firestore.collection("users")
                .document(uid)
                .collection("contacts")
                .addSnapshotListener { snapshot, error ->
                    if (error != null || snapshot == null) {
                        trySend(_userContacts.value)
                        return@addSnapshotListener
                    }
                    val remote = snapshot.documents.mapNotNull { doc ->
                        runCatching { doc.toObject(User::class.java) }
                            .onFailure { Log.e("FirebaseError", it.message ?: it.toString(), it) }
                            .getOrNull()?.copy(id = doc.id)
                    }
                    _userContacts.value = remote
                    trySend(remote)
                    val db = firestore ?: return@addSnapshotListener
                    remote.forEach { contact ->
                        val cid = contact.id
                        if (cid.isNotBlank() && cid != uid && !profileListeners.containsKey(cid)) {
                            val reg = db.collection("users").document(cid)
                                .addSnapshotListener { userSnap, userErr ->
                                    if (userErr != null || userSnap == null || !userSnap.exists()) return@addSnapshotListener
                                    updateContactFromProfile(cid, userSnap.data.orEmpty())
                                }
                            if (reg != null) profileListeners[cid] = reg
                        }
                    }
                }
            awaitClose {
                listener.remove()
                profileListeners.values.forEach { runCatching { it.remove() } }
                profileListeners.clear()
            }
        } else {
            val job = launch {
                _userContacts.collect { list -> trySend(list) }
            }
            awaitClose { job.cancel() }
        }
    }

    suspend fun findUserByJayraId(rawId: String): Result<User> {
        val cleanId = rawId.trim()
        if (cleanId.isBlank()) {
            return Result.failure(IllegalArgumentException("Masukkan 8 digit Jayra ID."))
        }
        val db = firestore ?: return Result.failure(IllegalStateException("Firestore tidak tersedia."))
        val myUid = currentUserId
        return try {
            val idDoc = com.google.android.gms.tasks.Tasks.await(
                db.collection("jayra_ids").document(cleanId).get()
            )
            val targetUid = if (idDoc.exists()) {
                idDoc.getString("uid").orEmpty()
            } else {
                val byTelegramId = com.google.android.gms.tasks.Tasks.await(
                    db.collection("users").whereEqualTo("telegramId", cleanId).limit(1).get()
                )
                byTelegramId.documents.firstOrNull()?.id ?: cleanId
            }
            if (targetUid.isBlank()) {
                return Result.failure(IllegalStateException("ID $cleanId tidak ditemukan."))
            }
            if (targetUid == myUid) {
                return Result.failure(IllegalArgumentException("Tidak bisa menambahkan ID kamu sendiri."))
            }
            val userDoc = com.google.android.gms.tasks.Tasks.await(
                db.collection("users").document(targetUid).get()
            )
            if (!userDoc.exists()) {
                return Result.failure(IllegalStateException("Pengguna dengan ID $cleanId tidak ditemukan."))
            }
            val user = runCatching { userDoc.toObject(User::class.java) }
                .onFailure { Log.e("FirebaseError", it.message ?: it.toString(), it) }
                .getOrThrow()?.copy(
                    id = userDoc.id,
                    phoneNumber = "",
                    telegramId = userDoc.getString("telegramId").orEmpty().ifBlank { cleanId }
                ) ?: return Result.failure(IllegalStateException("Data profil pengguna tidak valid."))
            Result.success(user)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun addContactById(jayraId: String, context: Context? = null): Result<User> {
        val found = findUserByJayraId(jayraId)
        val user = found.getOrElse { err ->
            context?.let {
                android.os.Handler(android.os.Looper.getMainLooper()).post { Toast.makeText(it, err.message ?: "ID tidak ditemukan", Toast.LENGTH_SHORT).show() }
            }
            return Result.failure(err)
        }
        addContact(user, context)
        return Result.success(user)
    }

    suspend fun addContact(user: User, context: Context? = null) {
        val sanitized = user.copy(phoneNumber = "")
        _userContacts.update { list ->
            listOf(sanitized) + list.filter { it.id != sanitized.id }
        }
        updateContactState(sanitized.id) {
            Contact(
                id = sanitized.id,
                name = sanitized.name.ifBlank { sanitized.username }.ifBlank { sanitized.telegramId },
                phone = "",
                username = sanitized.username,
                bio = sanitized.bio,
                avatarUrl = sanitized.avatarUrl,
                status = sanitized.lastSeenFormatted,
                isOnline = sanitized.isOnline,
                isMuted = sanitized.isMuted,
                jayraId = sanitized.telegramId.ifBlank { UserRepository.deriveJayraId(sanitized.id) }
            )
        }
        context?.let {
            android.os.Handler(android.os.Looper.getMainLooper()).post { Toast.makeText(it, "Kontak ${sanitized.name.ifBlank { sanitized.telegramId }} ditambahkan", Toast.LENGTH_SHORT).show() }
        }
        val uid = auth?.currentUser?.uid ?: return
        try {
            val payload = mapOf(
                "id" to sanitized.id,
                "name" to sanitized.name,
                "username" to sanitized.username,
                "telegramId" to sanitized.telegramId,
                "avatarUrl" to sanitized.avatarUrl,
                "bio" to sanitized.bio,
                "isMuted" to sanitized.isMuted,
                "blocked" to sanitized.blocked
            )
            firestore?.collection("users")?.document(uid)
                ?.collection("contacts")?.document(sanitized.id)
                ?.set(payload)
        } catch (e: Exception) { Log.e("FirebaseError", e.message ?: e.toString(), e) }
    }

    suspend fun deleteContact(userId: String, context: Context? = null) {
        val contactName = _userContacts.value.find { it.id == userId }?.name ?: "Kontak"
        _userContacts.update { list -> list.filter { it.id != userId } }
        _contacts.update { map -> map - userId }
        context?.let {
            android.os.Handler(android.os.Looper.getMainLooper()).post { Toast.makeText(it, "$contactName telah dihapus", Toast.LENGTH_SHORT).show() }
        }
        val uid = auth?.currentUser?.uid ?: return
        try {
            firestore?.collection("users")?.document(uid)
                ?.collection("contacts")?.document(userId)?.delete()
        } catch (e: Exception) { Log.e("FirebaseError", e.message ?: e.toString(), e) }
    }

    suspend fun toggleMuteContact(userId: String) {
        _userContacts.update { list ->
            list.map { user ->
                if (user.id == userId) user.copy(isMuted = !user.isMuted) else user
            }
        }
        val isMuted = _userContacts.value.find { it.id == userId }?.isMuted ?: false
        toggleMute(userId, isMuted)
        val uid = auth?.currentUser?.uid ?: return
        try {
            firestore?.collection("users")?.document(uid)
                ?.collection("contacts")?.document(userId)
                ?.update("isMuted", isMuted)
        } catch (e: Exception) { Log.e("FirebaseError", e.message ?: e.toString(), e) }
    }

    suspend fun blockContact(userId: String, context: Context? = null) {
        _userContacts.update { list ->
            list.map { user ->
                if (user.id == userId) user.copy(blocked = true) else user
            }
        }
        context?.let {
            android.os.Handler(android.os.Looper.getMainLooper()).post { Toast.makeText(it, "Kontak telah diblokir", Toast.LENGTH_SHORT).show() }
        }
        val uid = auth?.currentUser?.uid ?: return
        try {
            firestore?.collection("users")?.document(uid)
                ?.collection("contacts")?.document(userId)
                ?.update("blocked", true)
        } catch (e: Exception) { Log.e("FirebaseError", e.message ?: e.toString(), e) }
    }

    fun getContact(contactId: String): Flow<Map<String, Contact>> = _contacts

    /** Reactive per-contact state; merges defaults, in-memory map and persisted prefs. */
    fun observeContact(contactId: String): Flow<Contact> = callbackFlow {
        fun emitCurrent() {
            val map = _contacts.value
            val base = map[contactId] ?: getContactByIdInternal(contactId)
            runCatching { trySend(applyPrefs(base)) }
        }
        emitCurrent()
        val job = launch {
            _contacts.collect { emitCurrent() }
        }
        awaitClose { job.cancel() }
    }

    private fun getContactByIdInternal(contactId: String): Contact {
        return _contacts.value[contactId] ?: Contact(
            id = contactId,
            name = "",
            phone = "",
            avatarUrl = "",
            status = "",
            isOnline = false,
            saveToCamera = false
        )
    }

    fun getContactById(contactId: String): Contact {
        return applyPrefs(getContactByIdInternal(contactId))
    }

    fun getUserById(userId: String): User {
        return _userContacts.value.find { it.id == userId } ?: when (userId) {
            "user_telegram_me" -> User(
                id = "user_telegram_me",
                name = "Alex Pratama (Anda)",
                username = "alexpratama",
                avatarUrl = "https://images.unsplash.com/photo-1535713875002-d1d0cf377fde?w=400",
                isOnline = true,
                lastSeenFormatted = "online"
            )
            else -> User(
                id = userId,
                name = "Pengguna $userId",
                username = userId,
                avatarUrl = "https://images.unsplash.com/photo-1534528741775-53994a69daeb?w=400",
                isOnline = false,
                lastSeenFormatted = "terlihat baru-baru ini"
            )
        }
    }

    fun toggleMute(contactId: String, muted: Boolean) {
        writePrefBool(contactId, "muted", muted)
        updateContactState(contactId) { it.copy(isMuted = muted) }
        scope.launch {
            runCatching { AppModule.chatRepository.setChatMuted(contactId, muted) }
        }
        syncFirestoreContact(contactId, mapOf("isMuted" to muted))
    }

    /** Returns the persisted custom wallpaper path for a chat, if any. */
    fun customWallpaperPath(contactId: String): String? {
        val value = getContactById(contactId).wallpaper
        if (value.startsWith("/") || value.startsWith("file:")) return value
        return null
    }

    fun toggleSaveToCamera(contactId: String, enabled: Boolean) {
        writePrefBool(contactId, "save_camera", enabled)
        updateContactState(contactId) { it.copy(saveToCamera = enabled) }
        syncFirestoreContact(contactId, mapOf("saveToCamera" to enabled))
    }

    fun toggleDisappearing(contactId: String) {
        val current = getContactById(contactId)
        setDisappearingDuration(contactId, if (current.disappearingEnabled) "Mati" else "24 Jam")
    }

    fun setDisappearingDuration(contactId: String, duration: String) {
        val clean = duration.ifBlank { "Mati" }
        writePrefString(contactId, "disappearing", clean)
        updateContactState(contactId) {
            it.copy(
                disappearingDuration = clean,
                disappearingEnabled = clean != "Mati"
            )
        }
        syncFirestoreContact(contactId, mapOf("disappearingDuration" to clean))
    }

    fun setWallpaper(contactId: String, wallpaper: String) {
        val clean = wallpaper.ifBlank { "Default" }
        writePrefString(contactId, "wallpaper", clean)
        updateContactState(contactId) { it.copy(wallpaper = clean) }
        syncFirestoreContact(contactId, mapOf("wallpaper" to clean))
    }

    /**
     * Copies a gallery-picked image into app storage and applies it as this
     * chat's custom wallpaper. The stored file path persists across restarts.
     */
    fun setWallpaperFromUri(contactId: String, uri: android.net.Uri): Boolean {
        val ctx = com.jayra.app.JayraApp.appContextOrNull() ?: return false
        return runCatching {
            val dir = java.io.File(ctx.filesDir, "wallpapers").apply { mkdirs() }
            val safeId = contactId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
            val target = java.io.File(dir, "wallpaper_$safeId.img")
            ctx.contentResolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            } ?: return false
            if (target.length() <= 0L) return false
            setWallpaper(contactId, target.absolutePath)
            true
        }.getOrDefault(false)
    }

    fun setWallpaperFit(contactId: String, fit: Boolean) {
        writePrefBool(contactId, "wallpaper_fit", fit)
        updateContactState(contactId) { it.copy(wallpaperFit = fit) }
        syncFirestoreContact(contactId, mapOf("wallpaperFit" to fit))
    }

    fun setSound(contactId: String, sound: String) {
        val clean = if (sound == "Senyap") "Senyap" else "Default"
        writePrefString(contactId, "sound", clean)
        updateContactState(contactId) { it.copy(sound = clean) }
        syncFirestoreContact(contactId, mapOf("sound" to clean))
    }

    fun setScreenCaptureBlocker(contactId: String, enabled: Boolean) {
        writePrefBool(contactId, "screen_capture", enabled)
        updateContactState(contactId) { it.copy(screenCaptureBlocker = enabled) }
        syncFirestoreContact(contactId, mapOf("screenCaptureBlocker" to enabled))
    }

    /**
     * Returns the user-edited local alias saved for this contact/chat, if any.
     */
    fun getLocalAlias(contactId: String): String? =
        readPrefString(contactId, "name")?.takeIf { it.isNotBlank() }

    /**
     * Updates the contact's display name alias. Validation is enforced here so
     * blank/overlong names never reach Firestore. The immutable Jayra ID is
     * never touched, and only the `name` field is merged into the contacts doc.
     */
    fun updateContactProfile(contactId: String, name: String): Boolean {
        val cleanName = name.trim().replace(Regex("\\s+"), " ").take(80)
        if (cleanName.isEmpty()) return false
        writePrefString(contactId, "name", cleanName)
        _userContacts.update { list ->
            list.map { if (it.id == contactId) it.copy(name = cleanName) else it }
        }
        updateContactState(contactId) {
            it.copy(name = cleanName, hasLocalAlias = true)
        }
        syncFirestoreContact(contactId, mapOf("name" to cleanName))
        return true
    }
}

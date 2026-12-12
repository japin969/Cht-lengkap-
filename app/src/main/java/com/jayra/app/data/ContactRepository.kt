package com.jayra.app.data

import android.util.Log

import android.content.Context
import android.widget.Toast
import com.jayra.app.model.Contact
import com.jayra.app.model.User
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class ContactRepository(
    private val firestore: FirebaseFirestore? = com.jayra.app.di.AppModule.firestore,
    private val auth: FirebaseAuth? = try { FirebaseAuth.getInstance() } catch (_: Exception) { null }
) {
    val currentUserId: String
        get() = auth?.currentUser?.uid ?: "user_telegram_me"

    // Backward compatibility contacts for ChatRoom and ContactInfo
    private val _contacts = MutableStateFlow<Map<String, Contact>>(emptyMap())

    // Full User Contacts list for ContactsScreen
    private val _userContacts = MutableStateFlow<List<User>>(emptyList())

    /**
     * Clears cached contacts of the previous account after a switch. Contacts
     * live under users/{uid}/contacts in Firestore (per-account by path); this
     * drops the in-memory copies so the prior account's contacts can never be
     * shown under the new account. New collections re-attach per current uid.
     */
    fun resetForAccountSwitch() {
        _contacts.value = emptyMap()
        _userContacts.value = emptyList()
    }

    fun getContacts(): Flow<List<User>> = callbackFlow {
        val uid = auth?.currentUser?.uid
        if (firestore != null && !uid.isNullOrBlank()) {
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
                }
            awaitClose { listener.remove() }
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
        _contacts.update { map ->
            map + (sanitized.id to Contact(
                id = sanitized.id,
                name = sanitized.name.ifBlank { sanitized.username }.ifBlank { sanitized.telegramId },
                phone = "",
                avatarUrl = sanitized.avatarUrl,
                status = sanitized.lastSeenFormatted,
                isOnline = sanitized.isOnline
            ))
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

    fun getContact(contactId: String): Flow<Map<String, Contact>> = _contacts.asStateFlow()

    fun getContactById(contactId: String): Contact {
        return _contacts.value[contactId] ?: Contact(
            id = contactId,
            name = "Contact",
            phone = "+1 (555) 000-0000",
            avatarUrl = "",
            status = "last seen recently",
            isOnline = false
        )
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
        _contacts.update { map ->
            val contact = map[contactId] ?: getContactById(contactId)
            map + (contactId to contact.copy(isMuted = muted))
        }
        try {
            firestore?.collection("users")?.document(contactId)?.update("muted", muted)
        } catch (e: Exception) { Log.e("FirebaseError", e.message ?: e.toString(), e) }
    }

    fun toggleSaveToCamera(contactId: String, enabled: Boolean) {
        _contacts.update { map ->
            val contact = map[contactId] ?: getContactById(contactId)
            map + (contactId to contact.copy(saveToCamera = enabled))
        }
        try {
            firestore?.collection("users")?.document(contactId)?.update("saveToCamera", enabled)
        } catch (e: Exception) { Log.e("FirebaseError", e.message ?: e.toString(), e) }
    }

    fun toggleDisappearing(contactId: String) {
        _contacts.update { map ->
            val contact = map[contactId] ?: getContactById(contactId)
            map + (contactId to contact.copy(disappearingEnabled = !contact.disappearingEnabled))
        }
    }
}

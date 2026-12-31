package com.jayra.app.security

import android.content.Context
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.jayra.app.di.AppModule
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class SavedAccountSlot(
    val uid: String,
    val email: String,
    val displayName: String,
    val jayraId: String,
    val avatarUrl: String = ""
)

object AccountSessionManager {
    private const val PREF_ACCOUNTS_JSON = "jayra_multi_accounts_v1"
    private const val PREF_CRED_PREFIX = "jayra_acct_cred_v1_"
    private const val PREF_ACTIVE_UID = "jayra_active_uid_v1"
    private const val MAX_ACCOUNTS = 3

    // Storage backend hooks (production: Keystore-encrypted SharedPreferences via
    // EncryptionHelper). Tests swap these with an in-memory map so multi-account
    // isolation can be verified without a device Keystore.
    internal var prefReader: (Context, String) -> String? = { ctx, key ->
        EncryptionHelper.getEncryptedPref(ctx, key)
    }
    internal var prefWriter: (Context, String, String) -> Unit = { ctx, key, value ->
        EncryptionHelper.saveEncryptedPref(ctx, key, value)
    }
    internal var prefRemover: (Context, String) -> Unit = { ctx, key ->
        EncryptionHelper.removeEncryptedPref(ctx, key)
    }

    private val _accounts = MutableStateFlow<List<SavedAccountSlot>>(emptyList())
    val accounts: StateFlow<List<SavedAccountSlot>> = _accounts.asStateFlow()

    private val _isSwitching = MutableStateFlow(false)
    /** True while [switchToAccount] is in flight; UI must not treat a transient null user as logout. */
    val isSwitching: StateFlow<Boolean> = _isSwitching.asStateFlow()

    private val _activeUserId = MutableStateFlow<String?>(null)
    /**
     * Reactive active account. ViewModels flatMapLatest on this so database
     * Flows re-subscribe to the new account's Room database immediately after a
     * switch instead of lingering on the previous account's rows.
     */
    val activeUserId: StateFlow<String?> = _activeUserId.asStateFlow()

    private fun credentialKey(uid: String): String = "$PREF_CRED_PREFIX$uid"

    private fun saveCredential(context: Context, uid: String, email: String, password: String) {
        // Stored through prefWriter, which encrypts at rest in production.
        prefWriter(context.applicationContext, credentialKey(uid), email.trim() + "\n" + password)
    }

    fun getCredential(context: Context, uid: String): Pair<String, String>? {
        if (uid.isBlank()) return null
        val stored = prefReader(context.applicationContext, credentialKey(uid)) ?: return null
        if (stored.contains("\n")) {
            val lines = stored.split("\n", limit = 2)
            val email = lines.getOrElse(0) { "" }
            val pass = lines.getOrElse(1) { "" }
            return if (email.isNotBlank() && pass.isNotBlank()) email to pass else null
        }
        // Legacy packed format "iv:cipher" (double-encrypted). No writer produces
        // it anymore; kept readable for credentials saved by older builds.
        return runCatching {
            val parts = stored.split(":", limit = 2)
            require(parts.size == 2) { "Kredensial tersimpan rusak." }
            val plain = EncryptionHelper.decrypt(parts[1], parts[0])
            val lines = plain.split("\n", limit = 2)
            val email = lines.getOrElse(0) { "" }
            val pass = lines.getOrElse(1) { "" }
            require(email.isNotBlank() && pass.isNotBlank()) { "Kredensial akun tidak lengkap." }
            email to pass
        }.getOrNull()
    }

    fun hasCredential(context: Context, uid: String): Boolean = getCredential(context, uid) != null

    fun getActiveUid(context: Context): String? {
        val firebaseUid = if (!_isSwitching.value) {
            runCatching { FirebaseAuth.getInstance().currentUser?.uid }.getOrNull()?.takeIf { it.isNotBlank() }
        } else null
        val saved = prefReader(context.applicationContext, PREF_ACTIVE_UID)
        val resolved = firebaseUid ?: saved?.takeIf { it.isNotBlank() }
        if (!resolved.isNullOrBlank() && _activeUserId.value != resolved) {
            _activeUserId.value = resolved
        }
        return resolved
    }

    fun activateAccount(context: Context, uid: String) {
        if (uid.isBlank()) return
        prefWriter(context.applicationContext, PREF_ACTIVE_UID, uid)
        _activeUserId.value = uid
    }

    fun clearActiveAccount(context: Context) {
        prefRemover(context.applicationContext, PREF_ACTIVE_UID)
        _activeUserId.value = null
    }

    suspend fun loadAccounts(context: Context): List<SavedAccountSlot> = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val raw = prefReader(appCtx, PREF_ACCOUNTS_JSON).orEmpty()
        if (raw.isBlank()) {
            _accounts.value = emptyList()
            return@withContext emptyList()
        }
        val list = runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val uid = obj.optString("uid")
                    if (uid.isNotBlank()) {
                        add(
                            SavedAccountSlot(
                                uid = uid,
                                email = obj.optString("email"),
                                displayName = obj.optString("displayName").ifBlank { "Pengguna Jayra" },
                                jayraId = obj.optString("jayraId"),
                                avatarUrl = obj.optString("avatarUrl")
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
        _accounts.value = list
        list
    }

    /**
     * Registers [uid] as a saved slot (most-recent first), marks it active, and —
     * when [passwordForQuickSwitch] is supplied (email/password login) — stores its
     * quick-switch credential under a per-uid key. Registering without a password
     * never erases a previously stored credential for the same uid.
     * Safe to call from the main thread: all I/O runs on [Dispatchers.IO].
     */
    suspend fun registerCurrentAccount(
        context: Context,
        uid: String,
        email: String,
        displayName: String,
        jayraId: String,
        avatarUrl: String = "",
        passwordForQuickSwitch: String? = null
    ) = withContext(Dispatchers.IO) {
        if (uid.isBlank()) return@withContext
        val appCtx = context.applicationContext
        val loaded = loadAccounts(appCtx)
        val existingSlot = loaded.firstOrNull { it.uid == uid }
        val current = loaded.filterNot { it.uid == uid }.toMutableList()
        // Never blank out a previously known name/avatar with an empty incoming
        // value (callers may only have the Firebase uid/email at hand).
        val resolvedName = displayName.trim()
            .ifBlank { existingSlot?.displayName.orEmpty() }
            .ifBlank { email.substringBefore("@").ifBlank { "Pengguna Jayra" } }
        val resolvedAvatar = avatarUrl.trim().ifBlank { existingSlot?.avatarUrl.orEmpty() }
        current.add(
            0,
            SavedAccountSlot(
                uid = uid,
                email = email.trim().ifBlank { existingSlot?.email.orEmpty() },
                displayName = resolvedName,
                jayraId = jayraId.ifBlank { existingSlot?.jayraId.orEmpty() },
                avatarUrl = resolvedAvatar
            )
        )
        val trimmed = current.take(MAX_ACCOUNTS)
        // Drop credentials of slots evicted by the 3-account cap.
        current.drop(MAX_ACCOUNTS).forEach { evicted ->
            prefRemover(appCtx, credentialKey(evicted.uid))
        }
        writeAccounts(appCtx, trimmed)
        if (!passwordForQuickSwitch.isNullOrBlank() && email.isNotBlank()) {
            saveCredential(appCtx, uid, email, passwordForQuickSwitch)
        }
        activateAccount(appCtx, uid)
        _accounts.value = trimmed
    }

    suspend fun removeAccount(context: Context, uid: String) = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val updated = loadAccounts(appCtx).filterNot { it.uid == uid }
        writeAccounts(appCtx, updated)
        prefRemover(appCtx, credentialKey(uid))
        if (getActiveUid(appCtx) == uid) {
            prefRemover(appCtx, PREF_ACTIVE_UID)
        }
        _accounts.value = updated
    }

    private fun writeAccounts(appCtx: Context, slots: List<SavedAccountSlot>) {
        val arr = JSONArray()
        slots.forEach { slot ->
            arr.put(
                JSONObject().apply {
                    put("uid", slot.uid)
                    put("email", slot.email)
                    put("displayName", slot.displayName)
                    put("jayraId", slot.jayraId)
                    put("avatarUrl", slot.avatarUrl)
                }
            )
        }
        prefWriter(appCtx, PREF_ACCOUNTS_JSON, arr.toString())
    }

    /**
     * Switches the signed-in account. All network, Keystore, Signal and Room work
     * runs on [Dispatchers.IO] — Firebase `Tasks.await` (inside
     * [JayraSignalManager.restoreOrPublishKeys]) and Room `clearAllTables()` both
     * throw when called on the main thread. E2EE keys are only touched after the
     * sign-in succeeds.
     */
    suspend fun switchToAccount(
        context: Context,
        targetUid: String,
        auth: FirebaseAuth = FirebaseAuth.getInstance(),
        firestore: FirebaseFirestore? = AppModule.firestore
    ): Result<String> = withContext(Dispatchers.IO) {
        _isSwitching.value = true
        try {
            val appCtx = context.applicationContext
            if (auth.currentUser?.uid == targetUid) {
                JayraSignalManager.resetMemoryCache()
                AppModule.chatRepository.resetForAccountSwitch()
                AppModule.switchDatabaseForUser(appCtx, targetUid)
                AppModule.contactRepository.resetForAccountSwitch()
                com.jayra.app.data.MessageStarRepository.clearForAccountSwitch()
                activateAccount(appCtx, targetUid)
                PresenceManager.onAccountSwitch(targetUid)
                runCatching { AppModule.chatRepository.retryPendingMessages() }
                return@withContext Result.success(targetUid)
            }
            val credential = getCredential(appCtx, targetUid)
                ?: return@withContext Result.failure(
                    IllegalStateException("Sesi tersimpan tidak ditemukan. Silakan masuk ulang.")
                )
            runCatching {
                // NOTE: intentionally NO auth.signOut() here. Firebase sign-in
                // atomically replaces the current user; signing out first emits
                // a null user that UI auth gates treat as logout (bouncing the
                // user to the Login screen and destroying their session if the
                // sign-in then fails). Without signOut, a failed switch leaves
                // the previous account fully signed in.
                JayraSignalManager.resetMemoryCache()
                // Detach the chats sync listener & reset caches while still authenticated
                // as the OLD account, before FirebaseAuth atomically swaps the user.
                runCatching { AppModule.chatRepository.stopRealtimeChatSync() }
                AppModule.chatRepository.resetForAccountSwitch()
                com.jayra.app.data.MessageStarRepository.clearForAccountSwitch()
                val res = auth.signInWithEmailAndPassword(credential.first, credential.second).await()
                val newUid = res.user?.uid ?: targetUid
                // Activate immediately after sign-in succeeds: if the process dies
                // during the remaining publish steps, a restart still resolves the
                // correct account's database/profile instead of the stale one.
                activateAccount(appCtx, newUid)
                // Point Room at the target account's own database file. The previous
                // account's database is left untouched on disk (no wipe, no logout
                // of its stored session) so switching back is instant.
                AppModule.switchDatabaseForUser(appCtx, newUid)
                AppModule.contactRepository.resetForAccountSwitch()
                // Auth and active account are aligned now: (re)start sync
                // for the new account immediately instead of waiting for a
                // ChatList re-collection.
                runCatching { AppModule.chatRepository.ensureRealtimeChatSync() }
                if (firestore != null) {
                    runCatching {
                        JayraSignalManager.syncPasswordWrappedVault(appCtx, newUid, credential.second, firestore)
                    }.onFailure {
                        JayraSignalManager.restoreOrPublishKeys(appCtx, newUid, firestore)
                    }
                }
                activateAccount(appCtx, newUid)
                PresenceManager.onAccountSwitch(newUid)
                // Drain this account's offline queue now that it is active again.
                runCatching { AppModule.chatRepository.retryPendingMessages() }
                newUid
            }
        } finally {
            _isSwitching.value = false
        }
    }
}

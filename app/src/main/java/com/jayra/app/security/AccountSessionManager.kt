package com.jayra.app.security

import android.content.Context
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.jayra.app.di.AppModule
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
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
    private const val MAX_ACCOUNTS = 3

    private val _accounts = MutableStateFlow<List<SavedAccountSlot>>(emptyList())
    val accounts: StateFlow<List<SavedAccountSlot>> = _accounts.asStateFlow()

    fun loadAccounts(context: Context): List<SavedAccountSlot> {
        val appCtx = context.applicationContext
        val raw = EncryptionHelper.getEncryptedPref(appCtx, PREF_ACCOUNTS_JSON).orEmpty()
        if (raw.isBlank()) {
            _accounts.value = emptyList()
            return emptyList()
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
        return list
    }

    fun registerCurrentAccount(
        context: Context,
        uid: String,
        email: String,
        displayName: String,
        jayraId: String,
        avatarUrl: String = "",
        passwordForQuickSwitch: String? = null
    ) {
        if (uid.isBlank()) return
        val appCtx = context.applicationContext
        val current = loadAccounts(appCtx).filterNot { it.uid == uid }.toMutableList()
        current.add(
            0,
            SavedAccountSlot(
                uid = uid,
                email = email.trim(),
                displayName = displayName.trim().ifBlank { email.substringBefore("@").ifBlank { "Pengguna Jayra" } },
                jayraId = jayraId,
                avatarUrl = avatarUrl
            )
        )
        val trimmed = current.take(MAX_ACCOUNTS)
        val arr = JSONArray()
        trimmed.forEach { slot ->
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
        EncryptionHelper.saveEncryptedPref(appCtx, PREF_ACCOUNTS_JSON, arr.toString())
        if (!passwordForQuickSwitch.isNullOrBlank() && email.isNotBlank()) {
            val payload = email.trim() + "\n" + passwordForQuickSwitch
            val (cipher, iv) = EncryptionHelper.encrypt(payload)
            EncryptionHelper.saveEncryptedPref(appCtx, "$PREF_CRED_PREFIX$uid", "$iv:$cipher")
        }
        _accounts.value = trimmed
    }

    fun removeAccount(context: Context, uid: String) {
        val appCtx = context.applicationContext
        val updated = loadAccounts(appCtx).filterNot { it.uid == uid }
        val arr = JSONArray()
        updated.forEach { slot ->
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
        EncryptionHelper.saveEncryptedPref(appCtx, PREF_ACCOUNTS_JSON, arr.toString())
        EncryptionHelper.removeEncryptedPref(appCtx, "$PREF_CRED_PREFIX$uid")
        _accounts.value = updated
    }

    suspend fun switchToAccount(
        context: Context,
        targetUid: String,
        auth: FirebaseAuth = FirebaseAuth.getInstance(),
        firestore: FirebaseFirestore? = AppModule.firestore
    ): Result<String> {
        val appCtx = context.applicationContext
        if (auth.currentUser?.uid == targetUid) {
            JayraSignalManager.resetMemoryCache()
            AppModule.switchDatabaseForUser(appCtx, targetUid)
            return Result.success(targetUid)
        }
        val packed = EncryptionHelper.getEncryptedPref(appCtx, "$PREF_CRED_PREFIX$targetUid")
            ?: return Result.failure(IllegalStateException("Sesi tersimpan tidak ditemukan. Silakan masuk ulang."))
        val parts = packed.split(":", limit = 2)
        if (parts.size != 2) {
            return Result.failure(IllegalStateException("Kredensial tersimpan rusak."))
        }
        return runCatching {
            val plain = EncryptionHelper.decrypt(parts[1], parts[0])
            val lines = plain.split("\n", limit = 2)
            val email = lines.getOrElse(0) { "" }
            val pass = lines.getOrElse(1) { "" }
            require(email.isNotBlank() && pass.isNotBlank()) { "Kredensial akun tidak lengkap." }
            auth.signOut()
            JayraSignalManager.resetMemoryCache()
            val res = auth.signInWithEmailAndPassword(email, pass).await()
            val newUid = res.user?.uid ?: targetUid
            AppModule.switchDatabaseForUser(appCtx, newUid)
            if (firestore != null) {
                JayraSignalManager.restoreOrPublishKeys(appCtx, newUid, firestore)
            }
            newUid
        }
    }
}

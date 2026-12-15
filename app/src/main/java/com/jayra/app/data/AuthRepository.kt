package com.jayra.app.data

import android.util.Log

import android.content.Context
import com.jayra.app.JayraApp
import com.jayra.app.R
import com.jayra.app.model.UserAccount
import com.jayra.app.security.JayraSignalManager
import com.google.firebase.Firebase
import com.google.firebase.auth.ActionCodeSettings
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.auth.userProfileChangeRequest
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

class AuthRepository(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("Pengguna harus terautentikasi sebelum mengakses Firestore.")
    }

    suspend fun signIn(email: String, password: String): Result<String> {
        return try {
            val result = auth.signInWithEmailAndPassword(email, password).await()
            val uid = result.user?.uid
                ?: return Result.failure(IllegalStateException("Firebase Auth tidak mengembalikan user"))
            JayraApp.appContextOrNull()?.let { appCtx ->
                com.jayra.app.security.AccountSessionManager.activateAccount(appCtx, uid)
                com.jayra.app.di.AppModule.switchDatabaseForUser(appCtx, uid)
            }
            JayraSignalManager.rememberVaultPassword(uid, password)
            syncVaultBestEffort(uid, password)
            Result.success(uid)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun signUp(email: String, password: String): Result<String> {
        return try {
            val result = auth.createUserWithEmailAndPassword(email, password).await()
            val uid = result.user?.uid
                ?: return Result.failure(IllegalStateException("Firebase Auth tidak mengembalikan user"))
            JayraApp.appContextOrNull()?.let { appCtx ->
                com.jayra.app.security.AccountSessionManager.activateAccount(appCtx, uid)
                com.jayra.app.di.AppModule.switchDatabaseForUser(appCtx, uid)
            }
            JayraSignalManager.rememberVaultPassword(uid, password)
            syncVaultBestEffort(uid, password)
            Result.success(uid)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun syncVaultBestEffort(uid: String, password: String) {
        val appCtx = JayraApp.appContextOrNull() ?: return
        for (attempt in 0 until 3) {
            try {
                val ok = withContext(Dispatchers.IO) {
                    val synced = JayraSignalManager.syncPasswordWrappedVault(appCtx, uid, password, firestore)
                    if (synced) {
                        com.jayra.app.di.AppModule.chatRepository.retryDecryptLockedMessages()
                    }
                    synced
                }
                if (ok || JayraSignalManager.lockedVaultUid.value == uid) {
                    return
                }
                if (attempt < 2) delay(300L * (attempt + 1))
                continue
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (attempt < 2) {
                    delay(300L * (attempt + 1))
                } else {
                    Log.e("FirebaseError", e.message ?: e.toString(), e)
                }
            }
        }
    }

    suspend fun sendPasswordResetEmail(email: String): Result<Unit> {
        return try {
            // CSO APPROVED: ActionCodeSettings untuk redirect ke landing page aman
            val actionCodeSettings = ActionCodeSettings.newBuilder()
                .setUrl("https://jayraresetpass.pages.dev/reset-password")
                .setHandleCodeInApp(false) // WAJIB FALSE untuk Plan B (Web Flow)
                .build()

            auth.sendPasswordResetEmail(email, actionCodeSettings).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun saveRegisteredUser(
        email: String,
        phoneNumber: String,
        countryName: String,
        username: String = "",
        name: String = ""
    ): Result<String> {
        val uid = requireUserId()
        val docRef = firestore.collection("users").document(uid)
        val cleanUsername = username.trim().removePrefix("@").lowercase()
        val cleanName = name.trim().ifBlank { cleanUsername }
        val jayraId = UserRepository.deriveJayraId(uid)
        val payload = buildMap<String, Any> {
            put("id", uid)
            put("userId", uid)
            put("telegramId", jayraId)
            put("contacts", emptyList<String>())
            put("createdAt", FieldValue.serverTimestamp())
            if (cleanUsername.isNotEmpty()) {
                put("username", cleanUsername.take(64))
            }
            if (cleanName.isNotEmpty()) {
                put("name", cleanName.take(100))
            }
        }
        val privatePayload = buildMap<String, Any> {
            put("email", email)
            put("country", countryName)
            put("updatedAt", FieldValue.serverTimestamp())
        }
        return try {
            docRef.set(payload).await()
            docRef.collection("private").document("account").set(privatePayload).await()
            if (jayraId.isNotBlank()) {
                firestore.collection("jayra_ids").document(jayraId)
                    .set(mapOf("uid" to uid, "createdAt" to FieldValue.serverTimestamp())).await()
            }
            if (cleanName.isNotEmpty()) {
                updateAuthDisplayName(cleanName)
            }
            Result.success(uid)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun updateProfileIdentity(
        username: String,
        name: String = username,
        phoneNumber: String? = null,
        countryName: String? = null
    ): Result<Unit> {
        val uid = requireUserId()
        val docRef = firestore.collection("users").document(uid)
        val cleanUsername = username.trim().removePrefix("@").lowercase().take(64)
        val cleanName = name.trim().ifBlank { cleanUsername }.take(100)
        val updates = buildMap<String, Any> {
            if (cleanUsername.isNotEmpty()) put("username", cleanUsername)
            if (cleanName.isNotEmpty()) put("name", cleanName)
            if (!phoneNumber.isNullOrBlank()) put("phoneNumber", phoneNumber.trim().take(24))
            if (!countryName.isNullOrBlank()) put("country", countryName.trim().take(100))
            put("updatedAt", FieldValue.serverTimestamp())
        }
        return try {
            docRef.update(updates).await()
            if (cleanName.isNotEmpty()) {
                updateAuthDisplayName(cleanName)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun updateAuthDisplayName(displayName: String) {
        val user = auth.currentUser ?: return
        val clean = displayName.trim().take(100)
        if (clean.isEmpty() || user.displayName == clean) return
        try {
            user.updateProfile(
                userProfileChangeRequest {
                    this.displayName = clean
                }
            ).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Best-effort FirebaseAuth profile sync
            Log.e("FirebaseError", e.message ?: e.toString(), e)
        }
    }

    suspend fun getUserAccount(targetUserId: String? = null): Result<UserAccount?> {
        val uid = targetUserId ?: requireUserId()
        val docRef = firestore.collection("users").document(uid)
        return try {
            val snapshot = docRef.get().await()
            val account = runCatching {
                snapshot.toObject(
                    UserAccount::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            }.onFailure { Log.e("FirebaseError", it.message ?: it.toString(), it) }
                .getOrThrow()
            Result.success(account)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, docRef.path)
            return Result.failure(e)
        }
    }

    fun observeUserAccount(): Flow<UserAccount?> = flow {
        val uid = requireUserId()
        val docRef = firestore.collection("users").document(uid)
        emitAll(
            docRef.snapshots()
                .map { snapshot ->
                    runCatching {
                        snapshot.toObject(
                            UserAccount::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    }.onFailure { Log.e("FirebaseError", it.message ?: it.toString(), it) }
                        .getOrNull()
                }
                .catch { error ->
                    if (error is Exception) {
                        handleFirestoreError(error, OperationType.GET, docRef.path)
                    }
                    throw error
                }
        )
    }
}

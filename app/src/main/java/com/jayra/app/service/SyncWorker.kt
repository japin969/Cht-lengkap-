package com.jayra.app.service

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker.Result
import androidx.work.WorkerParameters
import com.jayra.app.data.ChatRepository
import com.jayra.app.security.JayraSignalManager
import com.google.firebase.auth.FirebaseAuth

/**
 * WorkManager worker that reconciles the chat cache with Firestore when the app
 * is in background (Doze-friendly, survives process death). Used by the periodic
 * work scheduled from [com.jayra.app.JayraApp] and by the foreground service.
 */
class SyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val uid = try { FirebaseAuth.getInstance().currentUser?.uid } catch (_: Exception) { null }
        if (uid.isNullOrBlank()) return Result.success()
        val appContext = applicationContext
        if (!JayraSignalManager.hasLocalVaultSecret(uid, appContext)) return Result.success()
        val repo = runCatching { ChatRepository() }.getOrNull() ?: return Result.success()
        return runCatching { repo.resyncAfterVaultUnlock() }
            .fold(
                onSuccess = {
                    Log.d(TAG, "Reconcile selesai")
                    Result.success()
                },
                onFailure = { e ->
                    Log.w(TAG, "Reconcile gagal: ${e.message}")
                    if (runAttemptCount < 3) Result.retry() else Result.failure()
                }
            )
    }

    companion object {
        private const val TAG = "JayraSyncWorker"
    }
}
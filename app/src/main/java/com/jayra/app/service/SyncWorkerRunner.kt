package com.jayra.app.service

import android.content.Context
import android.content.Intent
import android.util.Log
import com.jayra.app.data.ChatRepository
import com.jayra.app.security.JayraSignalManager
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Runs reconciliation work (pull new messages, retry queued sends, refresh
 * Signal keys/pre-keys) on the WorkManager thread pool. Kept separate from the
 * foreground service so the same logic can be triggered by boot, network
 * callbacks, notifications and periodic work.
 */
object SyncWorkerRunner {
    private const val TAG = "JayraSyncWorker"

    fun reconcile(context: Context) {
        val uid = try { FirebaseAuth.getInstance().currentUser?.uid } catch (_: Exception) { null }
        if (uid.isNullOrBlank()) return
        val appContext = context.applicationContext
        val repo = runCatching { ChatRepository() }.getOrNull() ?: return
        if (!JayraSignalManager.hasLocalVaultSecret(uid, appContext)) return
        // Attempt a bounded reconciliation; failures are logged and retried by
        // WorkManager/periodic work rather than crashing the service.
        // resyncAfterVaultUnlock() is suspend, so run it off the caller thread.
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { repo.resyncAfterVaultUnlock() }
                .onFailure { Log.w(TAG, "Reconcile gagal: ${it.message}") }
        }
    }
}
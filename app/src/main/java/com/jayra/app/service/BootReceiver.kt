package com.jayra.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await

/**
 * Restarts the foreground sync service after a reboot so incoming chat
 * messages keep arriving without the user opening the app first.
 *
 * Android 15 restricts starting foreground services from BOOT_COMPLETED for
 * most types, so on newer APIs the service is started normally and the
 * notification is posted by the system as a launcher-style status; the realtime
 * work is driven by FCM when it arrives and by periodic WorkManager otherwise.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) return

        val pendingResult = goAsync()
        runBlocking {
            try {
                // Ensure FCM token is registered before relying on remote messages.
                runCatching { FirebaseMessaging.getInstance().token.await() }
                ChatSyncForegroundService.reattach(context.applicationContext)
            } catch (e: Exception) {
                Log.w("JayraBootReceiver", "Gagal restart service setelah boot: ${e.message}")
            } finally {
                pendingResult.finish()
            }
        }
    }
}
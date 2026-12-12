package com.jayra.app.security

import android.content.Context
import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Presence heartbeat: while the app is in the foreground the active account
 * publishes `presence=online` + `lastSeen=serverTimestamp` to its user doc and
 * refreshes every [HEARTBEAT_INTERVAL_MS]; on background it publishes
 * `presence=offline`. Peers read the same fields (see
 * ChatRepository.observePresence) and derive online/last-seen client-side, so
 * a killed process still ages out to offline within [ONLINE_WINDOW_MS].
 * All writes are scoped to the owning uid's own document (rules-enforced) and
 * never touch other accounts' sessions or keys.
 */
object PresenceManager {
    private const val TAG = "Presence"
    internal const val HEARTBEAT_INTERVAL_MS = 30_000L
    internal const val ONLINE_WINDOW_MS = 90_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var foreground = false

    @Volatile
    private var currentUid: String? = null

    private var heartbeatJob: Job? = null

    fun onForeground(context: Context, firestore: FirebaseFirestore?) {
        foreground = true
        val uid = AccountSessionManager.getActiveUid(context.applicationContext)
            ?: runCatching {
                com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid
            }.getOrNull()
        if (uid != null) startFor(uid, firestore)
    }

    fun onBackground() {
        foreground = false
        heartbeatJob?.cancel()
        heartbeatJob = null
        currentUid?.let { uid -> scope.launch { writePresenceNow(uid, online = false, firestore = null) } }
    }

    /** Marks the previous account offline and starts presence for the new one (if foregrounded). */
    fun onAccountSwitch(newUid: String?) {
        val previous = currentUid
        if (previous != null && previous != newUid) {
            scope.launch { writePresenceNow(previous, online = false, firestore = null) }
        }
        heartbeatJob?.cancel()
        heartbeatJob = null
        currentUid = newUid
        if (foreground && newUid != null) {
            startFor(newUid, firestore = null, reuseJob = false)
        }
    }

    private fun startFor(uid: String, firestore: FirebaseFirestore?, reuseJob: Boolean = true) {
        if (reuseJob && currentUid == uid && heartbeatJob?.isActive == true) return
        heartbeatJob?.cancel()
        currentUid = uid
        scope.launch { writePresenceNow(uid, online = true, firestore = firestore) }
        heartbeatJob = scope.launch {
            while (isActive) {
                delay(HEARTBEAT_INTERVAL_MS)
                val active = currentUid
                if (foreground && active != null) {
                    writePresenceNow(active, online = true, firestore = firestore)
                }
            }
        }
    }

    internal suspend fun writePresenceNow(
        uid: String,
        online: Boolean,
        firestore: FirebaseFirestore?
    ) = withContext(Dispatchers.IO) {
        val fs = firestore ?: com.jayra.app.di.AppModule.firestore ?: return@withContext
        runCatching {
            Tasks.await(
                fs.collection("users").document(uid).set(
                    mapOf<String, Any>(
                        "presence" to if (online) "online" else "offline",
                        "lastSeen" to FieldValue.serverTimestamp()
                    ),
                    SetOptions.merge()
                )
            )
        }.onFailure { Log.w(TAG, "writePresence gagal uid=$uid online=$online: ${it.message}") }
    }

    /**
     * Pure label derivation (unit-testable): "online" only while the server
     * heartbeat is fresh; otherwise a human last-seen relative to [nowMs].
     */
    fun resolvePresenceLabel(presence: String?, lastSeenMs: Long?, nowMs: Long): String {
        if (presence == "online" && lastSeenMs != null && nowMs - lastSeenMs < ONLINE_WINDOW_MS) {
            return "online"
        }
        if (lastSeenMs == null) return "last seen recently"
        val seen = Calendar.getInstance().apply { timeInMillis = lastSeenMs }
        val now = Calendar.getInstance().apply { timeInMillis = nowMs }
        val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        val timeText = timeFmt.format(seen.time)
        fun sameDay(a: Calendar, b: Calendar): Boolean =
            a.get(Calendar.YEAR) == b.get(Calendar.YEAR) &&
                a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
        val yesterday = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
        return when {
            sameDay(seen, now) -> "last seen hari ini $timeText"
            sameDay(seen, yesterday) -> "last seen kemarin $timeText"
            else -> "last seen ${SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(seen.time)}"
        }
    }
}

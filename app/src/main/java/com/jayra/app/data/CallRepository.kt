package com.jayra.app.data

import android.util.Log

import android.content.Context
import android.widget.Toast
import com.jayra.app.model.CallLog
import com.jayra.app.model.CallType
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class ActiveCallState(
    val callId: String = "",
    val targetName: String = "",
    val isVideo: Boolean = false,
    val isConnected: Boolean = false
)

class CallRepository(
    private val firestore: FirebaseFirestore? = com.jayra.app.di.AppModule.firestore,
    private val auth: FirebaseAuth? = try { FirebaseAuth.getInstance() } catch (_: Exception) { null }
) {
    val currentUserId: String
        get() = auth?.currentUser?.uid ?: "user_telegram_me"

    private val _activeCall = MutableStateFlow<ActiveCallState?>(null)
    val activeCall: StateFlow<ActiveCallState?> = _activeCall.asStateFlow()

    private val _localCalls = MutableStateFlow<List<CallLog>>(emptyList())

    fun getCalls(): Flow<List<CallLog>> = callbackFlow {
        if (firestore != null) {
            val listener = firestore.collection("calls")
                .whereArrayContains("participants", currentUserId)
                .orderBy("timestamp", Query.Direction.DESCENDING)
                .addSnapshotListener { snapshot, error ->
                    if (error != null || snapshot == null || snapshot.isEmpty) {
                        trySend(_localCalls.value)
                        return@addSnapshotListener
                    }
                    val remote = snapshot.documents.mapNotNull { doc ->
                        runCatching { doc.toObject(CallLog::class.java) }
                            .onFailure { Log.e("FirebaseError", it.message ?: it.toString(), it) }
                            .getOrNull()?.copy(id = doc.id)
                    }
                    if (remote.isNotEmpty()) {
                        trySend(remote)
                    } else {
                        trySend(_localCalls.value)
                    }
                }
            awaitClose { listener.remove() }
        } else {
            val job = launch {
                _localCalls.collect { list -> trySend(list) }
            }
            awaitClose { job.cancel() }
        }
    }

    val callLogs: Flow<List<CallLog>>
        get() = getCalls()

    fun logCall(callLog: CallLog) {
        _localCalls.update { listOf(callLog) + it }
        try {
            firestore?.collection("calls")?.document(callLog.id)?.set(callLog)
        } catch (e: Exception) { Log.e("FirebaseError", e.message ?: e.toString(), e) }
    }

    fun startCall(context: Context, participantId: String, participantName: String, type: CallType) {
        val isVideo = (type == CallType.VIDEO)
        _activeCall.value = ActiveCallState(
            callId = UUID.randomUUID().toString(),
            targetName = participantName,
            isVideo = isVideo,
            isConnected = true
        )
        val timeString = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())
        val newCall = CallLog(
            id = UUID.randomUUID().toString(),
            participantId = participantId,
            participantName = participantName,
            type = CallType.OUTGOING,
            timestamp = System.currentTimeMillis(),
            duration = 0L,
            timeFormatted = timeString,
            isVideo = isVideo
        )

        _localCalls.update { listOf(newCall) + it }

        val typeLabel = if (isVideo) "Panggilan Video" else "Panggilan Suara"
        Toast.makeText(context, "Memulai $typeLabel: $participantName", Toast.LENGTH_SHORT).show()

        try {
            firestore?.collection("calls")?.document(newCall.id)?.set(newCall)
        } catch (e: Exception) { Log.e("FirebaseError", e.message ?: e.toString(), e) }
    }

    fun startGroupVoiceCall(context: Context, groupId: String, groupName: String) {
        _activeCall.value = ActiveCallState(
            callId = groupId,
            targetName = groupName,
            isVideo = false,
            isConnected = true
        )
        Toast.makeText(context, "Memulai panggilan audio grup: $groupName", Toast.LENGTH_SHORT).show()
    }

    fun startGroupVideoCall(context: Context, groupId: String, groupName: String) {
        _activeCall.value = ActiveCallState(
            callId = groupId,
            targetName = groupName,
            isVideo = true,
            isConnected = true
        )
        Toast.makeText(context, "Memulai panggilan video grup: $groupName", Toast.LENGTH_SHORT).show()
    }

    fun startChannelVoiceStream(context: Context, channelId: String, channelName: String) {
        Toast.makeText(context, "Menghubungkan ke Voice Stream: $channelName", Toast.LENGTH_SHORT).show()
    }

    fun startChannelVideoStream(context: Context, channelId: String, channelName: String) {
        Toast.makeText(context, "Menghubungkan ke Video Live Stream: $channelName", Toast.LENGTH_SHORT).show()
    }

    suspend fun deleteCall(callId: String) {
        _localCalls.update { list -> list.filter { it.id != callId } }
        try {
            firestore?.collection("calls")?.document(callId)?.delete()
        } catch (e: Exception) { Log.e("FirebaseError", e.message ?: e.toString(), e) }
    }

    suspend fun blockContact(userId: String) {
        try {
            firestore?.collection("users")?.document(userId)?.update("blocked", true)
        } catch (e: Exception) { Log.e("FirebaseError", e.message ?: e.toString(), e) }
    }

    fun endCall() {
        _activeCall.value = null
    }
}

package com.jayra.app.ui.assistant

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jayra.app.data.EncryptionHelper
import com.jayra.app.data.JayraAiClient
import com.jayra.app.data.local.AppDatabase
import com.jayra.app.data.local.ChatEntity
import com.jayra.app.model.AiMode
import com.jayra.app.model.AssistantUiState
import com.jayra.app.model.Message
import com.jayra.app.model.MessageStatus
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class AssistantViewModel @JvmOverloads constructor(
    application: Application,
    private val aiClient: JayraAiClient = JayraAiClient(),
    private val firestore: FirebaseFirestore? = com.jayra.app.di.AppModule.provideFirestore(application),
    private val auth: FirebaseAuth? = try { FirebaseAuth.getInstance() } catch (_: Exception) { null }
) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences("jayra_security_prefs", Context.MODE_PRIVATE)
    private val chatDao = AppDatabase.getDatabase(application).chatDao()

    private val _uiState = MutableStateFlow<AssistantUiState>(AssistantUiState.Loading)
    val uiState: StateFlow<AssistantUiState> = _uiState.asStateFlow()

    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val toastEvents: SharedFlow<String> = _toastEvents.asSharedFlow()

    val currentUserId: String
        get() = auth?.currentUser?.uid ?: "user_telegram_me"

    private var historyListener: ListenerRegistration? = null
    private var lastMessageTimestamp: Long
        get() = prefs.getLong("last_ai_message_time", 0L)
        set(value) = prefs.edit().putLong("last_ai_message_time", value).apply()

    private var lastFailedPrompt: String? = null
    private val inMemoryMessages = mutableListOf<Message>()

    init { loadHistory() }

    fun isAssistantEnabled(): Boolean = prefs.getBoolean("assistant_ai_enabled", true)

    fun getMode(): AiMode {
        val raw = prefs.getString("assistant_ai_mode", AiMode.NORMAL.name) ?: AiMode.NORMAL.name
        return try { AiMode.valueOf(raw) } catch (_: Exception) { AiMode.NORMAL }
    }

    fun setMode(mode: AiMode) {
        prefs.edit().putString("assistant_ai_mode", mode.name).apply()
        when (val cur = _uiState.value) {
            is AssistantUiState.Success -> _uiState.value = cur.copy(mode = mode)
            is AssistantUiState.Empty -> _uiState.value =
                AssistantUiState.Success(emptyList(), isLoading = false, mode = mode)
            else -> { }
        }
        _toastEvents.tryEmit(if (mode == AiMode.THINKING) "Mode: Berpikir" else "Mode: Biasa")
    }

    fun loadHistory() {
        if (!isAssistantEnabled()) { _uiState.value = AssistantUiState.Empty; return }
        _uiState.value = AssistantUiState.Loading

        if (firestore != null && auth?.currentUser != null) {
            historyListener?.remove()
            try {
                historyListener = firestore.collection("assistant_chats")
                    .document(currentUserId)
                    .collection("messages")
                    .orderBy("timestamp", Query.Direction.ASCENDING)
                    .addSnapshotListener { snapshot, error ->
                        if (error != null) {
                            _uiState.value = if (inMemoryMessages.isEmpty()) AssistantUiState.Empty
                                else AssistantUiState.Success(inMemoryMessages.toList(), isLoading = false, mode = getMode())
                            return@addSnapshotListener
                        }
                        if (snapshot == null || snapshot.isEmpty) {
                            _uiState.value = if (inMemoryMessages.isEmpty()) AssistantUiState.Empty
                                else AssistantUiState.Success(inMemoryMessages.toList(), isLoading = false, mode = getMode())
                            return@addSnapshotListener
                        }
                        val loaded = snapshot.documents.mapNotNull { doc ->
                            try {
                                val encryptedText = doc.getString("text") ?: ""
                                val decryptedText = EncryptionHelper.decryptString(encryptedText)
                                val statusStr = doc.getString("status") ?: MessageStatus.READ.name
                                val status = try { MessageStatus.valueOf(statusStr) } catch (_: Exception) { MessageStatus.READ }
                                val tsMillis = doc.getLong("timestamp") ?: 0L
                                Message(
                                    id = doc.id,
                                    chatId = "assistant",
                                    senderId = doc.getString("senderId") ?: "",
                                    senderName = doc.getString("senderName") ?: "Jayra AI",
                                    text = decryptedText,
                                    timestamp = doc.getString("timeFormatted") ?: "12:00 PM",
                                    timestampMillis = tsMillis,
                                    status = status,
                                    thinkText = doc.getString("thinkText")?.takeIf { it.isNotBlank() }
                                )
                            } catch (_: Exception) { null }
                        }.sortedBy { it.timestampMillis }
                        inMemoryMessages.clear()
                        inMemoryMessages.addAll(loaded)
                        _uiState.value = if (loaded.isEmpty()) AssistantUiState.Empty
                            else AssistantUiState.Success(loaded, isLoading = false, mode = getMode())
                        loaded.lastOrNull()?.let { last -> upsertAiChatToList(last) }
                    }
            } catch (_: Exception) {
                _uiState.value = if (inMemoryMessages.isEmpty()) AssistantUiState.Empty
                    else AssistantUiState.Success(inMemoryMessages.toList(), isLoading = false, mode = getMode())
            }
        } else {
            _uiState.value = if (inMemoryMessages.isEmpty()) AssistantUiState.Empty
                else AssistantUiState.Success(inMemoryMessages.toList(), isLoading = false, mode = getMode())
        }
    }

    fun sendMessage(text: String) {
        if (!isAssistantEnabled()) { _toastEvents.tryEmit("Asisten AI dinonaktifkan"); return }
        if (text.isBlank()) return

        val nowMs = System.currentTimeMillis()
        if (nowMs - lastMessageTimestamp < 1200L) { _toastEvents.tryEmit("Tunggu sebentar"); return }
        lastMessageTimestamp = nowMs

        val sanitized = text.trim()
        val mode = getMode()
        val timeFormatted = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date(nowMs))
        val userMsgId = UUID.randomUUID().toString()
        val aiMsgId = UUID.randomUUID().toString()

        val userMsg = Message(
            id = userMsgId,
            chatId = "assistant",
            senderId = currentUserId,
            senderName = "User",
            text = sanitized,
            timestamp = timeFormatted,
            timestampMillis = nowMs,
            status = MessageStatus.SENDING
        )

        lastFailedPrompt = sanitized
        val currentMessages = when (val state = _uiState.value) {
            is AssistantUiState.Success -> state.messages
            else -> emptyList()
        }
        val baseWithUser = currentMessages + userMsg
        inMemoryMessages.clear()
        inMemoryMessages.addAll(baseWithUser)
        _uiState.value = AssistantUiState.Success(messages = baseWithUser, isLoading = true, mode = mode)

        val historySnapshot = baseWithUser.toList()

        viewModelScope.launch {
            try {
                val historyBlock = historySnapshot.dropLast(1).takeLast(10).joinToString("\n") { m ->
                    val role = if (m.senderId == "jayra_ai") "Jayra AI" else "User"
                    "$role: ${m.text.take(500)}"
                }

                val prompt = if (historyBlock.isBlank()) {
                    "Kamu adalah Jayra AI — asisten resmi di aplikasi Jayra (aplikasi all-in-one super privat: chat E2EE memakai Signal Protocol X3DH + PQXDH + Double Ratchet dengan ID 8-digit tanpa nomor HP, plus streaming anime, donghua, komik, dan musik). Jawab hangat, jelas, akurat, tanpa mengarang, dan ikuti bahasa user. Saat ini kamu hanya mendukung percakapan teks (belum bisa membuat, mengedit, atau membaca gambar/foto/file) — jika user meminta fitur gambar, katakan jujur belum tersedia.\n\nUser: $sanitized"
                } else {
                    "Kamu adalah Jayra AI — asisten resmi di aplikasi Jayra (aplikasi all-in-one super privat: chat E2EE memakai Signal Protocol X3DH + PQXDH + Double Ratchet dengan ID 8-digit tanpa nomor HP, plus streaming anime, donghua, komik, dan musik). Jawab hangat, jelas, akurat, tanpa mengarang, dan ikuti bahasa user. Saat ini kamu hanya mendukung percakapan teks (belum bisa membuat, mengedit, atau membaca gambar/foto/file) — jika user meminta fitur gambar, katakan jujur belum tersedia.\n\nRiwayat:\n$historyBlock\n\nUser: $sanitized"
                }

                val modelName = "chat-model-reasoning"

                val rawResult = aiClient.streamOrFallback(prompt, modelName) { partialRaw ->
                    val (partialThink, partialAnswer) = parseThinkBlock(partialRaw)
                    if (partialAnswer.isNotBlank() || !partialThink.isNullOrBlank()) {
                        val streamingAiMsg = Message(
                            id = aiMsgId,
                            chatId = "assistant",
                            senderId = "jayra_ai",
                            senderName = "Jayra AI",
                            text = partialAnswer.ifBlank { "..." },
                            timestamp = timeFormatted,
                            timestampMillis = nowMs + 1L,
                            status = MessageStatus.READ,
                            thinkText = partialThink
                        )
                        val deliveredUser = userMsg.copy(status = MessageStatus.READ)
                        val liveList = baseWithUser.dropLast(1) + deliveredUser + streamingAiMsg
                        withContext(Dispatchers.Main.immediate) {
                            inMemoryMessages.clear()
                            inMemoryMessages.addAll(liveList)
                            _uiState.value = AssistantUiState.Success(messages = liveList, isLoading = true, mode = mode)
                        }
                    }
                }

                val (thinkText, aiText) = parseThinkBlock(rawResult)
                if (aiText.isNotBlank()) {
                    val aiNow = System.currentTimeMillis().coerceAtLeast(nowMs + 1L)
                    val aiTime = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date(aiNow))
                    val aiMsg = Message(
                        id = aiMsgId,
                        chatId = "assistant",
                        senderId = "jayra_ai",
                        senderName = "Jayra AI",
                        text = aiText,
                        timestamp = aiTime,
                        timestampMillis = aiNow,
                        status = MessageStatus.READ,
                        thinkText = thinkText
                    )
                    val deliveredUserMsg = userMsg.copy(status = MessageStatus.READ)
                    val finalMessages = baseWithUser.dropLast(1) + deliveredUserMsg + aiMsg
                    inMemoryMessages.clear()
                    inMemoryMessages.addAll(finalMessages)
                    _uiState.value = AssistantUiState.Success(messages = finalMessages, isLoading = false, mode = mode)
                    lastFailedPrompt = null
                    upsertAiChatToList(aiMsg)
                    saveBothToFirestoreSequential(deliveredUserMsg, aiMsg)
                } else {
                    handleSendFailure(userMsg, "Endpoint AI sedang sibuk. Coba lagi sebentar.", mode)
                }
            } catch (e: Exception) {
                handleSendFailure(userMsg, e.localizedMessage ?: "Terjadi kesalahan koneksi", mode)
            }
        }
    }

    private fun parseThinkBlock(raw: String): Pair<String?, String> {
        val match = Regex("<think>(.*?)</think>", RegexOption.DOT_MATCHES_ALL).find(raw)
        val think = match?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }
        val answer = raw.replace(Regex("<think>.*?</think>", RegexOption.DOT_MATCHES_ALL), "").trim()
        return think to answer
    }

    private fun handleSendFailure(userMsg: Message, errorMessage: String, mode: AiMode) {
        val currentMessages = when (val state = _uiState.value) {
            is AssistantUiState.Success -> state.messages
            else -> emptyList()
        }
        val failedMsg = userMsg.copy(status = MessageStatus.FAILED)
        val finalMessages = currentMessages.map { if (it.id == userMsg.id) failedMsg else it }
        inMemoryMessages.clear()
        inMemoryMessages.addAll(finalMessages)
        _uiState.value = AssistantUiState.Success(messages = finalMessages, isLoading = false, mode = mode)
        _toastEvents.tryEmit(errorMessage)
    }

    private fun upsertAiChatToList(lastMsg: Message) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val ts = if (lastMsg.timestampMillis > 0L) lastMsg.timestampMillis else System.currentTimeMillis()
                chatDao.insertChat(
                    ChatEntity(
                        chatId = "jayra_ai",
                        otherUserId = "jayra_ai",
                        otherUserName = "Jayra AI",
                        avatarUrl = "",
                        lastMessage = lastMsg.text.take(120),
                        lastMessageTime = ts,
                        unreadCount = 0,
                        isPinned = false,
                        isMuted = false,
                        isRead = true,
                        isGroup = false,
                        hasTopics = false,
                        isChannel = false,
                        isArchived = false,
                        isFavorite = false,
                        hasDraft = false,
                        draftText = "",
                        isOnline = true,
                        lastMessageStatus = "READ",
                        lastMessageIsOutgoing = lastMsg.senderId != "jayra_ai",
                        participants = currentUserId,
                        timestampMillis = ts
                    )
                )
            } catch (_: Exception) { }
        }
    }

    private fun saveBothToFirestoreSequential(userMsg: Message, aiMsg: Message) {
        if (firestore == null || auth?.currentUser == null) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val baseTime = userMsg.timestampMillis.takeIf { it > 0L } ?: System.currentTimeMillis()
                val aiTimeMs = aiMsg.timestampMillis.coerceAtLeast(baseTime + 1L)
                val userData = hashMapOf(
                    "id" to userMsg.id,
                    "senderId" to userMsg.senderId,
                    "senderName" to userMsg.senderName,
                    "text" to EncryptionHelper.encryptString(userMsg.text),
                    "timeFormatted" to userMsg.timestamp,
                    "timestamp" to baseTime,
                    "status" to userMsg.status.name
                )
                val aiData = hashMapOf(
                    "id" to aiMsg.id,
                    "senderId" to aiMsg.senderId,
                    "senderName" to aiMsg.senderName,
                    "text" to EncryptionHelper.encryptString(aiMsg.text),
                    "timeFormatted" to aiMsg.timestamp,
                    "timestamp" to aiTimeMs,
                    "status" to aiMsg.status.name,
                    "thinkText" to (aiMsg.thinkText ?: "")
                )
                val col = firestore.collection("assistant_chats")
                    .document(currentUserId)
                    .collection("messages")
                col.document(userMsg.id).set(userData).await()
                col.document(aiMsg.id).set(aiData).await()
            } catch (_: Exception) { }
        }
    }

    fun onRetry() {
        val prompt = lastFailedPrompt
        if (!prompt.isNullOrBlank()) sendMessage(prompt)
    }

    fun onClearHistory() {
        inMemoryMessages.clear()
        _uiState.value = AssistantUiState.Empty
        lastFailedPrompt = null
        if (firestore != null && auth?.currentUser != null) {
            try {
                firestore.collection("assistant_chats")
                    .document(currentUserId)
                    .collection("messages")
                    .get()
                    .addOnSuccessListener { snapshot ->
                        snapshot?.documents?.forEach { doc -> doc.reference.delete() }
                    }
            } catch (_: Exception) { }
        }
    }

    override fun onCleared() {
        super.onCleared()
        historyListener?.remove()
    }
}

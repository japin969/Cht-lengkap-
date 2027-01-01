package com.jayra.app.ui.viewmodel

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jayra.app.data.ChatRepository
import com.jayra.app.data.ContactRepository
import com.jayra.app.data.UserRepository
import com.jayra.app.di.AppModule
import com.jayra.app.model.Chat
import com.jayra.app.model.ChatPolicy
import com.jayra.app.model.ChatRoomUiState
import com.jayra.app.security.EncryptedMediaHelper
import com.jayra.app.ui.chatroom.parseTaskChecklistFromText
import com.jayra.app.security.MediaUploadResult
import com.jayra.app.model.ChatTopic
import com.jayra.app.model.Contact
import com.jayra.app.model.Message
import com.jayra.app.model.MessageStatus
import com.jayra.app.model.RichTextEditorConfig
import com.jayra.app.model.RichTextFormatOption
import com.jayra.app.util.LocalNotificationManager
import com.jayra.app.util.MarkdownParser
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ChatRoomViewModel @JvmOverloads constructor(
    application: Application,
    private val chatRepository: ChatRepository = AppModule.chatRepository,
    private val contactRepository: ContactRepository = AppModule.contactRepository,
    private val firestore: FirebaseFirestore? = AppModule.provideFirestore(application),
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val userRepository: UserRepository = AppModule.userRepository
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow<ChatRoomUiState>(ChatRoomUiState.Loading)
    val uiState: StateFlow<ChatRoomUiState> = _uiState.asStateFlow()

    /** Raw send failure message for a one-time Toast ("Gagal Kirim: …"). */
    private val _sendError = MutableStateFlow<String?>(null)
    val sendError: StateFlow<String?> = _sendError.asStateFlow()

    private fun surfaceSendError(e: Throwable) {
        android.util.Log.e("CHAT_ERROR", e.message ?: e.toString(), e)
        _sendError.value = e.message ?: e.javaClass.simpleName
    }

    fun consumeSendError() {
        _sendError.value = null
    }

    private val _isLoadingOlderMessages = MutableStateFlow(false)
    val isLoadingOlderMessages: StateFlow<Boolean> = _isLoadingOlderMessages.asStateFlow()

    private val _hasOlderMessages = MutableStateFlow(false)
    val hasOlderMessages: StateFlow<Boolean> = _hasOlderMessages.asStateFlow()

    private val _editorValue = MutableStateFlow(TextFieldValue(""))
    val editorValue: StateFlow<TextFieldValue> = _editorValue.asStateFlow()

    private val _editorConfig = MutableStateFlow(RichTextEditorConfig())
    val editorConfig: StateFlow<RichTextEditorConfig> = _editorConfig.asStateFlow()

    private val _currentChat = MutableStateFlow<Chat?>(null)
    val currentChat: StateFlow<Chat?> = _currentChat.asStateFlow()

    private val _peerStatus = MutableStateFlow("")
    val peerStatus: StateFlow<String> = _peerStatus.asStateFlow()
    private var peerPresenceJob: Job? = null
    private var peerPresenceUid: String? = null
    private var peerProfileJob: Job? = null
    private var peerProfileUid: String? = null
    private var contactObserveJob: Job? = null

    private val _topics = MutableStateFlow(ChatTopic.DEFAULT_TOPICS)
    val topics: StateFlow<List<ChatTopic>> = _topics.asStateFlow()

    private val _selectedTopicId = MutableStateFlow(ChatTopic.GENERAL_TOPIC_ID)
    val selectedTopicId: StateFlow<String> = _selectedTopicId.asStateFlow()

    private val _isUploadingMedia = MutableStateFlow(false)
    val isUploadingMedia: StateFlow<Boolean> = _isUploadingMedia.asStateFlow()

    private val _editingMessage = MutableStateFlow<Message?>(null)
    val editingMessage: StateFlow<Message?> = _editingMessage.asStateFlow()

    private val _isChatMuted = MutableStateFlow(false)
    val isChatMuted: StateFlow<Boolean> = _isChatMuted.asStateFlow()

    private val _starredIds = MutableStateFlow<Set<String>>(emptySet())
    val starredIds: StateFlow<Set<String>> = _starredIds.asStateFlow()
    private var starsJob: Job? = null

    private val _chatPolicy = MutableStateFlow(ChatPolicy())
    val chatPolicy: StateFlow<ChatPolicy> = _chatPolicy.asStateFlow()
    private var policyJob: Job? = null
    private var expiryJob: Job? = null
    private var searchJob: Job? = null

    private val _pinAlert = MutableStateFlow<String?>(null)
    val pinAlert: StateFlow<String?> = _pinAlert.asStateFlow()

    fun consumePinAlert() {
        _pinAlert.value = null
    }

    data class ChatSearchState(
        val active: Boolean = false,
        val query: String = "",
        val resultIds: List<String> = emptyList(),
        val currentIndex: Int = 0
    ) {
        val currentMessageId: String? get() = resultIds.getOrNull(currentIndex)
        val total: Int get() = resultIds.size
    }

    private val _searchState = MutableStateFlow(ChatSearchState())
    val searchState: StateFlow<ChatSearchState> = _searchState.asStateFlow()

    private val _uploadStage = MutableStateFlow("Menyiapkan...")
    val uploadStage: StateFlow<String> = _uploadStage.asStateFlow()

    private val _uploadPercent = MutableStateFlow(-1)
    val uploadPercent: StateFlow<Int> = _uploadPercent.asStateFlow()

    private var uploadJob: Job? = null
    private var uploadSession: Any? = null
    private var currentChatId: String = ""
    private var cachedContact: Contact? = null
    private var allMessagesForChat: List<Message> = emptyList()
    private var typingJob: Job? = null
    private var chatMetadataJob: Job? = null
    private var messagesCollectionJob: Job? = null
    private var realtimeSyncJob: Job? = null
    private var messageSnapshotListener: ListenerRegistration? = null
    private val notifiedMessageIds = mutableSetOf<String>()

    fun initChat(rawChatId: String) {
        val chatId = chatRepository.resolveCanonicalChatId(rawChatId)
        if (currentChatId == chatId && (_uiState.value is ChatRoomUiState.Success || _uiState.value is ChatRoomUiState.Empty)) return
        currentChatId = chatId
        chatRepository.setActiveChatRoom(chatId)
        _isChatMuted.value = runCatching { chatRepository.isChatMuted(chatId) }.getOrDefault(false)
        _searchState.value = ChatSearchState()
        _isLoadingOlderMessages.value = false
        _hasOlderMessages.value = false
        com.jayra.app.data.MessageStarRepository.start()
        _starredIds.value = com.jayra.app.data.MessageStarRepository.idsFor(chatId)
        starsJob?.cancel()
        starsJob = viewModelScope.launch {
            com.jayra.app.data.MessageStarRepository.stars.collect {
                _starredIds.value = com.jayra.app.data.MessageStarRepository.idsFor(chatId)
            }
        }
        policyJob?.cancel()
        policyJob = viewModelScope.launch {
            try {
                chatRepository.observeChatPolicy(chatId).collect { policy ->
                    _chatPolicy.value = policy
                    applyTopicFilterAndEmitState()
                }
            } catch (_: Exception) {}
        }
        expiryJob?.cancel()
        expiryJob = viewModelScope.launch {
            runCatching { chatRepository.purgeExpiredMessages(currentChatId) }
            applyTopicFilterAndEmitState()
            while (true) {
                delay(15_000L)
                val expiredNow = allMessagesForChat.any { msg ->
                    val secs = msg.disappearingSeconds
                    secs != null && secs > 0L && msg.timestampMillis + secs * 1000L <= System.currentTimeMillis()
                }
                if (expiredNow) {
                    runCatching { chatRepository.purgeExpiredMessages(currentChatId) }
                    applyTopicFilterAndEmitState()
                }
            }
        }
        listenToTyping(chatId)
        _selectedTopicId.value = ChatTopic.GENERAL_TOPIC_ID
        _currentChat.value = chatRepository.getChatSnapshotById(chatId)
        viewModelScope.launch {
            try {
                chatRepository.ensurePrivateChatRoomEntry(chatId)
                if (_currentChat.value == null) {
                    _currentChat.value = chatRepository.getChatSnapshotByIdSuspend(chatId)
                }
                chatRepository.markAsRead(chatId)
            } catch (_: Exception) {}
        }
        observeChatMetadata(chatId)
        loadMessages(chatId)
    }

    private fun observeChatMetadata(chatId: String) {
        chatMetadataJob?.cancel()
        chatMetadataJob = viewModelScope.launch {
            chatRepository.observeChat(chatId).collect { chat ->
                val previousTopicsEnabled = _currentChat.value?.let { it.isGroup && it.hasTopics } ?: false
                _currentChat.value = chat
                val nowTopicsEnabled = chat?.let { it.isGroup && it.hasTopics } ?: false
                if (previousTopicsEnabled != nowTopicsEnabled && allMessagesForChat.isNotEmpty()) {
                    applyTopicFilterAndEmitState()
                }
                // Live presence & public profile for the peer (skipped for groups/self chats).
                val peerUid = chat?.otherUserId?.takeIf { it.isNotBlank() && it != chatRepository.currentUserId }
                if (peerUid != null && peerUid != peerPresenceUid) {
                    peerPresenceUid = peerUid
                    peerPresenceJob?.cancel()
                    peerPresenceJob = viewModelScope.launch {
                        try {
                            chatRepository.observePresence(peerUid).collect { label ->
                                _peerStatus.value = label
                            }
                        } catch (_: Exception) {
                            // Presence is best-effort; header falls back to contact status.
                        }
                    }
                }
                if (peerUid != null && peerUid != peerProfileUid) {
                    peerProfileUid = peerUid
                    peerProfileJob?.cancel()
                    peerProfileJob = viewModelScope.launch {
                        try {
                            userRepository.observePublicProfile(peerUid).collect { profile ->
                                if (profile != null && profile.displayName.isNotBlank()) {
                                    val base = cachedContact ?: contactRepository.getContactById(peerUid)
                                    val localAlias = contactRepository.getLocalAlias(chatId)
                                        ?: contactRepository.getLocalAlias(peerUid)
                                    cachedContact = base.copy(
                                        id = peerUid,
                                        name = localAlias ?: profile.displayName,
                                        hasLocalAlias = !localAlias.isNullOrBlank(),
                                        avatarUrl = profile.avatarUrl.ifBlank { base.avatarUrl }
                                    )
                                    applyTopicFilterAndEmitState()
                                }
                            }
                        } catch (_: Exception) {}
                    }
                }
            }
        }
    }

    fun onSelectTopic(topicId: String) {
        if (_selectedTopicId.value == topicId) return
        _selectedTopicId.value = topicId
        applyTopicFilterAndEmitState()
    }

    /**
     * 17.2 Memasang addSnapshotListener pada koleksi pesan Firestore.
     * Jika ada pesan baru dari pengguna lain dan aplikasi sedang berada di background,
     * panggil LocalNotificationManager.showMessageNotification(...).
     */
    private fun attachRealtimeBackgroundNotificationListener(chatId: String) {
        messageSnapshotListener?.remove()
        if (firestore == null || chatId.isBlank()) return

        var isInitialSnapshot = true
        val appContext = getApplication<Application>().applicationContext

        try {
            messageSnapshotListener = firestore.collection("chats")
                .document(chatId)
                .collection("messages")
                .orderBy("timestamp", Query.Direction.ASCENDING)
                .limitToLast(50)
                .addSnapshotListener { snapshot, error ->
                    if (error != null || snapshot == null) return@addSnapshotListener

                    if (isInitialSnapshot) {
                        isInitialSnapshot = false
                        snapshot.documents.forEach { notifiedMessageIds.add(it.id) }
                        return@addSnapshotListener
                    }

                    for (change in snapshot.documentChanges) {
                        if (change.type == DocumentChange.Type.ADDED) {
                            val doc = change.document
                            if (!notifiedMessageIds.add(doc.id)) continue
                            if (doc.getBoolean("isSystem") == true) continue

                            val senderId = doc.getString("senderId") ?: ""
                            if (senderId.isNotBlank() && senderId != chatRepository.currentUserId) {
                                if (LocalNotificationManager.isAppInBackground(appContext)) {
                                    // Never decrypt (or echo ciphertext) in a notification:
                                    // Signal payloads cannot be opened here, and legacy
                                    // decryption threw inside the snapshot listener.
                                    val plainText = "Pesan baru. Buka Jayra untuk membaca."
                                    val fallbackSender = contactRepository.getContactById(chatId).name
                                    val senderName = doc.getString("senderName")
                                        ?.takeIf { it.isNotBlank() }
                                        ?: fallbackSender

                                    LocalNotificationManager.showMessageNotification(
                                        context = appContext,
                                        chatId = chatId,
                                        senderName = senderName,
                                        messageText = plainText,
                                        messageId = doc.id
                                    )
                                }
                            }
                        }
                    }
                }
        } catch (_: Exception) {
            // Firestore belum aktif atau mode lokal; fallback ditangani di koleksi pesan
        }
    }

    fun loadMessages(rawChatId: String) {
        val chatId = chatRepository.resolveCanonicalChatId(rawChatId)
        // Offline-first: do NOT force Loading over cached Room messages.
        // The collector below seeds from the Room cache first and only shows
        // Loading when the cache is actually empty (no bubble flicker).
        val lookupId = if (chatId.startsWith("dm_")) {
            chatId.removePrefix("dm_").split("_", limit = 2)
                .firstOrNull { it.isNotBlank() && it != chatRepository.currentUserId }
                ?: chatId
        } else {
            chatId
        }
        val contact = contactRepository.getContactById(lookupId)
        cachedContact = contact
        contactObserveJob?.cancel()
        contactObserveJob = viewModelScope.launch {
            contactRepository.observeContact(lookupId).collect { updated ->
                val aliasFromChat = contactRepository.getLocalAlias(chatId)
                cachedContact = if (!aliasFromChat.isNullOrBlank()) {
                    updated.copy(name = aliasFromChat, hasLocalAlias = true)
                } else {
                    updated
                }
                applyTopicFilterAndEmitState()
            }
        }
        val appContext = getApplication<Application>().applicationContext
        var isFirstEmission = true

        // Wire Firestore -> Room sync (decrypt + insert). Previously nothing called
        // observeRealtimeMessages, so incoming messages never reached this screen.
        realtimeSyncJob?.cancel()
        realtimeSyncJob = viewModelScope.launch {
            try {
                chatRepository.observeRealtimeMessages(chatId).collect { }
            } catch (_: Exception) {
                // Room flow remains the UI source; sync retries on reopen.
            }
        }

        messagesCollectionJob?.cancel()
        messagesCollectionJob = viewModelScope.launch {
            try {
                // Seed instantly from Room (local cache) before collecting the
                // live flow: cached bubbles render immediately, network sync
                // continues in realtimeSyncJob above without clearing them.
                val cached = chatRepository.getMessages(chatId).first()
                if (cached.isEmpty()) {
                    _uiState.value = ChatRoomUiState.Loading
                } else {
                    allMessagesForChat = cached
                    applyTopicFilterAndEmitState()
                }
                chatRepository.getMessages(chatId).collect { messages ->
                    if (isFirstEmission) {
                        isFirstEmission = false
                        messages.forEach { notifiedMessageIds.add(it.id) }
                        if (messages.any { it.senderId != chatRepository.currentUserId && it.senderId != "system" && it.status != MessageStatus.READ }) {
                            viewModelScope.launch { runCatching { chatRepository.markAsRead(chatId) } }
                        }
                    } else {
                        val newestForeignMessages = messages.filter { msg ->
                            msg.senderId != chatRepository.currentUserId &&
                                notifiedMessageIds.add(msg.id)
                        }
                        if (newestForeignMessages.isNotEmpty() &&
                            LocalNotificationManager.isAppInBackground(appContext)
                        ) {
                            newestForeignMessages.forEach { msg ->
                                LocalNotificationManager.showMessageNotification(
                                    context = appContext,
                                    chatId = chatId,
                                    senderName = msg.senderName.ifBlank { contact.name },
                                    messageText = msg.text,
                                    messageId = msg.id
                                )
                            }
                        } else if (newestForeignMessages.isNotEmpty()) {
                            // Room is being viewed in foreground: mark read now
                            // (clears badge and sends read receipts to senders).
                            viewModelScope.launch {
                                try { chatRepository.markAsRead(chatId) } catch (_: Exception) {}
                            }
                        }
                    }

                    allMessagesForChat = messages
                    _hasOlderMessages.value = chatRepository.hasOlderMessages(chatId)
                    applyTopicFilterAndEmitState()
                }
            } catch (e: Exception) {
                _uiState.value = ChatRoomUiState.Error(e.message ?: "Gagal memuat pesan")
            }
        }
    }

    fun loadOlderMessages() {
        val chatId = currentChatId
        if (chatId.isBlank() ||
            _isLoadingOlderMessages.value ||
            !_hasOlderMessages.value
        ) return

        viewModelScope.launch {
            _isLoadingOlderMessages.value = true
            try {
                val page = chatRepository.loadOlderMessages(chatId)
                _hasOlderMessages.value = page.hasMore ||
                    chatRepository.hasOlderMessages(chatId)
            } catch (_: Exception) {
                // Keep the flag enabled so the user can retry by scrolling up again.
            } finally {
                _isLoadingOlderMessages.value = false
            }
        }
    }

    private fun applyTopicFilterAndEmitState() {
        val chat = _currentChat.value
        val topicFilteringActive = chat?.isGroup == true && chat.hasTopics
        val activeTopic = _selectedTopicId.value
        val now = System.currentTimeMillis()
        val notExpired = allMessagesForChat.filter { msg ->
            val secs = msg.disappearingSeconds
            secs == null || secs <= 0L || msg.timestampMillis + secs * 1000L > now
        }
        val filtered = if (topicFilteringActive) {
            notExpired.filter { it.topicId == activeTopic }
        } else {
            notExpired
        }

        if (filtered.isEmpty()) {
            _uiState.value = ChatRoomUiState.Empty
        } else {
            val currentSuccess = _uiState.value as? ChatRoomUiState.Success
            val contact = cachedContact ?: contactRepository.getContactById(currentChatId)
            _uiState.value = ChatRoomUiState.Success(
                messages = filtered,
                isTyping = currentSuccess?.isTyping ?: false,
                replyTo = currentSuccess?.replyTo,
                contact = contact
            )
        }
        refreshSearchResults()
    }

    private fun refreshSearchResults() {
        val state = _searchState.value
        if (!state.active) return
        val query = state.query.trim()
        if (query.isEmpty()) {
            if (state.resultIds.isNotEmpty() || state.currentIndex != 0) {
                _searchState.value = state.copy(resultIds = emptyList(), currentIndex = 0)
            }
            return
        }
        val previousId = state.currentMessageId
        val chat = _currentChat.value
        val topicActive = chat?.isGroup == true && chat.hasTopics
        val now = System.currentTimeMillis()
        val pool = allMessagesForChat.filter { msg ->
            val secs = msg.disappearingSeconds
            secs == null || secs <= 0L || msg.timestampMillis + secs * 1000L > now
        }.let { list ->
            if (topicActive) list.filter { it.topicId == _selectedTopicId.value } else list
        }
        val matches = pool.filter { msg ->
            if (!msg.systemText.isNullOrBlank()) return@filter false
            val payload = EncryptedMediaHelper.parseMediaPayload(msg.text)
            val haystack = if (payload != null) {
                // Never search ciphertext/payload keys; only the visible caption/name.
                buildString {
                    append(payload.fileName)
                    append(' ')
                    append(EncryptedMediaHelper.formatMediaPreview(msg.text))
                }
            } else {
                msg.text
            }
            haystack.contains(query, ignoreCase = true)
        }.map { it.id }
        val foundIndex = if (previousId != null) matches.indexOf(previousId) else -1
        val newIndex = foundIndex.takeIf { it >= 0 }
            ?: state.currentIndex.coerceIn(0, (matches.size - 1).coerceAtLeast(0))
        _searchState.value = state.copy(resultIds = matches, currentIndex = if (matches.isEmpty()) 0 else newIndex)
    }

    fun openSearch() {
        _searchState.value = _searchState.value.copy(active = true)
    }

    fun closeSearch() {
        _searchState.value = ChatSearchState()
    }

    fun onSearchQueryChange(query: String) {
        _searchState.value = _searchState.value.copy(active = true, query = query, currentIndex = 0)
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(160L)
            withContext(kotlinx.coroutines.Dispatchers.Default) { refreshSearchResults() }
        }
    }

    fun selectSearchResult(index: Int) {
        val state = _searchState.value
        if (index in state.resultIds.indices) {
            _searchState.value = state.copy(currentIndex = index)
        }
    }

    fun nextSearchResult() {
        val state = _searchState.value
        if (state.total == 0) return
        _searchState.value = state.copy(currentIndex = (state.currentIndex + 1) % state.total)
    }

    fun prevSearchResult() {
        val state = _searchState.value
        if (state.total == 0) return
        _searchState.value = state.copy(currentIndex = (state.currentIndex - 1 + state.total) % state.total)
    }

    fun toggleMute() {
        if (currentChatId.isBlank()) return
        val next = !_isChatMuted.value
        _isChatMuted.value = next
        viewModelScope.launch {
            try {
                chatRepository.setChatMuted(currentChatId, next)
            } catch (e: Exception) {
                _isChatMuted.value = !next
                _sendError.value = e.message ?: "Gagal mengubah status bisukan"
            }
        }
    }

    fun clearChat() {
        if (currentChatId.isBlank()) return
        viewModelScope.launch {
            try {
                chatRepository.clearChatForMe(currentChatId)
                _searchState.value = ChatSearchState()
            } catch (e: Exception) {
                _sendError.value = e.message ?: "Gagal membersihkan riwayat"
            }
        }
    }

    fun onEditorValueChange(newValue: TextFieldValue) {
        val previousText = _editorValue.value.text
        _editorValue.value = newValue
        if (newValue.text != previousText && newValue.text.isNotBlank()) {
            onTyping()
        }
    }

    fun onApplyFormat(option: RichTextFormatOption) {
        _editorValue.update { current ->
            MarkdownParser.applyFormatting(current, option)
        }
    }

    fun onSendCurrentMessage() {
        val currentText = _editorValue.value.text
        if (currentText.isBlank()) return
        _editorValue.value = TextFieldValue("")
        onSendMessage(currentText)
    }

    fun onSendMessage(text: String) {
        val trimmed = text.trim()
        if (trimmed.isBlank()) return
        if (_editorValue.value.text == text) {
            _editorValue.value = TextFieldValue("")
        }

        val currentState = _uiState.value as? ChatRoomUiState.Success
        val replyToMsg = currentState?.replyTo
        val activeTopicId = if (_currentChat.value?.isGroup == true && _currentChat.value?.hasTopics == true) {
            _selectedTopicId.value
        } else {
            ChatTopic.GENERAL_TOPIC_ID
        }

        viewModelScope.launch {
            try {
                _uiState.update { state ->
                    if (state is ChatRoomUiState.Success) state.copy(replyTo = null) else state
                }

                chatRepository.sendMessage(
                    chatId = currentChatId,
                    text = trimmed,
                    replyTo = replyToMsg,
                    topicId = activeTopicId,
                    disappearingSeconds = disappearingSecondsForCurrentChat()
                )

                // Pesan sudah disimpan Room dengan status SENDING → SENT / FAILED
                // oleh ChatRepository; UI akan otomatis terupdate melalui Flow.
            } catch (e: Exception) {
                // ChatRepository sudah mencatat status FAILED + error asli ke
                // Room; tampilkan juga sebagai Toast agar kegagalan terlihat
                // tanpa harus mengetuk bubble.
                surfaceSendError(e)
            }
        }
    }

    fun onSendVoiceNote(filePath: String, durationMillis: Long, waveform: List<Float>) {
        if (currentChatId.isBlank() || filePath.isBlank() || durationMillis < 300L) return
        val activeTopicId = if (_currentChat.value?.isGroup == true && _currentChat.value?.hasTopics == true) {
            _selectedTopicId.value
        } else {
            ChatTopic.GENERAL_TOPIC_ID
        }
        uploadJob?.cancel()
        val session = Any()
        uploadSession = session
        uploadJob = viewModelScope.launch {
            _isUploadingMedia.value = true
            _uploadStage.value = "Menyiapkan..."
            _uploadPercent.value = -1
            try {
                chatRepository.sendVoiceNoteMessage(
                    chatId = currentChatId,
                    filePath = filePath,
                    durationMillis = durationMillis,
                    waveform = waveform,
                    topicId = activeTopicId,
                    disappearingSeconds = disappearingSecondsForCurrentChat()
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                surfaceSendError(e)
            } finally {
                if (uploadSession === session) {
                    _isUploadingMedia.value = false
                    _uploadStage.value = "Menyiapkan..."
                    _uploadPercent.value = -1
                }
            }
        }
    }

    fun onRetrySend(messageId: String) {
        val chatId = currentChatId
        if (chatId.isBlank()) return
        viewModelScope.launch {
            try {
                chatRepository.resendMessage(chatId, messageId)
            } catch (e: Exception) {
                surfaceSendError(e)
            }
        }
    }

    fun setTyping(isTyping: Boolean) {
        // Update local state
        _uiState.update { state ->
            if (state is ChatRoomUiState.Success) state.copy(isTyping = isTyping) else state
        }
        // Sync ke Firestore
        val chatId = currentChatId
        val uid = auth.currentUser?.uid
        if (chatId.isNotBlank() && uid != null) {
            viewModelScope.launch {
                try {
                    chatRepository.setTyping(chatId, uid, isTyping)
                } catch (_: Exception) {
                    // Ignore typing sync failure
                }
            }
        }
    }

    fun onTyping() {
        val chatId = (currentChat.value?.id ?: currentChatId ?: return)
        val uid = auth.currentUser?.uid ?: return
        
        typingJob?.cancel()
        typingJob = viewModelScope.launch {
            chatRepository.setTyping(chatId, uid, true)
            delay(3000L)
            chatRepository.setTyping(chatId, uid, false)
        }
    }

    // Listener diletakkan di init block ViewModel
    private fun listenToTyping(chatId: String) {
        viewModelScope.launch {
            chatRepository.observeTyping(chatId).collect { typingUsers ->
                val othersTyping = typingUsers.filter { it != auth.currentUser?.uid }
                _uiState.update { state ->
                    if (state is ChatRoomUiState.Success) state.copy(isTyping = othersTyping.isNotEmpty()) else state
                }
            }
        }
    }

    fun onReply(message: Message?) {
        _uiState.update { state ->
            if (state is ChatRoomUiState.Success) state.copy(replyTo = message) else state
        }
    }

    fun onEditMessage(message: Message) {
        if (currentChatId.isBlank()) return
        // Only the sender may edit their own text message.
        if (!message.isMine && message.senderId != chatRepository.currentUserId) return
        _editingMessage.value = message
        _editorValue.value = TextFieldValue(message.text)
    }

    fun cancelEditMessage() {
        _editingMessage.value = null
        _editorValue.value = TextFieldValue("")
    }

    fun saveEditMessage() {
        val message = _editingMessage.value ?: return
        val newText = _editorValue.value.text.trim()
        if (newText.isBlank()) return
        if (!message.isMine && message.senderId != chatRepository.currentUserId) {
            _sendError.value = "Hanya pengirim yang dapat mengedit pesan."
            return
        }
        viewModelScope.launch {
            try {
                chatRepository.editMessage(currentChatId, message.id, newText)
                _editingMessage.value = null
                _editorValue.value = TextFieldValue("")
            } catch (e: Exception) {
                _sendError.value = e.message ?: "Gagal mengedit pesan"
            }
        }
    }

    fun onPinMessage(message: Message, durationHours: Long = 0L) {
        if (currentChatId.isBlank()) return
        val currentlyActive = message.isPinActive(System.currentTimeMillis())
        viewModelScope.launch {
            try {
                if (!currentlyActive) {
                    val now = System.currentTimeMillis()
                    val activeCount = allMessagesForChat.count { it.id != message.id && it.isPinActive(now) }
                    if (!com.jayra.app.model.PinLogic.canPinAnother(activeCount)) {
                        _pinAlert.value = "Anda dapat menyematkan maksimal ${ChatRepository.MAX_PINNED_MESSAGES} pesan di chat ini. Lepas salah satu sematan terlebih dahulu."
                        return@launch
                    }
                }
                chatRepository.pinMessage(
                    chatId = currentChatId,
                    messageId = message.id,
                    pinned = !currentlyActive,
                    durationHours = durationHours
                )
            } catch (e: Exception) {
                _sendError.value = e.message ?: "Gagal menyematkan pesan"
            }
        }
    }

    fun onReaction(messageId: String, emoji: String) {
        if (currentChatId.isBlank()) return
        viewModelScope.launch {
            try {
                chatRepository.addReaction(currentChatId, messageId, emoji)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _sendError.value = e.message ?: "Gagal memberi reaksi"
            }
        }
    }

    fun onToggleChecklistItem(messageId: String, itemId: String) {
        if (currentChatId.isBlank()) return
        viewModelScope.launch {
            try {
                val msg = allMessagesForChat.firstOrNull { it.id == messageId }
                val baseItems = if (!msg?.checklistItems.isNullOrEmpty()) {
                    msg!!.checklistItems
                } else {
                    parseTaskChecklistFromText(msg?.text.orEmpty(), messageId)?.items.orEmpty()
                }
                if (baseItems.isEmpty()) return@launch
                val toggled = baseItems.map { item ->
                    if (item.id == itemId) item.copy(isDone = !item.isDone) else item
                }
                chatRepository.toggleChecklistItem(currentChatId, messageId, itemId, toggled)
            } catch (e: Exception) {
                _sendError.value = e.message ?: "Gagal memperbarui tugas"
            }
        }
    }

    fun onDelete(messageId: String, forEveryone: Boolean = false) {
        if (currentChatId.isBlank()) return
        viewModelScope.launch {
            try {
                chatRepository.deleteMessage(
                    currentChatId,
                    messageId,
                    if (forEveryone) com.jayra.app.model.DeleteScope.FOR_EVERYONE else com.jayra.app.model.DeleteScope.FOR_ME
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _sendError.value = e.message ?: "Gagal menghapus pesan"
            }
        }
    }

    /**
     * Deletes and returns whether the operation succeeded. The UI only shows
     * the undo snackbar after this returns true, so a failed "delete for
     * everyone" can never be undone into a re-insert.
     */
    suspend fun deleteMessageConfirmed(messageId: String, forEveryone: Boolean): Boolean {
        if (currentChatId.isBlank()) return false
        return try {
            chatRepository.deleteMessage(
                currentChatId,
                messageId,
                if (forEveryone) com.jayra.app.model.DeleteScope.FOR_EVERYONE else com.jayra.app.model.DeleteScope.FOR_ME
            )
            true
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            _sendError.value = e.message ?: "Gagal menghapus pesan"
            false
        }
    }

    fun onUndoDelete(messageId: String, forEveryone: Boolean = false) {
        if (currentChatId.isBlank()) return
        viewModelScope.launch {
            try {
                chatRepository.restoreMessage(
                    currentChatId,
                    messageId,
                    if (forEveryone) com.jayra.app.model.DeleteScope.FOR_EVERYONE else com.jayra.app.model.DeleteScope.FOR_ME
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _sendError.value = e.message ?: "Gagal mengembalikan pesan"
            }
        }
    }

    fun toggleStarMessage(messageId: String) {
        if (currentChatId.isBlank() || messageId.isBlank()) return
        com.jayra.app.data.MessageStarRepository.start()
        com.jayra.app.data.MessageStarRepository.toggle(currentChatId, messageId)
        _starredIds.value = com.jayra.app.data.MessageStarRepository.idsFor(currentChatId)
    }

    private fun disappearingSecondsForCurrentChat(): Long? {
        _chatPolicy.value.disappearingSeconds?.let { return it }
        val direct = runCatching { contactRepository.getContactById(currentChatId) }.getOrNull()
        var duration = direct?.disappearingDuration ?: "Mati"
        if (duration == "Mati") {
            val lookupId = if (currentChatId.startsWith("dm_")) {
                currentChatId.removePrefix("dm_").split("_", limit = 2)
                    .firstOrNull { it.isNotBlank() && it != chatRepository.currentUserId }
                    ?: currentChatId
            } else currentChatId
            duration = runCatching { contactRepository.getContactById(lookupId).disappearingDuration }
                .getOrDefault("Mati")
        }
        return when (duration) {
            "24 Jam" -> 24L * 60L * 60L
            "7 Hari" -> 7L * 24L * 60L * 60L
            "90 Hari" -> 90L * 24L * 60L * 60L
            else -> null
        }
    }

    fun seedDemoMessages() {
        if (currentChatId.isNotBlank()) {
            chatRepository.seedDemoMessages(currentChatId)
        }
    }

    fun onRetry() {
        if (currentChatId.isNotEmpty()) {
            loadMessages(currentChatId)
        }
    }

    fun cancelUpload() {
        uploadSession = null
        uploadJob?.cancel()
        uploadJob = null
        _isUploadingMedia.value = false
        _uploadStage.value = "Menyiapkan..."
        _uploadPercent.value = -1
    }

    fun uploadMedia(
        context: Context,
        uri: Uri,
        mediaType: String,
        onResult: (MediaUploadResult) -> Unit
    ) {
        uploadJob?.cancel()
        val session = Any()
        uploadSession = session
        uploadJob = viewModelScope.launch {
            _isUploadingMedia.value = true
            _uploadStage.value = "Menyiapkan..."
            _uploadPercent.value = 0
            val result = try {
                EncryptedMediaHelper.encryptAndUploadAttachmentWithResult(
                    context = context,
                    uri = uri,
                    type = mediaType,
                    onProgress = { stage, pct ->
                        if (uploadSession === session) {
                            _uploadStage.value = stage
                            _uploadPercent.value = pct
                        }
                    }
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } finally {
                if (uploadSession === session) {
                    _isUploadingMedia.value = false
                    _uploadPercent.value = -1
                    _uploadStage.value = "Menyiapkan..."
                }
            }
            if (uploadSession === session) {
                uploadSession = null
                onResult(result)
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        chatRepository.setActiveChatRoom(null)
        messageSnapshotListener?.remove()
        chatMetadataJob?.cancel()
        messagesCollectionJob?.cancel()
        realtimeSyncJob?.cancel()
        typingJob?.cancel()
        peerPresenceJob?.cancel()
        peerProfileJob?.cancel()
        contactObserveJob?.cancel()
    }
}

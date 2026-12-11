package com.jayra.app.data

import com.jayra.app.data.local.ChatDao
import com.jayra.app.data.local.ChatEntity
import com.jayra.app.data.local.Converters
import com.jayra.app.data.local.MessageDao
import com.jayra.app.data.local.MessageEntity
import com.jayra.app.model.ChecklistItem
import com.jayra.app.model.Chat
import com.jayra.app.model.Message
import com.jayra.app.model.MessageStatus
import com.jayra.app.model.MessageType
import com.jayra.app.model.Reaction
import android.util.Log
import com.jayra.app.security.EncryptionHelper
import com.jayra.app.security.SignalE2eeManager
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QueryDocumentSnapshot
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.google.android.gms.tasks.Tasks
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class ChatRepository(
    private val chatDao: ChatDao,
    private val messageDao: MessageDao,
    private val firestore: FirebaseFirestore? = com.jayra.app.di.AppModule.firestore,
    private val auth: FirebaseAuth? = try { FirebaseAuth.getInstance() } catch (_: Exception) { null },
    private val signalE2eeManager: SignalE2eeManager? = null
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun cacheText(value: String): String =
        signalE2eeManager?.encryptLocalCache(currentUserId, value) ?: value

    private fun revealText(value: String): String =
        runCatching {
            signalE2eeManager?.decryptLocalCache(currentUserId, value) ?: value
        }.getOrElse {
            "🔒 Data lokal terkunci untuk akun ini"
        }

    private fun isDirectPrivateChat(chat: ChatEntity, uid: String): Boolean {
        if (chat.isGroup || chat.isChannel) return false
        val participantIds = Converters().listStringFromDb(chat.participants).distinct()
        if (participantIds.size == 1 || participantIds.size > 2) return false
        if (participantIds.size == 2) return uid in participantIds
        // Older direct-chat rows may not yet have the participant cache. Treat an unknown
        // non-self room as private and fail closed if its recipient identity is unavailable.
        return chat.chatId != uid
    }

    private suspend fun chatIsPrivateOneToOne(chatId: String): Boolean {
        val chat = withContext(Dispatchers.IO) { chatDao.getChat(chatId).firstOrNull() } ?: return false
        return isDirectPrivateChat(chat, currentUserId)
    }

    private suspend fun rejectUnsupportedPrivateMessageType(chatId: String, type: String) {
        if (chatIsPrivateOneToOne(chatId)) {
            throw IllegalStateException("$type untuk chat pribadi belum memakai enkripsi Signal. Fitur ini dinonaktifkan agar tidak mengirim data tanpa E2EE.")
        }
    }

    private val ensuredChatDocs = mutableSetOf<String>()

    /**
     * Creates the Firestore chats/{chatId} document if absent, with exactly the
     * fields firestore.rules accepts. Message creation is denied when the chat
     * document does not exist, and previously nothing in 1:1 flows created it
     * (createGroupChat sent the domain Chat object, whose extra fields the rules
     * reject), which surfaced as permanently FAILED outgoing bubbles.
     */
    private suspend fun ensureFirestoreChatDoc(
        chatId: String,
        name: String,
        participants: List<String>,
        isGroup: Boolean,
        hasTopics: Boolean = false
    ) {
        val db = firestore ?: return
        if (chatId in ensuredChatDocs) return
        val uid = auth?.currentUser?.uid ?: return
        if (uid !in participants) return
        val ref = db.collection("chats").document(chatId)
        val snapshot = withContext(Dispatchers.IO) { Tasks.await(ref.get()) }
        if (!snapshot.exists()) {
            val payload = mapOf<String, Any>(
                "id" to chatId,
                "name" to name.ifBlank { chatId }.take(120),
                "participants" to participants.distinct().take(50),
                "isGroup" to isGroup,
                "hasTopics" to hasTopics,
                "isChannel" to false,
                "lastMessage" to "",
                "timestamp" to "",
                "unreadCount" to 0,
                "isRead" to true
            )
            withContext(Dispatchers.IO) { Tasks.await(ref.set(payload)) }
        }
        ensuredChatDocs.add(chatId)
    }

    /**
     * Ensures local Room metadata and the Firestore document for a 1:1 chat with
     * [otherUserId], under the deterministic shared chatId, and migrates any
     * legacy mirrored Room row (chatId == peer uid) including its messages.
     */
    suspend fun ensureDirectChat(otherUserId: String, otherUserName: String = ""): String {
        val uid = auth?.currentUser?.uid ?: currentUserId
        require(otherUserId.isNotBlank() && otherUserId != uid) {
            "Identitas lawan chat pribadi tidak valid."
        }
        val chatId = directChatId(uid, otherUserId)
        val participantsDb = Converters().listStringToDb(listOf(uid, otherUserId)) ?: ""
        withContext(Dispatchers.IO) {
            val existing = chatDao.getChat(chatId).firstOrNull()
            if (existing == null) {
                val legacy = chatDao.getChat(otherUserId).firstOrNull()
                if (legacy != null && !legacy.isGroup && !legacy.isChannel) {
                    chatDao.insertChat(
                        legacy.copy(
                            chatId = chatId,
                            otherUserId = otherUserId,
                            otherUserName = legacy.otherUserName.ifBlank { otherUserName.ifBlank { otherUserId } },
                            participants = participantsDb
                        )
                    )
                    messageDao.moveMessagesToChat(otherUserId, chatId)
                    chatDao.deleteChat(otherUserId)
                } else {
                    chatDao.insertChat(
                        ChatEntity(
                            chatId = chatId,
                            otherUserId = otherUserId,
                            otherUserName = otherUserName.ifBlank { otherUserId },
                            participants = participantsDb,
                            lastMessageTime = System.currentTimeMillis(),
                            timestampMillis = System.currentTimeMillis()
                        )
                    )
                }
            } else if (existing.otherUserId.isBlank() ||
                Converters().listStringFromDb(existing.participants).distinct().size < 2
            ) {
                chatDao.insertChat(
                    existing.copy(
                        otherUserId = otherUserId,
                        otherUserName = existing.otherUserName.ifBlank { otherUserName.ifBlank { otherUserId } },
                        participants = participantsDb
                    )
                )
            }
        }
        ensureFirestoreChatDoc(
            chatId = chatId,
            name = otherUserName.ifBlank { otherUserId },
            participants = listOf(uid, otherUserId),
            isGroup = false
        )
        return chatId
    }

    /**
     * Maps a navigation chatId to the effective chat id. Contacts/members entry
     * points pass the peer uid as chatId; each side previously opened its own
     * mirrored room (my uid vs peer uid), so messages never met. Direct chats
     * are normalized to the deterministic shared id; group/channel ids and
     * shared legacy ids are left untouched.
     */
    suspend fun resolveEffectiveDirectChatId(chatId: String, otherUserNameHint: String = ""): String {
        val uid = auth?.currentUser?.uid ?: currentUserId
        if (chatId.isBlank() || chatId == uid) return chatId
        val row = withContext(Dispatchers.IO) { chatDao.getChat(chatId).firstOrNull() }
        if (row != null) {
            if (row.isGroup || row.isChannel) return chatId
            val other = row.otherUserId.ifBlank { chatId }
            if (other.isBlank() || other == uid) return chatId
            return if (chatId == other) {
                ensureDirectChat(other, row.otherUserName.ifBlank { otherUserNameHint })
            } else {
                chatId
            }
        }
        return ensureDirectChat(chatId, otherUserNameHint)
    }

    val currentUserId: String
        get() = auth?.currentUser?.uid ?: "user_telegram_me"

    private val _deletedIds = mutableSetOf<String>()
    private val oldestMessageCursor = mutableMapOf<String, QueryDocumentSnapshot>()
    private val exhaustedMessageHistory = mutableSetOf<String>()
    private val sendingInFlight = mutableSetOf<String>()

    // -------------------------------------------------------------------------
    // Konversi entitas Room <-> model domain
    // -------------------------------------------------------------------------

    private fun toChatEntity(chat: Chat): ChatEntity =
        ChatEntity(
            chatId = chat.id,
            otherUserId = chat.otherUserId,
            otherUserName = chat.otherUserName,
            avatarUrl = chat.avatarUrl,
            lastMessage = cacheText(chat.lastMessage),
            lastMessageTime = chat.lastMessageTime,
            unreadCount = chat.unreadCount,
            isPinned = chat.isPinned,
            isMuted = chat.isMuted,
            isRead = chat.isRead,
            isGroup = chat.isGroup,
            hasTopics = chat.hasTopics,
            isChannel = chat.isChannel,
            isArchived = chat.isArchived,
            isFavorite = chat.isFavorite,
            hasDraft = chat.hasDraft,
            draftText = cacheText(chat.draftText),
            isOnline = chat.isOnline,
            lastMessageStatus = chat.lastMessageStatus.name,
            lastMessageIsOutgoing = chat.lastMessageIsOutgoing,
            participants = Converters().listStringToDb(chat.participants) ?: "",
            timestampMillis = chat.timestampMillis
        )

    private fun toChat(entity: ChatEntity): Chat =
        Chat(
            id = entity.chatId,
            name = entity.otherUserName.ifBlank { entity.chatId },
            avatarUrl = entity.avatarUrl,
            otherUserId = entity.otherUserId,
            otherUserName = entity.otherUserName,
            lastMessage = revealText(entity.lastMessage),
            timestamp = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(entity.lastMessageTime)),
            lastMessageTime = entity.lastMessageTime,
            unreadCount = entity.unreadCount,
            isPinned = entity.isPinned,
            isMuted = entity.isMuted,
            isRead = entity.isRead,
            isGroup = entity.isGroup,
            hasTopics = entity.hasTopics,
            isChannel = entity.isChannel,
            participants = Converters().listStringFromDb(entity.participants),
            isArchived = entity.isArchived,
            isFavorite = entity.isFavorite,
            hasDraft = entity.hasDraft,
            draftText = revealText(entity.draftText),
            isOnline = entity.isOnline,
            lastMessageStatus = MessageStatus.valueOf(entity.lastMessageStatus),
            lastMessageIsOutgoing = entity.lastMessageIsOutgoing,
            timestampMillis = entity.timestampMillis
        )

    private fun toMessageEntity(msg: Message): MessageEntity =
        MessageEntity(
            id = msg.id,
            chatId = msg.chatId,
            senderId = msg.senderId,
            senderName = msg.senderName,
            receiverId = msg.receiverId,
            text = cacheText(msg.text),
            type = msg.type.name,
            timestamp = msg.timestampMillis,
            status = msg.status.name,
            replyToId = msg.replyToId,
            replyToText = msg.replyToText?.let(::cacheText),
            replyToSender = msg.replyToSender,
            forwardedFrom = msg.forwardedFrom,
            topicId = msg.topicId,
            checklistTitle = msg.checklistTitle,
            checklistItems = Converters().checklistItemsToDb(msg.checklistItems) ?: "",
            allowOthersToToggle = msg.allowOthersToToggle,
            voiceFilePath = msg.voiceFilePath,
            voiceDurationMillis = msg.voiceDurationMillis,
            voiceWaveform = Converters().listFloatToDb(msg.voiceWaveform) ?: "",
            mediaUrl = msg.mediaUrl,
            mediaType = msg.mediaType,
            stickerUrl = msg.stickerUrl,
            gifUrl = msg.gifUrl,
            linkPreviewTitle = msg.linkPreviewTitle?.let(::cacheText),
            linkPreviewDescription = msg.linkPreviewDescription?.let(::cacheText),
            linkPreviewImageUrl = msg.linkPreviewImageUrl,
            systemText = msg.systemText,
            disappearingSeconds = msg.disappearingSeconds
        )

    private fun toMessage(entity: MessageEntity): Message =
        Message(
            id = entity.id,
            chatId = entity.chatId,
            senderId = entity.senderId,
            senderName = entity.senderName,
            receiverId = entity.receiverId,
            text = revealText(entity.text),
            type = MessageType.valueOf(entity.type),
            timestamp = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(entity.timestamp)),
            timestampMillis = entity.timestamp,
            dateGroup = "Today",
            status = MessageStatus.valueOf(entity.status),
            isMine = entity.senderId == currentUserId,
            replyToId = entity.replyToId,
            replyToText = entity.replyToText?.let(::revealText),
            replyToSender = entity.replyToSender,
            reactions = emptyList(),
            forwardedFrom = entity.forwardedFrom,
            topicId = entity.topicId,
            checklistTitle = entity.checklistTitle,
            checklistItems = Converters().checklistItemsFromDb(entity.checklistItems),
            allowOthersToToggle = entity.allowOthersToToggle,
            voiceFilePath = entity.voiceFilePath,
            voiceDurationMillis = entity.voiceDurationMillis,
            voiceWaveform = Converters().listFloatFromDb(entity.voiceWaveform),
            mediaUrl = entity.mediaUrl,
            mediaType = entity.mediaType,
            stickerUrl = entity.stickerUrl,
            gifUrl = entity.gifUrl,
            linkPreviewTitle = entity.linkPreviewTitle?.let(::revealText),
            linkPreviewDescription = entity.linkPreviewDescription?.let(::revealText),
            linkPreviewImageUrl = entity.linkPreviewImageUrl,
            systemText = entity.systemText,
            disappearingSeconds = entity.disappearingSeconds
        )

    // -------------------------------------------------------------------------
    // Daftar obrolan (source of truth: Room)
    // -------------------------------------------------------------------------

    fun getChats(): Flow<List<Chat>> = chatDao.getAllChats().map { entities ->
        entities.map { toChat(it) }
    }

    fun getNonArchivedChats(): Flow<List<Chat>> = chatDao.getNonArchivedChats().map { entities ->
        entities.map { toChat(it) }
    }

    suspend fun getChatSnapshotByIdSuspend(chatId: String): Chat? =
        withContext(Dispatchers.IO) { chatDao.getChat(chatId).firstOrNull()?.let { toChat(it) } }

    fun getChatSnapshotById(chatId: String): Chat? {
        // Sinkron langsung (non-suspend) untuk inisialisasi UI cepat; Room di-akses via dispatcher.
        var result: Chat? = null
        scope.launch {
            result = withContext(Dispatchers.IO) { chatDao.getChat(chatId).firstOrNull()?.let { toChat(it) } }
        }
        // Tidak ada cara sinkron benar dari Room tanpa suspend; kembalikan null jika belum siap,
        // UI akan mengamati observeChat melalui Flow.
        return null
    }

    fun observeChat(chatId: String): Flow<Chat?> = chatDao.getChat(chatId).map { entity ->
        entity?.let { toChat(it) }
    }

    // -------------------------------------------------------------------------
    // Pesan (source of truth: Room)
    // -------------------------------------------------------------------------

    fun getMessages(chatId: String): Flow<List<Message>> = messageDao.getMessagesForChat(chatId).map { entities ->
        entities.map { toMessage(it) }
    }

    fun hasOlderMessages(chatId: String): Boolean =
        oldestMessageCursor.containsKey(chatId) && chatId !in exhaustedMessageHistory

    suspend fun loadOlderMessages(chatId: String): OlderMessagePage {
        if (firestore == null || chatId in exhaustedMessageHistory) {
            return OlderMessagePage(emptyList(), hasMore = false)
        }
        val cursor = oldestMessageCursor[chatId]
            ?: return OlderMessagePage(emptyList(), hasMore = false)
        val documents = firestore.collection("chats")
            .document(chatId)
            .collection("messages")
            .orderBy("timestamp", Query.Direction.ASCENDING)
            .endBefore(cursor)
            .limitToLast(MESSAGE_PAGE_SIZE)
            .get()
            .let { Tasks.await(it) }
            .documents
            .filterIsInstance<QueryDocumentSnapshot>()
        if (documents.isEmpty()) {
            oldestMessageCursor.remove(chatId)
            exhaustedMessageHistory.add(chatId)
            return OlderMessagePage(emptyList(), hasMore = false)
        }
        oldestMessageCursor[chatId] = documents.first()
        val hasMore = documents.size.toLong() == MESSAGE_PAGE_SIZE
        if (!hasMore) exhaustedMessageHistory.add(chatId)
        val localChat = withContext(Dispatchers.IO) { chatDao.getChat(chatId).firstOrNull() }
        val isPrivateOneToOne = localChat != null && isDirectPrivateChat(localChat, currentUserId)
        val olderMessages = documents.mapNotNull { doc ->
            val senderId = doc.getString("senderId").orEmpty()
            val isOwnSignalMessage = isPrivateOneToOne &&
                (doc.getLong("cryptoVersion") ?: 0L) == 1L && senderId == currentUserId
            if (isOwnSignalMessage) {
                withContext(Dispatchers.IO) { messageDao.getMessageById(chatId, doc.id)?.let(::toMessage) }
            } else {
                runCatching { parseMessageDocument(chatId, doc, isPrivateOneToOne) }.getOrNull()
            }
        }
        val olderEntities = olderMessages.map { toMessageEntity(it) }
        messageDao.insertMessages(olderEntities)
        return OlderMessagePage(olderMessages, hasMore)
    }

    // -------------------------------------------------------------------------
    // Kirim pesan — flow yang benar: SENDING → Room → Firestore → SENT / FAILED
    // -------------------------------------------------------------------------

    suspend fun sendMessage(
        chatId: String,
        text: String,
        replyTo: Message? = null,
        topicId: String = "general",
        messageId: String? = null
    ): Message {
        require(chatId.isNotBlank()) { "chatId tidak boleh kosong." }
        val trimmed = text.trim()
        require(trimmed.isNotEmpty()) { "Pesan tidak boleh kosong atau hanya spasi." }

        val uid = auth?.currentUser?.uid ?: currentUserId
        var effectiveChatId = chatId
        var chatSnapshot = withContext(Dispatchers.IO) { chatDao.getChat(chatId).firstOrNull() }
        if (chatSnapshot == null && chatId.isNotBlank() && chatId != uid) {
            // Entry via contacts/members passes the peer uid as chatId and no Room
            // row exists yet (e.g. right after reinstall). Create/migrate metadata
            // under the deterministic shared id instead of failing the send.
            effectiveChatId = ensureDirectChat(chatId)
            chatSnapshot = withContext(Dispatchers.IO) { chatDao.getChat(effectiveChatId).firstOrNull() }
        }
        require(chatSnapshot != null) {
            "Metadata chat belum tersedia. Buka ulang percakapan sebelum mengirim pesan."
        }
        if (!chatSnapshot.isGroup && !chatSnapshot.isChannel &&
            chatSnapshot.otherUserId.isNotBlank() && chatSnapshot.otherUserId != uid &&
            chatId == chatSnapshot.otherUserId
        ) {
            // Legacy mirrored row: migrate to the shared deterministic id.
            effectiveChatId = ensureDirectChat(chatSnapshot.otherUserId, chatSnapshot.otherUserName)
            chatSnapshot = withContext(Dispatchers.IO) { chatDao.getChat(effectiveChatId).firstOrNull() }
                ?: chatSnapshot
        }
        val receiverId = chatSnapshot.otherUserId
        val isPrivateOneToOne = isDirectPrivateChat(chatSnapshot, uid)

        if (isPrivateOneToOne) {
            require(auth?.currentUser?.uid == uid) {
                "Chat pribadi harus menggunakan akun yang sudah terautentikasi."
            }
            require(firestore != null) {
                "Koneksi E2EE tidak tersedia. Pesan pribadi tidak dikirim secara offline/plaintext."
            }
            require(receiverId.isNotBlank() && receiverId != uid) {
                "Identitas penerima chat pribadi tidak valid. Pesan tidak dikirim."
            }
            require(signalE2eeManager != null) {
                "E2EE Signal belum siap pada perangkat ini. Pesan tidak dikirim."
            }
        }

        if (sendingInFlight.contains(effectiveChatId)) {
            throw IllegalStateException("Sedang mengirim pesan, harap tunggu.")
        }
        sendingInFlight.add(effectiveChatId)

        val now = System.currentTimeMillis()
        val msgId = messageId?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
        val timeString = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(now))

        val sendingMsg = Message(
            id = msgId,
            chatId = effectiveChatId,
            senderId = uid,
            senderName = "Me",
            receiverId = receiverId,
            text = trimmed,
            type = MessageType.TEXT,
            timestamp = timeString,
            timestampMillis = now,
            dateGroup = "Today",
            status = MessageStatus.SENDING,
            isMine = true,
            replyToId = replyTo?.id,
            replyToText = replyTo?.text,
            replyToSender = replyTo?.senderName,
            topicId = topicId
        )

        // 1. Simpan ke Room dengan status SENDING agar UI segera menampilkan bubble.
        messageDao.insertMessage(toMessageEntity(sendingMsg))
        updateChatOnSend(effectiveChatId, trimmed, now)

        return try {
            // 2. Kirim ke Firestore.
            if (firestore != null && auth?.currentUser != null) {
                val data = if (isPrivateOneToOne) {
                    val manager = signalE2eeManager
                        ?: throw IllegalStateException("E2EE Signal belum siap pada perangkat ini. Pesan tidak dikirim.")
                    val encrypted = withContext(Dispatchers.IO) {
                        // Best-effort: sign-in already publishes our keys, and a
                        // network hiccup here must not fail an otherwise
                        // encryptable send (that left bubbles stuck in FAILED).
                        runCatching { manager.publishOwnDevice(uid) }
                            .onFailure { Log.w("ChatRepo", "Publish Signal device gagal (non-fatal): ${it.message}") }
                        manager.encryptPrivateMessage(
                            messageId = msgId,
                            senderUid = uid,
                            recipientUid = receiverId,
                            text = trimmed,
                            replyToId = replyTo?.id,
                            replyToText = replyTo?.text,
                            replyToSender = replyTo?.senderName
                        )
                    }
                    mapOf(
                        "senderId" to uid,
                        "senderName" to "Me",
                        "cipherText" to encrypted.cipherText,
                        "cipherType" to encrypted.cipherType,
                        "cryptoVersion" to encrypted.cryptoVersion,
                        "timestamp" to com.google.firebase.firestore.FieldValue.serverTimestamp(),
                        "timestampFormatted" to timeString.take(64),
                        "topicId" to topicId.take(64),
                        "participants" to listOf(uid, receiverId)
                    )
                } else {
                    val (cipherText, iv) = EncryptionHelper.encrypt(trimmed)
                    buildMessagePayload(
                        senderId = uid, senderName = "Me", cipherText = cipherText, iv = iv,
                        timeString = timeString, topicId = topicId,
                        replyToId = replyTo?.id, replyToText = replyTo?.text, replyToSender = replyTo?.senderName
                    )
                }

                // Rules deny message creation under a non-existent chat document.
                ensureFirestoreChatDoc(
                    chatId = effectiveChatId,
                    name = chatSnapshot.otherUserName.ifBlank { receiverId.ifBlank { effectiveChatId } },
                    participants = if (isPrivateOneToOne) {
                        listOf(uid, receiverId)
                    } else {
                        Converters().listStringFromDb(chatSnapshot.participants)
                            .filter { it.isNotBlank() }
                            .ifEmpty { listOf(uid, receiverId).filter { it.isNotBlank() } }
                    },
                    isGroup = chatSnapshot.isGroup,
                    hasTopics = chatSnapshot.hasTopics
                )

                firestore.collection("chats")
                    .document(effectiveChatId)
                    .collection("messages")
                    .document(msgId)
                    .set(data)
                    .let { Tasks.await(it) }

                if (!chatSnapshot.isGroup && !chatSnapshot.isChannel &&
                    receiverId.isNotBlank() && receiverId != uid) {
                    signalE2eeManager?.markMessageDelivered(uid, msgId)
                }
            }
            // 3. Sukses → status SENT → DELIVERED (terkirim ke server).
            val sentMsg = sendingMsg.copy(status = MessageStatus.SENT)
            messageDao.insertMessage(toMessageEntity(sentMsg))
            val deliveredMsg = sentMsg.copy(status = MessageStatus.DELIVERED)
            messageDao.insertMessage(toMessageEntity(deliveredMsg))
            markChatRead(effectiveChatId)
            deliveredMsg
        } catch (e: Exception) {
            // 4. Gagal → status FAILED, pesan JANGAN dihapus.
            Log.w("ChatRepo", "Kirim pesan gagal id=$msgId chat=$effectiveChatId: ${e.message}")
            val failedMsg = sendingMsg.copy(status = MessageStatus.FAILED)
            messageDao.insertMessage(toMessageEntity(failedMsg))
            throw e
        } finally {
            sendingInFlight.remove(effectiveChatId)
        }
    }

    suspend fun resendMessage(chatId: String, messageId: String): Message {
        val entity = withContext(Dispatchers.IO) { messageDao.getMessageById(chatId, messageId) }
            ?: throw IllegalStateException("Pesan tidak ditemukan: $messageId")
        val msg = toMessage(entity)
        require(msg.status == MessageStatus.FAILED) { "Hanya pesan yang gagal dapat dikirim ulang." }
        val reply = msg.replyToId?.let { replyId ->
            Message(
                id = replyId,
                chatId = chatId,
                senderName = msg.replyToSender.orEmpty(),
                text = msg.replyToText.orEmpty()
            )
        }
        return sendMessage(
            chatId = chatId,
            text = msg.text,
            replyTo = reply,
            topicId = msg.topicId,
            messageId = messageId
        )
    }

    private suspend fun updateChatOnSend(chatId: String, lastMessage: String, now: Long) {
        val existing = withContext(Dispatchers.IO) { chatDao.getChat(chatId).firstOrNull() }
        val ent = existing ?: ChatEntity(chatId = chatId, lastMessageTime = now)
        chatDao.insertChat(ent.copy(
            lastMessage = cacheText(lastMessage),
            lastMessageTime = now,
            unreadCount = ent.unreadCount,
            isRead = true,
            lastMessageIsOutgoing = true,
            timestampMillis = now
        ))
    }

    private suspend fun markChatRead(chatId: String) {
        chatDao.resetUnreadCount(chatId)
    }

    private suspend fun otherUserIdFor(chatId: String): String {
        return withContext(Dispatchers.IO) {
            chatDao.getChat(chatId).firstOrNull()?.otherUserId ?: ""
        }
    }

    // -------------------------------------------------------------------------
    // Checklist
    // -------------------------------------------------------------------------

    suspend fun sendChecklistMessage(
        chatId: String,
        title: String,
        items: List<ChecklistItem>,
        allowOthersToToggle: Boolean = true,
        topicId: String = "general"
    ): Message {
        require(chatId.isNotBlank()) { "chatId tidak boleh kosong." }
        rejectUnsupportedPrivateMessageType(chatId, "Checklist")
        val trimmedTitle = title.trim().take(200)
        val sanitizedItems = items
            .mapNotNull { item ->
                val text = item.text.trim().take(300)
                if (text.isEmpty()) null else item.copy(
                    id = item.id.trim().ifBlank { UUID.randomUUID().toString() }.take(128),
                    text = text
                )
            }
            .take(50)
        require(trimmedTitle.isNotEmpty()) { "Judul daftar tugas tidak boleh kosong." }
        require(sanitizedItems.isNotEmpty()) { "Tambahkan minimal satu tugas." }

        val now = System.currentTimeMillis()
        val timeString = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(now))
        val uid = currentUserId
        val msgId = UUID.randomUUID().toString()

        val summaryText = buildChecklistSummaryText(trimmedTitle, sanitizedItems)
        val (cipherText, iv) = EncryptionHelper.encrypt(summaryText)

        val sendingMsg = Message(
            id = msgId,
            chatId = chatId,
            senderId = uid,
            senderName = "Me",
            receiverId = otherUserIdFor(chatId),
            text = summaryText,
            type = MessageType.CHECKLIST,
            timestamp = timeString,
            timestampMillis = now,
            status = MessageStatus.SENDING,
            isMine = true,
            checklistTitle = trimmedTitle,
            checklistItems = sanitizedItems,
            allowOthersToToggle = allowOthersToToggle,
            topicId = topicId
        )

        sendingInFlight.add(chatId)
        return try {
            messageDao.insertMessage(toMessageEntity(sendingMsg))
            updateChatOnSend(chatId, "☑️ $trimmedTitle", now)

            if (firestore != null && auth?.currentUser != null) {
                persistChecklistMessageRemote(
                    chatId = chatId, message = sendingMsg, cipherText = cipherText, iv = iv,
                    timeString = timeString, normalizedTopicId = topicId
                )
            }

            val sentMsg = sendingMsg.copy(status = MessageStatus.SENT)
            messageDao.insertMessage(toMessageEntity(sentMsg))
            markChatRead(chatId)
            sentMsg
        } catch (e: Exception) {
            val failedMsg = sendingMsg.copy(status = MessageStatus.FAILED)
            messageDao.insertMessage(toMessageEntity(failedMsg))
            throw e
        } finally {
            sendingInFlight.remove(chatId)
        }
    }

    // -------------------------------------------------------------------------
    // Voice note
    // -------------------------------------------------------------------------

    suspend fun sendVoiceNoteMessage(
        chatId: String,
        filePath: String,
        durationMillis: Long,
        waveform: List<Float>,
        topicId: String = "general"
    ): Message {
        require(chatId.isNotBlank()) { "chatId tidak boleh kosong." }
        rejectUnsupportedPrivateMessageType(chatId, "Voice note")
        val safeDuration = durationMillis.coerceIn(300L, 3_600_000L)
        val safeWaveform = if (waveform.isEmpty()) {
            List(28) { 0.45f }
        } else {
            waveform.take(80).map { it.coerceIn(0.08f, 1.0f) }
        }
        val now = System.currentTimeMillis()
        val timeString = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(now))
        val uid = currentUserId
        val msgId = UUID.randomUUID().toString()

        val compact = com.jayra.app.util.AudioWaveTrimmer.formatCompactDurationMillis(safeDuration)
        val summaryText = "🎤 [Voice Note $compact]"
        val (cipherText, iv) = EncryptionHelper.encrypt(summaryText)

        val sendingMsg = Message(
            id = msgId,
            chatId = chatId,
            senderId = uid,
            senderName = "Me",
            receiverId = otherUserIdFor(chatId),
            text = summaryText,
            type = MessageType.VOICE,
            timestamp = timeString,
            timestampMillis = now,
            status = MessageStatus.SENDING,
            isMine = true,
            voiceFilePath = filePath,
            voiceDurationMillis = safeDuration,
            voiceWaveform = safeWaveform,
            topicId = topicId
        )

        sendingInFlight.add(chatId)
        return try {
            messageDao.insertMessage(toMessageEntity(sendingMsg))
            updateChatOnSend(chatId, summaryText, now)

            if (firestore != null && auth?.currentUser != null) {
                persistVoiceNoteMessageRemote(
                    chatId = chatId, message = sendingMsg, cipherText = cipherText, iv = iv,
                    timeString = timeString, normalizedTopicId = topicId
                )
            }

            val sentMsg = sendingMsg.copy(status = MessageStatus.SENT)
            messageDao.insertMessage(toMessageEntity(sentMsg))
            markChatRead(chatId)
            sentMsg
        } catch (e: Exception) {
            val failedMsg = sendingMsg.copy(status = MessageStatus.FAILED)
            messageDao.insertMessage(toMessageEntity(failedMsg))
            throw e
        } finally {
            sendingInFlight.remove(chatId)
        }
    }

    // -------------------------------------------------------------------------
    // Payload Firestore
    // -------------------------------------------------------------------------

    private fun buildMessagePayload(
        senderId: String, senderName: String, cipherText: String, iv: String,
        timeString: String, topicId: String,
        replyToId: String?, replyToText: String?, replyToSender: String?
    ): Map<String, Any?> {
        val data = mutableMapOf<String, Any?>(
            "senderId" to senderId,
            "senderName" to senderName,
            "cipherText" to cipherText,
            "iv" to iv,
            "timestamp" to com.google.firebase.firestore.FieldValue.serverTimestamp(),
            "timestampFormatted" to timeString.take(64),
            "topicId" to topicId.take(64),
            "participants" to listOf(senderId).take(50)
        )
        if (!replyToId.isNullOrBlank()) {
            data["replyToId"] = replyToId
            data["replyToText"] = replyToText
            data["replyToSender"] = replyToSender
        }
        return data
    }

    suspend fun persistChecklistMessageRemote(
        chatId: String, message: Message, cipherText: String, iv: String,
        timeString: String, normalizedTopicId: String = "general",
        explicitParticipants: List<String>? = null
    ) {
        val db = firestore ?: error("Firestore tidak tersedia.")
        val uid = auth?.currentUser?.uid ?: error("Wajib masuk akun terlebih dahulu.")
        rejectUnsupportedPrivateMessageType(chatId, "Checklist")
        val itemMaps = message.checklistItems.map { item ->
            mapOf("id" to item.id.take(128), "text" to item.text.take(300), "isDone" to item.isDone)
        }
        val payload = mapOf(
            "senderId" to uid,
            "senderName" to (auth.currentUser?.displayName?.takeIf { it.isNotBlank() } ?: "Me"),
            "cipherText" to cipherText,
            "iv" to iv,
            "timestamp" to com.google.firebase.firestore.FieldValue.serverTimestamp(),
            "timestampFormatted" to timeString.take(64),
            "topicId" to normalizedTopicId.take(64),
            "checklistTitle" to (message.checklistTitle ?: "Daftar Tugas").take(200),
            "checklistItems" to itemMaps,
            "allowOthersToToggle" to message.allowOthersToToggle,
            "participants" to listOf(uid).take(50)
        )
        Tasks.await(db.collection("chats").document(chatId).collection("messages").document(message.id).set(payload))
    }

    suspend fun persistVoiceNoteMessageRemote(
        chatId: String, message: Message, cipherText: String, iv: String,
        timeString: String, normalizedTopicId: String = "general",
        explicitParticipants: List<String>? = null
    ) {
        val db = firestore ?: error("Firestore tidak tersedia.")
        val uid = auth?.currentUser?.uid ?: error("Wajib masuk akun terlebih dahulu.")
        rejectUnsupportedPrivateMessageType(chatId, "Voice note")
        val safeDuration = (message.voiceDurationMillis ?: 1_000L).coerceIn(100L, 3_600_000L)
        val safeWaveform = (if (message.voiceWaveform.isEmpty()) listOf(0.5f) else message.voiceWaveform)
            .take(80)
            .map { it.coerceIn(0f, 1f).toDouble() }
        val payload = mapOf(
            "senderId" to uid,
            "senderName" to (auth.currentUser?.displayName?.takeIf { it.isNotBlank() } ?: "Me"),
            "cipherText" to cipherText,
            "iv" to iv,
            "timestamp" to com.google.firebase.firestore.FieldValue.serverTimestamp(),
            "timestampFormatted" to timeString.take(64),
            "topicId" to normalizedTopicId.take(64),
            "voiceDurationMillis" to safeDuration,
            "voiceWaveform" to safeWaveform,
            "participants" to listOf(uid).take(50)
        )
        Tasks.await(db.collection("chats").document(chatId).collection("messages").document(message.id).set(payload))
    }

    // -------------------------------------------------------------------------
    // Sinkronisasi Firestore -> Room (pesan masuk dari remote)
    // -------------------------------------------------------------------------

    fun observeRealtimeMessages(chatId: String): Flow<List<Message>> = callbackFlow {
        if (firestore == null || chatId.isBlank()) {
            trySend(emptyList())
            awaitClose { }
            return@callbackFlow
        }
        val listener = firestore.collection("chats")
            .document(chatId)
            .collection("messages")
            .orderBy("timestamp", Query.Direction.ASCENDING)
            .limitToLast(50)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) return@addSnapshotListener
                val docs = snapshot.documents.filterIsInstance<QueryDocumentSnapshot>()
                if (docs.isNotEmpty() && oldestMessageCursor[chatId] == null) {
                    // Seed the pagination cursor so loadOlderMessages works after
                    // (re)opening a chat; it was previously never initialized.
                    oldestMessageCursor[chatId] = docs.first()
                    exhaustedMessageHistory.remove(chatId)
                }
                scope.launch {
                    val localChat = withContext(Dispatchers.IO) { chatDao.getChat(chatId).firstOrNull() }
                    val isPrivateOneToOne = localChat != null && isDirectPrivateChat(localChat, currentUserId)
                    val msgs = docs.mapNotNull { doc ->
                        val senderId = doc.getString("senderId").orEmpty()
                        val isOwnSignalMessage = isPrivateOneToOne &&
                            (doc.getLong("cryptoVersion") ?: 0L) == 1L && senderId == currentUserId
                        if (isOwnSignalMessage) {
                            withContext(Dispatchers.IO) {
                                messageDao.getMessageById(chatId, doc.id)?.let(::toMessage)
                            }
                        } else {
                            runCatching { parseMessageDocument(chatId, doc, isPrivateOneToOne) }.getOrNull()
                        }
                    }
                    val entities = msgs.map { toMessageEntity(it) }
                    try {
                        withContext(Dispatchers.IO) {
                            messageDao.insertMessages(entities)
                            // Update ChatList entry saat pesan MASUK (lawanc chat), biar lastMessage + unreadCount ter-update.
                            val incoming = msgs.filter { it.senderId != currentUserId }
                            if (incoming.isNotEmpty()) {
                                val latest = incoming.maxByOrNull { it.timestampMillis }
                                if (latest != null) {
                                    chatDao.onNewMessage(
                                        chatId = chatId,
                                        lastMessage = cacheText(latest.text),
                                        lastMessageTime = latest.timestampMillis
                                    )
                                }
                            }
                        }
                    } catch (_: Exception) {}
                    trySend(msgs)
                }
            }
        awaitClose { listener.remove() }
    }

    // -------------------------------------------------------------------------
    // Parsing dokumen Firestore
    // -------------------------------------------------------------------------

    private fun parseMessageDocument(
        chatId: String,
        doc: QueryDocumentSnapshot,
        isPrivateOneToOne: Boolean
    ): Message? {
        val data = doc.data
        val senderId = data["senderId"] as? String ?: return null
        val uid = currentUserId
        val cryptoVersion = (data["cryptoVersion"] as? Number)?.toInt()
        if (isPrivateOneToOne && cryptoVersion != 1) {
            // Historical AES/plaintext messages must not be treated as E2EE private messages.
            return null
        }
        if (!isPrivateOneToOne && cryptoVersion == 1) {
            // This first iteration has no group protocol distribution.
            return null
        }
        if (cryptoVersion == 1 && senderId == uid) {
            // Own Signal ciphertext must not be decrypted again by the sender's receiving ratchet.
            return null
        }
        val cipherText = data["cipherText"] as? String ?: (data["text"] as? String ?: "")
        val iv = data["iv"] as? String ?: ""
        val signalEnvelope = if (cryptoVersion == 1) {
            val manager = signalE2eeManager
                ?: throw IllegalStateException("Perangkat ini belum memiliki state sesi Signal untuk membuka pesan.")
            try {
                manager.decryptPrivateMessage(
                    messageId = doc.id,
                    localUid = uid,
                    senderUid = senderId,
                    cipherText = cipherText,
                    cipherType = (data["cipherType"] as? Number)?.toInt()
                        ?: throw IllegalArgumentException("Tipe ciphertext Signal tidak ditemukan.")
                )
            } catch (e: Exception) {
                // Never surface ciphertext as text. Undecryptable messages (e.g.
                // encrypted to a session/identity from before a reinstall) are
                // dropped by callers; keep only metadata in the log.
                Log.w("ChatRepo", "Dekripsi Signal gagal id=${doc.id} from=$senderId: ${e.message}")
                throw e
            }
        } else null
        val decrypted = signalEnvelope?.text
            ?: if (iv.isNotEmpty()) EncryptionHelper.decrypt(cipherText, iv) else cipherText
        val ts = (data["timestamp"] as? com.google.firebase.Timestamp)?.toDate()?.time ?: System.currentTimeMillis()
        return Message(
            id = doc.id,
            chatId = chatId,
            senderId = senderId,
            senderName = data["senderName"] as? String ?: "",
            receiverId = data["receiverId"] as? String ?: "",
            text = decrypted,
            type = MessageType.TEXT,
            timestamp = data["timestampFormatted"] as? String ?: SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(ts)),
            timestampMillis = ts,
            status = MessageStatus.SENT,
            isMine = data["senderId"] as? String == uid,
            replyToId = signalEnvelope?.replyToId ?: (data["replyToId"] as? String),
            replyToText = signalEnvelope?.replyToText ?: (data["replyToText"] as? String),
            replyToSender = signalEnvelope?.replyToSender ?: (data["replyToSender"] as? String),
            topicId = (data["topicId"] as? String)?.takeIf { it.isNotBlank() } ?: "general",
            checklistTitle = (data["checklistTitle"] as? String)?.takeIf { it.isNotBlank() },
            checklistItems = parseChecklistItemsFromRaw(data["checklistItems"]),
            allowOthersToToggle = (data["allowOthersToToggle"] as? Boolean) ?: true,
            voiceDurationMillis = (data["voiceDurationMillis"] as? Number)?.toLong(),
            voiceWaveform = parseVoiceWaveformFromRaw(data["voiceWaveform"])
        )
    }

    // -------------------------------------------------------------------------
    // Helper statis (tes dan ViewModel)
    // -------------------------------------------------------------------------

    companion object {
        const val MESSAGE_PAGE_SIZE = 50L

        /** Deterministic shared 1:1 chat id, identical on both participants' devices. */
        fun directChatId(uidA: String, uidB: String): String =
            listOf(uidA, uidB).sorted().joinToString("_")

        fun buildChecklistSummaryText(title: String, items: List<ChecklistItem>): String {
            val lines = items.joinToString("\n") { item ->
                val mark = if (item.isDone) "[x]" else "[ ]"
                "$mark ${item.text}"
            }
            return "☑️ Daftar Tugas: $title\n$lines"
        }

        fun buildVoiceNoteSummaryText(durationMillis: Long): String {
            val compact = com.jayra.app.util.AudioWaveTrimmer.formatCompactDurationMillis(durationMillis)
            return "🎤 [Voice Note $compact]"
        }

        fun parseChecklistItemsFromRaw(raw: Any?): List<ChecklistItem> {
            val rawList = raw as? List<*> ?: return emptyList()
            return rawList.mapNotNull { entry ->
                val map = entry as? Map<*, *> ?: return@mapNotNull null
                val id = (map["id"] as? String)?.trim().orEmpty()
                val text = (map["text"] as? String)?.trim().orEmpty()
                val isDone = (map["isDone"] as? Boolean) ?: false
                if (id.isNotEmpty() && text.isNotEmpty()) {
                    ChecklistItem(id = id, text = text, isDone = isDone)
                } else {
                    null
                }
            }
        }

        fun parseVoiceWaveformFromRaw(raw: Any?): List<Float> {
            val rawList = raw as? List<*> ?: return emptyList()
            return rawList.mapNotNull { entry ->
                (entry as? Number)?.toFloat()?.coerceIn(0.08f, 1.0f)
            }.take(80)
        }
    }

    // -------------------------------------------------------------------------
    // Metode pendukung (dipertahankan, sekarang suspend / Room-aware)
    // -------------------------------------------------------------------------

    data class OlderMessagePage(
        val messages: List<Message>,
        val hasMore: Boolean
    )

    fun seedDemoMessages(chatId: String) {
        if (!com.jayra.app.BuildConfig.DEBUG) return
        // Demo hanya untuk DEBUG, tidak ditulis ke Room agar data bersih.
    }

    suspend fun toggleChecklistItem(
        chatId: String, messageId: String, itemId: String,
        precomputedItems: List<ChecklistItem>? = null
    ): List<ChecklistItem> {
        return toggleChecklistItemRemote(chatId, messageId, itemId, precomputedItems)
    }

    suspend fun toggleChecklistItemRemote(
        chatId: String, messageId: String,
        itemId: String, precomputedItems: List<ChecklistItem>? = null
    ): List<ChecklistItem> {
        val db = firestore ?: error("Firestore tidak tersedia.")
        val msgRef = db.collection("chats").document(chatId).collection("messages").document(messageId)
        val finalItems = if (precomputedItems != null && precomputedItems.isNotEmpty()) {
            precomputedItems
        } else {
            val snap = Tasks.await(msgRef.get())
            val existingItems = parseChecklistItemsFromRaw(snap.data?.get("checklistItems"))
            existingItems.map { item ->
                if (item.id == itemId) item.copy(isDone = !item.isDone) else item
            }
        }
        val itemMaps = finalItems.map { item ->
            mapOf("id" to item.id.take(128), "text" to item.text.take(300), "isDone" to item.isDone)
        }
        Tasks.await(msgRef.update("checklistItems", itemMaps))
        return finalItems
    }

    suspend fun addReaction(chatId: String, messageId: String, emoji: String) {
        scope.launch {
            try {
                if (firestore != null) {
                    // Placeholder: reaksi tidak disimpan Room pada iterasi ini.
                }
            } catch (_: Exception) {}
        }
    }

    suspend fun deleteMessage(chatId: String, messageId: String) {
        scope.launch {
            try {
                if (firestore != null) {
                    firestore.collection("chats").document(chatId)
                        .collection("messages").document(messageId).delete()
                }
            } catch (_: Exception) {}
        }
    }

    fun seedDummyChatsIfEmpty() {
        if (com.jayra.app.BuildConfig.DEBUG) {
            // Tidak mem-populate Room agar tidak menimpa data nyata.
        }
    }

    fun clearDummyChats() {}

    suspend fun toggleFavorite(chatId: String) {
        scope.launch { try {} catch (_: Exception) {} }
    }

    suspend fun archiveChat(chatId: String) {
        scope.launch { try { chatDao.deleteChat(chatId) } catch (_: Exception) {} }
    }

    suspend fun unarchiveChat(chatId: String) {
        scope.launch { try {} catch (_: Exception) {} }
    }

    suspend fun deleteChat(chatId: String) {
        scope.launch { try { chatDao.deleteChat(chatId) } catch (_: Exception) {} }
    }

    suspend fun togglePin(chatId: String) {
        scope.launch { try {} catch (_: Exception) {} }
    }

    suspend fun toggleMute(chatId: String) {
        scope.launch { try {} catch (_: Exception) {} }
    }

    suspend fun markAsRead(chatId: String) {
        val uid = currentUserId
        scope.launch { 
            try { 
                chatDao.resetUnreadCount(chatId)
                chatDao.markAllMessagesStatus(chatId, uid, MessageStatus.READ.name)
            } catch (_: Exception) {} 
        }
    }

    suspend fun createGroupChat(
        chatId: String, name: String, avatarUrl: String,
        participants: List<String>, hasTopics: Boolean = true
    ) {
        val normalizedParticipants = (participants.filterNot { it == "user_telegram_me" } + currentUserId).distinct()
        val now = System.currentTimeMillis()
        val newChat = Chat(
            id = chatId, name = name, avatarUrl = avatarUrl,
            otherUserId = normalizedParticipants.firstOrNull { it != currentUserId } ?: "",
            otherUserName = name,
            lastMessage = "Grup dibuat", timestamp = "Baru saja", lastMessageTime = now,
            unreadCount = 0, isPinned = false, isMuted = false, isRead = true,
            isGroup = true, hasTopics = hasTopics, participants = normalizedParticipants,
            timestampMillis = now
        )
        chatDao.insertChat(toChatEntity(newChat))
        // Explicit rules-safe payload: serializing the domain Chat object sends
        // fields firestore.rules rejects, so the chat document was never created
        // and subsequent message creation was denied.
        val payload = mapOf<String, Any>(
            "id" to chatId,
            "name" to name.ifBlank { chatId }.take(120),
            "avatarUrl" to avatarUrl.take(500),
            "lastMessage" to "Grup dibuat",
            "timestamp" to "Baru saja",
            "unreadCount" to 0,
            "isPinned" to false,
            "isMuted" to false,
            "isRead" to true,
            "isGroup" to true,
            "hasTopics" to hasTopics,
            "isChannel" to false,
            "participants" to normalizedParticipants.take(50)
        )
        try {
            firestore?.collection("chats")?.document(chatId)?.set(payload)?.let { Tasks.await(it) }
            ensuredChatDocs.add(chatId)
        } catch (e: Exception) {
            Log.w("ChatRepo", "Buat dokumen grup gagal chat=$chatId: ${e.message}")
        }
    }

    suspend fun ensureSavedMessagesChat(): String = currentUserId

    suspend fun fetchMessageById(chatId: String, messageId: String): Message? {
        return withContext(Dispatchers.IO) {
            messageDao.getMessageById(chatId, messageId)?.let { toMessage(it) }
        }
    }

    suspend fun forwardMessageToChats(
        sourceMessage: Message,
        targetChatIds: List<String>,
        customComment: String = ""
    ): kotlin.Result<Int> {
        if (targetChatIds.isEmpty()) {
            return kotlin.Result.failure(IllegalArgumentException("Pilih minimal satu obrolan tujuan."))
        }
        return try {
            var count = 0
            for (targetChatId in targetChatIds.distinct()) {
                sendMessage(chatId = targetChatId, text = sourceMessage.text, topicId = sourceMessage.topicId)
                count++
            }
            kotlin.Result.success(count)
        } catch (e: Exception) {
            kotlin.Result.failure(e)
        }
    }

    fun setTyping(chatId: String, userId: String, isTyping: Boolean) {
        scope.launch {
            try { } catch (_: Exception) {}
        }
    }

    fun observeTyping(chatId: String): Flow<List<String>> = callbackFlow {
        trySend(emptyList())
        awaitClose { }
    }

    fun getAllMessages(): Flow<List<Message>> = callbackFlow {
        trySend(emptyList())
        awaitClose { }
    }
}

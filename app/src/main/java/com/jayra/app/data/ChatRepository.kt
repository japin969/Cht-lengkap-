package com.jayra.app.data

import android.util.Log
import com.jayra.app.data.local.ChatDao
import com.jayra.app.data.local.ChatEntity
import com.jayra.app.data.local.Converters
import com.jayra.app.data.local.MessageDao
import com.jayra.app.data.local.MessageEntity
import com.jayra.app.model.ChecklistItem
import com.jayra.app.model.Chat
import com.jayra.app.model.ChatPolicy
import com.jayra.app.model.DeleteLogic
import com.jayra.app.model.DeleteScope
import com.jayra.app.model.Message
import com.jayra.app.model.MessageStatus
import com.jayra.app.model.MessageType
import com.jayra.app.model.Reaction
import com.jayra.app.model.User
import com.jayra.app.JayraApp
import android.net.Uri
import com.jayra.app.security.EncryptedMediaHelper
import com.jayra.app.security.EncryptionHelper
import com.jayra.app.security.JayraSignalManager
import com.jayra.app.security.MediaUploadResult
import java.io.File
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QueryDocumentSnapshot
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import com.google.android.gms.tasks.Tasks
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class ChatRepository(
    private val databaseProvider: () -> com.jayra.app.data.local.AppDatabase = { com.jayra.app.di.AppModule.database },
    private val firestore: FirebaseFirestore? = com.jayra.app.di.AppModule.firestore,
    private val auth: FirebaseAuth? = try { FirebaseAuth.getInstance() } catch (_: Exception) { null }
) {
    // DAOs resolve through the provider on every use, so account switches
    // (per-account Room files) are picked up without recreating repositories
    // or leaking the previous account's rows into Flows.
    private val chatDao: ChatDao get() = databaseProvider().chatDao()
    private val messageDao: MessageDao get() = databaseProvider().messageDao()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _syncError = MutableStateFlow<String?>(null)

    /** Latest Firestore sync/listener error (raw message), for UI banners. */
    val syncError: StateFlow<String?> = _syncError.asStateFlow()

    private fun reportSyncError(error: Exception?) {
        if (error != null) {
            Log.e("CHAT_ERROR", error.message ?: error.toString(), error)
            _syncError.value = error.message ?: error.javaClass.simpleName
        }
    }

    val currentUserId: String
        get() = auth?.currentUser?.uid ?: "user_telegram_me"

    /** "chatId:messageId" deleted locally ("delete for me") so snapshots do not bring them back. */
    private val _deletedIds: MutableSet<String> = ConcurrentHashMap.newKeySet()
    /** Local snapshot of rows removed for delete/undo so Undo restores instantly. */
    private val pendingDeletedEntities = ConcurrentHashMap<String, MessageEntity>()
    private val oldestMessageCursor = mutableMapOf<String, QueryDocumentSnapshot>()
    private val exhaustedMessageHistory = mutableSetOf<String>()
    private val sendMutexes = ConcurrentHashMap<String, Mutex>()
    private val chatSyncMutexes = ConcurrentHashMap<String, Mutex>()
    private val chatMessageListeners = ConcurrentHashMap<String, com.google.firebase.firestore.ListenerRegistration>()
    private val chatReceiptListeners = ConcurrentHashMap<String, com.google.firebase.firestore.ListenerRegistration>()
    @Volatile private var activeOpenChatId: String? = null

    private fun localPrefs(): android.content.SharedPreferences? {
        val ctx = JayraApp.appContextOrNull() ?: return null
        return runCatching { ctx.getSharedPreferences("jayra_chat_local", android.content.Context.MODE_PRIVATE) }.getOrNull()
    }

    private fun mutedKey(chatId: String): String = "muted_${currentUserId}_$chatId"

    fun isChatMuted(chatId: String): Boolean {
        val resolved = runCatching { resolveCanonicalChatId(chatId) }.getOrDefault(chatId)
        return localPrefs()?.getBoolean(mutedKey(resolved), false) ?: false
    }

    suspend fun setChatMuted(chatId: String, muted: Boolean) {
        val resolved = resolveCanonicalChatId(chatId)
        localPrefs()?.edit()?.putBoolean(mutedKey(resolved), muted)?.apply()
        withContext(Dispatchers.IO) {
            runCatching { chatDao.setChatMuted(resolved, muted) }
        }
    }

    /**
     * Shared per-chat policy stored on `chats/{chatId}` so both participants
     * see the same disappearing-message duration, screen-capture policy and
     * safety-number verification state.
     */
    fun observeChatPolicy(rawChatId: String): Flow<ChatPolicy> = callbackFlow {
        val chatId = resolveCanonicalChatId(rawChatId)
        val db = firestore
        if (db == null || chatId.isBlank()) {
            trySend(ChatPolicy())
            awaitClose { }
            return@callbackFlow
        }
        fun parse(data: Map<String, Any>?): ChatPolicy {
            val verified = (data?.get("verifiedBy") as? Map<*, *>)
                ?.entries
                ?.mapNotNull { (k, v) ->
                    val key = k as? String ?: return@mapNotNull null
                    val bool = v as? Boolean ?: return@mapNotNull null
                    key to bool
                }
                ?.toMap()
                ?: emptyMap()
            return ChatPolicy(
                disappearingDuration = (data?.get("disappearingDuration") as? String)
                    ?.takeIf { it.isNotBlank() } ?: "Mati",
                screenCaptureBlocker = (data?.get("screenCaptureBlocker") as? Boolean) ?: false,
                verifiedBy = verified
            )
        }
        val listener = try {
            db.collection("chats").document(chatId)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        reportSyncError(error)
                        return@addSnapshotListener
                    }
                    trySend(parse(snapshot?.data))
                }
        } catch (e: Exception) {
            reportSyncError(e)
            trySend(ChatPolicy())
            null
        }
        awaitClose { listener?.remove() }
    }

    suspend fun setChatDisappearingDuration(rawChatId: String, duration: String) {
        val chatId = resolveCanonicalChatId(rawChatId)
        val clean = when (duration) {
            "24 Jam", "7 Hari", "90 Hari" -> duration
            else -> "Mati"
        }
        localPrefs()?.edit()?.putString("disappearing_${currentUserId}_$chatId", clean)?.apply()
        if (chatId.isBlank()) return
        withContext(Dispatchers.IO) {
            val db = firestore ?: return@withContext
            if (auth?.currentUser == null) return@withContext
            runCatching {
                db.collection("chats").document(chatId)
                    .set(mapOf("disappearingDuration" to clean), SetOptions.merge())
            }.onFailure { reportSyncError(it as? Exception) }
        }
    }

    suspend fun setChatScreenCaptureBlocker(rawChatId: String, enabled: Boolean) {
        val chatId = resolveCanonicalChatId(rawChatId)
        if (chatId.isBlank()) return
        withContext(Dispatchers.IO) {
            val db = firestore ?: return@withContext
            if (auth?.currentUser == null) return@withContext
            runCatching {
                db.collection("chats").document(chatId)
                    .set(mapOf("screenCaptureBlocker" to enabled), SetOptions.merge())
            }.onFailure { reportSyncError(it as? Exception) }
        }
    }

    suspend fun setChatVerified(rawChatId: String, uid: String, verified: Boolean) {
        val chatId = resolveCanonicalChatId(rawChatId)
        if (chatId.isBlank() || uid.isBlank() || uid != currentUserId) return
        withContext(Dispatchers.IO) {
            val db = firestore ?: return@withContext
            if (auth?.currentUser == null) return@withContext
            runCatching {
                db.collection("chats").document(chatId)
                    .update(
                        com.google.firebase.firestore.FieldPath.of("verifiedBy", uid),
                        verified
                    )
            }.onFailure { reportSyncError(it as? Exception) }
        }
    }

    /**
     * Posts an in-chat system indicator (WhatsApp style) when disappearing
     * messages are enabled/changed, persisted so both participants see it.
     */
    suspend fun sendDisappearingNotice(rawChatId: String, duration: String) {
        val chatId = resolveCanonicalChatId(rawChatId)
        val uid = currentUserId
        if (chatId.isBlank() || uid.isBlank()) return
        val clean = when (duration) {
            "24 Jam", "7 Hari", "90 Hari" -> duration
            else -> "Mati"
        }
        val noticeText = if (clean == "Mati") {
            "Pesan sementara dimatikan"
        } else {
            "Pesan sementara diubah menjadi $clean"
        }
        val now = System.currentTimeMillis()
        val noticeId = "disp_" + UUID.randomUUID().toString()
        val receiverId = otherUserIdFor(chatId)
        val topicId = "general"
        withContext(Dispatchers.IO) {
            runCatching {
                messageDao.insertMessage(
                    MessageEntity(
                        id = noticeId,
                        chatId = chatId,
                        senderId = "system",
                        receiverId = receiverId,
                        text = "",
                        timestamp = now,
                        status = MessageStatus.READ.name,
                        topicId = topicId,
                        systemText = noticeText.take(300),
                        pinned = false,
                        pinnedAt = 0L,
                        pinnedBy = "",
                        pinnedUntil = 0L
                    )
                )
            }
        }
        val db = firestore
        if (db == null || auth?.currentUser == null) return
        val participants = resolveRemoteParticipants(chatId, uid, null)
        val timeString = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(now))
        val noticeData = mapOf<String, Any?>(
            "senderId" to uid,
            "senderName" to (myDisplayNameCache[uid] ?: auth?.currentUser?.displayName ?: "Jayra").take(100),
            "receiverId" to receiverId,
            "participants" to participants,
            "timestamp" to com.google.firebase.firestore.FieldValue.serverTimestamp(),
            "timestampFormatted" to timeString,
            "topicId" to topicId,
            "isSystem" to true,
            "systemType" to "disappearing",
            "systemText" to noticeText.take(300)
        )
        withContext(Dispatchers.IO) {
            runCatching {
                Tasks.await(
                    db.collection("chats").document(chatId)
                        .collection("messages").document(noticeId).set(noticeData)
                )
            }.onFailure { Log.e("ChatRepo", "disappearing notice gagal: ${it.message}", it) }
        }
    }

    /**
     * Removes expired disappearing messages from Room (and from Firestore when
     * the signed-in user is the sender, the only side rules allow to delete).
     */
    suspend fun purgeExpiredMessages(rawChatId: String) {
        val chatId = resolveCanonicalChatId(rawChatId)
        if (chatId.isBlank()) return
        val uid = currentUserId
        val now = System.currentTimeMillis()
        val entities = withContext(Dispatchers.IO) {
            runCatching { messageDao.getMessagesForChat(chatId).first() }.getOrDefault(emptyList())
        }
        val expired = entities.filter { e ->
            val secs = e.disappearingSeconds
            secs != null && secs > 0L && e.timestamp > 0L && e.timestamp + secs * 1000L <= now
        }
        if (expired.isEmpty()) return
        val db = firestore
        for (e in expired) {
            _deletedIds.add("$chatId:${e.id}")
            withContext(Dispatchers.IO) {
                runCatching { messageDao.deleteMessage(chatId, e.id) }
            }
            if (e.senderId == uid && db != null && auth?.currentUser != null) {
                withContext(Dispatchers.IO) {
                    runCatching {
                        Tasks.await(
                            db.collection("chats").document(chatId)
                                .collection("messages").document(e.id).delete()
                        )
                    }
                }
            }
        }
    }

    /** Reads a single message (local cache first) and decrypts it for UI use. */
    suspend fun fetchMessageById(rawChatId: String, messageId: String): Message? {
        val chatId = resolveCanonicalChatId(rawChatId)
        if (chatId.isBlank() || messageId.isBlank()) return null
        val local = withContext(Dispatchers.IO) {
            messageDao.getMessageById(chatId, messageId)
        }
        if (local != null && local.text.isNotBlank() && !local.text.startsWith("[Pesan")) {
            return toMessage(local)
        }
        val db = firestore ?: return local?.let { toMessage(it) }
        if (auth?.currentUser == null) return local?.let { toMessage(it) }
        val snap = runCatching {
            Tasks.await(db.collection("chats").document(chatId).collection("messages").document(messageId).get())
        }.getOrNull() ?: return local?.let { toMessage(it) }
        if (!snap.exists()) return local?.let { toMessage(it) }
        val parsed = parseMessageDocument(chatId, snap) ?: return local?.let { toMessage(it) }
        val plain = runCatching {
            resolveDocPlaintext(snap, parsed, local)
        }.getOrElse { parsed.text }
        return parsed.copy(text = plain)
    }

    private fun clearedAtKey(chatId: String): String = "cleared_${currentUserId}_$chatId"

    fun clearedAtFor(chatId: String): Long {
        val resolved = runCatching { resolveCanonicalChatId(chatId) }.getOrDefault(chatId)
        return localPrefs()?.getLong(clearedAtKey(resolved), 0L) ?: 0L
    }

    /** Clears chat history only for the current account. The peer keeps their copy. */
    suspend fun clearChatForMe(chatId: String) {
        val resolved = resolveCanonicalChatId(chatId)
        val now = System.currentTimeMillis()
        localPrefs()?.edit()?.putLong(clearedAtKey(resolved), now)?.apply()
        withContext(Dispatchers.IO) {
            runCatching { messageDao.deleteMessagesForChat(resolved) }
            runCatching { chatDao.clearChatPreview(resolved) }
        }
    }

    fun setActiveChatRoom(chatId: String?) {
        activeOpenChatId = chatId?.takeIf { it.isNotBlank() }?.let { resolveCanonicalChatId(it) }
    }

    suspend fun resyncAfterVaultUnlock() {
        retryDecryptLockedMessages()
        withContext(Dispatchers.IO) {
            resetForAccountSwitch()
            ensureRealtimeChatSync()
        }
    }

    @Synchronized
    fun resetForAccountSwitch() {
        chatSyncUid = null
        chatSyncListener?.remove()
        chatSyncListener = null
        chatMessageListeners.values.forEach { runCatching { it.remove() } }
        chatMessageListeners.clear()
        chatReceiptListeners.values.forEach { runCatching { it.remove() } }
        chatReceiptListeners.clear()
        partnerProfileListeners.values.forEach { runCatching { it.remove() } }
        partnerProfileListeners.clear()
        activeOpenChatId = null
        knownExistingChats.clear()
        chatSnapshotCache.clear()
        oldestMessageCursor.clear()
        exhaustedMessageHistory.clear()
        partnerNameCache.clear()
        localAliasCache.clear()
        partnerNameFetchInFlight.clear()
        myDisplayNameCache.clear()
        _partnerNameVersion.value = _partnerNameVersion.value + 1L
    }
    private val sendingInFlight: MutableSet<String> = java.util.Collections.synchronizedSet(mutableSetOf())
    private val chatSnapshotCache = ConcurrentHashMap<String, Chat>()
    private val myDisplayNameCache = ConcurrentHashMap<String, String>()
    private val knownExistingChats: MutableSet<String> =
        java.util.Collections.synchronizedSet(mutableSetOf())

    fun resolveCanonicalChatId(rawChatId: String): String {
        val trimmed = rawChatId.trim()
        if (trimmed.isBlank()) return trimmed
        val uid = currentUserId
        if (trimmed == "saved_messages" || trimmed == uid) return "saved_messages"
        if (trimmed.startsWith("dm_") ||
            trimmed.startsWith("group_") ||
            trimmed.startsWith("channel_") ||
            trimmed.startsWith("chat_") ||
            trimmed == "jayra_ai" ||
            trimmed == "assistant"
        ) {
            return trimmed
        }
        if (uid.isBlank() || uid == "user_telegram_me" || trimmed == "user_telegram_me") {
            return trimmed
        }
        return privateChatId(uid, trimmed)
    }

    suspend fun ensurePrivateChatRoomEntry(
        chatId: String,
        fallbackName: String = "",
        fallbackAvatar: String = ""
    ) {
        val resolvedId = resolveCanonicalChatId(chatId)
        if (!resolvedId.startsWith("dm_")) return
        val uid = currentUserId
        val peerId = parseOtherUidFromDmId(resolvedId, uid)
        if (peerId.isBlank()) return
        withContext(Dispatchers.IO) {
            val existing = chatDao.getChat(resolvedId).firstOrNull()
            if (existing != null &&
                existing.otherUserId.isNotBlank() &&
                existing.otherUserName.isNotBlank() &&
                existing.otherUserName != peerId
            ) {
                return@withContext
            }
            var resolvedName = fallbackName.takeIf { it.isNotBlank() && it != uid && it != peerId }
                ?: partnerNameCache[peerId]
                ?: existing?.otherUserName?.takeIf { it.isNotBlank() && it != uid && it != peerId }
                ?: ""
            var resolvedAvatar = fallbackAvatar.takeIf { it.isNotBlank() }
                ?: existing?.avatarUrl?.takeIf { it.isNotBlank() }
                ?: ""
            if (resolvedName.isBlank() && firestore != null) {
                val snap = runCatching {
                    Tasks.await(firestore.collection("users").document(peerId).get())
                }.getOrNull()
                resolvedName = snap?.getString("name")?.takeIf { it.isNotBlank() && it != uid && it != peerId }
                    ?: snap?.getString("username")?.takeIf { it.isNotBlank() && it != uid && it != peerId }
                    ?: ""
                if (resolvedName.isNotBlank()) {
                    partnerNameCache[peerId] = resolvedName
                }
                if (resolvedAvatar.isBlank()) {
                    resolvedAvatar = snap?.getString("avatarUrl")?.takeIf { it.isNotBlank() } ?: ""
                }
            }
            val participants = listOf(uid, peerId).filter { it.isNotBlank() }.distinct().sorted()
            val now = existing?.lastMessageTime ?: System.currentTimeMillis()
            val base = existing ?: ChatEntity(
                chatId = resolvedId,
                otherUserId = peerId,
                otherUserName = resolvedName.ifBlank { peerId },
                avatarUrl = resolvedAvatar,
                lastMessage = "",
                lastMessageTime = now,
                isRead = true,
                participants = Converters().listStringToDb(participants) ?: "",
                timestampMillis = now
            )
            chatDao.insertChat(
                base.copy(
                    otherUserId = peerId,
                    otherUserName = resolvedName.ifBlank { base.otherUserName.ifBlank { peerId } },
                    avatarUrl = resolvedAvatar.ifBlank { base.avatarUrl },
                    participants = Converters().listStringToDb(participants) ?: base.participants
                )
            )
        }
    }

    // -------------------------------------------------------------------------
    // Konversi entitas Room <-> model domain
    // -------------------------------------------------------------------------

    private fun toChatEntity(chat: Chat): ChatEntity =
        ChatEntity(
            chatId = chat.id,
            otherUserId = chat.otherUserId,
            otherUserName = chat.otherUserName,
            avatarUrl = chat.avatarUrl,
            lastMessage = chat.lastMessage,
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
            draftText = chat.draftText,
            isOnline = chat.isOnline,
            lastMessageStatus = chat.lastMessageStatus.name,
            lastMessageIsOutgoing = chat.lastMessageIsOutgoing,
            participants = Converters().listStringToDb(chat.participants) ?: "",
            timestampMillis = chat.timestampMillis
        )

    private fun resolveEffectiveChatName(entity: ChatEntity): String {
        if (entity.isGroup) return entity.otherUserName.ifBlank { entity.chatId }
        val alias = localAliasCache[entity.chatId]?.takeIf { it.isNotBlank() }
            ?: localAliasCache[entity.otherUserId]?.takeIf { it.isNotBlank() }
            ?: runCatching {
                com.jayra.app.di.AppModule.contactRepository.getLocalAlias(entity.chatId)
                    ?: entity.otherUserId.takeIf { it.isNotBlank() }?.let {
                        com.jayra.app.di.AppModule.contactRepository.getLocalAlias(it)
                    }
            }.getOrNull()
        val liveProfile = partnerNameCache[entity.otherUserId]?.takeIf { it.isNotBlank() }
        val fallback = entity.otherUserName.takeIf { it.isNotBlank() }
        return alias ?: liveProfile ?: fallback ?: entity.chatId
    }

    private fun toChat(entity: ChatEntity): Chat {
        val resolvedName = resolveEffectiveChatName(entity)
        return Chat(
            id = entity.chatId,
            name = resolvedName,
            avatarUrl = entity.avatarUrl,
            otherUserId = entity.otherUserId,
            otherUserName = if (entity.isGroup) entity.otherUserName else resolvedName,
            lastMessage = entity.lastMessage,
            timestamp = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(entity.lastMessageTime)),
            lastMessageTime = entity.lastMessageTime,
            unreadCount = entity.unreadCount,
            isPinned = entity.isPinned,
            isMuted = entity.isMuted || isChatMuted(entity.chatId),
            isRead = entity.isRead,
            isGroup = entity.isGroup,
            hasTopics = entity.hasTopics,
            isChannel = entity.isChannel,
            participants = Converters().listStringFromDb(entity.participants),
            isArchived = entity.isArchived,
            isFavorite = entity.isFavorite,
            hasDraft = entity.hasDraft,
            draftText = entity.draftText,
            isOnline = entity.isOnline,
            lastMessageStatus = MessageStatus.valueOf(entity.lastMessageStatus),
            lastMessageIsOutgoing = entity.lastMessageIsOutgoing,
            timestampMillis = entity.timestampMillis
        )
    }

    private fun toMessageEntity(msg: Message): MessageEntity =
        MessageEntity(
            id = msg.id,
            chatId = msg.chatId,
            senderId = msg.senderId,
            senderName = msg.senderName,
            receiverId = msg.receiverId,
            text = msg.text,
            type = msg.type.name,
            timestamp = msg.timestampMillis,
            status = msg.status.name,
            replyToId = msg.replyToId,
            replyToText = msg.replyToText,
            replyToSender = msg.replyToSender,
            forwardedFrom = msg.forwardedFrom,
            forwardedAt = msg.forwardedAt,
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
            linkPreviewTitle = msg.linkPreviewTitle,
            linkPreviewDescription = msg.linkPreviewDescription,
            linkPreviewImageUrl = msg.linkPreviewImageUrl,
            systemText = msg.systemText,
            disappearingSeconds = msg.disappearingSeconds,
            errorMessage = msg.errorMessage,
            reactions = Converters().reactionsToDb(msg.reactions) ?: "",
            pinned = msg.pinned,
            pinnedAt = msg.pinnedAt,
            pinnedBy = msg.pinnedBy,
            pinnedUntil = msg.pinnedUntil,
            edited = msg.edited,
            editedAt = msg.editedAt
        )

    private fun toMessage(entity: MessageEntity): Message =
        Message(
            id = entity.id,
            chatId = entity.chatId,
            senderId = entity.senderId,
            senderName = entity.senderName,
            receiverId = entity.receiverId,
            text = entity.text,
            type = MessageType.valueOf(entity.type),
            timestamp = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(entity.timestamp)),
            timestampMillis = entity.timestamp,
            dateGroup = "Today",
            status = MessageStatus.valueOf(entity.status),
            isMine = entity.senderId == currentUserId,
            replyToId = entity.replyToId,
            replyToText = entity.replyToText,
            replyToSender = entity.replyToSender,
            reactions = Converters().reactionsFromDb(entity.reactions),
            pinned = entity.pinned,
            pinnedAt = entity.pinnedAt,
            pinnedBy = entity.pinnedBy,
            pinnedUntil = entity.pinnedUntil,
            edited = entity.edited,
            editedAt = entity.editedAt,
            forwardedFrom = entity.forwardedFrom,
            forwardedAt = entity.forwardedAt,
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
            linkPreviewTitle = entity.linkPreviewTitle,
            linkPreviewDescription = entity.linkPreviewDescription,
            linkPreviewImageUrl = entity.linkPreviewImageUrl,
            systemText = entity.systemText,
            disappearingSeconds = entity.disappearingSeconds,
            errorMessage = entity.errorMessage
        )

    // -------------------------------------------------------------------------
    // Daftar obrolan (source of truth: Room)
    // -------------------------------------------------------------------------

    @Volatile private var chatSyncUid: String? = null
    private var chatSyncListener: com.google.firebase.firestore.ListenerRegistration? = null
    private val partnerNameCache = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val localAliasCache = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val _partnerNameVersion = MutableStateFlow(0L)
    private val partnerNameFetchInFlight: MutableSet<String> =
        java.util.Collections.synchronizedSet(mutableSetOf())

    fun setMyDisplayName(uid: String, displayName: String) {
        val clean = displayName.trim().take(80)
        if (uid.isNotBlank() && clean.isNotEmpty()) {
            myDisplayNameCache[uid] = clean
        }
    }

    /**
     * Propagates an edited contact alias immediately to the chat list, chat
     * room header cache, and local Room database so all screens update live.
     */
    fun updateLocalContactDisplayName(chatId: String, peerUid: String, displayName: String) {
        val clean = displayName.trim().replace(Regex("\\s+"), " ").take(80)
        if (clean.isEmpty()) return
        val resolvedChatId = if (chatId.isNotBlank()) resolveCanonicalChatId(chatId) else ""
        if (resolvedChatId.isNotBlank()) localAliasCache[resolvedChatId] = clean
        if (peerUid.isNotBlank()) localAliasCache[peerUid] = clean
        chatSnapshotCache.values.forEach { chat ->
            if (!chat.isGroup && (
                    (resolvedChatId.isNotBlank() && chat.id == resolvedChatId) ||
                    (peerUid.isNotBlank() && (chat.otherUserId == peerUid || chat.id.contains(peerUid)))
                )
            ) {
                chatSnapshotCache[chat.id] = chat.copy(otherUserName = clean, name = clean)
            }
        }
        _partnerNameVersion.value = _partnerNameVersion.value + 1L
        scope.launch(Dispatchers.IO) {
            if (peerUid.isNotBlank()) {
                runCatching { chatDao.updatePartnerDisplayName(clean, peerUid) }
            }
            if (resolvedChatId.isNotBlank()) {
                runCatching { chatDao.updateChatDisplayName(clean, resolvedChatId) }
            }
        }
    }

    private var authStateListener: com.google.firebase.auth.FirebaseAuth.AuthStateListener? = null

    /**
     * Removes the chats sync listener (account switch / teardown). Without
     * this, Firestore re-evaluates the still-registered query (constrained
     * to the OLD uid) under the NEW account's token after sign-in, which
     * the rules cannot prove for the new uid -> PERMISSION_DENIED banner.
     */
    fun stopRealtimeChatSync() {
        chatSyncListener?.remove()
        chatSyncListener = null
        chatSyncUid = null
        partnerProfileListeners.values.forEach { runCatching { it.remove() } }
        partnerProfileListeners.clear()
    }

    private val partnerProfileListeners = ConcurrentHashMap<String, com.google.firebase.firestore.ListenerRegistration>()

    /**
     * Watches a DM partner's public profile so display-name changes appear in
     * the chat list and chat header without reopening the app.
     */
    private fun observePartnerDisplayName(
        db: FirebaseFirestore,
        uid: String,
        peerId: String
    ) {
        if (peerId.isBlank() || peerId == uid) return
        // Keep an already-active listener for this session instead of removing
        // and re-subscribing on every chats snapshot emission.
        if (partnerProfileListeners.containsKey(peerId) && chatSyncUid == uid) return
        partnerProfileListeners.remove(peerId)?.remove()
        val listener = try {
            db.collection("users").document(peerId)
                .addSnapshotListener { snapshot, error ->
                    if (error != null || snapshot == null || !snapshot.exists()) return@addSnapshotListener
                    val name = snapshot.getString("name")?.takeIf { it.isNotBlank() }
                        ?: snapshot.getString("username")?.takeIf { it.isNotBlank() }
                        ?: return@addSnapshotListener
                    if (partnerNameCache[peerId] == name) return@addSnapshotListener
                    partnerNameCache[peerId] = name
                    val hasLocalAlias = localAliasCache.containsKey(peerId) ||
                        chatSnapshotCache.values.any { !it.isGroup && it.otherUserId == peerId && localAliasCache.containsKey(it.id) }
                    _partnerNameVersion.value = _partnerNameVersion.value + 1L
                    scope.launch(Dispatchers.IO) {
                        if (!hasLocalAlias) {
                            runCatching { chatDao.updatePartnerDisplayName(name, peerId) }
                            chatSnapshotCache.values.forEach { chat ->
                                if (!chat.isGroup && (chat.otherUserId == peerId || chat.id.contains(peerId))) {
                                    chatSnapshotCache[chat.id] = chat.copy(otherUserName = name, name = name)
                                }
                            }
                        }
                        // Also refresh the cached participantProfiles fallback on DM chat docs.
                        val myUid = chatSyncUid ?: return@launch
                        if (myUid.isBlank()) return@launch
                        runCatching {
                            val chatIds = chatSnapshotCache.values
                                .filter { !it.isGroup && (it.otherUserId == peerId || it.id.contains(peerId)) }
                                .map { it.id }
                            for (chatId in chatIds) {
                                Tasks.await(
                                    db.collection("chats").document(chatId)
                                        .set(
                                            mapOf("participantProfiles" to mapOf(peerId to mapOf("name" to name))),
                                            SetOptions.merge()
                                        )
                                )
                            }
                        }
                    }
                }
        } catch (_: Exception) {
            null
        }
        if (listener != null) partnerProfileListeners[peerId] = listener
    }

    private fun ensureAuthSyncBridge() {
        if (authStateListener != null) return
        val authInstance = auth ?: return
        val listener = com.google.firebase.auth.FirebaseAuth.AuthStateListener { firebaseAuth ->
            val newUid = firebaseAuth.currentUser?.uid
            if (chatSyncUid != null && chatSyncUid != newUid) {
                stopRealtimeChatSync()
                _syncError.value = null
            }
            if (newUid != null) {
                ensureRealtimeChatSync()
            }
        }
        authStateListener = listener
        runCatching { authInstance.addAuthStateListener(listener) }
            .onFailure { Log.e("CHAT_ERROR", it.message ?: it.toString(), it) }
    }

    @Synchronized
    fun ensureRealtimeChatSync() {
        val db = firestore ?: return
        val firebaseUser = auth?.currentUser
        if (firebaseUser == null) {
            // Never register Firestore listeners while signed out: they only
            // produce misleading PERMISSION_DENIED spam. Surface a clear
            // auth error instead (banner shows the raw message).
            reportSyncError(IllegalStateException("Belum login: pengguna Firebase belum ter-autentikasi"))
            return
        }
        val uid = firebaseUser.uid
        ensureAuthSyncBridge()
        // Gate on the app-active account: during a switch, FirebaseAuth may
        // already hold the NEW user while activeUserId still points at the
        // old account (or vice versa). Registering the chats query then as
        // the wrong principal produces PERMISSION_DENIED. The auth-state
        // bridge + ChatList re-collection re-trigger this once aligned.
        val activeUid = com.jayra.app.security.AccountSessionManager.activeUserId.value
        if (!activeUid.isNullOrBlank() && activeUid != uid) {
            chatSyncListener?.remove()
            chatSyncListener = null
            chatSyncUid = null
            return
        }
        ensureAuthSyncBridge()
        if (chatSyncUid == uid && chatSyncListener != null) return
        resetForAccountSwitch()
        chatSyncUid = uid
        JayraApp.appContextOrNull()?.let { appCtx ->
            scope.launch(Dispatchers.IO) {
                try {
                    // Proactively refresh the ID token (cached if still
                    // valid) so sync does not run with an expired token,
                    // which Firestore rejects as PERMISSION_DENIED.
                    runCatching {
                        com.google.android.gms.tasks.Tasks.await(
                            firebaseUser.getIdToken(false),
                            10,
                            java.util.concurrent.TimeUnit.SECONDS
                        )
                    }.onFailure {
                        Log.e("CHAT_ERROR", it.message ?: it.toString(), it)
                    }
                    JayraSignalManager.ensureKeysPublished(appCtx, uid, db)
                    if (JayraSignalManager.hasLocalVaultSecret(uid, appCtx)) {
                        retryDecryptLockedMessages()
                    }
                } catch (e: Exception) {
                    Log.e("FirebaseError", e.message ?: e.toString(), e)
                }
            }
        }
        chatSyncListener = db.collection("chats")
            .whereArrayContains("participants", uid)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) {
                    reportSyncError(error)
                    return@addSnapshotListener
                }
                _syncError.value = null
                scope.launch(Dispatchers.IO) {
                    for (doc in snapshot.documents) {
                        val data = doc.data ?: continue
                        val rawCloudTs = (data["lastMessageTime"] as? Number)?.toLong()
                            ?: (data["timestampMillis"] as? Number)?.toLong()
                            ?: 0L
                        val deletedAt = getDeletedChatTimestamp(uid, doc.id)
                        if (deletedAt != null && rawCloudTs <= deletedAt) {
                            knownExistingChats.remove(doc.id)
                            continue
                        } else if (deletedAt != null && rawCloudTs > deletedAt) {
                            clearDeletedChatTimestamp(uid, doc.id)
                        }
                        knownExistingChats.add(doc.id)
                        val isGroup = data["isGroup"] as? Boolean ?: false
                        val participants = (data["participants"] as? List<*>)
                            ?.filterIsInstance<String>() ?: emptyList()
                        val otherId = if (isGroup) {
                            data["otherUserId"] as? String ?: ""
                        } else {
                            participants.firstOrNull { it != uid }
                                ?: parseOtherUidFromDmId(doc.id, uid)
                        }
                        if (!isGroup && otherId.isNotBlank() && otherId != uid) {
                            observePartnerDisplayName(db, uid, otherId)
                        }
                        val existing = chatDao.getChat(doc.id).firstOrNull()
                        val profiles = data["participantProfiles"] as? Map<*, *>
                        val otherProfile = profiles?.get(otherId) as? Map<*, *>
                        val participantNames = data["participantNames"] as? Map<*, *>
                        fun usableName(value: String?): String? =
                            value?.takeIf { it.isNotBlank() && it != uid && it != otherId }
                        val localAlias = usableName(localAliasCache[doc.id])
                            ?: usableName(localAliasCache[otherId])
                            ?: runCatching {
                                com.jayra.app.di.AppModule.contactRepository.getLocalAlias(doc.id)
                                    ?: otherId.takeIf { it.isNotBlank() }?.let {
                                        com.jayra.app.di.AppModule.contactRepository.getLocalAlias(it)
                                    }
                            }.getOrNull()
                        // Local user alias wins; otherwise live users/{peer} listener
                        // (partnerNameCache) wins over denormalized participantProfiles.
                        var otherName = (localAlias ?: com.jayra.app.model.DisplayNameLogic.resolveChatName(
                            cachedProfileName = usableName(partnerNameCache[otherId]),
                            participantProfileName = usableName(otherProfile?.get("name") as? String),
                            participantUsername = usableName(otherProfile?.get("username") as? String),
                            existingName = usableName(participantNames?.get(otherId) as? String)
                                ?: usableName(existing?.otherUserName)
                        )).ifBlank {
                            if (isGroup) (data["name"] as? String).orEmpty() else ""
                        }
                        var avatar = (otherProfile?.get("avatarUrl") as? String)
                            ?.takeIf { it.isNotBlank() }
                            ?: (if (isGroup) (data["avatarUrl"] as? String)?.takeIf { it.isNotBlank() } else null)
                            ?: existing?.avatarUrl?.takeIf { it.isNotBlank() }
                            ?: ""
                        if (otherName.isBlank() && !isGroup && otherId.isNotBlank() && otherId != uid &&
                            partnerNameFetchInFlight.add(otherId)
                        ) {
                            try {
                                val userSnap = runCatching {
                                    Tasks.await(db.collection("users").document(otherId).get())
                                }.getOrNull()
                                val fetchedName = usableName(userSnap?.getString("name"))
                                    ?: usableName(userSnap?.getString("username"))
                                if (!fetchedName.isNullOrBlank()) {
                                    partnerNameCache[otherId] = fetchedName
                                    otherName = fetchedName
                                }
                                val fetchedAvatar = userSnap?.getString("avatarUrl")
                                    ?.takeIf { it.isNotBlank() }
                                if (!fetchedAvatar.isNullOrBlank()) avatar = fetchedAvatar
                            } finally {
                                partnerNameFetchInFlight.remove(otherId)
                            }
                        }
                        val ts = (data["lastMessageTime"] as? Number)?.toLong()
                            ?: (data["timestampMillis"] as? Number)?.toLong()
                            ?: System.currentTimeMillis()
                        val lastSender = data["lastSenderId"] as? String ?: ""
                        val isIncoming = lastSender.isNotBlank() && lastSender != uid
                        val latestRoomMsg = runCatching {
                            messageDao.getRecentMessages(doc.id, 1).firstOrNull()
                        }.getOrNull()
                        val latestMsgPreview = latestRoomMsg?.let { m ->
                            val vd = m.voiceDurationMillis
                            val raw = m.text
                            when {
                                vd != null -> buildVoiceNoteSummaryText(vd)
                                raw.trimStart().startsWith("{") -> {
                                    when (EncryptedMediaHelper.parseMediaPayload(raw)?.type) {
                                        "image" -> "Foto"
                                        "video" -> "Video"
                                        "audio" -> "Pesan suara"
                                        "file" -> "Dokumen"
                                        else -> raw
                                    }
                                }
                                else -> raw
                            }
                        }.orEmpty()
                        val docPreview = data["lastMessage"] as? String
                        val isLockPlaceholder = docPreview == "🔒 Pesan terenkripsi" || docPreview == "Pesan terenkripsi"
                        val rawLastMessage = when {
                            latestMsgPreview.isNotBlank() && !latestMsgPreview.startsWith("[Pesan") ->
                                latestMsgPreview
                            existing != null && existing.lastMessage.isNotBlank() && !existing.lastMessage.startsWith("[Pesan") && !existing.lastMessage.startsWith("🔒") ->
                                existing.lastMessage
                            !isLockPlaceholder && !docPreview.isNullOrBlank() -> docPreview
                            else -> existing?.lastMessage.orEmpty()
                        }
                        val resolvedLastMessage = EncryptedMediaHelper.formatMediaPreview(rawLastMessage)
                        val resolvedTime = maxOf(
                            existing?.lastMessageTime ?: 0L,
                            latestRoomMsg?.timestamp ?: 0L,
                            if (existing == null) ts else 0L
                        ).let { if (it > 0L) it else ts }
                        val resolvedIsOutgoing = when {
                            latestRoomMsg != null && latestRoomMsg.senderId != "system" ->
                                latestRoomMsg.senderId == uid
                            existing != null -> existing.lastMessageIsOutgoing
                            else -> !isIncoming
                        }
                        val resolvedStatus = when {
                            latestRoomMsg != null && latestRoomMsg.senderId == uid -> latestRoomMsg.status
                            existing != null -> existing.lastMessageStatus
                            else -> MessageStatus.SENT.name
                        }
                        val entity = ChatEntity(
                            chatId = doc.id,
                            otherUserId = otherId,
                            otherUserName = otherName.ifBlank { existing?.otherUserName.orEmpty() },
                            avatarUrl = avatar,
                            lastMessage = resolvedLastMessage,
                            lastMessageTime = resolvedTime,
                            unreadCount = existing?.unreadCount
                                ?: ((data["unreadCounts"] as? Map<*, *>)?.get(uid) as? Number)?.toInt()?.coerceAtLeast(0)
                                ?: 0,
                            isPinned = existing?.isPinned ?: false,
                            isMuted = existing?.isMuted ?: false,
                            isRead = existing?.isRead ?: !isIncoming,
                            isGroup = isGroup,
                            hasTopics = data["hasTopics"] as? Boolean ?: false,
                            isChannel = data["isChannel"] as? Boolean ?: false,
                            isArchived = existing?.isArchived ?: false,
                            isFavorite = existing?.isFavorite ?: false,
                            hasDraft = existing?.hasDraft ?: false,
                            draftText = existing?.draftText ?: "",
                            isOnline = existing?.isOnline ?: false,
                            lastMessageStatus = resolvedStatus,
                            lastMessageIsOutgoing = resolvedIsOutgoing,
                            participants = Converters().listStringToDb(participants) ?: "",
                            timestampMillis = resolvedTime
                        )
                        val latestDeletedAt = getDeletedChatTimestamp(uid, doc.id)
                        if (latestDeletedAt != null && rawCloudTs <= latestDeletedAt) {
                            knownExistingChats.remove(doc.id)
                            continue
                        }
                        val latestExisting = chatDao.getChatOnce(doc.id)
                        val latestLocalTs = maxOf(
                            latestExisting?.lastMessageTime ?: 0L,
                            latestExisting?.timestampMillis ?: 0L
                        )
                        val hasNewerCloudMsg = latestExisting != null && rawCloudTs > latestLocalTs
                        val cloudUnread = ((data["unreadCounts"] as? Map<*, *>)?.get(uid) as? Number)
                            ?.toInt()
                            ?.coerceAtLeast(0)
                        val cloudIsIncoming = (data["lastSenderId"] as? String)
                            ?.let { it.isNotBlank() && it != uid }
                            ?: isIncoming
                        val finalEntity = if (latestExisting != null) {
                            val effectiveMuted = latestExisting.isMuted || isChatMuted(doc.id)
                            val nextTime = if (hasNewerCloudMsg) maxOf(entity.timestampMillis, rawCloudTs) else entity.timestampMillis
                            entity.copy(
                                lastMessageTime = nextTime,
                                timestampMillis = nextTime,
                                lastMessageIsOutgoing = if (hasNewerCloudMsg) !cloudIsIncoming else entity.lastMessageIsOutgoing,
                                isPinned = latestExisting.isPinned,
                                isMuted = effectiveMuted,
                                isArchived = if (hasNewerCloudMsg && cloudIsIncoming && !effectiveMuted) false else latestExisting.isArchived,
                                isFavorite = latestExisting.isFavorite,
                                unreadCount = if (hasNewerCloudMsg && cloudUnread != null) cloudUnread else latestExisting.unreadCount,
                                isRead = if (hasNewerCloudMsg) !cloudIsIncoming else latestExisting.isRead,
                                hasDraft = latestExisting.hasDraft,
                                draftText = latestExisting.draftText
                            )
                        } else entity
                        chatDao.insertChat(finalEntity)
                        chatSnapshotCache[doc.id] = toChat(finalEntity)
                        syncDeltaAndReceiptIfNeeded(db, doc.id, ts, latestRoomMsg)
                    }
                }
            }
    }

    private suspend fun syncDeltaAndReceiptIfNeeded(
        db: FirebaseFirestore,
        chatId: String,
        cloudLastTs: Long,
        latestRoomMsg: MessageEntity?
    ) {
        // 1. Hemat kuota Firestore: HANYA fetch pesan kalau lokal kosong (reinstall) atau server punya pesan lebih baru.
        val localCount = runCatching { messageDao.countMessages(chatId) }.getOrDefault(0)
        val needMsgFetch = localCount == 0 ||
            latestRoomMsg == null ||
            cloudLastTs > latestRoomMsg.timestamp + 1_000L
        if (needMsgFetch && activeOpenChatId != chatId) {
            val limitCount = if (localCount == 0) 30L else 10L
            val snap = runCatching {
                Tasks.await(
                    db.collection("chats").document(chatId)
                        .collection("messages")
                        .orderBy("timestamp", Query.Direction.ASCENDING)
                        .limitToLast(limitCount)
                        .get()
                )
            }.getOrNull()
            val docs = snap?.documents?.filterIsInstance<QueryDocumentSnapshot>().orEmpty()
            if (docs.isNotEmpty()) {
                if (oldestMessageCursor[chatId] == null) {
                    oldestMessageCursor[chatId] = docs.first()
                    exhaustedMessageHistory.remove(chatId)
                }
                processSnapshotMessages(chatId, docs)
            }
        }
        // 2. Pantau 1 dokumen receipt saja jika pesan terakhir outgoing belum READ; auto-lepas saat READ.
        val refreshedLatest = runCatching {
            messageDao.getRecentMessages(chatId, 5).firstOrNull { it.senderId != "system" }
        }.getOrNull()
        val isPendingOutgoing = refreshedLatest != null &&
            refreshedLatest.senderId == currentUserId &&
            (refreshedLatest.status == MessageStatus.SENT.name ||
                refreshedLatest.status == MessageStatus.DELIVERED.name)
        if (isPendingOutgoing && !chatReceiptListeners.containsKey(chatId)) {
            val targetMsgId = refreshedLatest!!.id
            val rcptReg = db.collection("chats")
                .document(chatId)
                .collection("receipts")
                .document(targetMsgId)
                .addSnapshotListener { rcptDoc, err ->
                    if (err != null || rcptDoc == null || !rcptDoc.exists()) return@addSnapshotListener
                    val deliveredAt = rcptDoc.getTimestamp("deliveredAt")
                    val readAt = rcptDoc.getTimestamp("readAt")
                    scope.launch(Dispatchers.IO) {
                        applyReceiptStatus(chatId, rcptDoc.id, deliveredAt, readAt)
                        if (readAt != null) {
                            chatReceiptListeners.remove(chatId)?.remove()
                        }
                    }
                }
            val prev = chatReceiptListeners.putIfAbsent(chatId, rcptReg)
            if (prev != null) rcptReg.remove()
        } else if (!isPendingOutgoing) {
            chatReceiptListeners.remove(chatId)?.remove()
        }
    }

    private fun parseOtherUidFromDmId(chatId: String, myUid: String): String {
        if (!chatId.startsWith("dm_")) return ""
        val rest = chatId.removePrefix("dm_")
        // Canonical form dm_<minUid>_<maxUid>; uids may contain underscores,
        // so anchor on the known own uid instead of splitting blindly.
        val ownPrefix = "${myUid}_"
        if (myUid.isNotBlank() && rest.startsWith(ownPrefix)) {
            return rest.removePrefix(ownPrefix)
        }
        val ownSuffix = "_$myUid"
        if (myUid.isNotBlank() && rest.endsWith(ownSuffix)) {
            return rest.removeSuffix(ownSuffix)
        }
        val parts = rest.split("_", limit = 2)
        return parts.firstOrNull { it != myUid && it.isNotBlank() } ?: ""
    }

    fun getChats(): Flow<List<Chat>> {
        ensureRealtimeChatSync()
        return combine(chatDao.getAllChats(), _partnerNameVersion) { entities, _ ->
            entities.map { toChat(it) }
        }
    }

    fun getNonArchivedChats(): Flow<List<Chat>> {
        ensureRealtimeChatSync()
        return combine(chatDao.getNonArchivedChats(), _partnerNameVersion) { entities, _ ->
            entities.map { toChat(it) }
        }
    }

    suspend fun getChatSnapshotByIdSuspend(chatId: String): Chat? {
        val resolvedId = resolveCanonicalChatId(chatId)
        return withContext(Dispatchers.IO) {
            chatDao.getChat(resolvedId).firstOrNull()?.let { ent ->
                toChat(ent).also { chatSnapshotCache[resolvedId] = it }
            }
        }
    }

    fun getChatSnapshotById(chatId: String): Chat? {
        val resolvedId = resolveCanonicalChatId(chatId)
        chatSnapshotCache[resolvedId]?.let { return it }
        scope.launch {
            chatDao.getChat(resolvedId).firstOrNull()?.let { ent ->
                chatSnapshotCache[resolvedId] = toChat(ent)
            }
        }
        return null
    }

    fun observeChat(chatId: String): Flow<Chat?> {
        val resolvedId = resolveCanonicalChatId(chatId)
        return combine(chatDao.getChat(resolvedId), _partnerNameVersion) { entity, _ ->
            entity?.let { toChat(it) }
        }
    }

    // -------------------------------------------------------------------------
    // Pesan (source of truth: Room)
    // -------------------------------------------------------------------------

    fun getMessages(chatId: String): Flow<List<Message>> {
        val resolvedId = resolveCanonicalChatId(chatId)
        return messageDao.getMessagesForChat(resolvedId).map { entities -> entities.map { toMessage(it) } }
    }

    fun hasOlderMessages(chatId: String): Boolean {
        val resolvedChatId = resolveCanonicalChatId(chatId)
        return oldestMessageCursor.containsKey(resolvedChatId) && resolvedChatId !in exhaustedMessageHistory
    }

    suspend fun loadOlderMessages(chatId: String): OlderMessagePage {
        val resolvedChatId = resolveCanonicalChatId(chatId)
        if (firestore == null || resolvedChatId in exhaustedMessageHistory) {
            return OlderMessagePage(emptyList(), hasMore = false)
        }
        val cursor = oldestMessageCursor[resolvedChatId]
            ?: return OlderMessagePage(emptyList(), hasMore = false)
        val documents = withContext(Dispatchers.IO) {
            Tasks.await(
                firestore.collection("chats")
                    .document(resolvedChatId)
                    .collection("messages")
                    .orderBy("timestamp", Query.Direction.ASCENDING)
                    .endBefore(cursor)
                    .limitToLast(MESSAGE_PAGE_SIZE)
                    .get()
            ).documents.filterIsInstance<QueryDocumentSnapshot>()
        }
        if (documents.isEmpty()) {
            oldestMessageCursor.remove(resolvedChatId)
            exhaustedMessageHistory.add(resolvedChatId)
            return OlderMessagePage(emptyList(), hasMore = false)
        }
        oldestMessageCursor[resolvedChatId] = documents.first()
        val hasMore = documents.size.toLong() == MESSAGE_PAGE_SIZE
        if (!hasMore) exhaustedMessageHistory.add(resolvedChatId)
        val clearedAt = clearedAtFor(resolvedChatId)
        val olderMessages = documents.mapNotNull { doc ->
            if ("$resolvedChatId:${doc.id}" in _deletedIds) return@mapNotNull null
            val olderData = doc.data
            if (DeleteLogic.shouldHideForUser(
                    (olderData["deletedForEveryone"] as? Boolean) == true,
                    DeleteLogic.parseDeletedFor(olderData["deletedFor"]),
                    currentUserId
                )
            ) {
                runCatching { messageDao.deleteMessage(resolvedChatId, doc.id) }
                return@mapNotNull null
            }
            val rawTs = doc.data["timestamp"] as? com.google.firebase.Timestamp
            val docTs = rawTs?.toDate()?.time ?: 0L
            if (clearedAt > 0L && docTs > 0L && docTs <= clearedAt) return@mapNotNull null
            val parsed = parseMessageDocument(resolvedChatId, doc) ?: return@mapNotNull null
            val existingLocal = messageDao.getMessageById(resolvedChatId, doc.id)
            val resolvedText = resolveDocPlaintext(doc, parsed, existingLocal)
            val preservedStatus = existingLocal?.let {
                runCatching { MessageStatus.valueOf(it.status) }.getOrNull()
            } ?: parsed.status
            parsed.copy(text = resolvedText, status = preservedStatus)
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
        messageId: String? = null,
        forwardedFrom: String? = null,
        forwardedAt: Long = 0L,
        disappearingSeconds: Long? = null
    ): Message {
        require(chatId.isNotBlank()) { "chatId tidak boleh kosong." }
        val resolvedChatId = resolveCanonicalChatId(chatId)
        val trimmed = text.trim()
        require(trimmed.isNotEmpty()) { "Pesan tidak boleh kosong atau hanya spasi." }

        val uid = currentUserId
        val now = System.currentTimeMillis()
        val msgId = messageId?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
        val timeString = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(now))
        val receiverId = otherUserIdFor(resolvedChatId)

        val sendingMsg = Message(
            id = msgId,
            chatId = resolvedChatId,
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
            forwardedFrom = forwardedFrom,
            forwardedAt = if (!forwardedFrom.isNullOrBlank()) (forwardedAt.takeIf { it > 0L } ?: now) else 0L,
            topicId = topicId,
            disappearingSeconds = disappearingSeconds
        )

        // 1. Segera simpan ke Room (SENDING) & sinkronkan preview Chat List
        //    sebelum operasi jaringan agar bubble langsung muncul di UI.
        withContext(Dispatchers.IO) {
            messageDao.insertMessage(toMessageEntity(sendingMsg))
            ensurePrivateChatRoomEntry(resolvedChatId)
            updateChatOnSend(resolvedChatId, trimmed, now, MessageStatus.SENDING)
        }

        val chatMutex = sendMutexes.getOrPut(resolvedChatId) { Mutex() }
        var failurePhase = "network"
        return chatMutex.withLock {
            try {
            // 2. Kirim ke Firestore (v2 Signal PQXDH jika penerima sudah update).
            withContext(Dispatchers.IO) {
            if (firestore != null && auth?.currentUser != null) {
                val appCtx = JayraApp.appContextOrNull()
                val hasSignalBundle = receiverId.isNotBlank() &&
                    receiverId != uid &&
                    (JayraSignalManager.hasRemoteBundle(receiverId, firestore) ||
                        JayraSignalManager.hasRemoteBundle(receiverId, firestore, forceRefresh = true))
                val canUseSignalV2 = appCtx != null && hasSignalBundle
                // Legacy fallback encrypts with THIS device's Keystore key: only
                // readable on this device. It is therefore acceptable only when
                // the receiver is another saved account on this same device.
                // For a remote peer without a published Signal bundle, fail the
                // send explicitly instead of creating a permanently unreadable
                // "[Pesan tidak dapat didekripsi]" message on their device.
                val isSameDeviceAccount = !hasSignalBundle && appCtx != null &&
                    receiverId.isNotBlank() && receiverId != uid &&
                    runCatching {
                        com.jayra.app.security.AccountSessionManager.loadAccounts(appCtx)
                            .any { it.uid == receiverId }
                    }.getOrDefault(false)
                failurePhase = "encryption"
                val (cipherText, iv) = when {
                    canUseSignalV2 -> {
                        val (sigCipher, sigType) = JayraSignalManager.encryptForUser(
                            context = appCtx!!,
                            myUid = uid,
                            targetUid = receiverId,
                            plainText = trimmed,
                            firestore = firestore
                        )
                        // Identity may have been auto-trusted during encrypt;
                        // drop the one-time system notice (non-blocking).
                        insertSecurityNoticeIfNeeded(resolvedChatId, uid, receiverId)
                        sigCipher to "signal:$sigType"
                    }
                    isSameDeviceAccount || receiverId.isBlank() || receiverId == uid ->
                        EncryptionHelper.encrypt(trimmed)
                    else -> throw IllegalStateException(
                        "Kunci E2EE penerima belum tersedia. Minta penerima membuka Jayra versi terbaru, lalu kirim ulang pesan ini."
                    )
                }
                val (senderCopyCipher, senderCopyIv) = JayraSignalManager.encryptSenderCopy(uid, trimmed)
                val recipientVaultTriple = if (receiverId != uid) {
                    JayraSignalManager.getRemoteVaultPublicKey(receiverId, firestore!!)?.let { remotePub ->
                        runCatching { JayraSignalManager.encryptRecipientVaultCopy(remotePub, trimmed) }.getOrNull()
                    }
                } else null
                failurePhase = "network"
                val myResolvedName = myDisplayNameCache[uid]
                    ?: auth.currentUser?.displayName?.takeIf { it.isNotBlank() }?.also {
                        myDisplayNameCache[uid] = it
                    }
                    ?: runCatching {
                        val snap = Tasks.await(firestore!!.collection("users").document(uid).get())
                        snap.getString("name")?.takeIf { it.isNotBlank() }
                            ?: snap.getString("username")?.takeIf { it.isNotBlank() }
                    }.getOrNull()?.also { myDisplayNameCache[uid] = it }
                    ?: "Pengguna Jayra"
                val participants = listOf(uid, receiverId).filter { it.isNotBlank() }.distinct().sorted()
                val chatMeta = buildMap<String, Any> {
                    put("participants", participants)
                    put("lastSenderId", uid)
                    put("lastMessage", "Pesan terenkripsi")
                    put("lastMessageTime", now)
                    put("timestampMillis", now)
                    if (resolvedChatId.startsWith("dm_")) put("isGroup", false)
                    put("updatedAt", com.google.firebase.firestore.FieldValue.serverTimestamp())
                }
                val data = buildMessagePayload(
                    senderId = uid, senderName = myResolvedName, receiverId = receiverId, cipherText = cipherText, iv = iv,
                    timeString = timeString, topicId = topicId,
                    replyToId = replyTo?.id, replyToText = replyTo?.text, replyToSender = replyTo?.senderName
                ).toMutableMap().apply {
                    if (!forwardedFrom.isNullOrBlank()) {
                        put("forwardedFrom", forwardedFrom.take(100))
                        put("forwardedAt", (forwardedAt.takeIf { it > 0L } ?: now))
                    }
                    put("senderCipherText", senderCopyCipher)
                    put("senderIv", senderCopyIv)
                    disappearingSeconds?.takeIf { it > 0L }?.let { put("disappearingSeconds", it) }
                    if (recipientVaultTriple != null) {
                        put("recipientVaultCipher", recipientVaultTriple.first)
                        put("recipientVaultIv", recipientVaultTriple.second)
                        put("recipientVaultEphemeralPub", recipientVaultTriple.third)
                    }
                }
                val chatRef = firestore!!.collection("chats").document(resolvedChatId)
                val msgRef = chatRef.collection("messages").document(msgId)
                if (knownExistingChats.contains(resolvedChatId)) {
                    // 1-round-trip atomic WriteBatch untuk chat yang sudah ada.
                    val batch = firestore.batch()
                    batch.set(chatRef, chatMeta, SetOptions.merge())
                    batch.set(msgRef, data)
                    try {
                        Tasks.await(batch.commit())
                    } catch (batchError: Exception) {
                        // Legacy chat docs (e.g. missing participants) can make
                        // the batch update fail where sequential set() calls
                        // still succeed via the create/message rules. Fall back
                        // once instead of failing the send permanently.
                        Log.e("CHAT_ERROR", batchError.message ?: batchError.toString(), batchError)
                        runCatching { Tasks.await(chatRef.set(chatMeta, SetOptions.merge())) }
                        Tasks.await(msgRef.set(data))
                    }
                } else {
                    // Chat perdana: pastikan dokumen induk chats/{chatId} dibuat dulu
                    // agar aturan exists(...) pada subkoleksi messages di firestore.rules lolos.
                    Tasks.await(chatRef.set(chatMeta, SetOptions.merge()))
                    knownExistingChats.add(resolvedChatId)
                    Tasks.await(msgRef.set(data))
                }
            }
            } // end withContext(IO)
            // 3. Sukses → status SENT (jangan turunkan status jika DELIVERED/READ sudah masuk).
            val finalStatus = withContext(Dispatchers.IO) {
                val existingStatus = messageDao.getMessageById(resolvedChatId, msgId)?.status
                val upgraded = when (existingStatus) {
                    MessageStatus.READ.name -> MessageStatus.READ
                    MessageStatus.DELIVERED.name -> MessageStatus.DELIVERED
                    else -> MessageStatus.SENT
                }
                val sentMsg = sendingMsg.copy(status = upgraded)
                messageDao.insertMessage(toMessageEntity(sentMsg))
                updateChatOnSend(resolvedChatId, trimmed, now, upgraded)
                markChatRead(resolvedChatId)
                upgraded
            }
            sendingMsg.copy(status = finalStatus)
        } catch (e: Exception) {
            if (e is com.google.firebase.firestore.FirebaseFirestoreException &&
                e.code == com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED
            ) {
                knownExistingChats.remove(resolvedChatId)
            }
            // 4. Gagal → status FAILED_* sesuai fase, pesan tetap tampil di UI.
            val failedStatus = if (failurePhase == "encryption") {
                MessageStatus.FAILED_ENCRYPTION
            } else {
                MessageStatus.FAILED_NETWORK
            }
            // Raw exception text is stored on the bubble and rethrown for the
            // ViewModel to surface as a Toast — never swallowed silently.
            val reason = (e.message ?: e.javaClass.simpleName).take(300)
            Log.e("CHAT_ERROR", e.message ?: e.toString(), e)
            Log.e(
                "ChatRepo",
                "sendMessage gagal phase=$failurePhase chatId=$resolvedChatId msgId=$msgId " +
                    "uid=$uid peer=$receiverId status=$failedStatus: ${e.message}",
                e
            )
            val failedMsg = sendingMsg.copy(status = failedStatus, errorMessage = reason)
            withContext(Dispatchers.IO) {
                messageDao.insertMessage(toMessageEntity(failedMsg))
                val latest = messageDao.getRecentMessages(resolvedChatId, 1).firstOrNull()
                if (latest?.id == msgId) {
                    chatDao.updateLastMessageStatus(resolvedChatId, failedStatus.name)
                }
            }
            throw e
        }
        }
    }

    suspend fun resendMessage(chatId: String, messageId: String): Message {
        val resolvedChatId = resolveCanonicalChatId(chatId)
        val entity = withContext(Dispatchers.IO) { messageDao.getMessageById(resolvedChatId, messageId) }
            ?: throw IllegalStateException("Pesan tidak ditemukan: $messageId")
        val msg = toMessage(entity)
        require(
            msg.status == MessageStatus.FAILED ||
                msg.status == MessageStatus.FAILED_ENCRYPTION ||
                msg.status == MessageStatus.FAILED_NETWORK
        ) { "Hanya pesan yang gagal dapat dikirim ulang." }
        val reply = msg.replyToId?.let { replyId ->
            Message(
                id = replyId,
                chatId = resolvedChatId,
                senderName = msg.replyToSender.orEmpty(),
                text = msg.replyToText.orEmpty()
            )
        }
        return sendMessage(
            chatId = resolvedChatId,
            text = msg.text,
            replyTo = reply,
            topicId = msg.topicId,
            messageId = messageId,
            forwardedFrom = msg.forwardedFrom,
            forwardedAt = msg.forwardedAt
        )
    }

    private val retryMutex = Mutex()

    /**
     * Offline queue drain: re-sends every locally FAILED message of the active
     * account's database (in practice: messages composed offline). Triggered on
     * network regain, app start and account switch. One pass per trigger —
     * messages that still fail (e.g. still offline) simply stay FAILED for the
     * next trigger or manual tap-to-resend. Safe to call concurrently.
     */
    suspend fun retryPendingMessages() = retryMutex.withLock {
        // Never "deliver" queued messages without a live auth/Firestore session:
        // sendMessage would skip the network block and mark them DELIVERED locally.
        if (firestore == null || auth?.currentUser == null) return@withLock
        val pending = withContext(Dispatchers.IO) {
            messageDao.getFailedMessages()
        }
        for (entity in pending) {
            runCatching { resendMessage(entity.chatId, entity.id) }
                .onFailure {
                    Log.w("ChatRepo", "Retry pesan gagal id=${entity.id}: ${it.message}")
                }
        }
    }

    private suspend fun updateChatOnSend(
        chatId: String,
        lastMessage: String,
        now: Long,
        status: MessageStatus = MessageStatus.SENT
    ) {
        val resolvedId = resolveCanonicalChatId(chatId)
        val existing = withContext(Dispatchers.IO) { chatDao.getChat(resolvedId).firstOrNull() }
        val peerId = existing?.otherUserId?.takeIf { it.isNotBlank() }
            ?: parseOtherUidFromDmId(resolvedId, currentUserId)
        val peerName = existing?.otherUserName?.takeIf { it.isNotBlank() && it != peerId }
            ?: partnerNameCache[peerId]
            ?: existing?.otherUserName
            ?: peerId
        val participants = if (peerId.isNotBlank() && currentUserId.isNotBlank()) {
            Converters().listStringToDb(listOf(currentUserId, peerId).distinct().sorted()) ?: ""
        } else {
            existing?.participants ?: ""
        }
        val ent = existing ?: ChatEntity(
            chatId = resolvedId,
            otherUserId = peerId,
            otherUserName = peerName,
            lastMessageTime = now,
            participants = participants
        )
        val updatedEnt = ent.copy(
            otherUserId = ent.otherUserId.ifBlank { peerId },
            otherUserName = ent.otherUserName.ifBlank { peerName },
            participants = ent.participants.ifBlank { participants },
            lastMessage = lastMessage,
            lastMessageTime = now,
            unreadCount = ent.unreadCount,
            isRead = true,
            lastMessageIsOutgoing = true,
            lastMessageStatus = status.name,
            timestampMillis = now
        )
        chatDao.insertChat(updatedEnt)
        chatSnapshotCache[resolvedId] = toChat(updatedEnt)
    }

    private suspend fun markChatRead(chatId: String) {
        chatDao.resetUnreadCount(chatId)
    }

    private suspend fun otherUserIdFor(chatId: String): String {
        return withContext(Dispatchers.IO) {
            val fromDb = chatDao.getChat(chatId).firstOrNull()?.otherUserId.orEmpty()
            fromDb.ifBlank { parseOtherUidFromDmId(chatId, currentUserId) }
        }
    }

    // -------------------------------------------------------------------------
    // Checklist
    // -------------------------------------------------------------------------

    private fun localDisappearingSeconds(chatId: String): Long? {
        val raw = localPrefs()?.getString("disappearing_${currentUserId}_$chatId", null) ?: return null
        return when (raw) {
            "24 Jam" -> 24L * 60L * 60L
            "7 Hari" -> 7L * 24L * 60L * 60L
            "90 Hari" -> 90L * 24L * 60L * 60L
            else -> null
        }
    }

    suspend fun sendChecklistMessage(
        chatId: String,
        title: String,
        items: List<ChecklistItem>,
        allowOthersToToggle: Boolean = true,
        topicId: String = "general",
        disappearingSeconds: Long? = null
    ): Message {
        require(chatId.isNotBlank()) { "chatId tidak boleh kosong." }
        val resolvedChatId = resolveCanonicalChatId(chatId)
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
        val receiverId = otherUserIdFor(resolvedChatId)
        val expirySeconds = disappearingSeconds?.takeIf { it > 0L } ?: localDisappearingSeconds(resolvedChatId)

        val sendingMsg = Message(
            id = msgId,
            chatId = resolvedChatId,
            senderId = uid,
            senderName = "Me",
            receiverId = receiverId,
            text = summaryText,
            type = MessageType.CHECKLIST,
            disappearingSeconds = expirySeconds,
            timestamp = timeString,
            timestampMillis = now,
            status = MessageStatus.SENDING,
            isMine = true,
            checklistTitle = trimmedTitle,
            checklistItems = sanitizedItems,
            allowOthersToToggle = allowOthersToToggle,
            topicId = topicId
        )

        sendingInFlight.add(resolvedChatId)
        return try {
            messageDao.insertMessage(toMessageEntity(sendingMsg))
            updateChatOnSend(resolvedChatId, "☑️ $trimmedTitle", now, MessageStatus.SENDING)

            val db = firestore
            if (db != null && auth?.currentUser != null) {
                withContext(Dispatchers.IO) {
                    val env = encryptEnvelopeForRemote(db, resolvedChatId, uid, receiverId, summaryText)
                    persistChecklistMessageRemote(
                        chatId = resolvedChatId,
                        message = sendingMsg,
                        cipherText = env.cipherText,
                        iv = env.iv,
                        timeString = timeString,
                        normalizedTopicId = topicId,
                        senderCipherText = env.senderCipherText,
                        senderIv = env.senderIv,
                        recipientVaultTriple = env.recipientVaultTriple
                    )
                }
            }

            val sentMsg = sendingMsg.copy(status = MessageStatus.SENT)
            messageDao.insertMessage(toMessageEntity(sentMsg))
            updateChatOnSend(resolvedChatId, "☑️ $trimmedTitle", now, MessageStatus.SENT)
            markChatRead(resolvedChatId)
            sentMsg
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            val failedMsg = sendingMsg.copy(status = MessageStatus.FAILED)
            messageDao.insertMessage(toMessageEntity(failedMsg))
            runCatching { chatDao.updateLastMessageStatus(resolvedChatId, MessageStatus.FAILED.name) }
            throw e
        } finally {
            sendingInFlight.remove(resolvedChatId)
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
        topicId: String = "general",
        disappearingSeconds: Long? = null
    ): Message {
        require(chatId.isNotBlank()) { "chatId tidak boleh kosong." }
        val resolvedChatId = resolveCanonicalChatId(chatId)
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
        val receiverId = otherUserIdFor(resolvedChatId)
        val expirySeconds = disappearingSeconds?.takeIf { it > 0L } ?: localDisappearingSeconds(resolvedChatId)

        val sendingMsg = Message(
            id = msgId,
            chatId = resolvedChatId,
            senderId = uid,
            senderName = "Me",
            receiverId = receiverId,
            text = summaryText,
            type = MessageType.VOICE,
            disappearingSeconds = expirySeconds,
            timestamp = timeString,
            timestampMillis = now,
            status = MessageStatus.SENDING,
            isMine = true,
            voiceFilePath = filePath,
            voiceDurationMillis = safeDuration,
            voiceWaveform = safeWaveform,
            topicId = topicId
        )

        sendingInFlight.add(resolvedChatId)
        return try {
            messageDao.insertMessage(toMessageEntity(sendingMsg))
            updateChatOnSend(resolvedChatId, summaryText, now, MessageStatus.SENDING)

            val db = firestore
            if (db != null && auth?.currentUser != null) {
                withContext(Dispatchers.IO) {
                    val appCtx = JayraApp.appContextOrNull()
                    val remoteText = if (appCtx != null) {
                        val audioFile = File(filePath)
                        require(audioFile.exists() && audioFile.length() > 44L) {
                            "Berkas audio Voice Note tidak ditemukan atau rusak."
                        }
                        when (
                            val uploadRes = EncryptedMediaHelper.encryptAndUploadAttachmentWithResult(
                                context = appCtx,
                                uri = Uri.fromFile(audioFile),
                                type = "audio"
                            )
                        ) {
                            is MediaUploadResult.Success -> uploadRes.payloadJson
                            is MediaUploadResult.Error -> error("Upload Voice Note gagal: ${uploadRes.message}")
                        }
                    } else {
                        summaryText
                    }
                    val env = encryptEnvelopeForRemote(db, resolvedChatId, uid, receiverId, remoteText)
                    persistVoiceNoteMessageRemote(
                        chatId = resolvedChatId,
                        message = sendingMsg,
                        cipherText = env.cipherText,
                        iv = env.iv,
                        timeString = timeString,
                        normalizedTopicId = topicId,
                        senderCipherText = env.senderCipherText,
                        senderIv = env.senderIv,
                        recipientVaultTriple = env.recipientVaultTriple
                    )
                }
            }

            val sentMsg = sendingMsg.copy(status = MessageStatus.SENT)
            messageDao.insertMessage(toMessageEntity(sentMsg))
            updateChatOnSend(resolvedChatId, summaryText, now, MessageStatus.SENT)
            markChatRead(resolvedChatId)
            sentMsg
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) {
                // Upload dibatalkan: hapus pesan SENDING lokal agar tidak stuck.
                runCatching { messageDao.deleteMessage(resolvedChatId, msgId) }
                throw e
            }
            val failedMsg = sendingMsg.copy(status = MessageStatus.FAILED)
            messageDao.insertMessage(toMessageEntity(failedMsg))
            runCatching { chatDao.updateLastMessageStatus(resolvedChatId, MessageStatus.FAILED.name) }
            throw e
        } finally {
            sendingInFlight.remove(resolvedChatId)
        }
    }

    // -------------------------------------------------------------------------
    // Payload Firestore
    // -------------------------------------------------------------------------

    private fun buildMessagePayload(
        senderId: String, senderName: String, receiverId: String = "",
        cipherText: String, iv: String,
        timeString: String, topicId: String,
        replyToId: String?, replyToText: String?, replyToSender: String?
    ): Map<String, Any?> {
        val participants = listOf(senderId, receiverId).filter { it.isNotBlank() }.distinct().sorted()
        val data = mutableMapOf<String, Any?>(
            "senderId" to senderId,
            "receiverId" to receiverId,
            "cipherText" to cipherText,
            "iv" to iv,
            "timestamp" to com.google.firebase.firestore.FieldValue.serverTimestamp(),
            "timestampFormatted" to timeString.take(64),
            "topicId" to topicId.take(64),
            "participants" to participants.take(50)
        )
        if (!replyToId.isNullOrBlank()) {
            data["replyToId"] = replyToId
        }
        return data
    }

    private fun resolveRemoteParticipants(chatId: String, uid: String, explicit: List<String>?): List<String> {
        if (!explicit.isNullOrEmpty()) return (explicit + uid).filter { it.isNotBlank() }.distinct().take(50)
        val peer = parseOtherUidFromDmId(chatId, uid)
        return listOf(uid, peer).filter { it.isNotBlank() }.distinct().sorted().take(50)
    }

    private data class RemoteEncryptedEnvelope(
        val cipherText: String,
        val iv: String,
        val senderCipherText: String,
        val senderIv: String,
        val recipientVaultTriple: Triple<String, String, String>?
    )

    private suspend fun encryptEnvelopeForRemote(
        db: com.google.firebase.firestore.FirebaseFirestore,
        resolvedChatId: String,
        uid: String,
        receiverId: String,
        plainText: String
    ): RemoteEncryptedEnvelope {
        val appCtx = JayraApp.appContextOrNull()
        val hasSignalBundle = receiverId.isNotBlank() &&
            receiverId != uid &&
            (JayraSignalManager.hasRemoteBundle(receiverId, db) ||
                JayraSignalManager.hasRemoteBundle(receiverId, db, forceRefresh = true))
        val canUseSignalV2 = appCtx != null && hasSignalBundle
        val isSameDeviceAccount = !hasSignalBundle && appCtx != null &&
            receiverId.isNotBlank() && receiverId != uid &&
            runCatching {
                com.jayra.app.security.AccountSessionManager.loadAccounts(appCtx)
                    .any { it.uid == receiverId }
            }.getOrDefault(false)
        val (cipherText, iv) = when {
            canUseSignalV2 -> {
                val (sigCipher, sigType) = JayraSignalManager.encryptForUser(
                    context = appCtx!!,
                    myUid = uid,
                    targetUid = receiverId,
                    plainText = plainText,
                    firestore = db
                )
                insertSecurityNoticeIfNeeded(resolvedChatId, uid, receiverId)
                sigCipher to "signal:$sigType"
            }
            isSameDeviceAccount || receiverId.isBlank() || receiverId == uid ->
                EncryptionHelper.encrypt(plainText)
            else -> throw IllegalStateException(
                "Kunci E2EE penerima belum tersedia. Minta penerima membuka Jayra versi terbaru, lalu kirim ulang pesan ini."
            )
        }
        val (senderCopyCipher, senderCopyIv) = JayraSignalManager.encryptSenderCopy(uid, plainText)
        val recipientVaultTriple = if (receiverId.isNotBlank() && receiverId != uid) {
            try {
                JayraSignalManager.getRemoteVaultPublicKey(receiverId, db)?.let { remotePub ->
                    JayraSignalManager.encryptRecipientVaultCopy(remotePub, plainText)
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                null
            }
        } else null
        return RemoteEncryptedEnvelope(
            cipherText = cipherText,
            iv = iv,
            senderCipherText = senderCopyCipher,
            senderIv = senderCopyIv,
            recipientVaultTriple = recipientVaultTriple
        )
    }

    suspend fun persistChecklistMessageRemote(
        chatId: String, message: Message, cipherText: String, iv: String,
        timeString: String, normalizedTopicId: String = "general",
        explicitParticipants: List<String>? = null,
        senderCipherText: String? = null,
        senderIv: String? = null,
        recipientVaultTriple: Triple<String, String, String>? = null
    ) {
        val resolvedId = resolveCanonicalChatId(chatId)
        val db = firestore ?: error("Firestore tidak tersedia.")
        val uid = auth?.currentUser?.uid ?: error("Wajib masuk akun terlebih dahulu.")
        val participants = resolveRemoteParticipants(resolvedId, uid, explicitParticipants)
        val payload = buildMap<String, Any?> {
            put("senderId", uid)
            put("receiverId", message.receiverId)
            put("cipherText", cipherText)
            put("iv", iv)
            put("timestamp", com.google.firebase.firestore.FieldValue.serverTimestamp())
            put("timestampFormatted", timeString.take(64))
            put("topicId", normalizedTopicId.take(64))
            put("participants", participants)
            message.disappearingSeconds?.takeIf { it > 0L }?.let { put("disappearingSeconds", it) }
            if (senderCipherText != null && senderIv != null) {
                put("senderCipherText", senderCipherText)
                put("senderIv", senderIv)
            }
            if (recipientVaultTriple != null) {
                put("recipientVaultCipher", recipientVaultTriple.first)
                put("recipientVaultIv", recipientVaultTriple.second)
                put("recipientVaultEphemeralPub", recipientVaultTriple.third)
            }
        }
        withContext(Dispatchers.IO) {
            val chatRef = db.collection("chats").document(resolvedId)
            Tasks.await(chatRef.set(mapOf("participants" to participants, "lastSenderId" to uid, "lastMessage" to "Pesan terenkripsi", "lastMessageTime" to message.timestampMillis, "timestampMillis" to message.timestampMillis, "updatedAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()), SetOptions.merge()))
            Tasks.await(chatRef.collection("messages").document(message.id).set(payload))
        }
    }

    suspend fun persistVoiceNoteMessageRemote(
        chatId: String, message: Message, cipherText: String, iv: String,
        timeString: String, normalizedTopicId: String = "general",
        explicitParticipants: List<String>? = null,
        senderCipherText: String? = null,
        senderIv: String? = null,
        recipientVaultTriple: Triple<String, String, String>? = null
    ) {
        val resolvedId = resolveCanonicalChatId(chatId)
        val db = firestore ?: error("Firestore tidak tersedia.")
        val uid = auth?.currentUser?.uid ?: error("Wajib masuk akun terlebih dahulu.")
        val participants = resolveRemoteParticipants(resolvedId, uid, explicitParticipants)
        val safeDuration = (message.voiceDurationMillis ?: 1_000L).coerceIn(100L, 3_600_000L)
        val safeWaveform = (if (message.voiceWaveform.isEmpty()) listOf(0.5f) else message.voiceWaveform)
            .take(80)
            .map { it.coerceIn(0f, 1f).toDouble() }
        val payload = buildMap<String, Any?> {
            put("senderId", uid)
            put("receiverId", message.receiverId)
            put("cipherText", cipherText)
            put("iv", iv)
            put("timestamp", com.google.firebase.firestore.FieldValue.serverTimestamp())
            put("timestampFormatted", timeString.take(64))
            put("topicId", normalizedTopicId.take(64))
            put("voiceDurationMillis", safeDuration)
            put("voiceWaveform", safeWaveform)
            put("participants", participants)
            message.disappearingSeconds?.takeIf { it > 0L }?.let { put("disappearingSeconds", it) }
            if (senderCipherText != null && senderIv != null) {
                put("senderCipherText", senderCipherText)
                put("senderIv", senderIv)
            }
            if (recipientVaultTriple != null) {
                put("recipientVaultCipher", recipientVaultTriple.first)
                put("recipientVaultIv", recipientVaultTriple.second)
                put("recipientVaultEphemeralPub", recipientVaultTriple.third)
            }
        }
        withContext(Dispatchers.IO) {
            val chatRef = db.collection("chats").document(resolvedId)
            Tasks.await(chatRef.set(mapOf("participants" to participants, "lastSenderId" to uid, "lastMessage" to "Pesan terenkripsi", "lastMessageTime" to message.timestampMillis, "timestampMillis" to message.timestampMillis, "updatedAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()), SetOptions.merge()))
            Tasks.await(chatRef.collection("messages").document(message.id).set(payload))
        }
    }

    // -------------------------------------------------------------------------
    // Sinkronisasi Firestore -> Room (pesan masuk dari remote)
    // -------------------------------------------------------------------------

    private suspend fun resolveDocPlaintext(
        doc: com.google.firebase.firestore.DocumentSnapshot,
        parsed: Message,
        existingLocal: MessageEntity?
    ): String {
        if (existingLocal != null && existingLocal.text.isNotBlank() &&
            !existingLocal.text.startsWith("[Pesan") &&
            existingLocal.edited == parsed.edited &&
            existingLocal.editedAt == parsed.editedAt &&
            (parsed.senderId == currentUserId || (doc.getString("iv") ?: "").startsWith("signal:"))
        ) {
            return existingLocal.text
        }
        if (parsed.senderId == currentUserId) {
            return parsed.text.ifBlank { "[Pesan terkirim]" }
        }
        val ivRaw = doc.getString("iv").orEmpty()
        val cipherRaw = doc.getString("cipherText") ?: doc.getString("text").orEmpty()
        if (ivRaw.startsWith("signal:")) {
            val sigType = ivRaw.removePrefix("signal:").toIntOrNull() ?: 2
            val appCtx = JayraApp.appContextOrNull()
            if (appCtx != null && parsed.senderId.isNotBlank()) {
                val sigPlain = runCatching {
                    JayraSignalManager.decryptFromUser(
                        context = appCtx,
                        myUid = currentUserId,
                        senderUid = parsed.senderId,
                        cipherBase64 = cipherRaw,
                        signalType = sigType,
                        firestore = firestore
                    )
                }.getOrNull()?.takeIf { it.isNotBlank() }
                if (sigPlain != null) return sigPlain

                val rvCipher = doc.getString("recipientVaultCipher").orEmpty()
                val rvIv = doc.getString("recipientVaultIv").orEmpty()
                val rvEph = doc.getString("recipientVaultEphemeralPub").orEmpty()
                if (rvCipher.isNotBlank() && rvIv.isNotBlank() && rvEph.isNotBlank()) {
                    return runCatching {
                        JayraSignalManager.decryptRecipientVaultCopy(currentUserId, rvCipher, rvIv, rvEph, appCtx)
                    }.getOrNull()?.takeIf { it.isNotBlank() } ?: "[Pesan terenkripsi]"
                }
            }
            return "[Pesan terenkripsi]"
        }
        return parsed.text
    }

    private suspend fun processSnapshotMessages(
        chatId: String,
        docs: List<QueryDocumentSnapshot>,
        removedIds: List<String> = emptyList()
    ): List<Message> = chatSyncMutexes.getOrPut(chatId) { Mutex() }.withLock {
        val uid = currentUserId
        val isRoomOpen = activeOpenChatId == chatId
        val clearedAt = clearedAtFor(chatId)
        val newIncomingIds = mutableListOf<String>()
        // Hard-deleted on another device: drop the stale local row too.
        for (removedId in removedIds) {
            if ("$chatId:$removedId" !in _deletedIds) {
                runCatching { messageDao.deleteMessage(chatId, removedId) }
            }
        }
        val msgs = docs.mapNotNull { doc ->
            if ("$chatId:${doc.id}" in _deletedIds) return@mapNotNull null
            val rawData = doc.data
            if (DeleteLogic.shouldHideForUser(
                    (rawData["deletedForEveryone"] as? Boolean) == true,
                    DeleteLogic.parseDeletedFor(rawData["deletedFor"]),
                    uid
                )
            ) {
                // Delete for me / delete for everyone tombstone is persisted in Firestore,
                // so it survives reinstall and syncs to both devices.
                runCatching { messageDao.deleteMessage(chatId, doc.id) }
                return@mapNotNull null
            }
            val rawTs = doc.data["timestamp"] as? com.google.firebase.Timestamp
            val docTs = rawTs?.toDate()?.time ?: 0L
            if (clearedAt > 0L && docTs > 0L && docTs <= clearedAt) return@mapNotNull null
            val parsed = parseMessageDocument(chatId, doc) ?: return@mapNotNull null
            val expiresAt = parsed.disappearingSeconds?.let { parsed.timestampMillis + it * 1000L }
            if (expiresAt != null && expiresAt <= System.currentTimeMillis()) return@mapNotNull null
            val existingLocal = messageDao.getMessageById(chatId, doc.id)
            val isAlreadyRead = parsed.status == MessageStatus.READ
            val isNewForeign = existingLocal == null &&
                parsed.senderId != uid &&
                parsed.senderId != "system" &&
                !isAlreadyRead
            if (isNewForeign) {
                newIncomingIds += doc.id
            }
            val finalText = resolveDocPlaintext(doc, parsed, existingLocal)
            val preservedTime = if (existingLocal != null && parsed.senderId == uid && existingLocal.timestamp > 0L) {
                existingLocal.timestamp
            } else {
                parsed.timestampMillis
            }
            val preservedStatus = existingLocal?.let {
                runCatching { MessageStatus.valueOf(it.status) }.getOrNull()
            } ?: when {
                isNewForeign && isRoomOpen -> MessageStatus.READ
                isNewForeign -> MessageStatus.DELIVERED
                else -> parsed.status
            }
            parsed.copy(
                text = finalText,
                timestampMillis = preservedTime,
                status = preservedStatus,
                voiceFilePath = existingLocal?.voiceFilePath?.takeIf { it.isNotBlank() } ?: parsed.voiceFilePath
            )
        }
        val byId = msgs.associateBy { it.id }
        val resolvedMsgs = msgs.map { m ->
            if (!m.replyToId.isNullOrBlank() && m.replyToText.isNullOrBlank()) {
                val target = byId[m.replyToId] ?: messageDao.getMessageById(chatId, m.replyToId)?.let { toMessage(it) }
                if (target != null) m.copy(replyToText = target.text, replyToSender = target.senderName.ifBlank { "Reply" }) else m
            } else m
        }
        val receiptsDb = firestore
        val alreadyReadIds: Set<String> = if (newIncomingIds.isNotEmpty() && receiptsDb != null) {
            withContext(Dispatchers.IO) {
                runCatching {
                    val snap = Tasks.await(
                        receiptsDb.collection("chats").document(chatId)
                            .collection("receipts").get()
                    )
                    snap.documents
                        .filter { it.getString("readerId") == uid && it.getTimestamp("readAt") != null }
                        .map { it.id }
                        .toSet()
                }.getOrDefault(emptySet())
            }
        } else {
            emptySet()
        }
        if (alreadyReadIds.isNotEmpty()) {
            newIncomingIds.removeAll(alreadyReadIds)
        }
        val sortedMsgs = resolvedMsgs
            .map { m -> if (m.id in alreadyReadIds) m.copy(status = MessageStatus.READ) else m }
            .sortedBy { it.timestampMillis }
        if (sortedMsgs.isNotEmpty()) {
            messageDao.insertMessages(sortedMsgs.map { toMessageEntity(it) })
        }
        for (newId in newIncomingIds) {
            writeReceipt(chatId, newId, delivered = true, read = isRoomOpen)
        }
        val latestOverall = sortedMsgs.lastOrNull()
        if (latestOverall != null) {
            var existingChat = chatDao.getChat(chatId).firstOrNull()
            if (existingChat == null) {
                ensurePrivateChatRoomEntry(chatId)
                existingChat = chatDao.getChat(chatId).firstOrNull()
            }
            val existingPreviewUsable = existingChat != null &&
                existingChat.lastMessage.isNotBlank() &&
                !existingChat.lastMessage.startsWith("[Pesan") &&
                !existingChat.lastMessage.startsWith("🔒")
            val isPlaceholderText = latestOverall.text.startsWith("[Pesan")
            val latestRoom = messageDao.getRecentMessages(chatId, 1).firstOrNull()
            val newestIsThisOrLater = latestRoom == null || latestOverall.id == latestRoom.id ||
                latestOverall.timestampMillis >= (existingChat?.lastMessageTime ?: 0L)
            val unreadDelta = if (isRoomOpen) 0 else newIncomingIds.size
            val isOut = latestOverall.senderId == uid
            val isReadNow = if (isRoomOpen || isOut) true else (existingChat?.isRead ?: false) && newIncomingIds.isEmpty()

            if ((newestIsThisOrLater && !isPlaceholderText) ||
                (newestIsThisOrLater && !existingPreviewUsable) ||
                existingChat == null
            ) {
                chatDao.onNewMessage(
                    chatId = chatId,
                    lastMessage = latestOverall.text,
                    lastMessageTime = latestOverall.timestampMillis,
                    increment = unreadDelta,
                    isOutgoing = isOut,
                    status = latestOverall.status.name,
                    isRead = isReadNow
                )
            } else if (unreadDelta > 0 && existingChat != null) {
                chatDao.onNewMessage(
                    chatId = chatId,
                    lastMessage = existingChat.lastMessage,
                    lastMessageTime = existingChat.lastMessageTime,
                    increment = unreadDelta,
                    isOutgoing = existingChat.lastMessageIsOutgoing,
                    status = existingChat.lastMessageStatus,
                    isRead = false
                )
            }
        }
        if (sortedMsgs.any { it.senderId == uid && it.status == MessageStatus.SENT }) {
            scope.launch(Dispatchers.IO) { runCatching { syncReceipts(chatId) } }
        }
        msgs.map { it.senderId }.distinct()
            .filter { it.isNotBlank() && it != uid && it != "system" }
            .forEach { insertSecurityNoticeIfNeeded(chatId, uid, it) }
        sortedMsgs
    }

    fun observeRealtimeMessages(rawChatId: String): Flow<List<Message>> = callbackFlow {
        val chatId = resolveCanonicalChatId(rawChatId)
        if (firestore == null || chatId.isBlank()) {
            trySend(emptyList())
            awaitClose {}
            return@callbackFlow
        }
        if (auth?.currentUser == null) {
            reportSyncError(IllegalStateException("Belum login: pengguna Firebase belum ter-autentikasi"))
            trySend(emptyList())
            awaitClose {}
            return@callbackFlow
        }
        val listener = firestore.collection("chats")
            .document(chatId)
            .collection("messages")
            .orderBy("timestamp", Query.Direction.ASCENDING)
            .limitToLast(50)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) {
                    reportSyncError(error)
                    return@addSnapshotListener
                }
                knownExistingChats.add(chatId)
                val docs = snapshot.documents.filterIsInstance<QueryDocumentSnapshot>()
                if (docs.isNotEmpty() && oldestMessageCursor[chatId] == null) {
                    oldestMessageCursor[chatId] = docs.first()
                    exhaustedMessageHistory.remove(chatId)
                }
                scope.launch(Dispatchers.IO) {
                    try {
                        val removedIds = runCatching {
                            snapshot.documentChanges
                                .filter { it.type == com.google.firebase.firestore.DocumentChange.Type.REMOVED }
                                .map { it.document.id }
                        }.getOrDefault(emptyList())
                        val sorted = processSnapshotMessages(chatId, docs, removedIds)
                        trySend(sorted)
                    } catch (e: Exception) {
                        Log.e("FirebaseError", e.message ?: e.toString(), e)
                    }
                }
            }
        val receiptsListener = firestore.collection("chats")
            .document(chatId)
            .collection("receipts")
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) {
                    reportSyncError(error)
                    return@addSnapshotListener
                }
                _syncError.value = null
                scope.launch(Dispatchers.IO) {
                    for (doc in snapshot.documents) {
                        applyReceiptStatus(
                            chatId = chatId,
                            messageId = doc.id,
                            deliveredAt = doc.getTimestamp("deliveredAt"),
                            readAt = doc.getTimestamp("readAt")
                        )
                    }
                }
            }
        awaitClose {
            listener.remove()
            receiptsListener.remove()
        }
    }

    suspend fun retryDecryptLockedMessages() = withContext(Dispatchers.IO) {
        val db = firestore ?: return@withContext
        val uid = currentUserId
        if (uid.isBlank() || uid == "user_telegram_me") return@withContext
        val appCtx = JayraApp.appContextOrNull() ?: return@withContext
        if (!JayraSignalManager.hasLocalVaultSecret(uid, appCtx)) return@withContext

        val chats = runCatching { chatDao.getAllChats().firstOrNull().orEmpty() }.getOrDefault(emptyList())
        for (chat in chats) {
            val localMsgs = runCatching { messageDao.getMessagesForChat(chat.chatId).firstOrNull().orEmpty() }.getOrDefault(emptyList())
            val locked = localMsgs.filter { it.text.startsWith("[Pesan") || it.text.isBlank() }
            if (locked.isEmpty()) continue

            for (entity in locked) {
                val snap = runCatching {
                    Tasks.await(
                        db.collection("chats").document(chat.chatId)
                            .collection("messages").document(entity.id).get()
                    )
                }.getOrNull() ?: continue
                if (!snap.exists()) continue

                val senderId = snap.getString("senderId").orEmpty()
                val cipherRaw = snap.getString("cipherText") ?: snap.getString("text").orEmpty()
                val ivRaw = snap.getString("iv").orEmpty()
                val senderCipher = snap.getString("senderCipherText").orEmpty()
                val senderIv = snap.getString("senderIv").orEmpty()

                val unlockedText: String? = when {
                    senderId == uid && senderCipher.isNotBlank() && senderIv.isNotBlank() ->
                        runCatching { JayraSignalManager.decryptSenderCopy(uid, senderCipher, senderIv) }.getOrNull()
                    ivRaw.startsWith("signal:") && senderId.isNotBlank() -> {
                        val sigType = ivRaw.removePrefix("signal:").toIntOrNull() ?: 2
                        runCatching {
                            JayraSignalManager.decryptFromUser(
                                context = appCtx,
                                myUid = uid,
                                senderUid = senderId,
                                cipherBase64 = cipherRaw,
                                signalType = sigType,
                                firestore = db
                            )
                        }.getOrNull()?.takeIf { it.isNotBlank() } ?: run {
                            val rvCipher = snap.getString("recipientVaultCipher").orEmpty()
                            val rvIv = snap.getString("recipientVaultIv").orEmpty()
                            val rvEph = snap.getString("recipientVaultEphemeralPub").orEmpty()
                            if (rvCipher.isNotBlank() && rvIv.isNotBlank() && rvEph.isNotBlank()) {
                                runCatching {
                                    JayraSignalManager.decryptRecipientVaultCopy(uid, rvCipher, rvIv, rvEph, appCtx)
                                }.getOrNull()
                            } else null
                        }
                    }
                    ivRaw.isNotEmpty() && !ivRaw.startsWith("signal:") ->
                        runCatching { EncryptionHelper.decrypt(cipherRaw, ivRaw) }.getOrNull()
                    else -> null
                }

                if (!unlockedText.isNullOrBlank() && !unlockedText.startsWith("[Pesan")) {
                    messageDao.insertMessage(entity.copy(text = unlockedText))
                }
            }
            val latest = messageDao.getRecentMessages(chat.chatId, 1).firstOrNull()
            if (latest != null && latest.text.isNotBlank() && !latest.text.startsWith("[Pesan")) {
                chatDao.onNewMessage(
                    chatId = chat.chatId,
                    lastMessage = latest.text,
                    lastMessageTime = latest.timestamp,
                    increment = 0,
                    isOutgoing = latest.senderId == uid,
                    status = latest.status,
                    isRead = chat.isRead
                )
            }
        }
    }

    // -------------------------------------------------------------------------
    // Parsing dokumen Firestore
    // -------------------------------------------------------------------------

    private fun parseMessageDocument(
        chatId: String,
        doc: com.google.firebase.firestore.DocumentSnapshot
    ): Message? {
        val data = doc.data ?: return null
        val cipherText = data["cipherText"] as? String ?: (data["text"] as? String ?: "")
        val iv = data["iv"] as? String ?: ""
        val senderId = data["senderId"] as? String ?: ""
        val senderCipher = data["senderCipherText"] as? String ?: ""
        val senderIv = data["senderIv"] as? String ?: ""
        val decrypted = when {
            senderId == currentUserId && senderCipher.isNotBlank() && senderIv.isNotBlank() ->
                runCatching { JayraSignalManager.decryptSenderCopy(currentUserId, senderCipher, senderIv) }
                    .getOrElse {
                        if (iv.isNotEmpty() && !iv.startsWith("signal:")) {
                            runCatching { EncryptionHelper.decrypt(cipherText, iv) }
                                .getOrElse { "[Pesan terkirim terenkripsi]" }
                        } else {
                            "[Pesan terkirim terenkripsi]"
                        }
                    }
            iv.startsWith("signal:") -> ""
            iv.isNotEmpty() -> runCatching { EncryptionHelper.decrypt(cipherText, iv) }.getOrElse { "[Pesan tidak dapat didekripsi]" }
            else -> "[Pesan tidak dapat didekripsi — data tidak lengkap]"
        }
        val ts = (data["timestamp"] as? com.google.firebase.Timestamp)?.toDate()?.time ?: System.currentTimeMillis()
        val uid = currentUserId
        val isSystem = (data["isSystem"] as? Boolean) == true || !(data["systemText"] as? String).isNullOrBlank()
        if (isSystem) {
            return Message(
                id = doc.id,
                chatId = chatId,
                senderId = "system",
                senderName = data["senderName"] as? String ?: "",
                receiverId = data["receiverId"] as? String ?: "",
                text = "",
                type = MessageType.TEXT,
                timestamp = data["timestampFormatted"] as? String ?: SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(ts)),
                timestampMillis = ts,
                status = MessageStatus.READ,
                isMine = false,
                systemText = (data["systemText"] as? String).orEmpty(),
                topicId = (data["topicId"] as? String)?.takeIf { it.isNotBlank() } ?: "general"
            )
        }
        return Message(
            id = doc.id,
            chatId = chatId,
            senderId = data["senderId"] as? String ?: "",
            senderName = data["senderName"] as? String ?: "",
            receiverId = data["receiverId"] as? String ?: "",
            text = decrypted,
            type = if (data["voiceDurationMillis"] != null) MessageType.VOICE else MessageType.TEXT,
            timestamp = data["timestampFormatted"] as? String ?: SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(ts)),
            timestampMillis = ts,
            status = MessageStatus.SENT,
            isMine = data["senderId"] as? String == uid,
            replyToId = data["replyToId"] as? String,
            replyToText = data["replyToText"] as? String,
            replyToSender = data["replyToSender"] as? String,
            topicId = (data["topicId"] as? String)?.takeIf { it.isNotBlank() } ?: "general",
            checklistTitle = (data["checklistTitle"] as? String)?.takeIf { it.isNotBlank() },
            checklistItems = parseChecklistItemsFromRaw(data["checklistItems"]),
            reactions = parseReactionsFromRaw(data["reactions"]),
            pinned = (data["pinned"] as? Boolean) ?: false,
            pinnedAt = (data["pinnedAt"] as? Number)?.toLong() ?: 0L,
            pinnedBy = data["pinnedBy"] as? String ?: "",
            pinnedUntil = (data["pinnedUntil"] as? Number)?.toLong() ?: 0L,
            edited = (data["edited"] as? Boolean) ?: false,
            editedAt = (data["editedAt"] as? Number)?.toLong()
                ?: (data["editedAt"] as? com.google.firebase.Timestamp)?.toDate()?.time
                ?: 0L,
            forwardedFrom = (data["forwardedFrom"] as? String)?.takeIf { it.isNotBlank() },
            forwardedAt = (data["forwardedAt"] as? Number)?.toLong() ?: 0L,
            allowOthersToToggle = (data["allowOthersToToggle"] as? Boolean) ?: true,
            voiceDurationMillis = (data["voiceDurationMillis"] as? Number)?.toLong(),
            voiceWaveform = parseVoiceWaveformFromRaw(data["voiceWaveform"]),
            disappearingSeconds = (data["disappearingSeconds"] as? Number)?.toLong()?.takeIf { it > 0L }
        )
    }

    // -------------------------------------------------------------------------
    // Helper statis (tes dan ViewModel)
    // -------------------------------------------------------------------------

    companion object {
        const val MESSAGE_PAGE_SIZE = 50L
        const val MAX_PINNED_MESSAGES = 4

        /**
         * Builds the exact Firestore update payload for pinning/unpinning a message.
         * pinnedAt/pinnedUntil are Kotlin Long epoch millis (matching `is int` in firestore.rules).
         */
        fun buildPinUpdatePayload(
            pinned: Boolean,
            pinnedBy: String,
            now: Long,
            durationHours: Long = 24L
        ): Map<String, Any> {
            val effectiveHours = durationHours.takeIf { it > 0L } ?: 24L
            val pinnedAt = if (pinned) now else 0L
            val pinnedUntil = if (pinned) now + effectiveHours * 3_600_000L else 0L
            val safePinnedBy = if (pinned) pinnedBy.take(128) else ""
            return mapOf(
                "pinned" to pinned,
                "pinnedAt" to pinnedAt,
                "pinnedBy" to safePinnedBy,
                "pinnedUntil" to pinnedUntil
            )
        }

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

        fun parseReactionsFromRaw(raw: Any?): List<Reaction> {
            val map = raw as? Map<*, *> ?: return emptyList()
            val currentUid = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid.orEmpty()
            return map.mapNotNull { (k, v) ->
                val emoji = k as? String ?: return@mapNotNull null
                val ids = (v as? List<*>)?.mapNotNull { it as? String }.orEmpty()
                Reaction(emoji = emoji, count = ids.size, userReacted = currentUid in ids, userIds = ids)
            }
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
        val resolvedChatId = resolveCanonicalChatId(chatId)
        val msgRef = db.collection("chats").document(resolvedChatId).collection("messages").document(messageId)
        val finalItems = if (precomputedItems != null && precomputedItems.isNotEmpty()) {
            precomputedItems
        } else {
            val existingItems = withContext(Dispatchers.IO) {
                val snap = Tasks.await(msgRef.get())
                parseChecklistItemsFromRaw(snap.data?.get("checklistItems"))
            }
            existingItems.map { item ->
                if (item.id == itemId) item.copy(isDone = !item.isDone) else item
            }
        }
        val itemMaps = finalItems.map { item ->
            mapOf("id" to item.id.take(128), "text" to item.text.take(300), "isDone" to item.isDone)
        }
        withContext(Dispatchers.IO) { Tasks.await(msgRef.update("checklistItems", itemMaps)) }
        // Optimistic local mirror so the checkbox flips instantly (listener reconciles).
        val entity = withContext(Dispatchers.IO) { messageDao.getMessageById(resolvedChatId, messageId) }
        if (entity != null) {
            withContext(Dispatchers.IO) {
                runCatching {
                    messageDao.insertMessage(
                        entity.copy(checklistItems = Converters().checklistItemsToDb(finalItems) ?: "")
                    )
                }
            }
        }
        return finalItems
    }

    suspend fun addReaction(chatId: String, messageId: String, emoji: String) {
        val db = firestore ?: error("Firestore tidak tersedia.")
        val resolvedChatId = resolveCanonicalChatId(chatId)
        val msgRef = db.collection("chats").document(resolvedChatId).collection("messages").document(messageId)
        val currentUid = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid.orEmpty()
        if (currentUid.isBlank()) error("Wajib masuk akun terlebih dahulu.")
        val existingEntity = withContext(Dispatchers.IO) { messageDao.getMessageById(resolvedChatId, messageId) }
        val localBefore = existingEntity?.reactions.orEmpty()
        val snap = withContext(Dispatchers.IO) { Tasks.await(msgRef.get()) }
        val raw = snap.get("reactions") as? Map<*, *> ?: emptyMap<Any, Any>()
        val map = linkedMapOf<String, MutableList<String>>()
        raw.forEach { (k, v) ->
            val e = k as? String ?: return@forEach
            val ids = (v as? List<*>)?.mapNotNull { it as? String }?.toMutableList() ?: mutableListOf()
            map[e] = ids
        }
        val ids = map.getOrPut(emoji) { mutableListOf() }
        if (currentUid in ids) ids.remove(currentUid) else ids.add(currentUid)
        if (ids.isEmpty()) map.remove(emoji)
        // Optimistic local update for instant feedback.
        if (existingEntity != null) {
            val local = Converters().reactionsFromDb(localBefore).toMutableList()
            val idx = local.indexOfFirst { it.emoji == emoji }
            if (idx >= 0) {
                val r = local[idx]
                val newIds = if (currentUid in r.userIds) r.userIds - currentUid else r.userIds + currentUid
                if (newIds.isEmpty()) local.removeAt(idx) else local[idx] = r.copy(
                    count = newIds.size, userReacted = currentUid in newIds, userIds = newIds
                )
            } else {
                local.add(Reaction(emoji = emoji, count = 1, userReacted = true, userIds = listOf(currentUid)))
            }
            withContext(Dispatchers.IO) {
                runCatching {
                    messageDao.insertMessage(
                        existingEntity.copy(reactions = Converters().reactionsToDb(local) ?: "")
                    )
                }
            }
        }
        try {
            withContext(Dispatchers.IO) { Tasks.await(msgRef.update("reactions", map)) }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            // Revert optimistic local state when Firestore rejects the write.
            if (existingEntity != null) {
                withContext(Dispatchers.IO) {
                    runCatching { messageDao.insertMessage(existingEntity) }
                }
            }
            Log.e("FirebaseError", e.message ?: e.toString(), e)
            throw e
        }
    }

    /** Edits a sent text message, re-encrypting it for both the sender copy and the receiver. */
    suspend fun editMessage(chatId: String, messageId: String, newText: String) {
        val resolvedChatId = resolveCanonicalChatId(chatId)
        val trimmed = newText.trim()
        if (trimmed.isEmpty()) error("Pesan tidak boleh kosong.")
        val db = firestore ?: error("Firestore tidak tersedia.")
        val uid = currentUserId
        val msgRef = db.collection("chats").document(resolvedChatId).collection("messages").document(messageId)
        val entity = withContext(Dispatchers.IO) { messageDao.getMessageById(resolvedChatId, messageId) }
        val snap = withContext(Dispatchers.IO) { Tasks.await(msgRef.get()) }
        if (!snap.exists()) error("Pesan tidak ditemukan.")
        val owner = snap.getString("senderId").orEmpty().ifBlank { entity?.senderId.orEmpty() }
        if (owner != uid) error("Hanya pengirim yang dapat mengedit pesan.")
        val receiverId = snap.getString("receiverId")?.takeIf { it.isNotBlank() }
            ?: otherUserIdFor(resolvedChatId)
        val editedAt = System.currentTimeMillis()
        val appCtx = JayraApp.appContextOrNull()
        // Refresh the peer's Signal bundle asynchronously before deciding that
        // re-encryption is impossible. A stale cache must never block an edit.
        val hasSignalBundle = receiverId.isNotBlank() && receiverId != uid && withContext(Dispatchers.IO) {
            JayraSignalManager.hasRemoteBundle(receiverId, db) ||
                JayraSignalManager.hasRemoteBundle(receiverId, db, forceRefresh = true)
        }
        val isSameDeviceAccount = !hasSignalBundle && appCtx != null &&
            receiverId.isNotBlank() && receiverId != uid &&
            runCatching {
                com.jayra.app.security.AccountSessionManager.loadAccounts(appCtx)
                    .any { it.uid == receiverId }
            }.getOrDefault(false)
        val canReencryptForPeer = hasSignalBundle || isSameDeviceAccount ||
            receiverId.isBlank() || receiverId == uid || appCtx == null
        val updates = mutableMapOf<String, Any>(
            "edited" to true,
            "editedAt" to editedAt
        )
        if (canReencryptForPeer) {
            val env = encryptEnvelopeForRemote(db, resolvedChatId, uid, receiverId, trimmed)
            updates["cipherText"] = env.cipherText
            updates["iv"] = env.iv
            updates["senderCipherText"] = env.senderCipherText
            updates["senderIv"] = env.senderIv
            env.recipientVaultTriple?.let { triple ->
                updates["recipientVaultCipher"] = triple.first
                updates["recipientVaultIv"] = triple.second
                updates["recipientVaultEphemeralPub"] = triple.third
            }
        } else {
            // Peer keys are still unavailable after refresh: do not fail the
            // edit. Keep the original recipient ciphertext intact and refresh
            // the sender's own copy so the edited bubble decrypts locally.
            val (senderCopyCipher, senderCopyIv) = JayraSignalManager.encryptSenderCopy(uid, trimmed)
            updates["senderCipherText"] = senderCopyCipher
            updates["senderIv"] = senderCopyIv
        }
        withContext(Dispatchers.IO) { Tasks.await(msgRef.update(updates)) }
        // Immediate local mirror so the sender's bubble updates without a sync round-trip.
        if (entity != null) {
            withContext(Dispatchers.IO) {
                runCatching {
                    messageDao.insertMessage(entity.copy(text = trimmed, edited = true, editedAt = editedAt))
                }
            }
        }
    }

    suspend fun pinMessage(
        chatId: String,
        messageId: String,
        pinned: Boolean,
        durationHours: Long = 0L
    ) {
        val resolvedChatId = resolveCanonicalChatId(chatId)
        val db = firestore ?: error("Firestore tidak tersedia.")
        val uid = currentUserId
        val now = System.currentTimeMillis()
        val entity = withContext(Dispatchers.IO) { messageDao.getMessageById(resolvedChatId, messageId) }
        val allEntities = withContext(Dispatchers.IO) { messageDao.getMessagesForChat(resolvedChatId).first() }
        if (pinned) {
            val activeOtherPins = allEntities.count { e ->
                e.id != messageId && e.pinned && (e.pinnedUntil <= 0L || e.pinnedUntil > now)
            }
            if (activeOtherPins >= MAX_PINNED_MESSAGES) {
                throw IllegalStateException("Anda dapat menyematkan maksimal $MAX_PINNED_MESSAGES pesan di chat ini.")
            }
        }
        val payload = buildPinUpdatePayload(
            pinned = pinned,
            pinnedBy = uid,
            now = now,
            durationHours = durationHours
        )
        val pinnedAt = payload["pinnedAt"] as Long
        val pinnedUntil = payload["pinnedUntil"] as Long
        val pinnedBy = payload["pinnedBy"] as String
        val msgRef = db.collection("chats").document(resolvedChatId).collection("messages").document(messageId)
        withContext(Dispatchers.IO) {
            Tasks.await(msgRef.update(payload))
        }
        if (entity != null) {
            withContext(Dispatchers.IO) {
                runCatching {
                    messageDao.insertMessage(
                        entity.copy(pinned = pinned, pinnedAt = pinnedAt, pinnedBy = pinnedBy, pinnedUntil = pinnedUntil)
                    )
                }
            }
        }
        // Mirror active pin ids (max 4) on the chat document so rules can bound it.
        val updatedEntities = allEntities.map { e ->
            if (e.id == messageId) e.copy(pinned = pinned, pinnedAt = pinnedAt, pinnedBy = pinnedBy, pinnedUntil = pinnedUntil) else e
        }
        val activePinIds = updatedEntities
            .filter { it.pinned && (it.pinnedUntil <= 0L || it.pinnedUntil > now) }
            .sortedBy { it.pinnedAt }
            .map { it.id }
            .take(MAX_PINNED_MESSAGES)
        runCatching {
            withContext(Dispatchers.IO) {
                Tasks.await(
                    db.collection("chats").document(resolvedChatId)
                        .set(mapOf("pinnedMessageIds" to activePinIds), SetOptions.merge())
                )
            }
        }.onFailure { Log.w("ChatRepo", "pinnedMessageIds sync gagal: ${it.message}") }

        if (pinned) {
            // System pill in chat for both participants (persisted in Firestore).
            val preview = entity?.text.orEmpty().trim().let { raw ->
                when {
                    raw.isBlank() -> ""
                    raw.startsWith("{") || raw.startsWith("[Voice") || raw.startsWith("[Dokumen]") || raw.startsWith("[Kontak]") -> "media"
                    else -> raw.replace(Regex("\\s+"), " ").take(60)
                }
            }
            val myName = myDisplayNameCache[uid]?.takeIf { it.isNotBlank() }
                ?: auth?.currentUser?.displayName?.takeIf { it.isNotBlank() }
                ?: runCatching {
                    withContext(Dispatchers.IO) {
                        val snap = Tasks.await(db.collection("users").document(uid).get())
                        snap.getString("name")?.takeIf { it.isNotBlank() }
                            ?: snap.getString("username")?.takeIf { it.isNotBlank() }
                    }
                }.getOrNull()?.also { myDisplayNameCache[uid] = it }
                ?: "Seseorang"
            val noticeText = if (preview.isNotBlank()) {
                "$myName menyematkan pesan: $preview"
            } else {
                "$myName menyematkan pesan"
            }
            val noticeId = "pin_" + UUID.randomUUID().toString()
            val receiverId = otherUserIdFor(resolvedChatId)
            val participants = resolveRemoteParticipants(resolvedChatId, uid, null)
            val timeString = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(now))
            val topicId = entity?.topicId?.takeIf { it.isNotBlank() } ?: "general"
            val noticeData = mapOf<String, Any?>(
                "senderId" to uid,
                "senderName" to myName.take(100),
                "receiverId" to receiverId,
                "participants" to participants,
                "timestamp" to com.google.firebase.firestore.FieldValue.serverTimestamp(),
                "timestampFormatted" to timeString,
                "topicId" to topicId.take(64),
                "isSystem" to true,
                "systemType" to "pin",
                "systemText" to noticeText.take(300),
                "systemTargetId" to messageId.take(128)
            )
            runCatching {
                withContext(Dispatchers.IO) {
                    Tasks.await(
                        db.collection("chats").document(resolvedChatId)
                            .collection("messages").document(noticeId).set(noticeData)
                    )
                }
            }.onFailure { Log.e("ChatRepo", "system pin notice gagal: ${it.message}", it) }
            withContext(Dispatchers.IO) {
                runCatching {
                    messageDao.insertMessage(
                        MessageEntity(
                            id = noticeId,
                            chatId = resolvedChatId,
                            senderId = "system",
                            receiverId = receiverId,
                            text = "",
                            timestamp = now,
                            status = MessageStatus.READ.name,
                            topicId = topicId,
                            systemText = noticeText.take(300),
                            pinned = false,
                            pinnedAt = 0L,
                            pinnedBy = "",
                            pinnedUntil = 0L
                        )
                    )
                }
            }
        }
    }

    suspend fun deleteMessage(chatId: String, messageId: String) {
        deleteMessage(chatId, messageId, DeleteScope.FOR_ME)
    }

    /**
     * Deletes a message with a Firestore tombstone so both devices (and a
     * reinstall) stay consistent:
     *  - [DeleteScope.FOR_ME]: sets `deletedFor.<uid> = true` on the message doc.
     *  - [DeleteScope.FOR_EVERYONE] (sender only): sets `deletedForEveryone = true`.
     * Undo via [restoreMessage] flips the same field back and restores local row.
     */
    suspend fun deleteMessage(chatId: String, messageId: String, scope: DeleteScope) {
        val resolvedChatId = resolveCanonicalChatId(chatId)
        val uid = currentUserId
        val entity = withContext(Dispatchers.IO) { messageDao.getMessageById(resolvedChatId, messageId) }
        val isOwner = entity?.senderId == uid
        val effectiveScope = if (scope == DeleteScope.FOR_EVERYONE && isOwner) {
            DeleteScope.FOR_EVERYONE
        } else {
            DeleteScope.FOR_ME
        }
        val db = firestore
        if (db != null && auth?.currentUser != null) {
            val msgRef = db.collection("chats").document(resolvedChatId)
                .collection("messages").document(messageId)
            try {
                withContext(Dispatchers.IO) {
                    if (effectiveScope == DeleteScope.FOR_EVERYONE) {
                        Tasks.await(
                            msgRef.update(
                                mapOf(
                                    "deletedForEveryone" to true,
                                    "deletedAt" to System.currentTimeMillis()
                                )
                            )
                        )
                    } else {
                        Tasks.await(msgRef.update(com.google.firebase.firestore.FieldPath.of("deletedFor", uid), true))
                    }
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                Log.e("FirebaseError", e.message ?: e.toString(), e)
                if (effectiveScope == DeleteScope.FOR_EVERYONE) {
                    val denied = e is com.google.firebase.firestore.FirebaseFirestoreException &&
                        e.code == com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED
                    error(
                        if (denied) "Tidak dapat menghapus pesan untuk semua orang."
                        else "Gagal menghapus pesan untuk semua orang. Coba lagi."
                    )
                }
                // FOR_ME keeps working offline/denied; Firestore sync retries are best-effort.
            }
        }
        val key = "$resolvedChatId:$messageId"
        _deletedIds.add(key)
        if (entity != null) pendingDeletedEntities[key] = entity
        withContext(Dispatchers.IO) {
            runCatching { messageDao.deleteMessage(resolvedChatId, messageId) }
        }
    }

    /** Reverses [deleteMessage]: clears the Firestore tombstone and restores the row. */
    suspend fun restoreMessage(chatId: String, messageId: String, scope: DeleteScope) {
        val resolvedChatId = resolveCanonicalChatId(chatId)
        val uid = currentUserId
        val key = "$resolvedChatId:$messageId"
        val entity = pendingDeletedEntities[key]
        val isOwner = entity?.senderId == uid
        val effectiveScope = if (scope == DeleteScope.FOR_EVERYONE && isOwner) {
            DeleteScope.FOR_EVERYONE
        } else {
            DeleteScope.FOR_ME
        }
        val db = firestore
        if (db != null && auth?.currentUser != null) {
            val msgRef = db.collection("chats").document(resolvedChatId)
                .collection("messages").document(messageId)
            try {
                withContext(Dispatchers.IO) {
                    if (effectiveScope == DeleteScope.FOR_EVERYONE) {
                        Tasks.await(
                            msgRef.update(
                                mapOf(
                                    "deletedForEveryone" to false,
                                    "deletedAt" to 0L
                                )
                            )
                        )
                    } else {
                        Tasks.await(msgRef.update(com.google.firebase.firestore.FieldPath.of("deletedFor", uid), false))
                    }
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                Log.e("FirebaseError", e.message ?: e.toString(), e)
            }
        }
        _deletedIds.remove(key)
        pendingDeletedEntities.remove(key)
        if (entity != null) {
            withContext(Dispatchers.IO) {
                runCatching { messageDao.insertMessage(entity) }
            }
        } else {
            // Fallback: let the Firestore snapshot re-insert the restored doc.
            val snap = db?.let { dbRef ->
                runCatching {
                    withContext(Dispatchers.IO) {
                        Tasks.await(
                            dbRef.collection("chats").document(resolvedChatId)
                                .collection("messages").document(messageId).get()
                        )
                    }
                }.getOrNull()
            }
            if (snap != null && snap.exists()) {
                val parsed = parseMessageDocument(resolvedChatId, snap)
                if (parsed != null) {
                    withContext(Dispatchers.IO) {
                        runCatching { messageDao.insertMessage(toMessageEntity(parsed)) }
                    }
                }
            }
        }
    }

    fun seedDummyChatsIfEmpty() {
        if (com.jayra.app.BuildConfig.DEBUG) {
            // Tidak mem-populate Room agar tidak menimpa data nyata.
        }
    }

    fun clearDummyChats() {}

    private fun deletedChatPrefs(uid: String) =
        JayraApp.appContextOrNull()?.getSharedPreferences(
            "jayra_deleted_chats_${uid.ifBlank { "default" }}",
            android.content.Context.MODE_PRIVATE
        )

    private fun getDeletedChatTimestamp(uid: String, chatId: String): Long? {
        val prefs = deletedChatPrefs(uid) ?: return null
        return if (prefs.contains(chatId)) prefs.getLong(chatId, 0L) else null
    }

    private fun saveDeletedChatTimestamp(uid: String, chatId: String, timestamp: Long) {
        deletedChatPrefs(uid)?.edit()?.putLong(chatId, timestamp)?.apply()
    }

    private fun clearDeletedChatTimestamp(uid: String, chatId: String) {
        deletedChatPrefs(uid)?.edit()?.remove(chatId)?.apply()
    }

    private suspend fun resolveChatIdForMutation(chatId: String): String {
        val canonical = runCatching { resolveCanonicalChatId(chatId) }.getOrDefault(chatId)
        return when {
            chatDao.getChatOnce(chatId) != null -> chatId
            chatDao.getChatOnce(canonical) != null -> canonical
            else -> canonical
        }
    }

    suspend fun toggleFavorite(chatId: String) = withContext(Dispatchers.IO) {
        val targetId = resolveChatIdForMutation(chatId)
        val existing = chatDao.getChatOnce(targetId) ?: return@withContext
        val next = !existing.isFavorite
        chatDao.setChatFavorite(targetId, next)
        chatSnapshotCache[targetId] = toChat(existing.copy(isFavorite = next))
        // `isFavorite` is local-only (not in the Firestore chat update schema),
        // so it stays a per-device preference without risking PERMISSION_DENIED.
    }

    suspend fun archiveChat(chatId: String) = withContext(Dispatchers.IO) {
        val targetId = resolveChatIdForMutation(chatId)
        val existing = chatDao.getChatOnce(targetId) ?: return@withContext
        chatDao.setChatArchived(targetId, true)
        chatSnapshotCache[targetId] = toChat(existing.copy(isArchived = true))
        runCatching {
            firestore?.collection("chats")?.document(targetId)?.update(mapOf("isArchived" to true))
        }.onFailure { Log.w("ChatRepo", "archive sync gagal: ${it.message}") }
    }

    suspend fun unarchiveChat(chatId: String) = withContext(Dispatchers.IO) {
        val targetId = resolveChatIdForMutation(chatId)
        val existing = chatDao.getChatOnce(targetId) ?: return@withContext
        chatDao.setChatArchived(targetId, false)
        chatSnapshotCache[targetId] = toChat(existing.copy(isArchived = false))
        runCatching {
            firestore?.collection("chats")?.document(targetId)?.update(mapOf("isArchived" to false))
        }.onFailure { Log.w("ChatRepo", "unarchive sync gagal: ${it.message}") }
    }

    suspend fun deleteChat(chatId: String) = withContext(Dispatchers.IO) {
        val targetId = resolveChatIdForMutation(chatId)
        val canonical = runCatching { resolveCanonicalChatId(chatId) }.getOrDefault(chatId)
        val existing = chatDao.getChatOnce(targetId)
        val tombstoneTs = maxOf(
            System.currentTimeMillis(),
            existing?.lastMessageTime ?: 0L,
            existing?.timestampMillis ?: 0L
        )
        val uid = currentUserId
        listOf(chatId, targetId, canonical).distinct().forEach { id ->
            saveDeletedChatTimestamp(uid, id, tombstoneTs)
            knownExistingChats.remove(id)
            chatSnapshotCache.remove(id)
        }
        runCatching { messageDao.deleteMessagesForChat(targetId) }
        if (chatId != targetId) runCatching { messageDao.deleteMessagesForChat(chatId) }
        chatDao.deleteChat(targetId)
        if (chatId != targetId) chatDao.deleteChat(chatId)
    }

    suspend fun togglePin(chatId: String) = withContext(Dispatchers.IO) {
        val targetId = resolveChatIdForMutation(chatId)
        val existing = chatDao.getChatOnce(targetId) ?: return@withContext
        val next = !existing.isPinned
        chatDao.setChatPinned(targetId, next)
        chatSnapshotCache[targetId] = toChat(existing.copy(isPinned = next))
        runCatching {
            firestore?.collection("chats")?.document(targetId)?.update(mapOf("isPinned" to next))
        }.onFailure { Log.w("ChatRepo", "pin sync gagal: ${it.message}") }
    }

    suspend fun toggleMute(chatId: String) = withContext(Dispatchers.IO) {
        val targetId = resolveChatIdForMutation(chatId)
        val existing = chatDao.getChatOnce(targetId)
        val currentMuted = (existing?.isMuted == true) || isChatMuted(targetId) || isChatMuted(chatId)
        val next = !currentMuted
        setChatMuted(targetId, next)
        runCatching { chatDao.setChatMuted(targetId, next) }
        if (existing != null) {
            chatSnapshotCache[targetId] = toChat(existing.copy(isMuted = next))
        }
    }

    suspend fun markAsUnread(chatId: String) = withContext(Dispatchers.IO) {
        val targetId = resolveChatIdForMutation(chatId)
        val existing = chatDao.getChatOnce(targetId) ?: return@withContext
        chatDao.markAsUnread(targetId)
        val nextCount = if (existing.unreadCount > 0) existing.unreadCount else 1
        chatSnapshotCache[targetId] = toChat(existing.copy(unreadCount = nextCount, isRead = false))
    }

    /**
     * If Signal auto-trusted a changed peer identity (flag set by
     * JayraSignalManager during encrypt/decrypt), insert a one-time centered
     * system notice into Room and clear the flag. The notice carries no
     * ticks (system pill) and tapping it opens the security-code sheet.
     */
    private suspend fun insertSecurityNoticeIfNeeded(rawChatId: String, myUid: String, peerUid: String) {
        val chatId = resolveCanonicalChatId(rawChatId)
        if (peerUid.isBlank() || peerUid == myUid) return
        val appCtx = JayraApp.appContextOrNull() ?: return
        if (!JayraSignalManager.hasIdentityChanged(appCtx, myUid, peerUid)) return
        val ts = System.currentTimeMillis()
        runCatching {
            messageDao.insertMessage(
                MessageEntity(
                    id = "sys_security_${ts}_$peerUid",
                    chatId = chatId,
                    senderId = "system",
                    receiverId = myUid,
                    text = "",
                    timestamp = ts,
                    status = MessageStatus.READ.name,
                    systemText = "Kode keamanan berubah. Ketuk untuk detail"
                )
            )
        }.onFailure { Log.e("FirebaseError", it.message ?: it.toString(), it) }
        JayraSignalManager.acknowledgeIdentityChange(appCtx, myUid, peerUid)
    }

    /**
     * Marks the chat read locally (unreadCount = 0, incoming messages READ) and
     * notifies senders via read receipts in Firestore so their ticks turn blue
     * in real time. Receipt writes are best-effort and idempotent (merge).
     */
    suspend fun markAsRead(chatId: String) {
        val resolvedChatId = resolveCanonicalChatId(chatId)
        val uid = currentUserId
        val incomingIds = withContext(Dispatchers.IO) {
            try {
                val unreadIds = messageDao.getMessagesForChat(resolvedChatId).first()
                    .filter {
                        it.senderId != uid &&
                            it.senderId != "system" &&
                            it.status != MessageStatus.READ.name
                    }
                    .map { it.id }
                chatDao.resetUnreadCount(resolvedChatId)
                chatDao.markAllMessagesStatus(resolvedChatId, uid, MessageStatus.READ.name)
                unreadIds
            } catch (e: Exception) {
                Log.w("ChatRepo", "markAsRead lokal gagal chat=$resolvedChatId: ${e.message}")
                emptyList()
            }
        }
        for (messageId in incomingIds) {
            writeReceipt(resolvedChatId, messageId, delivered = true, read = true)
        }
        // Sinkronkan unreadCount = 0 ke dokumen chat Firestore agar tidak muncul lagi saat reopen app
        val db = firestore
        if (db != null && uid.isNotBlank()) {
            withContext(Dispatchers.IO) {
                try {
                    Tasks.await(
                        db.collection("chats").document(resolvedChatId)
                            .update("unreadCounts.$uid", 0)
                    )
                } catch (e: Exception) {
                    Log.w("ChatRepo", "markAsRead firestore sync gagal chat=$resolvedChatId: ${e.message}")
                }
            }
        }
    }

    /** Writes (merge) a delivery/read receipt for [messageId] as the active account. */
    internal suspend fun writeReceipt(chatId: String, messageId: String, delivered: Boolean, read: Boolean) {
        val db = firestore ?: return
        val uid = auth?.currentUser?.uid ?: return
        withContext(Dispatchers.IO) {
            val data = mutableMapOf<String, Any?>(
                "messageId" to messageId,
                "readerId" to uid
            )
            if (delivered) {
                data["deliveredAt"] = com.google.firebase.firestore.FieldValue.serverTimestamp()
            }
            if (read) {
                data["readAt"] = com.google.firebase.firestore.FieldValue.serverTimestamp()
            }
            runCatching {
                Tasks.await(
                    db.collection("chats").document(chatId)
                        .collection("receipts").document(messageId)
                        .set(data, SetOptions.merge())
                )
            }.onFailure {
                Log.w("ChatRepo", "Tulis receipt gagal chat=$chatId msg=$messageId: ${it.message}")
            }
        }
    }

    /**
     * Applies a remote receipt to a locally stored outgoing message: upgrades
     * SENT → DELIVERED → READ only (never downgrades, never touches FAILED or
     * other people's messages), and syncs the chat-row preview status when this
     * message is the latest in the room.
     */
    internal suspend fun applyReceiptStatus(
        chatId: String,
        messageId: String,
        deliveredAt: Any?,
        readAt: Any?
    ) = withContext(Dispatchers.IO) {
        val entity = messageDao.getMessageById(chatId, messageId) ?: return@withContext
        if (entity.senderId != currentUserId) return@withContext
        fun rank(status: String): Int = when (status) {
            MessageStatus.SENDING.name -> 0
            MessageStatus.SENT.name -> 1
            MessageStatus.DELIVERED.name -> 2
            MessageStatus.READ.name -> 3
            else -> -1
        }
        val target = when {
            readAt != null -> MessageStatus.READ
            deliveredAt != null -> MessageStatus.DELIVERED
            else -> return@withContext
        }
        if (rank(entity.status) < 0 || rank(target.name) <= rank(entity.status)) {
            return@withContext
        }
        messageDao.updateMessageStatus(messageId, target.name)
        val latest = messageDao.getRecentMessages(chatId, 5)
            .firstOrNull { it.senderId != "system" }
        if (latest?.id == messageId) {
            chatDao.updateLastMessageStatus(chatId, target.name)
        }
    }

    /**
     * One-shot receipt catch-up for a chat (used from the chat list, where no
     * realtime receipts listener is attached): fetches the receipts collection
     * once and upgrades local outgoing statuses SENT -> DELIVERED -> READ so
     * list-row ticks turn blue without having to open the room first.
     */
    suspend fun syncReceipts(chatId: String) {
        val resolvedChatId = resolveCanonicalChatId(chatId)
        val db = firestore ?: return
        withContext(Dispatchers.IO) {
            val snapshot = runCatching {
                Tasks.await(
                    db.collection("chats").document(resolvedChatId)
                        .collection("receipts").get()
                )
            }.onFailure {
                Log.w("ChatRepo", "syncReceipts gagal chat=$resolvedChatId: ${it.message}")
            }.getOrNull() ?: return@withContext
            for (doc in snapshot.documents) {
                applyReceiptStatus(
                    chatId = resolvedChatId,
                    messageId = doc.id,
                    deliveredAt = doc.getTimestamp("deliveredAt"),
                    readAt = doc.getTimestamp("readAt")
                )
            }
        }
    }

    fun privateChatId(uidA: String, uidB: String): String {
        val sorted = listOf(uidA.trim(), uidB.trim()).sorted()
        return "dm_${sorted[0]}_${sorted[1]}"
    }

    suspend fun getOrCreatePrivateChat(otherUser: User, myName: String = "", myAvatar: String = ""): String {
        val myUid = currentUserId
        require(otherUser.id.isNotBlank()) { "ID target tidak boleh kosong." }
        if (otherUser.id == myUid) return ensureSavedMessagesChat()
        val chatId = privateChatId(myUid, otherUser.id)
        val now = System.currentTimeMillis()
        val existing = withContext(Dispatchers.IO) { chatDao.getChat(chatId).firstOrNull() }
        val displayName = otherUser.name.ifBlank { otherUser.username }.ifBlank { otherUser.telegramId.ifBlank { otherUser.id } }
        val participants = listOf(myUid, otherUser.id).distinct()
        if (existing == null) {
            val newChat = Chat(
                id = chatId,
                name = displayName,
                avatarUrl = otherUser.avatarUrl,
                otherUserId = otherUser.id,
                otherUserName = displayName,
                lastMessage = "",
                timestamp = "Baru saja",
                lastMessageTime = now,
                unreadCount = 0,
                isGroup = false,
                participants = participants,
                timestampMillis = now
            )
            withContext(Dispatchers.IO) { chatDao.insertChat(toChatEntity(newChat)) }
        }
        val db = firestore
        if (db != null && auth?.currentUser != null) {
            try {
                val payload = mapOf(
                    "id" to chatId,
                    "isGroup" to false,
                    "participants" to participants,
                    "participantProfiles" to mapOf(
                        myUid to mapOf("name" to myName, "avatarUrl" to myAvatar),
                        otherUser.id to mapOf("name" to displayName, "username" to otherUser.username, "avatarUrl" to otherUser.avatarUrl)
                    ),
                    "lastMessageTime" to now,
                    "timestampMillis" to now,
                    "updatedAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()
                )
                withContext(Dispatchers.IO) {
                    Tasks.await(db.collection("chats").document(chatId).set(payload, SetOptions.merge()))
                }
            } catch (e: Exception) { Log.e("FirebaseError", e.message ?: e.toString(), e) }
        }
        return chatId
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
        val db = firestore
        if (db != null && auth?.currentUser != null) {
            val payload = mapOf(
                "id" to chatId,
                "name" to name.take(120),
                "avatarUrl" to avatarUrl.take(500),
                "lastMessage" to "Grup dibuat",
                "lastSenderId" to currentUserId,
                "lastMessageTime" to now,
                "timestampMillis" to now,
                "isGroup" to true,
                "hasTopics" to hasTopics,
                "participants" to normalizedParticipants.take(50),
                "updatedAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()
            )
            withContext(Dispatchers.IO) {
                runCatching { Tasks.await(db.collection("chats").document(chatId).set(payload, SetOptions.merge())) }
            }
        }
    }

    suspend fun ensureSavedMessagesChat(): String = currentUserId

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
            val forwardedLabel = sourceMessage.senderName
                .takeIf { it.isNotBlank() && it != "Me" && it != "Kamu" }
                ?: "Diteruskan"
            for (targetChatId in targetChatIds.distinct()) {
                // Re-send the original payload (plain text, media JSON, poll, task, etc.).
                sendMessage(
                    chatId = targetChatId,
                    text = sourceMessage.text,
                    topicId = sourceMessage.topicId,
                    forwardedFrom = forwardedLabel,
                    forwardedAt = System.currentTimeMillis()
                )
                if (customComment.isNotBlank()) {
                    sendMessage(chatId = targetChatId, text = customComment, topicId = sourceMessage.topicId)
                }
                count++
            }
            kotlin.Result.success(count)
        } catch (e: Exception) {
            kotlin.Result.failure(e)
        }
    }

    fun setTyping(chatId: String, userId: String, isTyping: Boolean) {
        scope.launch {
            try { } catch (e: Exception) { Log.e("FirebaseError", e.message ?: e.toString(), e) }
        }
    }

    /** Live presence label ("online" / "last seen ...") for [targetUid] from their user doc. */
    fun observePresence(targetUid: String): Flow<String> = callbackFlow {
        val db = firestore
        if (db == null || targetUid.isBlank()) {
            trySend("")
            awaitClose { }
            return@callbackFlow
        }
        var lastPresence: String? = null
        var lastSeenMs: Long? = null
        fun emitNow() {
            trySend(
                com.jayra.app.security.PresenceManager.resolvePresenceLabel(
                    lastPresence, lastSeenMs, System.currentTimeMillis()
                )
            )
        }
        val registration = db.collection("users").document(targetUid)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null || !snapshot.exists()) return@addSnapshotListener
                lastPresence = snapshot.getString("presence")
                lastSeenMs = snapshot.getTimestamp("lastSeen")?.toDate()?.time
                    ?: snapshot.getLong("lastSeen")
                emitNow()
            }
        val tickerJob = launch(Dispatchers.Default) {
            while (true) {
                kotlinx.coroutines.delay(15_000L)
                if (lastSeenMs != null) emitNow()
            }
        }
        awaitClose {
            tickerJob.cancel()
            registration.remove()
        }
    }

    fun observeTyping(chatId: String): Flow<List<String>> = flowOf(emptyList())

    fun getAllMessages(): Flow<List<Message>> = flowOf(emptyList())
}

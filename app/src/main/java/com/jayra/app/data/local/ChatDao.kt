package com.jayra.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatDao {

    @Query("SELECT * FROM chats ORDER BY isPinned DESC, lastMessageTime DESC")
    fun getAllChats(): Flow<List<ChatEntity>>

    @Query("SELECT * FROM chats WHERE chatId = :chatId")
    fun getChat(chatId: String): Flow<ChatEntity?>

    @Query("SELECT * FROM chats WHERE isArchived = 0 ORDER BY isPinned DESC, lastMessageTime DESC")
    fun getNonArchivedChats(): Flow<List<ChatEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChat(chat: ChatEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChats(chats: List<ChatEntity>)

    @Transaction
    suspend fun upsertChat(
        chatId: String,
        otherUserId: String,
        otherUserName: String,
        avatarUrl: String,
        lastMessage: String,
        lastMessageTime: Long,
        unreadCount: Int,
        isPinned: Boolean,
        isMuted: Boolean,
        isRead: Boolean,
        isGroup: Boolean,
        hasTopics: Boolean,
        isChannel: Boolean,
        isArchived: Boolean,
        isFavorite: Boolean,
        hasDraft: Boolean,
        draftText: String,
        isOnline: Boolean,
        lastMessageStatus: String,
        lastMessageIsOutgoing: Boolean,
        participants: List<String>,
        timestampMillis: Long
    ) {
        insertChat(
            ChatEntity(
                chatId = chatId,
                otherUserId = otherUserId,
                otherUserName = otherUserName,
                avatarUrl = avatarUrl,
                lastMessage = lastMessage,
                lastMessageTime = lastMessageTime,
                unreadCount = unreadCount,
                isPinned = isPinned,
                isMuted = isMuted,
                isRead = isRead,
                isGroup = isGroup,
                hasTopics = hasTopics,
                isChannel = isChannel,
                isArchived = isArchived,
                isFavorite = isFavorite,
                hasDraft = hasDraft,
                draftText = draftText,
                isOnline = isOnline,
                lastMessageStatus = lastMessageStatus,
                lastMessageIsOutgoing = lastMessageIsOutgoing,
                participants = Converters().listStringToDb(participants) ?: "",
                timestampMillis = timestampMillis
            )
        )
    }

    @Query("UPDATE chats SET unreadCount = 0, isRead = 1 WHERE chatId = :chatId")
    suspend fun resetUnreadCount(chatId: String)

    @Query("UPDATE chats SET lastMessage = :lastMessage, lastMessageTime = :lastMessageTime, timestampMillis = :lastMessageTime, unreadCount = unreadCount + :increment, isRead = :isRead, lastMessageIsOutgoing = :isOutgoing, lastMessageStatus = :status WHERE chatId = :chatId")
    suspend fun onNewMessage(
        chatId: String,
        lastMessage: String,
        lastMessageTime: Long,
        increment: Int = 0,
        isOutgoing: Boolean = false,
        status: String = "SENT",
        isRead: Boolean = isOutgoing
    )

    @Query("UPDATE chats SET lastMessageStatus = :status WHERE chatId = :chatId")
    suspend fun updateLastMessageStatus(chatId: String, status: String)

    @Query("UPDATE messages SET status = :newStatus WHERE chatId = :chatId AND senderId != :currentUserId AND status IN ('SENDING', 'SENT', 'DELIVERED')")
    suspend fun markAllMessagesStatus(chatId: String, currentUserId: String, newStatus: String)

    @Query("UPDATE chats SET lastMessage = '', lastMessageTime = 0, timestampMillis = 0, unreadCount = 0, isRead = 1 WHERE chatId = :chatId")
    suspend fun clearChatPreview(chatId: String)

    @Query("UPDATE chats SET isMuted = :muted WHERE chatId = :chatId")
    suspend fun setChatMuted(chatId: String, muted: Boolean)

    @Query("UPDATE chats SET isPinned = :pinned WHERE chatId = :chatId")
    suspend fun setChatPinned(chatId: String, pinned: Boolean)

    @Query("UPDATE chats SET isArchived = :archived WHERE chatId = :chatId")
    suspend fun setChatArchived(chatId: String, archived: Boolean)

    @Query("UPDATE chats SET isFavorite = :favorite WHERE chatId = :chatId")
    suspend fun setChatFavorite(chatId: String, favorite: Boolean)

    @Query("UPDATE chats SET otherUserName = :displayName WHERE otherUserId = :otherUserId AND isGroup = 0")
    suspend fun updatePartnerDisplayName(displayName: String, otherUserId: String)

    @Query("UPDATE chats SET otherUserName = :displayName WHERE chatId = :chatId AND isGroup = 0")
    suspend fun updateChatDisplayName(displayName: String, chatId: String)

    @Query("SELECT * FROM chats WHERE chatId = :chatId LIMIT 1")
    suspend fun getChatOnce(chatId: String): ChatEntity?

    @Query("UPDATE chats SET isArchived = :archived WHERE chatId = :chatId")
    suspend fun setArchived(chatId: String, archived: Boolean)

    @Query("UPDATE chats SET isPinned = :pinned WHERE chatId = :chatId")
    suspend fun setPinned(chatId: String, pinned: Boolean)

    @Query("UPDATE chats SET isMuted = :muted WHERE chatId = :chatId")
    suspend fun setMuted(chatId: String, muted: Boolean)

    @Query("UPDATE chats SET isFavorite = :favorite WHERE chatId = :chatId")
    suspend fun setFavorite(chatId: String, favorite: Boolean)

    @Query("UPDATE chats SET unreadCount = CASE WHEN unreadCount > 0 THEN unreadCount ELSE 1 END, isRead = 0 WHERE chatId = :chatId")
    suspend fun markAsUnread(chatId: String)

    @Query("DELETE FROM chats WHERE chatId = :chatId")
    suspend fun deleteChat(chatId: String)
}

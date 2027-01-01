package com.jayra.app.model

import com.jayra.app.data.ChatRepository
import com.jayra.app.data.ContactRepository
import com.jayra.app.data.local.AppDatabase
import com.jayra.app.data.local.ChatDao
import com.jayra.app.data.local.ChatEntity
import com.jayra.app.data.local.MessageDao
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Verifies live display-name propagation across chat list, chat room header,
 * and contact info state (no stale cache left behind).
 */
class DisplayNamePropagationTest {

    @Test
    fun resolveChatNamePrefersLiveProfileOverDenormalizedFields() {
        assertEquals(
            "Nama Baru",
            DisplayNameLogic.resolveChatName(
                cachedProfileName = "Nama Baru",
                participantProfileName = "Nama Lama Denorm",
                participantUsername = "username_lama",
                existingName = "Nama Lama Room"
            )
        )
    }

    @Test
    fun updatingContactDisplayNamePropagatesToChatListHeaderAndContactInfo() = runTest {
        val chatId = "dm_me_peer1"
        val peerUid = "peer1"
        val chatsFlow = MutableStateFlow(
            listOf(
                ChatEntity(
                    chatId = chatId,
                    otherUserId = peerUid,
                    otherUserName = "Nama Lama",
                    avatarUrl = "",
                    lastMessage = "Halo",
                    lastMessageTime = 1_000L,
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
                    isOnline = false,
                    lastMessageStatus = MessageStatus.READ.name,
                    lastMessageIsOutgoing = true,
                    participants = "me,peer1",
                    timestampMillis = 1_000L
                )
            )
        )

        val chatDao = mockk<ChatDao>(relaxed = true)
        every { chatDao.getAllChats() } returns chatsFlow
        every { chatDao.getChat(chatId) } returns chatsFlow.map { list -> list.firstOrNull { it.chatId == chatId } }
        coEvery { chatDao.updatePartnerDisplayName(any(), any()) } coAnswers {
            val newName = firstArg<String>()
            val targetPeer = secondArg<String>()
            chatsFlow.value = chatsFlow.value.map {
                if (it.otherUserId == targetPeer && !it.isGroup) it.copy(otherUserName = newName) else it
            }
        }
        coEvery { chatDao.updateChatDisplayName(any(), any()) } coAnswers {
            val newName = firstArg<String>()
            val targetChat = secondArg<String>()
            chatsFlow.value = chatsFlow.value.map {
                if (it.chatId == targetChat && !it.isGroup) it.copy(otherUserName = newName) else it
            }
        }

        val db = mockk<AppDatabase>(relaxed = true)
        every { db.chatDao() } returns chatDao
        every { db.messageDao() } returns mockk<MessageDao>(relaxed = true)

        val chatRepo = ChatRepository(databaseProvider = { db }, firestore = null, auth = null)
        val contactRepo = ContactRepository(firestore = null, auth = null)

        // Initial state is old name across all 3 sources
        assertEquals("Nama Lama", chatRepo.getChats().first().first().name)
        assertEquals("Nama Lama", chatRepo.observeChat(chatId).first()?.name)

        // Simulate edit display name from Info Kontak
        val newName = "Budi Jayra Baru"
        contactRepo.updateContactProfile(chatId, newName)
        contactRepo.updateContactProfile(peerUid, newName)
        chatRepo.updateLocalContactDisplayName(chatId, peerUid, newName)

        // Assert all 3 locations immediately observe the new name
        val chatListItem = chatRepo.getChats().first().first { it.id == chatId }
        val chatRoomHeader = chatRepo.observeChat(chatId).first()
        val contactInfoState = contactRepo.observeContact(peerUid).first()

        assertEquals(newName, chatListItem.name)
        assertEquals(newName, chatRoomHeader?.name)
        assertEquals(newName, contactInfoState.name)

        // Also assert Room update queries were invoked
        coVerify(timeout = 1000) { chatDao.updatePartnerDisplayName(newName, peerUid) }
        coVerify(timeout = 1000) { chatDao.updateChatDisplayName(newName, chatId) }
    }
}

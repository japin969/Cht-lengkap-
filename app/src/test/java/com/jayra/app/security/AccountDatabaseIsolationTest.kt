package com.jayra.app.security

import com.jayra.app.data.local.AppDatabase
import com.jayra.app.data.local.ChatEntity
import com.jayra.app.data.local.MessageEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Verifies hard per-account Room isolation: each account gets its own database
 * file (`jayra_chat_<uid>.db`), so chats/messages/contacts cached for account A
 * are physically unreachable from account B's database. Switching accounts only
 * changes which file is active — nothing is wiped.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AccountDatabaseIsolationTest {

    private val context get() = RuntimeEnvironment.getApplication()

    private val uidA = "uid_alice_a1"
    private val uidB = "uid_bob_b2"
    private val chatId = "dm_uid_alice_a1_uid_bob_b2"

    @After
    fun tearDown() {
        listOf(uidA, uidB).forEach { uid ->
            AppDatabase.evictForUser(uid)
            context.deleteDatabase("jayra_chat_$uid.db")
            runCatching { java.io.File(context.getDatabasePath("jayra_chat_$uid.db").path + "-wal").delete() }
            runCatching { java.io.File(context.getDatabasePath("jayra_chat_$uid.db").path + "-shm").delete() }
        }
    }

    private fun chat(otherUid: String, otherName: String) = ChatEntity(
        chatId = chatId,
        otherUserId = otherUid,
        otherUserName = otherName,
        lastMessageTime = 1_000L,
        timestampMillis = 1_000L
    )

    private fun message(id: String, sender: String, receiver: String, text: String, ts: Long) =
        MessageEntity(
            id = id,
            chatId = chatId,
            senderId = sender,
            receiverId = receiver,
            text = text,
            timestamp = ts
        )

    @Test
    fun testDataIsolation() = runBlocking {
        val dbA = AppDatabase.getDatabaseForUser(context, uidA)
        val dbB = AppDatabase.getDatabaseForUser(context, uidB)

        dbA.chatDao().insertChat(chat(uidB, "Budi"))
        dbB.chatDao().insertChat(chat(uidA, "Andi"))

        val chatsA = dbA.chatDao().getAllChats().first()
        val chatsB = dbB.chatDao().getAllChats().first()

        assertEquals(listOf("Budi"), chatsA.map { it.otherUserName })
        assertEquals(listOf("Andi"), chatsB.map { it.otherUserName })
    }

    @Test
    fun testChatBetweenTwoAccountsOnSameDevice() = runBlocking {
        val dbA = AppDatabase.getDatabaseForUser(context, uidA)
        val dbB = AppDatabase.getDatabaseForUser(context, uidB)

        // ActiveUser = A: A mengirim "Halo B" (tersimpan di DB lokal A).
        dbA.chatDao().insertChat(chat(uidB, "Bob"))
        val msgFromA = message("m1", uidA, uidB, "Halo B", 1_000L)
        dbA.messageDao().insertMessage(msgFromA)

        // Sebelum sinkronisasi, DB B sama sekali kosong (tidak ada kebocoran).
        assertTrue(dbB.messageDao().getMessagesForChat(chatId).first().isEmpty())
        assertTrue(dbB.chatDao().getAllChats().first().isEmpty())

        // Switch ke B: pesan dari A tersinkronisasi ke DB B dan terlihat di list B.
        dbB.chatDao().insertChat(chat(uidA, "Alice"))
        dbB.messageDao().insertMessage(msgFromA)
        val bSeesFromA = dbB.messageDao().getMessagesForChat(chatId).first()
        assertEquals(listOf("Halo B"), bSeesFromA.map { it.text })
        assertEquals(uidA, bSeesFromA.single().senderId)

        // B membalas "Halo A" di DB B.
        val msgFromB = message("m2", uidB, uidA, "Halo A", 2_000L)
        dbB.messageDao().insertMessage(msgFromB)
        assertEquals(
            listOf("Halo B", "Halo A"),
            dbB.messageDao().getMessagesForChat(chatId).first().map { it.text }
        )

        // Switch kembali ke A: balasan B tersinkronisasi ke DB A.
        dbA.messageDao().insertMessage(msgFromB)
        val aMessages = dbA.messageDao().getMessagesForChat(chatId).first()
        assertEquals(listOf("Halo B", "Halo A"), aMessages.map { it.text })
        assertEquals(listOf(uidA, uidB), aMessages.map { it.senderId })

        // Setiap DB hanya berisi salinan percakapan itu sendiri — tidak ada baris
        // milik akun lain yang tercampur (file terpisah per uid).
        assertEquals(2, dbA.messageDao().getMessagesForChat(chatId).first().size)
        assertEquals(2, dbB.messageDao().getMessagesForChat(chatId).first().size)
        assertEquals(1, dbA.chatDao().getAllChats().first().size)
        assertEquals(1, dbB.chatDao().getAllChats().first().size)
    }

    /**
     * Repository-level chat list: while A is active the list must show the
     * partner name ("Budi"), never A's own display name; same for B ("Andi").
     * Guards the ensureRealtimeChatSync/UI binding bleeding regression where
     * data["name"] (creator-relative) leaked the viewer's own name.
     */
    @Test
    fun testChatListDoesNotBleedData() = runBlocking {
        val dbA = AppDatabase.getDatabaseForUser(context, uidA)
        val dbB = AppDatabase.getDatabaseForUser(context, uidB)
        dbA.chatDao().insertChat(chat(uidB, "Budi").copy(chatId = "dm_a_budi"))
        dbB.chatDao().insertChat(chat(uidA, "Andi").copy(chatId = "dm_b_andi"))

        val repoA = com.jayra.app.data.ChatRepository(
            databaseProvider = { dbA },
            firestore = null,
            auth = null
        )
        val repoB = com.jayra.app.data.ChatRepository(
            databaseProvider = { dbB },
            firestore = null,
            auth = null
        )

        val chatsA = repoA.getChats().first()
        val chatsB = repoB.getChats().first()

        assertEquals(listOf("Budi"), chatsA.map { it.name })
        assertEquals(listOf("Budi"), chatsA.map { it.otherUserName })
        assertEquals(listOf("Andi"), chatsB.map { it.name })
        assertEquals(listOf("Andi"), chatsB.map { it.otherUserName })
    }
}

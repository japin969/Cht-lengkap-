package com.jayra.app.security

import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.jayra.app.data.ChatRepository
import com.jayra.app.data.local.AppDatabase
import com.jayra.app.data.local.ChatEntity
import com.jayra.app.data.local.Converters
import com.jayra.app.data.local.MessageEntity
import com.jayra.app.model.MessageStatus
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.slot
import io.mockk.unmockkObject
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * WhatsApp-like status/unread integration tests at the repository + Room level
 * with a fake Firestore "server" (in-memory maps backing the mocked chains).
 * Covers: SENT -> DELIVERED -> READ tick lifecycle via receipts, unread badge
 * totals and clearing on chat open, and the full two-account UI flow.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ChatReceiptsTest {

    private val context get() = RuntimeEnvironment.getApplication()
    private val uidA = "uid_alice_a1"
    private val uidB = "uid_bob_b2"
    private val chatId = "dm_uid_alice_a1_uid_bob_b2"

    // Fake server state.
    private val serverMessages = mutableMapOf<String, Map<String, Any?>>()
    private val serverReceipts = mutableMapOf<String, MutableMap<String, Any?>>()

    private lateinit var dbA: AppDatabase
    private lateinit var dbB: AppDatabase
    private lateinit var repoA: ChatRepository
    private lateinit var repoB: ChatRepository

    private fun authFor(uid: String, email: String, name: String): FirebaseAuth {
        val user = mockk<FirebaseUser> {
            every { this@mockk.uid } returns uid
            every { this@mockk.email } returns email
            every { displayName } returns name
        }
        return mockk(relaxed = true) { every { currentUser } returns user }
    }

    private fun fakeFirestore(): FirebaseFirestore {
        val userSnap = mockk<DocumentSnapshot> {
            every { getString("name") } returns "Name"
            every { getString("username") } returns "user"
        }
        val userDoc = mockk<DocumentReference> {
            every { get() } returns Tasks.forResult(userSnap)
        }
        val usersColl = mockk<CollectionReference> {
            every { document(any<String>()) } returns userDoc
        }

        var lastMsgId = ""
        val msgDoc = mockk<DocumentReference> {
            every { set(any<Map<String, Any?>>()) } answers {
                serverMessages[lastMsgId] = firstArg()
                Tasks.forResult(null)
            }
        }
        val msgColl = mockk<CollectionReference> {
            every { document(any<String>()) } answers {
                lastMsgId = firstArg()
                msgDoc
            }
        }

        var lastReceiptId = ""
        val receiptDoc = mockk<DocumentReference> {
            every { set(any<Map<String, Any?>>(), any<SetOptions>()) } answers {
                val data: Map<String, Any?> = firstArg()
                val existing = serverReceipts.getOrPut(lastReceiptId) { mutableMapOf() }
                existing.putAll(data.filterValues { it != null })
                Tasks.forResult(null)
            }
        }
        val receiptColl = mockk<CollectionReference> {
            every { document(any<String>()) } answers {
                lastReceiptId = firstArg()
                receiptDoc
            }
            every { get() } answers {
                val docs = serverReceipts.map { (msgId, fields) ->
                    mockk<com.google.firebase.firestore.QueryDocumentSnapshot> {
                        every { id } returns msgId
                        every { getTimestamp(any<String>()) } answers {
                            if (fields.containsKey(firstArg<String>())) {
                                com.google.firebase.Timestamp(java.util.Date(1_000L))
                            } else {
                                null
                            }
                        }
                    }
                }
                mockk<com.google.firebase.firestore.QuerySnapshot> {
                    every { documents } returns docs
                }.let { Tasks.forResult(it) }
            }
        }

        val chatDoc = mockk<DocumentReference> {
            every { set(any<Map<String, Any>>(), any<SetOptions>()) } returns Tasks.forResult(null)
            every { collection("messages") } returns msgColl
            every { collection("receipts") } returns receiptColl
        }
        val chatsQuery = mockk<com.google.firebase.firestore.Query>(relaxed = true) {
            every {
                addSnapshotListener(any<com.google.firebase.firestore.EventListener<com.google.firebase.firestore.QuerySnapshot>>())
            } returns mockk<com.google.firebase.firestore.ListenerRegistration>(relaxed = true)
        }
        val chatsColl = mockk<CollectionReference> {
            every { document(chatId) } returns chatDoc
            every { whereArrayContains(any<String>(), any<Any>()) } returns chatsQuery
        }
        // Batch-send path (canonical chatId refactor): commit must return a
        // completed task, otherwise Tasks.await(batch.commit()) hangs forever
        // on the relaxed mock.
        val writeBatch = mockk<com.google.firebase.firestore.WriteBatch>(relaxed = true) {
            every { set(any<DocumentReference>(), any<Any>(), any<SetOptions>()) } returns this
            every { set(any<DocumentReference>(), any<Any>()) } returns this
            every { commit() } returns Tasks.forResult(null)
        }
        return mockk(relaxed = true) {
            every { collection("users") } returns usersColl
            every { collection("chats") } returns chatsColl
            every { batch() } returns writeBatch
        }
    }

    private fun insertChatRow(db: AppDatabase, otherUid: String, otherName: String, unread: Int = 0) {
        val participants = Converters().listStringToDb(listOf(otherUid)) ?: ""
        // participants column is opaque here; repository reads otherUserId/others from entity fields.
        runBlocking {
            db.chatDao().insertChat(
                ChatEntity(
                    chatId = chatId,
                    otherUserId = otherUid,
                    otherUserName = otherName,
                    lastMessage = "",
                    lastMessageTime = 0L,
                    unreadCount = unread,
                    participants = participants,
                    timestampMillis = 0L
                )
            )
        }
    }

    private fun incomingMessage(id: String, sender: String, receiver: String, text: String, ts: Long) =
        MessageEntity(
            id = id, chatId = chatId, senderId = sender, receiverId = receiver,
            text = text, status = MessageStatus.SENT.name, timestamp = ts
        )

    @Before
    fun setUp() {
        serverMessages.clear()
        serverReceipts.clear()
        dbA = AppDatabase.getDatabaseForUser(context, uidA)
        dbB = AppDatabase.getDatabaseForUser(context, uidB)
        val firestore = fakeFirestore()
        repoA = ChatRepository(
            databaseProvider = { dbA }, firestore = firestore,
            auth = authFor(uidA, "a@jayra.app", "Alice")
        )
        repoB = ChatRepository(
            databaseProvider = { dbB }, firestore = firestore,
            auth = authFor(uidB, "b@jayra.app", "Bob")
        )
        mockkObject(JayraSignalManager)
        every { JayraSignalManager.hasRemoteBundle(any(), any()) } returns true
        coEvery {
            JayraSignalManager.encryptForUser(any(), any(), any(), any(), any())
        } returns ("cipher" to 3)
        every { JayraSignalManager.encryptSenderCopy(any(), any()) } returns ("copy" to "iv")
    }

    @After
    fun tearDown() {
        runCatching { unmockkObject(JayraSignalManager) }
        AppDatabase.evictForUser(uidA)
        AppDatabase.evictForUser(uidB)
        context.deleteDatabase("jayra_chat_$uidA.db")
        context.deleteDatabase("jayra_chat_$uidB.db")
    }

    @Test
    fun testReadReceiptLifecycle() = runBlocking {
        insertChatRow(dbA, uidB, "Bob")

        // 1) A sends "Halo": server ack only -> SENT (single tick), NOT delivered.
        val sent = repoA.sendMessage(chatId = chatId, text = "Halo")
        val afterSend = dbA.messageDao().getMessageById(chatId, sent.id)
        assertEquals(MessageStatus.SENT.name, afterSend?.status)
        assertTrue(serverMessages.containsKey(sent.id))

        // 2) B receives (sync): inserted SENT in B's DB, unread becomes 1.
        insertChatRow(dbB, uidA, "Alice")
        dbB.messageDao().insertMessage(
            incomingMessage(sent.id, uidA, uidB, "Halo", sent.timestampMillis)
        )
        dbB.chatDao().onNewMessage(chatId, "Halo", sent.timestampMillis, increment = 1, isOutgoing = false)
        assertEquals(1, dbB.chatDao().getAllChats().first().single().unreadCount)

        // B's client writes the delivered receipt; A applies it -> DELIVERED.
        repoB.writeReceipt(chatId, sent.id, delivered = true, read = false)
        assertNotNull(serverReceipts[sent.id]?.get("deliveredAt"))
        assertNull(serverReceipts[sent.id]?.get("readAt"))
        repoA.applyReceiptStatus(chatId, sent.id, deliveredAt = Any(), readAt = null)
        assertEquals(
            MessageStatus.DELIVERED.name,
            dbA.messageDao().getMessageById(chatId, sent.id)?.status
        )

        // 3) B opens the chat: local READ + read receipt written to server.
        repoB.markAsRead(chatId)
        assertEquals(0, dbB.chatDao().getAllChats().first().single().unreadCount)
        assertEquals(
            MessageStatus.READ.name,
            dbB.messageDao().getMessageById(chatId, sent.id)?.status
        )
        assertNotNull(serverReceipts[sent.id]?.get("readAt"))

        // 4) A receives the read receipt -> READ (blue double tick). No downgrade after.
        repoA.applyReceiptStatus(chatId, sent.id, deliveredAt = Any(), readAt = Any())
        assertEquals(
            MessageStatus.READ.name,
            dbA.messageDao().getMessageById(chatId, sent.id)?.status
        )
        repoA.applyReceiptStatus(chatId, sent.id, deliveredAt = Any(), readAt = null)
        assertEquals(
            MessageStatus.READ.name,
            dbA.messageDao().getMessageById(chatId, sent.id)?.status
        )
    }

    /**
     * Chat-list tick catch-up: syncReceipts (one-shot receipts fetch used from
     * the list screen, where no realtime receipts listener runs) upgrades the
     * latest outgoing message SENT -> DELIVERED -> READ in Room, which also
     * syncs the chat-row preview status.
     */
    @Test
    fun testSyncReceiptsUpgradesListTickWithoutOpeningChat() = runBlocking {
        insertChatRow(dbA, uidB, "Bob")
        val sent = repoA.sendMessage(chatId = chatId, text = "Halo dari A")
        assertEquals(MessageStatus.SENT.name, dbA.messageDao().getMessageById(chatId, sent.id)?.status)

        // Peer delivered + read on their device (server-side receipts only;
        // A never opens the room, so applyReceiptStatus via listener never runs).
        repoB.writeReceipt(chatId, sent.id, delivered = true, read = false)
        repoA.syncReceipts(chatId)
        assertEquals(
            MessageStatus.DELIVERED.name,
            dbA.messageDao().getMessageById(chatId, sent.id)?.status
        )

        repoB.writeReceipt(chatId, sent.id, delivered = true, read = true)
        repoA.syncReceipts(chatId)
        assertEquals(
            MessageStatus.READ.name,
            dbA.messageDao().getMessageById(chatId, sent.id)?.status
        )
        assertEquals(
            MessageStatus.READ.name,
            dbA.chatDao().getAllChats().first().single().lastMessageStatus
        )
    }

    /**
     * Auto-trust notice: when encryptForUser auto-trusts a changed peer
     * identity (flag set), sendMessage must insert exactly one centered
     * system notice into Room and clear the flag — no manual trust button,
     * no UntrustedIdentityException reaching the UI.
     */
    @Test
    fun testAutoTrustedIdentityInsertsSystemNoticeOnce() = runBlocking {
        insertChatRow(dbA, uidB, "Bob")
        var identityChangedFlag = true
        every { JayraSignalManager.hasIdentityChanged(any(), any(), any()) } answers { identityChangedFlag }
        every { JayraSignalManager.acknowledgeIdentityChange(any(), any(), any()) } answers {
            identityChangedFlag = false
            Unit
        }

        repoA.sendMessage(chatId = chatId, text = "halo")

        val afterFirst = dbA.messageDao().getMessagesForChat(chatId).first()
        val notices = afterFirst.filter { !it.systemText.isNullOrBlank() }
        assertEquals(1, notices.size)
        assertTrue(notices.single().systemText!!.contains("Kode keamanan berubah"))
        assertEquals("system", notices.single().senderId)

        // Flag was acknowledged: a second send must not duplicate the notice.
        repoA.sendMessage(chatId = chatId, text = "kedua")
        val afterSecond = dbA.messageDao().getMessagesForChat(chatId).first()
        assertEquals(1, afterSecond.count { !it.systemText.isNullOrBlank() })
    }

    /**
     * List/room single-source-of-truth: a server snapshot arriving via the
     * realtime listener is decrypted, persisted to Room, reflected in the chat
     * list preview + unread count — and re-emitting the same snapshot does not
     * inflate unread or regress the preview.
     */
    @Test
    fun testChatListSyncsWithRoom() = runBlocking {
        insertChatRow(dbB, uidA, "Alice")

        // Decryption succeeds (async) — UI must end up with plaintext, not placeholder.
        coEvery {
            JayraSignalManager.decryptFromUser(any(), eq(uidB), eq(uidA), eq("ciphertext"), any(), any())
        } returns "halo dari server"

        val docData = mapOf<String, Any?>(
            "senderId" to uidA,
            "receiverId" to uidB,
            "cipherText" to "ciphertext",
            "iv" to "signal:3",
            "senderCipherText" to "copy",
            "senderIv" to "iv",
            "timestamp" to com.google.firebase.Timestamp(java.util.Date(5_000L)),
            "timestampFormatted" to "10:00 AM",
            "participants" to listOf(uidA, uidB)
        )
        val docMock = mockk<com.google.firebase.firestore.QueryDocumentSnapshot> {
            every { id } returns "m1"
            every { data } returns docData
            every { getString(any()) } answers { docData[firstArg<String>()] as? String }
        }
        val snapshot = mockk<com.google.firebase.firestore.QuerySnapshot> {
            every { documents } returns listOf(docMock)
        }

        val messageListenerSlot = slot<com.google.firebase.firestore.EventListener<com.google.firebase.firestore.QuerySnapshot>>()
        val messagesQuery = mockk<com.google.firebase.firestore.Query>(relaxed = true) {
            every { limitToLast(any<Long>()) } returns this
            every { addSnapshotListener(capture(messageListenerSlot)) } returns
                mockk<com.google.firebase.firestore.ListenerRegistration>(relaxed = true)
        }
        val messagesColl = mockk<CollectionReference>(relaxed = true) {
            every { orderBy(any<String>(), any<com.google.firebase.firestore.Query.Direction>()) } returns messagesQuery
        }
        val receiptDocLive = mockk<DocumentReference> {
            every { set(any<Map<String, Any?>>(), any<SetOptions>()) } returns Tasks.forResult(null)
        }
        val receiptsColl = mockk<CollectionReference>(relaxed = true) {
            every { document(any<String>()) } returns receiptDocLive
            every { addSnapshotListener(any<com.google.firebase.firestore.EventListener<com.google.firebase.firestore.QuerySnapshot>>()) } returns
                mockk<com.google.firebase.firestore.ListenerRegistration>(relaxed = true)
        }
        val emptyReceiptsSnapshot = mockk<com.google.firebase.firestore.QuerySnapshot> {
            every { documents } returns emptyList()
        }
        every { receiptsColl.get() } returns Tasks.forResult(emptyReceiptsSnapshot)
        val chatDocLive = mockk<DocumentReference>(relaxed = true) {
            every { collection("messages") } returns messagesColl
            every { collection("receipts") } returns receiptsColl
        }
        val chatsCollLive = mockk<CollectionReference>(relaxed = true) {
            every { document(chatId) } returns chatDocLive
            every { whereArrayContains(any<String>(), any<Any>()) } returns
                mockk<com.google.firebase.firestore.Query>(relaxed = true) {
                    every { addSnapshotListener(any<com.google.firebase.firestore.EventListener<com.google.firebase.firestore.QuerySnapshot>>()) } returns
                        mockk<com.google.firebase.firestore.ListenerRegistration>(relaxed = true)
                }
        }
        val liveFirestore = mockk<FirebaseFirestore>(relaxed = true) {
            every { collection("chats") } returns chatsCollLive
        }
        val liveRepoB = ChatRepository(
            databaseProvider = { dbB }, firestore = liveFirestore,
            auth = authFor(uidB, "b@jayra.app", "Bob")
        )

        val emission = async { liveRepoB.observeRealtimeMessages(chatId).take(1).first() }
        // Wait until the listener is registered, then deliver the snapshot.
        var spins = 0
        while (!messageListenerSlot.isCaptured && spins++ < 50) delay(50)
        assertTrue(messageListenerSlot.isCaptured)
        messageListenerSlot.captured.onEvent(snapshot, null)
        val messages = withTimeout(5_000) { emission.await() }

        // Room (single source of truth) holds decrypted plaintext.
        val stored = dbB.messageDao().getMessageById(chatId, "m1")
        assertEquals("halo dari server", stored?.text)
        assertEquals(listOf("halo dari server"), messages.map { it.text })

        // Chat list row preview + unread synced from the same Room write.
        val row = liveRepoB.getChats().first().single()
        assertEquals("halo dari server", row.lastMessage)
        assertEquals(1, row.unreadCount)

        // Re-emitting the identical snapshot must not re-increment unread.
        messageListenerSlot.captured.onEvent(snapshot, null)
        delay(400)
        val row2 = dbB.chatDao().getAllChats().first().single()
        assertEquals(1, row2.unreadCount)
        assertEquals("halo dari server", row2.lastMessage)
    }

    @Test
    fun testUnreadBadgeFlow() = runBlocking {
        // B has a chat with A carrying 3 incoming messages and unread = 3.
        insertChatRow(dbB, uidA, "Alice", unread = 3)
        dbB.messageDao().insertMessages(
            listOf(
                incomingMessage("u1", uidA, uidB, "satu", 1_000L),
                incomingMessage("u2", uidA, uidB, "dua", 2_000L),
                incomingMessage("u3", uidA, uidB, "tiga", 3_000L)
            )
        )
        dbB.chatDao().onNewMessage(chatId, "tiga", 3_000L, increment = 0, isOutgoing = false)

        val before = repoB.getChats().first()
        val rowBefore = before.single()
        assertEquals(3, rowBefore.unreadCount)
        assertEquals(3, before.sumOf { it.unreadCount }) // bottom-nav total badge
        assertEquals("tiga", rowBefore.lastMessage)
        assertEquals("Alice", rowBefore.name) // partner name, not own ("Bob")

        // B opens the chat.
        repoB.markAsRead(chatId)

        val after = repoB.getChats().first()
        assertEquals(0, after.single().unreadCount)
        assertEquals(0, after.sumOf { it.unreadCount })
        assertEquals("tiga", after.single().lastMessage)
        assertTrue(
            dbB.messageDao().getMessagesForChat(chatId).first()
                .all { it.status == MessageStatus.READ.name }
        )
        // Read receipts reached the (fake) server for all three.
        assertEquals(setOf("u1", "u2", "u3"), serverReceipts.keys)
    }

    @Test
    fun testFullMultiAccountWithUI() = runBlocking {
        // A (active) sends "Pesan A" to B.
        insertChatRow(dbA, uidB, "Bob")
        val sentByA = repoA.sendMessage(chatId = chatId, text = "Pesan A")
        assertEquals(MessageStatus.SENT.name, dbA.messageDao().getMessageById(chatId, sentByA.id)?.status)

        // Switch to B (same device, B's own database): message syncs in, unread = 1,
        // partner name is "Alice" (not B's own "Bob").
        insertChatRow(dbB, uidA, "Alice")
        dbB.messageDao().insertMessage(
            incomingMessage(sentByA.id, uidA, uidB, "Pesan A", sentByA.timestampMillis)
        )
        dbB.chatDao().onNewMessage(chatId, "Pesan A", sentByA.timestampMillis, increment = 1, isOutgoing = false)
        val bList = repoB.getChats().first()
        assertEquals(1, bList.single().unreadCount)
        assertEquals("Alice", bList.single().name)
        assertEquals("Pesan A", bList.single().lastMessage)

        // B opens the chat -> read receipt -> A's tick turns READ (blue).
        repoB.markAsRead(chatId)
        assertEquals(0, repoB.getChats().first().single().unreadCount)
        repoA.applyReceiptStatus(chatId, sentByA.id, deliveredAt = Any(), readAt = Any())
        assertEquals(
            MessageStatus.READ.name,
            dbA.messageDao().getMessageById(chatId, sentByA.id)?.status
        )

        // B replies "Pesan B".
        val sentByB = repoB.sendMessage(chatId = chatId, text = "Pesan B")
        assertEquals(MessageStatus.SENT.name, dbB.messageDao().getMessageById(chatId, sentByB.id)?.status)

        // Switch back to A: reply syncs in, unread = 1, preview shows B's text.
        dbA.messageDao().insertMessage(
            incomingMessage(sentByB.id, uidB, uidA, "Pesan B", sentByB.timestampMillis)
        )
        dbA.chatDao().onNewMessage(chatId, "Pesan B", sentByB.timestampMillis, increment = 1, isOutgoing = false)
        val aList = repoA.getChats().first()
        assertEquals(1, aList.single().unreadCount)
        assertEquals(1, aList.sumOf { it.unreadCount })
        assertEquals("Bob", aList.single().name)
        assertEquals("Pesan B", aList.single().lastMessage)

        // A opens B's chat: badge clears; B's copy of "Pesan B" upgrades to READ.
        repoA.markAsRead(chatId)
        assertEquals(0, repoA.getChats().first().single().unreadCount)
        repoB.applyReceiptStatus(chatId, sentByB.id, deliveredAt = Any(), readAt = Any())
        assertEquals(
            MessageStatus.READ.name,
            dbB.messageDao().getMessageById(chatId, sentByB.id)?.status
        )
        // And "Pesan A" stayed READ on A's side throughout.
        assertEquals(
            MessageStatus.READ.name,
            dbA.messageDao().getMessageById(chatId, sentByA.id)?.status
        )
    }
}

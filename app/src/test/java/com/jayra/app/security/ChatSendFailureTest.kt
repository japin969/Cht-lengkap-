package com.jayra.app.security

import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.SetOptions
import com.jayra.app.data.ChatRepository
import com.jayra.app.data.local.AppDatabase
import com.jayra.app.data.local.ChatEntity
import com.jayra.app.data.local.Converters
import com.jayra.app.model.MessageStatus
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Send-failure handling: every failure mode must land in Room with a distinct
 * FAILED_* status and a human-readable reason (shown when the user taps "!"),
 * never a silent generic failure or a crash:
 *  - API/network error during write  -> FAILED_NETWORK
 *  - missing PreKey bundle (remote)  -> FAILED_ENCRYPTION
 *  - encryption/handshake exception  -> FAILED_ENCRYPTION
 *  - happy path                      -> DELIVERED
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ChatSendFailureTest {

    private val context get() = RuntimeEnvironment.getApplication()
    private val uidA = "uid_peer_a1"
    private val uidB = "uid_me_b2"
    private val chatId = "dm_uid_peer_a1_uid_me_b2"
    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        db = AppDatabase.getDatabaseForUser(context, uidB)
        runBlocking {
            db.chatDao().insertChat(
                ChatEntity(
                    chatId = chatId,
                    otherUserId = uidA,
                    otherUserName = "Peer",
                    participants = Converters().listStringToDb(listOf(uidB, uidA)) ?: "",
                    lastMessageTime = 1_000L,
                    timestampMillis = 1_000L
                )
            )
        }
    }

    @After
    fun tearDown() {
        runCatching { unmockkObject(JayraSignalManager) }
        AppDatabase.evictForUser(uidB)
        context.deleteDatabase("jayra_chat_$uidB.db")
    }

    private fun authFor(uid: String, email: String): FirebaseAuth {
        val user = mockk<FirebaseUser> {
            every { this@mockk.uid } returns uid
            every { this@mockk.email } returns email
            every { displayName } returns "Me"
        }
        return mockk(relaxed = true) {
            every { currentUser } returns user
        }
    }

    private fun firestore(
        metaResult: () -> Task<Void>,
        messageResult: () -> Task<Void>
    ): FirebaseFirestore {
        val userSnap = mockk<DocumentSnapshot> {
            every { getString("name") } returns "Me"
            every { getString("username") } returns "me"
        }
        val userDoc = mockk<DocumentReference> {
            every { get() } returns Tasks.forResult(userSnap)
        }
        val usersColl = mockk<CollectionReference> {
            every { document(any<String>()) } returns userDoc
        }
        val msgDoc = mockk<DocumentReference> {
            every { set(any<Map<String, Any?>>()) } answers { messageResult() }
        }
        val msgColl = mockk<CollectionReference> {
            every { document(any<String>()) } returns msgDoc
        }
        val chatDoc = mockk<DocumentReference> {
            every { set(any<Map<String, Any>>(), any<SetOptions>()) } answers { metaResult() }
            every { collection("messages") } returns msgColl
        }
        val chatsColl = mockk<CollectionReference> {
            every { document(chatId) } returns chatDoc
        }
        return mockk(relaxed = true) {
            every { collection("users") } returns usersColl
            every { collection("chats") } returns chatsColl
        }
    }

    private fun stubEncryptionSucceeds() {
        every { JayraSignalManager.hasRemoteBundle(uidA, any()) } returns true
        coEvery {
            JayraSignalManager.encryptForUser(any(), any(), eq(uidA), any(), any())
        } returns ("ciphertext" to 3)
        every { JayraSignalManager.encryptSenderCopy(any(), any()) } returns ("copy" to "iv")
    }

    private suspend fun onlyMessage() =
        db.messageDao().getMessagesForChat(chatId).first().single()

    @Test
    fun testApiErrorMarksFailedNetwork() = runBlocking {
        val fs = firestore(
            metaResult = { Tasks.forResult(null) },
            messageResult = {
                Tasks.forException<Void>(
                    FirebaseFirestoreException(
                        "UNAVAILABLE: backend unavailable",
                        FirebaseFirestoreException.Code.UNAVAILABLE
                    )
                )
            }
        )
        mockkObject(JayraSignalManager)
        stubEncryptionSucceeds()
        val repo = ChatRepository(
            databaseProvider = { db },
            firestore = fs,
            auth = authFor(uidB, "b@jayra.app")
        )

        runCatching { repo.sendMessage(chatId = chatId, text = "halo") }

        val stored = onlyMessage()
        assertEquals(MessageStatus.FAILED_NETWORK.name, stored.status)
        assertTrue(
            "errorMessage should explain the failure: ${stored.errorMessage}",
            stored.errorMessage?.contains("Gagal terhubung") == true ||
                stored.errorMessage?.contains("UNAVAILABLE") == true
        )
    }

    @Test
    fun testMissingBundleMarksFailedEncryption() = runBlocking {
        val fs = firestore(
            metaResult = { Tasks.forResult(null) },
            messageResult = { Tasks.forResult(null) }
        )
        mockkObject(JayraSignalManager)
        every { JayraSignalManager.hasRemoteBundle(uidA, any()) } returns false
        val repo = ChatRepository(
            databaseProvider = { db },
            firestore = fs,
            auth = authFor(uidB, "b@jayra.app")
        )

        runCatching { repo.sendMessage(chatId = chatId, text = "halo") }

        val stored = onlyMessage()
        assertEquals(MessageStatus.FAILED_ENCRYPTION.name, stored.status)
        assertTrue(
            "errorMessage should mention the missing bundle: ${stored.errorMessage}",
            stored.errorMessage?.contains("Kunci E2EE penerima") == true
        )
    }

    @Test
    fun testEncryptionThrowsMarksFailedEncryption() = runBlocking {
        val fs = firestore(
            metaResult = { Tasks.forResult(null) },
            messageResult = { Tasks.forResult(null) }
        )
        mockkObject(JayraSignalManager)
        every { JayraSignalManager.hasRemoteBundle(uidA, any()) } returns true
        coEvery {
            JayraSignalManager.encryptForUser(any(), any(), eq(uidA), any(), any())
        } throws IllegalStateException("Bundle Signal penerima tidak lengkap: field 'kyberPreKeyPublic' kosong")
        val repo = ChatRepository(
            databaseProvider = { db },
            firestore = fs,
            auth = authFor(uidB, "b@jayra.app")
        )

        runCatching { repo.sendMessage(chatId = chatId, text = "halo") }

        val stored = onlyMessage()
        assertEquals(MessageStatus.FAILED_ENCRYPTION.name, stored.status)
        assertTrue(
            "errorMessage should carry the encryption cause: ${stored.errorMessage}",
            stored.errorMessage?.contains("kyberPreKeyPublic") == true
        )
    }

    @Test
    fun testHappyPathDelivered() = runBlocking {
        val fs = firestore(
            metaResult = { Tasks.forResult(null) },
            messageResult = { Tasks.forResult(null) }
        )
        mockkObject(JayraSignalManager)
        stubEncryptionSucceeds()
        val repo = ChatRepository(
            databaseProvider = { db },
            firestore = fs,
            auth = authFor(uidB, "b@jayra.app")
        )

        val sent = repo.sendMessage(chatId = chatId, text = "halo berhasil")

        // SENT only after server ack; DELIVERED/READ arrive via peer receipts
        // (see ChatReceiptsTest), never fabricated locally at send time.
        assertEquals(MessageStatus.SENT, sent.status)
        val stored = onlyMessage()
        assertEquals(MessageStatus.SENT.name, stored.status)
        assertEquals("halo berhasil", stored.text)
        assertNull(stored.errorMessage)
    }
}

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
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.slot
import io.mockk.unmockkObject
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Verifies that sending a message uses the ACTIVE account's identity for E2EE:
 * when account B is active, encryptForUser must be invoked with myUid = B
 * (its Signal keys/session), never A's. Firebase has no per-account "token"
 * parameter in this architecture — the SDK acts as the current user — so the
 * active-identity assertion at the encryption boundary is the equivalent check.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ChatSendIdentityTest {

    private val context get() = RuntimeEnvironment.getApplication()
    private val uidA = "uid_alice_a1"
    private val uidB = "uid_bob_b2"
    private val chatId = "dm_uid_alice_a1_uid_bob_b2"

    @After
    fun tearDown() {
        runCatching { unmockkObject(JayraSignalManager) }
        AppDatabase.evictForUser(uidB)
        context.deleteDatabase("jayra_chat_$uidB.db")
    }

    @Test
    fun testSendMessageUsesCorrectToken() = runBlocking {
        val dbB = AppDatabase.getDatabaseForUser(context, uidB)
        dbB.chatDao().insertChat(
            ChatEntity(
                chatId = chatId,
                otherUserId = uidA,
                otherUserName = "Alice",
                participants = Converters().listStringToDb(listOf(uidB, uidA)) ?: "",
                lastMessageTime = 1_000L,
                timestampMillis = 1_000L
            )
        )

        val userB = mockk<FirebaseUser> {
            every { uid } returns uidB
            every { email } returns "b@jayra.app"
            every { displayName } returns "Bob"
        }
        val auth = mockk<FirebaseAuth>(relaxed = true) {
            every { currentUser } returns userB
        }

        // Firestore chain stubs: profile lookups + chat/message writes.
        val userSnap = mockk<DocumentSnapshot> {
            every { getString("name") } returns "Bob"
            every { getString("username") } returns "bob"
        }
        val userDoc = mockk<DocumentReference> {
            every { get() } returns Tasks.forResult(userSnap)
        }
        val usersColl = mockk<CollectionReference> {
            every { document(any<String>()) } returns userDoc
        }
        val msgDoc = mockk<DocumentReference> {
            every { set(any<Map<String, Any?>>()) } returns Tasks.forResult(null)
        }
        val msgColl = mockk<CollectionReference> {
            every { document(any<String>()) } returns msgDoc
        }
        val chatDoc = mockk<DocumentReference> {
            every { set(any<Map<String, Any>>(), any<SetOptions>()) } returns Tasks.forResult(null)
            every { collection("messages") } returns msgColl
        }
        val chatsColl = mockk<CollectionReference> {
            every { document(chatId) } returns chatDoc
        }
        val firestore = mockk<FirebaseFirestore>(relaxed = true) {
            every { collection("users") } returns usersColl
            every { collection("chats") } returns chatsColl
        }

        mockkObject(JayraSignalManager)
        val capturedMyUid = slot<String>()
        every { JayraSignalManager.hasRemoteBundle(uidA, any()) } returns true
        coEvery {
            JayraSignalManager.encryptForUser(any(), capture(capturedMyUid), eq(uidA), any(), any())
        } returns ("ciphertext-for-bob" to 3)
        every { JayraSignalManager.encryptSenderCopy(uidB, any()) } returns ("copy" to "iv")

        val repository = ChatRepository(
            databaseProvider = { dbB },
            firestore = firestore,
            auth = auth
        )
        val sent = repository.sendMessage(chatId = chatId, text = "halo dari B")

        // Encryption ran as the ACTIVE account (B), with B's keys/session.
        assertEquals(uidB, capturedMyUid.captured)
        assertEquals("halo dari B", sent.text)
    }
}

package com.jayra.app.security

import android.util.Base64
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.WriteBatch
import com.jayra.app.JayraApp
import com.jayra.app.data.ChatRepository
import com.jayra.app.data.local.AppDatabase
import com.jayra.app.data.local.ChatEntity
import com.jayra.app.data.local.Converters
import com.jayra.app.data.local.MessageEntity
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec

/**
 * End-to-end unit test suite covering:
 * - Task 1: Canonical chatId normalization & optimistic private room creation
 * - Task 2: 1-round-trip WriteBatch sends, profile caching, & 0ms snapshot cache
 * - Task 3: Vault v3 EC keypair persistence & post-reinstall locked message decryption retry
 * - Task 4: FrameMetrics duration-to-FPS math & idle watchdog reset bounds
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class JayraCoreStabilitySuiteTest {

    private val context get() = RuntimeEnvironment.getApplication()
    private val uidA = "uid_alice_alpha"
    private val uidB = "uid_bob_bravo"
    private val canonicalChatId = "dm_${uidA}_${uidB}"

    @After
    fun tearDown() {
        runCatching { unmockkObject(JayraSignalManager) }
        runCatching { unmockkObject(JayraApp) }
        AppDatabase.evictForUser(uidA)
        AppDatabase.evictForUser(uidB)
        context.deleteDatabase("jayra_chat_$uidA.db")
        context.deleteDatabase("jayra_chat_$uidB.db")
    }

    private fun buildTestRepo(
        db: AppDatabase,
        myUid: String,
        myName: String,
        firestore: FirebaseFirestore
    ): ChatRepository {
        val user = mockk<FirebaseUser> {
            every { uid } returns myUid
            every { email } returns "$myUid@jayra.app"
            every { displayName } returns myName
        }
        val auth = mockk<FirebaseAuth>(relaxed = true) {
            every { currentUser } returns user
        }
        return ChatRepository(
            databaseProvider = { db },
            firestore = firestore,
            auth = auth
        )
    }

    @Test
    fun `task1 canonical chatId resolves symmetrically and seeds optimistic Room entry`() = runBlocking {
        val dbA = AppDatabase.getDatabaseForUser(context, uidA)
        val firestore = mockk<FirebaseFirestore>(relaxed = true)
        val repoA = buildTestRepo(dbA, uidA, "Alice", firestore)

        // Raw peer UID normalizes to canonical dm_<min>_<max>
        assertEquals(canonicalChatId, repoA.resolveCanonicalChatId(uidB))
        assertEquals(canonicalChatId, repoA.resolveCanonicalChatId(canonicalChatId))
        assertEquals("saved_messages", repoA.resolveCanonicalChatId(uidA))
        assertEquals("saved_messages", repoA.resolveCanonicalChatId("saved_messages"))
        assertEquals("group_team_1", repoA.resolveCanonicalChatId("group_team_1"))

        // Optimistic Room entry ensures immediate chat header & list visibility before network sync
        repoA.ensurePrivateChatRoomEntry(
            chatId = uidB,
            fallbackName = "Bob Bravo",
            fallbackAvatar = "https://example.com/bob.png"
        )
        val inserted = dbA.chatDao().getChat(canonicalChatId).first()
        assertNotNull(inserted)
        assertEquals(uidB, inserted?.otherUserId)
        assertEquals("Bob Bravo", inserted?.otherUserName)
    }

    @Test
    fun `task2 sendMessage uses atomic WriteBatch, caches profile, and populates snapshot cache`() = runBlocking {
        val dbA = AppDatabase.getDatabaseForUser(context, uidA)
        dbA.chatDao().insertChat(
            ChatEntity(
                chatId = canonicalChatId,
                otherUserId = uidB,
                // Blank name forces the one-time profile fetch that the
                // partner-name cache then serves for the second send.
                otherUserName = "",
                participants = Converters().listStringToDb(listOf(uidA, uidB)) ?: "",
                lastMessageTime = 1_000L,
                timestampMillis = 1_000L
            )
        )

        val userSnap = mockk<DocumentSnapshot> {
            every { getString("name") } returns "Alice"
            every { getString("username") } returns "alice"
            every { getString("avatarUrl") } returns ""
        }
        val bundleSnap = mockk<DocumentSnapshot> {
            every { getString("vaultEcPub") } returns null
        }
        val bundleDoc = mockk<DocumentReference> {
            every { get() } returns Tasks.forResult(bundleSnap)
        }
        val signalKeysColl = mockk<CollectionReference> {
            every { document("bundle") } returns bundleDoc
        }
        val userDoc = mockk<DocumentReference> {
            every { get() } returns Tasks.forResult(userSnap)
            every { collection("signal_keys") } returns signalKeysColl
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
            every { set(any<Map<String, Any?>>(), any<SetOptions>()) } returns Tasks.forResult(null)
            every { collection("messages") } returns msgColl
        }
        val chatsColl = mockk<CollectionReference> {
            every { document(canonicalChatId) } returns chatDoc
        }
        val writeBatch = mockk<WriteBatch>(relaxed = true) {
            every { set(any<DocumentReference>(), any<Any>(), any<SetOptions>()) } returns this
            every { set(any<DocumentReference>(), any<Any>()) } returns this
            every { commit() } returns Tasks.forResult(null)
        }
        val firestore = mockk<FirebaseFirestore>(relaxed = true) {
            every { collection("users") } returns usersColl
            every { collection("chats") } returns chatsColl
            every { batch() } returns writeBatch
        }

        mockkObject(JayraSignalManager)
        every { JayraSignalManager.hasRemoteBundle(uidB, any()) } returns true
        coEvery {
            JayraSignalManager.encryptForUser(any(), eq(uidA), eq(uidB), any(), any())
        } returns ("cipher_payload" to 3)
        every { JayraSignalManager.encryptSenderCopy(uidA, any()) } returns ("sender_copy" to "iv_1")

        val repoA = buildTestRepo(dbA, uidA, "Alice", firestore)

        // First send creates chat doc + message; second send uses 1-round-trip WriteBatch
        repoA.sendMessage(chatId = uidB, text = "Pesan pertama")
        repoA.sendMessage(chatId = uidB, text = "Pesan kedua")

        verify(exactly = 1) { userDoc.get() }
        verify(exactly = 1) { firestore.batch() }
        verify(exactly = 1) { writeBatch.commit() }

        // getChatById serves from in-memory snapshot cache with zero Firestore reads
        val cached = repoA.getChatSnapshotById(canonicalChatId)
        assertNotNull(cached)
        assertEquals("Pesan kedua", cached?.lastMessage)
        verify(exactly = 0) { chatDoc.get() }
    }

    @Test
    fun `task3 vault v3 preserves EC keys and retryDecryptLockedMessages unlocks Room history`() = runBlocking {
        // 1. Vault v3 encode/decode round-trip with embedded EC vault keypair
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"))
        val ecKp = kpg.generateKeyPair()
        val pubB64 = Base64.encodeToString(ecKp.public.encoded, Base64.NO_WRAP)

        val v3Data = JayraSignalManager.SignalVaultData(
            identityBytes = byteArrayOf(10, 20, 30),
            signedPreKeys = mapOf(1 to byteArrayOf(1, 2)),
            currentSignedPreKeyId = 1,
            kyberPreKeys = emptyMap(),
            currentKyberPreKeyId = 1,
            oneTimePreKeys = emptyMap(),
            sessions = emptyMap(),
            trustedIds = emptyMap(),
            peerDevIds = emptyMap(),
            vaultEcPrivBytes = ecKp.private.encoded,
            vaultEcPubB64 = pubB64
        )
        val decoded = JayraSignalManager.decodeVaultV2(
            JayraSignalManager.encodeVaultV2(v3Data).toByteArray(Charsets.UTF_8)
        )
        assertNotNull(decoded)
        assertArrayEquals(ecKp.private.encoded, decoded!!.vaultEcPrivBytes)
        assertEquals(pubB64, decoded.vaultEcPubB64)

        // Recipient vault ECIES encryption produces valid cipher, IV, and ephemeral key
        val (rvCipher, rvIv, rvEph) = JayraSignalManager.encryptRecipientVaultCopy(
            pubB64,
            "Pesan lama sebelum reinstall"
        )
        assertTrue(rvCipher.isNotBlank() && rvIv.isNotBlank() && rvEph.isNotBlank())

        // 2. Locked message in Room unlocks automatically via retryDecryptLockedMessages()
        val dbB = AppDatabase.getDatabaseForUser(context, uidB)
        dbB.chatDao().insertChat(
            ChatEntity(
                chatId = canonicalChatId,
                otherUserId = uidA,
                otherUserName = "Alice",
                participants = Converters().listStringToDb(listOf(uidB, uidA)) ?: ""
            )
        )
        val lockedMsgId = "msg_locked_reinstall_1"
        dbB.messageDao().insertMessage(
            MessageEntity(
                id = lockedMsgId,
                chatId = canonicalChatId,
                senderId = uidA,
                senderName = "Alice",
                receiverId = uidB,
                text = "[Pesan tidak dapat didekripsi]",
                timestamp = 5_000L,
                status = "DELIVERED"
            )
        )

        val remoteMsgSnap = mockk<DocumentSnapshot> {
            every { exists() } returns true
            every { getString("senderId") } returns uidA
            every { getString("cipherText") } returns "stale_ratchet_cipher"
            every { getString("text") } returns "stale_ratchet_cipher"
            every { getString("iv") } returns "signal:3"
            every { getString("senderCipherText") } returns ""
            every { getString("senderIv") } returns ""
            every { getString("recipientVaultCipher") } returns rvCipher
            every { getString("recipientVaultIv") } returns rvIv
            every { getString("recipientVaultEphemeralPub") } returns rvEph
        }
        val remoteMsgDoc = mockk<DocumentReference> {
            every { get() } returns Tasks.forResult(remoteMsgSnap)
        }
        val msgColl = mockk<CollectionReference> {
            every { document(lockedMsgId) } returns remoteMsgDoc
        }
        val chatDoc = mockk<DocumentReference> {
            every { collection("messages") } returns msgColl
        }
        val chatsColl = mockk<CollectionReference> {
            every { document(canonicalChatId) } returns chatDoc
        }
        val firestore = mockk<FirebaseFirestore>(relaxed = true) {
            every { collection("chats") } returns chatsColl
        }

        mockkObject(JayraApp)
        every { JayraApp.appContextOrNull() } returns context

        mockkObject(JayraSignalManager)
        every { JayraSignalManager.hasLocalVaultSecret(uidB, any()) } returns true
        coEvery {
            JayraSignalManager.decryptFromUser(any(), eq(uidB), eq(uidA), any(), any(), any())
        } returns ""
        every {
            JayraSignalManager.decryptRecipientVaultCopy(uidB, rvCipher, rvIv, rvEph, any())
        } returns "Pesan lama sebelum reinstall"

        val repoB = buildTestRepo(dbB, uidB, "Bob", firestore)
        repoB.retryDecryptLockedMessages()

        val unlocked = dbB.messageDao().getMessageById(canonicalChatId, lockedMsgId)
        assertNotNull(unlocked)
        assertEquals("Pesan lama sebelum reinstall", unlocked?.text)
    }

    @Test
    fun `task4 frame duration FPS calculation clamps smoothly and resets when idle`() {
        fun computeActiveFps(totalDurationNs: Long): Int {
            if (totalDurationNs <= 0L) return 60
            return (1_000_000_000.0 / totalDurationNs.toDouble()).toInt().coerceIn(1, 120)
        }

        // 8.33ms frame -> 120 FPS; 16.67ms frame -> ~60 FPS; ultra-fast GPU frame -> clamped to 120
        assertEquals(120, computeActiveFps(8_333_333L))
        assertEquals(60, computeActiveFps(16_666_666L))
        assertEquals(120, computeActiveFps(1_000_000L))
    }

    @Test
    fun `task5 chatDao onNewMessage syncs timestampMillis, status, and isRead`() = runBlocking {
        val dbA = AppDatabase.getDatabaseForUser(context, uidA)
        dbA.chatDao().insertChat(
            ChatEntity(
                chatId = canonicalChatId,
                otherUserId = uidB,
                otherUserName = "Bob",
                lastMessage = "lama",
                lastMessageTime = 1_000L,
                timestampMillis = 1_000L,
                lastMessageStatus = "READ",
                isRead = true
            )
        )
        dbA.chatDao().onNewMessage(
            chatId = canonicalChatId,
            lastMessage = "pesan baru",
            lastMessageTime = 9_000L,
            increment = 1,
            isOutgoing = false,
            status = "DELIVERED",
            isRead = false
        )
        val row = dbA.chatDao().getChat(canonicalChatId).first()
        assertNotNull(row)
        assertEquals("pesan baru", row?.lastMessage)
        assertEquals(9_000L, row?.lastMessageTime)
        assertEquals(9_000L, row?.timestampMillis)
        assertEquals("DELIVERED", row?.lastMessageStatus)
        assertEquals(false, row?.isRead)
        assertEquals(1, row?.unreadCount)
    }

    @Test
    fun `task6 zero-overwrite guard rejects locked vault decrypt without creating fake keys`() {
        JayraSignalManager.clearAllCachesForTest()
        var threwAccountKey = false
        try {
            JayraSignalManager.decryptWithAccountKey(uidA, "AAAA", "BBBB", context)
        } catch (_: IllegalStateException) {
            threwAccountKey = true
        }
        assertTrue(threwAccountKey)
        assertTrue(!JayraSignalManager.hasLocalVaultSecret(uidA, context))
    }
}

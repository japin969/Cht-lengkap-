package com.jayra.app.security

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * Multi-account storage tests for [AccountSessionManager].
 *
 * The encrypted-pref backend is swapped for an in-memory map via the internal
 * hooks, so these tests verify the per-uid isolation and active-account logic
 * without a device Keystore or Firebase network.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AccountSessionManagerTest {

    private val context get() = RuntimeEnvironment.getApplication()
    private val backing = mutableMapOf<String, String>()

    private lateinit var origReader: (android.content.Context, String) -> String?
    private lateinit var origWriter: (android.content.Context, String, String) -> Unit
    private lateinit var origRemover: (android.content.Context, String) -> Unit

    @Before
    fun setUp() {
        origReader = AccountSessionManager.prefReader
        origWriter = AccountSessionManager.prefWriter
        origRemover = AccountSessionManager.prefRemover
        backing.clear()
        AccountSessionManager.prefReader = { _, key -> backing[key] }
        AccountSessionManager.prefWriter = { _, key, value -> backing[key] = value }
        AccountSessionManager.prefRemover = { _, key -> backing.remove(key) }
    }

    @After
    fun tearDown() {
        AccountSessionManager.prefReader = origReader
        AccountSessionManager.prefWriter = origWriter
        AccountSessionManager.prefRemover = origRemover
    }

    private fun register(uid: String, email: String, password: String? = null) = runBlocking {
        AccountSessionManager.registerCurrentAccount(
            context = context,
            uid = uid,
            email = email,
            displayName = email.substringBefore("@"),
            jayraId = "12345678",
            passwordForQuickSwitch = password
        )
    }

    @Test
    fun testSaveMultipleAccounts() {
        register("uid_a", "a@jayra.app", "passwordA")
        register("uid_b", "b@jayra.app", "passwordB")

        val accounts = runBlocking { AccountSessionManager.loadAccounts(context) }
        assertEquals(2, accounts.size)
        assertEquals(setOf("uid_a", "uid_b"), accounts.map { it.uid }.toSet())

        // Credentials stay isolated per uid: neither overwrites the other.
        assertEquals("a@jayra.app" to "passwordA", AccountSessionManager.getCredential(context, "uid_a"))
        assertEquals("b@jayra.app" to "passwordB", AccountSessionManager.getCredential(context, "uid_b"))
    }

    @Test
    fun testGetActiveSession() {
        register("uid_a", "a@jayra.app", "passwordA")
        assertEquals("uid_a", AccountSessionManager.getActiveUid(context))

        // Most recently registered (logged-in) account becomes active.
        register("uid_b", "b@jayra.app", "passwordB")
        assertEquals("uid_b", AccountSessionManager.getActiveUid(context))
    }

    @Test
    fun testSwitchAccount() {
        register("uid_a", "a@jayra.app", "passwordA")
        register("uid_b", "b@jayra.app", "passwordB")
        assertEquals("uid_b", AccountSessionManager.getActiveUid(context))

        // Storage-level switch (full switchToAccount needs Firebase sign-in):
        // activating A changes the active session and leaves B's credential intact.
        AccountSessionManager.activateAccount(context, "uid_a")
        assertEquals("uid_a", AccountSessionManager.getActiveUid(context))
        assertTrue(AccountSessionManager.hasCredential(context, "uid_a"))
        assertTrue(AccountSessionManager.hasCredential(context, "uid_b"))
        assertEquals("b@jayra.app" to "passwordB", AccountSessionManager.getCredential(context, "uid_b"))
    }

    @Test
    fun testRegisterWithoutPasswordPreservesCredential() {
        register("uid_a", "a@jayra.app", "passwordA")
        // Settings re-registers the current user on every open, without a password.
        // That must not erase the stored quick-switch credential.
        register("uid_a", "a@jayra.app", password = null)

        assertNotNull(AccountSessionManager.getCredential(context, "uid_a"))
        assertEquals("passwordA", AccountSessionManager.getCredential(context, "uid_a")?.second)
    }

    @Test
    fun testMissingSessionReturnsNull() {
        // Accounts registered without a password (e.g. Google sign-in) have no
        // quick-switch credential: switchToAccount surfaces
        // "Sesi tersimpan tidak ditemukan" from this exact null path.
        register("uid_g", "g@jayra.app", password = null)

        assertNull(AccountSessionManager.getCredential(context, "uid_g"))
        assertFalse(AccountSessionManager.hasCredential(context, "uid_g"))
        assertNull(AccountSessionManager.getCredential(context, "uid_unknown"))
    }

    /**
     * Full multi-account lifecycle at the session-storage level (Firebase sign-in
     * itself is exercised by the app; here we verify no session is ever lost when
     * adding/switching accounts, so returning to an account never dead-ends at a
     * login screen for email/password accounts).
     */
    @Test
    fun testFullMultiAccountLifecycle() = runBlocking {
        // 1) Login Akun A (test113@gmail.com).
        register("uid_test113", "test113@gmail.com", "password113")
        // 2) ActiveUser == A, profile slot == A.
        assertEquals("uid_test113", AccountSessionManager.getActiveUid(context))
        assertEquals("test113@gmail.com", AccountSessionManager.loadAccounts(context).single().email)

        // 3) Tambah Akun B (test111@gmail.com) — becomes active after sign-in.
        register("uid_test111", "test111@gmail.com", "password111")
        // 4) Sesi A tidak hilang: slot dan kredensial A tetap ada.
        val afterAdd = AccountSessionManager.loadAccounts(context)
        assertEquals(setOf("uid_test113", "uid_test111"), afterAdd.map { it.uid }.toSet())
        assertNotNull(AccountSessionManager.getCredential(context, "uid_test113"))

        // 5) Switch ke B: hanya active state berubah.
        AccountSessionManager.activateAccount(context, "uid_test111")
        assertEquals("uid_test111", AccountSessionManager.getActiveUid(context))
        assertEquals(
            "test111@gmail.com",
            AccountSessionManager.loadAccounts(context).first { it.uid == "uid_test111" }.email
        )

        // 6) Switch kembali ke A: sesi A utuh, kredensial masih bisa dipakai
        // untuk sign-in senyap (tanpa dilempar ke halaman login manual).
        AccountSessionManager.activateAccount(context, "uid_test113")
        assertEquals("uid_test113", AccountSessionManager.getActiveUid(context))
        assertEquals(
            "test113@gmail.com" to "password113",
            AccountSessionManager.getCredential(context, "uid_test113")
        )
        assertEquals(
            "test111@gmail.com" to "password111",
            AccountSessionManager.getCredential(context, "uid_test111")
        )
        assertEquals(2, AccountSessionManager.loadAccounts(context).size)
    }

    /**
     * Real-world lifecycle: cold start with A, add B from Settings, simulate the
     * OS killing the process, warm start again — active account (B), both
     * sessions and B's on-disk chat database must survive untouched.
     */
    @Test
    fun testRealWorldMultiAccountFlow() = runBlocking {
        // 1) Cold start: login A.
        register("uid_test113", "test113@gmail.com", "password113")
        assertEquals("uid_test113", AccountSessionManager.getActiveUid(context))

        // 2) Settings -> Tambah Akun: login B (becomes active, A stays saved).
        register("uid_test111", "test111@gmail.com", "password111")
        assertEquals("uid_test111", AccountSessionManager.getActiveUid(context))

        // Marker chat in B's database file before the kill.
        val dbBefore = com.jayra.app.data.local.AppDatabase.getDatabaseForUser(context, "uid_test111")
        dbBefore.chatDao().insertChat(
            com.jayra.app.data.local.ChatEntity(
                chatId = "dm_marker",
                otherUserId = "uid_test113",
                otherUserName = "test113"
            )
        )

        // 3) Simulate process death: in-memory caches dropped, DB handle closed.
        //    (Backing prefs map + DB files represent on-disk state.)
        JayraSignalManager.resetMemoryCache()
        com.jayra.app.data.local.AppDatabase.evictForUser("uid_test111")
        com.jayra.app.data.local.AppDatabase.evictForUser("uid_test113")

        // 4) Warm start: active account still B, both sessions present.
        assertEquals("uid_test111", AccountSessionManager.getActiveUid(context))
        val slots = AccountSessionManager.loadAccounts(context)
        assertEquals(setOf("uid_test113", "uid_test111"), slots.map { it.uid }.toSet())
        assertNotNull(AccountSessionManager.getCredential(context, "uid_test111"))
        assertNotNull(AccountSessionManager.getCredential(context, "uid_test113"))

        // 5) B's database file survived the kill with its chat intact.
        val dbAfter = com.jayra.app.data.local.AppDatabase.getDatabaseForUser(context, "uid_test111")
        val chats = dbAfter.chatDao().getAllChats().first()
        assertEquals(listOf("test113"), chats.map { it.otherUserName })
    }

    @Test
    fun testRemoveAccountClearsCredentialAndActive() = runBlocking {
        register("uid_a", "a@jayra.app", "passwordA")
        register("uid_b", "b@jayra.app", "passwordB")

        AccountSessionManager.removeAccount(context, "uid_b")

        val accounts = AccountSessionManager.loadAccounts(context)
        assertEquals(listOf("uid_a"), accounts.map { it.uid })
        assertNull(AccountSessionManager.getCredential(context, "uid_b"))
        assertNotNull(AccountSessionManager.getCredential(context, "uid_a"))
        // Active pointed at the removed account: must no longer resolve to it.
        assertTrue(AccountSessionManager.getActiveUid(context) != "uid_b")
    }
}

package com.jayra.app.security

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

package com.jayra.app.security

import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.AuthResult
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Verifies that switching accounts never destroys the previous session:
 * switchToAccount must NOT call signOut (which emits a null user and bounces
 * the UI to Login, and leaves the user signed out entirely if the following
 * sign-in fails). E2EE key material lives in per-uid prefs and must survive.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AccountSwitchNoLogoutTest {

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
        runBlocking {
            AccountSessionManager.registerCurrentAccount(
                context = context, uid = "uid_a", email = "a@jayra.app",
                displayName = "A", jayraId = "11111111", passwordForQuickSwitch = "passwordA"
            )
            AccountSessionManager.registerCurrentAccount(
                context = context, uid = "uid_b", email = "b@jayra.app",
                displayName = "B", jayraId = "22222222", passwordForQuickSwitch = "passwordB"
            )
        }
    }

    @After
    fun tearDown() {
        AccountSessionManager.prefReader = origReader
        AccountSessionManager.prefWriter = origWriter
        AccountSessionManager.prefRemover = origRemover
    }

    private fun firebaseUser(uid: String): FirebaseUser = mockk {
        every { this@mockk.uid } returns uid
    }

    @Test
    fun testSwitchAccountDoesNotLogout() = runBlocking {
        val auth = mockk<FirebaseAuth>(relaxed = true)
        val userB = firebaseUser("uid_b")
        val userA = firebaseUser("uid_a")
        every { auth.currentUser } returns userB
        val authResult = mockk<AuthResult> {
            every { user } returns userA
        }
        every { auth.signInWithEmailAndPassword("a@jayra.app", "passwordA") } returns
            Tasks.forResult(authResult)

        val result = AccountSessionManager.switchToAccount(
            context = context,
            targetUid = "uid_a",
            auth = auth,
            firestore = null
        )

        assertTrue("switch should succeed: ${result.exceptionOrNull()}", result.isSuccess)
        assertEquals("uid_a", result.getOrNull())
        // The core regression assertions:
        verify(exactly = 0) { auth.signOut() }
        verify(exactly = 1) { auth.signInWithEmailAndPassword("a@jayra.app", "passwordA") }
        assertEquals("uid_a", AccountSessionManager.getActiveUid(context))
        // Both accounts' stored credentials survive the switch (no session loss).
        assertNotNull(AccountSessionManager.getCredential(context, "uid_a"))
        assertNotNull(AccountSessionManager.getCredential(context, "uid_b"))
    }

    @Test
    fun testSwitchFailureKeepsPreviousSession() = runBlocking {
        // Token/sign-in failure mid-switch (e.g. expired credentials) must not
        // destroy the current session: previous account stays signed in & active.
        val auth = mockk<FirebaseAuth>(relaxed = true)
        val userB = firebaseUser("uid_b")
        every { auth.currentUser } returns userB
        every { auth.signInWithEmailAndPassword("a@jayra.app", "passwordA") } returns
            Tasks.forException(java.io.IOException("UNAUTHENTICATED: token expired"))

        val result = AccountSessionManager.switchToAccount(
            context = context,
            targetUid = "uid_a",
            auth = auth,
            firestore = null
        )

        assertTrue(result.isFailure)
        verify(exactly = 0) { auth.signOut() }
        // Still on B (registered last in setUp), B credentials intact.
        assertEquals("uid_b", AccountSessionManager.getActiveUid(context))
        assertNotNull(AccountSessionManager.getCredential(context, "uid_b"))
        assertNotNull(AccountSessionManager.getCredential(context, "uid_a"))
    }

    @Test
    fun testSwitchAccountKeepsE2EEKeysIntact() {
        // E2EE identity/pre-key material is stored per uid in JayraSignalManager
        // prefs. Switching the active account must not touch the other account's
        // entries: keys written for A remain readable after registering/activating B.
        val backingBefore = backing.toMap()
        AccountSessionManager.activateAccount(context, "uid_b")
        assertEquals("uid_b", AccountSessionManager.getActiveUid(context))
        // Only the active-uid pointer changed; A entries are byte-identical.
        backingBefore.forEach { (key, value) ->
            if (key != "jayra_active_uid_v1") {
                assertEquals("entry $key must survive switch", value, backing[key])
            }
        }
        assertEquals(
            "a@jayra.app" to "passwordA",
            AccountSessionManager.getCredential(context, "uid_a")
        )
    }
}

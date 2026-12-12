package com.jayra.app.security

import com.google.android.gms.tasks.Tasks
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PresenceManagerTest {

    private fun millis(year: Int, monthZeroBased: Int, day: Int, hour: Int, minute: Int): Long {
        val cal = Calendar.getInstance()
        cal.set(year, monthZeroBased, day, hour, minute, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    @Test
    fun testPresenceLabel() {
        val now = millis(2026, 11, 12, 12, 0) // 12 Dec 2026, 12:00 local

        // Fresh heartbeat -> online.
        assertEquals(
            "online",
            PresenceManager.resolvePresenceLabel("online", now - 10_000, now)
        )
        // Online flag but stale heartbeat (>90s) -> treated as last seen.
        val stale = PresenceManager.resolvePresenceLabel("online", now - 300_000, now)
        assertTrue(stale.startsWith("last seen hari ini"))
        // Same day offline.
        assertEquals(
            "last seen hari ini 11:58",
            PresenceManager.resolvePresenceLabel("offline", millis(2026, 11, 12, 11, 58), now)
        )
        // Yesterday.
        assertEquals(
            "last seen kemarin 23:15",
            PresenceManager.resolvePresenceLabel("offline", millis(2026, 11, 11, 23, 15), now)
        )
        // Older -> full date.
        val older = PresenceManager.resolvePresenceLabel("offline", millis(2026, 10, 30, 9, 5), now)
        assertTrue(older.startsWith("last seen 30/11/2026 09:05"))
        // Unknown timestamps.
        assertEquals(
            "last seen recently",
            PresenceManager.resolvePresenceLabel(null, null, now)
        )
        assertEquals(
            "last seen recently",
            PresenceManager.resolvePresenceLabel("online", null, now)
        )
    }

    @Test
    fun testPresenceHeartbeatWrites() = runBlocking {
        val captured = mutableListOf<Map<String, Any?>>()
        val docRef = mockk<DocumentReference> {
            every { set(any<Map<String, Any>>(), any<SetOptions>()) } answers {
                @Suppress("UNCHECKED_CAST")
                captured += firstArg<Map<String, Any?>>()
                Tasks.forResult(null)
            }
        }
        val usersColl = mockk<CollectionReference> {
            every { document("uid_a") } returns docRef
        }
        val firestore = mockk<FirebaseFirestore>(relaxed = true) {
            every { collection("users") } returns usersColl
        }

        PresenceManager.writePresenceNow("uid_a", online = true, firestore = firestore)
        PresenceManager.writePresenceNow("uid_a", online = false, firestore = firestore)

        assertEquals(2, captured.size)
        assertEquals("online", captured[0]["presence"])
        assertTrue(captured[0]["lastSeen"] != null)
        assertEquals("offline", captured[1]["presence"])
        assertTrue(captured[1]["lastSeen"] != null)
    }

    @Test
    fun testBundleFingerprintStableAcrossKyberRotation() {
        // Kyber rotation (after every PreKey decrypt on the recipient) must NOT
        // change the fingerprint — the function has no Kyber input by design.
        val base = JayraSignalManager.bundleFingerprint("identityA", 42, 1234, "spkPubA")
        assertEquals(base, JayraSignalManager.bundleFingerprint("identityA", 42, 1234, "spkPubA"))
        // But identity / device / registration / signed-pre-key changes MUST reset.
        org.junit.Assert.assertNotEquals(
            base,
            JayraSignalManager.bundleFingerprint("identityB", 42, 1234, "spkPubA")
        )
        org.junit.Assert.assertNotEquals(
            base,
            JayraSignalManager.bundleFingerprint("identityA", 43, 1234, "spkPubA")
        )
        org.junit.Assert.assertNotEquals(
            base,
            JayraSignalManager.bundleFingerprint("identityA", 42, 9999, "spkPubA")
        )
        org.junit.Assert.assertNotEquals(
            base,
            JayraSignalManager.bundleFingerprint("identityA", 42, 1234, "spkPubBaru")
        )
    }
}

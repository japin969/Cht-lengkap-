package com.jayra.app.security

import com.google.firebase.Timestamp
import com.google.firebase.firestore.util.CustomClassMapper
import com.jayra.app.model.CallLog
import com.jayra.app.model.Channel
import com.jayra.app.model.Group
import com.jayra.app.model.User
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Regression test for the release-mode FC on the Settings screen:
 * `DocumentSnapshot.toObject(User::class.java)` (via CustomClassMapper, the
 * exact code path Firestore uses) must tolerate a real users/{uid} document
 * as written by the app itself: PresenceManager writes
 * `lastSeen` as a server Timestamp and `presence` as a string, and
 * AuthRepository writes extra fields (userId, country, createdAt, ...)
 * that are not part of the [User] model.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class FirestoreDeserializeTest {

    @Test
    fun `user deserializes from real users doc with timestamp lastSeen and extra fields`() {
        val doc = mutableMapOf<String, Any>(
            "id" to "uid_alice_001",
            "name" to "Alice",
            "username" to "alice",
            "phoneNumber" to "0812",
            "bio" to "halo",
            "telegramId" to "jayra-001",
            "avatarUrl" to "",
            "language" to "Indonesia",
            "isOnline" to true,
            // Written by PresenceManager.writePresenceNow via FieldValue.serverTimestamp()
            "lastSeen" to Timestamp.now(),
            "lastSeenFormatted" to "online",
            "contacts" to listOf("uid_bob_002"),
            // Extra fields present in the same document, not part of the User model:
            "presence" to "online",
            "userId" to "uid_alice_001",
            "country" to "Indonesia",
            "createdAt" to Timestamp.now(),
            "updatedAt" to Timestamp.now()
        )

        val user = CustomClassMapper.convertToCustomClass(doc, User::class.java, null)

        assertNotNull(user)
        assertEquals("Alice", user.name)
        assertEquals("alice", user.username)
        assertEquals("Indonesia", user.language)
    }

    @Test
    fun `group channel and calllog deserialize with extra fields`() {
        val group = CustomClassMapper.convertToCustomClass(
            mapOf<String, Any>(
                "id" to "g1",
                "name" to "Grup",
                "memberCount" to 3L,
                "createdBy" to "uid_alice_001",
                "createdAt" to Timestamp.now()
            ),
            Group::class.java,
            null
        )
        assertEquals("Grup", group.name)
        assertEquals(3, group.memberCount)

        val channel = CustomClassMapper.convertToCustomClass(
            mapOf<String, Any>(
                "id" to "c1",
                "name" to "Channel",
                "subscriberCount" to 42L,
                "createdBy" to "uid_alice_001"
            ),
            Channel::class.java,
            null
        )
        assertEquals("Channel", channel.name)
        assertEquals(42, channel.subscriberCount)

        val callLog = CustomClassMapper.convertToCustomClass(
            mapOf<String, Any>(
                "id" to "call1",
                "callId" to "call1",
                "participantId" to "uid_bob_002",
                "type" to "VIDEO",
                "timestamp" to 1700000000000L,
                "duration" to 65L,
                "extraField" to "ignored"
            ),
            CallLog::class.java,
            null
        )
        assertEquals("uid_bob_002", callLog.participantId)
        assertEquals(65L, callLog.duration)
    }
}

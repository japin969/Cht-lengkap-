package com.jayra.app.security

import com.jayra.app.data.ChatRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Verifies firestore.rules syntax invariants and simulates the exact pin/unpin
 * payloads emitted by ChatRepository.buildPinUpdatePayload against the rules.
 */
class FirestorePinRulesTest {

    private val validTypes = setOf(
        "bool", "bytes", "constraint", "duration", "float", "int",
        "latlng", "list", "number", "map", "path", "set", "string", "timestamp", "null"
    )

    private fun findRulesFile(): File {
        val candidates = listOf(
            File("firestore.rules"),
            File("../firestore.rules"),
            File("/data/home/Cht-lengkap-/firestore.rules")
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("firestore.rules not found")
    }

    /**
     * Mirrors the Firestore rule predicate for pin updates at lines 512-524.
     */
    private fun rulesAllowPinUpdate(
        isParticipant: Boolean,
        isSender: Boolean,
        existing: Map<String, Any?>,
        incoming: Map<String, Any?>
    ): Boolean {
        if (!isParticipant && !isSender) return false
        val allKeys = existing.keys + incoming.keys
        val affected = allKeys.filter { existing[it] != incoming[it] }.toSet()
        val allowedFields = setOf("pinned", "pinnedAt", "pinnedBy", "pinnedUntil")
        if (!allowedFields.containsAll(affected)) return false

        val pinned = incoming["pinned"]
        if (pinned !is Boolean) return false

        if (incoming.containsKey("pinnedAt")) {
            val v = incoming["pinnedAt"]
            if (v !is Int && v !is Long) return false
            if ((v as Number).toLong() < 0L) return false
        }
        if (incoming.containsKey("pinnedBy")) {
            val v = incoming["pinnedBy"]
            if (v !is String || v.length > 128) return false
        }
        if (incoming.containsKey("pinnedUntil")) {
            val v = incoming["pinnedUntil"]
            if (v !is Int && v !is Long) return false
            val until = (v as Number).toLong()
            if (until < 0L) return false
            if (until != 0L) {
                val at = (incoming["pinnedAt"] as? Number)?.toLong() ?: return false
                if (until <= at) return false
                if (until - at > 2_678_400_000L) return false
            }
        }
        if (!pinned && incoming.containsKey("pinnedBy")) {
            val by = incoming["pinnedBy"] as? String
            if (!by.isNullOrEmpty()) return false
        }
        return true
    }

    @Test
    fun firestoreRulesHasNoInvalidTypeIdentifiers() {
        val rules = findRulesFile().readText()
        assertFalse("firestore.rules must never use 'is Long'", Regex("""\bis\s+Long\b""").containsMatchIn(rules))

        val isRegex = Regex("""\bis\s+([A-Za-z_][A-Za-z0-9_]*)""")
        val invalid = mutableListOf<String>()
        rules.lines().forEachIndexed { idx, line ->
            val trimmed = line.trim()
            if (trimmed.startsWith("//")) return@forEachIndexed
            val codeOnly = trimmed.substringBefore("//")
            isRegex.findAll(codeOnly).forEach { m ->
                val type = m.groupValues[1]
                if (type !in validTypes) {
                    invalid += "Line ${idx + 1}: 'is $type'"
                }
            }
        }
        assertTrue("Invalid type identifiers in firestore.rules: $invalid", invalid.isEmpty())
    }

    @Test
    fun firestoreRulesUsesIntForPinnedTimestampsAndHasBalancedBraces() {
        val rules = findRulesFile().readText()
        assertTrue(rules.contains("incoming().pinned is bool"))
        assertTrue(rules.contains("incoming().pinnedAt is int"))
        assertTrue(rules.contains("incoming().pinnedUntil is int"))
        assertTrue(rules.contains("incoming().pinnedBy is string"))

        var curly = 0
        var paren = 0
        rules.lines().forEach { line ->
            val code = line.substringBefore("//")
            for (ch in code) {
                when (ch) {
                    '{' -> curly++
                    '}' -> curly--
                    '(' -> paren++
                    ')' -> paren--
                }
            }
        }
        assertEquals("Unbalanced curly braces in firestore.rules", 0, curly)
        assertEquals("Unbalanced parentheses in firestore.rules", 0, paren)
    }

    @Test
    fun kotlinPinPayloadsFor24h7d30dAndUnpinAreAllowedByRules() {
        val now = 1_767_258_000_000L
        val existing = mapOf<String, Any?>(
            "senderId" to "uid_a",
            "cipherText" to "enc",
            "timestamp" to now - 10_000L,
            "participants" to listOf("uid_a", "uid_b")
        )

        listOf(24L, 168L, 720L).forEach { hours ->
            val patch = ChatRepository.buildPinUpdatePayload(
                pinned = true,
                pinnedBy = "uid_b",
                now = now,
                durationHours = hours
            )
            assertTrue(patch["pinnedAt"] is Long)
            assertTrue(patch["pinnedUntil"] is Long)
            assertTrue(patch["pinnedBy"] is String)
            val incoming = existing + patch
            assertTrue(
                "Pin payload for ${hours}h must be allowed",
                rulesAllowPinUpdate(isParticipant = true, isSender = false, existing = existing, incoming = incoming)
            )
        }

        val pinnedState = existing + ChatRepository.buildPinUpdatePayload(true, "uid_b", now, 24L)
        val unpinPatch = ChatRepository.buildPinUpdatePayload(false, "uid_b", now + 5_000L, 0L)
        assertEquals("", unpinPatch["pinnedBy"])
        assertEquals(0L, unpinPatch["pinnedAt"])
        assertEquals(0L, unpinPatch["pinnedUntil"])
        assertTrue(
            "Unpin payload must be allowed",
            rulesAllowPinUpdate(isParticipant = true, isSender = false, existing = pinnedState, incoming = pinnedState + unpinPatch)
        )
    }

    @Test
    fun rulesDenyInvalidPinPayloads() {
        val now = 1_767_258_000_000L
        val existing = mapOf<String, Any?>(
            "senderId" to "uid_a",
            "cipherText" to "enc",
            "timestamp" to now - 10_000L,
            "participants" to listOf("uid_a", "uid_b")
        )

        // > 31 days denied
        val tooLong = existing + mapOf(
            "pinned" to true,
            "pinnedAt" to now,
            "pinnedUntil" to now + 2_678_400_001L,
            "pinnedBy" to "uid_a"
        )
        assertFalse(rulesAllowPinUpdate(true, true, existing, tooLong))

        // Float pinnedAt denied (must be int/Long)
        val floatTimestamp = existing + mapOf(
            "pinned" to true,
            "pinnedAt" to 1234.5,
            "pinnedUntil" to 2000L,
            "pinnedBy" to "uid_a"
        )
        assertFalse(rulesAllowPinUpdate(true, true, existing, floatTimestamp))

        // Unpin with non-empty pinnedBy denied
        val dirtyUnpin = existing + mapOf(
            "pinned" to false,
            "pinnedAt" to 0L,
            "pinnedUntil" to 0L,
            "pinnedBy" to "uid_a"
        )
        assertFalse(rulesAllowPinUpdate(true, true, existing, dirtyUnpin))
    }
}

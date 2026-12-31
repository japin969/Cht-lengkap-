package com.jayra.app.model

import com.jayra.app.util.EmojiParser
import com.jayra.app.ui.emoji.EmojiCatalog
import com.jayra.app.ui.theme.AppleEmojiFont
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatLogicTest {

    private fun msg(id: String, pinned: Boolean = false, pinnedAt: Long = 0L, pinnedUntil: Long = 0L) =
        Message(id = id, pinned = pinned, pinnedAt = pinnedAt, pinnedUntil = pinnedUntil)

    @Test
    fun starToggleAddsAndRemoves() {
        val start = emptySet<String>()
        val (once, nowStarred) = StarLogic.toggle(start, "m1")
        assertTrue(nowStarred)
        assertEquals(setOf("m1"), once)

        val (twice, stillStarred) = StarLogic.toggle(once, "m1")
        assertFalse(stillStarred)
        assertTrue(twice.isEmpty())

        val (blank, blankStarred) = StarLogic.toggle(once, "  ")
        assertFalse(blankStarred)
        assertEquals(once, blank)
    }

    @Test
    fun starGroupingBuildsPerChatIndex() {
        val grouped = StarLogic.group(
            listOf("dm_a" to "m1", "dm_a" to "m2", "dm_b" to "m3", "" to "x", "dm_a" to "")
        )
        assertEquals(setOf("m1", "m2"), grouped["dm_a"])
        assertEquals(setOf("m3"), grouped["dm_b"])
        assertEquals(2, grouped.size)
    }

    @Test
    fun pinLogicFiltersExpiredSortsAndCycles() {
        val now = 10_000L
        val list = listOf(
            msg("late", pinned = true, pinnedAt = 3_000L, pinnedUntil = 0L),
            msg("expired", pinned = true, pinnedAt = 1_000L, pinnedUntil = 5_000L),
            msg("early", pinned = true, pinnedAt = 1_000L, pinnedUntil = 20_000L),
            msg("normal")
        )
        val active = PinLogic.activePins(list, now)
        assertEquals(listOf("early", "late"), active.map { it.id })

        assertEquals(0, PinLogic.nextIndex(0, 1))
        assertEquals(0, PinLogic.nextIndex(0, 0))
        assertEquals(1, PinLogic.nextIndex(0, 2))
        assertEquals(0, PinLogic.nextIndex(1, 2))
        assertEquals(1, PinLogic.nextIndex(2, 3))
        assertEquals(0, PinLogic.nextIndex(3, 3))
        assertTrue(PinLogic.canPinAnother(3))
        assertFalse(PinLogic.canPinAnother(4))
    }

    @Test
    fun deleteLogicOptionsAndTombstones() {
        assertEquals(
            listOf(DeleteScope.FOR_ME, DeleteScope.FOR_EVERYONE),
            DeleteLogic.options(isSender = true)
        )
        assertEquals(listOf(DeleteScope.FOR_ME), DeleteLogic.options(isSender = false))

        val map = DeleteLogic.parseDeletedFor(mapOf("u1" to true, "u2" to false, "bad" to "yes", 1 to true))
        assertEquals(mapOf("u1" to true, "u2" to false), map)

        assertFalse(DeleteLogic.shouldHideForUser(false, emptyMap(), "u1"))
        assertTrue(DeleteLogic.shouldHideForUser(false, mapOf("u1" to true), "u1"))
        assertFalse(DeleteLogic.shouldHideForUser(false, mapOf("u1" to true), "u2"))
        assertFalse(DeleteLogic.shouldHideForUser(false, mapOf("u1" to false), "u1"))
        assertTrue(DeleteLogic.shouldHideForUser(true, emptyMap(), "u1"))
        // blank uid never hides a message for-me
        assertFalse(DeleteLogic.shouldHideForUser(false, mapOf("" to true), ""))

        val hidden = DeleteLogic.withDeletedFor(emptyMap(), "u1", true)
        assertEquals(mapOf("u1" to true), hidden)
        val restored = DeleteLogic.withDeletedFor(hidden, "u1", false)
        assertTrue(restored.isEmpty())
    }

    @Test
    fun displayNameLiveProfileWinsOverStaleChatCopy() {
        assertEquals(
            "New Name",
            DisplayNameLogic.resolveChatName(
                cachedProfileName = "New Name",
                participantProfileName = "Old Name",
                participantUsername = "olduser",
                existingName = "Older Name"
            )
        )
        assertEquals(
            "Profile Name",
            DisplayNameLogic.resolveChatName(null, "Profile Name", "user", "old")
        )
        assertEquals("user", DisplayNameLogic.resolveChatName(null, null, "user", "old"))
        assertEquals("old", DisplayNameLogic.resolveChatName(null, " ", null, "old"))
        assertEquals("", DisplayNameLogic.resolveChatName(null, null, null, null))
    }

    @Test
    fun emojiParserHandlesSkinToneZwjFlagsAndKeycaps() {
        val skinTone = "\uD83D\uDC4D\uD83C\uDFFD" // 👍🏽
        val ranges = EmojiParser.emojiRanges("Hai $skinTone!")
        assertEquals(1, ranges.size)
        assertEquals(skinTone, "Hai $skinTone!".substring(ranges.first().first, ranges.first().second))

        val family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67" // 👨‍👩‍👧
        assertEquals(1, EmojiParser.emojiRanges(family).size)

        val flag = "\uD83C\uDDEE\uD83C\uDDE9" // 🇮🇩
        assertEquals(1, EmojiParser.emojiRanges(flag).size)

        val keycap = "1\uFE0F\u20E3" // 1️⃣
        assertEquals(1, EmojiParser.emojiRanges(keycap).size)

        assertTrue(EmojiParser.hasEmoji("ok $skinTone"))
        assertFalse(EmojiParser.hasEmoji("plain text 123"))

        val parsed = EmojiParser.parse("Hi $skinTone")
        assertTrue(parsed.spanStyles.any { it.item.fontFamily == AppleEmojiFont })
        assertEquals("Hi $skinTone", parsed.text)
    }

    @Test
    fun emojiCatalogHasAllCategoriesAndSearch() {
        assertTrue(EmojiCatalog.categories.size >= 9)
        val ids = EmojiCatalog.categories.map { it.id }
        assertTrue(ids.containsAll(listOf("smileys", "people", "animals", "food", "activity", "travel", "objects", "symbols", "flags")))
        assertTrue(EmojiCatalog.allEmojis.contains("❤️"))
        assertTrue(EmojiCatalog.search("senyum").isNotEmpty())
        assertTrue(EmojiCatalog.search("fire").contains("🔥"))
        assertTrue(EmojiCatalog.search("").isEmpty())
        assertNotNull(EmojiCatalog.categories.firstOrNull { it.id == "flags" })
        // Quick reactions capsule must use bundled-capable emoji from catalog.
        listOf("❤️", "👍", "🔥", "😂", "😮", "😢").forEach { emoji ->
            assertTrue("$emoji missing from catalog", EmojiCatalog.allEmojis.contains(emoji))
            assertTrue(EmojiParser.hasEmoji(emoji))
        }
    }
}

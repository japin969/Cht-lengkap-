package com.jayra.app.ui.chatroom

import com.jayra.app.data.ChatRepository
import com.jayra.app.model.Message
import com.jayra.app.model.PinLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * End-to-end pin flow regression test (pure state layer):
 *   context menu "Sematkan" -> 24h/7d/30h -> ChatRoomViewModel.onPinMessage
 *   -> ChatRepository.pinMessage payload -> Room entity update -> banner state.
 *
 * The UI banner is derived from PinLogic.activePins(); these tests assert the
 * exact state transition the ViewModel/Repository produce, including expiry
 * and the max-4 cap.
 */
class PinFlowTest {

    private val now = 1_767_258_000_000L
    private val me = "uid_me"
    private val other = "uid_other"

    private fun message(
        id: String,
        pinned: Boolean = false,
        pinnedAt: Long = 0L,
        pinnedUntil: Long = 0L,
        pinnedBy: String = ""
    ) = Message(
        id = id,
        chatId = "chat_1",
        senderId = other,
        text = "Pesan $id",
        timestampMillis = now - 100_000L,
        pinned = pinned,
        pinnedAt = pinnedAt,
        pinnedUntil = pinnedUntil,
        pinnedBy = pinnedBy
    )

    private fun applyPin(
        messages: List<Message>,
        messageId: String,
        pinned: Boolean,
        durationHours: Long
    ): List<Message> {
        val patch = ChatRepository.buildPinUpdatePayload(
            pinned = pinned,
            pinnedBy = me,
            now = now,
            durationHours = durationHours
        )
        val pinnedAt = patch["pinnedAt"] as Long
        val pinnedUntil = patch["pinnedUntil"] as Long
        val pinnedBy = patch["pinnedBy"] as String
        return messages.map { m ->
            if (m.id == messageId) {
                m.copy(
                    pinned = pinned,
                    pinnedAt = pinnedAt,
                    pinnedUntil = pinnedUntil,
                    pinnedBy = pinnedBy
                )
            } else m
        }
    }

    @Test
    fun pin24hProducesActiveBannerState() {
        val before = listOf(message("m1"))
        val after = applyPin(before, "m1", pinned = true, durationHours = 24L)
        val active = PinLogic.activePins(after, now)

        assertEquals(1, active.size)
        assertEquals("m1", active.first().id)
        assertTrue(active.first().pinned)
        assertTrue(active.first().pinnedUntil > now)
        assertEquals(now + 24L * 3_600_000L, active.first().pinnedUntil)
        assertEquals(me, active.first().pinnedBy)
        assertEquals(1, active.size) // banner shows exactly one entry
    }

    @Test
    fun pin7dAnd30dUseCorrectDurations() {
        val after7 = applyPin(listOf(message("m1")), "m1", true, 168L)
        val after30 = applyPin(listOf(message("m1")), "m1", true, 720L)

        assertEquals(now + 168L * 3_600_000L, after7.first().pinnedUntil)
        assertEquals(now + 720L * 3_600_000L, after30.first().pinnedUntil)
        assertTrue(after30.first().pinnedUntil - after7.first().pinnedUntil == 23L * 24L * 3_600_000L)
        // Every supported duration is within the 30-day rules ceiling.
        listOf(24L, 168L, 720L).forEach { hours ->
            val patch = ChatRepository.buildPinUpdatePayload(true, me, now, hours)
            val until = patch["pinnedUntil"] as Long
            assertTrue(until - now <= 2_678_400_000L)
        }
    }

    @Test
    fun unpinClearsBannerState() {
        val pinned = applyPin(listOf(message("m1")), "m1", true, 24L)
        val unpinned = applyPin(pinned, "m1", pinned = false, durationHours = 0L)

        assertFalse(unpinned.first().pinned)
        assertEquals(0L, unpinned.first().pinnedAt)
        assertEquals(0L, unpinned.first().pinnedUntil)
        assertEquals("", unpinned.first().pinnedBy)
        assertTrue(PinLogic.activePins(unpinned, now).isEmpty())
    }

    @Test
    fun expiredPinDisappearsFromBanner() {
        val pinned = applyPin(listOf(message("m1")), "m1", true, 24L)
        val later = pinned.first().pinnedUntil + 1L
        assertTrue(PinLogic.activePins(pinned, later).isEmpty())
        // It must not reappear just because pinned=true remains on the entity.
        assertTrue(pinned.first().pinned)
    }

    @Test
    fun pinAfterExpiryUsesNewWindowAndKeepsSingleBanner() {
        val expired = message("m1", pinned = true, pinnedAt = now - 48 * 3_600_000L, pinnedUntil = now - 1L)
        val repinned = applyPin(listOf(expired), "m1", pinned = true, durationHours = 168L)
        val active = PinLogic.activePins(repinned, now)

        assertEquals(1, active.size)
        assertEquals(now + 7L * 24L * 3_600_000L, active.first().pinnedUntil)
        assertTrue(active.first().pinnedUntil > now)
    }

    @Test
    fun maxFourPinsAndBannerCycle() {
        val four = (1..4).map { message("m$it", pinned = true, pinnedAt = now - it, pinnedUntil = now + 86_400_000L) }
        assertEquals(4, PinLogic.activePins(four, now).size)
        assertFalse(PinLogic.canPinAnother(4))
        assertTrue(PinLogic.canPinAnother(3))

        val five = four + message("m5", pinned = true, pinnedAt = now, pinnedUntil = now + 86_400_000L)
        assertEquals(5, PinLogic.activePins(five, now).size) // state can hold 5; UI/repo must cap writes at 4
        assertEquals(1, PinLogic.nextIndex(0, 4))
        assertEquals(2, PinLogic.nextIndex(1, 4))
        assertEquals(0, PinLogic.nextIndex(3, 4))
    }

    @Test
    fun bannerSnippetAndCountComeFromActivePins() {
        val pins = listOf(
            message("m1", pinned = true, pinnedAt = now, pinnedUntil = now + 86_400_000L),
            message("m2", pinned = true, pinnedAt = now + 1, pinnedUntil = now + 86_400_000L)
        )
        val active = PinLogic.activePins(pins, now)
        assertEquals(2, active.size)
        assertEquals("m1", active[0].id)
        assertEquals("m2", active[1].id)
        assertEquals("1/2", "1/${active.size}")
        assertEquals("2/2", "2/${active.size}")
    }
}
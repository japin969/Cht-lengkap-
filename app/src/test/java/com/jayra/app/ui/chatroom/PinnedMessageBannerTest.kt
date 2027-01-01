package com.jayra.app.ui.chatroom

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.jayra.app.model.Message
import com.jayra.app.model.PinLogic
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PinnedMessageBannerTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun bannerDisplaysSnippetCountCyclesAndUnpins() {
        val now = 1_767_258_000_000L
        val pins = listOf(
            Message(id = "m1", text = "Pesan pertama disematkan", pinned = true, pinnedAt = now, pinnedUntil = now + 86_400_000L),
            Message(id = "m2", text = "Pesan kedua disematkan", pinned = true, pinnedAt = now + 1000L, pinnedUntil = now + 86_400_000L)
        )
        var unpinnedId: String? = null

        composeRule.setContent {
            var idx by remember { mutableStateOf(0) }
            PinnedMessageBanner(
                message = pins[idx],
                currentIndex = idx,
                totalCount = pins.size,
                isDark = true,
                onCycleNext = { idx = PinLogic.nextIndex(idx, pins.size) },
                onUnpin = { unpinnedId = pins[idx].id }
            )
        }

        composeRule.onNodeWithTag("pinned_message_banner").assertIsDisplayed()
        composeRule.onNodeWithText("Pesan pertama disematkan").assertIsDisplayed()
        composeRule.onNodeWithText("1/2").assertIsDisplayed()

        composeRule.onNodeWithTag("pinned_message_banner").performClick()
        composeRule.onNodeWithText("Pesan kedua disematkan").assertIsDisplayed()
        composeRule.onNodeWithText("2/2").assertIsDisplayed()

        composeRule.onNodeWithTag("pinned_banner_unpin").performClick()
        assertEquals("m2", unpinnedId)
    }
}

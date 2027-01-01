package com.jayra.app.ui.chatroom

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.jayra.app.ui.ios.IosActionSheet
import com.jayra.app.ui.ios.IosActionSheetItemData
import com.jayra.app.ui.ios.IosSymbols
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PinDurationSheetTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun durationSheetOffers24h7d30dAndReportsExactHours() {
        var pickedHours: Long? = null
        var dismissed = false

        composeRule.setContent {
            IosActionSheet(
                visible = true,
                title = "Sematkan Pesan",
                subtitle = "Pesan contoh",
                items = listOf(
                    IosActionSheetItemData("24 jam", IosSymbols.Pin) { pickedHours = 24L },
                    IosActionSheetItemData("7 hari", IosSymbols.Pin) { pickedHours = 168L },
                    IosActionSheetItemData("30 hari", IosSymbols.Pin) { pickedHours = 720L }
                ),
                onDismiss = { dismissed = true }
            )
        }

        composeRule.onNodeWithText("24 jam").assertIsDisplayed().performClick()
        assertEquals(24L, pickedHours)
        assertEquals(true, dismissed)

        composeRule.onNodeWithText("7 hari").performClick()
        assertEquals(168L, pickedHours)

        composeRule.onNodeWithText("30 hari").performClick()
        assertEquals(720L, pickedHours)
    }
}

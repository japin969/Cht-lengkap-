package com.jayra.app.ui.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import kotlinx.coroutines.runBlocking
import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Smart Hybrid Reaction Saluran: WebViewJavascriptInterface bridge
 * forwarding, Turnstile-token gating of the submit button state, in-WebView
 * fetch script construction, and API result parsing.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ReactionTurnstileTest {

    @Test
    fun bridge_forwardsTokenSuccessAndError() {
        var token: String? = null
        var success: String? = null
        var error: String? = null
        val bridge = ReactionTurnstileBridge(
            onToken = { token = it },
            onSuccess = { success = it },
            onError = { error = it }
        )

        bridge.onTurnstileSuccess("tok-123")
        bridge.onApiSuccess("""{"message":"ok"}""")
        bridge.onApiError("boom")

        assertEquals("tok-123", token)
        assertEquals("""{"message":"ok"}""", success)
        assertEquals("boom", error)
    }

    @Test
    fun viewModel_submitBlockedUntilTurnstileTokenPresent() {
        val vm = ReactionSaluranViewModel()
        assertFalse(vm.canSubmit.value)

        assertFalse(vm.beginSubmit("https://whatsapp.com/channel/abc", "🔥"))
        assertTrue(vm.uiState.value is ReactionSaluranUiState.Error)

        vm.onTurnstileSuccess("token-xyz")
        assertTrue(vm.canSubmit.value)
        assertTrue(vm.beginSubmit("https://whatsapp.com/channel/abc", "🔥"))
        assertTrue(vm.uiState.value is ReactionSaluranUiState.Loading)
    }

    @Test
    fun viewModel_blankInput_neverSubmitsEvenWithToken() {
        val vm = ReactionSaluranViewModel()
        vm.onTurnstileSuccess("token-xyz")

        assertFalse(vm.beginSubmit("", ""))
        assertTrue(vm.uiState.value is ReactionSaluranUiState.Error)
    }

    @Test
    fun viewModel_apiSuccess_showsServerMessageAndConsumesToken() {
        val vm = ReactionSaluranViewModel()
        vm.onTurnstileSuccess("token-xyz")
        assertTrue(vm.beginSubmit("https://whatsapp.com/channel/abc", "🔥"))

        vm.onApiSuccess("""{"success":true,"message":"Reaction terkirim"}""")

        val state = vm.uiState.value
        assertTrue(state is ReactionSaluranUiState.Success)
        assertEquals("Reaction terkirim", (state as ReactionSaluranUiState.Success).message)
        // Turnstile tokens are single-use: submit must be re-verified.
        assertFalse(vm.canSubmit.value)
    }

    @Test
    fun viewModel_apiSuccessWithServerRejection_mapsToError() {
        val vm = ReactionSaluranViewModel()
        vm.onTurnstileSuccess("token-xyz")
        assertTrue(vm.beginSubmit("https://whatsapp.com/channel/abc", "🔥"))

        vm.onApiSuccess("""{"success":false,"message":"link invalid"}""")

        val state = vm.uiState.value
        assertTrue(state is ReactionSaluranUiState.Error)
        assertEquals("API Error: link invalid", (state as ReactionSaluranUiState.Error).message)
        assertFalse(vm.canSubmit.value)
    }

    @Test
    fun viewModel_apiError_showsMessageAndConsumesToken() {
        val vm = ReactionSaluranViewModel()
        vm.onTurnstileSuccess("token-xyz")
        assertTrue(vm.beginSubmit("https://whatsapp.com/channel/abc", "🔥"))

        vm.onApiError("Network error")

        val state = vm.uiState.value
        assertTrue(state is ReactionSaluranUiState.Error)
        assertEquals("API Error: Network error", (state as ReactionSaluranUiState.Error).message)
        assertFalse(vm.canSubmit.value)
    }

    @Test
    fun parseReactionApiResult_defaultsAndRejection() {
        assertEquals("mantap", parseReactionApiResult("""{"message":"mantap"}""").getOrNull())
        assertEquals("Reaction berhasil dikirim", parseReactionApiResult("""{}""").getOrNull())
        assertEquals("Reaction berhasil dikirim", parseReactionApiResult("").getOrNull())
        assertTrue(parseReactionApiResult("""{"success":false,"msg":"nope"}""").isFailure)
        assertEquals(
            "nope",
            parseReactionApiResult("""{"success":false,"msg":"nope"}""").exceptionOrNull()?.message
        )
    }

    @Test
    fun reactionWhatsAppScript_extractsEmojisAndNormalizesLink() {
        assertEquals(
            "https://whatsapp.com/channel/abc/123",
            ReactionWhatsAppScript.normalizeChannelLink("whatsapp.com/channel/abc/123")
        )
        assertEquals(listOf("🔥", "👍"), ReactionWhatsAppScript.extractEmojis("🔥 👍 🔥"))
    }

    @Test
    fun sessionCookieJar_clearRemovesStoredCookies() {
        val jar = RchHttpShared.SessionCookieJar()
        val url = "https://example.com/api".toHttpUrl()
        val cookie = Cookie.Builder()
            .name("sid")
            .value("abc")
            .domain("example.com")
            .path("/")
            .expiresAt(System.currentTimeMillis() + 60_000L)
            .build()
        jar.saveFromResponse(url, listOf(cookie))
        assertEquals(1, jar.count())
        jar.clear()
        assertEquals(0, jar.count())
    }

    @Test
    fun reactionSaluranEngine_enforcesTenSecondLocalCooldown() = runBlocking {
        try {
            val now = System.currentTimeMillis()
            ReactionSaluranEngine.setLocalCooldownForTest(now + ReactionSaluranEngine.MIN_REQUEST_INTERVAL_MS)
            assertTrue(ReactionSaluranEngine.localCooldownRemainingSec(now) in 9L..10L)

            val res = ReactionSaluranEngine.execute(
                selectedProvider = RchProvider.AUTO,
                isVote = false,
                channelUrl = "https://whatsapp.com/channel/abc/123",
                value = "🔥"
            )
            assertFalse(res.success)
            assertTrue(res.cooldownRemainingSec > 0L)
        } finally {
            ReactionSaluranEngine.setLocalCooldownForTest(0L)
        }
    }
}

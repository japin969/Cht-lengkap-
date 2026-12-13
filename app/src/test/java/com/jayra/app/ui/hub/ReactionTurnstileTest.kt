package com.jayra.app.ui.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
    fun buildReactionFetchJs_targetsEndpointAndEscapesInput() {
        val js = buildReactionFetchJs("https://whatsapp.com/channel/abc", "❤️,👍")
        assertTrue(js, js.contains("fetch('https://react.nexapanel.my.id/https://react.nexapanel.my.id/index.php?success=1&mode=react'"))
        // JSONObject.quote escapes "/" as "\/"; normalize before comparing.
        val normalized = js.replace("\\/", "/")
        assertTrue(js, normalized.contains("url:\"https://whatsapp.com/channel/abc\""))
        assertTrue(js, normalized.contains("emoji:\"❤️,👍\""))
        assertTrue(js, js.contains("AndroidBridge.onApiSuccess"))
        assertTrue(js, js.contains("AndroidBridge.onApiError"))
        // Form-encoded body per current API contract.
        assertTrue(js, js.contains("application/x-www-form-urlencoded"))
        assertTrue(js, js.contains("new URLSearchParams"))

        // Double quotes in user input must be escaped, not injected raw
        // (JSONObject.quote escapes them, so the JS string cannot break out).
        val hostile = buildReactionFetchJs("https://x.test/\");alert(1);//", "🔥")
        assertFalse(hostile.contains("\");alert(1);//"))
        assertTrue(hostile, hostile.contains("\\\""))
    }

    @Test
    fun turnstileWatchJs_monitorsResponseField() {
        assertTrue(TURNSTILE_WATCH_JS.contains("cf-turnstile-response"))
        assertTrue(TURNSTILE_WATCH_JS.contains("AndroidBridge.onTurnstileSuccess"))
    }
}

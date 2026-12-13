package com.jayra.app.ui.hub

import android.webkit.JavascriptInterface
import androidx.annotation.Keep

/**
 * JavascriptInterface exposed to the Reaction Saluran WebView as
 * `AndroidBridge`. The injected JS calls these methods when the Cloudflare
 * Turnstile token appears and when the in-WebView fetch() settles.
 *
 * Must stay a public class with public @JavascriptInterface methods; R8
 * keeps it via the @Keep annotation and the explicit rule in
 * proguard-rules.pro. Callbacks may arrive on the JavaBridge thread —
 * consumers update StateFlow state, which is thread-safe.
 */
@Keep
class ReactionTurnstileBridge(
    private val onToken: (String) -> Unit,
    private val onSuccess: (String) -> Unit,
    private val onError: (String) -> Unit
) {
    @JavascriptInterface
    fun onTurnstileSuccess(token: String) {
        onToken(token)
    }

    @JavascriptInterface
    fun onApiSuccess(dataJson: String) {
        onSuccess(dataJson)
    }

    @JavascriptInterface
    fun onApiError(message: String) {
        onError(message)
    }
}

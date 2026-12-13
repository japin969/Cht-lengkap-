package com.jayra.app.ui.hub

import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.viewmodel.compose.viewModel
import org.json.JSONObject

/** Origin hosting the Turnstile widget page (loaded into the WebView). */
const val REACTION_BASE_URL = "https://react.nexapanel.my.id"

/** Target API URL used verbatim by the in-WebView fetch() (do not alter). */
const val REACTION_API_URL =
    "https://react.nexapanel.my.id/https://react.nexapanel.my.id/index.php?success=1&mode=react"

/**
 * Injected after page load: polls the hidden cf-turnstile-response field
 * and bridges the token to Kotlin as soon as the user passes the check.
 */
internal const val TURNSTILE_WATCH_JS =
    "(function(){if(window.__jayraTurnstileWatch){return;}window.__jayraTurnstileWatch=true;" +
        "setInterval(function(){try{var el=document.querySelector('[name=\"cf-turnstile-response\"]');" +
        "var t=el?el.value:'';if(t){AndroidBridge.onTurnstileSuccess(t);}}catch(e){}},500);})();"

/**
 * Builds the in-WebView fetch() call. URL/emoji are embedded via
 * [JSONObject.quote] (never raw string interpolation) so quotes or
 * backslashes in user input cannot break out of the JS string.
 */
internal fun buildReactionFetchJs(url: String, emoji: String): String {
    val urlJson = JSONObject.quote(url.trim())
    val emojiJson = JSONObject.quote(emoji.trim())
    return "(function(){fetch('$REACTION_API_URL',{method:'POST'," +
        "headers:{'Content-Type':'application/x-www-form-urlencoded'}," +
        "body:new URLSearchParams({url:$urlJson,emoji:$emojiJson}).toString()})" +
        ".then(async res=>{const text=await res.text();let data={};" +
        "try{data=text?JSON.parse(text):{};}catch(e){}" +
        "if(!res.ok){throw new Error('API Error: '+res.status+' '+String(text).slice(0,300));}" +
        "AndroidBridge.onApiSuccess(JSON.stringify(data));})" +
        ".catch(err=>{AndroidBridge.onApiError(err&&err.message?err.message:String(err));});})();"
}

@Composable
fun ReactionSaluranScreen(
    onBack: () -> Unit,
    viewModel: ReactionSaluranViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val canSubmit by viewModel.canSubmit.collectAsState()
    val toastContext = LocalContext.current
    var linkSaluran by remember { mutableStateOf("") }
    var emojiInput by remember { mutableStateOf("") }
    var submitTrigger by remember { mutableIntStateOf(0) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    val isLoading = uiState is ReactionSaluranUiState.Loading

    val bridge = remember(viewModel) {
        ReactionTurnstileBridge(
            onToken = { token -> viewModel.onTurnstileSuccess(token) },
            onSuccess = { dataJson -> viewModel.onApiSuccess(dataJson) },
            onError = { message -> viewModel.onApiError(message) }
        )
    }

    LaunchedEffect(uiState) {
        when (val state = uiState) {
            is ReactionSaluranUiState.Success -> {
                Toast.makeText(toastContext, state.message, Toast.LENGTH_SHORT).show()
                viewModel.consumeResult()
            }
            is ReactionSaluranUiState.Error -> {
                // Raw API error (status + body) shown verbatim per spec.
                Toast.makeText(toastContext, state.message, Toast.LENGTH_LONG).show()
                viewModel.consumeResult()
            }
            else -> Unit
        }
    }

    // Runs the fetch inside the WebView once beginSubmit validates the
    // inputs and a Turnstile token is present.
    LaunchedEffect(submitTrigger) {
        if (submitTrigger > 0) {
            webViewRef?.evaluateJavascript(
                buildReactionFetchJs(linkSaluran, emojiInput),
                null
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0E0E11))
            .statusBarsPadding()
            .padding(horizontal = 22.dp)
    ) {
        Spacer(modifier = Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.Filled.ArrowBack,
                    contentDescription = "Kembali",
                    tint = Color.White
                )
            }
            Text(
                text = "Reaction Saluran",
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White
            )
        }

        Spacer(modifier = Modifier.height(28.dp))
        Text(
            text = "Kirim reaction ke saluran WhatsApp dengan satu kali submit.",
            fontSize = 14.5.sp,
            color = Color(0xFF8E8E93)
        )

        Spacer(modifier = Modifier.height(24.dp))
        Text(text = "Link Saluran WA", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = linkSaluran,
            onValueChange = { linkSaluran = it },
            enabled = !isLoading,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(text = "https://whatsapp.com/channel/…", color = Color(0xFF6E6E73)) },
            shape = RoundedCornerShape(14.dp),
            colors = reactionFieldColors(),
            singleLine = true
        )

        Spacer(modifier = Modifier.height(18.dp))
        Text(text = "Emoji", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = emojiInput,
            onValueChange = { emojiInput = it },
            enabled = !isLoading,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(text = "❤️, 👍, 🔥", color = Color(0xFF6E6E73)) },
            supportingText = { Text(text = "Satu emoji atau beberapa emoji dipisah koma.", color = Color(0xFF6E6E73)) },
            shape = RoundedCornerShape(14.dp),
            colors = reactionFieldColors(),
            singleLine = true
        )

        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = "Verifikasi Turnstile",
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Centang kotak “Verifikasi bahwa Anda adalah manusia” di dalam kotak di bawah ini. Tombol kirim aktif setelah verifikasi berhasil.",
            fontSize = 12.sp,
            color = Color(0xFF8E8E93)
        )
        Spacer(modifier = Modifier.height(8.dp))
        // Visible WebView (manual Turnstile): the user taps the checkbox
        // themselves; the watcher script only observes the resulting
        // cf-turnstile-response token, it never clicks anything.
        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            view?.evaluateJavascript(TURNSTILE_WATCH_JS, null)
                        }
                    }
                    addJavascriptInterface(bridge, "AndroidBridge")
                    loadUrl(REACTION_BASE_URL)
                }.also { webViewRef = it }
            },
            onRelease = { webView ->
                webViewRef = null
                webView.destroy()
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color.White)
                .border(1.dp, Color(0xFF2C2C2E), RoundedCornerShape(14.dp))
        )
        if (!canSubmit && !isLoading) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Menunggu Anda menyelesaikan verifikasi di kotak atas…",
                fontSize = 12.sp,
                color = Color(0xFF6E6E73)
            )
        }

        Spacer(modifier = Modifier.height(22.dp))
        Button(
            onClick = {
                if (viewModel.beginSubmit(linkSaluran, emojiInput)) {
                    submitTrigger++
                }
            },
            enabled = canSubmit && !isLoading,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = Color(0xFF0A84FF),
                contentColor = Color.White,
                disabledContainerColor = Color(0xFF2C2C2E),
                disabledContentColor = Color(0xFF8E8E73)
            )
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = Color.White,
                    strokeWidth = 2.dp
                )
                Spacer(modifier = Modifier.size(10.dp))
                Text(text = "Mengirim…", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            } else {
                Text(text = "Kirim Reaction", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        val status = uiState
        if (status is ReactionSaluranUiState.Success || status is ReactionSaluranUiState.Error) {
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = when (status) {
                    is ReactionSaluranUiState.Success -> status.message
                    is ReactionSaluranUiState.Error -> status.message
                    else -> ""
                },
                fontSize = 14.sp,
                color = if (status is ReactionSaluranUiState.Success) Color(0xFF30D158) else Color(0xFFFF453A)
            )
        }

        Spacer(modifier = Modifier.weight(1f))
    }
}

@Composable
private fun reactionFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = Color.White,
    unfocusedTextColor = Color.White,
    disabledTextColor = Color(0xFF8E8E93),
    focusedBorderColor = Color(0xFF0A84FF),
    unfocusedBorderColor = Color(0xFF2C2C2E),
    focusedContainerColor = Color(0xFF1C1C1E),
    unfocusedContainerColor = Color(0xFF1C1C1E),
    disabledContainerColor = Color(0xFF1C1C1E)
)

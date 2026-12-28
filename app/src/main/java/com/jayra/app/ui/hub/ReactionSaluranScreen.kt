package com.jayra.app.ui.hub

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import com.jayra.app.ui.ios.IosActivityIndicator
import com.jayra.app.ui.ios.IosColors
import com.jayra.app.ui.ios.IosUiColors
import com.jayra.app.ui.ios.IosHairline
import com.jayra.app.ui.ios.IosSfPro
import com.jayra.app.ui.ios.IosToastBanner
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun ReactionSaluranScreen(
    onBack: () -> Unit,
    @Suppress("UNUSED_PARAMETER") viewModel: ReactionSaluranViewModel = viewModel()
) {
    val isDark = isSystemInDarkTheme()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val pageBg = if (isDark) Color(0xFF000000) else Color(0xFFF2F2F7)
    val cardBg = if (isDark) Color(0xFF1C1C1E) else Color(0xFFFFFFFF)
    val fieldBg = if (isDark) Color(0xFF2C2C2E) else Color(0xFFF2F2F7)
    val labelPrimary = if (isDark) Color.White else Color.Black
    val labelSecondary = if (isDark) Color(0xFF8E8E93) else Color(0xFF636366)
    val blue = Color(0xFF0A84FF)
    val green = Color(0xFF30D158)
    val red = Color(0xFFFF453A)
    val orange = Color(0xFFFF9F0A)

    var selectedProvider by remember { mutableStateOf(RchProvider.AUTO) }
    var isVote by remember { mutableStateOf(false) }
    var linkInput by remember { mutableStateOf("") }
    var emojiInput by remember { mutableStateOf("🔥") }
    var voteOptionInput by remember { mutableStateOf("1") }
    var isLoading by remember { mutableStateOf(false) }
    var lastResult by remember { mutableStateOf<RchExecutionResult?>(null) }
    var showRawJson by remember { mutableStateOf(false) }

    var toastMessage by remember { mutableStateOf<String?>(null) }
    var toastError by remember { mutableStateOf(false) }

    var cookieCount by remember { mutableIntStateOf(ReactionSaluranEngine.totalCookieCount()) }
    var healthSnapshot by remember { mutableStateOf(ReactionSaluranEngine.getAllHealth()) }
    var tickMs by remember { mutableLongStateOf(System.currentTimeMillis()) }


    fun syncMeta() {
        cookieCount = ReactionSaluranEngine.totalCookieCount()
        healthSnapshot = ReactionSaluranEngine.getAllHealth()
        tickMs = System.currentTimeMillis()
    }

    fun showToast(msg: String, isError: Boolean = false) {
        toastMessage = msg
        toastError = isError
    }

    DisposableEffect(Unit) {
        onDispose {
            ReactionSaluranEngine.clearAllCookies()
            ReactionSaluranEngine.clearReactionOriginsData(context.applicationContext)
        }
    }

    LaunchedEffect(Unit) {
        ReactionSaluranEngine.clearAllCookies()
        ReactionSaluranEngine.clearReactionOriginsData(context.applicationContext)
        scope.launch {
            try { ReactionSaluranEngine.refreshSyraxCooldown() } catch (ce: kotlinx.coroutines.CancellationException) { throw ce } catch (_: Exception) {}
            syncMeta()
        }
        while (true) {
            tickMs = System.currentTimeMillis()
            delay(1_000L)
        }
    }

    val readClipboard: () -> String = {
        runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        }.getOrDefault("")
    }

    val activeHealth = when (selectedProvider) {
        RchProvider.AUTO -> healthSnapshot[RchProvider.API_CLOUD]
        else -> healthSnapshot[selectedProvider]
    }
    val selectedCooldownSec = if (selectedProvider != RchProvider.AUTO) {
        val cd = ((activeHealth?.cooldownUntilMs ?: 0L) - tickMs) / 1000L
        cd.coerceAtLeast(0L)
    } else 0L
    val localCooldownSec = ReactionSaluranEngine.localCooldownRemainingSec(tickMs)
    val effectiveCooldownSec = maxOf(selectedCooldownSec, localCooldownSec)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(pageBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Nav Bar (iOS style)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onBack() }
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Canvas(modifier = Modifier.size(16.dp)) {
                        val path = androidx.compose.ui.graphics.Path().apply {
                            moveTo(size.width * 0.68f, size.height * 0.14f)
                            lineTo(size.width * 0.28f, size.height * 0.50f)
                            lineTo(size.width * 0.68f, size.height * 0.86f)
                        }
                        drawPath(
                            path = path,
                            color = blue,
                            style = Stroke(
                                width = 2.2.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )
                    }
                    Spacer(Modifier.width(2.dp))
                    BasicText(
                        text = "Kembali",
                        style = TextStyle(fontFamily = IosSfPro, color = blue, fontSize = 16.sp)
                    )
                }

                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    BasicText(
                        text = "Reaction Saluran",
                        style = TextStyle(
                            fontFamily = IosSfPro,
                            color = labelPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                BasicText(
                    text = "Reset",
                    style = TextStyle(
                        fontFamily = IosSfPro,
                        color = red,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            ReactionSaluranEngine.clearAllBrowserAndSessionData(context.applicationContext)
                            ReactionSaluranEngine.resetCircuitBreakers()
                            lastResult = null
                            showRawJson = false
                            syncMeta()
                            showToast("Cookie, histori, storage & sesi direset")
                        }
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                )
            }
            IosHairline(isDark, startPadding = 0.dp)

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Mode segmented control: Reaction / Vote
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isDark) Color(0xFF1C1C1E) else Color(0xFFE5E5EA))
                        .padding(3.dp)
                ) {
                    listOf(false to "⚡ Reaction", true to "☑ Vote").forEach { (voteMode, label) ->
                        val active = isVote == voteMode
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(36.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (active) (if (isDark) Color(0xFF3A3A3C) else Color.White) else Color.Transparent)
                                .clickable { isVote = voteMode },
                            contentAlignment = Alignment.Center
                        ) {
                            BasicText(
                                text = label,
                                style = TextStyle(
                                    fontFamily = IosSfPro,
                                    color = if (active) labelPrimary else labelSecondary,
                                    fontSize = 14.sp,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium
                                )
                            )
                        }
                    }
                }

                // Provider selector with live health dots
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BasicText(
                        text = "PROVIDER",
                        style = TextStyle(
                            fontFamily = IosSfPro,
                            color = labelSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        modifier = Modifier.padding(start = 6.dp)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        RchProvider.entries.forEach { p ->
                            val selected = selectedProvider == p
                            val h = healthSnapshot[p]
                            val dotColor = when {
                                p == RchProvider.AUTO -> blue
                                h == null -> labelSecondary
                                h.cooldownUntilMs > tickMs -> orange
                                h.circuitOpenUntilMs > tickMs -> red
                                h.lastStatus == "Aktif" -> green
                                else -> labelSecondary
                            }
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(if (selected) blue else cardBg)
                                    .border(
                                        0.5.dp,
                                        if (selected) blue else IosUiColors.separator(isDark),
                                        RoundedCornerShape(18.dp)
                                    )
                                    .clickable { selectedProvider = p }
                                    .padding(horizontal = 13.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(if (selected) Color.White else dotColor)
                                )
                                BasicText(
                                    text = p.label,
                                    style = TextStyle(
                                        fontFamily = IosSfPro,
                                        color = if (selected) Color.White else labelPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                )
                            }
                        }
                    }

                    // Status ringkas provider
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val quotaText = if (activeHealth?.lastQuotaRemaining != null && activeHealth.lastQuotaLimit != null) {
                            "Kuota ${activeHealth.lastQuotaRemaining}/${activeHealth.lastQuotaLimit}"
                        } else {
                            "Status: ${activeHealth?.lastStatus ?: "Siap"}"
                        }
                        val statusLineText = when {
                            localCooldownSec > 0L -> "Jeda anti-spam: ${localCooldownSec}d"
                            selectedCooldownSec > 0L -> "Cooldown server: ${selectedCooldownSec}d"
                            else -> quotaText
                        }
                        BasicText(
                            text = statusLineText,
                            style = TextStyle(
                                fontFamily = IosSfPro,
                                color = if (effectiveCooldownSec > 0L) orange else labelSecondary,
                                fontSize = 12.sp
                            )
                        )
                        BasicText(
                            text = "Data sesi: $cookieCount (auto)",
                            style = TextStyle(fontFamily = IosSfPro, color = labelSecondary, fontSize = 12.sp)
                        )
                    }
                }

                // Input card
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(cardBg)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BasicText(
                            text = "Link Postingan Saluran",
                            style = TextStyle(
                                fontFamily = IosSfPro,
                                color = labelPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        )
                        BasicText(
                            text = "Tempel",
                            style = TextStyle(
                                fontFamily = IosSfPro,
                                color = blue,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    val pasted = readClipboard().trim()
                                    if (pasted.isNotEmpty()) linkInput = pasted
                                    else showToast("Clipboard kosong", true)
                                }
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(11.dp))
                            .background(fieldBg)
                            .padding(horizontal = 12.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            if (linkInput.isEmpty()) {
                                BasicText(
                                    text = "https://whatsapp.com/channel/.../123",
                                    style = TextStyle(fontFamily = IosSfPro, color = labelSecondary, fontSize = 14.sp)
                                )
                            }
                            BasicTextField(
                                value = linkInput,
                                onValueChange = { linkInput = it },
                                singleLine = true,
                                textStyle = TextStyle(fontFamily = IosSfPro, color = labelPrimary, fontSize = 14.sp),
                                cursorBrush = SolidColor(blue),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (linkInput.isNotEmpty()) {
                            Spacer(Modifier.width(8.dp))
                            BasicText(
                                text = "Hapus",
                                style = TextStyle(fontFamily = IosSfPro, color = labelSecondary, fontSize = 12.sp),
                                modifier = Modifier.clickable { linkInput = "" }
                            )
                        }
                    }

                    IosHairline(isDark, startPadding = 0.dp)

                    if (!isVote) {
                        BasicText(
                            text = if (selectedProvider == RchProvider.SYRAX) "Emoji (maks 5 di Syrax)" else "Emoji (maks 15 di API-Cloud)",
                            style = TextStyle(
                                fontFamily = IosSfPro,
                                color = labelPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(11.dp))
                                .background(fieldBg)
                                .padding(horizontal = 12.dp, vertical = 11.dp)
                        ) {
                            if (emojiInput.isEmpty()) {
                                BasicText(
                                    text = "Contoh: 🔥 ❤️ 👍",
                                    style = TextStyle(fontFamily = IosSfPro, color = labelSecondary, fontSize = 15.sp)
                                )
                            }
                            BasicTextField(
                                value = emojiInput,
                                onValueChange = { emojiInput = it },
                                singleLine = true,
                                textStyle = TextStyle(fontFamily = IosSfPro, color = labelPrimary, fontSize = 16.sp),
                                cursorBrush = SolidColor(blue),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ReactionWhatsAppScript.QUICK_EMOJIS.forEach { em ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(fieldBg)
                                        .clickable {
                                            emojiInput = if (emojiInput.isBlank()) em else "$emojiInput$em"
                                        }
                                        .padding(horizontal = 10.dp, vertical = 7.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    BasicText(text = em, style = TextStyle(fontSize = 18.sp))
                                }
                            }
                        }
                    } else {
                        BasicText(
                            text = "Opsi Vote (Syrax: nomor opsi)",
                            style = TextStyle(
                                fontFamily = IosSfPro,
                                color = labelPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(11.dp))
                                .background(fieldBg)
                                .padding(horizontal = 12.dp, vertical = 11.dp)
                        ) {
                            BasicTextField(
                                value = voteOptionInput,
                                onValueChange = { voteOptionInput = it },
                                singleLine = true,
                                textStyle = TextStyle(fontFamily = IosSfPro, color = labelPrimary, fontSize = 15.sp),
                                cursorBrush = SolidColor(blue),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                }

                // Primary submit button
                val canPress = !isLoading && effectiveCooldownSec == 0L
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (canPress) blue else blue.copy(alpha = 0.45f))
                        .clickable(enabled = canPress) {
                            scope.launch {
                                isLoading = true
                                lastResult = null
                                showRawJson = false
                                val res = ReactionSaluranEngine.execute(
                                    selectedProvider = selectedProvider,
                                    isVote = isVote,
                                    channelUrl = linkInput,
                                    value = if (isVote) voteOptionInput else emojiInput,
                                    context = context.applicationContext
                                )
                                lastResult = res
                                isLoading = false
                                syncMeta()
                                showToast(res.message, !res.success)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (isLoading) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            IosActivityIndicator(color = Color.White, modifier = Modifier.size(18.dp))
                            BasicText(
                                text = "Memproses...",
                                style = TextStyle(fontFamily = IosSfPro, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            )
                        }
                    } else {
                        BasicText(
                            text = when {
                                localCooldownSec > 0L -> "Jeda ${localCooldownSec}d"
                                selectedCooldownSec > 0L -> "Cooldown ${selectedCooldownSec}d"
                                isVote -> "Kirim Vote"
                                else -> "Kirim Reaction"
                            },
                            style = TextStyle(fontFamily = IosSfPro, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        )
                    }
                }


                // Result & Trace Card
                val res = lastResult
                if (res != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(cardBg)
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BasicText(
                                text = if (res.success) "Berhasil" else "Gagal",
                                style = TextStyle(
                                    fontFamily = IosSfPro,
                                    color = if (res.success) green else red,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                            val meta = listOfNotNull(
                                res.providerUsed?.label,
                                res.httpStatus?.let { "HTTP $it" },
                                if (res.latencyMs > 0L) "${res.latencyMs}ms" else null
                            ).joinToString(" • ")
                            BasicText(
                                text = meta,
                                style = TextStyle(fontFamily = IosSfPro, color = labelSecondary, fontSize = 12.sp)
                            )
                        }
                        BasicText(
                            text = res.message,
                            style = TextStyle(fontFamily = IosSfPro, color = labelPrimary, fontSize = 14.sp)
                        )
                        if (res.attempts.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                res.attempts.forEach { line ->
                                    BasicText(
                                        text = "• $line",
                                        style = TextStyle(fontFamily = IosSfPro, color = labelSecondary, fontSize = 12.sp)
                                    )
                                }
                            }
                        }
                        if (res.rawJson.isNotBlank()) {
                            BasicText(
                                text = if (showRawJson) "Sembunyikan JSON" else "Lihat JSON mentah",
                                style = TextStyle(fontFamily = IosSfPro, color = blue, fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                                modifier = Modifier.clickable { showRawJson = !showRawJson }
                            )
                            if (showRawJson) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(fieldBg)
                                        .padding(10.dp)
                                ) {
                                    BasicText(
                                        text = res.rawJson,
                                        style = TextStyle(
                                            fontFamily = FontFamily.Monospace,
                                            color = labelPrimary,
                                            fontSize = 11.sp,
                                            lineHeight = 15.sp
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }


        IosToastBanner(
            message = toastMessage,
            isError = toastError,
            isDark = isDark,
            onDismiss = { toastMessage = null }
        )
    }
}

@Composable
private fun SessionChip(
    label: String,
    accent: Color,
    bg: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        BasicText(
            text = label,
            style = TextStyle(
                fontFamily = IosSfPro,
                color = accent,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        )
    }
}

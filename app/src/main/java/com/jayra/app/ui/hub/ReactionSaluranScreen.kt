package com.jayra.app.ui.hub

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.jayra.app.ui.ios.IosActivityIndicator
import com.jayra.app.ui.ios.IosGlyph
import com.jayra.app.ui.ios.IosGlyphIcon
import com.jayra.app.ui.ios.IosGroupedCard
import com.jayra.app.ui.ios.IosHairline
import com.jayra.app.ui.ios.IosNavBar
import com.jayra.app.ui.ios.IosPrimaryButton
import com.jayra.app.ui.ios.IosSectionHeader
import com.jayra.app.ui.ios.IosSfPro
import com.jayra.app.ui.ios.IosTextField
import com.jayra.app.ui.ios.IosToastBanner
import com.jayra.app.ui.ios.IosUiColors
import com.jayra.app.ui.ios.iosRubberBandOverscroll
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
private fun Modifier.iosPressClickable(
    enabled: Boolean = true,
    pressedAlpha: Float = 0.45f,
    onClick: () -> Unit
): Modifier {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    return this
        .alpha(if (!enabled) 0.45f else if (pressed) pressedAlpha else 1f)
        .clickable(
            enabled = enabled,
            interactionSource = interactionSource,
            indication = null,
            onClick = onClick
        )
}

@Composable
fun ReactionSaluranScreen(
    onBack: () -> Unit,
    @Suppress("UNUSED_PARAMETER") viewModel: ReactionSaluranViewModel = viewModel()
) {
    val isDark = isSystemInDarkTheme()
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()

    val pageBg = IosUiColors.groupedBg(isDark)
    val labelPrimary = IosUiColors.label(isDark)
    val labelSecondary = IosUiColors.secondaryLabel(isDark)
    val fieldBg = IosUiColors.fieldBg(isDark)
    val blue = IosUiColors.blue(isDark)
    val green = IosUiColors.green(isDark)
    val red = IosUiColors.red(isDark)
    val orange = IosUiColors.orange(isDark)

    val selectionColors = remember(blue) {
        TextSelectionColors(
            handleColor = blue,
            backgroundColor = blue.copy(alpha = 0.25f)
        )
    }

    var isVote by remember { mutableStateOf(false) }
    var linkInput by remember { mutableStateOf("") }
    var emojiInput by remember { mutableStateOf("🔥") }
    var voteOptionInput by remember { mutableStateOf("1") }
    var isLoading by remember { mutableStateOf(false) }
    var liveResults by remember { mutableStateOf<List<RchProviderRunResult>>(emptyList()) }
    var lastResult by remember { mutableStateOf<RchExecutionResult?>(null) }
    var showRawJson by remember { mutableStateOf(false) }

    var toastMessage by remember { mutableStateOf<String?>(null) }
    var toastError by remember { mutableStateOf(false) }
    var tickMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    fun showToast(msg: String, isError: Boolean = false) {
        toastMessage = msg
        toastError = isError
    }

    DisposableEffect(Unit) {
        onDispose {
            ReactionSaluranEngine.clearAllCookies()
        }
    }

    LaunchedEffect(Unit) {
        ReactionSaluranEngine.clearAllCookies()
        scope.launch {
            try {
                ReactionSaluranEngine.refreshSyraxCooldown()
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
            }
            tickMs = System.currentTimeMillis()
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

    val localCooldownSec = ReactionSaluranEngine.localCooldownRemainingSec(tickMs)
    val (readyProviders, skippedNow) = ReactionSaluranEngine.providerAvailability(isVote, tickMs)

    CompositionLocalProvider(LocalTextSelectionColors provides selectionColors) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(pageBg)
                .navigationBarsPadding()
                .imePadding()
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                IosNavBar(
                    title = "Reaction Saluran",
                    isDark = isDark,
                    backLabel = "Kembali",
                    onBack = onBack,
                    actionLabel = "Reset",
                    actionEnabled = !isLoading,
                    onAction = {
                        ReactionSaluranEngine.clearAllBrowserAndSessionData(context.applicationContext)
                        ReactionSaluranEngine.resetCircuitBreakers()
                        lastResult = null
                        liveResults = emptyList()
                        showRawJson = false
                        tickMs = System.currentTimeMillis()
                        showToast("Status provider & sesi direset")
                    }
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .iosRubberBandOverscroll()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    // iOS Segmented Control (sliding pill, zero emoji clutter)
                    val trackBg = if (isDark) Color(0xFF1C1C1E) else Color(0xFFE3E3E8)
                    val thumbBg = if (isDark) Color(0xFF3A3A3C) else Color(0xFFFFFFFF)
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(36.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(trackBg)
                            .padding(2.dp)
                    ) {
                        val segmentWidth = maxWidth / 2
                        val pillOffset by animateDpAsState(
                            targetValue = if (isVote) segmentWidth else 0.dp,
                            animationSpec = spring(
                                stiffness = Spring.StiffnessMediumLow,
                                dampingRatio = 0.88f
                            ),
                            label = "rch_segment_pill"
                        )
                        Box(
                            modifier = Modifier
                                .offset(x = pillOffset)
                                .width(segmentWidth)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(7.dp))
                                .background(thumbBg)
                        )
                        Row(modifier = Modifier.fillMaxSize()) {
                            listOf(false to "Reaction", true to "Vote").forEach { (voteMode, label) ->
                                val active = isVote == voteMode
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .iosPressClickable(pressedAlpha = 0.6f) { isVote = voteMode },
                                    contentAlignment = Alignment.Center
                                ) {
                                    BasicText(
                                        text = label,
                                        style = TextStyle(
                                            fontFamily = IosSfPro,
                                            color = if (active) labelPrimary else labelSecondary,
                                            fontSize = 14.sp,
                                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                            letterSpacing = (-0.2).sp
                                        )
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    val statusCaption = when {
                        localCooldownSec > 0L -> "Jeda anti-spam ${localCooldownSec}d"
                        readyProviders.isEmpty() -> "Semua provider sedang offline atau cooldown"
                        skippedNow.isEmpty() -> "${readyProviders.size} provider aktif paralel (${readyProviders.joinToString(", ") { it.label }})"
                        else -> "${readyProviders.size} aktif (${readyProviders.joinToString(", ") { it.label }}) • ${skippedNow.size} dilewati"
                    }
                    BasicText(
                        text = statusCaption,
                        style = TextStyle(
                            fontFamily = IosSfPro,
                            color = when {
                                localCooldownSec > 0L || readyProviders.isEmpty() -> orange
                                else -> labelSecondary
                            },
                            fontSize = 12.sp
                        ),
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )

                    Spacer(Modifier.height(18.dp))

                    // Link Section (iOS Inset Grouped)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IosSectionHeader(text = "Link Postingan", isDark = isDark)
                        BasicText(
                            text = "Tempel",
                            style = TextStyle(
                                fontFamily = IosSfPro,
                                color = blue,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            modifier = Modifier
                                .padding(end = 16.dp, bottom = 6.dp)
                                .iosPressClickable {
                                    val pasted = readClipboard().trim()
                                    if (pasted.isNotEmpty()) linkInput = pasted
                                    else showToast("Clipboard kosong", true)
                                }
                        )
                    }
                    IosGroupedCard(isDark = isDark) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IosTextField(
                                value = linkInput,
                                onValueChange = { linkInput = it },
                                placeholder = "https://whatsapp.com/channel/.../123",
                                isDark = isDark,
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Uri,
                                    imeAction = ImeAction.Next
                                )
                            )
                            if (linkInput.isNotEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .padding(end = 12.dp)
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(labelSecondary.copy(alpha = 0.28f))
                                        .iosPressClickable { linkInput = "" },
                                    contentAlignment = Alignment.Center
                                ) {
                                    IosGlyphIcon(
                                        glyph = IosGlyph.CLOSE,
                                        tint = if (isDark) Color(0xFF1C1C1E) else Color.White,
                                        modifier = Modifier.size(9.dp),
                                        strokeWidth = 2.dp
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(18.dp))

                    // Value Section (Emoji or Vote)
                    if (!isVote) {
                        IosSectionHeader(text = "Emoji", isDark = isDark)
                        IosGroupedCard(isDark = isDark) {
                            IosTextField(
                                value = emojiInput,
                                onValueChange = { emojiInput = it },
                                placeholder = "Contoh: 🔥 ❤️ 👍",
                                isDark = isDark,
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done)
                            )
                            IosHairline(isDark = isDark, startPadding = 16.dp)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                ReactionWhatsAppScript.QUICK_EMOJIS.forEach { em ->
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(fieldBg)
                                            .iosPressClickable(pressedAlpha = 0.5f) {
                                                if (ReactionWhatsAppScript.extractEmojis(emojiInput).size >= 15) {
                                                    showToast("Maksimal 15 emoji", true)
                                                } else {
                                                    emojiInput = if (emojiInput.isBlank()) em else "$emojiInput$em"
                                                }
                                            }
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        BasicText(text = em, style = TextStyle(fontSize = 19.sp))
                                    }
                                }
                            }
                        }
                    } else {
                        IosSectionHeader(text = "Opsi Vote", isDark = isDark)
                        IosGroupedCard(isDark = isDark) {
                            IosTextField(
                                value = voteOptionInput,
                                onValueChange = { voteOptionInput = it },
                                placeholder = "1, 2, a, b, atau teks opsi",
                                isDark = isDark,
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done)
                            )
                            IosHairline(isDark = isDark, startPadding = 16.dp)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf("1" to "1 (A)", "2" to "2 (B)", "3" to "3", "4" to "4").forEach { (value, label) ->
                                    val selected = voteOptionInput.trim().equals(value, ignoreCase = true)
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(34.dp)
                                            .clip(RoundedCornerShape(9.dp))
                                            .background(if (selected) blue else fieldBg)
                                            .iosPressClickable { voteOptionInput = value },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        BasicText(
                                            text = label,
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
                        }
                        BasicText(
                            text = "Syrax: nomor opsi • Nafzzx: teks opsi • Shiroko: a/b (otomatis 1→a, 2→b).",
                            style = TextStyle(
                                fontFamily = IosSfPro,
                                color = labelSecondary,
                                fontSize = 12.sp
                            ),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                    }

                    Spacer(Modifier.height(20.dp))

                    // Primary iOS Button (1-click parallel across ready providers)
                    IosPrimaryButton(
                        text = when {
                            localCooldownSec > 0L -> "Jeda ${localCooldownSec}d"
                            readyProviders.isEmpty() -> "Provider Belum Siap"
                            isVote -> "Kirim Vote"
                            else -> "Kirim Reaction"
                        },
                        isDark = isDark,
                        enabled = !isLoading && localCooldownSec == 0L,
                        loading = isLoading,
                        onClick = {
                            focusManager.clearFocus()
                            scope.launch {
                                isLoading = true
                                lastResult = null
                                liveResults = emptyList()
                                showRawJson = false
                                try {
                                    val res = ReactionSaluranEngine.execute(
                                        selectedProvider = RchProvider.AUTO,
                                        isVote = isVote,
                                        channelUrl = linkInput,
                                        value = if (isVote) voteOptionInput else emojiInput,
                                        context = context.applicationContext,
                                        onProviderUpdate = { item ->
                                            scope.launch {
                                                liveResults = liveResults.filterNot { it.provider == item.provider } + item
                                            }
                                        }
                                    )
                                    lastResult = res
                                    liveResults = emptyList()
                                    tickMs = System.currentTimeMillis()
                                    showToast(res.message, !res.success)
                                } catch (ce: CancellationException) {
                                    throw ce
                                } finally {
                                    isLoading = false
                                }
                            }
                        }
                    )

                    // Progressive Results while loading
                    val displayRows = if (isLoading && liveResults.isNotEmpty()) liveResults else lastResult?.providerResults.orEmpty()
                    val res = lastResult

                    if (isLoading || res != null) {
                        Spacer(Modifier.height(22.dp))
                        IosSectionHeader(text = "Hasil", isDark = isDark)
                        IosGroupedCard(isDark = isDark) {
                            if (isLoading) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    IosActivityIndicator(color = labelSecondary, modifier = Modifier.size(16.dp))
                                    BasicText(
                                        text = "Mengirim ke ${readyProviders.size} provider aktif...",
                                        style = TextStyle(
                                            fontFamily = IosSfPro,
                                            color = labelSecondary,
                                            fontSize = 14.sp
                                        )
                                    )
                                }
                            } else if (res != null) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            IosGlyphIcon(
                                                glyph = if (res.success) IosGlyph.CHECK else IosGlyph.WARNING,
                                                tint = if (res.success) green else red,
                                                modifier = Modifier.size(14.dp),
                                                strokeWidth = 2.1.dp
                                            )
                                            BasicText(
                                                text = if (res.success) "Berhasil" else "Gagal",
                                                style = TextStyle(
                                                    fontFamily = IosSfPro,
                                                    color = if (res.success) green else red,
                                                    fontSize = 15.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            )
                                        }
                                        val okCount = res.providerResults.count { it.success }
                                        val totalCount = res.providerResults.size
                                        val meta = listOfNotNull(
                                            if (totalCount > 0) "$okCount/$totalCount aktif" else null,
                                            if (res.latencyMs > 0L) "${res.latencyMs}ms" else null
                                        ).joinToString(" • ")
                                        if (meta.isNotEmpty()) {
                                            BasicText(
                                                text = meta,
                                                style = TextStyle(
                                                    fontFamily = IosSfPro,
                                                    color = labelSecondary,
                                                    fontSize = 12.sp
                                                )
                                            )
                                        }
                                    }
                                    BasicText(
                                        text = res.message,
                                        style = TextStyle(
                                            fontFamily = IosSfPro,
                                            color = labelPrimary,
                                            fontSize = 14.sp
                                        )
                                    )
                                }
                            }

                            displayRows.forEach { item ->
                                IosHairline(isDark = isDark, startPadding = 16.dp)
                                val dotColor = when {
                                    item.success -> green
                                    item.httpStatus == 429 -> orange
                                    else -> red
                                }
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(7.dp)
                                                    .clip(CircleShape)
                                                    .background(dotColor)
                                            )
                                            BasicText(
                                                text = item.provider.label,
                                                style = TextStyle(
                                                    fontFamily = IosSfPro,
                                                    color = labelPrimary,
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            )
                                        }
                                        val rowMeta = listOfNotNull(
                                            item.httpStatus?.let { "HTTP $it" },
                                            if (item.quotaRemaining != null && item.quotaLimit != null) {
                                                "Kuota ${item.quotaRemaining}/${item.quotaLimit}"
                                            } else if (item.quotaRemaining != null) {
                                                "Sisa ${item.quotaRemaining}"
                                            } else null,
                                            "${item.latencyMs}ms"
                                        ).joinToString(" • ")
                                        BasicText(
                                            text = rowMeta,
                                            style = TextStyle(
                                                fontFamily = IosSfPro,
                                                color = labelSecondary,
                                                fontSize = 11.sp
                                            )
                                        )
                                    }
                                    BasicText(
                                        text = item.message,
                                        style = TextStyle(
                                            fontFamily = IosSfPro,
                                            color = labelSecondary,
                                            fontSize = 13.sp
                                        )
                                    )
                                }
                            }

                            if (!isLoading && res != null && res.rawJson.isNotBlank()) {
                                IosHairline(isDark = isDark, startPadding = 16.dp)
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .iosPressClickable { showRawJson = !showRawJson }
                                        .padding(horizontal = 16.dp, vertical = 11.dp)
                                ) {
                                    BasicText(
                                        text = if (showRawJson) "Sembunyikan JSON" else "Lihat JSON mentah",
                                        style = TextStyle(
                                            fontFamily = IosSfPro,
                                            color = blue,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    )
                                }
                                if (showRawJson) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 16.dp, end = 16.dp, bottom = 14.dp)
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

                        val skippedFooter = if (isLoading) skippedNow else res?.skippedProviders.orEmpty()
                        if (skippedFooter.isNotEmpty()) {
                            BasicText(
                                text = "Dilewati otomatis: " + skippedFooter.joinToString(" • ") { "${it.provider.label} (${it.reason})" },
                                style = TextStyle(
                                    fontFamily = IosSfPro,
                                    color = labelSecondary,
                                    fontSize = 12.sp
                                ),
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(24.dp))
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
}

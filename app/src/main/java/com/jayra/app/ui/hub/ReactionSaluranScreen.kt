package com.jayra.app.ui.hub

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.border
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.jayra.app.ui.ios.IosActivityIndicator
import com.jayra.app.ui.ios.IosColors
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
import kotlinx.coroutines.delay

@Composable
private fun Modifier.iosNoRippleClick(
    enabled: Boolean = true,
    pressedAlpha: Float = 0.45f,
    onClick: () -> Unit
): Modifier {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    return this
        .alpha(if (!enabled) 0.45f else if (pressed) pressedAlpha else 1f)
        .clickable(enabled = enabled, interactionSource = src, indication = null, onClick = onClick)
}

@Composable
private fun ReactionCard(
    isDark: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(if (isDark) Color(0xFF1C1C1E) else Color(0xFFFFFFFF))
            .border(0.5.dp, if (isDark) Color(0xFF3A3A3C) else Color(0xFFC6C6C8), RoundedCornerShape(22.dp)),
        content = content
    )
}

@Composable
private fun ReactionHairline(isDark: Boolean, startPadding: Dp = 16.dp) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = startPadding)
            .height(0.5.dp)
            .background(Color(0xFF3A3A3C))
    )
}

@Composable
private fun ReactionPillButton(
    text: String,
    isDark: Boolean,
    enabled: Boolean = true,
    loading: Boolean = false,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val bg = if (enabled) (if (pressed) Color(0xFF0A84FF).copy(alpha = 0.82f) else Color(0xFF0A84FF)) else Color(0xFF2C2C2E)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .clip(RoundedCornerShape(25.dp))
            .background(bg)
            .alpha(if (enabled || loading) 1f else 0.75f)
            .clickable(enabled = enabled && !loading, interactionSource = interactionSource, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (loading) {
            IosActivityIndicator(color = Color.White, modifier = Modifier.size(20.dp))
        } else {
            BasicText(
                text = text,
                style = TextStyle(
                    fontFamily = IosSfPro,
                    color = if (enabled) Color.White else IosUiColors.secondaryLabel(isDark),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold
                )
            )
        }
    }
}

@Composable
fun ReactionSaluranScreen(
    onBack: () -> Unit,
    viewModel: ReactionSaluranViewModel = viewModel()
) {
    val isDark = IosColors.isDark
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current

    val pageBg = IosUiColors.groupedBg(isDark)
    val labelPrimary = IosUiColors.label(isDark)
    val labelSecondary = IosUiColors.secondaryLabel(isDark)
    val fieldBg = IosUiColors.fieldBg(isDark)
    val blue = IosUiColors.blue(isDark)
    val green = IosUiColors.green(isDark)
    val red = IosUiColors.red(isDark)
    val orange = IosUiColors.orange(isDark)

    val linkInput by viewModel.linkInput.collectAsState()
    val emojiInput by viewModel.emojiInput.collectAsState()
    val isSubmitting by viewModel.isSubmitting.collectAsState()
    val quota by viewModel.quotaState.collectAsState()
    val profile by viewModel.userProfile.collectAsState()
    val lastResult by viewModel.lastResult.collectAsState()
    val cooldownUntilMs by viewModel.cooldownUntilMs.collectAsState()
    val toastEvent by viewModel.toastEvent.collectAsState()

    var showRawJson by remember { mutableStateOf(false) }
    var tickMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val emojiCount = remember(emojiInput) { ReactionWhatsAppScript.extractEmojis(emojiInput).size }
    val cooldownSec = if (cooldownUntilMs > tickMs) ((cooldownUntilMs - tickMs) + 999L) / 1000L else 0L

    LaunchedEffect(Unit) { viewModel.initSession(context) }
    DisposableEffect(Unit) { onDispose { ReactionWhatsAppScript.clearCookies() } }
    LaunchedEffect(cooldownUntilMs) {
        tickMs = System.currentTimeMillis()
        while (cooldownUntilMs > System.currentTimeMillis()) {
            delay(500L)
            tickMs = System.currentTimeMillis()
        }
    }

    val readClipboard: () -> String = {
        runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        }.getOrDefault("")
    }

    val statusColor = when (quota.statusLabel) {
        "Aktif" -> green
        "Cooldown", "Kuota habis" -> orange
        "Gangguan" -> red
        else -> labelSecondary
    }
    val quotaDisplay = when {
        quota.remaining != null && quota.limit != null -> "${quota.remaining} / ${quota.limit}"
        quota.remaining != null -> "${quota.remaining} tersisa"
        else -> "Belum ada data"
    }
    val selectionColors = remember(blue) {
        TextSelectionColors(handleColor = blue, backgroundColor = blue.copy(alpha = 0.25f))
    }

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
                    actionEnabled = !isSubmitting,
                    onAction = {
                        showRawJson = false
                        viewModel.resetSession(context)
                    }
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .iosRubberBandOverscroll()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    // Profil Aktif
                    IosSectionHeader(text = "Profil Aktif", isDark = isDark)
                    ReactionCard(isDark = isDark) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(blue.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                BasicText(
                                    text = profile.initials,
                                    style = TextStyle(
                                        fontFamily = IosSfPro,
                                        color = blue,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                BasicText(
                                    text = profile.displayName,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = TextStyle(
                                        fontFamily = IosSfPro,
                                        color = labelPrimary,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = (-0.2).sp
                                    )
                                )
                                BasicText(
                                    text = profile.subtitle,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = TextStyle(fontFamily = IosSfPro, color = labelSecondary, fontSize = 13.sp)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background((if (profile.isSignedIn) green else labelSecondary).copy(alpha = 0.14f))
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                BasicText(
                                    text = if (profile.isSignedIn) "Terhubung" else "Lokal",
                                    style = TextStyle(
                                        fontFamily = IosSfPro,
                                        color = if (profile.isSignedIn) green else labelSecondary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(18.dp))

                    // Status & Kuota Live Server (API-Cloud)
                    IosSectionHeader(text = "Server API-Cloud", isDark = isDark)
                    ReactionCard(isDark = isDark) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 11.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                BasicText(
                                    text = "api-cloud.my.id",
                                    style = TextStyle(
                                        fontFamily = IosSfPro,
                                        color = labelPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                )
                                BasicText(
                                    text = "/tools/rchv2",
                                    style = TextStyle(fontFamily = FontFamily.Monospace, color = labelSecondary, fontSize = 12.sp)
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(Modifier.size(7.dp).clip(CircleShape).background(statusColor))
                                BasicText(
                                    text = quota.statusLabel,
                                    style = TextStyle(
                                        fontFamily = IosSfPro,
                                        color = statusColor,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                )
                            }
                        }
                        ReactionHairline(isDark = isDark, startPadding = 16.dp)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 11.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                BasicText("Sisa Kuota", style = TextStyle(fontFamily = IosSfPro, color = labelSecondary, fontSize = 14.sp))
                                BasicText(
                                    text = quotaDisplay,
                                    style = TextStyle(fontFamily = IosSfPro, color = labelPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                )
                            }
                            if (quota.remaining != null && quota.limit != null && quota.limit!! > 0) {
                                val frac = (quota.remaining!!.toFloat() / quota.limit!!.toFloat()).coerceIn(0f, 1f)
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(fieldBg)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(frac)
                                            .fillMaxHeight()
                                            .clip(RoundedCornerShape(3.dp))
                                            .background(if (frac <= 0.15f) orange else blue)
                                    )
                                }
                            }
                            if (!quota.resetAt.isNullOrBlank()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    BasicText("Reset", style = TextStyle(fontFamily = IosSfPro, color = labelSecondary, fontSize = 13.sp))
                                    BasicText(quota.resetAt!!, style = TextStyle(fontFamily = IosSfPro, color = labelPrimary, fontSize = 13.sp))
                                }
                            }
                        }
                    }
                    BasicText(
                        text = if (quota.lastSyncedAtMs == 0L) {
                            "Kuota diperbarui otomatis dari respons server setelah permintaan pertama."
                        } else {
                            val meta = listOfNotNull(
                                quota.lastHttpStatus?.let { "HTTP $it" },
                                if (quota.lastLatencyMs > 0L) "${quota.lastLatencyMs}ms" else null
                            ).joinToString(" | ")
                            if (meta.isNotEmpty()) "Sinkronisasi terakhir: $meta" else "Kuota diambil dari respons server API-Cloud."
                        },
                        style = TextStyle(fontFamily = IosSfPro, color = labelSecondary, fontSize = 12.sp),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )

                    Spacer(Modifier.height(14.dp))

                    // Link Postingan
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IosSectionHeader(text = "Link Postingan", isDark = isDark)
                        BasicText(
                            text = "Tempel",
                            style = TextStyle(fontFamily = IosSfPro, color = blue, fontSize = 13.sp, fontWeight = FontWeight.Medium),
                            modifier = Modifier
                                .padding(end = 16.dp, bottom = 6.dp)
                                .iosNoRippleClick {
                                    val pasted = readClipboard().trim()
                                    if (pasted.isNotEmpty()) viewModel.onLinkChange(pasted)
                                    else viewModel.showToast("Clipboard kosong", true)
                                }
                        )
                    }
                    ReactionCard(isDark = isDark) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            IosTextField(
                                value = linkInput,
                                onValueChange = viewModel::onLinkChange,
                                placeholder = "https://whatsapp.com/channel/.../123",
                                isDark = isDark,
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next)
                            )
                            if (linkInput.isNotEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .padding(end = 12.dp)
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(labelSecondary.copy(alpha = 0.28f))
                                        .iosNoRippleClick { viewModel.onLinkChange("") },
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

                    // Emoji Reaksi
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IosSectionHeader(text = "Emoji Reaksi", isDark = isDark)
                        BasicText(
                            text = "$emojiCount/15",
                            style = TextStyle(
                                fontFamily = IosSfPro,
                                color = if (emojiCount > 15) red else labelSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            modifier = Modifier.padding(end = 16.dp, bottom = 6.dp)
                        )
                    }
                    ReactionCard(isDark = isDark) {
                        IosTextField(
                            value = emojiInput,
                            onValueChange = viewModel::onEmojiChange,
                            placeholder = "Ketik atau tempel emoji reaksi (maks. 15)",
                            isDark = isDark,
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done)
                        )
                    }

                    Spacer(Modifier.height(20.dp))

                    ReactionPillButton(
                        text = when {
                            cooldownSec > 0L -> "Jeda ${cooldownSec}d"
                            quota.remaining == 0 -> "Kuota Habis"
                            else -> "Kirim Reaction"
                        },
                        isDark = isDark,
                        enabled = !isSubmitting && cooldownSec == 0L,
                        loading = isSubmitting,
                        onClick = {
                            focusManager.clearFocus()
                            showRawJson = false
                            viewModel.submitReaction(context)
                        }
                    )

                    if (isSubmitting || lastResult != null) {
                        Spacer(Modifier.height(22.dp))
                        IosSectionHeader(text = "Hasil", isDark = isDark)
                        ReactionCard(isDark = isDark) {
                            if (isSubmitting) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    IosActivityIndicator(color = labelSecondary, modifier = Modifier.size(16.dp))
                                    BasicText("Mengirim ke API-Cloud...", style = TextStyle(fontFamily = IosSfPro, color = labelSecondary, fontSize = 14.sp))
                                }
                            } else {
                                val res = lastResult!!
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
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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
                                        val meta = listOfNotNull(
                                            res.httpStatus?.let { "HTTP $it" },
                                            if (res.latencyMs > 0L) "${res.latencyMs}ms" else null
                                        ).joinToString(" | ")
                                        if (meta.isNotEmpty()) {
                                            BasicText(meta, style = TextStyle(fontFamily = IosSfPro, color = labelSecondary, fontSize = 12.sp))
                                        }
                                    }
                                    BasicText(res.message, style = TextStyle(fontFamily = IosSfPro, color = labelPrimary, fontSize = 14.sp))
                                }
                                if (res.rawJson.isNotBlank()) {
                                    ReactionHairline(isDark = isDark, startPadding = 16.dp)
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .iosNoRippleClick { showRawJson = !showRawJson }
                                            .padding(horizontal = 16.dp, vertical = 11.dp)
                                    ) {
                                        BasicText(
                                            text = if (showRawJson) "Sembunyikan JSON" else "Lihat JSON mentah",
                                            style = TextStyle(fontFamily = IosSfPro, color = blue, fontSize = 14.sp, fontWeight = FontWeight.Medium)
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
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }

            IosToastBanner(
                message = toastEvent?.first,
                isError = toastEvent?.second ?: false,
                isDark = isDark,
                onDismiss = viewModel::consumeToast
            )
        }
    }
}

package com.jayra.app.ui.chatroom

import com.jayra.app.security.EncryptedMediaHelper
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jayra.app.ui.ios.IosSfPro

private enum class IosAttachIcon {
    MEDIA, DOCUMENT, AUDIO, VOICE, POLL, CHECKLIST, CONTACT
}

private data class IosAttachItem(
    val icon: IosAttachIcon,
    val badgeColor: Color,
    val label: String,
    val subtitle: String? = null,
    val action: () -> Unit
)

@Composable
fun IosAttachmentSheet(
    visible: Boolean,
    isDark: Boolean,
    onDismiss: () -> Unit,
    onPickMedia: () -> Unit,
    onPickDocument: () -> Unit,
    onPickAudio: () -> Unit,
    onVoiceNote: () -> Unit,
    onPoll: () -> Unit,
    onChecklist: () -> Unit,
    onContact: () -> Unit
) {
    val items = remember(
        onPickMedia, onPickDocument, onPickAudio,
        onVoiceNote, onPoll, onChecklist, onContact
    ) {
        listOf(
            IosAttachItem(IosAttachIcon.MEDIA, Color(0xFF0A84FF), "Foto & Video", "Maks " + EncryptedMediaHelper.formatFileSize(EncryptedMediaHelper.maxBytesForType("image")) + " foto • " + EncryptedMediaHelper.formatFileSize(EncryptedMediaHelper.maxBytesForType("video")) + " video", onPickMedia),
            IosAttachItem(IosAttachIcon.DOCUMENT, Color(0xFF5E5CE6), "Dokumen", "PDF, ZIP, APK, dll. • Maks " + EncryptedMediaHelper.formatFileSize(EncryptedMediaHelper.maxBytesForType("file")), onPickDocument),
            IosAttachItem(IosAttachIcon.AUDIO, Color(0xFFFF375F), "Audio & Musik", "MP3, M4A, WAV • Maks " + EncryptedMediaHelper.formatFileSize(EncryptedMediaHelper.maxBytesForType("audio")), onPickAudio),
            IosAttachItem(IosAttachIcon.VOICE, Color(0xFFFF9F0A), "Pesan Suara (VN)", null, onVoiceNote),
            IosAttachItem(IosAttachIcon.POLL, Color(0xFF32ADE6), "Poling", null, onPoll),
            IosAttachItem(IosAttachIcon.CHECKLIST, Color(0xFFBF5AF2), "Tugas", null, onChecklist),
            IosAttachItem(IosAttachIcon.CONTACT, Color(0xFF8E8E93), "Kontak", null, onContact)
        )
    }

    val cardBg = if (isDark) Color(0xFF1C1C1E) else Color(0xFFF9F9FB)
    val cancelPressedBg = if (isDark) Color(0xFF2C2C2E) else Color(0xFFE5E5EA)
    val hairline = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.08f)
    val dividerColor = if (isDark) Color(0xFF38383A) else Color(0xFFC6C6C8)

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = tween(180)),
        exit = fadeOut(animationSpec = tween(150))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = if (isDark) 0.58f else 0.42f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
                .navigationBarsPadding()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            Column(
                modifier = with(this@AnimatedVisibility) {
                    Modifier
                        .fillMaxWidth()
                        .animateEnterExit(
                            enter = slideInVertically(animationSpec = tween(240)) { it },
                            exit = slideOutVertically(animationSpec = tween(160)) { it }
                        )
                },
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .clip(RoundedCornerShape(14.dp))
                        .background(cardBg)
                        .border(0.5.dp, hairline, RoundedCornerShape(14.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                        .verticalScroll(rememberScrollState())
                ) {
                    items.forEachIndexed { idx, item ->
                        IosAttachmentRow(
                            item = item,
                            isDark = isDark,
                            onClick = {
                                onDismiss()
                                item.action()
                            }
                        )
                        if (idx < items.lastIndex) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 60.dp)
                                    .height(0.5.dp)
                                    .background(dividerColor)
                            )
                        }
                    }
                }

                val cancelInteraction = remember { MutableInteractionSource() }
                val cancelPressed by cancelInteraction.collectIsPressedAsState()
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (cancelPressed) cancelPressedBg else cardBg)
                        .border(0.5.dp, hairline, RoundedCornerShape(14.dp))
                        .clickable(
                            interactionSource = cancelInteraction,
                            indication = null,
                            onClick = onDismiss
                        )
                        .padding(vertical = 15.dp),
                    contentAlignment = Alignment.Center
                ) {
                    BasicText(
                        text = "Batal",
                        style = TextStyle(
                            fontFamily = IosSfPro,
                            color = Color(0xFF0A84FF),
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.4).sp
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun IosAttachmentRow(
    item: IosAttachItem,
    isDark: Boolean,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val rowBg = if (pressed) {
        if (isDark) Color(0xFF2C2C2E) else Color(0xFFE5E5EA)
    } else {
        Color.Transparent
    }
    val titleColor = if (isDark) Color.White else Color.Black
    val subColor = if (isDark) Color(0xFF8E8E93) else Color(0xFF6E6E73)
    val chevronColor = if (isDark) Color(0xFF48484A) else Color(0xFFC7C7CC)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBg)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(item.badgeColor),
            contentAlignment = Alignment.Center
        ) {
            IosAttachGlyph(
                icon = item.icon,
                tint = Color.White,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                text = item.label,
                style = TextStyle(
                    fontFamily = IosSfPro,
                    color = titleColor,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = (-0.3).sp
                ),
                maxLines = 1
            )
            if (!item.subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(1.dp))
                BasicText(
                    text = item.subtitle,
                    style = TextStyle(
                        fontFamily = IosSfPro,
                        color = subColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Normal,
                        letterSpacing = (-0.1).sp
                    ),
                    maxLines = 1
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Canvas(modifier = Modifier.size(width = 7.dp, height = 12.dp)) {
            val path = Path().apply {
                moveTo(0f, 0f)
                lineTo(size.width, size.height / 2f)
                lineTo(0f, size.height)
            }
            drawPath(
                path = path,
                color = chevronColor,
                style = Stroke(
                    width = 1.6.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }
    }
}

@Composable
private fun IosAttachGlyph(
    icon: IosAttachIcon,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = 1.55.dp.toPx()
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)

        when (icon) {
            IosAttachIcon.MEDIA -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.08f, h * 0.16f),
                    size = Size(w * 0.84f, h * 0.68f),
                    cornerRadius = CornerRadius(w * 0.14f, w * 0.14f),
                    style = stroke
                )
                drawCircle(
                    color = tint,
                    radius = w * 0.085f,
                    center = Offset(w * 0.34f, h * 0.38f)
                )
                val hills = Path().apply {
                    moveTo(w * 0.16f, h * 0.72f)
                    lineTo(w * 0.42f, h * 0.48f)
                    lineTo(w * 0.60f, h * 0.64f)
                    lineTo(w * 0.74f, h * 0.50f)
                    lineTo(w * 0.86f, h * 0.72f)
                }
                drawPath(path = hills, color = tint, style = stroke)
            }

            IosAttachIcon.DOCUMENT -> {
                val doc = Path().apply {
                    moveTo(w * 0.22f, h * 0.10f)
                    lineTo(w * 0.60f, h * 0.10f)
                    lineTo(w * 0.80f, h * 0.30f)
                    lineTo(w * 0.80f, h * 0.90f)
                    lineTo(w * 0.22f, h * 0.90f)
                    close()
                }
                drawPath(path = doc, color = tint, style = stroke)
                drawLine(tint, Offset(w * 0.34f, h * 0.52f), Offset(w * 0.68f, h * 0.52f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.34f, h * 0.70f), Offset(w * 0.60f, h * 0.70f), sw, StrokeCap.Round)
            }

            IosAttachIcon.AUDIO -> {
                drawCircle(tint, radius = w * 0.11f, center = Offset(w * 0.28f, h * 0.76f))
                drawCircle(tint, radius = w * 0.11f, center = Offset(w * 0.74f, h * 0.68f))
                drawLine(tint, Offset(w * 0.38f, h * 0.74f), Offset(w * 0.38f, h * 0.22f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.84f, h * 0.66f), Offset(w * 0.84f, h * 0.14f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.38f, h * 0.22f), Offset(w * 0.84f, h * 0.14f), sw * 1.15f, StrokeCap.Round)
            }

            IosAttachIcon.VOICE -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.34f, h * 0.10f),
                    size = Size(w * 0.32f, h * 0.48f),
                    cornerRadius = CornerRadius(w * 0.16f, w * 0.16f),
                    style = stroke
                )
                drawArc(
                    color = tint,
                    startAngle = 0f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(w * 0.22f, h * 0.26f),
                    size = Size(w * 0.56f, h * 0.44f),
                    style = stroke
                )
                drawLine(tint, Offset(w * 0.50f, h * 0.70f), Offset(w * 0.50f, h * 0.88f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.34f, h * 0.88f), Offset(w * 0.66f, h * 0.88f), sw, StrokeCap.Round)
            }

            IosAttachIcon.POLL -> {
                drawLine(tint, Offset(w * 0.16f, h * 0.28f), Offset(w * 0.56f, h * 0.28f), sw * 1.25f, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.16f, h * 0.52f), Offset(w * 0.84f, h * 0.52f), sw * 1.25f, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.16f, h * 0.76f), Offset(w * 0.70f, h * 0.76f), sw * 1.25f, StrokeCap.Round)
            }

            IosAttachIcon.CHECKLIST -> {
                val c1 = Path().apply {
                    moveTo(w * 0.14f, h * 0.34f)
                    lineTo(w * 0.24f, h * 0.44f)
                    lineTo(w * 0.38f, h * 0.26f)
                }
                val c2 = Path().apply {
                    moveTo(w * 0.14f, h * 0.68f)
                    lineTo(w * 0.24f, h * 0.78f)
                    lineTo(w * 0.38f, h * 0.60f)
                }
                drawPath(c1, tint, style = stroke)
                drawPath(c2, tint, style = stroke)
                drawLine(tint, Offset(w * 0.50f, h * 0.36f), Offset(w * 0.86f, h * 0.36f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.50f, h * 0.70f), Offset(w * 0.86f, h * 0.70f), sw, StrokeCap.Round)
            }

            IosAttachIcon.CONTACT -> {
                drawCircle(
                    color = tint,
                    radius = w * 0.19f,
                    center = Offset(w * 0.50f, h * 0.32f),
                    style = stroke
                )
                drawArc(
                    color = tint,
                    startAngle = 195f,
                    sweepAngle = 150f,
                    useCenter = false,
                    topLeft = Offset(w * 0.14f, h * 0.56f),
                    size = Size(w * 0.72f, h * 0.58f),
                    style = stroke
                )
            }
        }
    }
}

@Composable
fun IosUploadOverlay(
    visible: Boolean,
    isDark: Boolean,
    statusText: String = "Mengenkripsi & mengirim...",
    progressPercent: Int = -1,
    onCancel: (() -> Unit)? = null
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = tween(150)),
        exit = fadeOut(animationSpec = tween(150))
    ) {
        val pulseTransition = rememberInfiniteTransition(label = "upload_pulse")
        val dotAlpha by pulseTransition.animateFloat(
            initialValue = 0.35f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(600),
                repeatMode = RepeatMode.Reverse
            ),
            label = "dot_alpha"
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(top = 64.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(if (isDark) Color(0xE61C1C1E) else Color(0xE6FFFFFF))
                    .border(
                        0.5.dp,
                        if (isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.08f),
                        RoundedCornerShape(20.dp)
                    )
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .alpha(dotAlpha)
                        .clip(CircleShape)
                        .background(Color(0xFF0A84FF))
                )
                Column(horizontalAlignment = Alignment.Start) {
                    BasicText(
                        text = if (progressPercent in 0..100) "$statusText • $progressPercent%" else statusText,
                        style = TextStyle(
                            fontFamily = IosSfPro,
                            color = if (isDark) Color.White else Color.Black,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = (-0.2).sp
                        )
                    )
                    if (progressPercent in 0..100) {
                        Spacer(modifier = Modifier.height(5.dp))
                        Box(
                            modifier = Modifier
                                .width(170.dp)
                                .height(3.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(if (isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.10f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(progressPercent / 100f)
                                    .height(3.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(Color(0xFF0A84FF))
                            )
                        }
                    }
                }
                if (onCancel != null) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(if (isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.08f))
                            .clickable(
                                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                indication = null,
                                onClick = onCancel
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        BasicText(
                            text = "×",
                            style = TextStyle(
                                color = if (isDark) Color.White else Color.Black,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                }
            }
        }
    }
}

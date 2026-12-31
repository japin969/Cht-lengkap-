package com.jayra.app.ui.chatroom

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import com.jayra.app.ui.ios.IosGlyph
import com.jayra.app.ui.ios.IosGlyphIcon
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jayra.app.model.RichTextEditorConfig
import com.jayra.app.model.RichTextFormatOption
import com.jayra.app.model.RichTextFormatType
import com.jayra.app.ui.ios.IosColors
import com.jayra.app.ui.ios.IosDivider
import com.jayra.app.ui.ios.IosIcon
import com.jayra.app.ui.ios.IosSymbols
import com.jayra.app.ui.ios.IosText
import com.jayra.app.ui.theme.JayraInputDark
import com.jayra.app.ui.theme.JayraInputLight
import com.jayra.app.ui.theme.JayraTheme
import com.jayra.app.ui.theme.SFProFontFamily
import com.jayra.app.ui.theme.iosBounceClickable
import com.jayra.app.util.MarkdownParser
import io.github.alexzhirkevich.cupertino.icons.CupertinoIcons
import io.github.alexzhirkevich.cupertino.icons.outlined.*

@Composable
fun RichTextFormattingToolbar(
    formatOptions: List<RichTextFormatOption>,
    onFormatClick: (RichTextFormatOption) -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    val chipBg = if (IosColors.isDark) Color(0xFF1C1C1E) else Color(0x14767680)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(scrollState)
            .padding(horizontal = 12.dp, vertical = 5.dp)
            .testTag("rich_text_toolbar"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        formatOptions.forEach { option ->
            val iconVector = iconForFormatType(option.type)
            val tag = "format_btn_${option.type.name.lowercase()}"

            Box(
                modifier = Modifier
                    .size(width = 44.dp, height = 34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(chipBg)
                    .iosBounceClickable(scaleDown = 0.90f) { onFormatClick(option) }
                    .testTag(tag),
                contentAlignment = Alignment.Center
            ) {
                IosIcon(
                    imageVector = iconVector,
                    contentDescription = option.label,
                    tint = IosColors.label,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
fun RichTextEditor(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    onFormatSelected: (RichTextFormatOption) -> Unit = { option ->
        onValueChange(MarkdownParser.applyFormatting(value, option))
    },
    onSend: () -> Unit,
    onAttachClick: () -> Unit = {},
    onAiClick: () -> Unit = {},
    showVoiceButton: Boolean = false,
    isVoiceRecording: Boolean = false,
    isVoiceLocked: Boolean = false,
    voiceDurationMs: Long = 0L,
    onVoiceStart: () -> Boolean = { false },
    onVoiceFinish: (Boolean) -> Unit = {},
    onVoiceLock: () -> Unit = {},
    config: RichTextEditorConfig = RichTextEditorConfig(),
    hasPendingAttachment: Boolean = false,
    transparent: Boolean = false,
    modifier: Modifier = Modifier
) {
    val isDark = IosColors.isDark
    val containerBg = if (transparent) Color.Transparent else if (isDark) Color(0xFF000000) else Color(0xFFF2F2F7)
    val pillBg = if (transparent) {
        if (isDark) Color(0xD91C1C1E) else Color(0xE6FFFFFF)
    } else if (isDark) Color(0xFF1C1C1E) else Color.White
    val pillBorder = if (isDark) Color.White.copy(alpha = 0.09f) else Color.Black.copy(alpha = 0.08f)
    val bubbleTint = if (transparent) {
        if (isDark) Color(0xD91C1C1E) else Color(0xE6FFFFFF)
    } else if (isDark) Color(0xFF1C1C1E) else Color.White
    val accentBlue = IosColors.blue
    var messageLineCount by remember { mutableStateOf(1) }
    val showDynamicTools = value.text.isNotBlank() && messageLineCount > 2

    val showFormattedPreview = remember(value.text) {
        MarkdownParser.hasMarkdownSyntax(value.text)
    }
    val parsedPreview = remember(value.text) {
        if (showFormattedPreview) MarkdownParser.parse(value.text) else null
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(containerBg)
            .padding(top = 2.dp, bottom = 6.dp)
            .testTag("rich_text_editor_root")
    ) {
        AnimatedVisibility(
            visible = showFormattedPreview && parsedPreview != null,
            enter = expandVertically(spring(dampingRatio = 0.85f, stiffness = 420f)) + fadeIn(tween(140)),
            exit = shrinkVertically(tween(140)) + fadeOut(tween(120))
        ) {
            if (parsedPreview != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(pillBg)
                        .border(0.5.dp, pillBorder, RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IosText(
                        text = "${config.previewHeaderLabel}:",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = accentBlue
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    BasicText(
                        text = parsedPreview,
                        style = TextStyle(
                            fontFamily = SFProFontFamily,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            color = IosColors.label
                        ),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        val showSend = value.text.isNotBlank() || isVoiceLocked || hasPendingAttachment
        val showMic = !showSend && showVoiceButton
        val latestStart by rememberUpdatedState(onVoiceStart)
        val latestFinish by rememberUpdatedState(onVoiceFinish)
        val latestLock by rememberUpdatedState(onVoiceLock)
        val latestLocked by rememberUpdatedState(isVoiceLocked)
        val density = LocalDensity.current
        val cancelPx = with(density) { 96.dp.toPx() }
        val lockPx = with(density) { 72.dp.toPx() }
        var dragX by remember { mutableStateOf(0f) }
        var dragY by remember { mutableStateOf(0f) }

        // GorillaGram-style 3-bubble floating chat bar: attach bubble | input pill | send/mic bubble.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // LEFT BUBBLE: circular attach control (44dp, spring bounce).
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(if (isVoiceLocked) Color(0xFFFF3B30) else bubbleTint)
                    .border(0.5.dp, if (isVoiceLocked) Color.Transparent else pillBorder, CircleShape)
                    .iosBounceClickable(scaleDown = 0.88f) {
                        if (isVoiceLocked) onVoiceFinish(false) else onAttachClick()
                    }
                    .testTag("attach_button"),
                contentAlignment = Alignment.Center
            ) {
                if (isVoiceLocked) {
                    IosGlyphIcon(IosGlyph.TRASH, Color.White, Modifier.size(18.dp))
                } else {
                    IosIcon(CupertinoIcons.Default.Plus, config.attachContentDescription, tint = accentBlue, modifier = Modifier.size(20.dp))
                }
            }

            // MAIN INPUT PILL: rounded iOS bar with optional dynamic AI + formatting tools.
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(22.dp))
                    .background(pillBg)
                    .border(0.5.dp, if (isVoiceRecording) Color(0xFFFF3B30).copy(alpha = 0.5f) else pillBorder, RoundedCornerShape(22.dp))
                    .animateContentSize(spring(dampingRatio = 0.86f, stiffness = 440f))
            ) {
                if (isVoiceRecording) {
                    val sec = (voiceDurationMs / 1000L).coerceAtLeast(0L)
                    val hint = when {
                        isVoiceLocked -> "Terkunci"
                        dragX < -cancelPx * 0.6f -> "Lepas untuk batal"
                        dragY < -lockPx * 0.6f -> "Lepas untuk kunci"
                        else -> "‹ Batal  ↑ Kunci"
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 44.dp)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFFFF3B30)))
                        Spacer(Modifier.width(8.dp))
                        IosText(
                            text = "%d:%02d".format(sec / 60L, sec % 60L),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = IosColors.label
                        )
                        Spacer(Modifier.weight(1f))
                        IosText(
                            text = hint,
                            fontSize = 13.sp,
                            color = if (dragX < -cancelPx * 0.6f) Color(0xFFFF3B30) else IosColors.secondaryLabel,
                            maxLines = 1
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 44.dp)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        BasicTextField(
                            value = value,
                            onValueChange = onValueChange,
                            modifier = Modifier.fillMaxWidth().testTag("chat_input_textfield"),
                            textStyle = TextStyle(fontSize = 16.sp, lineHeight = 21.sp, color = IosColors.label, fontFamily = SFProFontFamily),
                            cursorBrush = SolidColor(accentBlue),
                            singleLine = false,
                            maxLines = 5,
                            onTextLayout = { result ->
                                val lines = result.lineCount.coerceAtLeast(1)
                                if (lines != messageLineCount) messageLineCount = lines
                            },
                            decorationBox = { inner ->
                                Box(contentAlignment = Alignment.CenterStart) {
                                    if (value.text.isEmpty()) {
                                        IosText(config.placeholderText, fontSize = 16.sp, color = IosColors.secondaryLabel, maxLines = 1)
                                    }
                                    inner()
                                }
                            }
                        )
                    }

                    // Dynamic AI + formatting tools appear automatically when text exceeds 2 lines.
                    AnimatedVisibility(
                        visible = showDynamicTools,
                        enter = expandVertically(spring(dampingRatio = 0.82f, stiffness = 420f)) + fadeIn(tween(130)),
                        exit = shrinkVertically(tween(130)) + fadeOut(tween(100))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp)
                                    .height(0.5.dp)
                                    .background(pillBorder)
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .horizontalScroll(rememberScrollState()),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    config.formatOptions.forEach { option ->
                                        Box(
                                            modifier = Modifier
                                                .size(width = 34.dp, height = 30.dp)
                                                .clip(RoundedCornerShape(9.dp))
                                                .background(if (isDark) Color.White.copy(alpha = 0.07f) else Color.Black.copy(alpha = 0.05f))
                                                .iosBounceClickable(scaleDown = 0.88f, haptic = false) { onFormatSelected(option) }
                                                .testTag("format_btn_${option.type.name.lowercase()}"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            IosIcon(
                                                imageVector = iconForFormatType(option.type),
                                                contentDescription = option.label,
                                                tint = IosColors.label,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(accentBlue.copy(alpha = 0.16f))
                                        .iosBounceClickable(scaleDown = 0.86f) { onAiClick() }
                                        .testTag("ai_button"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    IosIcon(
                                        imageVector = IosSymbols.Sparkle,
                                        contentDescription = "AI",
                                        tint = accentBlue,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // RIGHT BUBBLE: circular send or mic control (44dp, spring bounce).
            if (showSend) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(accentBlue)
                        .iosBounceClickable(scaleDown = 0.86f) { if (isVoiceLocked) onVoiceFinish(true) else onSend() }
                        .testTag("send_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.size(18.dp)) {
                        val w = size.width; val h = size.height
                        val plane = Path().apply {
                            moveTo(w * 0.12f, h * 0.50f)
                            lineTo(w * 0.92f, h * 0.12f)
                            lineTo(w * 0.62f, h * 0.90f)
                            lineTo(w * 0.44f, h * 0.56f)
                            close()
                        }
                        drawPath(plane, Color.White)
                    }
                }
            } else if (showMic) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(if (isVoiceRecording) Color(0xFFFF3B30) else bubbleTint)
                        .border(0.5.dp, if (isVoiceRecording) Color.Transparent else pillBorder, CircleShape)
                        .pointerInput(showVoiceButton) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                if (!latestStart()) {
                                    do { val ev = awaitPointerEvent() } while (ev.changes.any { it.pressed })
                                    return@awaitEachGesture
                                }
                                val startPos = down.position
                                dragX = 0f; dragY = 0f
                                var locked = false; var canceled = false
                                try {
                                    while (true) {
                                        val ev = awaitPointerEvent()
                                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!ch.pressed) break
                                        dragX = (ch.position.x - startPos.x).coerceAtMost(0f)
                                        dragY = (ch.position.y - startPos.y).coerceAtMost(0f)
                                        ch.consume()
                                        if (dragX <= -cancelPx) { canceled = true; break }
                                        if (dragY <= -lockPx) { locked = true; latestLock(); break }
                                    }
                                } finally {
                                    dragX = 0f; dragY = 0f
                                    if (!locked && !latestLocked) latestFinish(!canceled)
                                }
                            }
                        }
                        .testTag("mic_button"),
                    contentAlignment = Alignment.Center
                ) {
                    IosGlyphIcon(IosGlyph.MIC, if (isVoiceRecording) Color.White else accentBlue, Modifier.size(19.dp))
                }
            }
        }
    }
}

@Preview(name = "Rich Text Toolbar Light", showBackground = true)
@Composable
private fun RichTextToolbarLightPreview() {
    JayraTheme(darkTheme = false) {
        Box(modifier = Modifier.background(JayraInputLight)) {
            RichTextFormattingToolbar(
                formatOptions = RichTextEditorConfig.DEFAULT_FORMAT_OPTIONS,
                onFormatClick = {}
            )
        }
    }
}

@Preview(name = "Rich Text Toolbar Dark", showBackground = true)
@Composable
private fun RichTextToolbarDarkPreview() {
    JayraTheme(darkTheme = true) {
        Box(modifier = Modifier.background(JayraInputDark)) {
            RichTextFormattingToolbar(
                formatOptions = RichTextEditorConfig.DEFAULT_FORMAT_OPTIONS,
                onFormatClick = {}
            )
        }
    }
}

@Preview(name = "Rich Text Editor Light", showBackground = true)
@Composable
private fun RichTextEditorLightPreview() {
    JayraTheme(darkTheme = false) {
        RichTextEditor(
            value = TextFieldValue(
                text = "Halo **Jayra** __cepat__ & `aman` di https://jayra.app",
                selection = TextRange(54)
            ),
            onValueChange = {},
            onSend = {}
        )
    }
}

@Preview(name = "Rich Text Editor Dark", showBackground = true)
@Composable
private fun RichTextEditorDarkPreview() {
    JayraTheme(darkTheme = true) {
        RichTextEditor(
            value = TextFieldValue(
                text = "",
                selection = TextRange.Zero
            ),
            onValueChange = {},
            onSend = {}
        )
    }
}

private fun iconForFormatType(type: RichTextFormatType): ImageVector = when (type) {
    RichTextFormatType.BOLD -> IosSymbols.FormatBold
    RichTextFormatType.ITALIC -> IosSymbols.FormatItalic
    RichTextFormatType.STRIKETHROUGH -> IosSymbols.FormatStrike
    RichTextFormatType.CODE -> IosSymbols.Code
    RichTextFormatType.LINK -> IosSymbols.Link
}

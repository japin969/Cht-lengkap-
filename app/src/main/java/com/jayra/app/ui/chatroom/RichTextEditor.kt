package com.jayra.app.ui.chatroom

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.FormatBold
import androidx.compose.material.icons.rounded.FormatItalic
import androidx.compose.material.icons.rounded.FormatStrikethrough
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.jayra.app.ui.theme.JayraBlue
import com.jayra.app.ui.theme.JayraInputDark
import com.jayra.app.ui.theme.JayraInputLight
import com.jayra.app.ui.theme.JayraSearchDark
import com.jayra.app.ui.theme.JayraSearchLight
import com.jayra.app.ui.theme.JayraSeparatorDark
import com.jayra.app.ui.theme.JayraSeparatorLight
import com.jayra.app.ui.theme.JayraSubtext
import com.jayra.app.ui.theme.JayraTheme
import com.jayra.app.util.MarkdownParser

/**
 * Fase 21.2: Bilah alat pemformatan teks horizontal yang dapat digulir
 * (Bold, Italic, Strikethrough, Code, Link).
 */
@Composable
fun RichTextFormattingToolbar(
    formatOptions: List<RichTextFormatOption>,
    onFormatClick: (RichTextFormatOption) -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(scrollState)
            .padding(horizontal = 4.dp, vertical = 2.dp)
            .testTag("rich_text_toolbar"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        formatOptions.forEach { option ->
            val iconVector = iconForFormatType(option.type)
            val tag = "format_btn_${option.type.name.lowercase()}"

            IconButton(
                onClick = { onFormatClick(option) },
                modifier = Modifier
                    .size(48.dp)
                    .testTag(tag)
            ) {
                Icon(
                    imageVector = iconVector,
                    contentDescription = option.label,
                    tint = JayraSubtext,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

/**
 * Fase 21.2: Rich Text Editor lengkap dengan bilah alat format Markdown,
 * pratinjau langsung terformat, dan TextField multi-baris berbasis TextFieldValue.
 */
@Composable
fun RichTextEditor(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    onFormatSelected: (RichTextFormatOption) -> Unit = { option ->
        onValueChange(MarkdownParser.applyFormatting(value, option))
    },
    onSend: () -> Unit,
    onAttachClick: () -> Unit = {},
    config: RichTextEditorConfig = RichTextEditorConfig(),
    modifier: Modifier = Modifier
) {
    val isDark = com.jayra.app.ui.theme.LocalJayraDarkTheme.current
    val containerBg = if (isDark) Color(0xFF0E0E11) else Color(0xFFF7F7FA)
    val pillBg = if (isDark) Color(0xFF1C1C1E) else Color.White
    val pillBorder = if (isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.10f)
    val dividerColor = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.08f)
    val textColor = if (isDark) Color(0xFFF5F5F7) else Color(0xFF1C1C1E)
    val placeholderColor = if (isDark) Color(0xFF8E8E93) else Color(0xFF8E8E93)
    val accentBlue = if (isDark) Color(0xFF0A84FF) else Color(0xFF007AFF)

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
            .navigationBarsPadding()
            .imePadding()
            .padding(bottom = 8.dp)
            .testTag("rich_text_editor_root")
    ) {
        HorizontalDivider(thickness = 0.5.dp, color = dividerColor)

        AnimatedVisibility(
            visible = showFormattedPreview && parsedPreview != null,
            enter = expandVertically(animationSpec = tween(durationMillis = 160)) + fadeIn(tween(160)),
            exit = shrinkVertically(animationSpec = tween(durationMillis = 140)) + fadeOut(tween(140))
        ) {
            if (parsedPreview != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(pillBg)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${config.previewHeaderLabel}:",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = accentBlue
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = parsedPreview,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = textColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            // Tombol + bulat iOS
            Box(
                modifier = Modifier
                    .padding(bottom = 2.dp)
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(pillBg)
                    .border(0.5.dp, pillBorder, CircleShape)
                    .clickable(onClick = onAttachClick)
                    .testTag("attach_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = config.attachContentDescription,
                    tint = accentBlue,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Kapsul input iOS auto-melar 1-5 baris
            Box(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 36.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(pillBg)
                    .border(0.5.dp, pillBorder, RoundedCornerShape(20.dp))
                    .animateContentSize()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("chat_input_textfield"),
                    textStyle = TextStyle(
                        fontSize = 16.sp,
                        lineHeight = 21.sp,
                        color = textColor,
                        fontFamily = com.jayra.app.ui.theme.SFProFontFamily
                    ),
                    cursorBrush = SolidColor(accentBlue),
                    singleLine = false,
                    maxLines = 5,
                    decorationBox = { innerTextField ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (value.text.isEmpty()) {
                                Text(
                                    text = config.placeholderText,
                                    fontSize = 16.sp,
                                    color = placeholderColor,
                                    fontFamily = com.jayra.app.ui.theme.SFProFontFamily
                                )
                            }
                            innerTextField()
                        }
                    }
                )
            }

            AnimatedVisibility(
                visible = value.text.isNotBlank(),
                enter = scaleIn(animationSpec = tween(durationMillis = 140)) + fadeIn(tween(140)),
                exit = scaleOut(animationSpec = tween(durationMillis = 120)) + fadeOut(tween(120))
            ) {
                Row {
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .padding(bottom = 2.dp)
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(accentBlue)
                            .clickable(onClick = onSend)
                            .testTag("send_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowUpward,
                            contentDescription = "Kirim",
                            tint = Color.White,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }
        }
    }
}

@Preview(name = "Rich Text Toolbar Light", showBackground = true)
@Composable
private fun RichTextToolbarLightPreview() {
    JayraTheme(darkTheme = false) {
        Surface(color = JayraInputLight) {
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
        Surface(color = JayraInputDark) {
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
        Surface {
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
}

@Preview(name = "Rich Text Editor Dark", showBackground = true)
@Composable
private fun RichTextEditorDarkPreview() {
    JayraTheme(darkTheme = true) {
        Surface {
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
}

private fun iconForFormatType(type: RichTextFormatType): ImageVector {
    return when (type) {
        RichTextFormatType.BOLD -> Icons.Rounded.FormatBold
        RichTextFormatType.ITALIC -> Icons.Rounded.FormatItalic
        RichTextFormatType.STRIKETHROUGH -> Icons.Rounded.FormatStrikethrough
        RichTextFormatType.CODE -> Icons.Rounded.Code
        RichTextFormatType.LINK -> Icons.Rounded.Link
    }
}

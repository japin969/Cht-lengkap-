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
    config: RichTextEditorConfig = RichTextEditorConfig(),
    modifier: Modifier = Modifier
) {
    val isDark = IosColors.isDark
    val containerBg = if (isDark) Color(0xFF000000) else Color(0xFFF6F6F8)
    val pillBg = if (isDark) Color(0xFF1C1C1E) else Color.White
    val pillBorder = if (isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.09f)
    val accentBlue = IosColors.blue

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
            .padding(bottom = 6.dp)
            .testTag("rich_text_editor_root")
    ) {
        IosDivider()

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

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            // Circular iOS + attach button
            Box(
                modifier = Modifier
                    .padding(bottom = 1.dp)
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(pillBg)
                    .border(0.5.dp, pillBorder, CircleShape)
                    .iosBounceClickable(scaleDown = 0.88f, onClick = onAttachClick)
                    .testTag("attach_button"),
                contentAlignment = Alignment.Center
            ) {
                IosIcon(
                    imageVector = CupertinoIcons.Default.Plus,
                    contentDescription = config.attachContentDescription,
                    tint = accentBlue,
                    modifier = Modifier.size(19.dp)
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Auto-growing iOS capsule input (1..5 lines)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 36.dp)
                    .clip(RoundedCornerShape(19.dp))
                    .background(pillBg)
                    .border(0.5.dp, pillBorder, RoundedCornerShape(19.dp))
                    .animateContentSize(spring(dampingRatio = 0.86f, stiffness = 440f))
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
                        lineHeight = 20.sp,
                        color = IosColors.label,
                        fontFamily = SFProFontFamily
                    ),
                    cursorBrush = SolidColor(accentBlue),
                    singleLine = false,
                    maxLines = 5,
                    decorationBox = { innerTextField ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (value.text.isEmpty()) {
                                IosText(
                                    text = config.placeholderText,
                                    fontSize = 16.sp,
                                    color = IosColors.secondaryLabel,
                                    maxLines = 1
                                )
                            }
                            innerTextField()
                        }
                    }
                )
            }

            // Spring-pop blue ArrowUp send button (exact Telegram / iMessage iOS)
            AnimatedVisibility(
                visible = value.text.isNotBlank(),
                enter = scaleIn(spring(dampingRatio = 0.62f, stiffness = 500f), initialScale = 0.55f) + fadeIn(tween(120)),
                exit = scaleOut(tween(110), targetScale = 0.6f) + fadeOut(tween(110))
            ) {
                Row {
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .padding(bottom = 1.dp)
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(accentBlue)
                            .iosBounceClickable(scaleDown = 0.88f, onClick = onSend)
                            .testTag("send_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        IosIcon(
                            imageVector = IosSymbols.ArrowUp,
                            contentDescription = "Kirim",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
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

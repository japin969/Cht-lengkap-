package com.jayra.app.util

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import com.jayra.app.model.RichTextFormatOption
import com.jayra.app.model.RichTextFormatType
import com.jayra.app.ui.theme.AppleEmojiFont
import com.jayra.app.ui.theme.JayraBlue

object MarkdownParser {

    const val URL_ANNOTATION_TAG: String = "URL"

    private val markdownLinkRegex = Regex("""\[([^\[\]\n]+)]\((https?://[^\s)]+)\)""")
    private val bareUrlRegex = Regex("""https?://[^\s<>"]+""")
    private val trailingUrlPunctuation = charArrayOf('.', ',', ';', ':', '!', '?', ')')

    fun parse(text: String): AnnotatedString {
        return parse(
            text = text,
            linkColor = JayraBlue,
            codeBackground = Color(0x288E8E93)
        )
    }

    fun parse(
        text: String,
        linkColor: Color,
        codeBackground: Color = Color(0x288E8E93)
    ): AnnotatedString {
        if (text.isEmpty()) return AnnotatedString("")
        return buildAnnotatedString {
            appendFormattedSegment(
                source = text,
                linkColor = linkColor,
                codeBackground = codeBackground,
                depth = 0
            )
            // Render emoji with the bundled Apple-style color emoji font so
            // chat bubbles look identical on every Android device.
            EmojiParser.emojiRanges(text).forEach { (start, end) ->
                addStyle(SpanStyle(fontFamily = AppleEmojiFont), start, end)
            }
        }
    }

    fun hasMarkdownSyntax(text: String): Boolean {
        if (text.isBlank()) return false
        return text.contains("*") ||
            text.contains("_") ||
            text.contains("~") ||
            text.contains("==") ||
            text.contains("<u>") ||
            text.contains('`') ||
            text.contains("http://") ||
            text.contains("https://")
    }

    fun applyFormatting(
        currentValue: TextFieldValue,
        option: RichTextFormatOption
    ): TextFieldValue {
        val rawText = currentValue.text
        val start = minOf(currentValue.selection.start, currentValue.selection.end).coerceIn(0, rawText.length)
        val end = maxOf(currentValue.selection.start, currentValue.selection.end).coerceIn(0, rawText.length)
        val before = rawText.substring(0, start)
        val selected = rawText.substring(start, end)
        val after = rawText.substring(end)

        return if (option.type == RichTextFormatType.LINK) {
            val defaultLabel = option.placeholder.ifBlank { "teks" }
            if (selected.isNotEmpty()) {
                if (selected.startsWith("http://") || selected.startsWith("https://")) {
                    val inserted = "[$defaultLabel]($selected)"
                    TextFieldValue(before + inserted + after, TextRange(start + 1, start + 1 + defaultLabel.length))
                } else {
                    val inserted = "[$selected](https://)"
                    val urlCursor = start + 1 + selected.length + 2 + "https://".length
                    TextFieldValue(before + inserted + after, TextRange(urlCursor))
                }
            } else {
                val inserted = "[$defaultLabel](https://)"
                TextFieldValue(before + inserted + after, TextRange(start + 1, start + 1 + defaultLabel.length))
            }
        } else {
            val prefix = option.prefix
            val suffix = option.suffix
            if (selected.isNotEmpty()) {
                TextFieldValue(
                    before + prefix + selected + suffix + after,
                    TextRange(start + prefix.length, start + prefix.length + selected.length)
                )
            } else {
                val cursor = start + prefix.length
                TextFieldValue(before + prefix + suffix + after, TextRange(cursor))
            }
        }
    }

    private fun AnnotatedString.Builder.appendFormattedSegment(
        source: String,
        linkColor: Color,
        codeBackground: Color,
        depth: Int
    ) {
        if (source.isEmpty()) return
        if (depth > 8) {
            append(source)
            return
        }

        var index = 0
        val length = source.length

        while (index < length) {
            // 1. Inline Monospace: `kode`
            if (source[index] == '`') {
                val closing = source.indexOf('`', startIndex = index + 1)
                if (closing > index + 1) {
                    val codeContent = source.substring(index + 1, closing)
                    if (!codeContent.contains('\n')) {
                        withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBackground)) {
                            append(codeContent)
                        }
                        index = closing + 1
                        continue
                    }
                }
            }

            // 2. Markdown Link: [label](https://...)
            if (source[index] == '[') {
                val mdMatch = markdownLinkRegex.find(source, startIndex = index)
                if (mdMatch != null && mdMatch.range.first == index) {
                    appendLinkToken(mdMatch.groupValues[1], mdMatch.groupValues[2], linkColor)
                    index = mdMatch.range.last + 1
                    continue
                }
            }

            // 3. Bare URL
            if (source.startsWith("https://", startIndex = index) || source.startsWith("http://", startIndex = index)) {
                val urlMatch = bareUrlRegex.find(source, startIndex = index)
                if (urlMatch != null && urlMatch.range.first == index) {
                    val rawUrl = urlMatch.value
                    val cleanUrl = rawUrl.trimEnd(*trailingUrlPunctuation)
                    if (cleanUrl.length > "https://".length || cleanUrl.length > "http://".length) {
                        appendLinkToken(cleanUrl, cleanUrl, linkColor)
                        val trailing = rawUrl.substring(cleanUrl.length)
                        if (trailing.isNotEmpty()) append(trailing)
                        index = urlMatch.range.last + 1
                        continue
                    }
                }
            }

            // 4. Bold + Italic: ***teks***
            if (source.startsWith("***", startIndex = index)) {
                val close = findClosingPair(source, "***", index + 3)
                if (close != -1) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic)) {
                        appendFormattedSegment(source.substring(index + 3, close), linkColor, codeBackground, depth + 1)
                    }
                    index = close + 3
                    continue
                }
            }

            // 5. Bold: **teks** atau __teks__
            if (source.startsWith("**", startIndex = index)) {
                val close = findClosingPair(source, "**", index + 2)
                if (close != -1) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        appendFormattedSegment(source.substring(index + 2, close), linkColor, codeBackground, depth + 1)
                    }
                    index = close + 2
                    continue
                }
            }
            if (source.startsWith("__", startIndex = index)) {
                val close = findClosingPair(source, "__", index + 2)
                if (close != -1) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        appendFormattedSegment(source.substring(index + 2, close), linkColor, codeBackground, depth + 1)
                    }
                    index = close + 2
                    continue
                }
            }

            // 6. Highlight: ==stabilo kuning==
            if (source.startsWith("==", startIndex = index)) {
                val close = findClosingPair(source, "==", index + 2)
                if (close != -1) {
                    withStyle(SpanStyle(background = Color(0x66FACC15))) {
                        appendFormattedSegment(source.substring(index + 2, close), linkColor, codeBackground, depth + 1)
                    }
                    index = close + 2
                    continue
                }
            }

            // 7. Underline: <u>garis bawah</u>
            if (source.startsWith("<u>", startIndex = index, ignoreCase = true)) {
                val close = source.indexOf("</u>", startIndex = index + 3, ignoreCase = true)
                if (close > index + 3) {
                    withStyle(SpanStyle(textDecoration = TextDecoration.Underline)) {
                        appendFormattedSegment(source.substring(index + 3, close), linkColor, codeBackground, depth + 1)
                    }
                    index = close + 4
                    continue
                }
            }

            // 8. Strikethrough: ~~coret~~ atau ~coret WA~
            if (source.startsWith("~~", startIndex = index)) {
                val close = findClosingPair(source, "~~", index + 2)
                if (close != -1) {
                    withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                        appendFormattedSegment(source.substring(index + 2, close), linkColor, codeBackground, depth + 1)
                    }
                    index = close + 2
                    continue
                }
            }
            if (source[index] == '~' && index + 1 < length && !source[index + 1].isWhitespace()) {
                val close = findSingleDelimiter(source, '~', index + 1)
                if (close != -1) {
                    withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                        appendFormattedSegment(source.substring(index + 1, close), linkColor, codeBackground, depth + 1)
                    }
                    index = close + 1
                    continue
                }
            }

            // 9. Italic: *miring* atau _miring_
            if (source[index] == '*' && index + 1 < length && !source[index + 1].isWhitespace()) {
                val close = findSingleDelimiter(source, '*', index + 1)
                if (close != -1) {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                        appendFormattedSegment(source.substring(index + 1, close), linkColor, codeBackground, depth + 1)
                    }
                    index = close + 1
                    continue
                }
            }
            if (source[index] == '_' && index + 1 < length && !source[index + 1].isWhitespace() &&
                (index == 0 || !source[index - 1].isLetterOrDigit())
            ) {
                val close = findSingleDelimiter(source, '_', index + 1)
                if (close != -1 && (close + 1 >= length || !source[close + 1].isLetterOrDigit())) {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                        appendFormattedSegment(source.substring(index + 1, close), linkColor, codeBackground, depth + 1)
                    }
                    index = close + 1
                    continue
                }
            }

            append(source[index])
            index++
        }
    }

    private fun AnnotatedString.Builder.appendLinkToken(displayText: String, url: String, linkColor: Color) {
        val linkSpanStyle = SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)
        pushStringAnnotation(tag = URL_ANNOTATION_TAG, annotation = url)
        withLink(LinkAnnotation.Url(url = url, styles = TextLinkStyles(style = linkSpanStyle))) {
            withStyle(linkSpanStyle) { append(displayText) }
        }
        pop()
    }

    private fun findClosingPair(source: String, marker: String, startIndex: Int): Int {
        if (startIndex >= source.length) return -1
        val found = source.indexOf(marker, startIndex = startIndex)
        if (found <= startIndex) return -1
        return found
    }

    private fun findSingleDelimiter(source: String, ch: Char, startIndex: Int): Int {
        var i = startIndex
        while (i < source.length) {
            if (source[i] == '\n') return -1
            if (source[i] == ch && i > startIndex && !source[i - 1].isWhitespace()) {
                return i
            }
            i++
        }
        return -1
    }
}

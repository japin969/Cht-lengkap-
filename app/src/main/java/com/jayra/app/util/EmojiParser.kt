package com.jayra.app.util

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import com.jayra.app.ui.theme.AppleEmojiFont

/**
 * Unicode-aware emoji parser/renderer.
 *
 * Splits text into grapheme clusters so ZWJ sequences (family, profession),
 * skin-tone modifiers, variation selectors (FE0F), keycaps and flag pairs are
 * rendered as ONE emoji glyph using the bundled Apple-style color emoji font
 * (res/font/apple_color_emoji_subset.ttf), never the device emoji font.
 */
object EmojiParser {

    private fun isEmojiBase(cp: Int): Boolean {
        return cp in 0x1F000..0x1FAFF ||
            cp in 0x2600..0x27BF ||
            cp in 0x2300..0x23FF ||
            cp in 0x2B00..0x2BFF ||
            cp in 0x2190..0x21FF ||
            cp == 0x00A9 || cp == 0x00AE || cp == 0x203C || cp == 0x2049 ||
            cp == 0x2122 || cp == 0x2139 || cp == 0x3030 || cp == 0x303D ||
            cp in 0x3297..0x3299 || cp == 0x2764 || cp == 0x2934 || cp == 0x2935
    }

    private fun isEmojiExtender(cp: Int): Boolean {
        return cp == 0xFE0F || cp == 0xFE0E || cp == 0x20E3 ||
            cp in 0x1F3FB..0x1F3FF ||
            cp in 0xE0020..0xE007F ||
            cp in 0xE0100..0xE01EF ||
            cp == 0x200D
    }

    private fun isRegionalIndicator(cp: Int): Boolean = cp in 0x1F1E6..0x1F1FF

    /** End index (exclusive) of a single emoji grapheme cluster starting at [start], or -1. */
    private fun emojiClusterEnd(text: CharSequence, start: Int): Int {
        val first = Character.codePointAt(text, start)
        if (!isEmojiBase(first) && !isRegionalIndicator(first) && first != 0x0023 && first != 0x002A &&
            !(first in 0x0030..0x0039)
        ) {
            return -1
        }
        var i = start + Character.charCount(first)
        // Keycap base (#, *, 0-9) is only emoji when followed by FE0F and 20E3.
        if (first == 0x0023 || first == 0x002A || first in 0x0030..0x0039) {
            var j = i
            if (j < text.length && Character.codePointAt(text, j) == 0xFE0F) j += Character.charCount(0xFE0F)
            if (j < text.length && Character.codePointAt(text, j) == 0x20E3) {
                return j + Character.charCount(0x20E3)
            }
            return -1
        }
        // Regional indicator flags come in pairs.
        if (isRegionalIndicator(first)) {
            if (i < text.length) {
                val second = Character.codePointAt(text, i)
                if (isRegionalIndicator(second)) i += Character.charCount(second)
            }
            return i
        }
        while (i < text.length) {
            val cp = Character.codePointAt(text, i)
            if (isEmojiExtender(cp)) {
                i += Character.charCount(cp)
                if (cp == 0x200D && i < text.length) {
                    val next = Character.codePointAt(text, i)
                    i += Character.charCount(next)
                }
                continue
            }
            if (cp in 0x1F3FB..0x1F3FF) {
                i += Character.charCount(cp)
                continue
            }
            break
        }
        return i
    }

    /** Returns [start, endExclusive] ranges for every emoji grapheme cluster in [text]. */
    fun emojiRanges(text: String): List<Pair<Int, Int>> {
        if (text.isEmpty() || !hasEmoji(text)) return emptyList()
        val ranges = mutableListOf<Pair<Int, Int>>()
        var i = 0
        while (i < text.length) {
            val cp = Character.codePointAt(text, i)
            val end = emojiClusterEnd(text, i)
            if (end > i) {
                ranges.add(i to end)
                i = end
                continue
            }
            i += Character.charCount(cp)
        }
        return ranges
    }

    fun hasEmoji(text: CharSequence): Boolean {
        var i = 0
        while (i < text.length) {
            val cp = Character.codePointAt(text, i)
            if (isEmojiBase(cp) || isRegionalIndicator(cp)) return true
            if (cp == 0x0023 || cp == 0x002A || cp in 0x0030..0x0039) {
                var j = i + Character.charCount(cp)
                if (j < text.length && Character.codePointAt(text, j) == 0xFE0F) j += Character.charCount(0xFE0F)
                if (j < text.length && Character.codePointAt(text, j) == 0x20E3) return true
            }
            i += Character.charCount(cp)
        }
        return false
    }

    /** Parse text into AnnotatedString where emoji use the bundled Apple-style font. */
    fun parse(text: String): AnnotatedString {
        if (text.isEmpty()) return AnnotatedString(text)
        val ranges = emojiRanges(text)
        if (ranges.isEmpty()) return AnnotatedString(text)
        return buildAnnotatedString {
            append(text)
            ranges.forEach { (start, end) ->
                addStyle(SpanStyle(fontFamily = AppleEmojiFont), start, end)
            }
        }
    }
}

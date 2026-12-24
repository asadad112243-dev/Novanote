package com.novanote.app.data

import java.text.Normalizer

/**
 * Cleans text coming out of PDFBox so that characters it could not map to Unicode do not end up
 * in notes, search or prompts.
 *
 * Three kinds of "special character" problems, handled differently:
 *  1. Fixable: ligatures (ﬁ ﬂ), Arabic/Urdu presentation forms, full-width forms, soft hyphens,
 *     zero-width characters, symbol-font bullets. These are normalised to the real text.
 *  2. Unfixable: U+FFFD and private-use glyphs from fonts with no Unicode map (common with
 *     maths and custom icon fonts). The text is gone; we drop them and COUNT them.
 *  3. Whole page unusable (scanned image, or a font with no ToUnicode table): [Result.unreadable]
 *     is true, so the caller can store nothing and offer OCR rather than saving junk.
 */
object PdfTextCleaner {
    data class Result(val text: String, val badChars: Int, val unreadable: Boolean)

    // Symbol-font bullets (Wingdings/Symbol) that PDFBox surfaces as private-use code points.
    private val bulletMap = mapOf(
        '\uF0B7' to '•', '\uF0A7' to '▪', '\uF0D8' to '➢', '\uF0FC' to '✓', '\uF02D' to '–',
    )
    private val invisible = Regex("[\\u00AD\\u200B-\\u200D\\u2060\\uFEFF\\u200E\\u200F\\u202A-\\u202E]")
    private val hyphenBreak = Regex("(\\p{L})-[ \\t]*\\n[ \\t]*(\\p{Ll})")
    private val softWrap = Regex("(?<![.!?:;\\n])\\n(?=\\p{Ll})")
    private val spaces = Regex("[ \\t\\u00A0]+")
    private val blankLines = Regex("\\n{3,}")

    private fun isBad(c: Char): Boolean =
        c == '\uFFFD' ||
            c in '\uE000'..'\uF8FF' || // private use
            (Character.isISOControl(c) && c != '\n' && c != '\t') ||
            Character.isSurrogate(c).not() && !Character.isDefined(c)

    fun clean(raw: String): Result {
        if (raw.isEmpty()) return Result("", 0, false)
        val mapped = buildString(raw.length) {
            for (c in raw) append(bulletMap[c] ?: if (c == '\r') '\n' else c)
        }
        // NFKC: ﬁ -> fi, Arabic presentation forms -> base letters, full-width -> ASCII, etc.
        val normalised = Normalizer.normalize(mapped, Normalizer.Form.NFKC).replace(invisible, "")

        var bad = 0
        val kept = StringBuilder(normalised.length)
        for (c in normalised) if (isBad(c)) bad++ else kept.append(c)

        val text = kept.toString()
            .replace(hyphenBreak, "$1$2") // "informa-\ntion" -> "information"
            .replace(softWrap, " ")        // join hard-wrapped lines, keep paragraph breaks
            .replace(spaces, " ")
            .replace(Regex(" ?\\n ?"), "\n")
            .replace(blankLines, "\n\n")
            .trim()

        val meaningful = normalised.count { !it.isWhitespace() }
        val letters = text.count { it.isLetterOrDigit() }
        // Unreadable: mostly junk, or junk plus almost no real text left.
        val unreadable = meaningful > 0 && (bad.toFloat() / meaningful > 0.30f || (bad > 20 && letters < 20))
        return Result(if (unreadable) "" else text, bad, unreadable)
    }
}

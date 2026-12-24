package com.novanote.app.domain

import com.novanote.app.data.PdfTextCleaner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfTextCleanerTest {
    @Test fun ligaturesBecomeLetters() =
        assertEquals("first office flow", PdfTextCleaner.clean("\uFB01rst o\uFB03ce \uFB02ow").text)

    @Test fun softHyphenAndZeroWidthAreRemoved() =
        assertEquals("cooperate", PdfTextCleaner.clean("co\u00ADop\u200Berate").text)

    @Test fun hyphenatedLineBreakIsJoined() =
        assertEquals("the information here", PdfTextCleaner.clean("the informa-\ntion here").text)

    @Test fun hardWrappedLinesAreJoinedButParagraphsKept() =
        assertEquals("one two three.\n\nNew paragraph", PdfTextCleaner.clean("one two\nthree.\n\nNew paragraph").text)

    @Test fun symbolFontBulletIsMapped() =
        assertEquals("• item", PdfTextCleaner.clean("\uF0B7 item").text)

    @Test fun replacementCharsAreDroppedAndCounted() {
        val r = PdfTextCleaner.clean("Total \uFFFD\uFFFD cost is 5")
        assertEquals("Total cost is 5", r.text)
        assertEquals(2, r.badChars)
        assertFalse(r.unreadable)
    }

    @Test fun urduPresentationFormsAreNormalised() {
        // U+FEED (isolated waw) -> U+0648
        assertEquals("\u0648", PdfTextCleaner.clean("\uFEED").text)
    }

    @Test fun pageOfGarbageIsFlaggedUnreadable() {
        val r = PdfTextCleaner.clean("\uFFFD".repeat(200) + " a")
        assertTrue(r.unreadable)
        assertEquals("", r.text)
    }

    @Test fun normalTextIsUntouched() =
        assertEquals("Mitosis produces two cells.", PdfTextCleaner.clean("Mitosis produces two cells.").text)
}

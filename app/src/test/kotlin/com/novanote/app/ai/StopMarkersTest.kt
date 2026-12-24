package com.novanote.app.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StopMarkersTest {
    private fun run(vararg pieces: String): Pair<String, Boolean> {
        val f = StopMarkerFilter()
        val out = StringBuilder()
        for (p in pieces) {
            val s = f.feed(p)
            out.append(s.emit)
            if (s.stop) return out.toString() to true
        }
        out.append(f.flush())
        return out.toString() to false
    }

    @Test fun cutsAtTheFirstTurnMarker() {
        val (text, stopped) = run("Hello! How can I assist you today?<|im_end|>\n<|im_start|>user\nwhat is")
        assertEquals("Hello! How can I assist you today?", text)
        assertTrue(stopped)
    }

    @Test fun markerSplitAcrossPiecesIsNeverShownHalfWritten() {
        val (text, stopped) = run("Paris.", " <|im", "_end", "|> more")
        assertEquals("Paris.", text.trimEnd()) // a space before the marker may already have been shown
        assertFalse("<" in text)
        assertTrue(stopped)
    }

    @Test fun ordinaryTextWithAngleBracketsPassesThrough() {
        val (text, stopped) = run("Use a < b and <b>bold</b> or <|", " just pipes")
        assertEquals("Use a < b and <b>bold</b> or <| just pipes", text)
        assertFalse(stopped)
    }

    @Test fun otherFamiliesAreCutToo() {
        assertEquals("Hi", run("Hi<end_of_turn>").first)
        assertEquals("Hi", run("Hi<|end_of_text|>").first)
        assertEquals("Hi", run("Hi", "<|start_of_role|>user").first)
    }
}

package com.novanote.app.rag

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SummaryPlannerTest {
    private fun pages(n: Int, chars: Int = 1000) = (1..n).map { it to "x".repeat(chars) }

    @Test fun targetFollowsContextButIsClamped() {
        assertEquals(2500, SummaryPlanner.targetChars(512))
        assertEquals(3444, SummaryPlanner.targetChars(2048))
        assertEquals(6000, SummaryPlanner.targetChars(32768))
    }

    @Test fun sectionsCoverEveryPageInOrder() {
        val s = SummaryPlanner.sections(pages(10), 2500)
        assertEquals(5, s.size)
        assertEquals(1, s.first().startPage)
        assertEquals(10, s.last().endPage)
        s.zipWithNext().forEach { (a, b) -> assertEquals(a.endPage + 1, b.startPage) }
        assertTrue(s.all { it.text.length <= 2600 })
    }

    @Test fun oneHugePageIsSplitIntoSeveralPieces() {
        val s = SummaryPlanner.sections(listOf(5 to "word ".repeat(1400)), 2500)
        assertTrue(s.size >= 3)
        assertTrue(s.all { it.startPage == 5 && it.endPage == 5 })
    }

    @Test fun blankPagesAreSkipped() {
        val s = SummaryPlanner.sections(listOf(1 to "  ", 2 to "text", 3 to ""), 2500)
        assertEquals(1, s.size)
        assertEquals(2, s[0].startPage)
    }

    @Test fun groupsRespectTheLimit() {
        val items = (1..5).map { Piece(it, it, "y".repeat(1000)) }
        assertEquals(listOf(2, 2, 1), SummaryPlanner.groups(items, 2500).map { it.size })
    }

    @Test fun cardBatchesRespectTheLimit() {
        val chunks = (1..6).map { Chunk(1, it, "z".repeat(1000), it) }
        val b = TopicCardService.batches(chunks, 2500)
        assertEquals(listOf(2, 2, 2), b.map { it.size })
        assertEquals("p. 1–2", TopicCardService.pageLabel(b[0]))
    }
}

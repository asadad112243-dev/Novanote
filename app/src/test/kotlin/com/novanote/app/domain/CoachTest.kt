package com.novanote.app.domain

import com.novanote.app.ai.Verdict
import com.novanote.app.data.FlashcardEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoachTest {
    private fun card(deck: String, topic: String, reviews: Int, lapses: Int) =
        FlashcardEntity(deck = deck, front = "q", back = "a", createdAt = 0, dueAt = 0, reviews = reviews, lapses = lapses, topic = topic)

    @Test fun weakTopicsNeedHistoryAndAHighMissRate() {
        val cards = listOf(
            card("D", "Mitosis", 4, 2),
            card("D", "Osmosis", 10, 1),
            card("D", "New", 1, 1),
            card("Genetics", "", 6, 3),
        )
        val weak = WeakTopics.weak(cards).map { it.topic }
        assertEquals(listOf("Genetics", "Mitosis"), weak) // blank topic falls back to the deck; both miss 50%, more misses first
    }

    @Test fun snippetNamesTheWorstTopics() {
        val s = WeakTopics.snippet(WeakTopics.weak(listOf(card("D", "Mitosis", 4, 2))))
        assertTrue("Mitosis" in s)
        assertEquals("", WeakTopics.snippet(emptyList()))
    }

    @Test fun planCoversEveryPageAndKeepsRevisionDays() {
        val plan = StudyPlanner.build(1, 30, 100, 110)
        assertEquals(10, plan.size)
        assertEquals((100L..109L).toList(), plan.map { it.epochDay })
        val study = plan.filter { it.kind == StudyPlanner.STUDY }
        assertEquals(1, study.first().startPage)
        assertEquals(30, study.last().endPage)
        study.zipWithNext().forEach { (a, b) -> assertEquals(a.endPage + 1, b.startPage) }
        assertTrue(plan.takeLast(2).all { it.kind == StudyPlanner.REVISE })
    }

    @Test fun planForOneDayIsEverythingToday() {
        val plan = StudyPlanner.build(1, 30, 100, 101)
        assertEquals(1, plan.size)
        assertEquals(1..30, plan[0].startPage..plan[0].endPage)
    }

    @Test fun noPlanWhenExamIsNotInTheFuture() {
        assertTrue(StudyPlanner.build(1, 30, 100, 100).isEmpty())
    }

    @Test fun verdictIsParsedFromGradingReply() {
        assertEquals(Verdict.Partly, Verdict.parse("Verdict: Partly correct\nFeedback: close."))
        assertEquals(Verdict.Incorrect, Verdict.parse("verdict: Incorrect"))
        assertEquals(Verdict.Correct, Verdict.parse("Verdict: Correct"))
        assertNull(Verdict.parse("I think so."))
        assertEquals("Cells divide [p. 3]", Verdict.correctAnswer("Verdict: Incorrect\nCorrect answer: Cells divide [p. 3]"))
    }
}

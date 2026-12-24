package com.novanote.app.domain

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StudyTest {
    private val fresh = SrsState(0, Scheduler.NEW_EASE, 0)

    @Test fun goodGrowsIntervalsOneThreeThenByEase() {
        val a = Scheduler.next(fresh, Grade.Good)
        val b = Scheduler.next(a, Grade.Good)
        val c = Scheduler.next(b, Grade.Good)
        assertEquals(listOf(1, 3, 8), listOf(a.intervalDays, b.intervalDays, c.intervalDays)) // 3 * 2.5 = 7.5 -> 8
    }

    @Test fun againResetsAndLowersEaseButNotBelowFloor() {
        var s = SrsState(10, 1.4, 5)
        s = Scheduler.next(s, Grade.Again)
        assertEquals(0, s.reps)
        assertEquals(0, s.intervalDays)
        assertEquals(Scheduler.MIN_EASE, s.ease, 1e-9)
    }

    @Test fun againIsDueInTenMinutes() {
        assertEquals(1_000L + 600_000L, Scheduler.dueAt(1_000L, fresh, Grade.Again))
    }

    @Test fun quizNeedsFourDistinctAnswers() {
        assertTrue(QuizBuilder.build(listOf("a" to "1", "b" to "2", "c" to "3")).isEmpty())
        assertTrue(QuizBuilder.build(listOf("a" to "1", "b" to "1", "c" to "1", "d" to "1")).isEmpty())
    }

    @Test fun quizHasFourOptionsWithCorrectOneMarked() {
        val cards = (1..6).map { "q$it" to "a$it" }
        val quiz = QuizBuilder.build(cards, count = 5, rnd = Random(1))
        assertEquals(5, quiz.size)
        quiz.forEach { q ->
            assertEquals(4, q.options.distinct().size)
            assertEquals("a" + q.prompt.removePrefix("q"), q.options[q.correctIndex])
        }
    }
}

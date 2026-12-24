package com.novanote.app.domain

import kotlin.math.roundToInt
import kotlin.random.Random

enum class Grade { Again, Hard, Good, Easy }

data class SrsState(val intervalDays: Int, val ease: Double, val reps: Int)

/** Simplified SM-2 spaced repetition. Pure Kotlin so it can be unit-tested. */
object Scheduler {
    const val MIN_EASE = 1.3
    const val NEW_EASE = 2.5
    private const val DAY_MS = 86_400_000L

    fun next(s: SrsState, g: Grade): SrsState = when (g) {
        Grade.Again -> SrsState(0, maxOf(MIN_EASE, s.ease - 0.2), 0)
        Grade.Hard -> SrsState(maxOf(1, (s.intervalDays * 1.2).roundToInt()), maxOf(MIN_EASE, s.ease - 0.15), s.reps + 1)
        Grade.Good -> SrsState(
            when (s.reps) {
                0 -> 1
                1 -> 3
                else -> maxOf(s.intervalDays + 1, (s.intervalDays * s.ease).roundToInt())
            },
            s.ease,
            s.reps + 1,
        )
        Grade.Easy -> SrsState(
            when (s.reps) {
                0 -> 3
                1 -> 5
                else -> maxOf(s.intervalDays + 2, (s.intervalDays * s.ease * 1.3).roundToInt())
            },
            s.ease + 0.15,
            s.reps + 1,
        )
    }

    /** "Again" cards come back in 10 minutes; everything else after the new interval. */
    fun dueAt(now: Long, s: SrsState, g: Grade): Long =
        if (g == Grade.Again) now + 10 * 60_000L else now + s.intervalDays * DAY_MS
}

data class QuizQuestion(val prompt: String, val options: List<String>, val correctIndex: Int)

object QuizBuilder {
    /** Multiple-choice questions from (front, back) pairs; wrong options are other cards' answers. */
    fun build(cards: List<Pair<String, String>>, count: Int = 10, rnd: Random = Random.Default): List<QuizQuestion> {
        val backs = cards.map { it.second }.distinct()
        if (backs.size < 4) return emptyList()
        return cards.shuffled(rnd).take(count).map { (front, back) ->
            val distractors = backs.filter { it != back }.shuffled(rnd).take(3)
            val options = (distractors + back).shuffled(rnd)
            QuizQuestion(front, options, options.indexOf(back))
        }
    }
}

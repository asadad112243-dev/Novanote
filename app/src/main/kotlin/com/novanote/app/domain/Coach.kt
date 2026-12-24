package com.novanote.app.domain

import com.novanote.app.data.FlashcardEntity
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

data class TopicStat(val topic: String, val cards: Int, val reviews: Int, val lapses: Int) {
    val missRate: Float get() = if (reviews == 0) 0f else lapses.toFloat() / reviews
}

/** Finds the topics the student keeps getting wrong, from flashcard review history. */
object WeakTopics {
    fun topicOf(c: FlashcardEntity): String = c.topic.ifBlank { c.deck }

    fun all(cards: List<FlashcardEntity>): List<TopicStat> =
        cards.groupBy { topicOf(it) }.map { (t, list) ->
            TopicStat(t, list.size, list.sumOf { it.reviews }, list.sumOf { it.lapses })
        }

    /** Topics with enough history and a high miss rate, worst first. */
    fun weak(cards: List<FlashcardEntity>, minReviews: Int = 3, minMissRate: Float = 0.25f): List<TopicStat> =
        all(cards).filter { it.reviews >= minReviews && it.lapses >= 1 && it.missRate >= minMissRate }
            .sortedWith(compareByDescending<TopicStat> { it.missRate }.thenByDescending { it.lapses })

    fun snippet(weak: List<TopicStat>, max: Int = 3): String =
        if (weak.isEmpty()) "" else "The student often gets these topics wrong; be extra clear on them: " +
            weak.take(max).joinToString("; ") { it.topic.take(60) } + "."
}

data class PlanDay(val epochDay: Long, val startPage: Int, val endPage: Int, val kind: String)

/** Spreads a book over the days before an exam, leaving the last days for revision. */
object StudyPlanner {
    const val STUDY = "study"
    const val REVISE = "revise"

    fun build(firstPage: Int, lastPage: Int, todayEpoch: Long, examEpoch: Long): List<PlanDay> {
        val totalDays = (examEpoch - todayEpoch).toInt()
        if (totalDays < 1 || lastPage < firstPage) return emptyList()
        val pages = lastPage - firstPage + 1
        val plannedRevise = when {
            totalDays >= 14 -> max(2, totalDays / 7)
            totalDays >= 5 -> 1
            else -> 0
        }
        val studyDays = max(1, totalDays - plannedRevise)
        val perDay = max(1, ceil(pages.toDouble() / studyDays).toInt())

        val out = ArrayList<PlanDay>()
        var page = firstPage
        var day = 0
        while (page <= lastPage && day < totalDays) {
            val end = min(lastPage, page + perDay - 1)
            out += PlanDay(todayEpoch + day, page, end, STUDY)
            page = end + 1
            day++
        }
        val reviseDays = totalDays - day
        if (reviseDays > 0) {
            val slice = max(1, ceil(pages.toDouble() / reviseDays).toInt())
            var p = firstPage
            for (i in 0 until reviseDays) {
                val e = min(lastPage, p + slice - 1)
                out += PlanDay(todayEpoch + day + i, p, e, REVISE)
                p = if (e >= lastPage) firstPage else e + 1
            }
        }
        return out
    }
}

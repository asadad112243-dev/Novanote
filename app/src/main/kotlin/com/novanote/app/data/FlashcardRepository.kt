package com.novanote.app.data

import com.novanote.app.domain.CardDraft
import com.novanote.app.domain.Grade
import com.novanote.app.domain.Scheduler
import com.novanote.app.domain.SrsState
import kotlinx.coroutines.flow.Flow

class FlashcardRepository(private val dao: FlashcardDao) {
    fun cards(): Flow<List<FlashcardEntity>> = dao.observeAll()
    suspend fun due(limit: Int = 50, topic: String? = null): List<FlashcardEntity> {
        val list = dao.due(System.currentTimeMillis(), 500)
        val filtered = if (topic == null) list else list.filter { (it.topic.ifBlank { it.deck }) == topic }
        return filtered.take(limit)
    }
    suspend fun all(): List<FlashcardEntity> = dao.all()
    suspend fun ofTopic(topic: String): List<FlashcardEntity> = dao.all().filter { (it.topic.ifBlank { it.deck }) == topic }

    /** Skips drafts whose front already exists in the deck. Returns how many were added. */
    suspend fun addDrafts(deck: String, drafts: List<CardDraft>, topic: String = ""): Int {
        val existing = dao.all().map { it.deck to it.front.lowercase() }.toSet()
        val now = System.currentTimeMillis()
        val fresh = drafts.filter { (deck to it.front.lowercase()) !in existing }
            .map { FlashcardEntity(deck = deck, front = it.front, back = it.back, createdAt = now, dueAt = now, topic = topic) }
        if (fresh.isNotEmpty()) dao.insertAll(fresh)
        return fresh.size
    }

    suspend fun review(card: FlashcardEntity, grade: Grade): FlashcardEntity {
        val now = System.currentTimeMillis()
        val next = Scheduler.next(SrsState(card.intervalDays, card.ease, card.reps), grade)
        val updated = card.copy(
            intervalDays = next.intervalDays, ease = next.ease, reps = next.reps,
            reviews = card.reviews + 1, lapses = card.lapses + if (grade == Grade.Again) 1 else 0,
            dueAt = Scheduler.dueAt(now, next, grade),
        )
        dao.update(updated)
        return updated
    }

    suspend fun delete(id: Long) = dao.delete(id)
}

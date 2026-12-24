package com.novanote.app.rag

import com.novanote.app.ai.ChatTemplates
import com.novanote.app.ai.ModelManager
import com.novanote.app.ai.ModelStatus
import com.novanote.app.ai.Prompts
import com.novanote.app.data.DocumentEntity
import com.novanote.app.data.FlashcardRepository
import com.novanote.app.domain.CardDraft
import com.novanote.app.domain.CardLineParser

/** What the card maker is doing right now, for the screen: [live] is the text the model has written so far. */
data class CardProgress(val step: Int, val total: Int, val added: Int, val live: String)

sealed interface CardOutcome {
    data class Created(val added: Int, val deck: String) : CardOutcome
    data object NotInBook : CardOutcome
    data class Failed(val message: String) : CardOutcome
}

/** Makes flashcards from a topic or a page range of a book, using only the book's own text. */
class TopicCardService(
    private val retriever: DocumentRetriever,
    private val flashcards: FlashcardRepository,
    private val manager: ModelManager,
) {
    companion object {
        const val MAX_REQUESTS = 5
        const val MAX_INPUT_CHARS = 2800
        const val CARDS_PER_REQUEST = 4

        /** Groups chunks (already in book order) into batches no larger than [maxChars]. */
        fun batches(chunks: List<Chunk>, maxChars: Int): List<List<Chunk>> {
            val out = ArrayList<List<Chunk>>()
            var cur = ArrayList<Chunk>()
            var used = 0
            for (c in chunks) {
                if (cur.isNotEmpty() && used + c.text.length > maxChars) { out += cur; cur = ArrayList(); used = 0 }
                cur += c
                used += c.text.length
            }
            if (cur.isNotEmpty()) out += cur
            return out
        }

        fun pageLabel(chunks: List<Chunk>): String {
            val a = chunks.minOf { it.page }
            val b = chunks.maxOf { it.page }
            return if (a == b) "p. $a" else "p. $a–$b"
        }
    }

    suspend fun fromTopic(doc: DocumentEntity, topic: String, onProgress: (CardProgress) -> Unit): CardOutcome {
        val hit = retriever.search(doc.id, topic, k = 12)
        if (!hit.relevant || hit.ranked.isEmpty()) return CardOutcome.NotInBook
        val chunks = hit.ranked.sortedWith(compareBy({ it.page }, { it.idx }))
        return generate(doc, topic, chunks, onProgress)
    }

    suspend fun fromPages(doc: DocumentEntity, pages: IntRange, onProgress: (CardProgress) -> Unit): CardOutcome {
        val chunks = retriever.inPages(doc.id, pages)
        if (chunks.isEmpty()) return CardOutcome.NotInBook
        val label = if (pages.first == pages.last) "page ${pages.first}" else "pages ${pages.first}–${pages.last}"
        return generate(doc, label, chunks, onProgress)
    }

    private suspend fun generate(doc: DocumentEntity, topic: String, chunks: List<Chunk>, onProgress: (CardProgress) -> Unit): CardOutcome {
        if (manager.status.value != ModelStatus.Ready) return CardOutcome.Failed("No chat model is loaded.")
        val maxChars = SummaryPlanner.targetChars(manager.loadedContext()).coerceAtMost(MAX_INPUT_CHARS)
        var groups = batches(chunks, maxChars)
        if (groups.size > MAX_REQUESTS) {
            // evenly sample instead of cutting off the end of the book
            groups = (0 until MAX_REQUESTS).map { groups[it * groups.size / MAX_REQUESTS] }
        }
        val deck = "${doc.title.take(40)}: ${topic.take(40)}"
        var added = 0
        var failure: String? = null
        val ran = manager.exclusive("Making cards") {
            for ((i, g) in groups.withIndex()) {
                onProgress(CardProgress(i, groups.size, added, ""))
                val prompt = ChatTemplates.build(
                    manager.loadedChatFormat(),
                    listOf("user" to Prompts.cardsUser(topic, g, CARDS_PER_REQUEST)),
                    Prompts.CARDS_SYSTEM,
                )
                val before = added
                val reply = manager.complete(prompt, 260, 0.3f) { text ->
                    onProgress(CardProgress(i, groups.size, before + CardLineParser.parse(text, final = false).size, text))
                }.getOrElse { failure = it.message; null } ?: break
                val where = pageLabel(g)
                val drafts = CardLineParser.parseAny(reply).map { CardDraft(it.front, "${it.back} ($where)") }
                added += flashcards.addDrafts(deck, drafts, topic = topic)
            }
            onProgress(CardProgress(groups.size, groups.size, added, ""))
        }
        return when {
            ran == null -> CardOutcome.Failed("The model is busy with another task. Try again in a moment.")
            added == 0 && failure != null -> CardOutcome.Failed(failure!!)
            added == 0 -> CardOutcome.Failed("The model did not produce usable cards. Try a more specific topic.")
            else -> CardOutcome.Created(added, deck)
        }
    }
}

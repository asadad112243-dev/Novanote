package com.novanote.app.rag

import kotlin.math.max
import kotlin.math.min

/** Pure helpers for hybrid (keyword + embedding) retrieval. No Android or I/O, so they are unit-testable. */
object Fusion {
    /** Dot product; vectors from the embedder are already L2-normalised, so this is cosine similarity. */
    fun cosine(a: FloatArray, b: FloatArray): Float {
        if (a.size != b.size || a.isEmpty()) return -1f
        var s = 0f
        for (i in a.indices) s += a[i] * b[i]
        return s
    }

    /** Reciprocal rank fusion of several best-first rankings of item ids. Returns ids, best first. */
    fun rrf(rankings: List<List<Int>>, k: Int = 60): List<Int> {
        val score = HashMap<Int, Double>()
        for (r in rankings) r.forEachIndexed { rank, id -> score[id] = (score[id] ?: 0.0) + 1.0 / (k + rank + 1) }
        return score.entries.sortedByDescending { it.value }.map { it.key }
    }
}

enum class QuestionKind { Global, Specific }

object QueryRouter {
    private val global = Regex(
        "(?i)\\b(summar(y|ize|ise|ies)|overview|outline|tl;?dr|gist|" +
            "main (idea|point|theme|argument)s?|key (point|takeaway|idea|theme)s?|" +
            "what (is|was) (this|the) (book|document|text|chapter|paper|pdf) (about|on)|" +
            "(whole|entire) (book|document|text))\\b",
    )
    private val pages = Regex("(?i)\\bpages?\\.?\\s*(\\d{1,5})\\s*(?:-|–|to|and)\\s*(\\d{1,5})")
    private val onePage = Regex("(?i)\\b(?:pages?|p\\.)\\s*(\\d{1,5})\\b")

    private val broad = Regex(
        "(?i)\\b(compar(e|ing|ison)|contrast|differen(ce|ces|t)|differ|disagree|relat(e|es|ed|ionship)|connect(ed|ion|ions)?|" +
            "similar(ity|ities)?|across|overall|themes?|common|link(s|ed)? between|how do(es)? .{1,40} (affect|influence|depend))\\b",
    )

    /** Questions that need evidence from several different parts of the book, not one exact fact. */
    fun isBroad(question: String): Boolean = broad.containsMatchIn(question)

    fun classify(question: String): QuestionKind =
        if (global.containsMatchIn(question)) QuestionKind.Global else QuestionKind.Specific

    /** "pages 10-20", "page 7", "p. 7" -> page range, otherwise null. */
    fun pageRange(question: String): IntRange? {
        pages.find(question)?.let { m ->
            val a = m.groupValues[1].toInt()
            val b = m.groupValues[2].toInt()
            return min(a, b)..max(a, b)
        }
        onePage.find(question)?.let { return it.groupValues[1].toInt().let { p -> p..p } }
        return null
    }

    /** A short follow-up such as "and its function?" has no searchable subject; borrow the previous question. */
    fun retrievalQuery(question: String, previousUserQuestion: String?): String {
        val words = Tokenizer.tokens(question).size
        return if (words < 3 && previousUserQuestion != null) "$previousUserQuestion $question" else question
    }
}

/** Decides how much retrieved text fits in the model's context. Token counts are estimates (chars / 3.2). */
object ContextBudget {
    const val CHARS_PER_TOKEN = 3.2

    /** Most passage text sent with one question (characters). More does not help a small model; it only delays the answer. */
    const val CAP_ASK = 4200
    const val CAP_EXPLAIN = 5000
    const val CAP_BROAD = 6500

    fun passageChars(contextTokens: Int, historyChars: Int, questionChars: Int, answerTokens: Int = 512, overheadTokens: Int = 260): Int {
        val used = overheadTokens + answerTokens + ((historyChars + questionChars) / CHARS_PER_TOKEN).toInt()
        return max(0, ((contextTokens - used) * CHARS_PER_TOKEN).toInt())
    }

    /** Takes chunks in priority order while they fit, then returns them in book order. */
    fun pack(rankedByPriority: List<Chunk>, maxChars: Int): List<Chunk> {
        val out = ArrayList<Chunk>()
        var used = 0
        for (c in rankedByPriority) {
            val cost = c.text.length + 12
            if (used + cost > maxChars) continue
            if (out.any { it.documentId == c.documentId && it.idx == c.idx && it.page == c.page && it.text == c.text }) continue
            out += c
            used += cost
        }
        return out.sortedWith(compareBy({ it.page }, { it.idx }))
    }
}

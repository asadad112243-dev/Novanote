package com.novanote.app.rag

/** A run of consecutive pages (or a piece of one long page) and its text. */
data class Piece(val startPage: Int, val endPage: Int, val text: String)

/** Splits a book into model-sized sections and groups summaries for the next round. Pure, so it is unit-testable. */
object SummaryPlanner {
    /** Characters of source text per request, from the model's context (leaves room for the prompt and the reply). */
    fun targetChars(contextTokens: Int): Int = ((contextTokens - 900) * 3.0).toInt().coerceIn(2500, 6000)

    fun sections(pages: List<Pair<Int, String>>, target: Int): List<Piece> {
        val out = ArrayList<Piece>()
        val sb = StringBuilder()
        var start = -1
        var end = -1
        fun flush() {
            if (sb.isNotBlank()) out += Piece(start, end, sb.toString().trim())
            sb.clear()
            start = -1
        }
        for ((n, raw) in pages) {
            val text = raw.trim()
            if (text.isEmpty()) continue
            val piece = "[p. $n] $text\n\n"
            if (piece.length > target) {
                flush()
                splitLong(text, target - 12).forEach { out += Piece(n, n, "[p. $n] $it") }
                continue
            }
            if (sb.isNotEmpty() && sb.length + piece.length > target) flush()
            if (sb.isEmpty()) start = n
            end = n
            sb.append(piece)
        }
        flush()
        return out
    }

    private fun splitLong(text: String, size: Int): List<String> {
        val parts = ArrayList<String>()
        var i = 0
        while (i < text.length) {
            var e = minOf(i + size, text.length)
            if (e < text.length) {
                val sp = text.lastIndexOf(' ', e)
                if (sp > i + size / 2) e = sp
            }
            parts += text.substring(i, e).trim()
            i = e
        }
        return parts.filter { it.isNotEmpty() }
    }

    /** Packs consecutive summaries into groups whose combined text fits [maxChars] (a group has at least one item). */
    fun groups(items: List<Piece>, maxChars: Int): List<List<Piece>> {
        val out = ArrayList<List<Piece>>()
        var cur = ArrayList<Piece>()
        var used = 0
        for (p in items) {
            if (cur.isNotEmpty() && used + p.text.length + 24 > maxChars) {
                out += cur
                cur = ArrayList()
                used = 0
            }
            cur += p
            used += p.text.length + 24
        }
        if (cur.isNotEmpty()) out += cur
        return out
    }
}

/**
 * Keeps the most informative sentences of each page, so a "quick" summary reads about 40% of the book.
 * Pure frequency scoring (no model): a sentence full of the book's recurring content words scores high,
 * short fragments and filler score low. Kept sentences stay in their original order.
 */
object Extractive {
    private val sentenceSplit = Regex("(?<=[.!?])\\s+|\\n{2,}")

    fun termFrequencies(pages: List<Pair<Int, String>>): Map<String, Int> {
        val tf = HashMap<String, Int>()
        for ((_, text) in pages) for (t in Tokenizer.tokens(text)) tf[t] = (tf[t] ?: 0) + 1
        return tf
    }

    fun trim(text: String, keep: Double, tf: Map<String, Int>): String {
        val sentences = text.split(sentenceSplit).map { it.trim() }.filter { it.isNotEmpty() }
        if (sentences.size <= 2) return text
        val n = Math.ceil(sentences.size * keep).toInt().coerceIn(1, sentences.size)
        val scored = sentences.mapIndexed { i, s ->
            val toks = Tokenizer.tokens(s)
            // sum of how common each word is in the book, damped by length so long sentences do not always win
            val score = if (toks.isEmpty()) 0.0 else toks.sumOf { Math.log(1.0 + (tf[it] ?: 0)) } / Math.sqrt(toks.size.toDouble())
            i to score
        }
        val chosen = scored.sortedByDescending { it.second }.take(n).map { it.first }.toSet()
        return sentences.filterIndexed { i, _ -> i in chosen }.joinToString(" ")
    }
}

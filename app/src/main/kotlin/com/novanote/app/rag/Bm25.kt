package com.novanote.app.rag

import kotlin.math.ln

/** [idx] is the chunk position in the book (0 when unknown), so neighbours can be found. */
data class Chunk(val documentId: Long, val page: Int, val text: String, val idx: Int = 0)

object Tokenizer {
    private val splitter = Regex("[^\\p{L}\\p{N}]+")
    private val stop = setOf(
        "the", "an", "and", "or", "of", "to", "in", "on", "for", "is", "are", "was", "were", "be", "it",
        "this", "that", "with", "as", "by", "at", "from", "what", "which", "who", "how", "why", "do",
        "does", "did", "can", "you", "me", "my", "about",
    )

    fun tokens(s: String): List<String> =
        s.lowercase().split(splitter).filter { it.length > 1 && it !in stop }
}

object Chunker {
    /** Splits one page into ~[size]-char windows that overlap by [overlap], preferring to cut at spaces. */
    fun chunkPage(documentId: Long, page: Int, text: String, size: Int = 900, overlap: Int = 150): List<Chunk> {
        val t = text.replace(Regex("[ \\t]+"), " ").trim()
        if (t.isEmpty()) return emptyList()
        if (t.length <= size) return listOf(Chunk(documentId, page, t))
        val out = mutableListOf<Chunk>()
        var start = 0
        while (start < t.length) {
            var end = minOf(start + size, t.length)
            if (end < t.length) {
                val space = t.lastIndexOf(' ', end)
                if (space > start + size - overlap) end = space
            }
            val piece = t.substring(start, end).trim()
            if (piece.isNotEmpty()) out += Chunk(documentId, page, piece)
            if (end >= t.length) break
            start = maxOf(end - overlap, start + 1)
        }
        return out
    }
}

/** In-memory BM25 ranking over chunks. Pure Kotlin, so it is unit-testable without Android. */
class Bm25Index(private val chunks: List<Chunk>, private val k1: Double = 1.5, private val b: Double = 0.75) {
    private val termFreqs: List<Map<String, Int>> = chunks.map { c -> Tokenizer.tokens(c.text).groupingBy { it }.eachCount() }
    private val lengths: IntArray = IntArray(chunks.size) { termFreqs[it].values.sum() }
    private val avgLen: Double = if (chunks.isEmpty()) 1.0 else maxOf(1.0, lengths.average())
    private val docFreq: Map<String, Int> = HashMap<String, Int>().also { df ->
        termFreqs.forEach { tf -> tf.keys.forEach { term -> df[term] = (df[term] ?: 0) + 1 } }
    }

    fun search(query: String, k: Int): List<Chunk> = rank(query, k).map { chunks[it] }

    /** Indices into the chunk list, best first. */
    fun rank(query: String, k: Int): List<Int> {
        val terms = Tokenizer.tokens(query).distinct()
        if (terms.isEmpty() || chunks.isEmpty()) return emptyList()
        val n = chunks.size
        val scores = DoubleArray(n)
        for (term in terms) {
            val df = docFreq[term] ?: continue
            val idf = ln(1.0 + (n - df + 0.5) / (df + 0.5))
            for (i in 0 until n) {
                val tf = termFreqs[i][term] ?: continue
                val denom = tf + k1 * (1 - b + b * lengths[i] / avgLen)
                scores[i] += idf * tf * (k1 + 1) / denom
            }
        }
        return chunks.indices.filter { scores[it] > 0 }.sortedByDescending { scores[it] }.take(k)
    }

    /** Evenly spaced chunks, used when the question has no searchable words (e.g. "summarize this"). */
    fun spread(k: Int): List<Chunk> =
        if (chunks.size <= k) chunks else (0 until k).map { chunks[it * chunks.size / k] }
}

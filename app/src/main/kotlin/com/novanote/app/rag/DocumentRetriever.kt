package com.novanote.app.rag

import com.novanote.app.data.BookRepository
import com.novanote.app.data.DocumentRepository
import com.novanote.app.data.VectorCodec
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class Retrieval(
    /** Best first. Includes the neighbour of the top hits, so answers keep their surrounding context. */
    val ranked: List<Chunk>,
    val usedEmbeddings: Boolean,
    val bestCosine: Float?,
    /** False when nothing in the book looks related to the question. */
    val relevant: Boolean,
)

/**
 * Hybrid search over one book: BM25 keywords + embedding similarity, merged with reciprocal rank fusion.
 * Works with keywords alone until the book's search index (embeddings) has been built.
 *
 * @param embed embeds text with the active embedding model; null when none is loaded.
 * @param activeModel id of the active embedding model, or null.
 * @param threshold cosine similarity below which a question counts as "not in the book" (unless keywords match).
 */
class DocumentRetriever(
    private val docs: DocumentRepository,
    private val books: BookRepository,
    private val embed: suspend (text: String, isQuery: Boolean) -> FloatArray?,
    private val activeModel: () -> String?,
    private val threshold: () -> Float,
) {
    private class Index(val chunks: List<Chunk>, val vectors: Array<FloatArray?>, val bm25: Bm25Index, val model: String?, val embeddedCount: Int, val graph: KnnGraph?)

    private val mutex = Mutex()
    private val cache = HashMap<Long, Index>()

    /**
     * @param broad for questions that need several different parts of the book: starts from the best hits, adds
     *   passages linked to them by meaning, then keeps a varied set instead of near-duplicates.
     */
    suspend fun search(documentId: Long, query: String, k: Int = 6, pages: IntRange? = null, broad: Boolean = false): Retrieval {
        val index = indexFor(documentId)
        val allowed = index.chunks.indices.filter { pages == null || index.chunks[it].page in pages }
        if (allowed.isEmpty()) return Retrieval(emptyList(), false, null, false)
        val allowedSet = allowed.toHashSet()

        val keyword = index.bm25.rank(query, 30).filter { it in allowedSet }

        var vectorRank = emptyList<Int>()
        var best: Float? = null
        var qVec: FloatArray? = null
        val embeddedShare = index.vectors.count { it != null }.toDouble() / index.vectors.size
        if (index.model != null && embeddedShare >= 0.5) {
            val q = runCatching { embed(query, true) }.getOrNull()
            if (q != null) {
                qVec = q
                val scored = allowed.mapNotNull { i -> index.vectors[i]?.let { v -> i to Fusion.cosine(q, v) } }
                    .sortedByDescending { it.second }
                vectorRank = scored.take(30).map { it.first }
                best = scored.firstOrNull()?.second
            }
        }

        val fused = if (vectorRank.isNotEmpty()) Fusion.rrf(listOf(vectorRank, keyword)) else keyword
        val top = fused.take(k)

        val qTerms = Tokenizer.tokens(query).distinct()
        val overlap = top.take(3).maxOfOrNull { i ->
            val words = Tokenizer.tokens(index.chunks[i].text).toHashSet()
            qTerms.count { it in words }
        } ?: 0
        val strongKeyword = qTerms.isNotEmpty() && overlap >= min(2, qTerms.size)
        val relevant = when {
            qTerms.isEmpty() -> true // "summarize this": nothing to match on, so do not refuse
            best != null -> best >= threshold() || strongKeyword
            else -> strongKeyword
        }

        val useBroad = broad && fused.isNotEmpty()
        val picked = when {
            top.isEmpty() -> spread(allowed, k)
            useBroad -> broadSelect(index, fused, allowedSet, qVec, k)
            else -> top
        }
        val chosen = LinkedHashSet<Int>(picked)
        // continuity: the chunk after each of the two best hits, so an answer is not cut mid-explanation
        if (!useBroad) for (i in picked.take(2)) if (i + 1 < index.chunks.size && (i + 1) in allowedSet) chosen += i + 1
        return Retrieval(chosen.map { index.chunks[it] }, best != null, best, relevant)
    }

    private fun broadSelect(index: Index, fused: List<Int>, allowed: Set<Int>, q: FloatArray?, k: Int): List<Int> {
        val candidates = LinkedHashSet<Int>(fused.take(20))
        val graph = index.graph
        if (graph != null && q != null) {
            for (seed in fused.take(5)) for (n in graph.neighborsOf(seed)) if (n in allowed) candidates += n
        }
        val rank = HashMap<Int, Int>()
        fused.forEachIndexed { r, id -> rank[id] = r }
        val relevance = { i: Int ->
            val v = index.vectors[i]
            if (q != null && v != null) Fusion.cosine(q, v) else 1f - (rank[i] ?: 20) / 40f
        }
        val similarity = { a: Int, b: Int ->
            val va = index.vectors[a]
            val vb = index.vectors[b]
            if (va != null && vb != null) Fusion.cosine(va, vb) else 0f
        }
        return Diversity.mmr(candidates.toList(), relevance, similarity, k)
    }

    /** Chunks of the pages in [pages], in book order (for "make cards from pages 10-20"). */
    suspend fun inPages(documentId: Long, pages: IntRange): List<Chunk> =
        indexFor(documentId).chunks.filter { it.page in pages }

    suspend fun allChunks(documentId: Long): List<Chunk> = indexFor(documentId).chunks

    private fun spread(allowed: List<Int>, k: Int): List<Int> =
        if (allowed.size <= k) allowed else (0 until k).map { allowed[it * allowed.size / k] }

    private suspend fun indexFor(documentId: Long): Index = mutex.withLock {
        val model = activeModel()
        val embedded = if (model != null) books.embeddedCount(documentId, model) else 0
        val cached = cache[documentId]
        if (cached != null && cached.model == model && cached.embeddedCount == embedded) return@withLock cached
        withContext(Dispatchers.Default) {
            books.ensureChunks(documentId, docs.pagesOnce(documentId))
            val rows = books.chunks(documentId)
            val chunks = rows.map { Chunk(it.documentId, it.page, it.text, it.idx) }
            val vectors = Array(rows.size) { i ->
                val r = rows[i]
                if (model != null && r.embedModel == model && r.embedding != null) VectorCodec.fromBytes(r.embedding) else null
            }
            val graph = if (model != null) books.graph(documentId)
                ?.takeIf { it.model == model && it.chunkCount == chunks.size }
                ?.let { KnnGraph.decode(it.data) } else null
            Index(chunks, vectors, Bm25Index(chunks), model, embedded, graph).also { cache[documentId] = it }
        }
    }

    fun forget(documentId: Long) { cache.remove(documentId) }
}

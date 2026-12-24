package com.novanote.app.rag

import java.nio.ByteBuffer
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** Links between passages that mean similar things. [neighbors] and [weights] are indexed by chunk position. */
class KnnGraph(val neighbors: Array<IntArray>, val weights: Array<FloatArray>) {
    val size: Int get() = neighbors.size
    val linkCount: Int get() = neighbors.sumOf { it.size } / 2

    fun neighborsOf(i: Int): IntArray = neighbors.getOrNull(i) ?: IntArray(0)

    fun encode(): ByteArray {
        var bytes = 4
        for (n in neighbors) bytes += 4 + n.size * 8
        val b = ByteBuffer.allocate(bytes)
        b.putInt(neighbors.size)
        for (i in neighbors.indices) {
            b.putInt(neighbors[i].size)
            for (j in neighbors[i].indices) { b.putInt(neighbors[i][j]); b.putFloat(weights[i][j]) }
        }
        return b.array()
    }

    companion object {
        /** Null when the bytes are damaged, so a bad row can never crash a search. */
        fun decode(data: ByteArray): KnnGraph? = runCatching {
            val b = ByteBuffer.wrap(data)
            val n = b.getInt()
            require(n in 0..5_000_000)
            val ids = Array(n) { IntArray(0) }
            val ws = Array(n) { FloatArray(0) }
            for (i in 0 until n) {
                val c = b.getInt()
                require(c in 0..1000)
                ids[i] = IntArray(c)
                ws[i] = FloatArray(c)
                for (j in 0 until c) { ids[i][j] = b.getInt(); ws[i][j] = b.getFloat() }
            }
            KnnGraph(ids, ws)
        }.getOrNull()
    }
}

/**
 * Builds the passage graph from stored embeddings alone. No language model is involved, so it is cheap
 * enough to run on a phone. Each passage is linked to its closest *non-adjacent* passages (adjacent ones
 * are already pulled in by the retriever), and links are made two-way.
 */
object GraphBuilder {
    class Edges(val ids: IntArray, val sims: FloatArray)

    /** Best [k] partners for rows in [from, until). Rows compare against every [stride]-th row (stride > 1 only for huge books). */
    fun topLinks(vectors: Array<FloatArray?>, from: Int, until: Int, k: Int, minSim: Float, stride: Int): Array<Edges?> {
        val n = vectors.size
        return Array(until - from) { off ->
            val i = from + off
            val vi = vectors[i]
            if (vi == null) {
                null
            } else {
                val ids = IntArray(k) { -1 }
                val sims = FloatArray(k) { Float.NEGATIVE_INFINITY }
                var j = if (stride > 1) i % stride else 0
                while (j < n) {
                    val vj = vectors[j]
                    if (vj != null && kotlin.math.abs(j - i) > 1) {
                        val s = Fusion.cosine(vi, vj)
                        if (s >= minSim) {
                            var worst = 0
                            for (t in 1 until k) if (sims[t] < sims[worst]) worst = t
                            if (s > sims[worst]) { sims[worst] = s; ids[worst] = j }
                        }
                    }
                    j += stride
                }
                Edges(ids, sims)
            }
        }
    }

    /** Merges per-row links into a two-way graph, keeping at most 2k strongest links per passage. */
    fun assemble(n: Int, raw: List<Edges?>, k: Int): KnnGraph {
        val adj = Array(n) { HashMap<Int, Float>() }
        for (i in 0 until n) {
            val e = raw.getOrNull(i) ?: continue
            for (t in e.ids.indices) {
                val j = e.ids[t]
                if (j < 0) continue
                val s = e.sims[t]
                if ((adj[i][j] ?: -1f) < s) adj[i][j] = s
                if ((adj[j][i] ?: -1f) < s) adj[j][i] = s
            }
        }
        val ids = Array(n) { IntArray(0) }
        val ws = Array(n) { FloatArray(0) }
        for (i in 0 until n) {
            val top = adj[i].entries.sortedByDescending { it.value }.take(2 * k)
            ids[i] = IntArray(top.size) { top[it].key }
            ws[i] = FloatArray(top.size) { top[it].value }
        }
        return KnnGraph(ids, ws)
    }

    /** Parallel build. Exact for books up to [maxCompare] passages; larger books compare against an even sample. */
    suspend fun build(vectors: Array<FloatArray?>, k: Int = 5, minSim: Float = 0.5f, maxCompare: Int = 4000): KnnGraph {
        val n = vectors.size
        if (n == 0) return KnnGraph(emptyArray(), emptyArray())
        val stride = max(1, (n + maxCompare - 1) / maxCompare)
        val workers = max(1, Runtime.getRuntime().availableProcessors() - 1)
        val block = max(1, n / (workers * 4))
        val raw = coroutineScope {
            (0 until n step block).map { from ->
                async(Dispatchers.Default) { topLinks(vectors, from, minOf(n, from + block), k, minSim, stride).toList() }
            }.awaitAll().flatten()
        }
        return assemble(n, raw, k)
    }
}

/** Picks passages that are relevant *and* different from each other (maximal marginal relevance). */
object Diversity {
    fun mmr(
        candidates: List<Int>,
        relevance: (Int) -> Float,
        similarity: (Int, Int) -> Float,
        k: Int,
        lambda: Float = 0.7f,
    ): List<Int> {
        val remaining = candidates.distinct().toMutableList()
        val chosen = ArrayList<Int>()
        while (chosen.size < k && remaining.isNotEmpty()) {
            var best = remaining[0]
            var bestScore = Float.NEGATIVE_INFINITY
            for (c in remaining) {
                val redundancy = chosen.maxOfOrNull { similarity(c, it) } ?: 0f
                val score = lambda * relevance(c) - (1 - lambda) * redundancy
                if (score > bestScore) { bestScore = score; best = c }
            }
            chosen += best
            remaining.remove(best)
        }
        return chosen
    }
}

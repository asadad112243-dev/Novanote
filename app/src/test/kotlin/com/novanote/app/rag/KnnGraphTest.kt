package com.novanote.app.rag

import kotlin.math.sqrt
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KnnGraphTest {
    private fun unit(x: Float, y: Float): FloatArray {
        val n = sqrt(x * x + y * y)
        return floatArrayOf(x / n, y / n)
    }

    // positions 0, 2, 4 are about topic A; 1 and 3 are about topic B
    private val vectors: Array<FloatArray?> = arrayOf(
        unit(1f, 0f), unit(0f, 1f), unit(0.98f, 0.2f), unit(0.2f, 0.98f), unit(0.96f, 0.28f),
    )

    @Test fun linksConnectSimilarPassagesAndSkipAdjacentOnes() {
        val raw = GraphBuilder.topLinks(vectors, 0, 5, k = 2, minSim = 0.8f, stride = 1).toList()
        val g = GraphBuilder.assemble(5, raw, 2)
        assertEquals(setOf(2, 4), g.neighborsOf(0).toSet())
        assertTrue(1 !in g.neighborsOf(0)) // adjacent / different topic
        assertTrue(0 in g.neighborsOf(4)) // links are two-way
        assertEquals(setOf(3), g.neighborsOf(1).toSet() - setOf(0, 2, 4)) // B links to B only
    }

    @Test fun parallelBuildMatchesTheSimpleBuild() = runBlocking {
        val g = GraphBuilder.build(vectors, k = 2, minSim = 0.8f)
        assertEquals(setOf(2, 4), g.neighborsOf(0).toSet())
    }

    @Test fun missingVectorsAreIgnored() {
        val withGap = vectors.copyOf().also { it[2] = null }
        val g = GraphBuilder.assemble(5, GraphBuilder.topLinks(withGap, 0, 5, 2, 0.8f, 1).toList(), 2)
        assertEquals(setOf(4), g.neighborsOf(0).toSet())
        assertEquals(0, g.neighborsOf(2).size)
    }

    @Test fun graphSurvivesStorageAndDamagedDataIsRejected() {
        val g = GraphBuilder.assemble(5, GraphBuilder.topLinks(vectors, 0, 5, 2, 0.8f, 1).toList(), 2)
        val back = KnnGraph.decode(g.encode())!!
        assertEquals(g.size, back.size)
        for (i in 0 until g.size) assertTrue(g.neighborsOf(i).contentEquals(back.neighborsOf(i)))
        assertNull(KnnGraph.decode(ByteArray(3)))
    }

    @Test fun mmrPrefersADifferentPassageOverANearDuplicate() {
        val rel = mapOf(0 to 0.9f, 1 to 0.88f, 2 to 0.6f)
        val sim = { a: Int, b: Int -> if (setOf(a, b) == setOf(0, 1)) 1.0f else 0.1f }
        assertEquals(listOf(0, 2), Diversity.mmr(listOf(0, 1, 2), { rel.getValue(it) }, sim, 2))
    }

    @Test fun broadQuestionsAreRecognised() {
        assertTrue(QueryRouter.isBroad("Compare mitosis and meiosis"))
        assertTrue(QueryRouter.isBroad("How do the chapters relate to each other?"))
        assertFalse(QueryRouter.isBroad("What is mitosis?"))
    }
}

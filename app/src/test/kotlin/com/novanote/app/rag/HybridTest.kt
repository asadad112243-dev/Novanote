package com.novanote.app.rag

import com.novanote.app.data.VectorCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HybridTest {
    @Test fun cosineOfSameVectorIsOneAndOrthogonalIsZero() {
        val a = floatArrayOf(1f, 0f)
        assertEquals(1f, Fusion.cosine(a, a), 1e-5f)
        assertEquals(0f, Fusion.cosine(a, floatArrayOf(0f, 1f)), 1e-5f)
    }

    @Test fun rrfPrefersItemsRankedWellByBothLists() {
        assertEquals(listOf(1, 3, 2), Fusion.rrf(listOf(listOf(1, 2, 3), listOf(3, 1))))
    }

    @Test fun vectorsSurviveStorage() {
        val v = floatArrayOf(0.25f, -1.5f, 3f)
        assertTrue(v.contentEquals(VectorCodec.fromBytes(VectorCodec.toBytes(v))))
    }

    @Test fun routerSeparatesWholeBookFromSpecificQuestions() {
        assertEquals(QuestionKind.Global, QueryRouter.classify("Summarize this chapter"))
        assertEquals(QuestionKind.Global, QueryRouter.classify("What is this book about?"))
        assertEquals(QuestionKind.Specific, QueryRouter.classify("What is mitosis?"))
    }

    @Test fun routerReadsPageRanges() {
        assertEquals(10..20, QueryRouter.pageRange("explain pages 10-20"))
        assertEquals(7..7, QueryRouter.pageRange("what is on page 7"))
        assertEquals(7..7, QueryRouter.pageRange("see p. 7"))
        assertNull(QueryRouter.pageRange("what is osmosis"))
    }

    @Test fun shortFollowUpBorrowsThePreviousQuestion() {
        assertTrue("mitosis" in QueryRouter.retrievalQuery("and its function?", "What is mitosis?"))
        val full = "Explain the stages of mitosis in detail"
        assertEquals(full, QueryRouter.retrievalQuery(full, "something else"))
    }

    @Test fun budgetShrinksWithSmallContext() {
        assertTrue(ContextBudget.passageChars(4096, 0, 100) > 10_000)
        assertTrue(ContextBudget.passageChars(1024, 0, 100) in 1..1500)
        assertEquals(0, ContextBudget.passageChars(512, 0, 100))
    }

    @Test fun packKeepsBestFirstThenReturnsBookOrder() {
        val a = Chunk(1, 5, "a".repeat(100), 5)
        val b = Chunk(1, 2, "b".repeat(100), 2)
        val c = Chunk(1, 9, "c".repeat(100), 9)
        val packed = ContextBudget.pack(listOf(a, b, c), 240) // room for two
        assertEquals(listOf(b, a), packed)
    }
}

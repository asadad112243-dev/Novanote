package com.novanote.app.rag

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RetrievalTest {
    @Test fun shortPageIsOneChunk() {
        assertEquals(1, Chunker.chunkPage(1, 1, "Short page.").size)
    }

    @Test fun blankPageHasNoChunks() {
        assertTrue(Chunker.chunkPage(1, 1, "   \n ").isEmpty())
    }

    @Test fun longPageIsSplitWithoutLosingWords() {
        val text = (1..400).joinToString(" ") { "word$it" }
        val chunks = Chunker.chunkPage(1, 2, text)
        assertTrue(chunks.size > 1)
        assertTrue(chunks.all { it.page == 2 })
        val joined = chunks.joinToString(" ") { it.text }
        assertTrue((1..400).all { "word$it" in joined })
    }

    @Test fun bm25RanksMatchingChunkFirst() {
        val chunks = listOf(
            Chunk(1, 1, "Mitosis produces two identical daughter cells during cell division."),
            Chunk(1, 2, "The Treaty of Versailles was signed in 1919."),
            Chunk(1, 3, "Meiosis creates genetic variation in gametes."),
        )
        val hits = Bm25Index(chunks).search("What does mitosis produce?", 2)
        assertEquals(1, hits.first().page)
    }

    @Test fun queryWithNoSearchableWordsReturnsNothingSoCallersCanFallBack() {
        val index = Bm25Index(listOf(Chunk(1, 1, "alpha beta")))
        assertTrue(index.search("what is this", 3).isEmpty())
        assertEquals(1, index.spread(3).size)
    }
}

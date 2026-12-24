package com.novanote.app.rag

import com.novanote.app.ai.ChatFormat
import com.novanote.app.ai.ChatTemplates
import com.novanote.app.data.TextImport
import com.novanote.app.domain.CardDraft
import com.novanote.app.domain.CardLineParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeedFeaturesTest {
    // ---- cards as lines ----
    @Test fun lineCardsAreParsedAndTheUnfinishedOneIsHeldBack() {
        val text = "Q: What does DNS do?\nA: It maps names to IP addresses.\n\nQ: What is a router?\nA: A device that forw"
        assertEquals(listOf(CardDraft("What does DNS do?", "It maps names to IP addresses.")), CardLineParser.parse(text, final = false))
        assertEquals(2, CardLineParser.parse(text, final = true).size)
    }

    @Test fun lineCardsIgnoreChatterAndNumbering() {
        val text = "Sure!\n1. Question: What is RAM?\nAnswer: Short-term memory.\n\nHope this helps!"
        val cards = CardLineParser.parse(text, final = true)
        assertEquals(listOf(CardDraft("What is RAM?", "Short-term memory.")), cards)
    }

    @Test fun jsonStillWorksAsFallback() {
        val cards = CardLineParser.parseAny("[{\"front\":\"Q1\",\"back\":\"A1\"}]")
        assertEquals(listOf(CardDraft("Q1", "A1")), cards)
        assertTrue(CardLineParser.parseAny("nothing useful").isEmpty())
    }

    // ---- quick summary ----
    @Test fun quickModeKeepsRoughlyTheRequestedShareInOrder() {
        val page = (1..10).joinToString(" ") { "Sentence $it about virtualization and the hypervisor layer." } +
            " Filler words here ok."
        val tf = Extractive.termFrequencies(listOf(1 to page))
        val out = Extractive.trim(page, 0.4, tf)
        val kept = out.split(Regex("(?<=[.!?])\\s+"))
        assertTrue(kept.size in 3..6)
        assertTrue(out.length < page.length)
        // original order is preserved
        val nums = Regex("Sentence (\\d+)").findAll(out).map { it.groupValues[1].toInt() }.toList()
        assertEquals(nums.sorted(), nums)
    }

    @Test fun quickModeNeverEmptiesAPage() {
        val tf = Extractive.termFrequencies(listOf(1 to "One. Two."))
        assertEquals("One. Two.", Extractive.trim("One. Two.", 0.4, tf))
    }

    // ---- text import ----
    @Test fun markdownIsReducedToWords() {
        val md = "# Title\n\nSome **bold** and *italic* text with a [link](http://x.y) and `code`.\n\n```kotlin\nval a = 1\n```\n"
        val p = TextImport.plain(md)
        assertTrue(p.startsWith("Title"))
        assertTrue("Some bold and italic text with a link and code." in p)
        assertFalse("**" in p || "](" in p || "```" in p)
    }

    @Test fun textIsSplitIntoPagesAtParagraphEnds() {
        val text = (1..30).joinToString("\n\n") { "Paragraph $it " + "word ".repeat(60).trim() }
        val pages = TextImport.pages(text, 1000)
        assertTrue(pages.size > 3)
        assertTrue(pages.all { it.length <= 1000 })
        assertTrue(pages.all { !it.endsWith("wor") })
        assertEquals(30, pages.sumOf { Regex("Paragraph \\d+").findAll(it).count() })
    }

    @Test fun oneHugeParagraphStillSplits() {
        val pages = TextImport.pages("word ".repeat(2000), 1000)
        assertTrue(pages.size >= 10 && pages.all { it.length <= 1000 })
    }

    @Test fun fileTypesAreRecognised() {
        assertTrue(TextImport.isText("notes.MD") && TextImport.isText("a.txt") && TextImport.isText("b.markdown"))
        assertFalse(TextImport.isText("book.pdf") || TextImport.isText("noextension"))
        assertEquals("My notes", TextImport.titleOf("My notes.md"))
    }

    // ---- Qwen3 ----
    @Test fun qwen3TemplateTurnsThinkingOff() {
        val qwen3 = "{%- if enable_thinking is defined and enable_thinking is false %}<|im_start|>assistant\n<think>\n\n</think>"
        assertEquals(ChatFormat.ChatMlNoThink, ChatTemplates.detect(qwen3))
        assertEquals(ChatFormat.ChatMl, ChatTemplates.detect("<|im_start|>{{x}}"))
        val prompt = ChatTemplates.build(ChatFormat.ChatMlNoThink, listOf("user" to "hi"), "Be brief.")
        assertTrue(prompt.endsWith("<|im_start|>assistant\n<think>\n\n</think>\n\n"))
    }
}

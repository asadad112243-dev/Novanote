package com.novanote.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CardGeneratorTest {
    @Test fun headingWithBodyBecomesACard() {
        val cards = CardGenerator.fromMarkdown("## Mitosis\n\nCell division that makes two identical cells.")
        assertTrue(cards.any { it.front == "Explain: Mitosis" && it.back.startsWith("Cell division") })
    }

    @Test fun termDefinitionLine() {
        val cards = CardGenerator.fromMarkdown("Osmosis: movement of water across a membrane")
        assertEquals(CardDraft("What is Osmosis?", "movement of water across a membrane"), cards.single())
    }

    @Test fun boldBecomesCloze() {
        val cards = CardGenerator.fromMarkdown("Mitochondria are the **powerhouse** of the cell.")
        val cloze = cards.single()
        assertEquals("powerhouse", cloze.back)
        assertTrue("_____" in cloze.front && "**" !in cloze.front)
    }

    @Test fun duplicatesAreRemovedAndEmptyInputGivesNothing() {
        assertTrue(CardGenerator.fromMarkdown("").isEmpty())
        val cards = CardGenerator.fromMarkdown("Osmosis: movement of water across a membrane\n\nOsmosis: movement of water across a membrane")
        assertEquals(1, cards.size)
    }

    @Test fun parserFindsArrayInsideChattyReply() {
        val raw = "Sure! Here you go:\n[{\"front\":\"Q1\",\"back\":\"A1\"},{\"front\":\"\",\"back\":\"x\"}]\nHope that helps."
        assertEquals(listOf(CardDraft("Q1", "A1")), CardJsonParser.parse(raw))
        assertTrue(CardJsonParser.parse("no json here").isEmpty())
        assertTrue(CardJsonParser.parse("[not valid").isEmpty())
    }
}

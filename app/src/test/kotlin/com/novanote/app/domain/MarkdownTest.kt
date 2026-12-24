package com.novanote.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownTest {
    @Test fun parsesCommonBlocks() {
        val blocks = Markdown.parse("# Title\n\nSome text\n\n- a\n- b\n\n- [x] done\n- [ ] todo\n\n> quote\n\n---")
        assertEquals(Block.Heading(1, "Title"), blocks[0])
        assertEquals(Block.Paragraph("Some text"), blocks[1])
        assertEquals(Block.ListBlock(false, listOf("a", "b")), blocks[2])
        assertEquals(Block.Checklist(listOf(CheckItem("done", true), CheckItem("todo", false))), blocks[3])
        assertEquals(Block.Quote("quote"), blocks[4])
        assertEquals(Block.Divider, blocks[5])
    }

    @Test fun codeFenceKeepsContentVerbatim() {
        val blocks = Markdown.parse("```kotlin\nval x = 1\n# not a heading\n```")
        assertEquals(Block.Code("kotlin", "val x = 1\n# not a heading"), blocks.single())
    }

    @Test fun roundTripIsStable() {
        val src = "# Title\n\nHello\n\n1. one\n2. two\n\n- [x] done"
        assertEquals(src, Markdown.serialize(Markdown.parse(src)))
    }

    @Test fun headingStopsAParagraphWithoutBlankLine() {
        val blocks = Markdown.parse("intro line\n## Next")
        assertTrue(blocks[0] is Block.Paragraph)
        assertEquals(Block.Heading(2, "Next"), blocks[1])
    }
}

package com.novanote.app.domain

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle

/** Block-based document model shared by the Markdown editor and the rich preview. */
sealed interface Block {
    data class Heading(val level: Int, val text: String) : Block
    data class Paragraph(val text: String) : Block
    data class ListBlock(val ordered: Boolean, val items: List<String>) : Block
    data class Checklist(val items: List<CheckItem>) : Block
    data class Code(val language: String, val code: String) : Block
    data class Quote(val text: String) : Block
    data class Math(val expression: String) : Block
    data object Divider : Block
}

data class CheckItem(val text: String, val checked: Boolean)

object Markdown {
    private val heading = Regex("^(#{1,6})\\s+(.*)$")
    private val check = Regex("^\\s*[-*]\\s+\\[([ xX])]\\s?(.*)$")
    private val bullet = Regex("^\\s*[-*+]\\s+(.*)$")
    private val ordered = Regex("^\\s*\\d+[.)]\\s+(.*)$")

    private fun isDivider(line: String) = line.trim().let { it == "---" || it == "***" || it == "___" }

    private fun startsBlock(line: String) =
        line.isBlank() || line.startsWith("```") || line.trim() == "$$" || heading.matches(line) ||
            isDivider(line) || check.matches(line) || bullet.matches(line) ||
            ordered.matches(line) || line.startsWith(">")

    fun parse(source: String): List<Block> {
        val lines = source.replace("\r\n", "\n").split("\n")
        val out = mutableListOf<Block>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            when {
                line.isBlank() -> i++
                line.startsWith("```") -> {
                    val lang = line.removePrefix("```").trim()
                    val code = mutableListOf<String>()
                    i++
                    while (i < lines.size && !lines[i].startsWith("```")) { code += lines[i]; i++ }
                    i++ // closing fence
                    out += Block.Code(lang, code.joinToString("\n"))
                }
                line.trim() == "$$" -> {
                    val expr = mutableListOf<String>()
                    i++
                    while (i < lines.size && lines[i].trim() != "$$") { expr += lines[i]; i++ }
                    i++
                    out += Block.Math(expr.joinToString("\n"))
                }
                heading.matches(line) -> {
                    val m = heading.find(line)!!
                    out += Block.Heading(m.groupValues[1].length, m.groupValues[2].trim()); i++
                }
                isDivider(line) -> { out += Block.Divider; i++ }
                check.matches(line) -> {
                    val items = mutableListOf<CheckItem>()
                    while (i < lines.size && check.matches(lines[i])) {
                        val m = check.find(lines[i])!!
                        items += CheckItem(m.groupValues[2], m.groupValues[1].lowercase() == "x"); i++
                    }
                    out += Block.Checklist(items)
                }
                bullet.matches(line) -> {
                    val items = mutableListOf<String>()
                    while (i < lines.size && bullet.matches(lines[i]) && !check.matches(lines[i])) {
                        items += bullet.find(lines[i])!!.groupValues[1]; i++
                    }
                    out += Block.ListBlock(false, items)
                }
                ordered.matches(line) -> {
                    val items = mutableListOf<String>()
                    while (i < lines.size && ordered.matches(lines[i])) {
                        items += ordered.find(lines[i])!!.groupValues[1]; i++
                    }
                    out += Block.ListBlock(true, items)
                }
                line.startsWith(">") -> {
                    val q = mutableListOf<String>()
                    while (i < lines.size && lines[i].startsWith(">")) { q += lines[i].removePrefix(">").trim(); i++ }
                    out += Block.Quote(q.joinToString("\n"))
                }
                else -> {
                    val p = mutableListOf<String>()
                    while (i < lines.size && (p.isEmpty() || !startsBlock(lines[i]))) { p += lines[i]; i++ }
                    out += Block.Paragraph(p.joinToString("\n"))
                }
            }
        }
        return out
    }

    fun serialize(blocks: List<Block>): String = blocks.joinToString("\n\n") { b ->
        when (b) {
            is Block.Heading -> "#".repeat(b.level) + " " + b.text
            is Block.Paragraph -> b.text
            is Block.ListBlock -> b.items.mapIndexed { n, t -> if (b.ordered) "${n + 1}. $t" else "- $t" }.joinToString("\n")
            is Block.Checklist -> b.items.joinToString("\n") { "- [${if (it.checked) "x" else " "}] ${it.text}" }
            is Block.Code -> "```${b.language}\n${b.code}\n```"
            is Block.Quote -> b.text.lines().joinToString("\n") { "> $it" }
            is Block.Math -> "$$\n${b.expression}\n$$"
            Block.Divider -> "---"
        }
    }

    /** Minimal inline formatting: **bold**, *italic*, ~~strike~~ and `code`. */
    fun inlineText(text: String, codeBackground: Color): AnnotatedString = buildAnnotatedString {
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                text.startsWith("**", i) && text.indexOf("**", i + 2) > 0 -> {
                    val end = text.indexOf("**", i + 2)
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(inlineText(text.substring(i + 2, end), codeBackground)) }
                    i = end + 2
                }
                text.startsWith("~~", i) && text.indexOf("~~", i + 2) > 0 -> {
                    val end = text.indexOf("~~", i + 2)
                    withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { append(inlineText(text.substring(i + 2, end), codeBackground)) }
                    i = end + 2
                }
                c == '`' && text.indexOf('`', i + 1) > 0 -> {
                    val end = text.indexOf('`', i + 1)
                    withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBackground)) { append(text.substring(i + 1, end)) }
                    i = end + 1
                }
                (c == '*' || c == '_') && text.indexOf(c, i + 1) > i + 1 -> {
                    val end = text.indexOf(c, i + 1)
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(inlineText(text.substring(i + 1, end), codeBackground)) }
                    i = end + 1
                }
                else -> { append(c); i++ }
            }
        }
    }
}

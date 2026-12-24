package com.novanote.app.domain

import org.json.JSONArray
import org.json.JSONException

data class CardDraft(val front: String, val back: String)

/** Offline card generation from note structure: headings, "Term: definition" lines and **bold** cloze. */
object CardGenerator {
    private val termDef = Regex("^\\*{0,2}([^:*—–]{2,60}?)\\*{0,2}\\s*(?::|—|–| - )\\s*(.{12,})$")
    private val bold = Regex("\\*\\*([^*]{2,40})\\*\\*")
    private val sentenceSplit = Regex("(?<=[.!?])\\s+")
    // plain() strips "__" (Markdown underline), which would mangle the cloze blank, so a
    // placeholder carries the blank through the cleaning step.
    private const val BLANK = "\uE000"

    private fun plain(s: String) = s.replace(Regex("\\*\\*|__|~~|`"), "").replace("*", "").trim()

    fun fromMarkdown(markdown: String, max: Int = 30): List<CardDraft> {
        val blocks = Markdown.parse(markdown)
        val out = LinkedHashMap<String, CardDraft>()

        fun add(front: String, back: String) {
            val f = front.trim()
            val b = back.trim().take(400)
            if (f.length >= 3 && b.length >= 3) out.putIfAbsent(f.lowercase(), CardDraft(f, b))
        }

        fun scanLine(line: String) {
            termDef.find(line.trim())?.let { m ->
                val term = plain(m.groupValues[1])
                if (term.split(" ").size <= 6 && !term.contains('.')) add("What is $term?", plain(m.groupValues[2]))
            }
            line.split(sentenceSplit).forEach { sentence ->
                val m = bold.find(sentence) ?: return@forEach
                val answer = m.groupValues[1]
                val front = plain(sentence.replaceFirst(m.value, BLANK)).replace(BLANK, "_____")
                if (front.length >= 15) add(front, answer)
            }
        }

        blocks.forEachIndexed { i, block ->
            when (block) {
                is Block.Heading -> {
                    val body = when (val next = blocks.getOrNull(i + 1)) {
                        is Block.Paragraph -> plain(next.text)
                        is Block.ListBlock -> next.items.joinToString("\n") { "• ${plain(it)}" }
                        else -> null
                    }
                    if (body != null) add("Explain: ${plain(block.text)}", body)
                }
                is Block.Paragraph -> block.text.lines().forEach(::scanLine)
                is Block.ListBlock -> block.items.forEach(::scanLine)
                else -> Unit
            }
        }
        return out.values.take(max)
    }
}

/** Parses a model reply such as `[{"front":"...","back":"..."}]`, tolerating text around the array. */
object CardJsonParser {
    fun parse(raw: String): List<CardDraft> {
        val start = raw.indexOf('[')
        val end = raw.lastIndexOf(']')
        if (start < 0 || end <= start) return emptyList()
        return try {
            val arr = JSONArray(raw.substring(start, end + 1))
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val front = o.optString("front").trim()
                val back = o.optString("back").trim()
                if (front.isNotEmpty() && back.isNotEmpty()) CardDraft(front, back) else null
            }
        } catch (e: JSONException) {
            emptyList()
        }
    }
}

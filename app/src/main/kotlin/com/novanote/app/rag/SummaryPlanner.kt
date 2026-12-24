package com.novanote.app.rag

/** A run of consecutive pages (or a piece of one long page) and its text. */
data class Piece(val startPage: Int, val endPage: Int, val text: String)

/** Splits a book into model-sized sections and groups summaries for the next round. Pure, so it is unit-testable. */
object SummaryPlanner {
    /** Characters of source text per request, from the model's context (leaves room for the prompt and the reply). */
    fun targetChars(contextTokens: Int): Int = ((contextTokens - 900) * 3.0).toInt().coerceIn(2500, 6000)

    fun sections(pages: List<Pair<Int, String>>, target: Int): List<Piece> {
        val out = ArrayList<Piece>()
        val sb = StringBuilder()
        var start = -1
        var end = -1
        fun flush() {
            if (sb.isNotBlank()) out += Piece(start, end, sb.toString().trim())
            sb.clear()
            start = -1
        }
        for ((n, raw) in pages) {
            val text = raw.trim()
            if (text.isEmpty()) continue
            val piece = "[p. $n] $text\n\n"
            if (piece.length > target) {
                flush()
                splitLong(text, target - 12).forEach { out += Piece(n, n, "[p. $n] $it") }
                continue
            }
            if (sb.isNotEmpty() && sb.length + piece.length > target) flush()
            if (sb.isEmpty()) start = n
            end = n
            sb.append(piece)
        }
        flush()
        return out
    }

    private fun splitLong(text: String, size: Int): List<String> {
        val parts = ArrayList<String>()
        var i = 0
        while (i < text.length) {
            var e = minOf(i + size, text.length)
            if (e < text.length) {
                val sp = text.lastIndexOf(' ', e)
                if (sp > i + size / 2) e = sp
            }
            parts += text.substring(i, e).trim()
            i = e
        }
        return parts.filter { it.isNotEmpty() }
    }

    /** Packs consecutive summaries into groups whose combined text fits [maxChars] (a group has at least one item). */
    fun groups(items: List<Piece>, maxChars: Int): List<List<Piece>> {
        val out = ArrayList<List<Piece>>()
        var cur = ArrayList<Piece>()
        var used = 0
        for (p in items) {
            if (cur.isNotEmpty() && used + p.text.length + 24 > maxChars) {
                out += cur
                cur = ArrayList()
                used = 0
            }
            cur += p
            used += p.text.length + 24
        }
        if (cur.isNotEmpty()) out += cur
        return out
    }
}

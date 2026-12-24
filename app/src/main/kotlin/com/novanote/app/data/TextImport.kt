package com.novanote.app.data

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns

/** Reading Markdown (.md) and plain-text (.txt) files, for the Library (as a book) and the Notebook (as a note). */
object TextImport {
    const val MAX_BYTES = 20 * 1024 * 1024
    private val extensions = setOf("md", "markdown", "txt", "text")

    /** MIME types to offer in a file picker. Many phones report .md as text/markdown, text/plain or octet-stream. */
    val PICKER_TYPES = arrayOf("text/markdown", "text/x-markdown", "text/plain", "application/octet-stream")

    fun isText(fileName: String) = fileName.substringAfterLast('.', "").lowercase() in extensions

    fun titleOf(fileName: String): String = fileName.substringBeforeLast('.', fileName).trim().ifBlank { "Imported note" }

    fun displayName(resolver: ContentResolver, uri: Uri): String {
        var name = "note.md"
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0)?.let { n -> name = n }
        }
        return name
    }

    /** The file as UTF-8 text without a byte-order mark. */
    fun read(resolver: ContentResolver, uri: Uri): String {
        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: error("Could not open the file.")
        require(bytes.size <= MAX_BYTES) { "This file is larger than ${MAX_BYTES / (1024 * 1024)} MB." }
        return bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF")
    }

    /** Markdown without its markup, so retrieval and summaries see words and not symbols. */
    fun plain(md: String): String = md
        .replace("\r\n", "\n")
        .replace(Regex("(?m)^```.*$"), "")                        // code fence lines
        .replace(Regex("!\\[([^\\]]*)]\\([^)]*\\)"), "$1")         // images -> alt text
        .replace(Regex("\\[([^\\]]+)]\\([^)]*\\)"), "$1")          // links -> link text
        .replace(Regex("(?m)^\\s{0,3}#{1,6}\\s*"), "")             // heading marks
        .replace(Regex("(?m)^\\s*>\\s?"), "")                      // quotes
        .replace(Regex("\\*\\*|__|~~"), "")                        // bold, underline, strike
        .replace(Regex("(?<![\\w*])\\*(?=\\S)([^*\\n]+?)(?<=\\S)\\*(?![\\w*])"), "$1") // *italic*
        .replace("`", "")
        .replace(Regex("\\n{3,}"), "\n\n")
        .trim()

    /** Splits text into "pages" of about [size] characters, cutting at paragraph ends (long paragraphs at spaces). */
    fun pages(text: String, size: Int = 2800): List<String> {
        val out = ArrayList<String>()
        val cur = StringBuilder()
        fun flush() { if (cur.isNotBlank()) out += cur.toString().trim(); cur.clear() }
        for (para in text.replace("\r\n", "\n").split(Regex("\\n[ \\t]*\\n")).map { it.trim() }.filter { it.isNotEmpty() }) {
            if (para.length > size) {
                flush()
                var i = 0
                while (i < para.length) {
                    var e = minOf(i + size, para.length)
                    if (e < para.length) {
                        val sp = para.lastIndexOf(' ', e)
                        if (sp > i + size / 2) e = sp
                    }
                    para.substring(i, e).trim().takeIf { it.isNotEmpty() }?.let { out += it }
                    i = e
                }
                continue
            }
            if (cur.isNotEmpty() && cur.length + para.length + 2 > size) flush()
            if (cur.isNotEmpty()) cur.append("\n\n")
            cur.append(para)
        }
        flush()
        return out
    }
}

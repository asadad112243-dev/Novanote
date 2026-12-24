package com.novanote.app.ai

/**
 * Embedding models expect different text prefixes for questions and passages, and their similarity scores
 * sit in different ranges, so each family gets its own settings. Thresholds are starting points, not calibrated.
 */
enum class EmbedStyle(val queryPrefix: String, val docPrefix: String, val relevanceThreshold: Float) {
    Bge("Represent this sentence for searching relevant passages: ", "", 0.55f),
    Qwen3("Instruct: Given a question about a book, retrieve the passages that answer it\nQuery: ", "", 0.30f),
    Nomic("search_query: ", "search_document: ", 0.40f),
    Plain("", "", 0.40f);

    companion object {
        fun detect(architecture: String?, name: String?): EmbedStyle {
            val n = name.orEmpty().lowercase()
            return when {
                "bge" in n -> Bge
                architecture == "qwen3" || "qwen3-embedding" in n -> Qwen3
                architecture?.startsWith("nomic") == true || "nomic" in n -> Nomic
                else -> Plain
            }
        }
    }
}

package com.novanote.app.ai

object PromptBuilder {
    const val DEFAULT_SYSTEM = "You are Nova, a concise study assistant. Answer in plain text."
    const val RAG_SYSTEM =
        "You are Nova, a study assistant. Answer using only the context provided from the user's document. " +
            "Cite page numbers like [p. 3]. If the context does not contain the answer, say you could not find it in the document."

    /** ChatML template (used by Qwen models). Per-model templates come with the model manifest later. */
    fun chatMl(
        history: List<Pair<String, String>>, // role ("user" | "assistant") to text
        system: String = DEFAULT_SYSTEM,
    ): String = buildString {
        append("<|im_start|>system\n").append(system).append("<|im_end|>\n")
        history.takeLast(6).forEach { (role, text) ->
            append("<|im_start|>").append(role).append("\n").append(text).append("<|im_end|>\n")
        }
        append("<|im_start|>assistant\n")
    }
}

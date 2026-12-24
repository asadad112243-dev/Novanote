package com.novanote.app.ai

/**
 * Picks a prompt format from the model's own `tokenizer.chat_template` (read by [GgufReader])
 * instead of assuming ChatML for every model. We do not render Jinja; we recognise the families
 * small on-device models actually use. Unknown templates fall back to ChatML.
 */
enum class ChatFormat {
    ChatMl, Llama3, Gemma, Mistral, Granite, Phi3,

    /** ChatML for Qwen3-style models that "think" first: an empty think block makes them answer at once. */
    ChatMlNoThink,
}

object ChatTemplates {
    fun detect(template: String?): ChatFormat = when {
        template == null -> ChatFormat.ChatMl
        "<|im_start|>" in template && "enable_thinking" in template -> ChatFormat.ChatMlNoThink
        "<|im_start|>" in template -> ChatFormat.ChatMl
        "<|start_header_id|>" in template -> ChatFormat.Llama3
        "<start_of_turn>" in template -> ChatFormat.Gemma
        "[INST]" in template -> ChatFormat.Mistral
        "<|start_of_role|>" in template -> ChatFormat.Granite
        "<|assistant|>" in template && "<|end|>" in template -> ChatFormat.Phi3
        else -> ChatFormat.ChatMl
    }

    fun build(format: ChatFormat, history: List<Pair<String, String>>, system: String): String {
        val turns = history.takeLast(6)
        return when (format) {
            ChatFormat.ChatMl -> PromptBuilder.chatMl(history, system)
            // Qwen3 with thinking switched off is exactly this prefix (its own template adds it for enable_thinking=false).
            ChatFormat.ChatMlNoThink -> PromptBuilder.chatMl(history, system) + "<think>\n\n</think>\n\n"
            ChatFormat.Llama3 -> buildString {
                append("<|begin_of_text|><|start_header_id|>system<|end_header_id|>\n\n").append(system).append("<|eot_id|>")
                turns.forEach { (r, t) -> append("<|start_header_id|>").append(r).append("<|end_header_id|>\n\n").append(t).append("<|eot_id|>") }
                append("<|start_header_id|>assistant<|end_header_id|>\n\n")
            }
            ChatFormat.Gemma -> buildString { // Gemma has no system role: fold it into the first user turn
                append("<bos>") // native side adds no special tokens, so BOS is written here
                var first = true
                turns.forEach { (r, t) ->
                    val role = if (r == "assistant") "model" else "user"
                    append("<start_of_turn>").append(role).append("\n")
                    if (first && role == "user") append(system).append("\n\n")
                    first = false
                    append(t).append("<end_of_turn>\n")
                }
                append("<start_of_turn>model\n")
            }
            ChatFormat.Granite -> buildString {
                append("<|start_of_role|>system<|end_of_role|>").append(system).append("<|end_of_text|>\n")
                turns.forEach { (r, t) ->
                    append("<|start_of_role|>").append(r).append("<|end_of_role|>").append(t).append("<|end_of_text|>\n")
                }
                append("<|start_of_role|>assistant<|end_of_role|>")
            }
            ChatFormat.Phi3 -> buildString {
                append("<s><|system|>\n").append(system).append("<|end|>\n")
                turns.forEach { (r, t) -> append("<|").append(r).append("|>\n").append(t).append("<|end|>\n") }
                append("<|assistant|>\n")
            }
            ChatFormat.Mistral -> buildString {
                append("<s>")
                var sys = system
                turns.forEach { (r, t) ->
                    if (r == "user") { append("[INST] ").append(if (sys.isNotEmpty()) "$sys\n\n" else "").append(t).append(" [/INST]"); sys = "" }
                    else append(t).append("</s>")
                }
            }
        }
    }
}

package com.novanote.app.ai

import com.novanote.app.rag.Chunk

/** Every prompt the app sends to the model, in one place. Small models need short, rigid instructions. */
object Prompts {
    const val NOT_FOUND = "I couldn't find that in this book."

    private fun withPersonal(base: String, personal: String) = if (personal.isBlank()) base else "$base\n$personal"

    fun chatSystem(personal: String) =
        withPersonal("You are Nova, a concise study assistant. Answer in plain text.", personal)

    fun askSystem(personal: String) = withPersonal(
        "You are Nova, a study assistant answering questions about a book. Use ONLY the passages provided. " +
            "Cite pages like [p. 3]. If the passages do not contain the answer, reply exactly: \"$NOT_FOUND\" Never use outside knowledge.",
        personal,
    )

    fun explainSystem(personal: String) = withPersonal(
        "You are Nova, a patient tutor. Explain using ONLY the passages provided: one-sentence answer first, then a simple " +
            "explanation with one everyday example, then a one-line recap. Cite pages like [p. 3]. " +
            "If the passages do not cover it, reply exactly: \"$NOT_FOUND\"",
        personal,
    )

    fun passages(title: String, chunks: List<Chunk>): String = buildString {
        append("Passages from “").append(title).append("”:\n")
        chunks.forEach { append("[p. ").append(it.page).append("] ").append(it.text).append("\n\n") }
    }

    fun askUser(title: String, chunks: List<Chunk>, question: String) = passages(title, chunks) + "Question: " + question

    fun summaryUser(title: String, summary: String, question: String) =
        "Summary of “$title”:\n$summary\n\nQuestion: $question"

    // ---- tutor quiz ----
    const val QUIZ_QUESTION_SYSTEM =
        "You write one exam question from a passage. It must be answerable using only the passage. Output only the question."

    fun quizQuestionUser(chunks: List<Chunk>) =
        passages("the book", chunks) + "Write one clear exam question about the most important idea."

    fun gradeSystem(personal: String) = withPersonal(
        "You grade a student's answer using ONLY the passage. Reply in exactly this format:\n" +
            "Verdict: Correct | Partly correct | Incorrect\n" +
            "Feedback: one or two sentences on what is right or missing.\n" +
            "Correct answer: the answer in one or two sentences [p. N]\n" +
            "If the student gave no answer, the verdict is Incorrect.",
        personal,
    )

    fun gradeUser(passage: List<Chunk>, question: String, answer: String) =
        passages("the book", passage) + "Question: $question\nStudent answer: ${answer.ifBlank { "(no answer)" }}"

    // ---- summaries ----
    const val SUMMARY_SYSTEM = "You write faithful summaries. Use only the given text. Plain text, no preamble."

    fun sectionSummary(startPage: Int, endPage: Int, text: String) =
        "Summarize pages $startPage–$endPage of a book in 80 to 120 words. Keep names, terms, numbers and definitions.\n\n$text"

    fun reduceSummary(parts: List<Triple<Int, Int, String>>) = buildString {
        append("Combine these notes about consecutive parts of a book into one summary of 120 to 180 words. ")
        append("Keep the order and the key terms.\n\n")
        parts.forEach { (a, b, t) -> append("[pages ").append(a).append("–").append(b).append("]\n").append(t).append("\n\n") }
    }

    fun finalSummary(title: String, notes: String) =
        "Using only these notes about the book “$title”, write an Overview paragraph of 3 to 4 sentences, then " +
            "\"Key points:\" followed by 5 to 8 short lines that start with \"- \".\n\nNotes:\n$notes"

    fun customSummary(title: String, label: String, notes: String) =
        "Using only the text below from the book “$title” ($label), write a summary of 120 to 220 words, then " +
            "\"Key points:\" followed by 4 to 6 short lines that start with \"- \".\n\nText:\n$notes"

    // ---- flashcards ----
    const val CARDS_SYSTEM = "You write accurate study flashcards as JSON."

    fun cardsUser(topic: String, chunks: List<Chunk>, count: Int) = buildString {
        append("Create $count study flashcards about “").append(topic).append("” using ONLY this text. ")
        append("Every answer must be stated in the text. Reply with only a JSON array like ")
        append("[{\"front\":\"question\",\"back\":\"answer\"}].\n\nText:\n")
        chunks.forEach { append(it.text).append("\n\n") }
    }
}

enum class Verdict { Correct, Partly, Incorrect;
    companion object {
        private val re = Regex("(?i)verdict:\\s*(incorrect|partly(?: correct)?|correct)")
        fun parse(reply: String): Verdict? = re.find(reply)?.groupValues?.get(1)?.lowercase()?.let {
            when {
                it.startsWith("incorrect") -> Incorrect
                it.startsWith("partly") -> Partly
                else -> Correct
            }
        }

        /** The "Correct answer:" line of a grading reply, if present. */
        fun correctAnswer(reply: String): String? =
            Regex("(?is)correct answer:\\s*(.+)$").find(reply)?.groupValues?.get(1)?.trim()?.take(400)
    }
}

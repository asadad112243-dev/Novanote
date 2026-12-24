package com.novanote.app.ai

import com.novanote.app.rag.Chunk

/** Every prompt the app sends to the model, in one place. Small models need short, rigid instructions. */
object Prompts {
    const val NOT_FOUND = "I couldn't find that in this book."

    private fun withPersonal(base: String, personal: String) = if (personal.isBlank()) base else "$base\n$personal"

    fun chatSystem(personal: String) =
        withPersonal("You are Nova, a concise study assistant. Answer in plain text, in at most 6 sentences unless asked for more.", personal)

    fun askSystem(personal: String) = withPersonal(
        "You are Nova, a study assistant answering questions about a book. Use ONLY the passages provided. " +
            "Answer in 2 to 5 sentences. Cite pages like [p. 3]. If the passages do not contain the answer, reply exactly: \"$NOT_FOUND\" Never use outside knowledge.",
        personal,
    )

    fun explainSystem(personal: String) = withPersonal(
        "You are Nova, a patient tutor. Explain using ONLY the passages provided: one-sentence answer first, then a simple " +
            "explanation with one everyday example, then a one-line recap. Keep it under 150 words. Cite pages like [p. 3]. " +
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
        "You write one exam question from a passage. It must be answerable using only the passage. Output only the question, one sentence, with no answer."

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

    /** Dense bullets: fewer words to generate (the slow part on a phone) and easy for the next round to merge. */
    fun sectionSummary(startPage: Int, endPage: Int, text: String) =
        "Pages $startPage–$endPage of a book. List the key facts as 4 to 6 short bullets (at most 90 words in total). " +
            "Each bullet starts with \"- \". Keep names, terms, numbers and definitions. No introduction.\n\n$text"

    fun reduceSummary(parts: List<Triple<Int, Int, String>>) = buildString {
        append("These bullet notes cover consecutive parts of a book. Merge them into 6 to 9 bullets (at most 140 words), ")
        append("in the same order. Remove repeats, keep key terms. Each bullet starts with \"- \". No introduction.\n\n")
        parts.forEach { (a, b, t) -> append("[pages ").append(a).append("–").append(b).append("]\n").append(t).append("\n\n") }
    }

    fun finalSummary(title: String, notes: String) =
        "Using only these notes about the book “$title”, write an Overview paragraph of 3 to 4 sentences, then " +
            "\"Key points:\" followed by 5 to 8 short lines that start with \"- \".\n\nNotes:\n$notes"

    fun customSummary(title: String, label: String, notes: String) =
        "Using only the text below from the book “$title” ($label), write a summary of 120 to 220 words, then " +
            "\"Key points:\" followed by 4 to 6 short lines that start with \"- \".\n\nText:\n$notes"

    // ---- flashcards ----
    const val CARDS_SYSTEM = "You write accurate study flashcards from a text. Use only the text."

    fun cardsUser(topic: String, chunks: List<Chunk>, count: Int) = buildString {
        append("Write $count flashcards about “").append(topic).append("” from the text below. Every answer must be stated in the text.\n")
        append("Use exactly this format, with a blank line between cards, and nothing else:\n")
        append("Q: a clear question\nA: a short answer (under 25 words)\n\n")
        append("Example:\nQ: What does DNS do?\nA: It translates domain names into IP addresses.\n\n")
        append("Text:\n")
        chunks.forEach { append(it.text).append("\n\n") }
    }

    /** Cards from the user's own note (not a book). */
    fun noteCardsUser(notes: String, count: Int) =
        "Write up to $count flashcards from these notes. Every answer must come from the notes.\n" +
            "Use exactly this format, with a blank line between cards, and nothing else:\n" +
            "Q: a clear question\nA: a short answer (under 25 words)\n\nNotes:\n$notes"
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

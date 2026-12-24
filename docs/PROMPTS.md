# Every AI prompt in NOVA NOTE

All prompts live in `app/src/main/kotlin/com/novanote/app/ai/Prompts.kt`. This file explains each one, why it
is written that way, and what it costs on a phone.

**Why prompts matter for speed.** A phone does two things per answer: it *reads* the prompt (fast, but it grows
with every passage you send) and it *writes* the reply (slow, one word at a time). So a faster app means fewer
words in, and especially fewer words out.

| Task | Input sent | Max reply | Temp |
|---|---|---|---|
| Chat (no book) | system + last 5 turns | 512 tokens | 0.7 |
| Ask a book | ~6 passages, at most ~4,200 chars (≈1,300 tokens) | 400 | 0.7 |
| Explain a book topic | at most ~5,000 chars | 400 | 0.7 |
| Connect ideas (broad question) | ~9 passages, at most ~6,500 chars | 400 | 0.7 |
| Whole-book question | saved summary, at most ~4,200 chars | 400 | 0.7 |
| Quiz: write question | 1–2 passages | 120 | 0.7 |
| Quiz: grade answer | passage + question + answer | 200 | 0.2 |
| Summary: section | one section (≤ ~6,000 chars; ~40% of that in Quick mode) | 150 | 0.2 |
| Summary: merge round | several section summaries | 200 | 0.2 |
| Summary: final overview | merged notes | 350 | 0.3 |
| Summary: pages / topic | passages for that range | 330 | 0.3 |
| Cards from a book topic/pages | ≤ 2,800 chars per request, ≤ 5 requests | 260 | 0.3 |
| Cards from a note | the note, first 2,500 chars | 380 | 0.3 |

---

## 1. Chat without a book
**System:** `You are Nova, a concise study assistant. Answer in plain text, in at most 6 sentences unless asked for more.` (+ your study profile)
*Why:* the length limit is the single biggest speed-up for chat.

## 2. Ask (answers from the book)
**System:** `You are Nova, a study assistant answering questions about a book. Use ONLY the passages provided. Answer in 2 to 5 sentences. Cite pages like [p. 3]. If the passages do not contain the answer, reply exactly: "I couldn't find that in this book." Never use outside knowledge.`
**User:** `Passages from “<title>”:` then `[p. N] <text>` blocks, then `Question: <your question>`
*Why:* the exact "not found" sentence lets the app detect a miss; capping the passages keeps the first word fast.

## 3. Explain
**System:** `You are Nova, a patient tutor. Explain using ONLY the passages provided: one-sentence answer first, then a simple explanation with one everyday example, then a one-line recap. Keep it under 150 words. Cite pages like [p. 3]. If the passages do not cover it, reply exactly: "I couldn't find that in this book."`

## 4. Whole-book questions
**User:** `Summary of “<title>”:` + saved overview + `Question: …`
*Why:* "What is this book about?" is answered from the summary you already made, so no passages are read.

## 5. Quiz
**Question system:** `You write one exam question from a passage. It must be answerable using only the passage. Output only the question, one sentence, with no answer.`
**Grade system:** `You grade a student's answer using ONLY the passage. Reply in exactly this format:` `Verdict: Correct | Partly correct | Incorrect` / `Feedback: …` / `Correct answer: … [p. N]` (a missed question becomes a flashcard automatically)

## 6. Summaries (map, merge, overview)
**System (all steps):** `You write faithful summaries. Use only the given text. Plain text, no preamble.`
**Section:** `Pages A–B of a book. List the key facts as 4 to 6 short bullets (at most 90 words in total). Each bullet starts with "- ". Keep names, terms, numbers and definitions. No introduction.` + text
**Merge:** `These bullet notes cover consecutive parts of a book. Merge them into 6 to 9 bullets (at most 140 words), in the same order. Remove repeats, keep key terms. Each bullet starts with "- ". No introduction.`
**Overview:** `Using only these notes about the book “<title>”, write an Overview paragraph of 3 to 4 sentences, then "Key points:" followed by 5 to 8 short lines that start with "- ".`
**Pages / topic:** same idea, 120–220 words + 4–6 key points.
*Why bullets:* they need fewer words than prose, and merging bullets is easier for a small model than merging paragraphs.

**Quick vs Full.** *Quick* keeps the ~40% most informative sentences of each page (by how often their words recur in the
book) before summarizing, so it makes about 2–3× fewer requests. *Full* reads everything.

## 7. Flashcards (book and note)
**System:** `You write accurate study flashcards from a text. Use only the text.`
**User:**
```
Write 4 flashcards about “<topic>” from the text below. Every answer must be stated in the text.
Use exactly this format, with a blank line between cards, and nothing else:
Q: a clear question
A: a short answer (under 25 words)

Example:
Q: What does DNS do?
A: It translates domain names into IP addresses.

Text:
<passages>
```
*Why Q:/A: lines and not JSON:* small models often break JSON quotes; lines are ~25% fewer tokens; and a card is complete
the moment the next `Q:` starts, so cards appear live. The old JSON format is still accepted as a fallback.

---

## Model-specific notes
- **Qwen3** models normally "think" for hundreds of tokens before answering. NOVA adds an empty think block
  (`<think></think>`) for them so they answer immediately.
- **Granite, Phi-3, Llama 3, Gemma, Mistral, ChatML** each get their own chat markers, read from the model file.
- If a model ever starts writing new turns by itself (`<|im_start|>user …`), NOVA cuts the reply at that marker.

## Tuning checklist (fastest wins first)
1. Use a smaller, faster model for summaries and cards (Qwen3 1.7B or Granite 1B) and a bigger one only for Q&A.
2. Use **Quick summary**. Use **Full** only for books you will study closely.
3. Keep the context length at 4K unless a book needs more; larger contexts use more memory and rarely help.
4. Index the book with the search model once; questions then read only the best passages.
5. Close other apps and keep the phone cool; phones slow themselves down when hot.

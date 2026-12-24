# Book study: embeddings RAG, summaries, cards, tutor

All of this runs on the phone. Nothing is sent anywhere.

## One-time setup
1. **Models → Import model** and pick an *embedding* GGUF (English):
   - `bge-small-en-v1.5` Q8_0 (about 35 MB). Default choice: fast, tiny.
   - `Qwen3-Embedding-0.6B` Q8_0 (about 640 MB). Better on hard questions, slower.
   A chat model (Qwen3, Gemma...) is **not** an embedding model; NOVA tells you if you pick the wrong one.
2. Tap **Use for search** on that model. It stays loaded alongside your chat model.
3. Open a book in Library → **Smart search → Build search index**. It can be paused and resumed.
   Without it, search still works with keywords only.

## How a question is answered
- Whole-book questions ("summarize", "what is this about") use the saved book summary.
- Other questions: keyword (BM25) + meaning (embedding cosine) search, merged with reciprocal rank fusion,
  the best passages plus the next passage, packed to fit the chat model's context length.
  Only that fits in the prompt, so a book of any size never overflows the context.
- If nothing in the book looks related, NOVA says it couldn't find it instead of guessing.
- "pages 10-20" in a question, or the page chip in AI Studio, limits the search to those pages.

## Connect ideas (graph search, no LLM)
Inspired by Microsoft's GraphRAG Zero (graph built from embeddings, no LLM at indexing). This is NOVA's own
simplified version, not Microsoft's implementation.
- After a book's passages are embedded, each passage is linked to its closest non-adjacent passages. Links are
  stored per book and per embedding model. It runs on all CPU cores; books over 4000 passages compare against an even sample.
- For broad questions (compare, contrast, relate, differ, themes, across...) the tutor starts from the best hits,
  adds linked passages, and keeps a varied set (maximal marginal relevance) instead of near-duplicates.
- Single-fact questions use normal search. The **Connect ideas** chip in AI Studio turns this off.
- If links are missing the book page shows **Link related passages**.

## Summaries (many requests)
Map-reduce: each section is summarized separately, the summaries are combined in rounds until they fit one
request, then one request writes the overview. Every finished piece is saved, so Stop and continue works.

### Summary of pages or a topic
Book page → Summary → **Summarize pages or a topic…**. Enter a topic, a page range, or both. Same many-small-requests
method; saved as its own labelled summary that you can delete.

## Flashcards from a topic
Library → book → **Cards from a topic**. Uses only retrieved passages, at most 5 requests, and each answer
ends with its pages. Cards are tagged with the topic so weak topics can be found later.

## Personalization
- **Study → Personalize**: level, what you study for, answer style. Added to the model's instructions.
- **Adaptive**: cards you often miss mark a topic as weak; the tutor is told to be extra clear on it.

## Study helper
- **Tutor** (AI Studio with a book): Ask, Explain, Quiz. A missed quiz answer becomes a flashcard.
- **Study plan** (book page): enter days until the exam; get a read/revise schedule with checkboxes.
- **Needs work** (Study tab): weak topics with Practice (reviews only those cards) and Ask tutor.

## Known limits
- Relevance thresholds in `EmbedStyle` are estimates (bge-small: one measured sample gave 0.78 for a related passage and 0.41 for an unrelated one); tune them on a real device if "not found" triggers too
  often or too rarely.
- Changing the embedding model rebuilds a book's index (vectors from different models are never mixed).
- Chat and indexing share the CPU; indexing pauses while the chat model is busy.

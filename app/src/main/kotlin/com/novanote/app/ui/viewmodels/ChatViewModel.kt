package com.novanote.app.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.novanote.app.ai.ChatTemplates
import com.novanote.app.ai.GenerationEvent
import com.novanote.app.ai.GenerationRequest
import com.novanote.app.ai.ModelManager
import com.novanote.app.ai.ModelStatus
import com.novanote.app.ai.Prompts
import com.novanote.app.ai.Verdict
import com.novanote.app.data.BookRepository
import com.novanote.app.data.DocStatus
import com.novanote.app.data.DocumentEntity
import com.novanote.app.data.DocumentRepository
import com.novanote.app.data.FlashcardRepository
import com.novanote.app.data.ProfileStore
import com.novanote.app.domain.CardDraft
import com.novanote.app.domain.WeakTopics
import com.novanote.app.rag.Chunk
import com.novanote.app.rag.ContextBudget
import com.novanote.app.rag.DocumentRetriever
import com.novanote.app.rag.QueryRouter
import com.novanote.app.rag.QuestionKind
import com.novanote.app.ui.screens.ChatMessage
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** How the tutor treats a message when a book is selected. */
enum class TutorMode(val label: String, val hint: String) {
    Ask("Ask", "Ask anything about the book"),
    Explain("Explain", "What should I explain?"),
    Quiz("Quiz", "Type a topic, or any word for a random question"),
}

class ChatViewModel(
    private val manager: ModelManager,
    docs: DocumentRepository,
    private val retriever: DocumentRetriever,
    private val books: BookRepository,
    private val profile: ProfileStore,
    private val flashcards: FlashcardRepository,
) : ViewModel() {
    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    val status: StateFlow<ModelStatus> = manager.status
    val loadedModelName: StateFlow<String?> = combine(manager.loadedId, manager.models) { id, list ->
        list.firstOrNull { it.id == id }?.name
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val documents: StateFlow<List<DocumentEntity>> = docs.documents()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _scope = MutableStateFlow<DocumentEntity?>(null)
    /** When set, answers are grounded in this document. */
    val scope: StateFlow<DocumentEntity?> = _scope.asStateFlow()
    fun setScope(doc: DocumentEntity?) {
        _scope.value = doc
        pending = null
        _pageRange.value = null
    }

    private val _mode = MutableStateFlow(TutorMode.Ask)
    val mode: StateFlow<TutorMode> = _mode.asStateFlow()
    fun setMode(m: TutorMode) { _mode.value = m; pending = null }

    private val _pageRange = MutableStateFlow<IntRange?>(null)
    /** Limits answers to these pages. null = whole book. */
    val pageRange: StateFlow<IntRange?> = _pageRange.asStateFlow()
    fun setPages(from: Int?, to: Int?) {
        _pageRange.value = if (from == null || from < 1) null else from..maxOf(from, to ?: from)
    }

    private val _connect = MutableStateFlow(true)
    /** When on, questions that compare or connect ideas pull evidence from several parts of the book. */
    val connectIdeas: StateFlow<Boolean> = _connect.asStateFlow()
    fun setConnectIdeas(on: Boolean) { _connect.value = on }

    private val _generating = MutableStateFlow(false)
    /** True from the moment a reply starts until it ends (finished, stopped or failed). */
    val generating: StateFlow<Boolean> = _generating.asStateFlow()

    private var genJob: Job? = null
    private var counter = 0L
    private fun nextId() = "m${counter++}"

    private class PendingQuiz(val question: String, val passage: List<Chunk>)
    private var pending: PendingQuiz? = null

    fun send(text: String) {
        if (genJob?.isActive == true) return
        val history = _messages.value
        _messages.value = history + ChatMessage.User(nextId(), text)

        if (manager.status.value != ModelStatus.Ready) {
            _messages.value += ChatMessage.AssistantText(
                nextId(),
                "No model is loaded. Tap the model chip above to import a GGUF file and load it.",
            )
            return
        }

        val doc = _scope.value
        val replyId = nextId()
        _messages.value += ChatMessage.AssistantText(replyId, "", streaming = true)
        val previousQuestion = history.lastOrNull { it is ChatMessage.User }?.let { (it as ChatMessage.User).text }

        _generating.value = true
        genJob = viewModelScope.launch {
            try {
                val ran = manager.exclusive("Chat") {
                    when {
                        doc == null -> general(replyId, history)
                        doc.status == DocStatus.NO_TEXT ->
                            update(replyId, "This document has no selectable text, so I can’t search it yet. Scanned PDFs need OCR, which isn’t available.", false)
                        _mode.value == TutorMode.Quiz -> quiz(replyId, doc, text)
                        else -> ask(replyId, doc, text, previousQuestion)
                    }
                }
                if (ran == null) {
                    update(replyId, "The model is busy with “${manager.busy.value ?: "another task"}”. Wait for it to finish or stop it, then ask again.", false)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                update(replyId, "Something went wrong: ${e.message ?: e::class.java.simpleName}", false)
            } finally {
                // The stream can end without Completed (e.g. stopped); never leave the bubble "streaming".
                val still = _messages.value.firstOrNull { it.id == replyId } as? ChatMessage.AssistantText
                if (still?.streaming == true) update(replyId, still.text.ifBlank { "(stopped)" }, false)
                _generating.value = false
            }
        }
    }

    // ---- personal context: study profile + topics the student keeps missing -------------------

    private suspend fun personal(): String {
        val weak = WeakTopics.snippet(WeakTopics.weak(flashcards.all()))
        return listOf(profile.snippet(), weak).filter { it.isNotBlank() }.joinToString(" ")
    }

    private fun template(system: String, turns: List<Pair<String, String>>) =
        ChatTemplates.build(manager.loadedChatFormat(), turns, system)

    /** Streams one reply into the bubble. Returns the full text. */
    private suspend fun stream(
        replyId: String,
        prompt: String,
        maxTokens: Int = 512,
        temperature: Float = 0.7f,
        prefix: String = "",
        sources: List<String>? = null,
    ): String {
        var reply = prefix
        update(replyId, reply, true, sources)
        manager.runtime.generate(GenerationRequest(prompt, maxTokens = maxTokens, temperature = temperature))
            .catch { update(replyId, reply.ifBlank { "Generation failed: ${it.message}" }, false) }
            .collect { event ->
                when (event) {
                    is GenerationEvent.Token -> { reply += event.text; update(replyId, reply, true) }
                    GenerationEvent.Completed -> update(replyId, reply, false)
                    is GenerationEvent.Failed -> update(replyId, reply.ifBlank { event.message }, false)
                }
            }
        return reply
    }

    // ---- no book: ordinary chat -----------------------------------------------------------------

    private suspend fun general(replyId: String, history: List<ChatMessage>) {
        val prior = history.mapNotNull {
            when (it) {
                is ChatMessage.User -> "user" to it.text
                is ChatMessage.AssistantText -> if (it.text.isNotBlank()) "assistant" to it.text else null
                else -> null
            }
        }.takeLast(5)
        val last = (_messages.value.dropLast(1).lastOrNull() as? ChatMessage.User)?.text ?: ""
        stream(replyId, template(Prompts.chatSystem(personal()), prior + ("user" to last)))
    }

    // ---- book: Ask / Explain --------------------------------------------------------------------

    private suspend fun ask(replyId: String, doc: DocumentEntity, question: String, previous: String?) {
        val personal = personal()
        val system = if (_mode.value == TutorMode.Explain) Prompts.explainSystem(personal) else Prompts.askSystem(personal)
        val pages = _pageRange.value ?: QueryRouter.pageRange(question)
        val ctx = manager.loadedContext()

        // whole-book questions are answered from the saved summary, not from a few random passages
        if (pages == null && QueryRouter.classify(question) == QuestionKind.Global) {
            val summary = books.finalSummary(doc.id)
            if (summary != null) {
                val user = Prompts.summaryUser(doc.title, summary.text.take(ContextBudget.passageChars(ctx, 0, question.length).coerceIn(800, ContextBudget.CAP_ASK)), question)
                stream(replyId, template(system, listOf("user" to user)), sources = listOf("whole-book summary"))
                return
            }
        }

        val broad = _connect.value && QueryRouter.isBroad(question)
        val hit = retriever.search(doc.id, QueryRouter.retrievalQuery(question, previous), k = if (broad) 9 else 6, pages = pages, broad = broad)
        if (hit.ranked.isEmpty() || (!hit.relevant && pages == null)) {
            update(replyId, Prompts.NOT_FOUND + " Try different words, or pick a page range.", false, emptyList())
            return
        }
        // The phone must read every passage before it can write the first word, so send only what is needed
        // (about 1,300 tokens for a normal question) instead of filling the whole context window.
        val cap = when {
            broad -> ContextBudget.CAP_BROAD
            _mode.value == TutorMode.Explain -> ContextBudget.CAP_EXPLAIN
            else -> ContextBudget.CAP_ASK
        }
        val budget = ContextBudget.passageChars(ctx, 0, question.length + system.length).coerceAtMost(cap)
        if (budget < 600) {
            update(replyId, "The context length is too small to fit book passages. Open Models and raise this model’s context length (or pick a smaller model).", false)
            return
        }
        val packed = ContextBudget.pack(hit.ranked, budget)
        if (packed.isEmpty()) {
            update(replyId, "The context length is too small for this book’s passages. Raise it in Models.", false)
            return
        }
        val note = if (pages == null && QueryRouter.classify(question) == QuestionKind.Global) {
            "(No whole-book summary yet, so this uses the most relevant parts. Press Summarize on the book page for a full overview.)\n\n"
        } else ""
        val followUp = if (previous != null && question.split(" ").size < 3) "\n(Earlier question: $previous)" else ""
        val user = Prompts.askUser(doc.title, packed, question) + followUp
        val sources = packed.map { it.page }.distinct().sorted().map { "p. $it" }
        stream(replyId, template(system, listOf("user" to user)), maxTokens = 400, prefix = note, sources = sources)
    }

    // ---- book: Quiz ------------------------------------------------------------------------------

    private suspend fun quiz(replyId: String, doc: DocumentEntity, text: String) {
        val personal = personal()
        val ctx = manager.loadedContext()
        val p = pending
        if (p == null) {
            val pages = _pageRange.value
            val passage: List<Chunk> = if (text.split(" ").size >= 3 || pages != null) {
                val hit = retriever.search(doc.id, text, k = 3, pages = pages)
                if (hit.ranked.isEmpty() || (!hit.relevant && pages == null)) {
                    update(replyId, Prompts.NOT_FOUND + " Try another topic.", false)
                    return
                }
                hit.ranked.take(2)
            } else {
                val all = retriever.allChunks(doc.id)
                if (all.isEmpty()) { update(replyId, "This book has no text.", false); return }
                listOf(all.random())
            }
            val packed = ContextBudget.pack(passage, ContextBudget.passageChars(ctx, 0, 100, answerTokens = 160).coerceAtLeast(900))
                .ifEmpty { passage.take(1) }
            val q = stream(replyId, template(Prompts.QUIZ_QUESTION_SYSTEM, listOf("user" to Prompts.quizQuestionUser(packed))), maxTokens = 120, prefix = "Question: ")
                .removePrefix("Question: ").trim()
            if (q.isBlank()) return // generation failed; the bubble already shows why
            pending = PendingQuiz(q, packed)
            update(replyId, "Question: $q\n\nType your answer.", false, packed.map { it.page }.distinct().sorted().map { "p. $it" })
            return
        }

        pending = null
        val reply = stream(replyId, template(Prompts.gradeSystem(personal), listOf("user" to Prompts.gradeUser(p.passage, p.question, text))), maxTokens = 200, temperature = 0.2f)
        val verdict = Verdict.parse(reply)
        val tail = StringBuilder()
        if (verdict == Verdict.Incorrect || verdict == Verdict.Partly) {
            val back = Verdict.correctAnswer(reply) ?: p.passage.first().text.take(300)
            val pagesLabel = p.passage.map { it.page }.distinct().sorted().joinToString(", ")
            val added = flashcards.addDrafts("Missed: ${doc.title.take(40)}", listOf(CardDraft(p.question, "$back (p. $pagesLabel)")), topic = doc.title.take(60))
            if (added > 0) tail.append("\n\nAdded to your flashcards so you can review it.")
        }
        tail.append("\n\nSend any message for the next question.")
        update(replyId, reply + tail, false)
    }

    /** Stops the current reply and keeps what was generated so far. */
    fun stop() {
        if (genJob?.isActive != true) return
        viewModelScope.launch { manager.stop() }
    }

    private fun update(id: String, text: String, streaming: Boolean, sources: List<String>? = null) {
        _messages.value = _messages.value.map {
            if (it.id == id && it is ChatMessage.AssistantText) {
                it.copy(text = text, streaming = streaming, sources = sources ?: it.sources)
            } else {
                it
            }
        }
    }

    fun newChat() {
        genJob?.cancel()
        _generating.value = false
        pending = null
        viewModelScope.launch { manager.stop() }
        _messages.value = emptyList()
    }
}

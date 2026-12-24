package com.novanote.app.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.novanote.app.ai.GenerationEvent
import com.novanote.app.ai.GenerationRequest
import com.novanote.app.ai.ModelManager
import com.novanote.app.ai.ModelStatus
import com.novanote.app.ai.ChatTemplates
import com.novanote.app.ai.PromptBuilder
import com.novanote.app.data.BookRepository
import com.novanote.app.data.PlanItemEntity
import com.novanote.app.data.ProfileStore
import com.novanote.app.domain.TopicStat
import com.novanote.app.domain.WeakTopics
import java.time.LocalDate
import com.novanote.app.data.FlashcardEntity
import com.novanote.app.data.FlashcardRepository
import com.novanote.app.data.NotebookRepository
import com.novanote.app.data.PageEntity
import com.novanote.app.domain.CardDraft
import com.novanote.app.domain.CardGenerator
import com.novanote.app.domain.CardJsonParser
import com.novanote.app.domain.Grade
import com.novanote.app.domain.QuizBuilder
import com.novanote.app.domain.QuizQuestion
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class StudyViewModel(
    private val cardsRepo: FlashcardRepository,
    private val notes: NotebookRepository,
    private val manager: ModelManager,
    private val profile: ProfileStore,
    books: BookRepository,
) : ViewModel() {
    val cards: StateFlow<List<FlashcardEntity>> = cardsRepo.cards()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val dueCount: StateFlow<Int> = cardsRepo.cards()
        .map { list -> val now = System.currentTimeMillis(); list.count { it.dueAt <= now } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)
    val pages: StateFlow<List<PageEntity>> = notes.recentPages(50)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Topics the student keeps missing, worst first. */
    val weakTopics: StateFlow<List<TopicStat>> = cardsRepo.cards().map { WeakTopics.weak(it).take(5) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Plan items due today or overdue and not yet done. */
    val todayPlan: StateFlow<List<PlanItemEntity>> = books.openPlanItems(LocalDate.now().toEpochDay(), 5)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _profile = MutableStateFlow(Triple(profile.level, profile.goal, profile.style))
    val profileState: StateFlow<Triple<String, String, String>> = _profile.asStateFlow()
    fun saveProfile(level: String, goal: String, style: String) {
        profile.level = level; profile.goal = goal; profile.style = style
        _profile.value = Triple(profile.level, profile.goal, profile.style)
    }

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    fun addManual(front: String, back: String) {
        if (front.isBlank() || back.isBlank()) return
        viewModelScope.launch { cardsRepo.addDrafts("My cards", listOf(CardDraft(front.trim(), back.trim()))) }
    }

    fun delete(id: Long) { viewModelScope.launch { cardsRepo.delete(id) } }
    fun dismissMessage() { _message.value = null }

    fun generateFromNote(pageId: Long) = run {
        val page = notes.getPage(pageId) ?: return@run
        val drafts = CardGenerator.fromMarkdown(page.content)
        if (drafts.isEmpty()) {
            _message.value = "No cards could be found in this note. Try headings, “Term: definition” lines, or **bold** key terms."
        } else {
            val added = cardsRepo.addDrafts(page.title.ifBlank { "Untitled" }, drafts)
            _message.value = if (added == 0) "Those cards already exist." else "Added $added cards."
        }
    }

    fun generateWithAi(pageId: Long) = run {
        if (manager.status.value != ModelStatus.Ready) {
            _message.value = "Load a model first (AI Studio > model chip)."
            return@run
        }
        val page = notes.getPage(pageId) ?: return@run
        _message.value = "Asking the model…"
        val prompt = ChatTemplates.build(
            manager.loadedChatFormat(),
            listOf(
                "user" to "Create up to 8 study flashcards from these notes. Reply with only a JSON array like " +
                    "[{\"front\":\"question\",\"back\":\"answer\"}].\n\nNotes:\n${page.content.take(3000)}",
            ),
            system = "You write accurate study flashcards as JSON.",
        )
        val out = StringBuilder()
        var failure: String? = null
        val ran = manager.exclusive("Making cards") {
            manager.runtime.generate(GenerationRequest(prompt, maxTokens = 800)).collect { e ->
                when (e) {
                    is GenerationEvent.Token -> out.append(e.text)
                    is GenerationEvent.Failed -> failure = e.message
                    GenerationEvent.Completed -> Unit
                }
            }
        }
        if (ran == null) {
            _message.value = "The model is busy with “${manager.busy.value ?: "another task"}”. Try again in a moment."
            return@run
        }
        val drafts = CardJsonParser.parse(out.toString())
        _message.value = when {
            failure != null -> "Generation failed: $failure"
            drafts.isEmpty() -> "The model didn’t return usable cards. Try again, or use “From a note”."
            else -> "Added ${cardsRepo.addDrafts(page.title.ifBlank { "Untitled" }, drafts)} cards."
        }
    }

    private fun run(block: suspend () -> Unit) {
        if (_busy.value) return
        viewModelScope.launch {
            _busy.value = true
            try { block() } finally { _busy.value = false }
        }
    }
}

data class ReviewState(
    val card: FlashcardEntity? = null,
    val showAnswer: Boolean = false,
    val remaining: Int = 0,
    val reviewed: Int = 0,
    val loading: Boolean = true,
)

class ReviewViewModel(private val repo: FlashcardRepository, private val topic: String? = null) : ViewModel() {
    private val queue = ArrayDeque<FlashcardEntity>()
    private var reviewed = 0
    private val _state = MutableStateFlow(ReviewState())
    val state: StateFlow<ReviewState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            queue.addAll(repo.due(topic = topic))
            publish(showAnswer = false, loading = false)
        }
    }

    private fun publish(showAnswer: Boolean, loading: Boolean = false) {
        _state.value = ReviewState(queue.firstOrNull(), showAnswer, queue.size, reviewed, loading)
    }

    fun reveal() = publish(showAnswer = true)

    fun grade(g: Grade) {
        val card = queue.removeFirstOrNull() ?: return
        viewModelScope.launch {
            val updated = repo.review(card, g)
            reviewed++
            if (g == Grade.Again) queue.addLast(updated)
            publish(showAnswer = false)
        }
    }
}

data class QuizState(
    val loading: Boolean = true,
    val questions: List<QuizQuestion> = emptyList(),
    val index: Int = 0,
    val selected: Int? = null,
    val score: Int = 0,
) {
    val finished: Boolean get() = questions.isNotEmpty() && index >= questions.size
}

class QuizViewModel(private val repo: FlashcardRepository) : ViewModel() {
    private val _state = MutableStateFlow(QuizState())
    val state: StateFlow<QuizState> = _state.asStateFlow()

    init { start() }

    fun start() {
        viewModelScope.launch {
            val questions = QuizBuilder.build(repo.all().map { it.front to it.back })
            _state.value = QuizState(loading = false, questions = questions)
        }
    }

    fun answer(choice: Int) {
        val s = _state.value
        if (s.selected != null || s.finished) return
        val correct = s.questions[s.index].correctIndex == choice
        _state.value = s.copy(selected = choice, score = s.score + if (correct) 1 else 0)
    }

    fun next() {
        val s = _state.value
        if (s.selected == null) return
        _state.value = s.copy(index = s.index + 1, selected = null)
    }
}

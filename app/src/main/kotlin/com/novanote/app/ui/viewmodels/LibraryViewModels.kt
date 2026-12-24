package com.novanote.app.ui.viewmodels

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.novanote.app.ai.ModelManager
import com.novanote.app.ai.ModelStatus
import com.novanote.app.data.BookRepository
import com.novanote.app.data.BookSummaryEntity
import com.novanote.app.data.PlanItemEntity
import com.novanote.app.domain.StudyPlanner
import com.novanote.app.rag.BookIndexer
import com.novanote.app.rag.BookSummarizer
import com.novanote.app.rag.CardOutcome
import com.novanote.app.rag.CardProgress
import com.novanote.app.rag.IndexProgress
import com.novanote.app.rag.SummaryProgress
import com.novanote.app.rag.TopicCardService
import java.time.LocalDate
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import com.novanote.app.data.DocumentEntity
import com.novanote.app.data.DocumentPageEntity
import com.novanote.app.data.DocumentRepository
import com.novanote.app.data.ImportProgress
import com.novanote.app.data.PdfImporter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class LibraryViewModel(
    private val repo: DocumentRepository,
    private val importer: PdfImporter,
) : ViewModel() {
    val documents: StateFlow<List<DocumentEntity>> = repo.documents()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val progress: StateFlow<ImportProgress?> = importer.progress

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun import(uri: Uri) {
        if (progress.value != null) return
        viewModelScope.launch {
            _message.value = null
            importer.import(uri).onFailure { _message.value = "Import failed: ${it.message}" }
        }
    }

    fun delete(id: Long) { viewModelScope.launch { repo.delete(id) } }
    fun dismissMessage() { _message.value = null }
}

class DocumentViewModel(repo: DocumentRepository, id: Long) : ViewModel() {
    val document: StateFlow<DocumentEntity?> = repo.document(id)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val pages: StateFlow<List<DocumentPageEntity>> = repo.pages(id)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}

/** Everything the book page can do beyond reading: search index, summary, cards, study plan. */
class BookViewModel(
    private val documentId: Long,
    docs: DocumentRepository,
    private val books: BookRepository,
    private val indexer: BookIndexer,
    private val summarizer: BookSummarizer,
    private val cards: TopicCardService,
    private val manager: ModelManager,
) : ViewModel() {
    val document: StateFlow<DocumentEntity?> = docs.document(documentId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val searchModelActive: StateFlow<Boolean> = manager.embedModelId.map { it != null }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), manager.embedModelId.value != null)
    val chatModelReady: StateFlow<Boolean> = manager.status.map { it == ModelStatus.Ready }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)
    val busyWith: StateFlow<String?> = manager.busy

    val overview: StateFlow<BookSummaryEntity?> = books.observeFinalSummary(documentId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val customSummaries: StateFlow<List<BookSummaryEntity>> = books.customSummaries(documentId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    private val _graphReady = MutableStateFlow(false)
    /** True when the passage links exist (used by "Connect ideas"). */
    val graphReady: StateFlow<Boolean> = _graphReady.asStateFlow()
    val plan: StateFlow<List<PlanItemEntity>> = books.plan(documentId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _indexStatus = MutableStateFlow(0 to 0)
    /** Chunks with a vector from the active search model, and total chunks. */
    val indexStatus: StateFlow<Pair<Int, Int>> = _indexStatus.asStateFlow()
    val indexProgress: StateFlow<IndexProgress?> = indexer.progress.map { it?.takeIf { p -> p.documentId == documentId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val summaryProgress: StateFlow<SummaryProgress?> = summarizer.progress.map { it?.takeIf { p -> p.documentId == documentId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _cardMessage = MutableStateFlow<String?>(null)
    val cardMessage: StateFlow<String?> = _cardMessage.asStateFlow()
    private val _cardBusy = MutableStateFlow<String?>(null)
    val cardBusy: StateFlow<String?> = _cardBusy.asStateFlow()
    private val _cardLive = MutableStateFlow("")
    /** The card text the model has written so far (shown while cards are being made). */
    val cardLive: StateFlow<String> = _cardLive.asStateFlow()

    private fun cardProgress(p: CardProgress) {
        _cardBusy.value = "Request ${minOf(p.step + 1, p.total)} of ${p.total} · ${p.added} cards so far"
        _cardLive.value = p.live
    }

    init {
        viewModelScope.launch {
            combine(manager.embedModelId, indexer.progress) { _, _ -> Unit }.collect {
                _indexStatus.value = runCatching { indexer.status(documentId) }.getOrDefault(0 to 0)
                _graphReady.value = runCatching { indexer.graphReady(documentId) }.getOrDefault(false)
            }
        }
    }

    fun buildIndex() = indexer.start(documentId)
    fun stopIndex() = indexer.cancel()
    fun summarize(quick: Boolean = false) { document.value?.let { summarizer.start(documentId, it.title, quick) } }
    fun stopSummary() = summarizer.cancel()

    /** Summary of a page range and/or a topic. */
    fun summarizePart(topic: String, from: Int?, to: Int?) {
        val d = document.value ?: return
        val range = from?.let { it..maxOf(it, to ?: it) }
        if (topic.isBlank() && range == null) return
        summarizer.startCustom(documentId, d.title, range, topic.ifBlank { null })
    }

    fun deleteCustomSummary(id: Long) { viewModelScope.launch { books.deleteSummary(id) } }

    fun cardsFromTopic(topic: String) = makeCards { d -> cards.fromTopic(d, topic.trim(), ::cardProgress) }

    fun cardsFromPages(from: Int, to: Int) = makeCards { d ->
        cards.fromPages(d, minOf(from, to)..maxOf(from, to), ::cardProgress)
    }

    private fun makeCards(run: suspend (DocumentEntity) -> CardOutcome) {
        val d = document.value ?: return
        if (_cardBusy.value != null) return
        _cardBusy.value = "Starting…"
        _cardMessage.value = null
        viewModelScope.launch {
            try {
                _cardMessage.value = when (val r = run(d)) {
                    is CardOutcome.Created -> "Added ${r.added} cards to the deck “${r.deck}”."
                    CardOutcome.NotInBook -> "I couldn't find that in this book. Try other words or a page range."
                    is CardOutcome.Failed -> r.message
                }
            } finally {
                _cardBusy.value = null
                _cardLive.value = ""
            }
        }
    }

    fun dismissCardMessage() { _cardMessage.value = null }

    /** Builds a day-by-day plan from today until the exam. */
    fun makePlan(daysUntilExam: Int) {
        val d = document.value ?: return
        viewModelScope.launch {
            val today = LocalDate.now().toEpochDay()
            val days = StudyPlanner.build(1, d.pageCount.coerceAtLeast(1), today, today + daysUntilExam.coerceAtLeast(1))
            books.replacePlan(documentId, days.map {
                PlanItemEntity(
                    documentId = documentId, epochDay = it.epochDay, startPage = it.startPage, endPage = it.endPage,
                    title = d.title.take(40), kind = it.kind,
                )
            })
        }
    }

    fun clearPlan() { viewModelScope.launch { books.deletePlan(documentId) } }
    fun setPlanDone(id: Long, done: Boolean) { viewModelScope.launch { books.setPlanDone(id, done) } }
}

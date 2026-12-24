package com.novanote.app.rag

import com.novanote.app.ai.ChatTemplates
import com.novanote.app.ai.ModelManager
import com.novanote.app.ai.Prompts
import com.novanote.app.data.BookRepository
import com.novanote.app.data.BookSummaryEntity
import com.novanote.app.data.DocumentRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class SummaryProgress(
    val documentId: Long,
    val step: Int,
    val total: Int,
    val label: String,
    val running: Boolean,
    val error: String? = null,
    val finished: Boolean = false,
    /** The text the model has written so far for the current step (shown live). */
    val live: String = "",
)

/**
 * Summarizes a book of any length with many small requests (map-reduce):
 * 1. each section of pages is summarized on its own,
 * 2. those summaries are combined in rounds until they fit one request,
 * 3. one last request writes the overview.
 * Every finished piece is saved, so a stopped run resumes where it left off.
 */
private const val QUICK_KEEP = 0.4

class BookSummarizer(
    private val docs: DocumentRepository,
    private val books: BookRepository,
    private val manager: ModelManager,
    private val retriever: DocumentRetriever,
    private val scope: CoroutineScope,
    private val personal: () -> String = { "" },
) {
    private val _progress = MutableStateFlow<SummaryProgress?>(null)
    val progress: StateFlow<SummaryProgress?> = _progress.asStateFlow()
    private var job: Job? = null

    fun isRunning() = job?.isActive == true

    /** [quick] reads only the most informative ~40% of each page: about 2 to 3 times faster, less detail. */
    fun start(documentId: Long, title: String, quick: Boolean = false) {
        if (isRunning()) return
        job = scope.launch {
            val ran = manager.exclusive("Summarizing “$title”") { runAll(documentId, title, quick) }
            if (ran == null) {
                _progress.value = SummaryProgress(documentId, 0, 0, "", false, "The model is busy with another task. Try again in a moment.")
            }
        }
    }

    /**
     * Summarizes only some pages, or only what the book says about a topic. Same many-small-requests method as
     * the whole-book summary, but the result is saved as its own labelled summary.
     */
    fun startCustom(documentId: Long, title: String, pages: IntRange?, topic: String?) {
        if (isRunning()) return
        job = scope.launch {
            val ran = manager.exclusive("Summarizing “$title”") { runCustom(documentId, title, pages, topic?.trim().orEmpty()) }
            if (ran == null) {
                _progress.value = SummaryProgress(documentId, 0, 0, "", false, "The model is busy with another task. Try again in a moment.")
            }
        }
    }

    /** Stops after the current request; finished sections are kept. */
    fun cancel() {
        job?.cancel()
        scope.launch { manager.stop() }
    }

    /** One request whose text streams into [progress] as it is written. */
    private suspend fun gen(user: String, maxTokens: Int, temperature: Float): Result<String> =
        manager.complete(prompt(user), maxTokens, temperature) { text ->
            _progress.value = _progress.value?.copy(live = text)
        }

    private fun prompt(user: String) =
        ChatTemplates.build(manager.loadedChatFormat(), listOf("user" to user), Prompts.SUMMARY_SYSTEM)

    private suspend fun runAll(documentId: Long, title: String, quick: Boolean) {
        if (manager.status.value != com.novanote.app.ai.ModelStatus.Ready) {
            _progress.value = SummaryProgress(documentId, 0, 0, "", false, "No chat model is loaded.")
            return
        }
        try {
            var pages = docs.pagesOnce(documentId).map { it.pageNumber to it.text }
            if (quick) {
                val tf = Extractive.termFrequencies(pages)
                pages = pages.map { (n, t) -> n to Extractive.trim(t, QUICK_KEEP, tf) }
            }
            val sections = SummaryPlanner.sections(pages, SummaryPlanner.targetChars(manager.loadedContext()))
            if (sections.isEmpty()) {
                _progress.value = SummaryProgress(documentId, 0, 0, "", false, "This book has no text to summarize.")
                return
            }
            // a different context size gives different sections: old pieces would overlap, so start over
            val existing = books.summariesAt(documentId, 0)
            val planned = sections.map { it.startPage to it.endPage }.toSet()
            if (existing.any { (it.startPage to it.endPage) !in planned }) books.clearAllSummaries(documentId)
            books.clearSummariesFrom(documentId, 1) // upper levels are cheap to redo and depend on level 0

            val have = books.summariesAt(documentId, 0).associateBy { it.startPage to it.endPage }
            var step = have.size
            var total = sections.size + 2

            fun report(label: String) {
                _progress.value = SummaryProgress(documentId, step, total, label, true)
            }

            // 1) sections
            sections.forEachIndexed { i, s ->
                if (!kotlinx.coroutines.currentCoroutineContext().isActive) return
                if ((s.startPage to s.endPage) in have) return@forEachIndexed
                report("Section ${i + 1} of ${sections.size} (pages ${s.startPage}–${s.endPage})")
                val text = gen(Prompts.sectionSummary(s.startPage, s.endPage, s.text), 150, 0.2f)
                    .getOrElse { fail(documentId, step, total, it); return }
                books.saveSummary(BookSummaryEntity(documentId = documentId, level = 0, startPage = s.startPage, endPage = s.endPage, text = text, createdAt = System.currentTimeMillis()))
                step++
            }

            // 2) combine in rounds
            var items = books.summariesAt(documentId, 0).map { Piece(it.startPage, it.endPage, it.text) }
            val fit = SummaryPlanner.targetChars(manager.loadedContext())
            var level = 1
            while (items.sumOf { it.text.length } > fit && level <= 6) {
                val groups = SummaryPlanner.groups(items, fit)
                if (groups.size >= items.size) break
                total += groups.size
                val next = ArrayList<Piece>()
                for ((gi, g) in groups.withIndex()) {
                    if (!kotlinx.coroutines.currentCoroutineContext().isActive) return
                    val a = g.first().startPage
                    val b = g.last().endPage
                    val merged = if (g.size == 1) {
                        g.first().text
                    } else {
                        report("Combining round $level, part ${gi + 1} of ${groups.size}")
                        gen(Prompts.reduceSummary(g.map { Triple(it.startPage, it.endPage, it.text) }), 200, 0.2f)
                            .getOrElse { fail(documentId, step, total, it); return }
                    }
                    books.saveSummary(BookSummaryEntity(documentId = documentId, level = level, startPage = a, endPage = b, text = merged, createdAt = System.currentTimeMillis()))
                    next += Piece(a, b, merged)
                    step++
                }
                items = next
                level++
            }

            // 3) overview
            report("Writing the overview")
            val notes = items.joinToString("\n\n") { "[pages ${it.startPage}–${it.endPage}] ${it.text}" }
            val overview = gen(Prompts.finalSummary(title, notes), 350, 0.3f)
                .getOrElse { fail(documentId, step, total, it); return }
            books.clearSummariesFrom(documentId, BookRepository.FINAL_LEVEL)
            books.saveSummary(BookSummaryEntity(documentId = documentId, level = BookRepository.FINAL_LEVEL, startPage = sections.first().startPage, endPage = sections.last().endPage, text = overview, createdAt = System.currentTimeMillis()))
            _progress.value = SummaryProgress(documentId, total, total, "Done", false, finished = true)
        } catch (e: kotlinx.coroutines.CancellationException) {
            _progress.value = _progress.value?.copy(running = false, label = "Stopped. Progress is saved; press Summarize to continue.")
            throw e
        }
    }

    private suspend fun runCustom(documentId: Long, title: String, pages: IntRange?, topic: String) {
        if (manager.status.value != com.novanote.app.ai.ModelStatus.Ready) {
            _progress.value = SummaryProgress(documentId, 0, 0, "", false, "No chat model is loaded.")
            return
        }
        try {
            val fit = SummaryPlanner.targetChars(manager.loadedContext())
            val label: String
            val sections: List<Piece>
            if (topic.isNotBlank()) {
                val hit = retriever.search(documentId, topic, k = 14, pages = pages, broad = true)
                if (!hit.relevant || hit.ranked.isEmpty()) {
                    _progress.value = SummaryProgress(documentId, 0, 0, "", false, "I couldn't find that topic in this book. Try other words or a page range.")
                    return
                }
                val ordered = hit.ranked.sortedWith(compareBy({ it.page }, { it.idx }))
                sections = TopicCardService.batches(ordered, fit).map { g ->
                    Piece(g.minOf { it.page }, g.maxOf { it.page }, g.joinToString("\n\n") { "[p. ${it.page}] ${it.text}" })
                }
                label = "topic: ${topic.take(40)}" + (pages?.let { " in pages ${it.first}–${it.last}" } ?: "")
            } else if (pages != null) {
                val src = docs.pagesOnce(documentId).filter { it.pageNumber in pages }.map { it.pageNumber to it.text }
                sections = SummaryPlanner.sections(src, fit)
                label = if (pages.first == pages.last) "page ${pages.first}" else "pages ${pages.first}–${pages.last}"
            } else {
                return
            }
            if (sections.isEmpty()) {
                _progress.value = SummaryProgress(documentId, 0, 0, "", false, "There is no text in that range.")
                return
            }

            var step = 0
            var total = sections.size + 1
            fun report(text: String) { _progress.value = SummaryProgress(documentId, step, total, text, true) }

            // 1) summarize each section (skipped when everything fits in one request)
            var items = sections
            if (sections.size > 1) {
                val out = ArrayList<Piece>()
                sections.forEachIndexed { i, s ->
                    if (!kotlinx.coroutines.currentCoroutineContext().isActive) return
                    report("Section ${i + 1} of ${sections.size} (pages ${s.startPage}–${s.endPage})")
                    val t = gen(Prompts.sectionSummary(s.startPage, s.endPage, s.text), 150, 0.2f)
                        .getOrElse { fail(documentId, step, total, it); return }
                    out += Piece(s.startPage, s.endPage, t)
                    step++
                }
                items = out
            }
            // 2) combine in rounds while the notes are too long for one request
            var round = 1
            while (items.sumOf { it.text.length } > fit && round <= 6) {
                val groups = SummaryPlanner.groups(items, fit)
                if (groups.size >= items.size) break
                total += groups.size
                val next = ArrayList<Piece>()
                for ((gi, g) in groups.withIndex()) {
                    if (!kotlinx.coroutines.currentCoroutineContext().isActive) return
                    val merged = if (g.size == 1) g.first().text else {
                        report("Combining round $round, part ${gi + 1} of ${groups.size}")
                        gen(Prompts.reduceSummary(g.map { Triple(it.startPage, it.endPage, it.text) }), 200, 0.2f)
                            .getOrElse { fail(documentId, step, total, it); return }
                    }
                    next += Piece(g.first().startPage, g.last().endPage, merged)
                    step++
                }
                items = next
                round++
            }
            // 3) write the summary
            report("Writing the summary")
            val notes = if (sections.size == 1 && items === sections) items[0].text
                else items.joinToString("\n\n") { "[pages ${it.startPage}–${it.endPage}] ${it.text}" }
            val text = gen(Prompts.customSummary(title, label, notes), 330, 0.3f)
                .getOrElse { fail(documentId, step, total, it); return }
            books.saveSummary(
                BookSummaryEntity(
                    documentId = documentId, level = BookRepository.CUSTOM_LEVEL, startPage = items.first().startPage,
                    endPage = items.last().endPage, text = text, createdAt = System.currentTimeMillis(), label = label,
                ),
            )
            _progress.value = SummaryProgress(documentId, total, total, "Done", false, finished = true)
        } catch (e: kotlinx.coroutines.CancellationException) {
            _progress.value = _progress.value?.copy(running = false, label = "Stopped.")
            throw e
        }
    }

    private fun fail(documentId: Long, step: Int, total: Int, e: Throwable) {
        _progress.value = SummaryProgress(documentId, step, total, "", false, e.message ?: "The summary failed.")
    }
}

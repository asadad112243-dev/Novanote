package com.novanote.app.rag

import com.novanote.app.ai.ModelManager
import com.novanote.app.data.BookRepository
import com.novanote.app.data.DocumentRepository
import com.novanote.app.data.VectorCodec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class IndexProgress(
    val documentId: Long,
    val done: Int,
    val total: Int,
    val running: Boolean,
    val message: String? = null,
)

/**
 * Builds a book's search index: splits it into chunks and embeds each one. Safe to stop and restart:
 * chunks that already have a vector from the current embedding model are skipped.
 */
class BookIndexer(
    private val docs: DocumentRepository,
    private val books: BookRepository,
    private val manager: ModelManager,
    private val retriever: DocumentRetriever,
    private val scope: CoroutineScope,
) {
    private val _progress = MutableStateFlow<IndexProgress?>(null)
    val progress: StateFlow<IndexProgress?> = _progress.asStateFlow()
    private var job: Job? = null

    fun isRunning() = job?.isActive == true

    /** True when this book's passage links exist for the active search model. */
    suspend fun graphReady(documentId: Long): Boolean {
        val model = manager.embedModelId.value ?: return false
        val info = books.graphInfo(documentId) ?: return false
        return info.model == model && info.chunkCount == books.chunkCount(documentId)
    }

    /** Chunks done and total for a book with the currently active embedding model. */
    suspend fun status(documentId: Long): Pair<Int, Int> {
        books.ensureChunks(documentId, docs.pagesOnce(documentId))
        val total = books.chunkCount(documentId)
        val model = manager.embedModelId.value ?: return 0 to total
        return books.embeddedCount(documentId, model) to total
    }

    fun start(documentId: Long) {
        if (isRunning()) return
        val model = manager.embedModelId.value
        if (model == null) {
            _progress.value = IndexProgress(documentId, 0, 0, false, "Load a search model first (Models → Use for search).")
            return
        }
        job = scope.launch {
            try {
                books.ensureChunks(documentId, docs.pagesOnce(documentId))
                val total = books.chunkCount(documentId)
                var done = books.embeddedCount(documentId, model)
                _progress.value = IndexProgress(documentId, done, total, true)
                while (isActive) {
                    // let a running chat reply finish first; two models at once would make both slow
                    while (manager.busy.value != null && isActive) delay(500)
                    val batch = books.unembedded(documentId, model, 16)
                    if (batch.isEmpty()) break
                    for (row in batch) {
                        if (!isActive) break
                        val v = manager.embed(row.text, isQuery = false)
                        if (v == null) {
                            _progress.value = IndexProgress(documentId, done, total, false, "The search model stopped responding. Load it again and resume.")
                            return@launch
                        }
                        books.setEmbedding(row.id, v, model)
                        done++
                        _progress.value = IndexProgress(documentId, done, total, true)
                    }
                }
                if (isActive && done >= total && total > 0) {
                    val info = books.graphInfo(documentId)
                    if (info == null || info.model != model || info.chunkCount != total) {
                        _progress.value = IndexProgress(documentId, done, total, true, "Linking related passages…")
                        val rows = books.chunks(documentId)
                        val vectors = Array(rows.size) { n ->
                            val r = rows[n]
                            if (r.embedModel == model && r.embedding != null) VectorCodec.fromBytes(r.embedding) else null
                        }
                        val graph = GraphBuilder.build(vectors, k = 5, minSim = manager.activeEmbedStyle().relevanceThreshold + 0.15f)
                        books.saveGraph(documentId, model, rows.size, graph.encode())
                    }
                }
                retriever.forget(documentId)
                _progress.value = IndexProgress(documentId, done, total, false, if (done >= total) "Ready" else "Paused")
            } catch (e: kotlinx.coroutines.CancellationException) {
                retriever.forget(documentId)
                _progress.value = _progress.value?.copy(running = false, message = "Paused")
                throw e
            } catch (e: Throwable) {
                _progress.value = IndexProgress(documentId, 0, 0, false, "Indexing failed: ${e.message}")
            }
        }
    }

    fun cancel() { job?.cancel() }
}

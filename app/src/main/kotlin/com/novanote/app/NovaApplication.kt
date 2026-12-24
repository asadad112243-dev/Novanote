package com.novanote.app

import android.app.Application
import android.content.Context
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import androidx.room.Room
import com.novanote.app.ai.LlamaCppRuntime
import com.novanote.app.ai.LlamaTextEmbedder
import com.novanote.app.ai.LocalModelRuntime
import com.novanote.app.ai.ModelManager
import com.novanote.app.data.DocumentRepository
import com.novanote.app.data.FlashcardRepository
import com.novanote.app.data.MIGRATION_1_2
import com.novanote.app.data.MIGRATION_2_3
import com.novanote.app.data.MIGRATION_3_4
import com.novanote.app.data.MIGRATION_4_5
import com.novanote.app.data.BookRepository
import com.novanote.app.data.ProfileStore
import com.novanote.app.rag.BookIndexer
import com.novanote.app.rag.BookSummarizer
import com.novanote.app.rag.TopicCardService
import kotlinx.coroutines.flow.MutableStateFlow
import com.novanote.app.data.NotebookRepository
import com.novanote.app.data.PdfImporter
import com.novanote.app.rag.DocumentRetriever
import com.novanote.app.data.NovaDatabase
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Hand-rolled DI for Sprint 1. Swap for Hilt once modules are split out. */
class AppContainer(context: Context) {
    /** Outlives ViewModels so autosave can finish after the user leaves a screen. */
    val appScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO +
            CoroutineExceptionHandler { _, error -> CrashReporter.record(context, error, "app-scope") },
    )

    private val db = Room.databaseBuilder(context, NovaDatabase::class.java, "nova.db")
        .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
        .build()
    val repository = NotebookRepository(db.notebookDao(), db.pageDao())
    val documents = DocumentRepository(db.documentDao())
    val pdfImporter = PdfImporter(context, documents)
    val flashcards = FlashcardRepository(db.flashcardDao())
    val books = BookRepository(db.bookDao())
    val prefs = context.getSharedPreferences("nova", Context.MODE_PRIVATE)
    val profile = ProfileStore(prefs)

    /** Real on-device inference (llama.cpp via :llama). Swap in DevRuntime() for UI work without a model. */
    val runtime: LocalModelRuntime = LlamaCppRuntime(context)
    val modelManager = ModelManager(context, runtime, prefs, LlamaTextEmbedder(context))

    val retriever = DocumentRetriever(
        docs = documents,
        books = books,
        embed = { text, isQuery -> modelManager.embed(text, isQuery) },
        activeModel = { modelManager.embedModelId.value },
        threshold = { modelManager.activeEmbedStyle().relevanceThreshold },
    )
    val indexer = BookIndexer(documents, books, modelManager, retriever, appScope)
    val summarizer = BookSummarizer(documents, books, modelManager, retriever, appScope) { profile.snippet() }
    val cardService = TopicCardService(retriever, flashcards, modelManager)

    /** Set by the book page's "Ask about this book"; the main screen opens AI Studio on that document. */
    val askRequest = MutableStateFlow<Long?>(null)

    init {
        appScope.launch {
            repository.seedIfEmpty()
            documents.deleteStale()
            modelManager.autoLoadEmbedder()
            modelManager.autoLoadLast()
        }
    }
}

class NovaApplication : Application() {
    /** Created on first use so a failure shows up as a readable report instead of a silent crash. */
    val container: AppContainer by lazy { AppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        CrashReporter.install(this)
        runCatching { PDFBoxResourceLoader.init(applicationContext) }
            .onFailure { CrashReporter.record(this, it, "pdfbox-init") }
    }
}

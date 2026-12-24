package com.novanote.app.ui.viewmodels

import androidx.compose.runtime.Composable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.novanote.app.data.NotebookRepository
import com.novanote.app.data.TextImport
import com.novanote.app.data.NotebookRow
import com.novanote.app.data.PageEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Composable
inline fun <reified VM : ViewModel> vmOf(key: String, crossinline create: () -> VM): VM =
    viewModel(key = key, factory = viewModelFactory { initializer { create() } })

class HomeViewModel(repo: NotebookRepository) : ViewModel() {
    val recent: StateFlow<List<PageEntity>> = repo.recentPages(5)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class NotebooksViewModel(private val repo: NotebookRepository) : ViewModel() {
    val notebooks: StateFlow<List<NotebookRow>> = repo.notebooks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()
    fun setQuery(q: String) { _query.value = q }

    val results: StateFlow<List<PageEntity>> = _query
        .debounce(200)
        .flatMapLatest { q -> if (q.isBlank()) flowOf(emptyList()) else repo.search(q) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun createNotebook(name: String) { viewModelScope.launch { repo.createNotebook(name) } }
    fun deleteNotebook(id: Long) { viewModelScope.launch { repo.deleteNotebook(id) } }
}

class PagesViewModel(private val repo: NotebookRepository, private val notebookId: Long) : ViewModel() {
    val notebookName: StateFlow<String> = repo.notebook(notebookId)
        .map { it?.name ?: "" }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")
    val pages: StateFlow<List<PageEntity>> = repo.pages(notebookId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _importMessage = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    val importMessage: StateFlow<String?> = _importMessage

    fun dismissImportMessage() { _importMessage.value = null }

    /** Each picked .md / .txt file becomes one page of this notebook (its text is kept as written). */
    fun importMarkdown(resolver: android.content.ContentResolver, uris: List<android.net.Uri>) {
        viewModelScope.launch {
            var ok = 0
            val problems = ArrayList<String>()
            for (u in uris) {
                val name = runCatching { TextImport.displayName(resolver, u) }.getOrDefault("note.md")
                runCatching {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { TextImport.read(resolver, u) }
                }.onSuccess { text ->
                    repo.createPage(notebookId, TextImport.titleOf(name), text)
                    ok++
                }.onFailure { problems += "$name: ${it.message ?: "could not be read"}" }
            }
            _importMessage.value = buildString {
                append(if (ok == 1) "Imported 1 page." else "Imported $ok pages.")
                if (problems.isNotEmpty()) append("\n\nNot imported:\n").append(problems.joinToString("\n"))
            }
        }
    }

    fun createPage(onCreated: (Long) -> Unit) {
        viewModelScope.launch { onCreated(repo.createPage(notebookId)) }
    }
    fun deletePage(id: Long) { viewModelScope.launch { repo.deletePage(id) } }
}

enum class SaveState { Saved, Saving }

class EditorViewModel(
    private val repo: NotebookRepository,
    private val saveScope: CoroutineScope,
    private val pageId: Long,
) : ViewModel() {
    private val _page = MutableStateFlow<PageEntity?>(null)
    val page: StateFlow<PageEntity?> = _page.asStateFlow()

    private val _saveState = MutableStateFlow(SaveState.Saved)
    val saveState: StateFlow<SaveState> = _saveState.asStateFlow()

    private var pendingTitle: String? = null
    private var pendingContent: String? = null
    private var job: Job? = null

    init { viewModelScope.launch { _page.value = repo.getPage(pageId) } }

    /** Debounced autosave. Runs in the app scope so it survives leaving the screen. */
    fun onEdit(title: String, content: String) {
        pendingTitle = title
        pendingContent = content
        _saveState.value = SaveState.Saving
        job?.cancel()
        job = saveScope.launch { delay(600); persist() }
    }

    private suspend fun persist() {
        val t = pendingTitle ?: return
        val c = pendingContent ?: return
        repo.savePage(pageId, t, c)
        if (pendingTitle == t && pendingContent == c) {
            pendingTitle = null
            pendingContent = null
            _saveState.value = SaveState.Saved
        }
    }

    fun flush() {
        job?.cancel()
        saveScope.launch { persist() }
    }

    override fun onCleared() = flush()
}

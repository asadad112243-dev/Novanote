package com.novanote.app.ui.viewmodels

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.novanote.app.ai.GenerationEvent
import com.novanote.app.ai.GenerationRequest
import com.novanote.app.ai.LoadResult
import com.novanote.app.ai.ModelManager
import com.novanote.app.ai.ModelStatus
import com.novanote.app.ai.PromptBuilder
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

class ModelsViewModel(private val manager: ModelManager) : ViewModel() {
    val models = manager.models
    val loadedId = manager.loadedId
    val searchModelId = manager.embedModelId
    val status = manager.status
    val runtimeName: String = manager.runtime.name
    val contexts = manager.contexts
    fun contextChoices(m: com.novanote.app.ai.InstalledModel) = manager.contextChoices(m)
    fun contextFor(m: com.novanote.app.ai.InstalledModel) = manager.contextFor(m)
    fun setContext(id: String, tokens: Int) = manager.setContext(id, tokens)
    val autoLoad = manager.autoLoad
    fun setAutoLoad(on: Boolean) = manager.setAutoLoad(on)
    fun memoryNeededMb(m: com.novanote.app.ai.InstalledModel, ctx: Int): Long = manager.estimateMemoryBytes(m, ctx) shr 20
    fun memoryFreeMb(): Long = manager.availableMemoryBytes() shr 20

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    fun import(uri: Uri) = launchBusy("Importing model… large files can take a minute.") {
        manager.import(uri)
            .onSuccess { _message.value = "Imported ${it.name}." }
            .onFailure { _message.value = "Import failed: ${it.message}" }
    }

    fun load(id: String) = launchBusy("Loading model…") {
        _message.value = when (val r = manager.load(id)) {
            LoadResult.Success -> "Model ready."
            is LoadResult.Error -> r.message
        }
    }

    fun useForSearch(id: String) = launchBusy("Loading search model…") {
        _message.value = when (val r = manager.useForSearch(id)) {
            LoadResult.Success -> "Search model ready. Open a book and press Build search index."
            is LoadResult.Error -> r.message
        }
    }

    fun stopSearch() = launchBusy(null) { manager.stopUsingForSearch(); _message.value = "Search model stopped." }

    fun unload() = launchBusy(null) { manager.unload(); _message.value = "Model unloaded." }
    fun delete(id: String) = launchBusy(null) { manager.delete(id); _message.value = "Model deleted." }
    fun dismissMessage() { _message.value = null }

    private fun launchBusy(start: String?, block: suspend () -> Unit) {
        viewModelScope.launch {
            _busy.value = true
            start?.let { _message.value = it }
            try { block() } finally { _busy.value = false }
        }
    }
}

package com.novanote.app.ai

import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

/**
 * Stand-in runtime. It validates the GGUF file and runs the real lifecycle and streaming
 * path, but produces a canned reply. Replace with a llama.cpp-backed runtime (see docs/).
 */
class DevRuntime : LocalModelRuntime {
    override val name = "Dev runtime (no real inference)"

    private val _status = MutableStateFlow(ModelStatus.Unloaded)
    override val status: StateFlow<ModelStatus> = _status.asStateFlow()

    @Volatile private var stopRequested = false

    override suspend fun load(model: ModelConfiguration): LoadResult {
        _status.value = ModelStatus.Validating
        val problem = GgufReader.inspect(File(model.filePath)).exceptionOrNull()?.message
        if (problem != null) {
            _status.value = ModelStatus.Failed
            return LoadResult.Error(LoadError.InvalidFile, problem)
        }
        _status.value = ModelStatus.Loading
        delay(400)
        _status.value = ModelStatus.Ready
        return LoadResult.Success
    }

    override fun generate(request: GenerationRequest): Flow<GenerationEvent> = flow {
        if (_status.value != ModelStatus.Ready) {
            emit(GenerationEvent.Failed("No model is loaded."))
            return@flow
        }
        stopRequested = false
        _status.value = ModelStatus.Generating
        try {
            val question = request.prompt
                .substringAfterLast("<|im_start|>user\n")
                .substringBefore("<|im_end|>")
                .substringAfterLast("Question: ")
                .trim()
            val reply = "The local runtime is not connected to llama.cpp yet. You asked: $question"
            for (word in reply.split(" ")) {
                if (stopRequested) break
                emit(GenerationEvent.Token("$word "))
                delay(35)
            }
            emit(GenerationEvent.Completed)
        } finally {
            if (_status.value == ModelStatus.Generating) _status.value = ModelStatus.Ready
        }
    }.flowOn(Dispatchers.Default)

    override suspend fun stop() { stopRequested = true }

    override suspend fun unload() {
        _status.value = ModelStatus.Unloading
        _status.value = ModelStatus.Unloaded
    }
}

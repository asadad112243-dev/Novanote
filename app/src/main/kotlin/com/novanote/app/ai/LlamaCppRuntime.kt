package com.novanote.app.ai

import android.content.Context
import com.arm.aichat.AiChat
import com.arm.aichat.InferenceEngine
import com.arm.aichat.ModelLoadException
import com.arm.aichat.PromptTooLongException
import com.arm.aichat.UnsupportedArchitectureException
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow

/**
 * Real inference through llama.cpp, built from source in the :llama module (see docs/LLAMA_CPP_INTEGRATION.md).
 * The GGUF is checked in Kotlin first ([GgufReader]) so a bad file never reaches native code.
 * Each request is stateless: the full prompt (already in the model's chat format) is sent every time.
 */
class LlamaCppRuntime(private val context: Context) : LocalModelRuntime {
    override val name = "llama.cpp (on-device)"

    private val _status = MutableStateFlow(ModelStatus.Unloaded)
    override val status: StateFlow<ModelStatus> = _status.asStateFlow()

    private var engine: InferenceEngine? = null

    private fun engine(): InferenceEngine =
        engine ?: AiChat.getInferenceEngine(context).also { engine = it }

    override suspend fun load(model: ModelConfiguration): LoadResult {
        _status.value = ModelStatus.Validating
        val file = File(model.filePath)
        val info = GgufReader.inspect(file).getOrElse {
            _status.value = ModelStatus.Failed
            return LoadResult.Error(LoadError.InvalidFile, it.message ?: "Invalid GGUF file.")
        }
        LoadDiagnosis.preCheck(file, info)?.let {
            _status.value = ModelStatus.Failed
            return LoadResult.Error(it.kind, it.message)
        }
        _status.value = ModelStatus.Loading
        return try {
            val e = engine()
            e.state.first { it is InferenceEngine.State.Initialized || it is InferenceEngine.State.Error }
            if (e.state.value is InferenceEngine.State.Error) e.cleanUp() // reset a previous failure
            e.loadModel(model.filePath, model.contextLength)
            _status.value = ModelStatus.Ready
            LoadResult.Success
        } catch (c: CancellationException) {
            throw c
        } catch (t: UnsupportedArchitectureException) {
            _status.value = ModelStatus.Failed
            LoadDiagnosis.explain(t.message.orEmpty(), info).let { LoadResult.Error(it.kind, it.message) }
        } catch (t: ModelLoadException) {
            _status.value = ModelStatus.Failed
            LoadDiagnosis.explain(t.detail, info).let { LoadResult.Error(it.kind, it.message) }
        } catch (t: Throwable) { // includes UnsatisfiedLinkError (native library missing)
            _status.value = ModelStatus.Failed
            LoadResult.Error(LoadError.InitFailed, t.message ?: "The model could not be loaded.")
        }
    }

    override fun generate(request: GenerationRequest): Flow<GenerationEvent> = flow {
        val e = engine
        if (e == null || _status.value != ModelStatus.Ready) {
            emit(GenerationEvent.Failed("No model is loaded."))
            return@flow
        }
        _status.value = ModelStatus.Generating
        try {
            val filter = StopMarkerFilter()
            var stopped = false
            e.generate(request.prompt, request.maxTokens, request.temperature, request.topP)
                .collect { piece ->
                    if (stopped) return@collect
                    val step = filter.feed(piece)
                    if (step.emit.isNotEmpty()) emit(GenerationEvent.Token(step.emit))
                    if (step.stop) { stopped = true; e.stopGeneration() }
                }
            if (!stopped) filter.flush().let { if (it.isNotEmpty()) emit(GenerationEvent.Token(it)) }
            emit(GenerationEvent.Completed)
        } catch (c: CancellationException) {
            throw c
        } catch (err: PromptTooLongException) {
            emit(GenerationEvent.Failed(err.message ?: "Prompt too long."))
        } catch (err: Throwable) {
            emit(GenerationEvent.Failed(err.message ?: "Generation failed."))
        } finally {
            if (_status.value == ModelStatus.Generating) _status.value = ModelStatus.Ready
        }
    }

    override suspend fun stop() { engine?.stopGeneration() }

    override suspend fun unload() {
        _status.value = ModelStatus.Unloading
        runCatching {
            val e = engine
            if (e != null && (e.state.value is InferenceEngine.State.ModelReady || e.state.value is InferenceEngine.State.Error)) e.cleanUp()
        }
        _status.value = ModelStatus.Unloaded
    }
}

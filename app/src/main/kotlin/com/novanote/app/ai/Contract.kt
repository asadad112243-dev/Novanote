package com.novanote.app.ai

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

data class ModelConfiguration(
    val id: String,
    val name: String,
    val filePath: String,
    val contextLength: Int = 4096,
)

data class GenerationRequest(
    val prompt: String,
    val maxTokens: Int = 512,
    val temperature: Float = 0.7f,
    val topP: Float = 0.9f,
    val contextSize: Int = 4096,
)

sealed interface GenerationEvent {
    data class Token(val text: String) : GenerationEvent
    data object Completed : GenerationEvent
    data class Failed(val message: String) : GenerationEvent
}

/** UNLOADED -> VALIDATING -> LOADING -> READY -> GENERATING -> READY -> UNLOADING -> UNLOADED */
enum class ModelStatus { Unloaded, Validating, Loading, Ready, Generating, Unloading, Failed }

enum class LoadError { InvalidFile, Unsupported, InsufficientMemory, InitFailed }

sealed interface LoadResult {
    data object Success : LoadResult
    data class Error(val reason: LoadError, val message: String) : LoadResult
}

/**
 * Unified inference interface. Notebook code depends only on this, never on llama.cpp,
 * so the app compiles and runs with no native runtime present.
 */
interface LocalModelRuntime {
    val name: String
    val status: StateFlow<ModelStatus>
    suspend fun load(model: ModelConfiguration): LoadResult
    fun generate(request: GenerationRequest): Flow<GenerationEvent>
    suspend fun stop()
    suspend fun unload()
}

enum class ModelKind { Chat, Embedding }

/** Turns text into vectors for search. Separate from [LocalModelRuntime]: it is a different model. */
interface TextEmbedder {
    /** Loads the model; returns the vector size or a failure with a readable message. */
    suspend fun load(path: String): Result<Int>
    suspend fun embed(text: String): FloatArray
    suspend fun unload()
}

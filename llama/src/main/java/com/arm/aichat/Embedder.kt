package com.arm.aichat

import android.content.Context
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext

class EmbeddingException(message: String) : Exception(message)

/**
 * Text embeddings from a GGUF embedding model (bge, Qwen3-Embedding, nomic...). Independent of the chat model:
 * it has its own model and context in native memory. All native calls run on one thread.
 */
class Embedder private constructor(private val nativeLibDir: String) {
    private external fun nativeInit(nativeLibDir: String)
    private external fun nativeLoad(path: String, nCtx: Int): Int
    private external fun nativeLastError(): String
    private external fun nativeEmbed(text: String): FloatArray?
    private external fun nativeUnload()

    @OptIn(ExperimentalCoroutinesApi::class)
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1)

    @Volatile var dimension: Int = 0
        private set

    /** Loads the model and returns the embedding size. Throws [EmbeddingException] with a readable reason. */
    suspend fun load(path: String, contextTokens: Int = 512): Int = withContext(dispatcher) {
        System.loadLibrary("ai-chat")
        nativeInit(nativeLibDir)
        val r = nativeLoad(path, contextTokens)
        if (r <= 0) {
            throw EmbeddingException(
                when (r) {
                    -1 -> "The embedding model could not be loaded." + reason(nativeLastError())
                    -2 -> "Not enough memory for the embedding model."
                    -3 -> "This model is not an embedding model."
                    else -> "Embedding model failed to load ($r)."
                },
            )
        }
        dimension = r
        r
    }

    private fun reason(raw: String): String {
        val line = raw.lines().lastOrNull { it.isNotBlank() }?.trim().orEmpty()
        return if (line.isEmpty()) " The file may be damaged or from a model family this llama.cpp does not know." else " Reason: ${line.take(200)}"
    }

    /** L2-normalised embedding of [text]. */
    suspend fun embed(text: String): FloatArray = withContext(dispatcher) {
        nativeEmbed(text) ?: throw EmbeddingException("Embedding failed.")
    }

    suspend fun unload() = withContext(dispatcher) {
        nativeUnload()
        dimension = 0
    }

    companion object {
        @Volatile private var instance: Embedder? = null
        fun get(context: Context): Embedder = instance ?: synchronized(this) {
            instance ?: Embedder(context.applicationInfo.nativeLibraryDir).also { instance = it }
        }
    }
}

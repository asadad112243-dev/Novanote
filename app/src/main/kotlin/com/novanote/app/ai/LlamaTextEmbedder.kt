package com.novanote.app.ai

import android.content.Context
import com.arm.aichat.Embedder

class LlamaTextEmbedder(private val context: Context) : TextEmbedder {
    private val embedder: Embedder by lazy { Embedder.get(context) }

    override suspend fun load(path: String): Result<Int> =
        try { Result.success(embedder.load(path)) } catch (t: Throwable) { Result.failure(t) } // includes UnsatisfiedLinkError

    override suspend fun embed(text: String): FloatArray = embedder.embed(text)

    override suspend fun unload() { runCatching { embedder.unload() } }
}

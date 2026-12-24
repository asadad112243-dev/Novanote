package com.novanote.app.ai

import android.app.ActivityManager
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class InstalledModel(
    val id: String,
    val name: String,
    val file: File,
    val sizeBytes: Long,
    val quantization: String,
    val contextLength: Int = 0,
    val chatFormat: ChatFormat = ChatFormat.ChatMl,
    /** KV-cache bytes per context token (f16); 0 = unknown. */
    val kvBytesPerToken: Long = 0,
    val kind: ModelKind = ModelKind.Chat,
    val embedStyle: EmbedStyle = EmbedStyle.Plain,
)

private const val COMPUTE_ALLOWANCE = 256L * 1024 * 1024 // llama.cpp scratch buffers

/**
 * Model registry + lifecycle. Each model lives in filesDir/models/<id>/ as model.gguf plus a
 * model.json manifest (so no database migration is needed). Files stay in private storage.
 */
/** Bump when [ChatTemplates.detect] learns new model families, so stored formats are re-detected once. */
private const val FORMAT_VERSION = 2

class ModelManager(
    private val context: Context,
    val runtime: LocalModelRuntime,
    private val prefs: SharedPreferences,
    private val embedder: TextEmbedder,
) {
    private val dir = File(context.filesDir, "models").apply { mkdirs() }
    private val mutex = Mutex()

    private val _models = MutableStateFlow(scan())
    val models: StateFlow<List<InstalledModel>> = _models.asStateFlow()

    /** Context length the user picked per model (applied on the next Load). */
    private val _contexts = MutableStateFlow(
        prefs.all.mapNotNull { (k, v) -> if (k.startsWith("ctx_") && v is Int) k.removePrefix("ctx_") to v else null }.toMap(),
    )
    val contexts: StateFlow<Map<String, Int>> = _contexts.asStateFlow()

    /** Sizes offered for a model: never above what the model was trained for. */
    fun contextChoices(m: InstalledModel): List<Int> {
        val max = if (m.contextLength > 0) m.contextLength else 8192
        return listOf(2048, 4096, 8192, 16384, 32768, 65536, 131072).filter { it <= max }.ifEmpty { listOf(max) }
    }

    fun contextFor(m: InstalledModel): Int =
        _contexts.value[m.id] ?: minOf(4096, contextChoices(m).last())

    fun setContext(id: String, tokens: Int) {
        prefs.edit().putInt("ctx_$id", tokens).apply()
        _contexts.value = _contexts.value + (id to tokens)
    }

    private val _loadedId = MutableStateFlow<String?>(null)
    val loadedId: StateFlow<String?> = _loadedId.asStateFlow()

    val status: StateFlow<ModelStatus> = runtime.status

    private fun scan(): List<InstalledModel> =
        dir.listFiles { f -> f.isDirectory }.orEmpty().mapNotNull { d ->
            val gguf = File(d, "model.gguf")
            if (!gguf.exists()) return@mapNotNull null
            val meta = runCatching { JSONObject(File(d, "model.json").readText()) }.getOrNull()
            // Models imported before the memory estimate existed: read the numbers from the GGUF header once.
            // Also re-detect the chat format when the app learns new families (stored value may be a wrong ChatML guess).
            if (meta != null && (!meta.has("kv_bytes_per_token") || !meta.has("kind") || meta.optInt("format_v", 0) < FORMAT_VERSION)) {
                val info = GgufReader.inspect(gguf).getOrNull()
                runCatching {
                    if (!meta.has("kv_bytes_per_token")) meta.put("kv_bytes_per_token", info?.kvBytesPerToken ?: 0L)
                    if (meta.optInt("format_v", 0) < FORMAT_VERSION && info != null) {
                        meta.put("chat_format", ChatTemplates.detect(info.chatTemplate).name)
                        meta.put("format_v", FORMAT_VERSION)
                    }
                    if (!meta.has("kind")) {
                        meta.put("kind", if (info?.isEmbeddingModel == true) "Embedding" else "Chat")
                        meta.put("embed_style", (info?.embedStyle ?: EmbedStyle.Plain).name)
                    }
                    File(d, "model.json").writeText(meta.toString(2))
                }
            }
            InstalledModel(
                id = d.name,
                name = meta?.optString("name").takeUnless { it.isNullOrBlank() } ?: d.name,
                file = gguf,
                sizeBytes = gguf.length(),
                quantization = meta?.optString("quantization").takeUnless { it.isNullOrBlank() } ?: "unknown",
                contextLength = meta?.optInt("context_length", 0) ?: 0,
                chatFormat = runCatching { ChatFormat.valueOf(meta?.optString("chat_format").orEmpty()) }
                    .getOrDefault(ChatFormat.ChatMl),
                kvBytesPerToken = meta?.optLong("kv_bytes_per_token", 0L) ?: 0L,
                kind = runCatching { ModelKind.valueOf(meta?.optString("kind").orEmpty()) }.getOrDefault(ModelKind.Chat),
                embedStyle = runCatching { EmbedStyle.valueOf(meta?.optString("embed_style").orEmpty()) }.getOrDefault(EmbedStyle.Plain),
            )
        }.sortedBy { it.name.lowercase() }

    private fun displayName(uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }

    private fun slug(s: String) =
        s.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifBlank { "model" }

    private fun uniqueId(base: String): String {
        var id = base
        var n = 2
        while (File(dir, id).exists()) { id = "$base-$n"; n++ }
        return id
    }

    /** Copies a user-picked file into private storage and validates it. Runs off the main thread. */
    suspend fun import(uri: Uri): Result<InstalledModel> = withContext(Dispatchers.IO) {
        runCatching {
            val base = (displayName(uri) ?: "model.gguf").removeSuffix(".gguf")
            val id = uniqueId(slug(base))
            val target = File(dir, id).apply { mkdirs() }
            try {
                val tmp = File(target, "model.gguf.part")
                context.contentResolver.openInputStream(uri)!!.use { input ->
                    tmp.outputStream().use { out -> input.copyTo(out, 1 shl 20) }
                }
                val info = GgufReader.inspect(tmp).getOrElse { error(it.message ?: "Invalid GGUF file.") }
                check(tmp.renameTo(File(target, "model.gguf"))) { "Could not save the model file." }
                val quant = info.quantization
                    ?: Regex("(?i)(Q\\d+(?:_[A-Z0-9]+)*|BF16|F16|F32)").find(base)?.value?.uppercase() ?: "unknown"
                File(target, "model.json").writeText(
                    JSONObject()
                        .put("id", id).put("name", base).put("format", "GGUF")
                        .put("quantization", quant).put("runtime", "llama.cpp")
                        .put("architecture", info.architecture ?: "").put("context_length", info.contextLength ?: 0)
                        .put("chat_format", ChatTemplates.detect(info.chatTemplate).name).put("format_v", FORMAT_VERSION)
                        .put("kv_bytes_per_token", info.kvBytesPerToken ?: 0L)
                        .put("kind", if (info.isEmbeddingModel) "Embedding" else "Chat")
                        .put("embed_style", info.embedStyle.name)
                        .put("model_file", "model.gguf").toString(2),
                )
            } catch (t: Throwable) {
                target.deleteRecursively()
                throw t
            }
            _models.value = scan()
            _models.value.first { it.id == id }
        }
    }

    /**
     * Rough RAM needed to run [m] with [contextTokens] of context: weights + KV cache + a fixed allowance
     * for compute buffers. If the KV size is unknown, assumes ~128 KB per token (typical for ~1B models).
     */
    fun estimateMemoryBytes(m: InstalledModel, contextTokens: Int): Long {
        val kvPerToken = if (m.kvBytesPerToken > 0) m.kvBytesPerToken else 128L * 1024
        return m.sizeBytes + kvPerToken * contextTokens + COMPUTE_ALLOWANCE
    }

    fun availableMemoryBytes(): Long {
        val info = ActivityManager.MemoryInfo()
        (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(info)
        return info.availMem
    }

    suspend fun load(id: String): LoadResult = mutex.withLock {
        val model = _models.value.firstOrNull { it.id == id }
            ?: return@withLock LoadResult.Error(LoadError.InvalidFile, "Model not found.")
        if (model.kind == ModelKind.Embedding) {
            return@withLock LoadResult.Error(LoadError.Unsupported, "This is an embedding model. Use it for book search instead.")
        }
        val ctx = contextFor(model)
        val needed = estimateMemoryBytes(model, ctx)
        val available = availableMemoryBytes()
        if (needed > available) {
            val kv = (needed - model.sizeBytes - COMPUTE_ALLOWANCE) shr 20
            return@withLock LoadResult.Error(
                LoadError.InsufficientMemory,
                "Needs about ${needed shr 20} MB (model ${model.sizeBytes shr 20} MB + context ${kv} MB for $ctx tokens), " +
                    "but only ${available shr 20} MB is free. Choose a smaller context, close other apps, or pick a smaller model.",
            )
        }
        if (runtime.status.value != ModelStatus.Unloaded) runtime.unload()
        val result = runtime.load(ModelConfiguration(
                model.id, model.name, model.file.absolutePath,
                contextLength = ctx,
            ))
        _loadedId.value = if (result is LoadResult.Success) id else null
        if (result is LoadResult.Success) prefs.edit().putString("default_model", id).apply()
        result
    }

    /** User-initiated unload: also forgets the "load on start" model so it is not reloaded next launch. */
    suspend fun unload() = mutex.withLock {
        runtime.unload()
        _loadedId.value = null
        prefs.edit().remove("default_model").apply()
    }

    /** Whether the last-used model is loaded again when the app starts. */
    private val _autoLoad = MutableStateFlow(prefs.getBoolean("auto_load", true))
    val autoLoad: StateFlow<Boolean> = _autoLoad.asStateFlow()
    fun setAutoLoad(on: Boolean) {
        prefs.edit().putBoolean("auto_load", on).apply()
        _autoLoad.value = on
    }

    /** Called once at startup. Silent on failure; the model chip simply shows "No model". */
    suspend fun autoLoadLast() {
        if (!_autoLoad.value || _loadedId.value != null) return
        val id = prefs.getString("default_model", null) ?: return
        if (_models.value.none { it.id == id }) return
        load(id)
    }

    suspend fun autoLoadEmbedder() {
        if (!_autoLoad.value || _embedModelId.value != null) return
        val id = prefs.getString("embed_model", null) ?: return
        useForSearch(id)
    }

    /** Prompt format of the loaded model, read from its GGUF chat template (ChatML if unknown). */
    fun loadedChatFormat(): ChatFormat =
        _models.value.firstOrNull { it.id == _loadedId.value }?.chatFormat ?: ChatFormat.ChatMl

    // ---- Embedding model (book search) -------------------------------------------------------

    private val _embedModelId = MutableStateFlow<String?>(null)
    /** Id of the embedding model currently loaded for search, or null. */
    val embedModelId: StateFlow<String?> = _embedModelId.asStateFlow()
    private val embedMutex = Mutex()

    fun activeEmbedStyle(): EmbedStyle =
        _models.value.firstOrNull { it.id == _embedModelId.value }?.embedStyle ?: EmbedStyle.Plain

    suspend fun useForSearch(id: String): LoadResult = embedMutex.withLock {
        val model = _models.value.firstOrNull { it.id == id }
            ?: return@withLock LoadResult.Error(LoadError.InvalidFile, "Model not found.")
        if (model.kind != ModelKind.Embedding) {
            return@withLock LoadResult.Error(LoadError.Unsupported, "This is a chat model, not an embedding model.")
        }
        val needed = model.sizeBytes + 160L * 1024 * 1024
        if (needed > availableMemoryBytes()) {
            return@withLock LoadResult.Error(LoadError.InsufficientMemory, "Needs about ${needed shr 20} MB free for the search model.")
        }
        _embedModelId.value = null
        embedder.unload()
        embedder.load(model.file.absolutePath).fold(
            onSuccess = {
                _embedModelId.value = id
                prefs.edit().putString("embed_model", id).apply()
                LoadResult.Success
            },
            onFailure = { LoadResult.Error(LoadError.InitFailed, it.message ?: "The embedding model could not be loaded.") },
        )
    }

    suspend fun stopUsingForSearch() = embedMutex.withLock {
        embedder.unload()
        _embedModelId.value = null
        prefs.edit().remove("embed_model").apply()
    }

    /** Embeds [text] with the active search model; null if none is loaded or embedding failed. */
    suspend fun embed(text: String, isQuery: Boolean): FloatArray? {
        if (_embedModelId.value == null) return null
        val style = activeEmbedStyle()
        val prefix = if (isQuery) style.queryPrefix else style.docPrefix
        return runCatching { embedder.embed(prefix + text) }.getOrNull()
    }

    // ---- Shared access to the chat model ------------------------------------------------------

    private val gate = Mutex()
    private val _busy = MutableStateFlow<String?>(null)
    /** What the chat model is currently busy with ("Chat", "Summarizing X"...), or null when free. */
    val busy: StateFlow<String?> = _busy.asStateFlow()

    /** Runs [block] only if the model is free. Returns null (without running) when something else is using it. */
    suspend fun <T> exclusive(label: String, block: suspend () -> T): T? {
        if (!gate.tryLock()) return null
        _busy.value = label
        try {
            return block()
        } finally {
            _busy.value = null
            gate.unlock()
        }
    }

    /**
     * One completion. [onText] receives the whole text so far after every piece, so a screen can show it live.
     * Call inside [exclusive].
     */
    suspend fun complete(
        prompt: String,
        maxTokens: Int,
        temperature: Float = 0.3f,
        onText: ((String) -> Unit)? = null,
    ): Result<String> {
        val sb = StringBuilder()
        var failure: String? = null
        runtime.generate(GenerationRequest(prompt, maxTokens = maxTokens, temperature = temperature, topP = 0.9f)).collect { e ->
            when (e) {
                is GenerationEvent.Token -> { sb.append(e.text); onText?.invoke(sb.toString()) }
                is GenerationEvent.Failed -> failure = e.message
                GenerationEvent.Completed -> Unit
            }
        }
        return when {
            failure != null && sb.isBlank() -> Result.failure(IllegalStateException(failure))
            sb.isBlank() -> Result.failure(IllegalStateException("The model returned nothing."))
            else -> Result.success(sb.toString().trim())
        }
    }

    /** Context length (tokens) the loaded chat model was started with. */
    fun loadedContext(): Int =
        _models.value.firstOrNull { it.id == _loadedId.value }?.let { contextFor(it) } ?: 4096

    suspend fun stop() = runtime.stop()

    suspend fun delete(id: String) {
        if (_loadedId.value == id) unload()
        if (prefs.getString("default_model", null) == id) prefs.edit().remove("default_model").apply()
        if (_embedModelId.value == id) stopUsingForSearch()
        withContext(Dispatchers.IO) { File(dir, id).deleteRecursively() }
        _models.value = scan()
    }
}

package com.novanote.app.ai

import java.io.File

/** Turns a failed model load into a message that says what to do. Pure, so it can be unit-tested. */
object LoadDiagnosis {
    class Result(val kind: LoadError, val message: String)

    private val split = Regex("(?i)-\\d{5}-of-\\d{5}\\.gguf$")
    private val notChatArchs = setOf("clip", "mmproj", "whisper", "t5encoder")

    /** Problems that can be seen from the file alone, before any native code runs. */
    fun preCheck(file: File, info: GgufInfo): Result? {
        val name = file.name
        return when {
            split.containsMatchIn(name) ->
                Result(LoadError.InvalidFile, "This is one part of a split model (…-00001-of-0000N.gguf). Download the single-file version, or merge the parts first.")
            name.contains("mmproj", ignoreCase = true) || info.architecture in notChatArchs ->
                Result(LoadError.InvalidFile, "This looks like a vision or audio helper file, not a language model. Import the main .gguf model instead.")
            else -> null
        }
    }

    /** [detail] is llama.cpp's own error text (may be empty). */
    fun explain(detail: String, info: GgufInfo?): Result {
        val d = detail.lowercase()
        val about = info?.let { i ->
            val parts = listOfNotNull(i.architecture, i.quantization)
            if (parts.isEmpty()) "" else " (${parts.joinToString(", ")})"
        }.orEmpty()
        val lastLine = detail.lines().lastOrNull { it.isNotBlank() }?.trim()?.take(200).orEmpty()
        return when {
            "no backends are loaded" in d || "ggml_backend_load" in d ->
                Result(
                    LoadError.InitFailed,
                    "NOVA's built-in AI engine files were not installed with the app, so no model can run. " +
                        "This is not a problem with your model. Uninstall NOVA NOTE and install the latest build again.",
                )
            "unknown model architecture" in d -> {
                val arch = Regex("unknown model architecture: '([^']+)'").find(detail)?.groupValues?.get(1) ?: info?.architecture
                Result(
                    LoadError.Unsupported,
                    "This model family${arch?.let { " ($it)" }.orEmpty()} is newer than the llama.cpp built into NOVA. " +
                        "Use a different model, or replace the llama.cpp folder with a newer version and rebuild.",
                )
            }
            "not within the file bounds" in d || "corrupted or incomplete" in d || "end of file" in d || "unexpectedly reached" in d ->
                Result(LoadError.InvalidFile, "The file is incomplete or damaged$about. Download it again and re-import it.")
            "failed to read magic" in d || "invalid magic" in d || "not a gguf" in d ->
                Result(LoadError.InvalidFile, "This is not a valid GGUF file.")
            "out of memory" in d || "failed to allocate" in d || "unable to allocate" in d || "mmap" in d || "cannot allocate" in d ->
                Result(LoadError.InsufficientMemory, "Not enough memory$about. Close other apps, choose a smaller context length, or use a smaller or more compressed model.")
            "unknown type" in d || "invalid type" in d || "unsupported quant" in d || "unknown ggml type" in d || "unsupported tensor type" in d ->
                Result(LoadError.Unsupported, "This quantization$about is not supported by the bundled llama.cpp. Try a Q4_K_M or Q8_0 file of the same model.")
            "missing tensor" in d || "wrong number of tensors" in d || "done_getting_tensors" in d || "tensor" in d && "not found" in d ->
                Result(LoadError.InvalidFile, "The file does not match its model type$about. It may be an adapter (LoRA), a partial file, or an unusual conversion. Use the full model file.")
            else -> Result(
                LoadError.InitFailed,
                "The model could not be loaded$about." + if (lastLine.isNotEmpty()) " Reason: $lastLine" else " No further detail was reported.",
            )
        }
    }
}

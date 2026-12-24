package com.novanote.app.ai

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LoadDiagnosisTest {
    private fun info(arch: String?) = GgufInfo(
        version = 3, tensorCount = 1, architecture = arch, name = null, contextLength = null,
        fileType = 15, chatTemplate = null, blockCount = null, headCount = null, headCountKv = null,
        embeddingLength = null, keyLength = null, poolingType = null,
    )

    @Test fun unknownArchitectureIsExplainedWithTheFamilyName() {
        val r = LoadDiagnosis.explain("llama_model_load: error loading model architecture: unknown model architecture: 'foo2'", info("foo2"))
        assertEquals(LoadError.Unsupported, r.kind)
        assertTrue("foo2" in r.message)
    }

    @Test fun missingBackendFilesAreBlamedOnTheInstallNotTheModel() {
        val r = LoadDiagnosis.explain(
            "llama_model_load_from_file_impl: no backends are loaded. hint: use ggml_backend_load() or ggml_backend_load_all() to load a backend before calling this function",
            info("granitemoe"),
        )
        assertTrue(r.message, "not a problem with your model" in r.message)
        assertTrue("Reason:" !in r.message)
    }

    @Test fun truncatedFileIsRecognised() {
        val r = LoadDiagnosis.explain("tensor 'blk.3.attn_q.weight' data is not within the file bounds, model is corrupted or incomplete", info("qwen3"))
        assertEquals(LoadError.InvalidFile, r.kind)
        assertTrue("Q4_K_M" in r.message)
    }

    @Test fun memoryProblemsAreRecognised() {
        assertEquals(LoadError.InsufficientMemory, LoadDiagnosis.explain("failed to allocate buffer of size 123", null).kind)
    }

    @Test fun unknownProblemsStillShowTheRealReason() {
        val r = LoadDiagnosis.explain("something odd happened", null)
        assertEquals(LoadError.InitFailed, r.kind)
        assertTrue("something odd happened" in r.message)
    }

    @Test fun splitAndHelperFilesAreCaughtBeforeLoading() {
        assertTrue(LoadDiagnosis.preCheck(File("model-00001-of-00003.gguf"), info("llama"))!!.message.contains("split"))
        assertTrue(LoadDiagnosis.preCheck(File("mmproj-f16.gguf"), info("clip")) != null)
        assertNull(LoadDiagnosis.preCheck(File("Qwen3-1.7B-Q4_K_M.gguf"), info("qwen3")))
    }
}

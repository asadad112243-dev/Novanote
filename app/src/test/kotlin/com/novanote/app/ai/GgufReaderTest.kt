package com.novanote.app.ai

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GgufReaderTest {
    private class W {
        val out = ByteArrayOutputStream()
        private fun buf(n: Int) = ByteBuffer.allocate(n).order(ByteOrder.LITTLE_ENDIAN)
        fun u32(v: Int) = apply { out.write(buf(4).putInt(v).array()) }
        fun u64(v: Long) = apply { out.write(buf(8).putLong(v).array()) }
        fun str(s: String) = apply { val b = s.toByteArray(); u64(b.size.toLong()); out.write(b) }
        fun kvU32(key: String, v: Int) = apply { str(key); u32(4); u32(v) }
        fun kvStr(key: String, v: String) = apply { str(key); u32(8); str(v) }
    }

    private fun tempGguf(build: W.() -> Unit, kvCount: Long): File {
        val w = W()
        w.u32(0x46554747).u32(3).u64(0).u64(kvCount)
        w.build()
        return File.createTempFile("tst", ".gguf").apply { writeBytes(w.out.toByteArray()); deleteOnExit() }
    }

    @Test fun readsKeysAndComputesKvCache() {
        val f = tempGguf({
            kvStr("general.architecture", "llama")
            // a string array (like the tokenizer vocab) that must be skipped, not parsed
            str("tokenizer.ggml.tokens"); u32(9); u32(8); u64(2); str("hello"); str("world")
            kvU32("llama.context_length", 131072)
            kvU32("llama.block_count", 16)
            kvU32("llama.embedding_length", 2048)
            kvU32("llama.attention.head_count", 32)
            kvU32("llama.attention.head_count_kv", 8)
            kvU32("general.file_type", 15)
            kvStr("tokenizer.chat_template", "<|im_start|>{{x}}")
        }, 9)
        val info = GgufReader.read(f)
        assertEquals("llama", info.architecture)
        assertEquals(131072, info.contextLength)
        assertEquals("Q4_K_M", info.quantization)
        // 2 (K,V) * 16 layers * 8 kv heads * 64 head dim * 2 bytes (f16)
        assertEquals(32768L, info.kvBytesPerToken)
        assertEquals(ChatFormat.ChatMl, ChatTemplates.detect(info.chatTemplate))
    }

    @Test fun notGgufIsRejected() {
        val f = File.createTempFile("bad", ".gguf").apply { writeBytes(ByteArray(64)); deleteOnExit() }
        assertTrue(GgufReader.inspect(f).isFailure)
    }

    @Test fun truncatedFileIsRejectedNotCrashed() {
        val f = tempGguf({ kvStr("general.architecture", "llama") }, 5) // claims 5 keys, has 1
        assertTrue(GgufReader.inspect(f).isFailure)
    }

    @Test fun graniteAndPhiPromptsUseTheirOwnMarkers() {
        val g = ChatTemplates.build(ChatFormat.Granite, listOf("user" to "hi"), "Be brief.")
        assertEquals("<|start_of_role|>system<|end_of_role|>Be brief.<|end_of_text|>\n<|start_of_role|>user<|end_of_role|>hi<|end_of_text|>\n<|start_of_role|>assistant<|end_of_role|>", g)
        val p = ChatTemplates.build(ChatFormat.Phi3, listOf("user" to "hi"), "Be brief.")
        assertTrue(p.endsWith("<|user|>\nhi<|end|>\n<|assistant|>\n"))
    }

    @Test fun detectsTemplateFamilies() {
        assertEquals(ChatFormat.Llama3, ChatTemplates.detect("<|start_header_id|>"))
        assertEquals(ChatFormat.Gemma, ChatTemplates.detect("<start_of_turn>"))
        assertEquals(ChatFormat.Mistral, ChatTemplates.detect("[INST]"))
        assertEquals(ChatFormat.Granite, ChatTemplates.detect("<|start_of_role|>user<|end_of_role|>"))
        assertEquals(ChatFormat.Phi3, ChatTemplates.detect("<|user|>{{x}}<|end|><|assistant|>"))
        assertEquals(ChatFormat.ChatMl, ChatTemplates.detect(null))
    }
}

package com.novanote.app.ai

import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * What the app needs to know about a GGUF file, read from its header without loading the model.
 * Same idea as PocketPal's ggufHeader.ts / ModelStore.fetchAndPersistGGUFMetadata: parse the header,
 * seek past every value we do not need (the tokenizer vocab is ~10^5 strings), keep a handful of keys.
 */
data class GgufInfo(
    val version: Int,
    val tensorCount: Long,
    val architecture: String?,
    val name: String?,
    val contextLength: Int?,
    val fileType: Int?,
    val chatTemplate: String?,
    val blockCount: Int? = null,
    val headCount: Int? = null,
    val headCountKv: Int? = null,
    val embeddingLength: Int? = null,
    val keyLength: Int? = null,
    val poolingType: Int? = null,
) {
    /** True for embedding models (bge, Qwen3-Embedding, nomic...): they pool token vectors into one vector. */
    val isEmbeddingModel: Boolean
        get() = (poolingType ?: 0) != 0 || architecture in GgufReader.EMBEDDING_ARCHS

    val embedStyle: EmbedStyle get() = EmbedStyle.detect(architecture, name)

    val quantization: String? get() = GgufReader.FILE_TYPES[fileType]

    /** Bytes of KV cache per context token at f16 (K and V). Null if the header lacks the numbers. */
    val kvBytesPerToken: Long?
        get() {
            val layers = blockCount ?: return null
            val heads = headCount ?: return null
            val kvHeads = headCountKv ?: heads
            val headDim = keyLength ?: embeddingLength?.let { it / heads } ?: return null
            return 2L * layers * kvHeads * headDim * 2
        }
}

class GgufException(message: String) : Exception(message)

object GgufReader {
    private const val MAGIC = 0x46554747L // "GGUF" as little-endian u32
    private const val MAX_KV = 8192L
    private const val MAX_TENSORS = 1L shl 20
    private const val MAX_STRING_KEPT = 256 * 1024L
    private const val MAX_ARRAY_DEPTH = 4

    val EMBEDDING_ARCHS = setOf(
        "bert", "nomic-bert", "nomic-bert-moe", "jina-bert-v2", "jina-bert-v3", "modern-bert", "neo-bert",
        "gemma-embedding", "eurobert",
    )

    // llama_ftype ids (llama.h)
    val FILE_TYPES: Map<Int?, String> = mapOf(
        0 to "F32", 1 to "F16", 2 to "Q4_0", 3 to "Q4_1", 7 to "Q8_0", 8 to "Q5_0", 9 to "Q5_1",
        10 to "Q2_K", 11 to "Q3_K_S", 12 to "Q3_K_M", 13 to "Q3_K_L", 14 to "Q4_K_S", 15 to "Q4_K_M",
        16 to "Q5_K_S", 17 to "Q5_K_M", 18 to "Q6_K", 19 to "IQ2_XXS", 20 to "IQ2_XS", 21 to "Q2_K_S",
        22 to "IQ3_XS", 23 to "IQ3_XXS", 24 to "IQ1_S", 25 to "IQ4_NL", 26 to "IQ3_S", 27 to "IQ3_M",
        28 to "IQ2_S", 29 to "IQ2_M", 30 to "IQ4_XS", 31 to "IQ1_M", 32 to "BF16",
    )

    private const val T_UINT8 = 0; private const val T_INT8 = 1; private const val T_UINT16 = 2
    private const val T_INT16 = 3; private const val T_UINT32 = 4; private const val T_INT32 = 5
    private const val T_FLOAT32 = 6; private const val T_BOOL = 7; private const val T_STRING = 8
    private const val T_ARRAY = 9; private const val T_UINT64 = 10; private const val T_INT64 = 11
    private const val T_FLOAT64 = 12

    private fun fixedSize(type: Int): Int = when (type) {
        T_UINT8, T_INT8, T_BOOL -> 1
        T_UINT16, T_INT16 -> 2
        T_UINT32, T_INT32, T_FLOAT32 -> 4
        T_UINT64, T_INT64, T_FLOAT64 -> 8
        else -> 0
    }

    /** Never throws for bad input: returns a user-facing reason instead. */
    fun inspect(file: File): Result<GgufInfo> = try {
        Result.success(read(file))
    } catch (e: GgufException) {
        Result.failure(e)
    } catch (e: Exception) {
        Result.failure(GgufException(e.message ?: "Could not read the file."))
    }

    fun read(file: File): GgufInfo {
        if (!file.exists()) throw GgufException("File not found.")
        Source(file).use { s ->
            if (s.length < 24 || s.u32() != MAGIC) throw GgufException("This is not a GGUF model file.")
            val version = s.u32().toInt()
            if (version < 2 || version > 3) throw GgufException("Unsupported GGUF version $version.")
            val tensorCount = s.u64()
            val kvCount = s.u64()
            if (kvCount > MAX_KV || tensorCount > MAX_TENSORS) throw GgufException("The GGUF header looks corrupt.")

            var arch: String? = null
            var name: String? = null
            var fileType: Int? = null
            var template: String? = null
            val contextByKey = HashMap<String, Long>()
            val dims = HashMap<String, Long>() // full key -> value, for the KV-cache estimate

            repeat(kvCount.toInt()) {
                val key = String(s.bytes(s.length(s.u64(), 4096)), Charsets.UTF_8)
                val type = s.u32().toInt()
                when {
                    key == "general.architecture" && type == T_STRING -> arch = s.string(MAX_STRING_KEPT)
                    key == "general.name" && type == T_STRING -> name = s.string(MAX_STRING_KEPT)
                    key == "tokenizer.chat_template" && type == T_STRING -> template = s.string(MAX_STRING_KEPT)
                    key == "general.file_type" && type != T_ARRAY && type != T_STRING -> fileType = s.number(type).toInt()
                    key.endsWith(".context_length") && type != T_ARRAY && type != T_STRING ->
                        contextByKey[key] = s.number(type)
                    (key.endsWith(".block_count") || key.endsWith(".embedding_length") ||
                        key.endsWith(".attention.head_count") || key.endsWith(".attention.head_count_kv") ||
                        key.endsWith(".attention.key_length") || key.endsWith(".pooling_type")) && type != T_ARRAY && type != T_STRING &&
                        type != T_FLOAT32 && type != T_FLOAT64 -> dims[key] = s.number(type)
                    else -> s.skipValue(type, 0)
                }
            }
            val ctx = arch?.let { contextByKey["$it.context_length"] } ?: contextByKey.values.firstOrNull()
            fun dim(suffix: String): Int? =
                (arch?.let { dims["$it.$suffix"] } ?: dims.entries.firstOrNull { it.key.endsWith(".$suffix") }?.value)
                    ?.takeIf { it in 1..1_000_000 }?.toInt()
            return GgufInfo(
                version = version, tensorCount = tensorCount, architecture = arch, name = name,
                contextLength = ctx?.coerceIn(0, Int.MAX_VALUE.toLong())?.toInt(),
                fileType = fileType, chatTemplate = template,
                blockCount = dim("block_count"), headCount = dim("attention.head_count"),
                headCountKv = dim("attention.head_count_kv"), embeddingLength = dim("embedding_length"),
                keyLength = dim("attention.key_length"), poolingType = dims.entries.firstOrNull { it.key.endsWith(".pooling_type") }?.value?.toInt(),
            )
        }
    }

    private class Source(file: File) : Closeable {
        private val raf = RandomAccessFile(file, "r")
        val length: Long = raf.length()
        private var pos = 0L
        private val buf = ByteArray(1 shl 16)
        private var bufStart = 0L
        private var bufEnd = 0L

        /** Validates a length read from the file against the file size and a cap. */
        fun length(n: Long, cap: Long): Int {
            if (n < 0 || n > cap || pos + n > length) throw GgufException("The GGUF header looks corrupt.")
            return n.toInt()
        }

        fun skip(n: Long) {
            if (n < 0 || pos + n > length) throw GgufException("The GGUF file is truncated.")
            pos += n
        }

        fun bytes(n: Int): ByteArray {
            if (n < 0 || pos + n > length) throw GgufException("The GGUF file is truncated.")
            val out = ByteArray(n)
            var done = 0
            while (done < n) {
                if (pos < bufStart || pos >= bufEnd) {
                    raf.seek(pos)
                    val r = raf.read(buf, 0, buf.size)
                    if (r <= 0) throw GgufException("The GGUF file is truncated.")
                    bufStart = pos; bufEnd = pos + r
                }
                val c = minOf(n - done, (bufEnd - pos).toInt())
                System.arraycopy(buf, (pos - bufStart).toInt(), out, done, c)
                done += c; pos += c
            }
            return out
        }

        private fun le(n: Int) = ByteBuffer.wrap(bytes(n)).order(ByteOrder.LITTLE_ENDIAN)
        fun u32(): Long = le(4).int.toLong() and 0xffffffffL
        fun u64(): Long = le(8).long

        /** String value; if longer than [cap] it is skipped and null is returned. */
        fun string(cap: Long): String? {
            val n = u64()
            if (n < 0 || pos + n > length) throw GgufException("The GGUF header looks corrupt.")
            if (n > cap) { skip(n); return null }
            return String(bytes(n.toInt()), Charsets.UTF_8)
        }

        fun number(type: Int): Long {
            val b = le(fixedSize(type).also { if (it == 0 || type == T_FLOAT32 || type == T_FLOAT64) throw GgufException("Unexpected value type.") })
            return when (type) {
                T_UINT8, T_BOOL -> (b.get().toLong() and 0xff)
                T_INT8 -> b.get().toLong()
                T_UINT16 -> (b.short.toLong() and 0xffff)
                T_INT16 -> b.short.toLong()
                T_UINT32 -> (b.int.toLong() and 0xffffffffL)
                T_INT32 -> b.int.toLong()
                else -> b.long
            }
        }

        fun skipValue(type: Int, depth: Int) {
            val fixed = fixedSize(type)
            when {
                fixed > 0 -> skip(fixed.toLong())
                type == T_STRING -> skip(u64())
                type == T_ARRAY -> {
                    if (depth >= MAX_ARRAY_DEPTH) throw GgufException("The GGUF header looks corrupt.")
                    val elem = u32().toInt()
                    val count = u64()
                    if (count < 0) throw GgufException("The GGUF header looks corrupt.")
                    val ef = fixedSize(elem)
                    if (ef > 0) {
                        if (count > Long.MAX_VALUE / 8) throw GgufException("The GGUF header looks corrupt.")
                        skip(count * ef)
                    } else {
                        var i = 0L
                        while (i < count) { skipValue(elem, depth + 1); i++ }
                    }
                }
                else -> throw GgufException("Unknown GGUF value type $type.")
            }
        }

        override fun close() = raf.close()
    }
}

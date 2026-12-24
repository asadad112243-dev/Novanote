package com.novanote.app.ai

/**
 * Safety net for generation. If a model does not recognise the prompt format (or ignores its own
 * end-of-turn token) it starts writing the next turn itself: "<|im_end|> <|im_start|>user ...".
 * This filter cuts the stream at the first turn marker, whatever the model family, and holds back
 * a partial marker split across pieces so it is never shown half-written.
 */
class StopMarkerFilter(private val markers: List<String> = DEFAULT_MARKERS) {
    class Step(val emit: String, val stop: Boolean)

    private var held = ""
    private val longest = markers.maxOf { it.length }

    fun feed(piece: String): Step {
        val buf = held + piece
        val hit = markers.map { buf.indexOf(it) }.filter { it >= 0 }.minOrNull()
        if (hit != null) {
            held = ""
            return Step(buf.substring(0, hit).trimEnd(), stop = true)
        }
        // keep the longest tail that could still become a marker
        var keep = 0
        for (n in minOf(buf.length, longest - 1) downTo 1) {
            val tail = buf.takeLast(n)
            if (markers.any { it.startsWith(tail) }) { keep = n; break }
        }
        held = buf.takeLast(keep)
        return Step(buf.dropLast(keep), stop = false)
    }

    /** Text still held back when generation ends normally. */
    fun flush(): String = held.also { held = "" }

    companion object {
        val DEFAULT_MARKERS = listOf(
            "<|im_end|>", "<|im_start|>", "<|end_of_text|>", "<|eot_id|>", "<|start_header_id|>",
            "<end_of_turn>", "<start_of_turn>", "<|end|>", "<|end_of_role|>", "<|start_of_role|>",
        )
    }
}

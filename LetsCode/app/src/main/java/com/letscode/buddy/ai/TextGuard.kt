package com.letscode.buddy.ai

/**
 * Guards against the degenerate repetition ("printing the same text again and again") that
 * small language models fall into. Pure Kotlin so it is covered by JVM unit tests.
 *
 * [hasLoop] is called on every streamed delta so generation can be cancelled the moment a
 * loop starts; [trim] cleans any repetition out of final text (also for cloud answers).
 */
object TextGuard {
    private val WS = Regex("\\s+")

    private fun norm(s: String): String = s.lowercase().replace(WS, " ").trim()

    /** True once the text contains an obvious back-to-back repeated line, sentence or word block. */
    fun hasLoop(text: String): Boolean {
        if (text.length < 70) return false

        // 1) Consecutive identical non-empty lines.
        val lines = text.lines().map { norm(it) }.filter { it.isNotEmpty() }
        if (lines.size >= 2) {
            val last = lines[lines.size - 1]
            if (last.length >= 8 && last == lines[lines.size - 2]) return true
        }

        // 2) Consecutive identical sentences (covers single-line repetition).
        val sentences = text.split(Regex("(?<=[.!?])\\s+")).map { norm(it) }.filter { it.length >= 12 }
        if (sentences.size >= 2) {
            val n = sentences.size
            if (sentences[n - 1] == sentences[n - 2]) return true
        }

        // 3) A word block repeating three times in a row at the tail.
        val words = text.lowercase().split(WS).filter { it.isNotEmpty() }
        val tail = if (words.size > 96) words.subList(words.size - 96, words.size) else words
        for (p in 3..24) {
            if (tail.size >= 3 * p) {
                val a = tail.subList(tail.size - p, tail.size)
                val b = tail.subList(tail.size - 2 * p, tail.size - p)
                val c = tail.subList(tail.size - 3 * p, tail.size - 2 * p)
                if (a == b && b == c && a.joinToString(" ").length >= 12) return true
            }
            if (p in 12..30 && tail.size >= 2 * p) {
                val a = tail.subList(tail.size - p, tail.size)
                val b = tail.subList(tail.size - 2 * p, tail.size - p)
                if (a == b && a.joinToString(" ").length >= 40) return true
            }
        }

        // 4) One long word repeated many times in a row ("the the the the ...").
        val re = Regex("\\b(\\w{2,})\\b(?:\\s+\\1\\b){4,}", RegexOption.IGNORE_CASE)
        if (re.containsMatchIn(text)) return true
        return false
    }

    /** Remove repeated lines/sentences/word blocks, returning only the clean prefix. */
    fun trim(text: String): String {
        if (text.isEmpty()) return text

        // Repeated consecutive lines: stop at the first duplicate.
        val outLines = mutableListOf<String>()
        for (line in text.lines()) {
            val n = norm(line)
            val prev = outLines.lastOrNull()?.let { norm(it) }
            if (n.length >= 8 && n == prev) break
            outLines += line
        }
        var result = outLines.joinToString("\n").trimEnd()

        // Repeated consecutive sentences: stop at the first duplicate.
        val parts = Regex("(?<=[.!?])\\s+|\\n+").split(result)
        val separators = Regex("(?<=[.!?])\\s+|\\n+").findAll(result).map { it.value }.toList()
        val kept = mutableListOf<String>()
        var prevNorm = ""
        var cut = false
        for ((i, part) in parts.withIndex()) {
            val n = norm(part)
            if (n.isNotEmpty()) {
                if (n.length >= 12 && n == prevNorm) {
                    cut = true
                    break
                }
                prevNorm = n
            }
            if (i > 0) kept += separators.getOrElse(i - 1) { " " }
            kept += part
        }
        if (cut) result = kept.joinToString("").trimEnd()

        // Trailing word-block loops inside a single long sentence.
        result = cutWordLoops(result)
        return result.trim()
    }

    private fun cutWordLoops(input: String): String {
        var text = input
        repeat(4) {
            val tokens = text.split(WS).filter { it.isNotEmpty() }
            var cutFrom = -1
            for (p in 3..24) {
                if (tokens.size >= 3 * p) {
                    val a = tokens.subList(tokens.size - p, tokens.size).map { it.lowercase() }
                    val b = tokens.subList(tokens.size - 2 * p, tokens.size - p).map { it.lowercase() }
                    if (a == b) {
                        cutFrom = tokens.size - 2 * p
                        break
                    }
                }
            }
            if (cutFrom < 0) return text
            text = tokens.subList(0, cutFrom.coerceAtLeast(0)).joinToString(" ").trimEnd(' ', ',', ';', ':')
        }
        return text
    }
}

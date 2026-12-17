package com.letscode.buddy.ai

import kotlin.math.ln

data class TextChunk(val page: Int, val ord: Int, val text: String)

data class RankedChunk(val chunk: TextChunk, val score: Double)

/**
 * Splits a document into page-sized units and then into small retrieval chunks.
 * Pure Kotlin: no Android dependencies, covered by JVM unit tests.
 */
object Chunker {
    private val BLANK_LINE = Regex("\\n\\s*\\n")
    private val SENTENCE_BREAK = Regex("(?<=[.!?])\\s+")
    private val PARAGRAPH_BREAK = Regex("\\n\\s*\\n")

    /**
     * For plain-text documents there are no real pages, so we group paragraphs into
     * "pages" of roughly [targetChars] characters. Page numbers stay honest and give
     * citations something meaningful to point at.
     */
    fun paginatePlainText(text: String, targetChars: Int = 2200): List<String> {
        val normalized = normalize(text)
        if (normalized.isEmpty()) return emptyList()
        val paragraphs = normalized.split(BLANK_LINE).map { it.trim() }.filter { it.isNotEmpty() }
        val blocks = mutableListOf<String>()
        for (p in paragraphs) {
            if (p.length <= targetChars) {
                blocks += p
            } else {
                var sb = StringBuilder()
                for (sentence in p.split(SENTENCE_BREAK)) {
                    if (sentence.length > targetChars) {
                        if (sb.isNotEmpty()) {
                            blocks += sb.toString()
                            sb = StringBuilder()
                        }
                        var i = 0
                        while (i < sentence.length) {
                            val end = minOf(i + targetChars, sentence.length)
                            blocks += sentence.substring(i, end).trim()
                            i = end
                        }
                    } else {
                        if (sb.isNotEmpty() && sb.length + 1 + sentence.length > targetChars) {
                            blocks += sb.toString()
                            sb = StringBuilder()
                        }
                        if (sb.isNotEmpty()) sb.append(' ')
                        sb.append(sentence)
                    }
                }
                if (sb.isNotEmpty()) blocks += sb.toString()
            }
        }
        if (blocks.size <= 1) return blocks
        val pages = mutableListOf<String>()
        val sb = StringBuilder()
        for (b in blocks) {
            if (sb.isNotEmpty() && sb.length + 2 + b.length > targetChars) {
                pages += sb.toString()
                sb.clear()
            }
            if (sb.isNotEmpty()) sb.append("\n\n")
            sb.append(b)
        }
        if (sb.isNotEmpty()) pages += sb.toString()
        return pages
    }

    /**
     * Turn pages into focused, coherent chunks for retrieval.
     *
     * Each paragraph becomes its own chunk, and a short heading paragraph is glued to the
     * paragraph right after it (e.g. "5. WHAT YOU MUST SUBMIT" + "The Team Lead must
     * submit..."). Only paragraphs longer than [targetChars] are split, and then only at
     * sentence boundaries, so a chunk never mixes unrelated topics. No chunk exceeds
     * [targetChars].
     */
    fun chunkPages(pages: List<String>, targetChars: Int = 420): List<TextChunk> {
        val out = mutableListOf<TextChunk>()
        var ord = 0
        pages.forEachIndexed { index, raw ->
            val clean = cleanFragment(raw)
            if (clean.isEmpty()) return@forEachIndexed
            for (unit in pageUnits(clean, targetChars)) {
                val text = unit.trim()
                if (text.isNotEmpty()) out += TextChunk(page = index + 1, ord = ord++, text = text)
            }
        }
        return out
    }

    private fun pageUnits(text: String, maxChars: Int): List<String> {
        val paragraphs = text.split(PARAGRAPH_BREAK).map { it.trim() }.filter { it.isNotEmpty() }
        val units = mutableListOf<String>()
        var i = 0
        while (i < paragraphs.size) {
            val p = paragraphs[i]
            val next = paragraphs.getOrNull(i + 1)
            if (next != null && looksLikeHeading(p) && p.length + 1 + next.length <= maxChars) {
                units += p + "\n" + next
                i += 2
                continue
            }
            if (p.length <= maxChars) {
                units += p
            } else {
                units += splitLongParagraph(p, maxChars)
            }
            i++
        }
        return units
    }

    /** Short single-line heading paragraphs: numbered section titles or ALL CAPS lines. */
    private fun looksLikeHeading(p: String): Boolean {
        if (p.length > 80 || p.contains('\n')) return false
        val first = p.firstOrNull() ?: return false
        if (first.isDigit()) return true
        val letters = p.filter { it.isLetter() }
        return letters.length >= 4 && letters.all { it.isUpperCase() }
    }

    /** Break an oversized paragraph into sentence groups no longer than [maxChars]. */
    private fun splitLongParagraph(p: String, maxChars: Int): List<String> {
        val pieces = mutableListOf<String>()
        for (line in p.split('\n')) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            pieces += trimmed.split(SENTENCE_BREAK).map { it.trim() }.filter { it.isNotEmpty() }
        }
        val units = mutableListOf<String>()
        val sb = StringBuilder()
        fun push() {
            if (sb.isNotEmpty()) {
                units += sb.toString().trim()
                sb.clear()
            }
        }
        for (piece in pieces) {
            if (piece.length > maxChars) {
                push()
                var start = 0
                while (start < piece.length) {
                    var end = minOf(start + maxChars, piece.length)
                    if (end < piece.length) {
                        val sp = piece.lastIndexOf(' ', end)
                        if (sp > start + maxChars / 2) end = sp
                    }
                    val slice = piece.substring(start, end).trim()
                    if (slice.isNotEmpty()) units += slice
                    start = end
                    while (start < piece.length && piece[start] == ' ') start++
                }
                continue
            }
            if (sb.isNotEmpty() && sb.length + 1 + piece.length > maxChars) push()
            if (sb.isNotEmpty()) sb.append(' ')
            sb.append(piece)
        }
        push()
        return units
    }

    fun normalize(text: String): String =
        text.replace("\r\n", "\n").replace('\r', '\n').replace('\u00A0', ' ').replace("\u0000", "").trim()

    fun cleanFragment(text: String): String =
        text.replace(Regex("[ \\t]+"), " ").replace(Regex("\\n{3,}"), "\n\n").trim()
}

/**
 * Tiny, dependency-free BM25-flavoured retriever tuned for hackathon handbooks.
 *
 * With a 0.5B model the context budget is tight, so retrieval quality matters more than
 * context size. Beyond tf-idf we use: a consistent light stemmer, domain synonym
 * expansions for question words (deadline, submit, judged, prizes, rules, team), a lead
 * bonus for terms in a chunk's topic sentence/heading, and query bigrams. Chunks are
 * taken best-first until [maxChars] is reached.
 */
object Retriever {
    private val WORD = Regex("[a-z0-9]+")

    private val STOP = setOf(
        "the", "a", "an", "and", "or", "but", "of", "to", "in", "on", "for", "with", "is", "are", "was",
        "were", "be", "been", "being", "it", "its", "this", "that", "these", "those", "at", "by", "from",
        "as", "what", "which", "who", "whom", "how", "when", "where", "why", "do", "does", "did", "can",
        "could", "should", "would", "will", "shall", "may", "might", "i", "you", "he", "she", "we", "they",
        "me", "my", "your", "our", "their", "about", "into", "if", "then", "than", "so", "not", "no", "yes",
        "there", "here", "have", "has", "had", "am", "per", "also", "any", "all", "some", "tell", "give",
        "explain", "please", "need", "must", "dont", "im", "ive", "much", "many", "long", "often", "still",
        "just", "only", "very", "one", "get", "got", "make", "made", "done", "doing",
    )

    /**
     * Query-word -> (document-word, weight). Both sides are in stemmed space (see [stem]).
     * Keeps a question's everyday wording connected to how handbooks phrase rules.
     */
    private val EXPANSIONS: Map<String, List<Pair<String, Double>>> = mapOf(
        "deadline" to listOf(
            "closes" to 0.9, "locks" to 0.7, "due" to 0.7, "latest" to 0.6,
            "before" to 0.4, "until" to 0.4, "ends" to 0.6,
        ),
        "submission" to listOf("submit" to 0.6, "upload" to 0.6, "portal" to 0.45),
        "submit" to listOf("submission" to 0.6, "upload" to 0.5, "portal" to 0.35, "entry" to 0.45),
        "judg" to listOf("rubric" to 0.9, "scores" to 0.8, "points" to 0.6, "criteria" to 0.8),
        "judge" to listOf("rubric" to 0.8, "scores" to 0.6, "criteria" to 0.7),
        "prize" to listOf("awards" to 0.9, "winners" to 0.7, "win" to 0.5, "cash" to 0.5, "inr" to 0.7),
        "award" to listOf("prizes" to 0.9, "winners" to 0.6, "inr" to 0.6),
        "rule" to listOf("allowed" to 0.7, "disqualification" to 0.9, "disqualified" to 0.9, "cannot" to 0.5, "eligible" to 0.8),
        "team" to listOf("members" to 0.7, "roster" to 0.8, "solo" to 0.6),
        "schedule" to listOf("timeline" to 0.8, "hours" to 0.6, "kickoff" to 0.6),
    )

    /** Consistent light stemmer: plurals, -ing, -ed and a trailing silent e. */
    fun stem(raw: String): String {
        var s = raw.lowercase()
        if (s.length > 4 && s.endsWith("ies")) return s.dropLast(3) + "y"
        if (s.length > 5 && s.endsWith("ing")) {
            s = s.dropLast(3)
        } else if (s.length > 4 && s.endsWith("ed")) {
            s = s.dropLast(2)
        } else if (s.length > 4 && s.endsWith("es") && !s.endsWith("ses") && !s.endsWith("xes") && !s.endsWith("zes") && !s.endsWith("ches") && !s.endsWith("shes")) {
            s = s.dropLast(1)
        } else if (s.length > 3 && s.endsWith("s") && !s.endsWith("ss") && !s.endsWith("us") && !s.endsWith("is")) {
            s = s.dropLast(1)
        }
        // Collapse a doubled final consonant left by -ing/-ed (submitt -> submit, runn -> run).
        if (s.length > 3 && s[s.length - 1] == s[s.length - 2] && s.last() !in "lsz") {
            val c = s.last()
            if (c !in "aeiou") s = s.dropLast(1)
        }
        // Drop a trailing silent e so close/closes/closed all meet at "clos".
        if (s.length > 3 && s.endsWith("e")) s = s.dropLast(1)
        return s
    }

    fun tokenize(text: String): List<String> =
        WORD.findAll(text.lowercase())
            .map { it.value }
            .filter { it.length > 1 && it !in STOP }
            .map { stem(it) }
            .filter { it.length > 1 }
            .toList()

    private fun expansionTerm(raw: String): String = stem(WORD.findAll(raw.lowercase()).first().value)

    /** Returns the best chunks (highest score first) that fit into [maxChars]. */
    fun rank(query: String, chunks: List<TextChunk>, topK: Int = 3, maxChars: Int = 1650): List<RankedChunk> {
        if (chunks.isEmpty()) return emptyList()
        val queryTokens = tokenize(query)
        if (queryTokens.isEmpty()) return chunks.take(minOf(topK, chunks.size)).map { RankedChunk(it, 0.0) }

        // Weighted query terms: originals at 1.0 plus lower-weighted domain expansions.
        val weights = LinkedHashMap<String, Double>()
        val baseSet = LinkedHashSet<String>()
        for (t in queryTokens) {
            baseSet += t
            if ((weights[t] ?: 0.0) < 1.0) weights[t] = 1.0
            for ((raw, w) in EXPANSIONS[t].orEmpty()) {
                val term = expansionTerm(raw)
                if (term.isNotEmpty() && term != t) weights[term] = maxOf(weights[term] ?: 0.0, w)
            }
        }

        val docs = chunks.map { tokenize(it.text) }
        val n = chunks.size
        val df = HashMap<String, Int>()
        for (tokens in docs) for (t in tokens.toSet()) df[t] = (df[t] ?: 0) + 1

        val queryBigrams = queryTokens.zipWithNext()
            .filter { it.first != it.second }
            .map { it.first + " " + it.second }
            .toSet()
        val queryLongWords = WORD.findAll(query.lowercase()).map { it.value }
            .filter { it.length >= 6 && it !in STOP }.distinct().toList()

        val scored = chunks.mapIndexed { i, chunk ->
            val tokens = docs[i]
            val tf = HashMap<String, Int>()
            for (t in tokens) tf[t] = (tf[t] ?: 0) + 1
            val leadTokens = tokenize(chunk.text.take(130)).toSet()

            var raw = 0.0
            var covered = 0
            for ((term, w) in weights) {
                val f = tf[term] ?: 0
                if (f > 0) {
                    val isBase = term in baseSet
                    if (isBase) covered++
                    val idf = ln(1.0 + n.toDouble() / (1.0 + (df[term] ?: 0).toDouble()))
                    raw += w * (1.0 + ln(f.toDouble())) * idf
                    // Topic-sentence / heading bonus: direct answers usually open with the topic.
                    if (term in leadTokens) raw += (if (isBase) 0.55 else 0.2) * idf
                }
            }
            // Words from the query that don't need stemming (dates, numbers, names) can only match raw.
            val lowerText = chunk.text.lowercase()
            for (w in queryLongWords) if (lowerText.contains(w)) raw += 0.35

            if (covered == 0) {
                raw *= 0.2
            } else {
                raw *= 0.88 + 0.12 * (covered.toDouble() / baseSet.size)
            }

            if (queryBigrams.isNotEmpty() && tokens.size > 1) {
                val textBigrams = tokens.zipWithNext().map { it.first + " " + it.second }.toSet()
                val hits = queryBigrams.count { it in textBigrams }
                raw += hits * 1.25
            }
            RankedChunk(chunk, raw)
        }

        val sorted = scored.sortedWith(compareByDescending<RankedChunk> { it.score }.thenBy { it.chunk.ord })
        val picked = mutableListOf<RankedChunk>()
        var used = 0
        for (r in sorted) {
            if (picked.size >= topK) break
            if (r.score <= 0.0 && picked.isNotEmpty()) break
            val len = r.chunk.text.length
            if (picked.isNotEmpty() && used + len > maxChars) continue
            picked += r
            used += len
        }
        if (picked.isEmpty()) picked += sorted.first()
        return picked
    }
}

package com.letscode.buddy.ai

data class ExtractedTask(
    val title: String,
    val whenText: String,
    val detail: String,
)

/**
 * Prompt assembly + output cleanup for Qwen2.5 running in MediaPipe's LiteRT-LM engine.
 *
 * The `Qwen2.5-0.5B-Instruct_..._ekv1280.task` bundle embeds Qwen's ChatML prompt affixes
 * (the system + user role prefix and the assistant suffix) in its metadata, and the engine
 * wraps every prompt we pass with them before generation. Prompts here are therefore plain
 * user-role text — never raw ChatML — and any stop markers the model echoes are cleaned
 * from the output afterwards.
 */
object Prompting {
    /**
     * Builds one plain user-role prompt: instructions, optional excerpts, a tiny bit of
     * history (rendered inline since each call is a fresh implicit session) and the question.
     */
    fun userPrompt(
        instructions: String,
        context: String = "",
        history: List<Pair<String, String>> = emptyList(),
        question: String,
    ): String = buildString {
        append(instructions.trim())
        if (context.isNotBlank()) {
            append("\n\n").append(context.trim())
        }
        val turns = history.takeLast(2)
        if (turns.isNotEmpty()) {
            append("\n\nRecent conversation:")
            for ((role, content) in turns) {
                val label = if (role == "user") "User" else "Buddy"
                append('\n').append(label).append(": ").append(content.trim())
            }
        }
        append("\n\n")
        if (context.isBlank()) append(question.trim())
        else append("Question: ").append(question.trim())
    }

    /** Cut off anything the model emits after it should have stopped. */
    fun cleanOutput(raw: String): String {
        var s = raw
        var cut = s.length
        for (marker in listOf("<|im_end|>", "<|endoftext|>", "<|im_start|>", "</s>", "<end_of_turn>", "<eos>")) {
            val i = s.indexOf(marker)
            if (i in 0 until cut) cut = i
        }
        s = s.substring(0, cut)
        // Also drop trailing partial marker fragments such as "<|im_en".
        s = s.replace(Regex("<\\|[^>]{0,24}$"), "")
        // Small models sometimes emit escaped newlines literally.
        s = s.replace("\\n", "\n").replace("\\t", "\t")
        s = s.trim()
        if (s.startsWith("assistant\n")) s = s.removePrefix("assistant\n").trim()
        if (s.startsWith("assistant:")) s = s.removePrefix("assistant:").trim()
        return s
    }

    private val CITATION = Regex("\\[(?:p\\.?|page|pg\\.?)\\s*(\\d+)\\]|\\(p\\.?\\s*(\\d+)\\)|\\bpage\\s+(\\d+)\\b", RegexOption.IGNORE_CASE)

    /** Page numbers cited like [p.3] (also tolerates (p.3) and "page 3"). */
    fun citationsIn(text: String): List<Int> =
        CITATION.findAll(text)
            .mapNotNull { m -> m.groupValues.drop(1).firstOrNull { it.isNotEmpty() }?.toIntOrNull() }
            .filter { it > 0 }
            .distinct()
            .sorted()
            .toList()

    /** Remove markdown, citations and list markers so text reads naturally through TTS. */
    fun stripForSpeech(text: String): String {
        var s = text
        s = s.replace(Regex("\\[(?:p\\.?|page|pg\\.?)\\s*\\d+\\]", RegexOption.IGNORE_CASE), "")
        s = s.replace(Regex("\\(p\\.?\\s*\\d+\\)", RegexOption.IGNORE_CASE), "")
        s = s.replace(Regex("\\[([^\\]]+)\\]\\([^)]+\\)"), "$1")
        // Spoken answers shouldn't read angle-bracket markup like <p> or </p> out loud.
        s = s.replace(Regex("</?[a-zA-Z][^>]{0,60}>"), " ")
        s = s.replace(Regex("[`*_#>]+"), "")
        s = s.replace(Regex("(?m)^\\s*[-•]\\s+"), "")
        s = s.replace(Regex("(?m)^\\s*\\d+[.)]\\s+"), "")
        s = s.replace(Regex("\\s+"), " ").trim()
        return s
    }

    /**
     * Extract tasks from checklist output that ignored the `a | b | c` instruction: numbered
     * or bulleted lines still become tasks (with a detected day/time when present).
     */
    fun extractTasksLoose(raw: String): List<ExtractedTask> {
        val out = mutableListOf<ExtractedTask>()
        val bullet = Regex("^\\s*(?:\\d{1,2}\\s*[.)\\-:]|[-*•])\\s+(.*)$")
        val whenRe = Regex("(?i)\\b((?:mon|tues|wednes|thurs|fri|satur|sun)day\\b[^.\\n]{0,30}|\\b\\d{1,2}[:.]\\d{2}\\s*(?:am|pm)?\\b)")
        for (rawLine in raw.lines()) {
            val m = bullet.matchEntire(rawLine.trimEnd()) ?: continue
            var title = m.groupValues[1].replace(Regex("[*_`]+"), "").trim().trimEnd('.', ':')
            if (title.length < 4 || title.length > 100) continue
            if (title.count { it.isLetter() } < 3) continue
            // Drop a leading "TASK:" label the model sometimes adds.
            title = title.replace(Regex("(?i)^(task|todo|action)\\s*[:\\-]\\s*"), "").trim()
            if (title.isBlank() || out.any { it.title.equals(title, ignoreCase = true) }) continue
            val whenText = whenRe.find(title)?.value?.trim().orEmpty().take(40)
            // "Heading: details" -> use the heading as the task title and the rest as detail.
            val colon = title.indexOf(": ")
            var taskTitle = title
            var detail = ""
            if (colon > 0) {
                val head = title.substring(0, colon).trim()
                val tail = title.substring(colon + 2).trim()
                if (head.length >= 6 && (head.length < title.length - 4)) {
                    taskTitle = head
                    detail = if (tail.isNotEmpty() && tail != whenText && !whenText.contains(tail)) tail.take(140) else ""
                }
            }
            if (out.any { it.title.equals(taskTitle, ignoreCase = true) }) continue
            out += ExtractedTask(taskTitle.replaceFirstChar { it.uppercase() }.take(80), whenText, detail)
            if (out.size >= 8) break
        }
        return out
    }

    /**
     * Parse checklist lines in the form "what to do | when | detail". Tolerant to bullets,
     * numbering, a leading literal "TASK |" column and other junk so weak-model output still
     * yields useful items.
     */
    fun extractTasks(raw: String): List<ExtractedTask> {
        val out = mutableListOf<ExtractedTask>()
        for (rawLine in raw.lines()) {
            var line = rawLine.trim().trim('-', '*', '•', ' ').trim()
            if (line.isEmpty()) continue
            if (!line.contains('|')) continue
            var parts = line.split('|').map { it.trim() }
            // Tolerate a leading literal "TASK |" column: "TASK | Do thing | Friday | detail".
            if (parts.size >= 4 && Regex("(?i)^(task|todo|item)$").matches(parts[0].replace(Regex("^\\d+\\s*[.)\\-:]\\s*"), "").trim())) {
                parts = parts.drop(1)
            }
            var title = parts[0]
                .replace(Regex("^\\d+\\s*[.)\\-:]\\s*"), "")
                .replace(Regex("(?i)^(task|todo|item)\\s*\\d*\\s*[:\\-.)]?\\s*"), "")
                .trim()
            if (title.isEmpty() || title.equals("TASK", true)) continue
            if (title.length > 90) continue
            val whenText = parts.getOrElse(1) { "" }.take(70)
            val detail = parts.getOrElse(2) { "" }.take(160)
            title = title.replaceFirstChar { it.uppercase() }
            if (out.none { it.title.equals(title, ignoreCase = true) }) {
                out += ExtractedTask(title, whenText, detail)
            }
            if (out.size >= 10) break
        }
        return out
    }
}

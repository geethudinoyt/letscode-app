package com.letscode.buddy.core

import kotlin.math.roundToInt

/** One handbook topic check. [found] is false when the handbook never mentions the topic. */
data class HealthCheck(
    val id: String,
    val label: String,
    val hint: String,
    val found: Boolean,
    val page: Int? = null,
)

/** Result of scanning the active handbook for the topics participants ask about most. */
data class HandbookHealth(
    val score: Int,
    val checks: List<HealthCheck>,
    val updatedAt: Long,
    val chunkCount: Int,
    val wordCount: Int,
) {
    val gaps: List<HealthCheck> get() = checks.filter { !it.found }
    val statusLabel: String
        get() = when {
            score >= 90 -> "Complete"
            score >= 60 -> "Needs updates"
            else -> "Incomplete"
        }
}

/**
 * Deterministic, offline "handbook health" check. An agent can only reduce organizer support
 * load if the handbook actually answers the common questions, so before participants ask we
 * scan the indexed passages for the nine topics hackathon handbooks must cover and point out
 * exactly what is missing. Pure Kotlin so it is easy to unit test.
 */
object HandbookHealthAnalyzer {
    private data class Topic(val id: String, val label: String, val hint: String, val patterns: List<Regex>)

    private fun rx(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE)

    private val TOPICS = listOf(
        Topic(
            "dates", "Dates & deadlines",
            "Add key dates: kickoff, deadlines and when the submission portal closes.",
            listOf(rx("""\b(key\s+dates?|deadlines?|kick[\s-]?off|opening\s+ceremony|submission\s+(?:portal\s+)?closes?|portal\s+(?:closes?|locks?)|closing\s+ceremony)\b""")),
        ),
        Topic(
            "submission", "What to submit",
            "List every required deliverable (repository, demo video, README, build/APK) and how to submit it.",
            listOf(rx("""\b(submit|uploads?|deliverables?|demo\s+video|repository|what\s+to\s+submit|submission\s+(?:requirements?|checklist|portal))\b""")),
        ),
        Topic(
            "eligibility", "Teams & eligibility",
            "Explain who can participate, team size, registration and roster rules.",
            listOf(rx("""\b(eligib\w*|team\s+(?:size|rules|members?|formation|requirements?)|members?\b[^\n]{0,24}\bteam|who\s+can\s+(?:join|participate|enter)|participants?\s+must|age\s+limit|team\s+lead)\b""")),
        ),
        Topic(
            "judging", "Judging criteria",
            "Describe the judging rubric, criteria, scoring and who judges.",
            listOf(rx("""\b(judg\w*|rubric|criteria|scor(?:e|ing)|evaluation|judges?|pitch)\b""")),
        ),
        Topic(
            "tracks_prizes", "Tracks & prizes",
            "List the tracks, prize amounts, special awards and how winners are announced.",
            listOf(rx("""\b(tracks?|prizes?|awards?|rewards?|winners?|cash\s+prize|inr|usd)\b""")),
        ),
        Topic(
            "agenda", "Agenda & mentorship",
            "Share the run-of-show: ceremony, checkpoints, mentor hours, workshops and demo showcase.",
            listOf(rx("""\b(agenda|timetable|office\s+hours|mentors?|checkpoints?|ceremon(?:y|ies)|showcase|workshops?|keynote|demo\s+day)\b""")),
        ),
        Topic(
            "rules", "Rules & integrity",
            "State the rules: pre-existing code, allowed tools, plagiarism, disqualification and code of conduct.",
            listOf(rx("""\b(rules?|code\s+of\s+conduct|disqualif\w*|plagiar\w*|prohibited|honesty|integrity|pre-existing|allowed\s+to\s+use|cheating)\b""")),
        ),
        Topic(
            "venue", "Venue, food & wellbeing",
            "Add venue/online links, Wi-Fi, meals, quiet rooms, accessibility and wellbeing info.",
            listOf(rx("""\b(venue|location|address|rooms?|hall|wi-?fi|meals?|food|breakfast|lunch|dinner|quiet\s+rooms?|showers?|parking|accessibility|wellbeing|online\s+(?:link|venue|platform))\b""")),
        ),
        Topic(
            "support", "Support & contacts",
            "Give participants a way to reach organizers: help desk, email, hotline, FAQ and emergencies.",
            listOf(rx("""\b(contacts?|help\s+desk|support|emergenc(?:y|ies)|hotline|e-?mail|organizers?\s+(?:at|on|via)|faq|questions?\?)\b""")),
        ),
    )

    /** [pages] is the list of (pageNumber, text) pairs for the active handbook. */
    fun analyze(
        pages: List<Pair<Int, String>>,
        updatedAt: Long,
        chunkCount: Int,
    ): HandbookHealth {
        val checks = TOPICS.map { topic ->
            var foundPage: Int? = null
            for ((page, text) in pages.sortedBy { it.first }) {
                if (topic.patterns.any { it.containsMatchIn(text) }) {
                    foundPage = page
                    break
                }
            }
            HealthCheck(
                id = topic.id,
                label = topic.label,
                hint = topic.hint,
                found = foundPage != null,
                page = foundPage,
            )
        }
        val found = checks.count { it.found }
        val score = ((found * 100.0) / checks.size).roundToInt().coerceIn(0, 100)
        val wordCount = pages.sumOf { (_, text) ->
            text.split(Regex("\\s+")).count { it.isNotBlank() }
        }
        return HandbookHealth(
            score = score,
            checks = checks,
            updatedAt = updatedAt,
            chunkCount = chunkCount,
            wordCount = wordCount,
        )
    }
}

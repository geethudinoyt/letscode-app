package com.letscode.buddy.core

import com.letscode.buddy.data.AppSettings

/** One requirement of the final submission, checked against the participant's saved details. */
data class SubmissionCheck(
    val id: String,
    val label: String,
    val hint: String,
    val ready: Boolean,
    val detail: String,
)

data class SubmissionReport(
    val checks: List<SubmissionCheck>,
    val ready: Int,
    val total: Int,
    val wordCount: Int,
) {
    val allReady: Boolean get() = total > 0 && ready == total
    val percent: Int get() = if (total <= 0) 0 else (ready * 100) / total
    val nextStep: SubmissionCheck? get() = checks.firstOrNull { !it.ready }
    val missing: List<SubmissionCheck> get() = checks.filter { !it.ready }
}

/**
 * "Submission Pack": a single place to assemble HACKNITE 2026's submission — a specific, testable
 * freewill problem statement, title + short description, repository link, demo link, short build
 * note, run instructions, README and judge-accessible links. Pure Kotlin so it is unit tested;
 * the screen, panic mode, progress mirror and Buddy Agent all reuse it.
 */
object SubmissionPack {
    const val MAX_PITCH_WORDS = 100

    fun wordCount(text: String): Int {
        val clean = text.trim()
        if (clean.isEmpty()) return 0
        return clean.split(Regex("\\s+")).count { it.isNotBlank() }
    }

    /** True for http(s) URLs with a plausible host (letters/digits, a dot or localhost, no spaces). */
    fun isWebUrl(value: String): Boolean {
        val v = value.trim()
        val lower = v.lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false
        if (v.any { it.isWhitespace() }) return false
        val rest = v.substringAfter("://")
        val hostPort = rest.substringBefore('/').substringBefore('?').substringBefore('#')
        if (hostPort.isEmpty()) return false
        val host = hostPort.substringBeforeLast(':', hostPort)
        if (host.length < 3) return false
        if (host.startsWith('.') || host.endsWith('.') || host.startsWith('-') || host.endsWith('-')) return false
        return host.contains('.') || host.equals("localhost", ignoreCase = true)
    }

    fun evaluate(s: AppSettings): SubmissionReport {
        val words = wordCount(s.submissionPitch)
        val title = s.submissionTitle.trim()
        val problem = s.submissionProblem.trim()
        val problemWords = wordCount(problem)
        val buildNote = s.submissionBuildNote.trim()
        val checks = listOf(
            SubmissionCheck(
                id = "identity",
                label = "Title + short description",
                hint = "Give your project a short title and a plain-language description of 100 words or fewer.",
                ready = title.isNotEmpty() && words in 1..MAX_PITCH_WORDS,
                detail = when {
                    title.isEmpty() -> "Add a project title"
                    words == 0 -> "Add a short description"
                    words > MAX_PITCH_WORDS -> "${words - MAX_PITCH_WORDS} words over the limit ($words/$MAX_PITCH_WORDS)"
                    else -> "$words/$MAX_PITCH_WORDS words"
                },
            ),
            SubmissionCheck(
                id = "problem",
                label = "Specific, testable problem statement",
                hint = "Write your freewill problem statement as one testable sentence (who + task + result). “Help people” is too vague.",
                ready = problem.length >= 20 && problemWords >= 4,
                detail = when {
                    problem.isEmpty() -> "Declare your freewill problem statement"
                    problem.length < 20 || problemWords < 4 -> "Make it more specific (${problemWords} words so far)"
                    else -> "Specific and testable"
                },
            ),
            SubmissionCheck(
                id = "repo",
                label = "Repository link",
                hint = "Judges should be able to open your code repository, or your demo must show the work.",
                ready = isWebUrl(s.submissionRepo),
                detail = if (isWebUrl(s.submissionRepo)) "Link looks valid" else "Add an https:// repository link",
            ),
            SubmissionCheck(
                id = "video",
                label = "Demo link",
                hint = "A public or unlisted demo video (or live demo) that shows the agent doing the task by itself. A broken demo is replaced by your build note.",
                ready = isWebUrl(s.submissionVideo),
                detail = if (isWebUrl(s.submissionVideo)) "Link looks valid" else "Add the demo video or live demo link",
            ),
            SubmissionCheck(
                id = "buildNote",
                label = "Short build note",
                hint = "State the problem, what the agent does, what was built in the 24-hour window and any templates/boilerplate used. Never overstate what it does.",
                ready = buildNote.length >= 40,
                detail = when {
                    buildNote.isEmpty() -> "Write your short build note"
                    buildNote.length < 40 -> "${40 - buildNote.length} more characters needed"
                    else -> "${wordCount(buildNote)} words"
                },
            ),
            SubmissionCheck(
                id = "build",
                label = "Working build or run instructions",
                hint = "A runnable repo, deployed URL, APK link or clear one-line run steps. Make the demo path easy to run.",
                ready = s.submissionBuild.trim().length >= 4,
                detail = if (s.submissionBuild.trim().length >= 4) "Provided" else "Add a link or clear run steps",
            ),
            SubmissionCheck(
                id = "readme",
                label = "README with problem, solution, run steps & licenses",
                hint = "Problem, Solution, How to run, and Resources / templates / licenses used.",
                ready = s.submissionReadme,
                detail = if (s.submissionReadme) "Marked ready" else "Draft it here, copy it to your repo and confirm",
            ),
            SubmissionCheck(
                id = "judge",
                label = "Repo & demo open for judges",
                hint = "Open both links in a private/incognito window and confirm nobody needs to request access.",
                ready = s.submissionJudgeAccess,
                detail = if (s.submissionJudgeAccess) "Confirmed" else "Tick once both links open without a login request",
            ),
        )
        return SubmissionReport(
            checks = checks,
            ready = checks.count { it.ready },
            total = checks.size,
            wordCount = words,
        )
    }

    /** Copy-ready block for the submission form and build note. */
    fun portalText(s: AppSettings): String = buildString {
        appendLine("PROJECT TITLE: ${s.submissionTitle.trim().ifBlank { "(not set)" }}")
        appendLine()
        appendLine("SHORT DESCRIPTION (${wordCount(s.submissionPitch)}/$MAX_PITCH_WORDS words):")
        appendLine(s.submissionPitch.trim().ifBlank { "(not set)" })
        appendLine()
        appendLine("FREEWILL PROBLEM STATEMENT:")
        appendLine(s.submissionProblem.trim().ifBlank { "(not set)" })
        appendLine()
        appendLine("REPOSITORY: ${s.submissionRepo.trim().ifBlank { "(not set)" }}")
        appendLine("DEMO: ${s.submissionVideo.trim().ifBlank { "(not set)" }}")
        appendLine("RUN INSTRUCTIONS / BUILD: ${s.submissionBuild.trim().ifBlank { "(not set)" }}")
        appendLine()
        appendLine("SHORT BUILD NOTE:")
        appendLine(s.submissionBuildNote.trim().ifBlank { "(not set)" })
        appendLine()
        appendLine("README READY: ${if (s.submissionReadme) "Yes" else "No"}")
        appendLine("LINKS OPEN FOR JUDGES: ${if (s.submissionJudgeAccess) "Confirmed" else "Not confirmed"}")
    }
}

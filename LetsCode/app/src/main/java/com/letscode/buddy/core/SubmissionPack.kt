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
}

/**
 * "Submission Pack": a single place to assemble everything the portal asks for, with live
 * validation against the handbook's submission rules (title + ≤100-word description, repo link,
 * README sections, ≤3-minute demo video link, working build / run instructions, judge access).
 * Pure Kotlin so it is unit tested; the screen and Buddy Agent recommendations reuse it.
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
        val checks = listOf(
            SubmissionCheck(
                id = "identity",
                label = "Title + 100-word description",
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
                id = "repo",
                label = "Repository link",
                hint = "A public or judge-accessible code repository link (grant judges read access).",
                ready = isWebUrl(s.submissionRepo),
                detail = if (isWebUrl(s.submissionRepo)) "Link looks valid" else "Add an https:// repository link",
            ),
            SubmissionCheck(
                id = "readme",
                label = "README with 4 required sections",
                hint = "Problem, Solution, How to run, and Resources and Licenses.",
                ready = s.submissionReadme,
                detail = if (s.submissionReadme) "Marked ready" else "Confirm your README has all four sections",
            ),
            SubmissionCheck(
                id = "video",
                label = "Demo video (3 min max)",
                hint = "Show the working software, not slides. Upload it (unlisted is fine) and paste the link.",
                ready = isWebUrl(s.submissionVideo),
                detail = if (isWebUrl(s.submissionVideo)) "Link looks valid" else "Add the demo video link",
            ),
            SubmissionCheck(
                id = "build",
                label = "Working build or run instructions",
                hint = "Android: debug APK or one-line build steps. Web: deployed URL or clear local setup steps.",
                ready = s.submissionBuild.trim().length >= 4,
                detail = if (s.submissionBuild.trim().length >= 4) "Provided" else "Add an APK link, deployed URL or run steps",
            ),
            SubmissionCheck(
                id = "judge",
                label = "Judge access confirmed",
                hint = "Private repositories must grant the judge account read access before the deadline.",
                ready = s.submissionJudgeAccess,
                detail = if (s.submissionJudgeAccess) "Confirmed" else "Tick once judges can open your repo or build",
            ),
        )
        return SubmissionReport(
            checks = checks,
            ready = checks.count { it.ready },
            total = checks.size,
            wordCount = words,
        )
    }

    /** Copy-ready block for the submission portal. */
    fun portalText(s: AppSettings): String = buildString {
        appendLine("PROJECT TITLE: ${s.submissionTitle.trim().ifBlank { "(not set)" }}")
        appendLine()
        appendLine("SHORT DESCRIPTION (${wordCount(s.submissionPitch)}/$MAX_PITCH_WORDS words):")
        appendLine(s.submissionPitch.trim().ifBlank { "(not set)" })
        appendLine()
        appendLine("REPOSITORY: ${s.submissionRepo.trim().ifBlank { "(not set)" }}")
        appendLine("DEMO VIDEO: ${s.submissionVideo.trim().ifBlank { "(not set)" }}")
        appendLine("BUILD / RUN INSTRUCTIONS: ${s.submissionBuild.trim().ifBlank { "(not set)" }}")
        appendLine("README SECTIONS READY: ${if (s.submissionReadme) "Yes" else "No"}")
        appendLine("JUDGE ACCESS: ${if (s.submissionJudgeAccess) "Confirmed" else "Not confirmed"}")
    }
}

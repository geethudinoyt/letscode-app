package com.letscode.buddy.core

import kotlin.math.roundToInt

/**
 * First-timer survival toolkit logic for HACKNITE 2026: scoped MVP plans, realistic build
 * options, pitch Q&A fallback, stuck triage steps, the progress mirror and submission panic mode.
 *
 * Every function here is pure Kotlin and offline, so the coach screens always have a useful
 * answer even before (or without) AI. The AI layer enriches the same structure; it never
 * replaces the deadline maths or the safety nets.
 */
object CoachLogic {
    const val SKILL_BEGINNER = "Beginner"
    const val SKILL_SOME = "Some experience"
    const val SKILL_EXPERIENCED = "Experienced"
    val SKILL_LEVELS = listOf(SKILL_BEGINNER, SKILL_SOME, SKILL_EXPERIENCED)
    val TRACKS = listOf("Solo", "Team")

    fun normalizeSkill(raw: String): String = when {
        raw.contains("experienced", ignoreCase = true) || raw.equals("pro", true) || raw.equals("advanced", true) -> SKILL_EXPERIENCED
        raw.contains("some", ignoreCase = true) || raw.contains("intermediate", ignoreCase = true) -> SKILL_SOME
        else -> SKILL_BEGINNER
    }

    fun normalizeTrack(raw: String): String = if (raw.contains("team", ignoreCase = true)) "Team" else "Solo"

    fun hoursLeft(deadlineAt: Long, now: Long): Double = ((deadlineAt - now).coerceAtLeast(0L) / 3_600_000.0)

    fun fmtSpan(ms: Long): String {
        val mins = (ms.coerceAtLeast(0L) / 60_000L)
        val h = mins / 60
        val m = mins % 60
        return when {
            h > 0 && m > 0 -> "${h}h ${m}m"
            h > 0 -> "${h}h"
            else -> "${m}m"
        }
    }

    fun fmtHours(hours: Double): String {
        val totalMin = (hours.coerceAtLeast(0.0) * 60).roundToInt()
        val h = totalMin / 60
        val m = totalMin % 60
        return when {
            h > 0 && m > 0 -> "${h}h ${m}m"
            h > 0 -> "${h}h"
            else -> "${m}m"
        }
    }

    // ------------------------------------------------------------------ time-block plan

    data class TimeBlock(val minutes: Int, val title: String, val task: String)

    private fun stackLine(stack: String, skill: String): String {
        val s = stack.trim().takeIf { it.isNotEmpty() } ?: "the stack you know best"
        return when (normalizeSkill(skill)) {
            SKILL_BEGINNER -> "Use $s with a starter template — no new framework, no auth, no database if you can avoid it."
            SKILL_EXPERIENCED -> "Use $s, but spend the time you save on a seeded demo input and one guardrail."
            else -> "Use $s — one agent loop, one input, one visible output; skip anything you have not used before."
        }
    }

    /**
     * Turns the time actually left into a concrete block plan. The last ~20% is always reserved
     * for the demo path, build note and submission so a working agent is never left unsubmitted.
     */
    fun buildBlocks(totalMinutes: Int, skillRaw: String, stack: String, idea: String): List<TimeBlock> {
        val total = totalMinutes.coerceAtLeast(15)
        val skill = normalizeSkill(skillRaw)
        val s = stack.trim().ifEmpty { "your stack" }
        val focus = idea.trim().ifEmpty { "your agent's one task" }.take(90)
        if (total < 40) {
            return listOf(
                TimeBlock(total, "Smallest possible demo", "Make $s finish one tiny task for “$focus”, skip everything else, and be ready to submit."),
            )
        }
        val specs: List<Pair<Int, Pair<String, String>>> = when {
            total < 120 -> listOf(
                8 to ("Lock the one task" to "Write one sentence: the input, the agent's action and the visible output. Choose the smallest testable version of “$focus”."),
                28 to ("Core agent loop" to "${stackLine(s, skill)} Make the agent finish that single task end to end, even if the UI is rough."),
                18 to ("Visible output" to "Show the result in a simple screen, file or chat message a judge can understand in 5 seconds."),
                16 to ("Demo path" to "Run the exact example you will show judges twice. Fix the one thing that breaks."),
                20 to ("README + build note" to "Write 4 honest sentences: problem, what the agent does, what was built in the window, templates used. Paste your repo link."),
                10 to ("Submit early" to "Open the submission form, paste repo, demo and build note. An early entry can be improved, a late one cannot."),
            )
            total < 360 -> listOf(
                7 to ("Lock the one task" to "Write one sentence: input → agent action → visible output. That is your testable version of “$focus”."),
                28 to ("Core agent loop" to "${stackLine(s, skill)} Get the agent to finish one full task end to end."),
                20 to ("Visible UI or CLI" to "One simple input and one clear result screen. No settings, no onboarding, no login."),
                17 to ("Data & happy path" to "Feed it one realistic sample input (seed data) and make that exact path repeatable."),
                13 to ("Fallback & error" to "When the model or API fails, show a clear message or fallback result instead of a crash."),
                10 to ("Demo, build note & submit" to "Record a 2-minute run of the happy path, write the build note honestly, and submit repo + demo + note."),
                5 to ("Buffer" to "Stop. Re-check the submission links in a private browser window and submit."),
            )
            else -> listOf(
                7 to ("Lock the one task" to "Write the testable problem statement and the single task your agent must finish. For “$focus”: input → action → visible output."),
                24 to ("Core agent loop" to "${stackLine(s, skill)} Build the smallest loop where the model calls a tool or service and returns a usable result."),
                15 to ("Tools & data" to "Connect the one API or dataset the agent needs. Use public data or a seeded sample; no accounts or extra services."),
                13 to ("Thin interface" to "Build one screen/page/CLI with an input, a Run button and a clear result. Keep styling minimal."),
                15 to ("End-to-end demo path" to "Polish the exact happy path you will demo. Run it 3 times from a fresh state; fix the first failure."),
                8 to ("Reliability & guardrails" to "Add input trimming, one retry and a clear error message. Time-box this — it is easy to over-invest here."),
                12 to ("Build note, README, demo video" to "Write the build note (problem, agent behaviour, what was built in-window, templates), README and record the 2-minute demo."),
                6 to ("Submit & buffer" to "Push the repo, paste repo/demo/build note into the form, open every link in a private window, submit with time to spare."),
            )
        }
        var used = 0
        val raw = specs.mapIndexed { i, (pct, pair) ->
            val rawMin = if (i == specs.lastIndex) total - used else (total * pct / 100.0).roundToInt().coerceAtLeast(5)
            used += rawMin
            rawMin to pair
        }
        // If rounding left the final block too short, borrow from the biggest block.
        val out = raw.toMutableList()
        if (out.last().first < 5) {
            val need = 5 - out.last().first
            out[out.lastIndex] = out.last().first + need to out.last().second
            val big = out.indices.toList().dropLast(1).maxByOrNull { out[it].first } ?: 0
            out[big] = (out[big].first - need).coerceAtLeast(1) to out[big].second
        }
        return out.map { (mins, pair) -> TimeBlock(mins, pair.first, pair.second) }
    }

    data class MvpBlueprint(
        val pitch: String,
        val blocks: List<TimeBlock>,
        val cuts: List<String>,
        val demoPath: List<String>,
    )

    fun fallbackPitch(idea: String, stack: String): String {
        val clean = idea.trim().replace(Regex("\\s+"), " ").trimEnd('.', '!', '?')
        if (clean.isEmpty()) return "An AI agent that finishes one clear, testable task for its user, end to end."
        val first = clean.replaceFirstChar { it.uppercase() }
        // Keep the sentence natural: "An AI agent that reads…" (but leave acronyms / "I" alone).
        val firstWord = first.substringBefore(' ')
        val bodyFirst = if (firstWord.length > 1 && firstWord != firstWord.uppercase()) {
            first.replaceFirstChar { it.lowercaseChar() }
        } else first
        return if (first.split(Regex("\\s+")).size <= 26) {
            "An AI agent that $bodyFirst — so the user gets a usable result in one step."
        } else {
            "An AI agent that handles “${first.take(90)}…” end to end, so the user gets a usable result in one step."
        }
    }

    fun fallbackCuts(hours: Double, skillRaw: String): List<String> {
        val base = mutableListOf(
            "Login, accounts, payments and settings — none of these prove the agent works.",
            "A second agent, a second data source or a second use case; one reliable task is the whole demo.",
            "A custom-trained model or fine-tuning — use a hosted model API or the app's AI Bridge.",
            "Mobile app + web app + browser extension. Ship one interface.",
            "Perfect visual polish before the happy path runs reliably three times.",
        )
        if (hours < 6.0) base.add(0, "Anything that is not on the happy path you will demo in the next few hours.")
        if (normalizeSkill(skillRaw) == SKILL_BEGINNER) {
            base.add(0, "New frameworks, new languages or self-hosted servers — stay on a starter template and one API.")
        } else if (normalizeSkill(skillRaw) == SKILL_EXPERIENCED) {
            base.add(0, "Custom eval dashboards and multi-agent orchestration; a simple test set beats an architecture diagram.")
        }
        return base
    }

    fun fallbackDemoPath(stack: String): List<String> {
        return listOf(
            "Open the agent with a fresh, realistic example input ready (no typing live unless it is part of the pitch).",
            "Run the happy path once and narrate what the agent is doing while it works.",
            "Show the result clearly, then say what the agent did for the user and what is next.",
            "If the live run fails: stay calm, show the recorded clip, point to the repo and build note, and explain the exact run command.",
        )
    }

    fun mvpBlueprint(idea: String, hoursLeftMs: Long, skillRaw: String, stack: String): MvpBlueprint {
        val hours = (hoursLeftMs.coerceAtLeast(0L) / 3_600_000.0).coerceAtMost(48.0)
        val minutes = (hours * 60).roundToInt().coerceAtLeast(15)
        return MvpBlueprint(
            pitch = fallbackPitch(idea, stack),
            blocks = buildBlocks(minutes, skillRaw, stack, idea),
            cuts = fallbackCuts(hours, skillRaw),
            demoPath = fallbackDemoPath(stack),
        )
    }

    /** Deterministic Markdown version of an MVP plan — always available, even offline. */
    fun mvpMarkdown(
        idea: String,
        hoursLeftMs: Long,
        skillRaw: String,
        stack: String,
        teamSize: Int = 1,
    ): String {
        val b = mvpBlueprint(idea, hoursLeftMs, skillRaw, stack)
        val header = if (hoursLeftMs <= 0L) "Time is up — submit what you have." else "${fmtSpan(hoursLeftMs)} left"
        return buildString {
            appendLine("### One-line pitch")
            appendLine(b.pitch)
            appendLine()
            appendLine("### Build plan · $header")
            if (teamSize > 1) appendLine("${teamSize} people: split blocks in parallel, but agree on the single demo path first.")
            var clock = 0
            b.blocks.forEach { block ->
                val end = clock + block.minutes
                appendLine("- **${clock}–${end} min · ${block.title}:** ${block.task}")
                clock = end
            }
            appendLine()
            appendLine("### Cut this if you're behind")
            b.cuts.forEach { appendLine("- $it") }
            appendLine()
            appendLine("### If the demo breaks")
            b.demoPath.forEach { appendLine("- $it") }
            appendLine()
            append("*Built from your clock, skill level and stack — general build advice, not an event rule.*")
        }.trim()
    }

    // ------------------------------------------------------------------ realistic build options

    data class ScopeOption(
        val name: String,
        val effort: String,
        val agent: String,
        val demo: String,
        val skip: String,
    )

    fun realisticOptions(hours: Double, skillRaw: String, stack: String): List<ScopeOption> {
        val skill = normalizeSkill(skillRaw)
        val s = stack.trim().ifEmpty { "your favourite stack" }
        val safeMin = when {
            hours < 2 -> "30–60 min"
            hours < 6 -> "1–2 hours"
            else -> "2–4 hours"
        }
        val balancedMin = when {
            hours < 4 -> "1–2 hours"
            hours < 10 -> "3–5 hours"
            else -> "4–8 hours"
        }
        val stretchMin = when {
            hours < 6 -> "Hard to fit — only if the safe option is already working"
            hours < 12 -> "6–9 hours"
            else -> "8–14 hours"
        }
        val beginner = skill == SKILL_BEGINNER
        return listOf(
            ScopeOption(
                name = "Safe win · one-task agent",
                effort = safeMin,
                agent = "A single-purpose agent in $s that takes one input and completes one full task with a clear output. " +
                    if (beginner) "Start from a starter template and one model API; keep the prompt short." else "Keep the prompt chain tiny and log each step.",
                demo = "Paste a prepared example input → show the finished result. That is the whole demo.",
                skip = "No login, database, uploads, payments, notifications or second interface.",
            ),
            ScopeOption(
                name = "Balanced · agent + tiny interface",
                effort = balancedMin,
                agent = "The same one-task agent plus a small interface in $s: a text box, a Run button, a result card, and a fallback message when the API fails. " +
                    if (beginner) "Copy a template; add at most one helper function." else "Add one tool call and one fallback.",
                demo = "Walk through one input, show the agent's steps briefly, then the result. Show the error fallback in one sentence.",
                skip = "No multi-page navigation, accounts, history or live third-party integrations.",
            ),
            ScopeOption(
                name = "Stretch · only if you're ahead",
                effort = stretchMin,
                agent = "Add one differentiator in $s: a second example input handled correctly, one real tool/API call, or a small set of 5 test inputs with pass/fail checks.",
                demo = "Show the safe path first, then the extra example. If the extra breaks, return to the safe path.",
                skip = "Do not start this until the safe option is submitted in the form; keep it behind a simple switch.",
            ),
        )
    }

    fun realisticMarkdown(hours: Double, skillRaw: String, stack: String): String {
        return buildString {
            appendLine("### What you can realistically build in ${fmtHours(hours)}")
            appendLine("Skill level: ${normalizeSkill(skillRaw)} · Stack: ${stack.trim().ifEmpty { "not set" }}")
            appendLine()
            realisticOptions(hours, skillRaw, stack).forEachIndexed { i, o ->
                appendLine("### Option ${i + 1} — ${o.name}")
                appendLine("- **Time:** ${o.effort}")
                appendLine("- **Agent:** ${o.agent}")
                appendLine("- **Demo:** ${o.demo}")
                appendLine("- **Skip:** ${o.skip}")
                appendLine()
            }
            append("*Pick Option 1 unless you already have working code. A finished small agent beats a half-built big one.*")
        }.trim()
    }

    // ------------------------------------------------------------------ pitch coach fallback

    fun pitchMarkdown(
        title: String,
        problem: String,
        pitch: String,
        notes: String,
        stack: String,
        track: String,
    ): String {
        val t = title.trim().ifBlank { "My agent" }
        val p = problem.trim().ifBlank { "a specific, repetitive task that slows people down" }
        val what = pitch.trim().ifBlank { "does one complete task end to end and shows the result clearly" }
        val works = notes.trim().ifBlank { "the end-to-end happy path works on a prepared example" }
        val s = stack.trim().ifBlank { "a hosted model API"
        }
        return buildString {
            appendLine("### 60-second demo script")
            appendLine("- **0–8s · The problem:** “$p.”")
            appendLine("- **8–20s · The agent:** “$t is a Gen AI agent for the ${normalizeTrack(track)} track. It $what.”")
            appendLine("- **20–42s · Live demo:** show the prepared input, let the agent run, then point at the result.")
            appendLine("- **42–52s · How it works:** “Built with $s. Right now $works.”")
            appendLine("- **52–60s · Close:** “That took the task from [before] to [result] in one step. Next we'd add [one thing].”")
            appendLine()
            appendLine("### 3-slide outline")
            appendLine("1. **Problem & user** — one sentence, one example input; make it specific and testable.")
            appendLine("2. **Live agent demo** — the working agent finishing the task; a recording or live run both work.")
            appendLine("3. **How it works & proof** — stack, what was built during the 24 hours, templates used, what is next.")
            appendLine()
            appendLine("### If the judge asks…")
            appendLine("- **“Isn't this just a chatbot?”** “No — it takes a concrete input, does the steps by itself and returns a finished result I can check.”")
            appendLine("- **“How do you know it works?”** “I ran the same prepared example several times from a fresh start; the happy path and the result are shown in the demo.”")
            appendLine("- **“What did you build in the 24 hours?”** Be exact: what is new this window, and name any template or boilerplate in the build note.")
            appendLine("- **“The demo is broken.”** “Here is the repository and the exact run command. The build note explains the agent and the working path.”")
            appendLine("- **“What's missing?”** Name one honest limitation and the next thing you would build — judges reward honesty.")
            append("*General coaching from your own notes, not an official judging script.*")
        }.trim()
    }

    // ------------------------------------------------------------------ README / submission drafter

    fun localReadme(
        title: String,
        pitch: String,
        problem: String,
        notes: String,
        stack: String,
        repo: String,
        demo: String,
        build: String,
        name: String,
    ): String {
        val t = title.trim().ifBlank { "My HACKNITE Agent" }
        return buildString {
            appendLine("# $t")
            appendLine()
            appendLine("## Problem")
            appendLine(problem.trim().ifBlank { "[Write your specific, testable freewill problem statement here.]" })
            appendLine()
            appendLine("## What the agent does")
            appendLine(pitch.trim().ifBlank { "An AI agent that takes one input, does one complete task by itself and returns a result the user can check." })
            appendLine()
            appendLine("## Demo")
            appendLine(demo.trim().ifBlank { "[Paste your demo video or live demo link here.]" })
            appendLine()
            appendLine("## How to run")
            appendLine(build.trim().ifBlank { "[Add the one or two commands or the deployed URL a judge needs to run it.]" })
            if (repo.trim().isNotBlank()) {
                appendLine()
                appendLine("Repository: ${repo.trim()}")
            }
            appendLine()
            appendLine("## Built during HACKNITE")
            appendLine("Built during the HACKNITE 2026 24-hour window (19 Dec 2026 20:00 UTC – 20 Dec 2026 20:00 UTC).")
            appendLine()
            appendLine("What works right now:")
            appendLine(notes.trim().ifBlank { "[List the happy path that already works and what is not finished yet.]" })
            appendLine("By ${name.ifBlank { "the participant" }} · ${stack.trim().ifBlank { "stack: [add your stack]" }}")
            appendLine()
            appendLine("## Templates, APIs & licenses")
            appendLine("[Name any templates or boilerplate you used, the model/API providers, and open-source libraries with their licenses.]")
            appendLine()
            appendLine("## What works now / not yet")
            appendLine("- Works: ${notes.trim().ifBlank { "[the end-to-end happy path on a prepared example]" }}")
            appendLine("- Not yet: [one honest limitation and the next thing you would build]")
        }.trim()
    }

    /** 100-word-safe fallback description built from the problem + what works. */
    fun localShortPitch(title: String, problem: String, notes: String): String {
        val p = problem.trim().trimEnd('.', '!', '?')
        val n = notes.trim().trimEnd('.', '!', '?')
        val pieces = buildList {
            if (p.isNotEmpty()) add(p.replaceFirstChar { it.uppercase() })
            if (n.isNotEmpty()) add("Right now the agent $n")
            add("Built for HACKNITE 2026 as a working Gen AI agent in the ${"24"}-hour window")
        }
        val raw = pieces.joinToString(". ") + "."
        val words = raw.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.size <= MAX_SHORT_WORDS) return raw
        return words.take(MAX_SHORT_WORDS).joinToString(" ").trimEnd('.', ',', ';') + "."
    }

    const val MAX_SHORT_WORDS = 100

    /** Splits a drafter reply into the description and README parts (tolerant of heading styles). */
    fun splitDrafter(text: String): Pair<String, String> {
        val clean = text.replace("\r\n", "\n")
        val pitchRe = Regex("(?im)^#{1,4}\\s*.*(?:100-word|description|short pitch).*$")
        val readmeRe = Regex("(?im)^#{1,4}\\s*(?:README(?:\\.md)?|\uD83D\uDCC4\\s*README.*)\\s*$")
        val pMatch = pitchRe.find(clean)
        val rMatch = readmeRe.find(clean)
        val pitch = if (pMatch != null) {
            val from = pMatch.range.last + 1
            val to = rMatch?.range?.first?.takeIf { it > from } ?: clean.length
            clean.substring(from, to).trim().trim('*', '#', ' ').trim()
        } else ""
        val readme = if (rMatch != null) clean.substring(rMatch.range.last + 1).trim() else ""
        return pitch to readme
    }

    // ------------------------------------------------------------------ just-in-time crash course fallback

    fun courseFallback(topicRaw: String): String {
        val topic = topicRaw.trim().ifBlank { "REST APIs" }
        val t = topic.lowercase()
        val know = when {
            t.contains("api") && !t.contains("key") -> listOf(
                "An API is a waiter: your app sends a request (URL + method + body) and gets a structured response (usually JSON) back.",
                "Four verbs cover most work: GET reads, POST creates, PUT/PATCH updates, DELETE removes.",
                "The endpoint is a URL; headers carry metadata (API key, content type); the body carries your data.",
                "Status codes tell the story: 2xx worked, 4xx your request is wrong, 5xx the server failed.",
            )
            t.contains("git") -> listOf(
                "Git saves snapshots (commits) of your folder; GitHub is where you share them and judges read them.",
                "The loop is: edit → `git add .` → `git commit -m \"what changed\"` → `git push`.",
                "A branch is a parallel draft. `main` is what people see first; keep it working.",
                "A `.gitignore` keeps secrets, huge files and build junk out of your repository.",
            )
            t.contains("prompt") -> listOf(
                "A prompt is a short brief: role, task, inputs, rules and the exact output shape you want.",
                "Be specific about the output format. “Return JSON with keys title and items” beats “give me a list”.",
                "Give one good example when the task is fuzzy; models copy patterns better than they follow adjectives.",
                "Tell the model what to do when unsure (ask, return empty, or say not found) and put inputs in a clear delimiter.",
            )
            t.contains("structured") || t.contains("json") -> listOf(
                "Ask for JSON with an explicit schema, not just “as JSON”.",
                "Set low temperature for extraction tasks; keep examples short and valid.",
                "Always validate/parse the model output in code and handle a parse failure gracefully.",
                "Prefer a provider's structured-output / JSON mode if it has one; never trust free text as data.",
            )
            t.contains("key") || t.contains("env") -> listOf(
                "An API key is a password for a paid service: never paste it into frontend code, screenshots or Git.",
                "Store it in an environment variable (or `.env` during local dev) and read it at runtime.",
                "Add `.env` to `.gitignore`; provide a `.env.example` with empty values for judges.",
                "If a key leaks, revoke it in the provider dashboard and create a new one.",
            )
            t.contains("debug") || t.contains("error") -> listOf(
                "Read the first error line and the first stack frame that points at your own file.",
                "Reproduce on the smallest input, then print the values just before the failing line.",
                "Change one thing at a time and keep the error text; the bug usually lives one step before where it shows.",
                "If stuck for 15 minutes, write the error + what you tried into the mentor queue or Get unstuck.",
            )
            t.contains("demo") || t.contains("video") -> listOf(
                "Record a 2-minute screen capture: problem hook (10s), working agent run (70s), how it works and what's next (40s).",
                "Use one prepared example input; do not type live unless typing is part of the demo.",
                "Make the result visible at full screen size and narrate what the agent is doing while it runs.",
                "Upload unlisted, check sharing in a private window, and paste the link into your Submission Pack.",
            )
            t.contains("readme") || t.contains("build note") -> listOf(
                "README sections: Problem, What the agent does, Demo, How to run, Built during HACKNITE, Templates/APIs/licenses, What works now/not yet.",
                "The build note is shorter: problem, agent behaviour, what you built in the 24-hour window, and any templates used.",
                "Be exact and honest. Overstating what the agent does counts as a false submission.",
                "Use the README drafter in Hackathon HQ to draft from your notes, then replace every [placeholder].",
            )
            else -> listOf(
                "Start with a one-sentence mental model of what the tool does for you.",
                "Learn only the 3–4 actions you need for your agent's happy path; ignore the rest today.",
                "Copy a minimal working example, run it unchanged, then change one thing at a time.",
                "Write down the exact error and command when something fails — that is your debugging trail.",
            )
        }
        return buildString {
            appendLine("### $topic in 10 minutes")
            appendLine("### 0–2 min · The mental model")
            appendLine(know.first())
            appendLine()
            appendLine("### 2–6 min · The things to know")
            know.forEach { appendLine("- $it") }
            appendLine()
            appendLine("### 6–9 min · Do this now")
            appendLine("1. Open your project or a blank scratch file and apply only the first bullet above to your agent's one task.")
            appendLine("2. Run the smallest possible example and look at the actual output, not just that it did not crash.")
            appendLine("3. If it fails, paste the error into I'm stuck → Technical blocker before changing three things at once.")
            appendLine()
            appendLine("### 9–10 min · How to check you got it")
            appendLine("- You can explain the concept to a teammate in one sentence.")
            appendLine("- Your agent just used it for one real input and returned a usable result.")
            appendLine()
            appendLine("### One line to remember")
            appendLine("Learn the minimum slice that makes your one demo task work — everything else can wait until after HACKNITE.")
        }.trim()
    }

    // ------------------------------------------------------------------ Team Finder

    data class FinderMatch(
        val deviceId: String,
        val name: String,
        val skills: String,
        val interests: String,
        val timezone: String,
        val bio: String,
        val track: String,
        val score: Int,
        val reasons: List<String>,
        val icebreaker: String,
        val role: String,
    )

    private fun tokens(raw: String): Set<String> = raw.lowercase()
        .split(Regex("[^a-z0-9+#]+"))
        .filter { it.length >= 2 && it !in setOf("and", "the", "with", "for", "a", "an", "to", "of", "in", "on", "i", "am", "is", "can", "know") }
        .toSet()

    /**
     * Ranks open Team Finder profiles for this phone. Complements skills, shared interests and
     * a nearby time zone win; the score is only a hint so the participant decides.
     */
    fun rankTeamFinder(
        me: FinderProfile,
        others: List<FinderProfile>,
        now: Long,
    ): List<FinderMatch> {
        val mySkills = tokens(me.skills)
        val myInterests = tokens(me.interests)
        val myZone = me.timezone.trim().lowercase()
        return others
            .filter { it.deviceId.isNotBlank() && it.deviceId != me.deviceId }
            .filter { now - it.updatedAt <= 36 * 3_600_000L }
            .map { p ->
                val skills = tokens(p.skills)
                val interests = tokens(p.interests)
                val complementary = (mySkills intersect interests).size + (myInterests intersect skills).size
                val sharedInterest = (myInterests intersect interests).size
                val sameZone = myZone.isNotBlank() && p.timezone.trim().lowercase() == myZone
                // Prefer a specialist role the participant hasn't listed in their interests (Builder is the fallback).
                val roleOptions = listOf("AI / prompt engineer", "Demo & story", "QA & reliability", "Builder")
                val base = roleOptions.firstOrNull { role ->
                    val words = role.lowercase().split(Regex("[^a-z0-9]+")).filter { it.length >= 2 }
                    words.none { it in myInterests }
                } ?: "Floater & demo reviewer"
                var score = 40 + (complementary * 14) + (sharedInterest * 9) + (if (sameZone) 12 else 0)
                if (p.lookingFor.isNotBlank()) score += 6
                score = score.coerceIn(0, 99)
                val reasons = buildList {
                    if (complementary > 0) add("Complementary skills")
                    if (sharedInterest > 0) add("Shared interest")
                    if (sameZone) add("Same time zone")
                    if (p.lookingFor.isNotBlank()) add("Open to teaming")
                    if (isEmpty()) add("Open to meeting")
                }
                val firstInterest = (interests intersect myInterests).firstOrNull()?.ifBlank { "building an agent" } ?: "building an agent"
                val icebreaker = "Hey ${p.name.ifBlank { "there" }}! I'm ${me.name.ifBlank { "a builder" }} " +
                    "(skills: ${me.skills.ifBlank { "still exploring" }}). I'd love to team up for HACKNITE — " +
                    "you bring ${p.skills.ifBlank { "your strengths" }} and I can cover $base. " +
                    "We could start with a tiny $firstInterest agent and split the 24 hours. Want to compare notes?"
                FinderMatch(
                    deviceId = p.deviceId,
                    name = p.name.ifBlank { "Hacker" },
                    skills = p.skills,
                    interests = p.interests,
                    timezone = p.timezone,
                    bio = p.bio,
                    track = p.track,
                    score = score,
                    reasons = reasons,
                    icebreaker = icebreaker,
                    role = base,
                )
            }
            .sortedWith(compareByDescending<FinderMatch> { it.score }.thenBy { it.name.lowercase() })
    }

    fun roleSplit(teamSize: Int): List<String> {
        val n = teamSize.coerceIn(1, 4)
        return when (n) {
            1 -> listOf(
                "Builder + prompter: own the one end-to-end task and keep the scope tiny.",
                "Demo owner: write the build note and record the demo while the final run is fresh.",
            )
            2 -> listOf(
                "Member A — Agent & core task: model calls, prompts, data and the happy path.",
                "Member B — Interface & proof: simple UI, demo video, README and build note.",
            )
            3 -> listOf(
                "Member A — Agent core: model loop, tool/API calls, fallback.",
                "Member B — Interface + integration: input/result screen and wiring.",
                "Member C — Demo & submission: test path, build note, README, video, form links.",
            )
            else -> listOf(
                "Member A — Agent core: model loop and tool/API calls.",
                "Member B — Interface + integration: input/result screen and error states.",
                "Member C — QA + proof: repeatable test inputs, demo path, run instructions.",
                "Member D — Story & submission: build note, README, 2-minute demo video, portal.",
            )
        }
    }

    fun icebreakers(): List<String> = listOf(
        "What is the one task you want an agent to finish by itself in 24 hours?",
        "Which part do you enjoy most: wiring the AI, building the interface, or making the demo shine?",
        "What time zone are you in, and when will you sleep during the buildathon?",
        "What is one tool or API you're comfortable with that a teammate might not know?",
    )

    // ------------------------------------------------------------------ error explainer fallback

    fun errorFallback(errorText: String, context: String): String {
        val raw = errorText.trim()
        val culprit = raw.lines().map { it.trim() }.filter { it.isNotEmpty() }
            .let { lines ->
                lines.firstOrNull { line -> Regex("(exception|error:|fatal:|failed|cannot|undefined|denied)", RegexOption.IGNORE_CASE).containsMatchIn(line) }
                    ?: lines.firstOrNull().orEmpty()
            }
            .take(160)
        val guess = when {
            Regex("nullpointer|nil|null reference|modulenotfound|no module named|importerror", RegexOption.IGNORE_CASE).containsMatchIn(raw) ->
                "Something is missing or empty before it is used (a value, a module or an import). Check the line in the stack trace that points at your own file, not the library."
            Regex("cors|access-control|mixed content", RegexOption.IGNORE_CASE).containsMatchIn(raw) ->
                "The browser is blocking a cross-origin request. Allow your origin on the API server or call the API from a small backend instead."
            Regex("401|403|unauthorized|forbidden|api key|invalid key|quota", RegexOption.IGNORE_CASE).containsMatchIn(raw) ->
                "The API is rejecting your credentials or quota. Re-check that the key is loaded into the right environment variable and has no extra spaces."
            Regex("timeout|timed out|econnrefused|connection refused|network error", RegexOption.IGNORE_CASE).containsMatchIn(raw) ->
                "The request never completed. Check the URL, that the server is running, and add a short timeout with one retry."
            Regex("syntaxerror|unexpected token|unresolved reference|compile", RegexOption.IGNORE_CASE).containsMatchIn(raw) ->
                "The code cannot be parsed or compiled. Read the first error line and the line number; fix that one before looking at the rest."
            else -> "Read the first error line and the first stack frame that points at your own code. That is usually where the real problem starts."
        }
        return buildString {
            appendLine("### What the error means (plain English)")
            appendLine(guess)
            appendLine()
            appendLine("### Try this next")
            appendLine("1. **Find the first line** in your own file from the stack trace. Everything after it is usually fallout.")
            appendLine("2. **Check the input at that line** — print the value just before it runs or log the request/response.")
            appendLine("3. **Simplify one variable:** hardcode the API key or the input temporarily to see which part fails.")
            appendLine("4. **Change one thing, rerun** and keep the exact error text. If it still fails, send it to a mentor with the code snippet.")
            appendLine()
            appendLine("### Your error")
            appendLine("```")
            appendLine(culprit.takeIf { it.isNotBlank() } ?: "Paste the stack trace above for a more specific explanation.")
            appendLine("```")
            if (context.isNotBlank()) {
                appendLine()
                appendLine("Context you gave: ${context.trim().take(240)}")
            }
        }.trim()
    }

    // ------------------------------------------------------------------ progress mirror

    data class RubricItem(val label: String, val ready: Boolean, val proof: String)

    data class ProgressSummary(
        val headlines: List<String>,
        val strengths: List<String>,
        val rubric: List<RubricItem>,
        val percentile: Int,
        val nudge: String,
        val nextAction: String,
    )

    fun progressMirror(s: com.letscode.buddy.data.AppSettings, tasks: List<com.letscode.buddy.data.db.TaskEntity>, now: Long): ProgressSummary {
        val doneTasks = tasks.filter { it.done }
        val openTasks = tasks.filter { !it.done }
        val report = SubmissionPack.evaluate(s)
        val effectiveDeadline = if (s.deadlineAt > now) s.deadlineAt else 0L
        val started = s.startAt in 1..now
        val hoursIn = if (started) (now - s.startAt) / 3_600_000.0 else 0.0
        val hoursLeft = if (effectiveDeadline > 0) (effectiveDeadline - now) / 3_600_000.0 else 0.0
        val title = s.submissionTitle.trim()
        val built = s.projectNotes.trim()

        val problemReady = s.submissionProblem.trim().length >= 20 || (title.isNotBlank() && SubmissionPack.wordCount(s.submissionPitch) >= 6)
        val agentReady = built.length >= 12 || s.submissionVideo.trim().isNotBlank() || doneTasks.isNotEmpty()
        val technicalReady = s.submissionRepo.trim().isNotBlank() && s.submissionBuild.trim().length >= 4
        val originalReady = s.submissionBuildNote.trim().length >= 30 || s.submissionJudgeAccess
        val rubric = listOf(
            RubricItem("Problem clarity", problemReady, if (problemReady) "Your problem / pitch is written down." else "Write a specific, testable problem sentence."),
            RubricItem("Agent behaviour", agentReady, if (agentReady) "You have evidence of what the agent does." else "Write one line: what does the agent finish by itself?"),
            RubricItem("Technical execution", technicalReady, if (technicalReady) "Repo link and run/build instructions are in." else "Add repo link and how to run it."),
            RubricItem("Originality", originalReady, if (originalReady) "Build note / original-work note is started." else "Write what you built in the window and templates used."),
        )
        val strengths = buildList {
            if (doneTasks.isNotEmpty()) add("${doneTasks.size} checklist item${if (doneTasks.size == 1) "" else "s"} completed")
            if (built.isNotBlank()) add("You can describe what already works")
            if (report.ready > 0) add("${report.ready}/${report.total} submission checks ready")
            if (s.submissionRepo.isNotBlank()) add("Repository link added")
            if (s.submissionVideo.isNotBlank()) add("Demo link added")
            if (s.submissionBuildNote.isNotBlank()) add("Build note started")
            if (s.submissionReadme) add("README sections marked ready")
            if (s.submissionProblem.isNotBlank()) add("Freewill problem statement declared")
        }
        val proven = rubric.count { it.ready }
        val percentile = when {
            proven >= 4 -> 88
            proven == 3 -> 72
            proven == 2 -> 56
            proven == 1 -> 38
            else -> 22
        }

        // Time-aware, honest reality check.
        val lowPoint = hoursIn in 8.0..15.0 || (hoursLeft > 0 && hoursLeft <= 5.0)
        val nudge = when {
            effectiveDeadline == 0L && s.onboardingDone -> "Your event window is over or not set. If the deadline has passed, great effort — keep your repo and build note as a portfolio piece."
            lowPoint && proven >= 2 -> "This is the hour people usually feel behind. Look at the proof: you already have $proven of 4 judge criteria started and ${doneTasks.size} checked item${if (doneTasks.size == 1) "" else "s"}. Pick one tiny next action instead of rethinking the idea."
            lowPoint -> "The mid-build dip is normal. Do not redesign. Make the smallest demo path work on one example input — that single step unlocks every judging criterion."
            report.allReady -> "All submission checks are ready. Use the remaining ${fmtHours(hoursLeft)} to rehearse the demo twice and stop adding features."
            proven >= 3 -> "You're further than you think: $proven of 4 judge criteria already have proof. Finish the first missing submission check, then record the demo."
            else -> "Start with the one thing a judge must see: one sentence for the problem, one working example, one honest build note. Everything else can wait."
        }
        val nextAction = when {
            report.nextStep != null -> "Next: ${report.nextStep!!.label} — ${report.nextStep!!.hint}"
            tasks.any { !it.done } -> "Next: tick off “${openTasks.first().title}” or ask Buddy to re-scope."
            else -> "Next: rehearse your 60-second pitch in Pitch coach."
        }
        val headlines = buildList {
            if (built.isNotBlank()) add("What works: ${built.lineSequence().first().trim().take(120)}")
            add("${doneTasks.size} done · ${openTasks.size} open · ${report.ready}/${report.total} submission checks ready")
            add(
                when {
                    effectiveDeadline > 0 -> "${fmtHours(hoursLeft)} left in your event window."
                    else -> "No active deadline in your profile."
                },
            )
        }
        return ProgressSummary(headlines, strengths, rubric, percentile, nudge, nextAction)
    }

    // ------------------------------------------------------------------ panic mode

    data class PanicStep(val minutes: Int, val text: String)

    /** Exactly what to do in the next 15 minutes, ordered by the first missing submission proof. */
    fun panicNext15(s: com.letscode.buddy.data.AppSettings, report: SubmissionReport, now: Long): List<PanicStep> {
        val minsLeft = ((s.deadlineAt - now).coerceAtLeast(0L) / 60_000L)
        val out = mutableListOf<PanicStep>()
        fun add(m: Int, text: String) {
            if (out.size < 5) out += PanicStep(m, text)
        }
        fun addFix(m: Int, text: String) {
            if (out.size < 3) out += PanicStep(m, text)
        }
        val missing = report.checks.filter { !it.ready }.map { it.id }.toSet()
        if (missing.isEmpty()) {
            add(2, "All checks look ready. Open the official submission form, paste the pack and submit NOW.")
            add(3, "Open your demo link in a private window once more. If it asks for access, change sharing to \u201canyone with the link\u201d.")
            add(5, "Record or replay the 2-minute demo once. Do not add features.")
            add(3, "Submit or update the form. Screenshot the confirmation and the form timestamp.")
            add(2, "Stop. Keep the confirmation screenshot until winners are announced.")
        } else {
            if ("repo" in missing) {
                addFix(2, "Copy your repository link. Open it in a private/incognito window and check a judge can see the code. Paste it into Repo link.")
            }
            if ("video" in missing) {
                addFix(5, "Record a 2-minute screen capture: run your agent on one prepared input and show the result. Upload unlisted (YouTube/Drive) and paste the demo link.")
            }
            if ("buildNote" in missing) {
                addFix(3, "Write the short build note: the problem, what the agent does, what you built during the 24 hours, and any templates used. Honest and short beats long and overstated.")
            }
            if ("problem" in missing) {
                addFix(1, "Write your freewill problem statement as one specific, testable sentence (who + task + result).")
            }
            if ("identity" in missing) {
                addFix(1, "Add a short project title and a plain description under 100 words.")
            }
            if ("readme" in missing) {
                addFix(1, "Tap \u201cDraft README with AI\u201d in Submission Pack, copy it into your repository, and mark README ready.")
            }
            if ("build" in missing) {
                addFix(1, "Paste your run instructions, APK link or deployed URL into Build / run instructions.")
            }
            if ("judge" in missing) {
                addFix(1, "Tick \u201cRepo & demo open for judges\u201d after checking repo and demo links in a private window.")
            }
            add(2, "Open the official submission form and paste what is ready. Submit the form now or save an early entry \u2014 you can update it while there is time.")
            add(1, "Open every link (repo, demo) in a private window, then screenshot the confirmation timestamp. Stop adding features.")
        }
        val scaled = if (minsLeft in 1..15) {
            val factor = minsLeft.toDouble() / 15.0
            out.map { PanicStep((it.minutes * factor).toInt().coerceAtLeast(1), it.text) }
        } else out
        return scaled.take(5)
    }

    // ------------------------------------------------------------------ first 30 minutes

    data class First30Item(val minute: Int, val title: String, val detail: String)

    fun first30(trackRaw: String, skillRaw: String, teamSize: Int, interests: String): List<First30Item> {
        val track = normalizeTrack(trackRaw)
        val skill = normalizeSkill(skillRaw)
        val team = teamSize.coerceIn(1, 4)
        val focus = interests.trim().ifEmpty { "the part you enjoy most" }
        return buildList {
            add(First30Item(0, "Read the event guide", "Skim the 24-hour flow: kickoff Sat 19 Dec 20:00 UTC, checkpoints, submission Sun 20 Dec 20:00 UTC."))
            if (track == "Team") {
                add(First30Item(4, "Open Team Room", "Share your 6-character room code with ${team - 1} teammate${if (team - 1 == 1) "" else "s"} (max 4). Agree on one task before splitting work."))
            } else {
                add(First30Item(4, "Solo track plan", "You're building Solo. Pick one tiny task you can finish end to end. Optionally check Team Finder for icebreakers and role ideas."))
            }
            if (skill == SKILL_BEGINNER) {
                add(First30Item(9, "Choose one tiny task", "Finish this sentence: “The agent takes ___ and returns ___.” Start from a template; no new framework."))
            } else if (skill == SKILL_EXPERIENCED) {
                add(First30Item(9, "Write the demo path", "Write the 3 steps a judge will see: input → agent runs → visible result. Only build what serves those steps."))
            } else {
                add(First30Item(9, "Choose one tiny task", "Finish this sentence: “The agent takes ___ and returns ___.” One API, one loop, one screen."))
            }
            add(First30Item(14, "Scope it with Idea → MVP", "Open Idea → MVP in Hackathon HQ. Type your idea; Buddy turns the time left into an hour-by-hour plan and a cut list. Lean on $focus."))
            add(First30Item(20, "Load the handbook (optional)", "Tap Load sample on Home so Buddy can answer rules and schedule questions with page citations."))
            add(First30Item(24, "Arm your calendar", "Export the schedule to your calendar (.ics) from Plan, and keep quiet hours on if you'll sleep."))
            add(First30Item(28, "Post your check-in", "In Team Room or Team Finder, say what you're building and what you need. Send your first blocker early — not at hour 20."))
        }.take(7)
    }
}

/** A profile on the HACKNITE Team Finder board (stored on the Worker, no emails). */
@kotlinx.serialization.Serializable
data class FinderProfile(
    val deviceId: String = "",
    val name: String = "",
    val track: String = "Team",
    val skills: String = "",
    val interests: String = "",
    val timezone: String = "",
    val bio: String = "",
    val lookingFor: String = "",
    val updatedAt: Long = 0L,
)

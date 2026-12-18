package com.letscode.buddy

import com.letscode.buddy.core.CallReason
import com.letscode.buddy.core.CoachLogic
import com.letscode.buddy.core.FinderProfile
import com.letscode.buddy.core.HackNiteEvent
import com.letscode.buddy.core.IcsExporter
import com.letscode.buddy.core.QuietHours
import com.letscode.buddy.core.SubmissionPack
import com.letscode.buddy.data.AppSettings
import com.letscode.buddy.data.db.ScheduledCallEntity
import com.letscode.buddy.data.db.TaskEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class CoachLogicTest {
    private val utc = ZoneId.of("UTC")
    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int = 0): Long =
        ZonedDateTime.of(y, mo, d, h, mi, 0, 0, utc).toInstant().toEpochMilli()

    // ------------------------------------------------------------------ event clock
    @Test
    fun eventClockKnowsMilestonesAndPanicWindow() {
        val beforeKickoff = at(2026, 12, 19, 19, 0)
        assertEquals("kickoff", HackNiteEvent.nextMilestone(beforeKickoff)?.id)
        assertNull(HackNiteEvent.lastMilestone(beforeKickoff))
        assertEquals("checkpoint1", HackNiteEvent.nextMilestone(at(2026, 12, 19, 20, 0))?.id)
        assertEquals("kickoff", HackNiteEvent.lastMilestone(at(2026, 12, 19, 22, 59))?.id)
        assertEquals("checkpoint1", HackNiteEvent.lastMilestone(at(2026, 12, 19, 23, 0))?.id)
        assertEquals("halfway", HackNiteEvent.lastMilestone(at(2026, 12, 20, 12, 0))?.id)
        assertNull(HackNiteEvent.nextMilestone(at(2026, 12, 20, 20, 0)))
        assertEquals("submit", HackNiteEvent.lastMilestone(at(2026, 12, 21, 1, 0))?.id)
        assertEquals(0L, HackNiteEvent.remainingMs(at(2026, 12, 21, 1, 0)))
        assertEquals(24 * 3_600_000L, HackNiteEvent.remainingMs(HackNiteEvent.START_AT))
    }

    // ------------------------------------------------------------------ MVP decomposer
    @Test
    fun mvpBlueprintFitsTheClockAndCutsScope() {
        val h6 = 6 * 3_600_000L
        val b = CoachLogic.mvpBlueprint("an agent that reads messy receipts and makes a monthly ledger", h6, "Beginner", "Python")
        assertEquals(6 * 60, b.blocks.sumOf { it.minutes })
        assertEquals("Lock the one task", b.blocks.first().title)
        assertTrue(b.blocks.any { it.title.contains("submit", ignoreCase = true) || it.task.contains("submit", ignoreCase = true) })
        assertTrue(b.blocks.all { it.minutes >= 5 })
        assertTrue(b.pitch.contains("agent", ignoreCase = true))
        assertTrue(b.cuts.any { it.contains("Login", ignoreCase = true) })
        assertTrue(b.cuts.any { it.contains("New frameworks", ignoreCase = true) })
        assertTrue(b.demoPath.isNotEmpty())

        val md = CoachLogic.mvpMarkdown("receipts to ledger", h6, "Beginner", "Python", teamSize = 3)
        assertTrue(md.contains("### One-line pitch"))
        assertTrue(md.contains("### Build plan"))
        assertTrue(md.contains("6h left"))
        assertTrue(md.contains("3 people"))
        assertTrue(md.contains("### Cut this if you're behind"))
        assertTrue(md.contains("### If the demo breaks"))
    }

    @Test
    fun mvpBlueprintScalesFromMinutesToFullDay() {
        val tiny = CoachLogic.buildBlocks(20, "Beginner", "Python", "x")
        assertEquals(1, tiny.size)
        assertEquals(20, tiny.single().minutes)

        val twoHours = CoachLogic.buildBlocks(120, "Some experience", "React", "x")
        assertEquals(120, twoHours.sumOf { it.minutes })
        assertTrue(twoHours.size >= 4)

        val fullDay = CoachLogic.buildBlocks(24 * 60, "Experienced", "Python", "x")
        assertEquals(24 * 60, fullDay.sumOf { it.minutes })
        assertEquals(8, fullDay.size)
        assertTrue(fullDay.all { it.minutes >= 5 })
        assertTrue(fullDay.last().task.contains("Submit", ignoreCase = true))
        // Experienced guidance differs from beginner guidance.
        assertTrue(fullDay.any { it.task.contains("seeded demo input", ignoreCase = true) || it.task.contains("guardrail", ignoreCase = true) })

        val exp = CoachLogic.buildBlocks(600, "Experienced", "Go", "x")
        val beg = CoachLogic.buildBlocks(600, "Beginner", "Go", "x")
        assertTrue(exp.zip(beg).any { (a, b) -> a.task != b.task })
    }

    @Test
    fun fallbackPitchIsAlwaysUsable() {
        assertTrue(CoachLogic.fallbackPitch("", "Python").contains("AI agent"))
        val p = CoachLogic.fallbackPitch("reads a folder of receipts and makes a ledger.", "Python")
        assertTrue(p.startsWith("An AI agent that reads"))
        assertTrue(p.endsWith("."))
    }

    // ------------------------------------------------------------------ realistic build
    @Test
    fun realisticOptionsGiveThreeScopesIncludingWhatToSkip() {
        val opts = CoachLogic.realisticOptions(5.0, "Beginner", "Python")
        assertEquals(3, opts.size)
        assertTrue(opts[0].name.contains("Safe win"))
        assertTrue(opts[1].name.contains("Balanced"))
        assertTrue(opts[2].name.contains("Stretch"))
        assertTrue(opts.all { it.agent.isNotBlank() && it.demo.isNotBlank() && it.skip.isNotBlank() })
        assertTrue(opts[0].agent.contains("Python"))
        assertTrue(opts[0].skip.contains("login", ignoreCase = true))
        val md = CoachLogic.realisticMarkdown(5.0, "Beginner", "Python")
        assertTrue(md.contains("What you can realistically build in 5h"))
        assertTrue(md.contains("Option 1"))
        assertTrue(md.contains("Option 3"))
        // Very short windows still produce useful options.
        assertTrue(CoachLogic.realisticOptions(0.5, "Experienced", "").all { it.agent.isNotBlank() })
    }

    // ------------------------------------------------------------------ first 30 minutes
    @Test
    fun first30AdaptsToTrackSkillAndTeamSize() {
        val soloBeginner = CoachLogic.first30("Solo", "Beginner", 1, "Python")
        assertTrue(soloBeginner.any { it.title == "Solo track plan" })
        assertTrue(soloBeginner.any { it.title == "Choose one tiny task" })
        assertFalse(soloBeginner.any { it.title == "Open Team Room" })
        assertTrue(soloBeginner.size in 5..7)
        assertTrue(soloBeginner.zipWithNext().all { (a, b) -> a.minute < b.minute })

        val teamExp = CoachLogic.first30("Team", "Experienced", 4, "AI agents")
        assertTrue(teamExp.any { it.title == "Open Team Room" && it.detail.contains("3 teammates") })
        assertTrue(teamExp.any { it.title == "Write the demo path" })
        assertTrue(teamExp.none { it.title == "Solo track plan" })
        assertTrue(teamExp.any { it.detail.contains("AI agents") })
    }

    // ------------------------------------------------------------------ pitch / README
    @Test
    fun pitchFallbackCoversScriptSlidesAndJudgeQuestions() {
        val md = CoachLogic.pitchMarkdown(
            title = "Receipt Hero",
            problem = "Freelancers waste Sundays sorting receipts.",
            pitch = "reads a folder of receipts and outputs a monthly ledger",
            notes = "works on 3 sample receipts",
            stack = "Python, Gemini API",
            track = "Team",
        )
        assertTrue(md.contains("### 60-second demo script"))
        assertTrue(md.contains("Receipt Hero"))
        assertTrue(md.contains("Freelancers waste Sundays"))
        assertTrue(md.contains("3 sample receipts"))
        assertTrue(md.contains("### 3-slide outline"))
        assertTrue(md.contains("### If the judge asks"))
        assertTrue(md.contains("just a chatbot"))
        assertFalse(md.contains("[p."))
    }

    @Test
    fun drafterFallbackAndSplitWork() {
        val readme = CoachLogic.localReadme(
            "Receipt Hero", "It turns receipts into a ledger.", "Freelancers waste Sundays sorting receipts.",
            "reads 3 sample receipts and outputs a table", "Python", "https://github.com/x/y", "https://youtu.be/x", "python main.py", "Ari",
        )
        assertTrue(readme.startsWith("# Receipt Hero"))
        assertTrue(readme.contains("## Problem"))
        assertTrue(readme.contains("## Built during HACKNITE"))
        assertTrue(readme.contains("## Templates, APIs & licenses"))
        assertTrue(readme.contains("https://github.com/x/y"))
        assertTrue(readme.contains("Ari"))

        val combined = "### 100-word description\nA tiny description here.\n\n### README.md\n# Title\n\n## Problem\nSomething."
        val (pitch, rd) = CoachLogic.splitDrafter(combined)
        assertEquals("A tiny description here.", pitch)
        assertTrue(rd.startsWith("# Title"))
        // Missing sections degrade safely instead of throwing.
        val (noPitch, allReadme) = CoachLogic.splitDrafter("Just some text")
        assertEquals("", noPitch)
        assertEquals("", allReadme)

        val short = CoachLogic.localShortPitch("T", "A specific testable problem statement for first time hackers", "runs the happy path and prints a result")
        assertTrue(SubmissionPack.wordCount(short) <= 100)
        assertTrue(short.contains("runs the happy path"))
    }

    // ------------------------------------------------------------------ stuck / triage
    @Test
    fun errorFallbackExplainsCommonFailureClasses() {
        val cors = CoachLogic.errorFallback("Access to fetch at 'x' has been blocked by CORS policy: No 'Access-Control-Allow-Origin' header", "browser fetch")
        assertTrue(cors.contains("cross-origin"))
        assertTrue(cors.contains("Try this next"))
        val auth = CoachLogic.errorFallback("HTTP 401 Unauthorized: invalid api key", "")
        assertTrue(auth.contains("credentials", ignoreCase = true) || auth.contains("key", ignoreCase = true))
        val py = CoachLogic.errorFallback("Traceback (most recent call last):\nModuleNotFoundError: No module named 'requests'", "")
        assertTrue(py.contains("missing", ignoreCase = true))
        val generic = CoachLogic.errorFallback("", "")
        assertTrue(generic.contains("What the error means"))
        assertTrue(generic.contains("Paste the stack trace"))
    }

    @Test
    fun progressMirrorIsHonestAndUsesEvidence() {
        val now = at(2026, 12, 20, 2, 0) // 6h in
        val empty = CoachLogic.progressMirror(AppSettings(startAt = at(2026, 12, 19, 20), deadlineAt = at(2026, 12, 20, 20)), emptyList(), now)
        assertEquals(4, empty.rubric.size)
        assertTrue(empty.rubric.none { it.ready })
        assertEquals(22, empty.percentile)
        assertTrue(empty.strengths.isEmpty())
        assertTrue(empty.nextAction.contains("title", ignoreCase = true))

        val tasks = listOf(TaskEntity(title = "Checkpoint 1", done = true, source = "MANUAL"))
        val full = AppSettings(
            startAt = at(2026, 12, 19, 20), deadlineAt = at(2026, 12, 20, 20),
            submissionTitle = "Receipt Hero",
            submissionPitch = "An agent that turns receipts into a ledger.",
            submissionProblem = "Freelancers waste Sundays sorting receipts into a ledger.",
            submissionRepo = "https://github.com/example/receipt-hero",
            submissionVideo = "https://youtu.be/demo",
            submissionBuild = "python main.py",
            submissionBuildNote = "Built during HACKNITE. Uses a public starter template and a hosted API.",
            submissionReadme = true,
            submissionJudgeAccess = true,
            projectNotes = "reads 3 sample receipts and prints a monthly ledger",
        )
        val mirror = CoachLogic.progressMirror(full, tasks, at(2026, 12, 20, 12, 0))
        assertTrue(mirror.rubric.all { it.ready })
        assertEquals(88, mirror.percentile)
        assertTrue(mirror.strengths.any { it.contains("checklist") })
        assertTrue(mirror.strengths.any { it.contains("README") })
        assertTrue(mirror.headlines.any { it.contains("What works") })
        assertTrue(mirror.nextAction.contains("rehearse", ignoreCase = true) || mirror.nextAction.contains("pitch", ignoreCase = true))
        // Mid-build low point gets the time-aware nudge.
        assertTrue(mirror.nudge.contains("low point") || mirror.nudge.contains("mid-build") || mirror.nudge.contains("further than you think") || mirror.nudge.contains("submission"))
    }

    @Test
    fun panicNext15PrioritisesMissingProofAndAlwaysEndsWithSubmit() {
        val settings = AppSettings(startAt = at(2026, 12, 19, 20), deadlineAt = at(2026, 12, 20, 20))
        val report = SubmissionPack.evaluate(settings)
        val steps = CoachLogic.panicNext15(settings, report, at(2026, 12, 20, 19, 0))
        assertTrue(steps.isNotEmpty() && steps.size <= 5)
        assertTrue(steps.all { it.minutes >= 1 && it.text.isNotBlank() })
        assertTrue(steps.any { it.text.contains("repository link", ignoreCase = true) })
        assertTrue(steps.any { it.text.contains("build note", ignoreCase = true) })
        assertTrue(steps.last().text.contains("screenshot", ignoreCase = true) || steps.last().text.contains("confirmation", ignoreCase = true))
        assertTrue(steps.any { it.text.contains("official submission form", ignoreCase = true) })
        // A README-only gap gets its own action when space remains.
        val partial = settings.copy(
            submissionTitle = "Receipt Hero",
            submissionPitch = "Turns receipts into a ledger.",
            submissionProblem = "Freelancers waste Sundays sorting receipts into a ledger.",
            submissionRepo = "https://github.com/example/receipt-hero",
            submissionVideo = "https://youtu.be/demo",
            submissionBuild = "python main.py",
            submissionBuildNote = "Built during HACKNITE with a public starter template and hosted API.",
            submissionReadme = false,
            submissionJudgeAccess = true,
        )
        val readmeStep = CoachLogic.panicNext15(partial, SubmissionPack.evaluate(partial), at(2026, 12, 20, 19, 0))
        assertTrue(readmeStep.any { it.text.contains("README", ignoreCase = true) })

        // When everything is ready the plan is: submit now.
        val full = settings.copy(
            submissionTitle = "Receipt Hero",
            submissionPitch = "Turns receipts into a ledger.",
            submissionProblem = "Freelancers waste Sundays sorting receipts into a ledger.",
            submissionRepo = "https://github.com/example/receipt-hero",
            submissionVideo = "https://youtu.be/demo",
            submissionBuild = "python main.py",
            submissionBuildNote = "Built during HACKNITE with a public starter template and hosted API.",
            submissionReadme = true,
            submissionJudgeAccess = true,
        )
        val ready = CoachLogic.panicNext15(full, SubmissionPack.evaluate(full), at(2026, 12, 20, 19, 30))
        assertTrue(ready.first().text.contains("submit", ignoreCase = true))
        assertTrue(ready.any { it.text.contains("confirmation", ignoreCase = true) })
        // Under 15 minutes every step is shortened but stays at least 1 minute.
        val lastMinute = CoachLogic.panicNext15(settings, report, at(2026, 12, 20, 19, 56))
        assertTrue(lastMinute.all { it.minutes >= 1 })
        assertTrue(lastMinute.all { it.minutes <= 5 })
    }

    // ------------------------------------------------------------------ team finder
    @Test
    fun teamFinderRanksComplementaryNearbyFreshProfiles() {
        val now = 10_000_000L
        val me = FinderProfile(deviceId = "DME", name = "Ari", skills = "Python, prompting", interests = "agents, healthcare", timezone = "Asia/Kolkata")
        val fresh = FinderProfile(
            deviceId = "DNEAR", name = "Sam", skills = "Flutter, UI", interests = "healthcare, python", timezone = "asia/kolkata",
            lookingFor = "backend", updatedAt = now - 1_000,
        )
        val far = FinderProfile(
            deviceId = "DFAR", name = "Lee", skills = "Flutter, UI", interests = "fintech", timezone = "America/New_York",
            updatedAt = now - 1_000,
        )
        val stale = fresh.copy(deviceId = "DSTALE", name = "Old", updatedAt = now - 48 * 3_600_000L)
        val self = me.copy(updatedAt = now)
        val ranked = CoachLogic.rankTeamFinder(me, listOf(far, fresh, stale, self), now)
        assertEquals(listOf("DNEAR", "DFAR"), ranked.map { it.deviceId })
        val top = ranked.first()
        assertTrue(top.score > ranked[1].score)
        assertTrue(top.reasons.contains("Same time zone"))
        assertTrue(top.reasons.contains("Complementary skills"))
        assertTrue(top.icebreaker.contains("Sam"))
        assertTrue(top.icebreaker.contains("Ari") || top.icebreaker.contains("frontend") || top.icebreaker.contains("Builder") || top.icebreaker.contains("QA") || top.icebreaker.contains("Demo"))
        assertTrue(top.role.isNotBlank())
        assertTrue(CoachLogic.rankTeamFinder(me, emptyList(), now).isEmpty())
    }

    @Test
    fun roleSplitAndIcebreakersAreReadyForEveryTeamSize() {
        for (n in 1..4) {
            val roles = CoachLogic.roleSplit(n)
            assertTrue(roles.isNotEmpty())
            assertTrue(roles.all { it.isNotBlank() })
        }
        assertEquals(4, CoachLogic.roleSplit(4).size)
        assertEquals(4, CoachLogic.roleSplit(99).size)
        assertEquals(2, CoachLogic.roleSplit(0).size)
        assertTrue(CoachLogic.icebreakers().size >= 4)
    }

    // ------------------------------------------------------------------ quiet hours
    @Test
    fun quietHoursWrapAroundMidnightAndRespectProtectedCalls() {
        val twoAm = at(2026, 12, 20, 2, 0)
        val noon = at(2026, 12, 20, 12, 0)
        assertTrue(QuietHours.inWindow(twoAm, 23 * 60, 7 * 60, utc))
        assertFalse(QuietHours.inWindow(noon, 23 * 60, 7 * 60, utc))
        assertTrue(QuietHours.inWindow(at(2026, 12, 20, 23, 30), 23 * 60, 7 * 60, utc))
        assertTrue(QuietHours.inWindow(at(2026, 12, 20, 6, 59), 23 * 60, 7 * 60, utc))
        assertFalse(QuietHours.inWindow(at(2026, 12, 20, 7, 0), 23 * 60, 7 * 60, utc))
        // Same start/end means no quiet window.
        assertFalse(QuietHours.inWindow(twoAm, 60, 60, utc))
        // Daytime windows work too, and adjacent zones shift the wall-clock window.
        assertTrue(QuietHours.inWindow(at(2026, 12, 20, 14, 0), 13 * 60, 15 * 60, utc))
        // 02:00 UTC is 07:30 IST (outside); 01:00 UTC is 06:30 IST (still quiet).
        val kolkata = ZoneId.of("Asia/Kolkata")
        assertFalse(QuietHours.inWindow(twoAm, 23 * 60, 7 * 60, kolkata))
        assertTrue(QuietHours.inWindow(twoAm - 3_600_000L, 23 * 60, 7 * 60, kolkata))

        val enabled = AppSettings(quietHoursEnabled = true, quietStartMinute = 23 * 60, quietEndMinute = 7 * 60, timezoneId = "UTC")
        assertTrue(QuietHours.shouldSuppress(CallReason.BREAK, twoAm, enabled))
        assertTrue(QuietHours.shouldSuppress(CallReason.MEAL, twoAm, enabled))
        assertTrue(QuietHours.shouldSuppress(CallReason.FOCUS, twoAm, enabled))
        assertTrue(QuietHours.shouldSuppress(CallReason.DAILY_BRIEF, twoAm, enabled))
        assertFalse(QuietHours.shouldSuppress(CallReason.DEADLINE_30M, twoAm, enabled))
        assertFalse(QuietHours.shouldSuppress(CallReason.CLOUD_CALL, twoAm, enabled))
        assertFalse(QuietHours.shouldSuppress(CallReason.MILESTONE, twoAm, enabled))
        assertFalse(QuietHours.shouldSuppress(CallReason.TEST, twoAm, enabled))
        assertFalse(QuietHours.shouldSuppress(CallReason.BREAK, noon, enabled))
        assertFalse(QuietHours.shouldSuppress(CallReason.BREAK, twoAm, enabled.copy(quietHoursEnabled = false)))
        for (r in CallReason.entries) {
            val protected = QuietHours.isProtected(r)
            assertEquals(protected, !QuietHours.shouldSuppress(r, twoAm, enabled))
        }
        assertEquals("11:00 PM", QuietHours.formatMinute(23 * 60))
        assertEquals("7:00 AM", QuietHours.formatMinute(7 * 60))
        assertEquals("12:00 AM", QuietHours.formatMinute(0))
    }

    // ------------------------------------------------------------------ calendar export
    @Test
    fun icsExportProducesImportableCalendarForUpcomingCallsOnly() {
        val now = at(2026, 12, 19, 12, 0)
        val settings = AppSettings(eventName = "HackNite 2026", timezoneId = "UTC")
        val schedules = listOf(
            ScheduledCallEntity(id = 1, key = "plan_milestone_checkpoint1", title = "Checkpoint 1, one full task", subtitle = "Get the happy path working", reason = CallReason.MILESTONE.key, triggerAt = at(2026, 12, 19, 23, 0), note = "Line one\nLine two; with, punctuation"),
            ScheduledCallEntity(id = 2, key = "daily_brief", title = "Morning brief", subtitle = "Daily", reason = CallReason.DAILY_BRIEF.key, triggerAt = at(2026, 12, 20, 8, 0), repeatDaily = true),
            ScheduledCallEntity(id = 3, key = "old_call", title = "Already passed", subtitle = "Old", reason = CallReason.CUSTOM.key, triggerAt = at(2026, 12, 18, 8, 0)),
            ScheduledCallEntity(id = 4, key = "disabled_call", title = "Disabled", subtitle = "Off", reason = CallReason.CUSTOM.key, triggerAt = at(2026, 12, 20, 10, 0), enabled = false),
            ScheduledCallEntity(id = 5, key = "deadline_30m", title = "30 minutes left", subtitle = "Submit now", reason = CallReason.DEADLINE_30M.key, triggerAt = at(2026, 12, 20, 19, 30)),
        )
        val ics = IcsExporter.build(settings, schedules, now, utc)
        assertTrue(ics.startsWith("BEGIN:VCALENDAR\r\n"))
        assertTrue(ics.trimEnd().endsWith("END:VCALENDAR"))
        assertTrue(ics.contains("VERSION:2.0"))
        assertTrue(ics.contains("X-WR-CALNAME:HackNite 2026"))
        assertEquals(3, Regex("BEGIN:VEVENT").findAll(ics).count())
        assertEquals(3, Regex("END:VEVENT").findAll(ics).count())
        assertTrue(ics.contains("DTSTART:20261219T230000Z"))
        assertTrue(ics.contains("DTSTART:20261220T080000Z"))
        assertTrue(ics.contains("DTSTART:20261220T193000Z"))
        assertFalse(ics.contains("Already passed"))
        assertFalse(ics.contains("disabled_call"))
        assertTrue(ics.contains("RRULE:FREQ=DAILY"))
        assertTrue(ics.contains("BEGIN:VALARM"))
        assertTrue(ics.contains("TRIGGER:-PT0M"))
        val unfolded = ics.replace("\r\n ", "")
        assertTrue(unfolded.contains("SUMMARY:Checkpoint 1\\, one full task"))
        assertTrue(unfolded.contains("Line one\\nLine two\\; with\\, punctuation"))
        assertTrue(unfolded.contains("UID:plan_milestone_checkpoint1-letscode@local"))
        // Every line stays within RFC 5545's folding limit.
        assertTrue(ics.split("\r\n").all { it.length <= 75 })
        assertTrue(IcsExporter.fileName(now, utc) == "letscode-schedule-2026-12-19.ics")
        val empty = IcsExporter.build(settings, emptyList(), now, utc)
        assertEquals(0, Regex("BEGIN:VEVENT").findAll(empty).count())
    }

    // ------------------------------------------------------------------ crash courses
    @Test
    fun courseFallbackCoversEveryOfferedTopic() {
        val topics = CoachPromptsList.TOPICS
        for (topic in topics) {
            val md = CoachLogic.courseFallback(topic)
            assertTrue(md.contains("### $topic in 10 minutes"))
            assertTrue(md.contains("0–2 min"))
            assertTrue(md.contains("Do this now"))
            assertTrue(md.contains("One line to remember"))
        }
        // Topic-specific knowledge is actually present.
        assertTrue(CoachLogic.courseFallback("Git & GitHub").contains(".gitignore"))
        assertTrue(CoachLogic.courseFallback("API keys & env vars").contains(".env"))
        assertTrue(CoachLogic.courseFallback("REST APIs").contains("status codes", ignoreCase = true))
        assertTrue(CoachLogic.courseFallback("Something brand new").contains("Something brand new"))
    }

    private object CoachPromptsList {
        val TOPICS = listOf(
            "REST APIs", "Git & GitHub", "Prompting a Gen AI agent", "Structured outputs",
            "API keys & env vars", "Debugging basics", "Demo video in 10 minutes", "README & build note",
        )
    }
}

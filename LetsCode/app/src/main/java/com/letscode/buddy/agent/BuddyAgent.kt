package com.letscode.buddy.agent

import com.letscode.buddy.ServiceLocator
import com.letscode.buddy.calls.HackathonPlanSync
import com.letscode.buddy.core.AgentIntent
import com.letscode.buddy.core.AgentParser
import com.letscode.buddy.core.CallReason
import com.letscode.buddy.core.TimeFmt
import com.letscode.buddy.data.db.ScheduledCallEntity
import com.letscode.buddy.data.db.TaskEntity
import java.util.Locale
import java.util.UUID

/** Result of an agent command: a markdown reply that is also spoken (stripped) on calls. */
data class AgentOutcome(val reply: String)

/**
 * Executes Buddy Agent commands against the local database + alarm scheduler. Used by both
 * the Chat tab and live Buddy calls, so "remind me in 20 minutes to stretch" works whether
 * it is typed, spoken, or tapped from a Home shortcut.
 */
object BuddyAgent {
    /** Chips shown in Chat and Home to show off what the agent can do. */
    val suggestions: List<String> = listOf(
        "Plan my hackathon",
        "Remind me in 30 min to stretch",
        "Start a 50-min focus session",
        "What's next?",
    )

    suspend fun handle(raw: String, now: Long = System.currentTimeMillis(), zone: java.time.ZoneId? = null): AgentOutcome? {
        val effectiveZone = zone ?: com.letscode.buddy.core.RuntimePrefs.zone()
        val intent = AgentParser.parse(raw, now, effectiveZone) ?: return null
        return execute(intent, now)
    }

    private suspend fun execute(intent: AgentIntent, now: Long): AgentOutcome {
        val db = ServiceLocator.database
        val settings = ServiceLocator.settings
        val scheduler = ServiceLocator.scheduler
        val dao = db.scheduleDao()

        suspend fun schedule(
            key: String,
            title: String,
            subtitle: String,
            reason: CallReason,
            at: Long,
            note: String,
            repeatDaily: Boolean = false,
            minuteOfDay: Int = -1,
        ): Long {
            val row = ScheduledCallEntity(
                key = key,
                title = title.take(72),
                subtitle = subtitle.take(160),
                reason = reason.key,
                triggerAt = at,
                repeatDaily = repeatDaily,
                enabled = true,
                isTest = false,
                minuteOfDay = minuteOfDay,
                note = note.take(260),
            )
            val id = dao.upsert(row)
            scheduler.schedule(row.copy(id = id))
            return id
        }

        fun uid(): String = UUID.randomUUID().toString().take(8)

        fun exactHint(): String =
            if (scheduler.canScheduleExact()) ""
            else "\n\n_Heads-up: exact alarms are off, so this call may land a little late. Turn them on in Plan \u2192 Reliability check._"

        val reply: String = when (intent) {
            is AgentIntent.AddReminder -> {
                val title = intent.title.ifBlank { "Reminder" }.take(64)
                val zdt = TimeFmt.zdt(intent.at)
                schedule(
                    key = "agent_rem_${now}_${uid()}",
                    title = title,
                    subtitle = if (intent.repeatDaily) "Daily reminder \u00b7 ${TimeFmt.formatClock(intent.at)}" else "Reminder \u00b7 ${TimeFmt.formatClock(intent.at)}",
                    reason = CallReason.AGENT,
                    at = intent.at,
                    note = "You asked me to remind you. Go handle it \u2014 you've got this.",
                    repeatDaily = intent.repeatDaily,
                    minuteOfDay = if (intent.repeatDaily) zdt.hour * 60 + zdt.minute else -1,
                )
                "**Reminder set \u2014 $title**\nI'll call you **${TimeFmt.relative(intent.at, now)}** (${TimeFmt.formatDateTime(intent.at)})" +
                    (if (intent.repeatDaily) ", every day." else ".") + exactHint()
            }

            is AgentIntent.AddBreak -> {
                schedule(
                    key = "agent_break_${now}_${uid()}",
                    title = "Break time: stretch & hydrate",
                    subtitle = "Step away, drink water, look far away for a minute",
                    reason = CallReason.BREAK,
                    at = intent.at,
                    note = "Step away from the screen, drink some water, and stretch for a minute. You'll come back sharper.",
                )
                "**Break scheduled \u2014 ${TimeFmt.formatDateTime(intent.at)}**\nI'll ring you **${TimeFmt.relative(intent.at, now)}** for a quick reset: water, stretch, look away from the screen." + exactHint()
            }

            is AgentIntent.BreakTimer -> {
                val at = now + intent.minutes * 60_000L
                schedule(
                    key = "agent_breaktimer_${now}_${uid()}",
                    title = "Break's over: back to building",
                    subtitle = "${intent.minutes} min up \u2014 stretch, hydrate, pick your next small task",
                    reason = CallReason.BREAK,
                    at = at,
                    note = "Break's over. Stretch, drink some water, and pick one small task to start with.",
                )
                "**Break timer started \u2014 ${intent.minutes} min**\nI'll call you at **${TimeFmt.formatClock(at)}** (${TimeFmt.relative(at, now)}) to get you back to building. Enjoy the pause." + exactHint()
            }

            is AgentIntent.RecurringBreaks -> {
                val lines = mutableListOf<String>()
                val stamp = "${now}_${uid()}"
                for (i in 1..intent.count) {
                    val at = now + i * intent.everyMinutes * 60_000L
                    schedule(
                        key = "agent_break_${stamp}_$i",
                        title = "Break time: stretch & hydrate",
                        subtitle = "Scheduled break \u00b7 ${TimeFmt.formatClock(at)}",
                        reason = CallReason.BREAK,
                        at = at,
                        note = "Step away from the screen, drink some water, and stretch for a minute. You'll come back sharper.",
                    )
                    if (i <= 4) lines += "\u2022 ${TimeFmt.formatClock(at)} (${TimeFmt.relative(at, now)})"
                }
                val everyLabel = when {
                    intent.everyMinutes % 60 == 0 -> "${intent.everyMinutes / 60}h"
                    else -> "${intent.everyMinutes} min"
                }
                "**${intent.count} breaks scheduled \u2014 every $everyLabel**\n" + lines.joinToString("\n") +
                    (if (intent.count > 4) "\n\u2022 +${intent.count - 4} more" else "") +
                    "\n\nSay **cancel my breaks** to clear them." + exactHint()
            }

            is AgentIntent.StartFocus -> {
                val work = intent.workMinutes
                val brk = intent.breakMinutes
                val atWork = now + work * 60_000L
                val atBack = atWork + brk * 60_000L
                val stamp = "${now}_${uid()}"
                schedule(
                    key = "agent_focus_work_$stamp",
                    title = "Focus complete: take a $brk-minute break",
                    subtitle = "Session done \u2014 stand up, hydrate, look away",
                    reason = CallReason.FOCUS,
                    at = atWork,
                    note = "Nice work. Your focus session is done. Take a $brk-minute break \u2014 stand up, drink some water and rest your eyes.",
                )
                schedule(
                    key = "agent_focus_break_$stamp",
                    title = "Break's over: back to building",
                    subtitle = "Pick one small task and start the next block",
                    reason = CallReason.FOCUS,
                    at = atBack,
                    note = "Break's over. Pick one small task you can finish in the next block and start there.",
                )
                "**Focus session started \u2014 $work min**\n" +
                    "\u2022 Break call at **${TimeFmt.formatClock(atWork)}** (${TimeFmt.relative(atWork, now)})\n" +
                    "\u2022 Back-to-work call at **${TimeFmt.formatClock(atBack)}** (${TimeFmt.relative(atBack, now)})\n\nPhone down, one clear task \u2014 you've got this." + exactHint()
            }

            is AgentIntent.AddTask -> {
                val title = intent.title.take(90)
                db.taskDao().insert(TaskEntity(title = title, detail = "", source = "AGENT"))
                val open = db.taskDao().all().count { !it.done }
                "**Added to your checklist \u2014 $title**\n$open open task${if (open == 1) "" else "s"} now. Say **my tasks** to see them, or **mark ${title.take(30)} as done** when it's finished."
            }

            is AgentIntent.CompleteTask -> {
                val tasks = db.taskDao().all()
                val open = tasks.filter { !it.done }
                val q = intent.query
                val qTokens = tokens(q)
                val scored = open.map { t ->
                    val title = t.title
                    val tn = normalize(title)
                    val qn = normalize(q)
                    var score = 0.0
                    when {
                        tn == qn -> score = 10.0
                        tn.contains(qn) || qn.contains(tn) -> score = 7.0
                        else -> {
                            val tt = tokens(title)
                            if (qTokens.isNotEmpty()) {
                                val overlap = qTokens.count { it in tt }.toDouble() / qTokens.size
                                score = overlap * 5.0
                            }
                        }
                    }
                    t to score
                }.filter { it.second >= 2.5 }.sortedByDescending { it.second }
                val best = scored.firstOrNull()
                if (best != null) {
                    db.taskDao().update(best.first.copy(done = true))
                    val left = open.size - 1
                    "**Done \u2014 ${best.first.title}**\nChecked off. $left open task${if (left == 1) "" else "s"} left."
                } else {
                    val list = if (open.isEmpty()) "Your checklist is empty \u2014 add one with **add task: record the demo video**."
                    else "Open tasks: " + open.take(5).joinToString(", ") { it.title } + (if (open.size > 5) "\u2026" else "")
                    "I couldn't find an open task matching \u201c$q\u201d. $list"
                }
            }

            is AgentIntent.CancelReminders -> when (intent.scope) {
                AgentIntent.CancelScope.NEXT -> {
                    val all = dao.all().filter { it.enabled && !it.isTest && !it.key.startsWith("cloud_") && it.triggerAt > now }
                    val preferred = all.filter { it.key.startsWith("agent_") || it.key.startsWith("custom_") || it.key.startsWith("plan_") }
                    val target = (preferred.ifEmpty { all }).minByOrNull { it.triggerAt }
                    if (target == null) {
                        "Nothing to cancel \u2014 you have no upcoming personal reminders. Built-in kickoff/deadline calls and organizer alerts are left alone."
                    } else {
                        scheduler.cancel(target.id)
                        dao.delete(target.id)
                        if (target.key.startsWith(HackathonPlanSync.KEY_PREFIX)) {
                            settings.update { it.copy(dismissedPlanKeys = (it.dismissedPlanKeys + target.key).distinct()) }
                        }
                        val next = dao.all().filter { it.enabled && !it.isTest && !it.key.startsWith("cloud_") && it.triggerAt > now }.minByOrNull { it.triggerAt }
                        "**Cancelled \u2014 ${target.title}**\nIt was set for ${TimeFmt.formatDateTime(target.triggerAt)} (${TimeFmt.relative(target.triggerAt, now)})." +
                            (if (next != null) "\nNext up: **${next.title}** ${TimeFmt.relative(next.triggerAt, now)}." else "")
                    }
                }

                AgentIntent.CancelScope.TIMERS -> {
                    val rows = dao.all().filter {
                        (it.key.startsWith("agent_break") || it.key.startsWith("agent_focus")) && (it.triggerAt > now || it.enabled)
                    }
                    rows.forEach {
                        scheduler.cancel(it.id)
                        dao.delete(it.id)
                    }
                    if (rows.isEmpty()) "No break or focus timers are running right now."
                    else "**Cleared ${rows.size} break/focus timer${if (rows.size == 1) "" else "s"}** \u2014 your other reminders are untouched."
                }

                AgentIntent.CancelScope.ALL_REMINDERS -> {
                    val rows = dao.all().filter {
                        it.key.startsWith("agent_") || it.key.startsWith("custom_") || it.key.startsWith(HackathonPlanSync.KEY_PREFIX)
                    }
                    val hadPlan = rows.any { it.key.startsWith(HackathonPlanSync.KEY_PREFIX) }
                    rows.forEach {
                        scheduler.cancel(it.id)
                        dao.delete(it.id)
                    }
                    if (hadPlan) settings.update { it.copy(autoPlan = false, dismissedPlanKeys = emptyList()) }
                    if (rows.isEmpty()) "Nothing to clear \u2014 you have no personal reminders right now."
                    else "**Cleared ${rows.size} reminder${if (rows.size == 1) "" else "s"}**" +
                        (if (hadPlan) " (including the hackathon autopilot plan \u2014 it's switched off)." else ".") +
                        "\nBuilt-in kickoff/deadline calls and organizer alerts are untouched."
                }
            }

            is AgentIntent.CancelPlan -> {
                val removed = HackathonPlanSync.disable(dao, scheduler, settings)
                if (removed == 0) {
                    "Hackathon autopilot is off \u2014 there were no planned calls to clear."
                } else {
                    "**Hackathon autopilot off**\nCleared $removed planned break/meal/milestone call${if (removed == 1) "" else "s"}. Kickoff & deadline calls, your own reminders and organizer alerts are still on."
                }
            }

            is AgentIntent.AutoPlan -> {
                val s = settings.get()
                if (s.startAt <= 0L || s.deadlineAt <= s.startAt) {
                    "I need your hackathon start and deadline first \u2014 set them in **Settings \u2192 Your profile**, then ask me to plan your hackathon."
                } else {
                    val planned = HackathonPlanSync.enableAndSync(dao, scheduler, settings, now)
                    if (planned.isEmpty()) {
                        "Nothing left to plan in this event window \u2014 it may already be over. Ask me to add a reminder or break instead."
                    } else {
                        val head = planned.take(4).joinToString("\n") {
                            "\u2022 **${it.title}** \u2014 ${TimeFmt.formatDateTime(it.triggerAt)} (${TimeFmt.relative(it.triggerAt, now)})"
                        }
                        "**Hackathon autopilot armed \u2014 ${planned.size} calls scheduled**\n" +
                            "Breaks, meals and milestone check-ins are spread across your event. First up:\n$head" +
                            (if (planned.size > 4) "\n\u2022 +${planned.size - 4} more" else "") +
                            "\n\nToggle or remove any of them in **Plan \u2192 Scheduled calls**, or say **cancel my hackathon plan** to clear them."
                    }
                }
            }

            AgentIntent.ListSchedule -> {
                val s = settings.get()
                val rows = dao.all().filter { it.enabled && !it.isTest && it.triggerAt > now }
                val lines = mutableListOf<String>()
                val head = rows.take(6).joinToString("\n") {
                    "\u2022 **${it.title}** \u2014 ${TimeFmt.formatDateTime(it.triggerAt)} (${TimeFmt.relative(it.triggerAt, now)})" +
                        (if (it.repeatDaily) " \u00b7 daily" else "")
                }
                if (rows.isEmpty()) {
                    lines += if (s.autoPlan) "Nothing else coming up \u2014 your autopilot has no future calls left."
                    else "Nothing scheduled right now."
                } else {
                    lines += head
                    if (rows.size > 6) lines += "\u2022 +${rows.size - 6} more in Plan"
                }
                val open = db.taskDao().all().count { !it.done }
                val next = rows.firstOrNull()
                "**${if (next != null) "Next up" else "Your schedule"}**\n" + lines.joinToString("\n") +
                    "\n\n$open open task${if (open == 1) "" else "s"}. " +
                    (if (s.autoPlan) "Autopilot is **on** \u2014 say **plan my hackathon** to rebuild it." else "Autopilot is off \u2014 say **plan my hackathon** to schedule breaks, meals and milestones.")
            }

            AgentIntent.ListTasks -> {
                val tasks = db.taskDao().all()
                val open = tasks.filter { !it.done }
                val done = tasks.size - open.size
                if (open.isEmpty()) {
                    "**Your checklist is clear** \u2014 ${if (done > 0) "$done done, " else ""}nothing open. Add one with **add task: record the demo video**."
                } else {
                    val lines = open.take(8).joinToString("\n") {
                        "\u2022 **${it.title}**" + (if (it.detail.isNotBlank()) " \u2014 ${it.detail}" else "")
                    }
                    "**${open.size} open task${if (open.size == 1) "" else "s"}**" + (if (done > 0) " \u00b7 $done done" else "") + "\n$lines" +
                        (if (open.size > 8) "\n\u2022 +${open.size - 8} more in Plan" else "") +
                        "\n\nSay **mark <task> as done** or **add task: \u2026** to update it."
                }
            }

            AgentIntent.Status -> {
                val s = settings.get()
                val lines = mutableListOf<String>()
                if (s.startAt > now) {
                    lines += "\u2022 **Kickoff** in **${TimeFmt.relative(s.startAt, now)}** \u2014 ${TimeFmt.formatDateTime(s.startAt)}"
                }
                if (s.deadlineAt > now) {
                    lines += "\u2022 **Submission deadline** in **${TimeFmt.relative(s.deadlineAt, now)}** \u2014 ${TimeFmt.formatDateTime(s.deadlineAt)}"
                }
                if (lines.isEmpty()) {
                    lines += if (s.deadlineAt > 0L) "\u2022 The deadline passed on ${TimeFmt.formatDateTime(s.deadlineAt)} \u2014 hope you shipped!"
                    else "\u2022 No event times set yet \u2014 add your kickoff and deadline in **Settings \u2192 Your profile**."
                }
                val next = dao.all().filter { it.enabled && !it.isTest && it.triggerAt > now }.minByOrNull { it.triggerAt }
                if (next != null) {
                    lines += "\u2022 **Next call:** ${next.title} \u2014 ${TimeFmt.relative(next.triggerAt, now)} (${TimeFmt.formatClock(next.triggerAt)})"
                }
                val open = db.taskDao().all().count { !it.done }
                lines += "\u2022 **Open tasks:** $open"
                lines += "\u2022 **Submission Pack:** ${com.letscode.buddy.core.SubmissionPack.evaluate(s).ready}/${com.letscode.buddy.core.SubmissionPack.evaluate(s).total} ready"
                "**Where things stand**\n" + lines.joinToString("\n")
            }

            AgentIntent.WhatNow -> {
                val s = settings.get()
                val report = com.letscode.buddy.core.SubmissionPack.evaluate(s)
                val openTasks = db.taskDao().all().filter { !it.done }
                val nextCall = dao.all().filter { it.enabled && !it.isTest && it.triggerAt > now }.minByOrNull { it.triggerAt }
                val missing = report.checks.filter { !it.ready }
                val hoursLeft = if (s.deadlineAt > now) (s.deadlineAt - now) / 3_600_000.0 else -1.0
                val recommendation: String = when {
                    s.deadlineAt in 1L..now ->
                        "The submission deadline has passed \u2014 upload whatever you have and check the portal."
                    report.allReady ->
                        "You're **submission-ready** \u2705 \u2014 freeze features, rehearse your 2-minute demo, check the form links, and submit early." +
                            (openTasks.firstOrNull()?.let { " Next open task: **${it.title}**." } ?: "")
                    s.submissionTitle.trim().isEmpty() || com.letscode.buddy.core.SubmissionPack.wordCount(s.submissionPitch) == 0 ->
                        "Open **Submission Pack** in Hackathon HQ and add your **project title + short description** first \u2014 it takes two minutes and everything else hangs off it."
                    missing.any { it.id == "video" } && hoursLeft in 0.0..2.0 ->
                        "Record your **2-minute demo video now** \u2014 run the agent on one prepared input, show the result, upload it and paste the link in Submission Pack."
                    missing.first().id == "identity" ->
                        "Finish your **title + short description** in Submission Pack (${report.wordCount}/${com.letscode.buddy.core.SubmissionPack.MAX_PITCH_WORDS} words)."
                    missing.first().id == "problem" ->
                        "Declare your **freewill problem statement** in Submission Pack as one specific, testable sentence (who + task + result)."
                    missing.first().id == "repo" ->
                        "Add your **repository link** in Submission Pack and open it in a private window to be sure judges can see it."
                    missing.first().id == "video" ->
                        "Record and upload your **demo** showing the agent finishing one task by itself, then paste the link in Submission Pack."
                    missing.first().id == "buildNote" ->
                        "Write your **short build note** in Submission Pack: problem, what the agent does, what you built in the 24-hour window, templates used, what's unfinished."
                    missing.first().id == "build" ->
                        "Add your **run instructions or deployed URL** to Submission Pack so a judge can run it."
                    missing.first().id == "readme" ->
                        "Draft your **README** (Problem, What the agent does, Demo, How to run, Built during HACKNITE, Templates & licenses), paste it in your repo and tick it off."
                    else ->
                        "Confirm **repo & demo links open for judges** in Submission Pack by opening both in a private window."
                }
                buildString {
                    appendLine("**Do this next**")
                    appendLine(recommendation)
                    appendLine()
                    appendLine("**Why now**")
                    if (s.deadlineAt > now) {
                        appendLine("\u2022 Submission deadline: **${TimeFmt.relative(s.deadlineAt, now)}** (${TimeFmt.formatDateTime(s.deadlineAt)})")
                    } else if (s.deadlineAt > 0L) {
                        appendLine("\u2022 The submission deadline has passed.")
                    }
                    if (s.startAt > now) appendLine("\u2022 Kickoff: ${TimeFmt.relative(s.startAt, now)}")
                    appendLine(
                        "\u2022 Submission Pack: **${report.ready}/${report.total} ready**" +
                            (report.nextStep?.let { " \u2014 next: ${it.label}" } ?: ""),
                    )
                    if (openTasks.isNotEmpty()) {
                        appendLine(
                            "\u2022 Top open task: **${openTasks.first().title}**" +
                                (if (openTasks.size > 1) " (+${openTasks.size - 1} more)" else ""),
                        )
                    }
                    if (nextCall != null) appendLine("\u2022 Next call: **${nextCall.title}** ${TimeFmt.relative(nextCall.triggerAt, now)}")
                    if (s.timezoneId.isNotBlank()) {
                        appendLine("\u2022 Times in ${com.letscode.buddy.core.TimeZones.label(com.letscode.buddy.core.TimeZones.zoneFor(s.timezoneId))}")
                    }
                    append("\nWant to focus? Say **start a 50-minute focus session** and I'll call you when it's break time.")
                }
            }

            AgentIntent.Help -> HELP_REPLY

            is AgentIntent.Clarify -> intent.question
        }
        return AgentOutcome(reply)
    }

    private val HELP_REPLY = """
**I'm your hackathon agent — talk to me like a teammate.**

• “Remind me in 25 minutes to push my branch”
• “Wake me up at 7:30 am” · “Call me at 4 pm to review the demo”
• “Break in 45 minutes” · “Break every 90 minutes” · “Take a 10-minute break”
• “Start a 50-minute focus session” · “Pomodoro”
• “Plan my hackathon” — auto-schedules breaks, meals, hydration and milestone calls
• “Add task: record the demo video” · “Mark demo video as done” · “My tasks”
• “What's next?” · “How long until the deadline?” · “What should I do now?”
• “Cancel my next reminder” · “Cancel my breaks” · “Cancel my hackathon plan”

I'll call you for every one of them — and answer them out loud during Buddy calls too. Ask me anything general (“what is HTML?”, “explain APIs”) and I'll answer with AI — the on-device model first when it's installed, cloud AI otherwise. For handbook questions, load a handbook and every answer cites the page.
""".trim()

    private fun normalize(s: String): String =
        s.lowercase(Locale.US).replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()

    private fun tokens(s: String): List<String> =
        normalize(s).split(' ').filter { it.length >= 2 && it !in STOP_WORDS }

    private val STOP_WORDS = setOf(
        "the", "a", "an", "to", "of", "my", "on", "in", "for", "and", "is", "it", "task",
        "please", "that", "this", "with", "as", "done", "off", "from",
    )
}

package com.letscode.buddy.core

import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt

/**
 * What a participant asked Buddy-the-agent to do, in plain language.
 * Pure Kotlin (no Android imports) so the parser can be unit tested exhaustively.
 */
sealed interface AgentIntent {
    data class AddReminder(val title: String, val at: Long, val repeatDaily: Boolean = false) : AgentIntent
    data class AddBreak(val at: Long) : AgentIntent
    data class BreakTimer(val minutes: Int) : AgentIntent
    data class RecurringBreaks(val everyMinutes: Int, val count: Int) : AgentIntent
    data class StartFocus(val workMinutes: Int, val breakMinutes: Int) : AgentIntent
    data class AddTask(val title: String) : AgentIntent
    data class CompleteTask(val query: String) : AgentIntent
    data class CancelReminders(val scope: CancelScope) : AgentIntent
    data class Clarify(val question: String) : AgentIntent
    data object AutoPlan : AgentIntent
    data object CancelPlan : AgentIntent
    data object ListSchedule : AgentIntent
    data object ListTasks : AgentIntent
    data object Status : AgentIntent
    data object WhatNow : AgentIntent
    data object Help : AgentIntent

    enum class CancelScope { NEXT, ALL_REMINDERS, TIMERS }
}

/**
 * Deterministic natural-language command parser for Buddy Agent. It recognises reminders,
 * alarms, breaks, focus sessions, checklist tasks, hackathon autopilot requests, schedule
 * questions and countdown questions. Anything it doesn't recognise returns `null` so the
 * caller can fall back to handbook Q&A.
 */
object AgentParser {
    private const val MIN_AHEAD_MS = 4_000L

    fun parse(raw: String, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): AgentIntent? {
        val original = raw.trim().replace('\u2019', '\'').replace('\u2018', '\'').replace(Regex("\\s+"), " ")
        if (original.isEmpty()) return null
        val low = original.lowercase(Locale.US)
        val plain = low.trimEnd('?', '!', '.', '\u2026').trim()

        // 1) Help / capability questions.
        if (HELP.matches(plain)) return AgentIntent.Help
        if (WHAT_NOW_RES.matches(plain)) return AgentIntent.WhatNow

        // 2) Read-only list & status questions (allowed to look like questions).
        if (LIST_SCHEDULE_RES.any { it.matches(plain) }) return AgentIntent.ListSchedule
        if (LIST_TASKS_RES.any { it.matches(plain) }) return AgentIntent.ListTasks
        if (STATUS_RES.any { it.containsMatchIn(low) }) return AgentIntent.Status

        // Everything below is a command, never a handbook question.
        if (QUESTION_START.containsMatchIn(low)) return null

        // 3) Checklist tasks.
        addTaskTitle(original)?.let { return AgentIntent.AddTask(it) }
        completeTaskQuery(original)?.let { return AgentIntent.CompleteTask(it) }

        // 4) Cancel / clear / turn off.
        if (CANCEL_VERB.containsMatchIn(low) && CANCEL_TARGET.containsMatchIn(low)) {
            return parseCancel(low)
        }

        // 5) Hackathon autopilot ("plan my hackathon", "schedule breaks and meals").
        if (isAutoPlan(low)) return AgentIntent.AutoPlan

        // 6) Focus / pomodoro sessions.
        parseFocus(original, low)?.let { return it }

        // 7) Breaks.
        parseBreak(original, low, now, zone)?.let { return it }

        // 8) Reminders / alarms / wake-ups / call-me requests.
        parseReminder(original, low, now, zone)?.let { return it }

        return null
    }

    // ------------------------------------------------------------------ regexes: classification

    private val HELP = Regex(
        """^(?:help|help\s+me|what\s+can\s+you\s+do(?:\s+for\s+me)?|what\s+do\s+you\s+do|what\s+all\s+can\s+you\s+do|commands|what\s+commands(?:\s+do\s+you\s+have)?|how\s+do\s+i\s+use\s+you|how\s+does\s+this\s+work|what\s+can\s+i\s+(?:ask|say)(?:\s+you)?|capabilities|features|what\s+are\s+your\s+features|show\s+(?:me\s+)?(?:your\s+)?commands)$""",
    )

    private val QUESTION_START = Regex(
        """^(?:what|whats|how|when|where|why|who|whom|whose|which|is|are|am|does|did|do\s+(?:i|we|you\s+have)|should|could\s+i|can\s+i|would\s+i|have\s+i|has\s+it|tell\s+me|explain|describe)\b""",
    )

    private val LIST_SCHEDULE_RES = listOf(
        Regex("""^(?:what(?:'s|s|\s+is)?\s+next|next\s+up|what(?:'s|s|\s+is)\s+up\s+next|what(?:'s|s|\s+is)\s+the\s+next\s+(?:call|reminder|alarm|ring|thing))$"""),
        Regex("""^(?:(?:show|list|tell|read|give|see)\s+)?(?:me\s+)?(?:my\s+|the\s+)?(?:upcoming\s+|next\s+|scheduled\s+)?(?:schedule|reminders?|alarms?|calls?|plan|agenda)(?:\s+(?:list|please|for\s+today|today|now))?$"""),
        Regex("""^(?:what(?:'s|s|\s+is|\s+are)?\s+(?:on\s+)?my\s+(?:schedule|agenda|plan|reminders?|alarms?)|what\s+do\s+i\s+have\s+(?:next|coming\s+up|scheduled|planned|on)|what(?:'s|s|\s+is)\s+coming\s+up|when(?:'s|s|\s+is)\s+my\s+next\s+(?:call|reminder|alarm|ring)|what(?:'s|s|\s+is)\s+my\s+next\s+(?:call|reminder|alarm))$"""),
    )

    private val WHAT_NOW_RES = Regex(
        """^(?:what\s+should\s+i\s+do(?:\s+(?:now|next))?|what\s+do\s+i\s+do(?:\s+now|\s+next)?|what'?s\s+(?:my\s+)?next\s+(?:best\s+)?(?:move|step|action)|next\s+best\s+action|what\s+now|what\s+do\s+i\s+focus\s+on(?:\s+next)?|give\s+me\s+(?:my\s+)?next\s+(?:step|action)|coach\s+me|what\s+would\s+you\s+do(?:\s+now)?)$""",
    )

    private val LIST_TASKS_RES = listOf(
        Regex("""^(?:(?:what(?:'s|s|\s+is|\s+are)?|show|list|see|view|open|read|tell)\s+)?(?:me\s+)?(?:all\s+)?(?:of\s+)?(?:my\s+|the\s+)?(?:open\s+|remaining\s+|pending\s+|current\s+)?(?:tasks?|todos?|to-dos?|to\s+dos?|checklist(?:\s+items?)?|action\s+items?)(?:\s+list|\s+items)?(?:\s+(?:please|now|right\s+now))?$"""),
        Regex("""^(?:what(?:'s|s|\s+is|\s+are)?\s+on\s+my\s+(?:checklist|todo\s+list|to-?do\s+list|task\s+list|list)|what\s+do\s+i\s+(?:have|need)\s+to\s+(?:do|finish|get\s+done)(?:\s+(?:today|now|next))?|what(?:'s|s|\s+is)\s+left\s+(?:on\s+my\s+|to\s+do|for\s+me\s+to\s+do)?(?:\s*(?:checklist|to-?do\s+list|task\s+list|today|now))?)$"""),
    )

    private val STATUS_RES = listOf(
        Regex("""\bhow\s+(?:much|many)\s+(?:time|hours?|minutes?|days?|seconds?)\b"""),
        Regex("""\b(?:how\s+long\s+(?:until|till)\s+(?:the\s+)?(?:deadline|submission|kickoff|start|end|finish|hackathon)|how\s+long\s+(?:to\s+go|left)|how\s+long\s+do\s+i\s+have|time\s+(?:left|remaining))\b"""),
        Regex("""\b(?:how\s+long\s+(?:until|till)\s+(?:the\s+)?(?:deadline|submission|kickoff|start|end|finish))\b"""),
        Regex("""\bcountdown\b"""),
        Regex("""\bwhen(?:\s+is|\s+does|'s|s)\s+(?:the\s+)?(?:submission\s+deadline|deadline|kickoff|hackathon\s+(?:start|begin|starts|begins|kick\s*off)|submission\s+(?:close|closes|portal\s+close[s]?)|portal\s+closes?)\b"""),
        Regex("""\bwhat(?:'s|\s+is)\s+the\s+(?:submission\s+)?(?:deadline|kickoff\s+time|start\s+time)\b"""),
        Regex("""\bwhen\s+is\s+the\s+submission\b"""),
    )

    private val CANCEL_VERB = Regex("""\b(?:cancel|delete|remove|clear|drop|scrap|ditch|stop|turn\s+off|switch\s+off|disable|kill)\b""")
    private val CANCEL_TARGET = Regex("""\b(?:reminders?|alarms?|calls?|timers?|schedules?|scheduled|plans?|autopilot|auto[- ]?plan|focus|breaks?|everything|events?)\b""")

    private val AUTOPLAN_VERB = Regex("""\b(?:plan|rebuild|re-?plan|re-?schedule|schedule|auto[- ]?plan|autoplan|auto[- ]?schedule|set\s+up|setup|organi[sz]e|arrange|build|create|make)\b""")
    private val AUTOPLAN_NOUN = Regex("""\b(?:hackathon|event|sprint|weekend|timeline|autopilot|auto[- ]?plan|autoplan|everything|the\s+day|my\s+day|full\s+plan|whole\s+plan|day\s+plan|breaks?\s*(?:,|and|&)\s*meals?|meals?\s*(?:,|and|&)\s*breaks?)\b""")

    private val FOCUS_START = Regex(
        """^(?:(?:hey|hi|ok(?:ay)?)\s+)?(?:buddy[,\s]+)?(?:please\s+)?(?:can\s+you\s+|could\s+you\s+|would\s+you\s+)?(?:start|begin|do|run|launch|kick\s+off|initiate|give\s+me|set\s+up|let'?s|lets|focus|pomodoro|deep\s+work)\b""",
    )
    private val FOCUS_NOUN = Regex("""\b(?:focus\s+(?:session|mode|timer|block)|pomodoro|deep\s+work)\b""")

    private val BREAK_CUE = Regex(
        """\b(?:take|taking|need|needs|want|wanna|schedule|add|set|remind(?:\s+me)?|give(?:\s+me)?|plan|start|time\s+for|have|grab|book)\b[^.!?]{0,30}\bbreaks?\b|\bbreaks?\s+(?:in|at|after|every)\b|\bbreak\s+time\b|\b(?:quick|short|coffee|stretch|lunch|dinner|screen|water|rest|small|midnight|meal|snack|tea)\s+breaks?\b""",
        RegexOption.IGNORE_CASE,
    )
    private val EVERY_RE = Regex("""\bevery\s+""", RegexOption.IGNORE_CASE)
    private val BREAK_COUNT_RE = Regex("""\b(\d{1,2})\s*(?:times|x|breaks?)\b""", RegexOption.IGNORE_CASE)

    private val REMIND_CUE = Regex(
        """\b(?:remind|reminder|wake\s+me|wake\s+up|wakeup|alarm|notify\s+me|ping\s+me|call\s+me(?:\s+back)?|timer)\b""",
        RegexOption.IGNORE_CASE,
    )

    private val ADD_TASK_RES = listOf(
        Regex("""^\s*(?:hey\s+buddy[,\s]+|buddy[,\s]+|please\s+|pls\s+)?(?:add|put|append)\s+(?:a\s+task\s+|this\s+|it\s+)?(?:to\s+|on\s+|onto\s+)?(?:my\s+|the\s+)?(?:hackathon\s+)?(?:checklist|todo\s*list|to-?do\s*list|task\s*list)\s*[:\-]?\s*(.+)$""", RegexOption.IGNORE_CASE),
        Regex("""^\s*(?:hey\s+buddy[,\s]+|buddy[,\s]+|please\s+|pls\s+)?(?:add|create|make|new)\s+(?:a\s+|an\s+|one\s+)?(?:task|todo|to-do|to\s+do|item)\s*(?:called|titled|named|to|:|-|\u2013)?\s*(.+)$""", RegexOption.IGNORE_CASE),
        Regex("""^\s*(?:hey\s+buddy[,\s]+|buddy[,\s]+|please\s+|pls\s+)?(?:add|put|append|stick)\s+(.+?)\s+(?:to|on|onto|in)\s+(?:my\s+|the\s+)?(?:hackathon\s+)?(?:checklist|todo\s*list|to-?do\s*list|task\s*list|to-?dos?|tasks|list)\b.*$""", RegexOption.IGNORE_CASE),
        Regex("""^\s*(?:hey\s+buddy[,\s]+|buddy[,\s]+|please\s+|pls\s+)?(?:todo|to-do|to\s+do|checklist|task)\s*[:\-]\s*(.+)$""", RegexOption.IGNORE_CASE),
        Regex("""^\s*(?:hey\s+buddy[,\s]+|buddy[,\s]+|please\s+|pls\s+)?(?:todo|to-do)\s+(?:add\s+)?(.+)$""", RegexOption.IGNORE_CASE),
    )

    private val COMPLETE_TASK_RES = listOf(
        Regex("""^\s*(?:hey\s+buddy[,\s]+|buddy[,\s]+|please\s+|pls\s+)?(?:mark|check|tick|cross)\s+off\s+(.+)$""", RegexOption.IGNORE_CASE),
        Regex("""^\s*(?:hey\s+buddy[,\s]+|buddy[,\s]+|please\s+|pls\s+)?(?:mark|check|tick|cross)\s+(.+?)\s+(?:as\s+|is\s+)?(?:done|complete|completed|finished|off)$""", RegexOption.IGNORE_CASE),
        Regex("""^\s*(?:hey\s+buddy[,\s]+|buddy[,\s]+|please\s+|pls\s+)?(?:mark\s+(?:as\s+)?done|mark\s+done)\s*[:\-]?\s*(.+)$""", RegexOption.IGNORE_CASE),
        Regex("""^\s*(?:hey\s+buddy[,\s]+|buddy[,\s]+|please\s+|pls\s+)?(?:complete|finish|close)\s+(?:the\s+)?(?:task\s+)?(.+)$""", RegexOption.IGNORE_CASE),
        Regex("""^\s*(?:hey\s+buddy[,\s]+|buddy[,\s]+|please\s+|pls\s+)?(?:done\s+with|i(?:'ve|\s+have)?\s+(?:finished|completed|done)|finished|completed)\s+(.+)$""", RegexOption.IGNORE_CASE),
    )

    // ------------------------------------------------------------------ regexes: time parsing

    private val REL_PREFIX = Regex("""\b(?:in|after)\s+""", RegexOption.IGNORE_CASE)

    private val DUR_TOKEN = Regex(
        """^\s*(\d+(?:\.\d+)?|an?|one|half(?:\s+an?)?|a\s+couple(?:\s+of)?)\s*(hours?|hrs?|hr|h|minutes?|mins?|min|m|seconds?|secs?|sec|s)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val UNIT_ONLY = Regex("""^\s*(hours?|hrs?|hr|h|minutes?|mins?|min|m)\b""", RegexOption.IGNORE_CASE)
    private val AND_HALF = Regex("""^\s*and\s+a\s+half\b""", RegexOption.IGNORE_CASE)
    private val CONJ = Regex("""^\s*,?\s*(?:and\s+)?""", RegexOption.IGNORE_CASE)
    private val DUR_ANY = Regex(
        """(?<![\w.])(\d+(?:\.\d+)?|an?|one|half(?:\s+an?)?|a\s+couple(?:\s+of)?)\s*[- ]?\s*(hours?|hrs?|hr|h|minutes?|mins?|min|m|seconds?|secs?|sec|s)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val FROM_NOW = Regex("""^\s+from\s+now\b""", RegexOption.IGNORE_CASE)
    private val DAY_WORD_REPEAT = Regex("""\b(?:every\s*day|everyday|daily|each\s+day)\b""", RegexOption.IGNORE_CASE)

    private val NOON_RE = Regex("""\b(?:at\s+|by\s+|around\s+)?(noon|midday|midnight)\b""", RegexOption.IGNORE_CASE)
    private val CLOCK_AT = Regex(
        """\b(?:at|by|around|before)\s+(\d{1,2})(?:[:.](\d{2}))?(?:\s*o'?clock)?\s*(a\.?m\.?|p\.?m\.?)?\b(?!\s*(?:min|mins|minute|minutes|hours?|hrs?|hr|h|secs?|seconds?|s)\b)""",
        RegexOption.IGNORE_CASE,
    )
    private val AMPM_RE = Regex("""\b(\d{1,2})(?::(\d{2}))?\s*(a\.?m\.?|p\.?m\.?)\b""", RegexOption.IGNORE_CASE)
    private val COLON_RE = Regex("""\b(\d{1,2}):(\d{2})\b""")

    private val TOMORROW_RE = Regex("""\btomorrow\b""", RegexOption.IGNORE_CASE)
    private val TONIGHT_RE = Regex("""\btonight\b""", RegexOption.IGNORE_CASE)

    // ------------------------------------------------------------------ regexes: title cleanup

    private val TITLE_PREFIXES = listOf(
        Regex("""^(?:hey|hi|hello|ok|okay|yo)[\s,]+(?:buddy|there)[\s,:]+""", RegexOption.IGNORE_CASE),
        Regex("""^buddy[\s,:]+""", RegexOption.IGNORE_CASE),
        Regex("""^(?:can|could|would|will)\s+you\s+(?:please\s+)?(?:to\s+)?""", RegexOption.IGNORE_CASE),
        Regex("""^(?:please|pls|kindly)[\s,]+""", RegexOption.IGNORE_CASE),
        Regex("""^(?:set|create|add|schedule|make)\s+(?:me\s+)?(?:up\s+)?(?:an?\s+)?(?:new\s+)?(?:reminder|alarm|timer|call)\b[\s,:]*""", RegexOption.IGNORE_CASE),
        Regex("""^schedule\s+(?:a\s+|an\s+)?(?:reminder|alarm|call)\b[\s,:]*""", RegexOption.IGNORE_CASE),
        Regex("""^(?:remind|reminding)\s+(?:me|us)\b[\s,:]*""", RegexOption.IGNORE_CASE),
        Regex("""^remind\b[\s,:]*""", RegexOption.IGNORE_CASE),
        Regex("""^wake\s+me(?:\s+up)?\b[\s,:]*""", RegexOption.IGNORE_CASE),
        Regex("""^wakeup\b[\s,:]*""", RegexOption.IGNORE_CASE),
        Regex("""^wake\s+up\b[\s,:]*""", RegexOption.IGNORE_CASE),
        Regex("""^notify\s+me\b[\s,:]*""", RegexOption.IGNORE_CASE),
        Regex("""^ping\s+me\b[\s,:]*""", RegexOption.IGNORE_CASE),
        Regex("""^call\s+me(?:\s+back)?\b[\s,:]*""", RegexOption.IGNORE_CASE),
        Regex("""^(?:set\s+)?(?:a\s+)?timer\b[\s,:]*""", RegexOption.IGNORE_CASE),
        Regex("""^(?:for|to|about|that|saying|and\s+say|so\s+that|so)\b[\s,:]*""", RegexOption.IGNORE_CASE),
        Regex("""^(?:tomorrow|today|tonight)\b[\s,:]*""", RegexOption.IGNORE_CASE),
        Regex("""^this\s+(?:morning|afternoon|evening)\b[\s,:]*""", RegexOption.IGNORE_CASE),
        Regex("""^(?:in\s+the\s+)?(?:morning|afternoon|evening|night)\b[\s,:]*""", RegexOption.IGNORE_CASE),
        Regex("""^(?:i|we)\s+(?:need|have|got|must|should|wanna|want)\s+to\b[\s,:]*""", RegexOption.IGNORE_CASE),
        Regex("""^(?:need|have|got)\s+to\b[\s,:]*""", RegexOption.IGNORE_CASE),
        Regex("""^(?:i|we)\s+am\s+""", RegexOption.IGNORE_CASE),
        Regex("""^(?:every\s*day|everyday|daily|each\s+day)\b[\s,:]*""", RegexOption.IGNORE_CASE),
        Regex("""^(?:to|for)\b[\s,:]*""", RegexOption.IGNORE_CASE),
    )

    private val TITLE_SUFFIXES = listOf(
        Regex("""[\s,]+\b(?:please|pls|for\s+me|buddy|ok(?:ay)?|thanks|thank\s+you|asap)\b[\s.!?]*$""", RegexOption.IGNORE_CASE),
    )

    // ------------------------------------------------------------------ tasks

    private fun addTaskTitle(original: String): String? {
        for (re in ADD_TASK_RES) {
            val m = re.find(original) ?: continue
            val title = cleanTaskTitle(m.groupValues[1]) ?: continue
            return title
        }
        return null
    }

    private fun cleanTaskTitle(raw: String): String? {
        var s = raw.trim().trim('"', '\'', '\u201c', '\u201d', '\u2018', '\u2019', ' ', ',', '.', ';', ':', '-', '\u2013', '\u2014')
        s = s.replace(Regex("""(?i)\s+(?:to|on|into)\s+(?:my|the)\s+(?:checklist|todo\s*list|to-?do\s*list|task\s*list|list).*$"""), "")
        s = s.replace(Regex("""(?i)\s+(?:please|for\s+me|right\s+now|now|asap)\s*$"""), "")
        s = s.replace(Regex("""(?i)^(?:a\s+task\s+to|to)\s+"""), "")
        s = s.replace(Regex("""\s+"""), " ").trim().trimEnd('.', '!', ',', ';', ':')
        if (s.length < 2) return null
        return s.replaceFirstChar { it.titlecase(Locale.US) }.take(90)
    }

    private fun completeTaskQuery(original: String): String? {
        for (re in COMPLETE_TASK_RES) {
            val m = re.find(original) ?: continue
            var q = m.groupValues[1].trim().trim('"', '\'', '\u201c', '\u201d', ' ', ',', '.', ';', ':', '-')
            q = q.replace(Regex("""(?i)^(?:the\s+)?task\s+"""), "")
            q = q.replace(Regex("""(?i)\s+(?:off|please|for\s+me)\s*$"""), "").trim()
            if (q.length >= 2) return q.take(80)
        }
        return null
    }

    // ------------------------------------------------------------------ cancel / autopilot

    private fun parseCancel(low: String): AgentIntent {
        val hasTaskWords = Regex("""\b(?:reminders?|alarms?|calls?|timers?|schedules?)\b""").containsMatchIn(low)
        if (Regex("""\b(?:plan|plans|autopilot|auto[- ]?plan)\b""").containsMatchIn(low) && !hasTaskWords) {
            return AgentIntent.CancelPlan
        }
        if (Regex("""\b(?:focus|breaks?)\b""").containsMatchIn(low) && !Regex("""\b(?:reminders?|alarms?)\b""").containsMatchIn(low)) {
            return AgentIntent.CancelReminders(AgentIntent.CancelScope.TIMERS)
        }
        if (Regex("""\b(?:next|latest|last|upcoming)\b""").containsMatchIn(low)) {
            return AgentIntent.CancelReminders(AgentIntent.CancelScope.NEXT)
        }
        if (Regex("""\b(?:all|everything|every)\b""").containsMatchIn(low)) {
            return AgentIntent.CancelReminders(AgentIntent.CancelScope.ALL_REMINDERS)
        }
        val plural = Regex("""\b(?:reminders|alarms|calls|timers|schedules)\b""").containsMatchIn(low)
        if (plural || Regex("""\bschedule\b""").containsMatchIn(low)) {
            return AgentIntent.CancelReminders(AgentIntent.CancelScope.ALL_REMINDERS)
        }
        return AgentIntent.CancelReminders(AgentIntent.CancelScope.NEXT)
    }

    private fun isAutoPlan(low: String): Boolean {
        if (Regex("""^(?:auto[- ]?plan|autopilot|auto[- ]?schedule)\s*(?:please|now|my\s+hackathon)?$""").matches(low)) return true
        if (Regex("""\bevery\s+""").containsMatchIn(low)) return false
        if (Regex("""\b(?:breaks?|meals?)\b""").containsMatchIn(low) && Regex("""\b(?:every|in|at|after)\b""").containsMatchIn(low)) return false
        return AUTOPLAN_VERB.containsMatchIn(low) && AUTOPLAN_NOUN.containsMatchIn(low)
    }

    // ------------------------------------------------------------------ focus / breaks / reminders

    private fun parseFocus(original: String, low: String): AgentIntent? {
        if (!FOCUS_START.containsMatchIn(low) && !FOCUS_NOUN.containsMatchIn(low)) return null
        val durs = durationMatches(original)
        var work: Int? = null
        var brk: Int? = null
        for (d in durs) {
            val after = original.substring(d.range.first, (d.range.last + 22).coerceAtMost(original.length)).lowercase(Locale.US)
            val before = original.substring((d.range.first - 18).coerceAtLeast(0), d.range.first).lowercase(Locale.US)
            val isBreak = after.contains("break") || after.contains("off") ||
                Regex("""\bbreak\s*(?:for|of)?\s*$""").containsMatchIn(before)
            if (isBreak && brk == null) {
                brk = d.minutes
            } else if (!isBreak && work == null) {
                work = d.minutes
            }
        }
        val pomodoro = low.contains("pomodoro")
        val w = (work ?: if (pomodoro) 25 else 50).coerceIn(5, 180)
        val b = (brk ?: if (pomodoro) 5 else 10).coerceIn(1, 60)
        return AgentIntent.StartFocus(w, b)
    }

    private fun parseBreak(original: String, low: String, now: Long, zone: ZoneId): AgentIntent? {
        if (!BREAK_CUE.containsMatchIn(low)) return null
        val every = EVERY_RE.find(low)
        if (every != null) {
            val parsed = parseDurationAt(original.lowercase(Locale.US), every.range.last + 1, allowBareUnit = true) ?: return null
            val mins = (parsed.first / 60_000.0).roundToInt().coerceIn(5, 720)
            val count = BREAK_COUNT_RE.find(low)?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(1, 10) ?: 6
            return AgentIntent.RecurringBreaks(mins, count)
        }
        val hit = parseTimeHit(original, now, zone)
        if (hit != null) return AgentIntent.AddBreak(hit.at)
        // "take a 10-minute break" → a countdown back to work.
        val durations = durationMatches(original)
        val breakDur = durations.firstOrNull { d ->
            val after = original.substring(d.range.first, (d.range.last + 22).coerceAtMost(original.length)).lowercase(Locale.US)
            val before = original.substring((d.range.first - 18).coerceAtLeast(0), d.range.first).lowercase(Locale.US)
            after.contains("break") || after.contains("off") || Regex("""\bbreak\s*(?:for|of)?\s*$""").containsMatchIn(before)
        }
        return AgentIntent.BreakTimer((breakDur?.minutes ?: 10).coerceIn(1, 180))
    }

    private fun parseReminder(original: String, low: String, now: Long, zone: ZoneId): AgentIntent? {
        if (!REMIND_CUE.containsMatchIn(low)) return null
        val hit = parseTimeHit(original, now, zone)
            ?: return AgentIntent.Clarify("Sure — when should I remind you? Try “remind me in 20 minutes to stretch” or “remind me at 4:30 pm to push code”.")
        if (hit.at < now + MIN_AHEAD_MS) {
            return AgentIntent.Clarify("That moment has already passed. Give me a future time, like “in 10 minutes” or “at 6 pm”.")
        }
        val title = extractReminderTitle(original, hit).ifBlank { defaultReminderTitle(original) }
        return AgentIntent.AddReminder(title = title, at = hit.at, repeatDaily = hit.repeatDaily)
    }

    private fun defaultReminderTitle(original: String): String {
        val l = original.lowercase(Locale.US)
        return when {
            l.contains("wake") -> "Wake up"
            Regex("""\bcall\s+me\b""").containsMatchIn(l) -> "Buddy check-in"
            Regex("""\balarm\b""").containsMatchIn(l) -> "Alarm"
            Regex("""\btimer\b""").containsMatchIn(l) -> "Timer"
            else -> "Reminder"
        }
    }

    private fun extractReminderTitle(original: String, hit: TimeHit): String {
        val withoutSpan = (original.substring(0, hit.start.coerceIn(0, original.length)) + " " +
            original.substring(hit.end.coerceIn(0, original.length))).replace(Regex("\\s+"), " ").trim()
        return cleanTitle(withoutSpan)
    }

    private fun cleanTitle(input: String): String {
        var s = input.replace(Regex("\\s+"), " ").trim()
        var changed = true
        var guard = 0
        while (changed && guard++ < 14) {
            changed = false
            for (re in TITLE_PREFIXES) {
                val m = re.find(s) ?: continue
                if (m.range.first == 0) {
                    val next = s.substring(m.range.last + 1).trimStart(' ', ',', ':', '-', '\u2013', '\u2014', ';')
                    if (next != s) {
                        s = next
                        changed = true
                    }
                }
            }
            val trimmed = s.trim(' ', ',', '.', ':', ';', '-', '\u2013', '\u2014', '!', '?')
            if (trimmed != s) {
                s = trimmed
                changed = true
            }
        }
        guard = 0
        while (guard++ < 4) {
            var removed = false
            for (re in TITLE_SUFFIXES) {
                val m = re.find(s) ?: continue
                if (m.range.last == s.length - 1) {
                    s = s.substring(0, m.range.first).trimEnd(' ', ',', '-', '\u2013', '\u2014')
                    removed = true
                }
            }
            if (!removed) break
        }
        s = s.trim().trim('.', '!', '?', ',', ';', ':')
        if (s.isEmpty()) return ""
        if (s.none { it.isLetterOrDigit() }) return ""
        return s.replaceFirstChar { it.titlecase(Locale.US) }.take(64)
    }

    // ------------------------------------------------------------------ time parsing

    private data class TimeHit(val at: Long, val start: Int, val end: Int, val repeatDaily: Boolean)
    private data class DurMatch(val minutes: Int, val range: IntRange)

    private fun parseTimeHit(original: String, now: Long, zone: ZoneId): TimeHit? =
        findRelative(original, now) ?: findClock(original, now, zone)

    private fun findRelative(original: String, now: Long): TimeHit? {
        for (m in REL_PREFIX.findAll(original)) {
            val parsed = parseDurationAt(original, m.range.last + 1) ?: continue
            var end = parsed.second
            val tail = FROM_NOW.find(original.substring(end))
            if (tail != null) end += tail.range.last + 1
            return TimeHit(now + parsed.first, m.range.first, end, DAY_WORD_REPEAT.containsMatchIn(original))
        }
        // "30 minutes from now"
        for (m in DUR_ANY.findAll(original)) {
            val after = original.substring(m.range.last + 1)
            val fromNow = FROM_NOW.find(after) ?: continue
            val ms = durMillis(m.groupValues[1], m.groupValues[2]) ?: continue
            return TimeHit(now + ms, m.range.first, m.range.last + 1 + fromNow.range.last + 1, DAY_WORD_REPEAT.containsMatchIn(original))
        }
        return null
    }

    private fun findClock(original: String, now: Long, zone: ZoneId): TimeHit? {
        val repeat = DAY_WORD_REPEAT.containsMatchIn(original)
        // noon / midday / midnight
        NOON_RE.find(original)?.let { m ->
            val word = m.groupValues[1].lowercase(Locale.US)
            val ap = if (word == "midnight") "am" else "pm"
            resolveClock(12, 0, ap, original, now, zone)?.let { at ->
                return TimeHit(at, m.range.first, m.range.last + 1, repeat)
            }
        }
        // "at 5", "at 5:30 pm", "by 18:00", "around 7 o'clock"
        for (m in CLOCK_AT.findAll(original)) {
            val h = m.groupValues[1].toIntOrNull() ?: continue
            val mi = m.groupValues[2].toIntOrNull() ?: 0
            val ap = m.groupValues[3].ifBlank { null }
            val at = resolveClock(h, mi, ap, original, now, zone) ?: continue
            return TimeHit(at, m.range.first, m.range.last + 1, repeat)
        }
        // "5pm", "5:30 am"
        AMPM_RE.find(original)?.let { m ->
            val h = m.groupValues[1].toIntOrNull()
            val mi = m.groupValues[2].toIntOrNull() ?: 0
            if (h != null) {
                resolveClock(h, mi, m.groupValues[3], original, now, zone)?.let { at ->
                    return TimeHit(at, m.range.first, m.range.last + 1, repeat)
                }
            }
        }
        // "18:30"
        COLON_RE.find(original)?.let { m ->
            val h = m.groupValues[1].toIntOrNull()
            val mi = m.groupValues[2].toIntOrNull()
            if (h != null && mi != null) {
                resolveClock(h, mi, null, original, now, zone)?.let { at ->
                    return TimeHit(at, m.range.first, m.range.last + 1, repeat)
                }
            }
        }
        // Bare day words: "remind me tomorrow", "call me tonight".
        TOMORROW_RE.find(original)?.let { m ->
            resolveClock(9, 0, "am", original, now, zone)?.let { at ->
                return TimeHit(at, m.range.first, m.range.last + 1, repeat)
            }
        }
        TONIGHT_RE.find(original)?.let { m ->
            resolveClock(9, 0, "pm", "night", now, zone)?.let { at ->
                return TimeHit(at, m.range.first, m.range.last + 1, repeat)
            }
        }
        return null
    }

    /**
     * Turn a wall-clock hour/minute into the next matching instant after [now]. Handles
     * explicit am/pm, 24-hour times, morning/afternoon/evening hints, "tomorrow" and the
     * ambiguous "at 9" case (nearest of 9am / 9pm).
     */
    private fun resolveClock(hourRaw: Int, minute: Int, ampm: String?, text: String, now: Long, zone: ZoneId): Long? {
        if (minute !in 0..59 || hourRaw !in 0..23) return null
        val explicit = ampm?.lowercase(Locale.US)?.replace(".", "")?.trim()?.ifBlank { null }
        if (explicit != null && hourRaw > 12) return null
        val low = text.lowercase(Locale.US)
        val morning = Regex("""\b(?:in\s+the\s+)?morning\b""").containsMatchIn(low)
        val afternoon = Regex("""\b(?:in\s+the\s+)?(?:afternoon|evening|night)\b""").containsMatchIn(low) || low.contains("tonight")
        val hours: List<Int> = when {
            explicit == "am" -> listOf(if (hourRaw == 12) 0 else hourRaw % 12)
            explicit == "pm" -> listOf(if (hourRaw == 12) 12 else (hourRaw % 12) + 12)
            hourRaw >= 13 -> listOf(hourRaw)
            morning && hourRaw == 12 -> listOf(0)
            morning && hourRaw in 1..11 -> listOf(hourRaw)
            afternoon && hourRaw == 12 -> listOf(12)
            afternoon && hourRaw in 1..11 -> listOf(hourRaw + 12)
            hourRaw == 12 -> listOf(12, 0)
            hourRaw == 0 -> listOf(0)
            else -> listOf(hourRaw, hourRaw + 12)
        }
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val base = if (TOMORROW_RE.containsMatchIn(low)) today.plusDays(1) else today
        val threshold = now + MIN_AHEAD_MS
        var best: Long? = null
        for (d in 0..8) {
            val day = base.plusDays(d.toLong())
            for (h in hours) {
                val at = day.atTime(h, minute).atZone(zone).toInstant().toEpochMilli()
                if (at > threshold && (best == null || at < best)) best = at
            }
        }
        return best
    }

    private fun durMillis(numRaw: String, unitRaw: String): Long? {
        val num = when (numRaw.trim().lowercase(Locale.US)) {
            "a", "an", "one" -> 1.0
            "half an", "half a", "half" -> 0.5
            "a couple of", "a couple" -> 2.0
            else -> numRaw.trim().toDoubleOrNull() ?: return null
        }
        if (num <= 0.0) return null
        val unit = unitRaw.lowercase(Locale.US)
        val msPer = when (unit.first()) {
            's' -> 1_000.0
            'm' -> 60_000.0
            'h' -> 3_600_000.0
            else -> return null
        }
        return (num * msPer).toLong()
    }

    /** Parses one or more duration tokens ("1 hour 30 mins", "an hour and a half") starting at [start]. */
    private fun parseDurationAt(text: String, start: Int, allowBareUnit: Boolean = false): Pair<Long, Int>? {
        var pos = start.coerceAtLeast(0)
        var end = pos
        var total = 0L
        var count = 0
        while (count < 6) {
            var seg = text.substring(pos)
            var skipped = 0
            if (count > 0) {
                val conj = CONJ.find(seg)
                if (conj != null && conj.range.first == 0) {
                    skipped = conj.range.last + 1
                    seg = seg.substring(skipped)
                }
            }
            val m = DUR_TOKEN.find(seg)?.takeIf { it.range.first == 0 }
            val ms: Long
            val consumed: Int
            if (m != null) {
                ms = durMillis(m.groupValues[1], m.groupValues[2]) ?: break
                consumed = m.range.last + 1
            } else if (allowBareUnit) {
                val u = UNIT_ONLY.find(seg)?.takeIf { it.range.first == 0 } ?: break
                ms = durMillis("one", u.groupValues[1]) ?: break
                consumed = u.range.last + 1
            } else {
                break
            }
            pos += skipped + consumed
            end = pos
            total += ms
            count++
            // "and a half" (e.g. "an hour and a half")
            val half = AND_HALF.find(text.substring(pos))?.takeIf { it.range.first == 0 }
            if (half != null) {
                total += ms / 2
                pos += half.range.last + 1
                end = pos
                break
            }
            // Look ahead: is another duration token coming?
            val probe = text.substring(pos)
            val afterConj = CONJ.find(probe)?.let { if (it.range.first == 0) probe.substring(it.range.last + 1) else probe } ?: probe
            val more = DUR_TOKEN.find(afterConj)?.takeIf { it.range.first == 0 } != null
            if (!more) break
        }
        if (count == 0 || total <= 0L) return null
        return total to end
    }

    /** All hour/minute durations anywhere in the text (used by focus/break timers). */
    private fun durationMatches(text: String): List<DurMatch> {
        val out = mutableListOf<DurMatch>()
        for (m in DUR_ANY.findAll(text)) {
            val unit = m.groupValues[2].lowercase(Locale.US)
            if (unit.startsWith("s")) continue
            val ms = durMillis(m.groupValues[1], unit) ?: continue
            val minutes = (ms / 60_000.0).roundToInt().coerceAtLeast(1)
            out += DurMatch(minutes, m.range)
        }
        return out
    }
}

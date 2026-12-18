package com.letscode.buddy.core

import com.letscode.buddy.data.AppSettings
import com.letscode.buddy.data.db.ScheduledCallEntity
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Calendar export: turns the armed schedule (kickoff, deadline warnings, autopilot checkpoints,
 * reminders and cloud calls) into a standard RFC 5545 .ics file that any phone calendar can
 * import. Pure Kotlin so it is unit tested.
 */
object IcsExporter {
    private val stamp = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'", Locale.US).withZone(ZoneOffset.UTC)

    fun fileName(now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): String {
        val date = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toString()
        return "letscode-schedule-$date.ics"
    }

    private fun esc(raw: String): String = raw
        .replace("\\", "\\\\")
        .replace("\r\n", "\\n")
        .replace("\n", "\\n")
        .replace("\r", "\\n")
        .replace(";", "\\;")
        .replace(",", "\\,")

    private fun fold(line: String): String {
        // RFC 5545 recommends lines <= 75 octets. Keep it simple: fold long ASCII-ish lines by chars.
        if (line.length <= 74) return line
        val out = StringBuilder()
        var i = 0
        while (i < line.length) {
            val end = minOf(i + 74, line.length)
            if (i > 0) out.append("\r\n ")
            out.append(line, i, end)
            i = end
        }
        return out.toString()
    }

    /** Builds an .ics document for every enabled call that has not already passed. */
    fun build(
        settings: AppSettings,
        schedules: List<ScheduledCallEntity>,
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val upcoming = schedules
            .filter { it.enabled && it.triggerAt > 0L && (it.triggerAt + 15 * 60_000L) > now }
            .sortedWith(compareBy<ScheduledCallEntity> { it.triggerAt }.thenBy { it.key })
        val calName = "${settings.eventName.ifBlank { HackNiteEvent.NAME }} · Let's Code"
        val sb = StringBuilder()
        sb.append("BEGIN:VCALENDAR\r\n")
        sb.append("VERSION:2.0\r\n")
        sb.append("PRODID:-//Let's Code//Hackathon Buddy//EN\r\n")
        sb.append("CALSCALE:GREGORIAN\r\n")
        sb.append("METHOD:PUBLISH\r\n")
        sb.append(fold("X-WR-CALNAME:" + esc(calName))).append("\r\n")
        sb.append("X-WR-TIMEZONE:").append(esc(zone.id)).append("\r\n")
        upcoming.forEachIndexed { idx, call ->
            val start = Instant.ofEpochMilli(call.triggerAt)
            val end = start.plusSeconds(if (call.reason == CallReason.CLOUD_MESSAGE.key) 10 * 60 else 15 * 60)
            sb.append("BEGIN:VEVENT\r\n")
            sb.append("UID:").append(esc(call.key.ifBlank { "call-${call.id}-$idx" })).append("-letscode@local\r\n")
            sb.append("DTSTAMP:").append(stamp.format(Instant.ofEpochMilli(now))).append("\r\n")
            sb.append("DTSTART:").append(stamp.format(start)).append("\r\n")
            sb.append("DTEND:").append(stamp.format(end)).append("\r\n")
            sb.append(fold("SUMMARY:" + esc(call.title.ifBlank { "Let's Code reminder" }))).append("\r\n")
            val desc = buildString {
                if (call.subtitle.isNotBlank()) append(call.subtitle)
                if (call.note.isNotBlank()) {
                    if (isNotEmpty()) append("\n")
                    append(call.note)
                }
                if (isNotEmpty()) append("\n")
                append("Times shown in your calendar's local zone. Official event times are in UTC.")
            }
            sb.append(fold("DESCRIPTION:" + esc(desc))).append("\r\n")
            sb.append("BEGIN:VALARM\r\n")
            sb.append("TRIGGER:-PT0M\r\n")
            sb.append("ACTION:DISPLAY\r\n")
            sb.append(fold("DESCRIPTION:" + esc(call.title.ifBlank { "Let's Code reminder" }))).append("\r\n")
            sb.append("END:VALARM\r\n")
            if (call.repeatDaily) {
                sb.append("RRULE:FREQ=DAILY\r\n")
            }
            sb.append("END:VEVENT\r\n")
        }
        sb.append("END:VCALENDAR\r\n")
        return sb.toString()
    }
}

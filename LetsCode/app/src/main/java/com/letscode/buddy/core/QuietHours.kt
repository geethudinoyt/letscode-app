package com.letscode.buddy.core

import com.letscode.buddy.data.AppSettings
import java.time.Instant
import java.time.ZoneId

/**
 * Quiet hours: non-urgent calls and notifications are suppressed while the participant sleeps
 * (event is online and attendees cross time zones). Kickoff, deadline warnings, scheduled
 * milestones, organizer calls and test calls always ring.
 */
object QuietHours {
    const val DEFAULT_START_MINUTE = 23 * 60
    const val DEFAULT_END_MINUTE = 7 * 60

    fun inWindow(now: Long, startMinute: Int, endMinute: Int, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        val start = startMinute.coerceIn(0, 1439)
        val end = endMinute.coerceIn(0, 1439)
        if (start == end) return false
        val minute = Instant.ofEpochMilli(now).atZone(zone).let { it.hour * 60 + it.minute }
        return if (start < end) minute in start until end else minute >= start || minute < end
    }

    /** Calls that may wake the participant (deadlines, kickoff, milestones, organizer calls, tests). */
    fun isProtected(reason: CallReason): Boolean = when (reason) {
        CallReason.EVENT_START,
        CallReason.DEADLINE_6H,
        CallReason.DEADLINE_2H,
        CallReason.DEADLINE_30M,
        CallReason.CLOUD_CALL,
        CallReason.MILESTONE,
        CallReason.TEST,
        CallReason.VOICE_ASK,
        -> true
        CallReason.DAILY_BRIEF,
        CallReason.CUSTOM,
        CallReason.AGENT,
        CallReason.BREAK,
        CallReason.FOCUS,
        CallReason.MEAL,
        CallReason.CLOUD_MESSAGE,
        -> false
    }

    fun shouldSuppress(reason: CallReason, now: Long, settings: AppSettings): Boolean {
        if (!settings.quietHoursEnabled) return false
        if (isProtected(reason)) return false
        val zone = TimeZones.zoneFor(settings.timezoneId)
        return inWindow(now, settings.quietStartMinute, settings.quietEndMinute, zone)
    }

    fun label(minuteOfDay: Int): String = formatMinute(minuteOfDay)

    fun formatMinute(minuteOfDay: Int): String {
        val m = minuteOfDay.coerceIn(0, 1439)
        val h = m / 60
        val min = m % 60
        val ampm = if (h < 12) "AM" else "PM"
        val h12 = if (h % 12 == 0) 12 else h % 12
        return String.format(java.util.Locale.US, "%d:%02d %s", h12, min, ampm)
    }
}

package com.letscode.buddy.core

import java.time.Instant
import java.time.ZoneId

/** Pure calendar math for scheduled calls. Kept Android-free so it can be unit tested. */
object ScheduleCalc {
    /** Next epoch millis at which the local wall clock hits [minuteOfDay]. */
    fun nextDailyOccurrence(minuteOfDay: Int, now: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
        val m = minuteOfDay.coerceIn(0, 24 * 60 - 1)
        val zdt = Instant.ofEpochMilli(now).atZone(zone)
        var candidate = zdt.withHour(m / 60).withMinute(m % 60).withSecond(0).withNano(0)
        if (!candidate.isAfter(zdt)) candidate = candidate.plusDays(1)
        return candidate.toInstant().toEpochMilli()
    }

    /** Advance a daily trigger to the next occurrence strictly after [now]. */
    fun advanceDaily(triggerAt: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
        var candidate = Instant.ofEpochMilli(triggerAt).atZone(zone).plusDays(1)
        var guard = 0
        while (candidate.toInstant().toEpochMilli() <= now && guard < 400) {
            candidate = candidate.plusDays(1)
            guard++
        }
        return candidate.toInstant().toEpochMilli()
    }
}

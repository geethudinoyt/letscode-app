package com.letscode.buddy.core

import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

data class Countdown(val days: Long, val hours: Long, val minutes: Long, val seconds: Long, val totalMillis: Long) {
    val finished: Boolean get() = totalMillis <= 0L
}

object TimeFmt {
    private val clockFmt = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
    private val dateFmt = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.US)
    private val dateTimeFmt = DateTimeFormatter.ofPattern("EEE, d MMM · h:mm a", Locale.US)
    private val dayFmt = DateTimeFormatter.ofPattern("EEEE", Locale.US)

    fun zdt(millis: Long, zone: ZoneId = RuntimePrefs.zone()): ZonedDateTime =
        Instant.ofEpochMilli(millis).atZone(zone)

    /** Effective time zone used everywhere times are shown or parsed (follows phone unless pinned). */
    fun zone(): ZoneId = RuntimePrefs.zone()

    fun formatClock(millis: Long, zone: ZoneId = RuntimePrefs.zone()): String = clockFmt.format(zdt(millis, zone))
    fun formatDate(millis: Long, zone: ZoneId = RuntimePrefs.zone()): String = dateFmt.format(zdt(millis, zone))
    fun formatDateTime(millis: Long, zone: ZoneId = RuntimePrefs.zone()): String = dateTimeFmt.format(zdt(millis, zone))
    fun formatWeekday(millis: Long, zone: ZoneId = RuntimePrefs.zone()): String = dayFmt.format(zdt(millis, zone))

    fun countdown(target: Long, now: Long): Countdown {
        val diff = target - now
        if (diff <= 0) return Countdown(0, 0, 0, 0, diff)
        val totalSec = diff / 1000
        return Countdown(
            days = totalSec / 86_400,
            hours = (totalSec % 86_400) / 3_600,
            minutes = (totalSec % 3_600) / 60,
            seconds = totalSec % 60,
            totalMillis = diff,
        )
    }

    /** Human-friendly relative time, e.g. "in 2h 14m", "in 3d 4h", "now", "2h ago". */
    fun relative(millis: Long, now: Long = System.currentTimeMillis()): String {
        val diff = millis - now
        if (diff >= 0 && diff < 60_000) return "now"
        if (diff < 0 && diff > -60_000) return "just now"
        val mins = abs(diff) / 60_000
        val core = when {
            mins < 60 -> "${mins}m"
            mins < 60 * 24 -> {
                val h = mins / 60
                val m = mins % 60
                "${h}h${if (m > 0) " ${m}m" else ""}"
            }
            else -> {
                val d = mins / (60 * 24)
                val h = (mins % (60 * 24)) / 60
                "${d}d${if (h > 0) " ${h}h" else ""}"
            }
        }
        return if (diff >= 0) "in $core" else "$core ago"
    }

    fun duration(seconds: Int): String {
        val s = seconds.coerceAtLeast(0)
        return String.format(Locale.US, "%02d:%02d", s / 60, s % 60)
    }

    fun greeting(now: Long = System.currentTimeMillis()): String {
        val h = zdt(now).hour
        return when {
            h in 5..11 -> "Good morning"
            h in 12..16 -> "Good afternoon"
            h in 17..21 -> "Good evening"
            else -> "Burning the midnight oil"
        }
    }

    /** Material3 DatePicker works in UTC-midnight millis; convert a local instant to that. */
    fun toPickerDate(localMillis: Long): Long {
        val date = zdt(localMillis).toLocalDate()
        return date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    }

    /** Combine a UTC-midnight DatePicker value with local hour/minute. */
    fun fromPickerDateTime(pickerDateUtcMillis: Long, hour: Int, minute: Int): Long {
        val date = Instant.ofEpochMilli(pickerDateUtcMillis).atZone(ZoneOffset.UTC).toLocalDate()
        return date.atTime(hour, minute, 0, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }

    fun endOfDay(millis: Long): Long {
        return zdt(millis).toLocalDate().atTime(23, 59, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }

    fun startOfDay(millis: Long): Long {
        return zdt(millis).toLocalDate().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }
}

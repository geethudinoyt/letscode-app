package com.letscode.buddy.core

import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale

/**
 * Time-zone helpers for a global, remote hackathon. A participant can either follow the phone's
 * current time zone (the default when [com.letscode.buddy.data.AppSettings.timezoneId] is blank)
 * or pin the event's time zone so wall-clock plans (breaks, meals, morning briefs) stay aligned
 * with the organizers while travelling.
 */
object TimeZones {
    /** Common event time zones shown first in the picker. */
    val COMMON: List<String> = listOf(
        "UTC",
        "Asia/Kolkata",
        "Asia/Colombo",
        "Asia/Dhaka",
        "Asia/Karachi",
        "Asia/Kathmandu",
        "Asia/Dubai",
        "Asia/Singapore",
        "Asia/Tokyo",
        "Asia/Shanghai",
        "Europe/London",
        "Europe/Berlin",
        "Europe/Paris",
        "Europe/Moscow",
        "Africa/Lagos",
        "Africa/Nairobi",
        "America/New_York",
        "America/Chicago",
        "America/Denver",
        "America/Los_Angeles",
        "America/Sao_Paulo",
        "Australia/Sydney",
        "Pacific/Auckland",
        "Pacific/Honolulu",
    )

    fun isValidZone(id: String): Boolean {
        val clean = id.trim()
        if (clean.isEmpty()) return false
        return runCatching { ZoneId.of(clean) }.isSuccess
    }

    /** Resolve a stored time-zone id; blank or invalid falls back to the phone's zone. */
    fun zoneFor(id: String?, deviceZone: ZoneId = ZoneId.systemDefault()): ZoneId {
        val clean = id?.trim().orEmpty()
        if (clean.isEmpty()) return deviceZone
        return runCatching { ZoneId.of(clean) }.getOrDefault(deviceZone)
    }

    fun idFor(id: String?, deviceZone: ZoneId = ZoneId.systemDefault()): String =
        zoneFor(id, deviceZone).id

    /** Canonical stored value: blank stays blank ("follow phone"), invalid becomes blank. */
    fun sanitize(id: String?): String {
        val clean = id?.trim().orEmpty()
        return if (clean.isNotEmpty() && isValidZone(clean)) ZoneId.of(clean).id else ""
    }

    /** "UTC+05:30", "UTC-04:00" or "UTC". */
    fun offsetLabel(zone: ZoneId, at: Long = System.currentTimeMillis()): String {
        val offset: ZoneOffset = zone.rules.getOffset(Instant.ofEpochMilli(at))
        val total = offset.totalSeconds
        if (total == 0) return "UTC"
        val sign = if (total < 0) "-" else "+"
        val abs = kotlin.math.abs(total)
        val h = abs / 3600
        val m = (abs % 3600) / 60
        return String.format(Locale.US, "UTC%s%02d:%02d", sign, h, m)
    }

    /** "Asia/Kolkata (UTC+05:30)" — readable label for cards and settings. */
    fun label(zone: ZoneId, at: Long = System.currentTimeMillis()): String =
        "${pretty(zone.id)} (${offsetLabel(zone, at)})"

    /** "Asia/Kolkata" stays readable; legacy Java aliases are mapped to their modern names. */
    fun pretty(id: String): String = when (id) {
        "Asia/Calcutta" -> "Asia/Kolkata"
        "Asia/Saigon" -> "Asia/Ho_Chi_Minh"
        "Asia/Katmandu" -> "Asia/Kathmandu"
        "America/Buenos_Aires" -> "America/Argentina/Buenos_Aires"
        else -> id.replace('_', ' ')
    }

    /** Short chip label: "IST" is unreliable; show city + offset e.g. "Kolkata · UTC+05:30". */
    fun shortLabel(zone: ZoneId, at: Long = System.currentTimeMillis()): String {
        val city = zone.id.substringAfterLast('/').replace('_', ' ')
        return if (zone.id == "UTC") "UTC" else "$city \u00b7 ${offsetLabel(zone, at)}"
    }

    /** All available zone ids, common ones first. */
    fun allZones(): List<String> {
        val available = runCatching { ZoneId.getAvailableZoneIds() }.getOrDefault(emptySet())
        val common = COMMON.filter { it == "UTC" || it in available }
        val rest = available.filter { it !in COMMON }.sorted()
        return common + rest
    }

    fun filterZones(query: String): List<String> {
        val q = query.trim().lowercase(Locale.US).replace('_', ' ').replace('/', ' ')
        if (q.isEmpty()) return allZones()
        return allZones().filter { id ->
            val label = id.lowercase(Locale.US).replace('_', ' ').replace('/', ' ')
            label.contains(q)
        }
    }
}

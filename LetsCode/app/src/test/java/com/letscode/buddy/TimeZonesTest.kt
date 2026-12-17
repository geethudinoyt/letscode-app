package com.letscode.buddy

import com.letscode.buddy.core.TimeZones
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class TimeZonesTest {
    private val dec = ZonedDateTime.of(2026, 12, 16, 12, 0, 0, 0, ZoneId.of("UTC")).toInstant().toEpochMilli()

    @Test
    fun offsetLabels() {
        assertEquals("UTC", TimeZones.offsetLabel(ZoneId.of("UTC"), dec))
        assertEquals("UTC+05:30", TimeZones.offsetLabel(ZoneId.of("Asia/Kolkata"), dec))
        assertEquals("UTC-05:00", TimeZones.offsetLabel(ZoneId.of("America/New_York"), dec))
        assertEquals("UTC+05:45", TimeZones.offsetLabel(ZoneId.of("Asia/Kathmandu"), dec))
        // Daylight saving: New York is UTC-4 in July.
        val jul = ZonedDateTime.of(2026, 7, 16, 12, 0, 0, 0, ZoneId.of("UTC")).toInstant().toEpochMilli()
        assertEquals("UTC-04:00", TimeZones.offsetLabel(ZoneId.of("America/New_York"), jul))
    }

    @Test
    fun sanitizeAndResolve() {
        assertEquals("", TimeZones.sanitize(""))
        assertEquals("", TimeZones.sanitize("   "))
        assertEquals("", TimeZones.sanitize("Not/AZone"))
        assertEquals("Asia/Kolkata", TimeZones.sanitize(" Asia/Kolkata "))
        val device = ZoneId.of("Europe/Berlin")
        assertEquals(device, TimeZones.zoneFor("", device))
        assertEquals(device, TimeZones.zoneFor("Bogus/Zone", device))
        assertEquals(ZoneId.of("Asia/Tokyo"), TimeZones.zoneFor("Asia/Tokyo", device))
        assertEquals("Europe/Berlin", TimeZones.idFor("", device))
    }

    @Test
    fun pickerSearchAndOrdering() {
        val all = TimeZones.allZones()
        assertTrue(all.size > 100)
        assertTrue(all.take(TimeZones.COMMON.size).contains("Asia/Kolkata"))
        assertTrue(all.contains("UTC"))
        assertTrue(TimeZones.filterZones("kolkata").contains("Asia/Kolkata"))
        assertTrue(TimeZones.filterZones("new york").contains("America/New_York"))
        assertEquals(all.size, TimeZones.filterZones("  ").size)
        assertTrue(TimeZones.filterZones("zzzz-no-such-zone").isEmpty())
    }

    @Test
    fun labelsAreReadable() {
        val zone = ZoneId.of("Asia/Kolkata")
        assertTrue(TimeZones.label(zone, dec).startsWith("Asia/Kolkata (UTC+05:30"))
        assertTrue(TimeZones.shortLabel(zone, dec).startsWith("Kolkata"))
        assertEquals("UTC", TimeZones.shortLabel(ZoneId.of("UTC"), dec))
    }
}

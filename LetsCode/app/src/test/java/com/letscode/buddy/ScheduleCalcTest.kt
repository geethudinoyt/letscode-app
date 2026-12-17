package com.letscode.buddy

import com.letscode.buddy.core.ScheduleCalc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class ScheduleCalcTest {
    private val zone = ZoneId.of("UTC")

    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int = 0): Long =
        ZonedDateTime.of(y, m, d, h, min, 0, 0, zone).toInstant().toEpochMilli()

    @Test
    fun nextOccurrenceLaterToday() {
        val now = at(2026, 12, 16, 7, 30)
        assertEquals(at(2026, 12, 16, 8, 0), ScheduleCalc.nextDailyOccurrence(8 * 60, now, zone))
    }

    @Test
    fun nextOccurrenceRollsToTomorrowWhenTimePassed() {
        val now = at(2026, 12, 16, 8, 0) // exactly at the minute -> strictly next
        assertEquals(at(2026, 12, 17, 8, 0), ScheduleCalc.nextDailyOccurrence(8 * 60, now, zone))
        val later = at(2026, 12, 16, 9, 15)
        assertEquals(at(2026, 12, 17, 8, 0), ScheduleCalc.nextDailyOccurrence(8 * 60, later, zone))
    }

    @Test
    fun nextOccurrenceHandlesMidnight() {
        val now = at(2026, 12, 16, 23, 59)
        assertEquals(at(2026, 12, 17, 0, 0), ScheduleCalc.nextDailyOccurrence(0, now, zone))
        val early = at(2026, 12, 16, 0, 1)
        assertEquals(at(2026, 12, 17, 0, 0), ScheduleCalc.nextDailyOccurrence(0, early, zone))
    }

    @Test
    fun nextOccurrenceClampsOutOfRangeMinutes() {
        val now = at(2026, 12, 16, 10, 0)
        assertEquals(at(2026, 12, 16, 23, 59), ScheduleCalc.nextDailyOccurrence(5000, now, zone))
        assertEquals(at(2026, 12, 17, 0, 0), ScheduleCalc.nextDailyOccurrence(-10, now, zone))
    }

    @Test
    fun advanceDailyMovesAStaleTriggerForward() {
        val fired = at(2026, 12, 16, 8, 0)
        val now = fired + 2_000 // receiver ran a couple seconds late
        val next = ScheduleCalc.advanceDaily(fired, now, zone)
        assertEquals(at(2026, 12, 17, 8, 0), next)
        assertTrue(next > now)
    }

    @Test
    fun advanceDailyIsStrictlyAfterNow() {
        val fired = at(2026, 12, 10, 8, 0)
        val now = at(2026, 12, 16, 7, 0)
        val next = ScheduleCalc.advanceDaily(fired, now, zone)
        // Trigger was in the past; advancing once would land on Dec 11 which is still <= now, so it must catch up.
        assertEquals(at(2026, 12, 16, 8, 0), next)
        assertTrue(next > now)
    }

    @Test
    fun advanceDailyKeepsFutureTriggerWhenCalledEarly() {
        val fired = at(2026, 12, 16, 8, 0)
        val now = at(2026, 12, 16, 7, 59)
        assertEquals(at(2026, 12, 17, 8, 0), ScheduleCalc.advanceDaily(fired, now, zone))
    }
}

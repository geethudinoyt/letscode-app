package com.letscode.buddy

import com.letscode.buddy.core.CallReason
import com.letscode.buddy.core.HackathonPlan
import com.letscode.buddy.core.TimeFmt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.abs

class HackathonPlanTest {
    private val zone = ZoneId.of("UTC")

    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int = 0): Long =
        ZonedDateTime.of(y, m, d, h, min, 0, 0, zone).toInstant().toEpochMilli()

    // Sample HackNite window: Fri 18 Dec 2026 18:00 → Sun 20 Dec 2026 09:00, planned Friday noon.
    private val startAt = at(2026, 12, 18, 18, 0)
    private val deadlineAt = at(2026, 12, 20, 9, 0)
    private val now = at(2026, 12, 18, 12, 0)

    @Test
    fun buildsCompleteSampleTimeline() {
        val plan = HackathonPlan.generate(startAt, deadlineAt, now, zone)
        val byKey = plan.associateBy { it.key }

        // Milestones relative to the window.
        assertEquals(at(2026, 12, 18, 19, 30), byKey.getValue("plan_milestone_team").triggerAt)
        assertEquals(at(2026, 12, 19, 21, 0), byKey.getValue("plan_milestone_checkpoint").triggerAt)
        assertEquals(at(2026, 12, 19, 23, 30), byKey.getValue("plan_milestone_draft").triggerAt)
        // The 12h-before-deadline freeze collides with the checkpoint for this window → skipped.
        assertFalse(byKey.containsKey("plan_milestone_freeze"))
        assertEquals(at(2026, 12, 20, 3, 0), byKey.getValue("plan_milestone_demo").triggerAt)

        // Meals: start-day dinner (20:30), midnight fuel, breakfasts, lunches, dinners.
        assertTrue(byKey.values.any { it.reason == CallReason.MEAL && it.title == "Dinner break" && it.triggerAt == at(2026, 12, 18, 20, 30) })
        assertTrue(byKey.values.any { it.title == "Midnight fuel" && it.triggerAt == at(2026, 12, 19, 0, 30) })
        assertTrue(byKey.values.any { it.title == "Breakfast break" && it.triggerAt == at(2026, 12, 19, 8, 10) })
        assertTrue(byKey.values.any { it.title == "Lunch break" && it.triggerAt == at(2026, 12, 19, 13, 0) })
        assertTrue(byKey.values.any { it.title == "Dinner break" && it.triggerAt == at(2026, 12, 19, 20, 0) })
        assertTrue(byKey.values.any { it.title == "Breakfast break" && it.triggerAt == at(2026, 12, 20, 8, 10) })
        assertFalse(byKey.values.any { it.title == "Lunch break" && it.triggerAt > deadlineAt })

        // Breaks in waking hours.
        val breaks = plan.filter { it.reason == CallReason.BREAK }
        assertEquals(
            listOf(at(2026, 12, 18, 22, 0), at(2026, 12, 19, 10, 0), at(2026, 12, 19, 16, 0), at(2026, 12, 19, 22, 0)),
            breaks.map { it.triggerAt },
        )

        // Generic invariants: sorted, unique keys, all inside (now, deadline), breaks don't collide.
        assertEquals(plan.map { it.triggerAt }.sorted(), plan.map { it.triggerAt })
        assertEquals(plan.size, plan.map { it.key }.toSet().size)
        assertTrue(plan.all { it.triggerAt > now && it.triggerAt < deadlineAt })
        assertTrue(plan.all { it.title.isNotBlank() && it.subtitle.isNotBlank() && it.note.isNotBlank() })
        val anchor = plan.filter { it.reason != CallReason.BREAK }
        for (b in breaks) {
            assertTrue("break ${b.key} collides", anchor.none { abs(it.triggerAt - b.triggerAt) < 25 * 60_000L })
        }
        // Nothing is generated in the middle of the night except the planned midnight fuel.
        val nightCalls = plan.filter {
            val z = TimeFmt.zdt(it.triggerAt, zone)
            z.hour in 1..7
        }
        // Only the 03:00 demo milestone lands in the small-hours window.
        assertTrue(nightCalls.all { it.key == "plan_milestone_demo" })
        assertEquals(15, plan.size)
    }

    @Test
    fun onlyFutureMomentsArePlanned() {
        // Planning at Saturday 12:00 drops everything already passed.
        val midNow = at(2026, 12, 19, 12, 0)
        val plan = HackathonPlan.generate(startAt, deadlineAt, midNow, zone)
        assertTrue(plan.isNotEmpty())
        assertTrue(plan.all { it.triggerAt > midNow })
        assertTrue(plan.none { it.key == "plan_milestone_team" })
        assertTrue(plan.none { it.title == "Breakfast break" && it.triggerAt < midNow })
        assertTrue(plan.any { it.key == "plan_milestone_draft" })
    }

    @Test
    fun planningAfterTheEventYieldsNothing() {
        val after = deadlineAt + 60_000L
        assertTrue(HackathonPlan.generate(startAt, deadlineAt, after, zone).isEmpty())
    }

    @Test
    fun invalidWindowYieldsNothing() {
        assertTrue(HackathonPlan.generate(0L, deadlineAt, now, zone).isEmpty())
        assertTrue(HackathonPlan.generate(startAt, startAt, now, zone).isEmpty())
        assertTrue(HackathonPlan.generate(deadlineAt, startAt, now, zone).isEmpty())
    }

    @Test
    fun shortOvernightEventGetsFallbackBreaks() {
        // 02:00 → 05:00: no clock meals/breaks inside the window, so relative breaks are used.
        val s = at(2026, 12, 19, 2, 0)
        val d = at(2026, 12, 19, 5, 0)
        val before = at(2026, 12, 16, 12, 0)
        val plan = HackathonPlan.generate(s, d, before, zone)
        val breaks = plan.filter { it.reason == CallReason.BREAK }
        assertEquals(listOf("plan_break_rel_1", "plan_break_rel_2"), breaks.map { it.key })
        assertEquals(listOf(s + 60 * 60_000L, s + 150 * 60_000L), breaks.map { it.triggerAt })
        // Team check-in at +90 min plus the two fallback breaks.
        assertEquals(3, plan.size)
        assertEquals(setOf("plan_milestone_team", "plan_break_rel_1", "plan_break_rel_2"), plan.map { it.key }.toSet())
    }

    @Test
    fun windowWithLongLeadTimeIncludesFeatureFreeze() {
        // Kickoff 10:00, deadline 47h later → freeze (deadline - 12h) doesn't collide.
        val s = at(2026, 12, 20, 10, 0)
        val d = at(2026, 12, 22, 9, 0)
        val before = at(2026, 12, 17, 12, 0)
        val plan = HackathonPlan.generate(s, d, before, zone)
        val keys = plan.map { it.key }.toSet()
        assertTrue(keys.contains("plan_milestone_checkpoint"))
        assertTrue(keys.contains("plan_milestone_freeze"))
        assertTrue(keys.contains("plan_milestone_demo"))
        assertEquals(1, plan.count { it.key == "plan_milestone_freeze" })
    }
}

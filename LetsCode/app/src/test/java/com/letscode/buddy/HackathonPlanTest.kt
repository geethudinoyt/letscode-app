package com.letscode.buddy

import com.letscode.buddy.core.CallReason
import com.letscode.buddy.core.HackNiteEvent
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

    // Official HACKNITE 2026 window: Sat 19 Dec 2026 20:00 UTC → Sun 20 Dec 2026 20:00 UTC.
    private val startAt = at(2026, 12, 19, 20, 0)
    private val deadlineAt = at(2026, 12, 20, 20, 0)
    private val now = at(2026, 12, 18, 12, 0)

    @Test
    fun hackNiteEventFactsMatchOfficialSchedule() {
        assertEquals(startAt, HackNiteEvent.START_AT)
        assertEquals(deadlineAt, HackNiteEvent.DEADLINE_AT)
        assertEquals(24, HackNiteEvent.DURATION_HOURS)
        assertEquals(4, HackNiteEvent.MAX_TEAM_SIZE)
        assertEquals(
            listOf("kickoff", "checkpoint1", "checkpoint2", "halfway", "final_hour", "submit"),
            HackNiteEvent.MILESTONES.map { it.id },
        )
        assertEquals(at(2026, 12, 19, 23, 0), HackNiteEvent.MILESTONES[1].at)
        assertEquals(at(2026, 12, 20, 2, 0), HackNiteEvent.MILESTONES[2].at)
        assertEquals(at(2026, 12, 20, 8, 0), HackNiteEvent.MILESTONES[3].at)
        assertEquals(at(2026, 12, 20, 19, 0), HackNiteEvent.MILESTONES[4].at)
        // Panic mode opens only in the final two hours.
        assertFalse(HackNiteEvent.inPanicWindow(at(2026, 12, 20, 17, 59), deadlineAt))
        assertTrue(HackNiteEvent.inPanicWindow(at(2026, 12, 20, 18, 0), deadlineAt))
        assertTrue(HackNiteEvent.inPanicWindow(at(2026, 12, 20, 19, 59), deadlineAt))
        assertFalse(HackNiteEvent.inPanicWindow(deadlineAt, deadlineAt))
    }

    @Test
    fun buildsTheOfficial24HourCheckpointTimeline() {
        val plan = HackathonPlan.generate(startAt, deadlineAt, now, zone)
        val byKey = plan.associateBy { it.key }

        // Official checkpoints, at exact UTC offsets.
        assertEquals(at(2026, 12, 19, 23, 0), byKey.getValue("plan_milestone_checkpoint1").triggerAt)
        assertEquals("Checkpoint 1 \u00b7 one full task", byKey.getValue("plan_milestone_checkpoint1").title)
        assertEquals(at(2026, 12, 20, 2, 0), byKey.getValue("plan_milestone_checkpoint2").triggerAt)
        assertEquals("Checkpoint 2 \u00b7 freeze features", byKey.getValue("plan_milestone_checkpoint2").title)
        assertEquals(at(2026, 12, 20, 8, 0), byKey.getValue("plan_milestone_halfway").triggerAt)
        assertEquals("Halfway mark \u00b7 support pass", byKey.getValue("plan_milestone_halfway").title)
        assertEquals(at(2026, 12, 20, 19, 0), byKey.getValue("plan_milestone_final_hour").triggerAt)
        assertEquals("Final hour \u00b7 build note + demo", byKey.getValue("plan_milestone_final_hour").title)
        assertTrue(plan.filter { it.reason == CallReason.MILESTONE }.all { it.triggerAt in startAt..deadlineAt })

        // Meals: start-day dinner (20:30), midnight fuel Sun 00:30, lunch Sun 13:00.
        assertTrue(byKey.values.any { it.reason == CallReason.MEAL && it.title == "Dinner break" && it.triggerAt == at(2026, 12, 19, 20, 30) })
        assertTrue(byKey.values.any { it.title == "Midnight fuel" && it.triggerAt == at(2026, 12, 20, 0, 30) })
        assertTrue(byKey.values.any { it.title == "Lunch break" && it.triggerAt == at(2026, 12, 20, 13, 0) })
        // Breakfast collides with the 08:00 halfway checkpoint and yields (no double-ring).
        assertFalse(byKey.values.any { it.title == "Breakfast break" && it.triggerAt == at(2026, 12, 20, 8, 10) })
        assertFalse(byKey.values.any { it.title == "Lunch break" && it.triggerAt >= deadlineAt })

        // Breaks in waking hours (22:00 Sat, 10:00 & 16:00 Sun).
        val breaks = plan.filter { it.reason == CallReason.BREAK }
        assertEquals(
            listOf(at(2026, 12, 19, 22, 0), at(2026, 12, 20, 10, 0), at(2026, 12, 20, 16, 0)),
            breaks.map { it.triggerAt },
        )

        // Generic invariants: sorted, unique keys, all inside (now, deadline), no collisions.
        assertEquals(plan.map { it.triggerAt }.sorted(), plan.map { it.triggerAt })
        assertEquals(plan.size, plan.map { it.key }.toSet().size)
        assertTrue(plan.all { it.triggerAt > now && it.triggerAt < deadlineAt })
        assertTrue(plan.all { it.title.isNotBlank() && it.subtitle.isNotBlank() && it.note.isNotBlank() })
        val breaks2 = plan.filter { it.reason == CallReason.BREAK }
        for (b in breaks2) {
            assertTrue("break ${b.key} collides", plan.none { it.key != b.key && abs(it.triggerAt - b.triggerAt) < 25 * 60_000L })
        }
        // Nothing is generated overnight except midnight fuel and Checkpoint 2 at 02:00.
        val nightCalls = plan.filter {
            val z = TimeFmt.zdt(it.triggerAt, zone)
            z.hour in 1..7
        }
        assertTrue(nightCalls.all { it.key == "plan_milestone_checkpoint2" || it.title == "Midnight fuel" })
        assertEquals(10, plan.size)
    }

    @Test
    fun onlyFutureMomentsArePlanned() {
        // Planning at Saturday 12:00 UTC (8h into the build) drops Checkpoint 1, Checkpoint 2 and the halfway call.
        val midNow = at(2026, 12, 19, 12, 0)
        val plan = HackathonPlan.generate(startAt, deadlineAt, midNow, zone)
        // Before kickoff, only calls after now are planned — the 20:30 dinner is before kickoff, so nothing before 23:00 shows up.
        assertTrue(plan.all { it.triggerAt > midNow })

        val laterNow = at(2026, 12, 20, 3, 0)
        val later = HackathonPlan.generate(startAt, deadlineAt, laterNow, zone)
        assertTrue(later.isNotEmpty())
        assertTrue(later.all { it.triggerAt > laterNow })
        assertTrue(later.none { it.key == "plan_milestone_checkpoint1" })
        assertTrue(later.none { it.key == "plan_milestone_checkpoint2" })
        assertTrue(later.any { it.key == "plan_milestone_halfway" })
        assertTrue(later.any { it.key == "plan_milestone_final_hour" })
        assertTrue(later.any { it.reason == CallReason.BREAK && it.triggerAt == at(2026, 12, 20, 10, 0) })
    }

    @Test
    fun planningAfterTheEventYieldsNothing() {
        val after = deadlineAt + 60_000L
        assertTrue(HackathonPlan.generate(startAt, deadlineAt, after, zone).isEmpty())
        // During the event, before kickoff is still allowed only inside the window.
        val before = HackathonPlan.generate(startAt, deadlineAt, now, zone)
        assertTrue(before.all { it.triggerAt < deadlineAt })
    }

    @Test
    fun invalidWindowYieldsNothing() {
        assertTrue(HackathonPlan.generate(0L, deadlineAt, now, zone).isEmpty())
        assertTrue(HackathonPlan.generate(startAt, startAt, now, zone).isEmpty())
        assertTrue(HackathonPlan.generate(deadlineAt, startAt, now, zone).isEmpty())
    }

    @Test
    fun shortOvernightEventGetsFinalHourAndFallbackBreaks() {
        // 02:00 → 05:00: no clock meals inside the window, so relative breaks are used; final hour = deadline - 1h.
        val s = at(2026, 12, 19, 2, 0)
        val d = at(2026, 12, 19, 5, 0)
        val before = at(2026, 12, 16, 12, 0)
        val plan = HackathonPlan.generate(s, d, before, zone)
        val breaks = plan.filter { it.reason == CallReason.BREAK }
        assertEquals(listOf("plan_break_rel_1", "plan_break_rel_2"), breaks.map { it.key })
        assertEquals(listOf(s + 60 * 60_000L, s + 150 * 60_000L), breaks.map { it.triggerAt })
        assertEquals(3, plan.size)
        assertEquals(setOf("plan_break_rel_1", "plan_milestone_final_hour", "plan_break_rel_2"), plan.map { it.key }.toSet())
        assertEquals(s + 2 * 3_600_000L, plan.first { it.key == "plan_milestone_final_hour" }.triggerAt)
    }

    @Test
    fun longerWindowIncludesEveryCheckpoint() {
        // Kickoff 10:00, deadline 47h later → all four checkpoints fit without colliding.
        val s = at(2026, 12, 20, 10, 0)
        val d = at(2026, 12, 22, 9, 0)
        val before = at(2026, 12, 17, 12, 0)
        val plan = HackathonPlan.generate(s, d, before, zone)
        val keys = plan.map { it.key }.toSet()
        assertTrue(keys.contains("plan_milestone_checkpoint1"))
        assertTrue(keys.contains("plan_milestone_checkpoint2"))
        assertTrue(keys.contains("plan_milestone_halfway"))
        assertTrue(keys.contains("plan_milestone_final_hour"))
        assertEquals(1, plan.count { it.key == "plan_milestone_halfway" })
        assertEquals(s + 12 * 3_600_000L, plan.first { it.key == "plan_milestone_halfway" }.triggerAt)
        assertEquals(d - 3_600_000L, plan.first { it.key == "plan_milestone_final_hour" }.triggerAt)
    }
}

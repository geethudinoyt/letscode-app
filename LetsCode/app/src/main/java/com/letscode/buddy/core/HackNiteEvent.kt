package com.letscode.buddy.core

import java.time.Instant

/**
 * The official HACKNITE 2026 event facts. Single source of truth for the sample handbook,
 * onboarding defaults, the survival coach and the submission pack.
 *
 * HACKNITE is a 24-hour online buildathon for Gen AI agents: kickoff Saturday 19 December 2026
 * at 20:00 UTC, submission closes Sunday 20 December 2026 at 20:00 UTC.
 */
object HackNiteEvent {
    const val NAME = "HackNite 2026"
    const val WEBSITE = "https://hacknite-three.vercel.app"
    const val EMAIL = "heyvibecoders@atomicmail.io"
    const val DISCORD = "https://discord.gg/jKFhDgPSB"
    const val INSTAGRAM = "https://www.instagram.com/hacknite_htg"
    const val DURATION_HOURS = 24
    const val MAX_TEAM_SIZE = 4

    val START_AT: Long = Instant.parse("2026-12-19T20:00:00Z").toEpochMilli()
    val DEADLINE_AT: Long = Instant.parse("2026-12-20T20:00:00Z").toEpochMilli()

    /** Panic mode opens this long before the submission deadline. */
    const val PANIC_WINDOW_MS = 2 * 60 * 60 * 1000L

    data class Milestone(
        val id: String,
        val utc: String,
        val at: Long,
        val title: String,
        val detail: String,
    )

    val MILESTONES: List<Milestone> = listOf(
        Milestone(
            "kickoff", "Sat 19 Dec · 20:00 UTC", START_AT,
            "Kickoff",
            "The 24-hour clock starts for everyone. Register and declare your freewill problem statement if you have not already.",
        ),
        Milestone(
            "checkpoint1", "Sat 19 Dec · 23:00 UTC",
            Instant.parse("2026-12-19T23:00:00Z").toEpochMilli(),
            "Checkpoint 1",
            "Your agent should finish one full task by itself. Get one end-to-end path working before adding extras.",
        ),
        Milestone(
            "checkpoint2", "Sun 20 Dec · 02:00 UTC",
            Instant.parse("2026-12-20T02:00:00Z").toEpochMilli(),
            "Checkpoint 2",
            "Freeze the feature list. Stop adding features and make the demo path reliable.",
        ),
        Milestone(
            "halfway", "Sun 20 Dec · 08:00 UTC",
            Instant.parse("2026-12-20T08:00:00Z").toEpochMilli(),
            "Halfway mark · support pass",
            "Halfway mark: post blockers, use the Resources page, and cut what cannot ship.",
        ),
        Milestone(
            "final_hour", "Sun 20 Dec · 19:00 UTC",
            Instant.parse("2026-12-20T19:00:00Z").toEpochMilli(),
            "Final hour",
            "Write the build note, record the demo, push your repository and check every submission link.",
        ),
        Milestone(
            "submit", "Sun 20 Dec · 20:00 UTC", DEADLINE_AT,
            "Submissions close",
            "Hard deadline. The form timestamp is the official record. No late entries.",
        ),
    )

    fun remainingMs(now: Long, deadlineAt: Long = DEADLINE_AT): Long = (deadlineAt - now).coerceAtLeast(0L)

    /** True in the last stretch before submission closes (and on another custom event window). */
    fun inPanicWindow(now: Long, deadlineAt: Long): Boolean {
        if (deadlineAt <= 0L) return false
        val left = deadlineAt - now
        return left in 1..PANIC_WINDOW_MS
    }

    fun hasStarted(now: Long, startAt: Long = START_AT): Boolean = startAt > 0L && now >= startAt

    /** Next official milestone after [now], if any. */
    fun nextMilestone(now: Long): Milestone? = MILESTONES.firstOrNull { it.at > now }

    /** The last official milestone at or before [now]. */
    fun lastMilestone(now: Long): Milestone? = MILESTONES.lastOrNull { it.at <= now }
}

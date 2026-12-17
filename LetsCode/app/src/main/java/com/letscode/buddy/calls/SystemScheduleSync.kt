package com.letscode.buddy.calls

import com.letscode.buddy.core.CallReason
import com.letscode.buddy.core.ScheduleCalc
import com.letscode.buddy.core.TimeFmt
import com.letscode.buddy.core.TimeZones
import com.letscode.buddy.data.SettingsStore
import com.letscode.buddy.data.db.AppDatabase
import com.letscode.buddy.data.db.ScheduledCallEntity
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.ZoneId

/**
 * Reconciles the automatic schedule rows — kickoff, deadline warnings, morning/event-day briefs
 * and the hackathon autopilot — with the participant's profile and **effective time zone**
 * (follow the phone, or the pinned event zone). Shared by the app's view model and by
 * [BootReceiver] on reboot / time-zone changes.
 *
 * All entry points are serialized so overlapping syncs can never duplicate rows, and manual
 * off-toggles survive while a row's moment hasn't moved.
 */
object SystemScheduleSync {
    private val mutex = Mutex()

    suspend fun sync(
        db: AppDatabase,
        settings: SettingsStore,
        scheduler: CallScheduler,
        now: Long = System.currentTimeMillis(),
        zoneOverride: ZoneId? = null,
        forceWallClock: Boolean = false,
    ): Unit = mutex.withLock {
        val s = settings.get()
        val zone = zoneOverride ?: TimeZones.zoneFor(s.timezoneId)
        val dao = db.scheduleDao()

        suspend fun upsertBuiltIn(
            key: String,
            title: String,
            subtitle: String,
            reason: CallReason,
            triggerAt: Long,
            repeatDaily: Boolean,
            defaultEnabled: Boolean,
            minuteOfDay: Int = -1,
        ) {
            if (triggerAt <= 0L) return
            val existing = dao.byKey(key)
            val future = triggerAt > now
            val enabled = future && if (existing != null && existing.triggerAt == triggerAt) existing.enabled else defaultEnabled
            val row = ScheduledCallEntity(
                id = existing?.id ?: 0,
                key = key,
                title = title,
                subtitle = subtitle,
                reason = reason.key,
                triggerAt = triggerAt,
                repeatDaily = repeatDaily,
                enabled = enabled,
                isTest = false,
                minuteOfDay = minuteOfDay,
            )
            val id = dao.upsert(row)
            scheduler.schedule(row.copy(id = id))
        }

        val event = s.eventName.ifBlank { "Hackathon" }
        upsertBuiltIn(
            key = "event_start",
            title = "Hackathon starts now",
            subtitle = "$event is kicking off \u2014 tap to get your brief",
            reason = CallReason.EVENT_START,
            triggerAt = s.startAt,
            repeatDaily = false,
            defaultEnabled = s.wakeOnStart,
        )
        upsertBuiltIn(
            key = "deadline_6h",
            title = "6 hours to submit",
            subtitle = "Open your Submission Pack \u2014 lock in the demo video, README and repo link",
            reason = CallReason.DEADLINE_6H,
            triggerAt = s.deadlineAt - 6 * 60 * 60 * 1000L,
            repeatDaily = false,
            defaultEnabled = true,
        )
        upsertBuiltIn(
            key = "deadline_2h",
            title = "2 hours to submit",
            subtitle = "Portal closes at ${TimeFmt.formatClock(s.deadlineAt, zone)} \u2014 final checks",
            reason = CallReason.DEADLINE_2H,
            triggerAt = s.deadlineAt - 2 * 60 * 60 * 1000L,
            repeatDaily = false,
            defaultEnabled = true,
        )
        upsertBuiltIn(
            key = "deadline_30m",
            title = "30 minutes left",
            subtitle = "Submit now: README, demo video, repository",
            reason = CallReason.DEADLINE_30M,
            triggerAt = s.deadlineAt - 30 * 60 * 1000L,
            repeatDaily = false,
            defaultEnabled = true,
        )
        val existingDaily = dao.byKey("daily_brief")
        // `forceWallClock` is set when the effective time zone changed: the old absolute moment
        // is for the previous zone, so the daily brief must be recomputed at the chosen wall time.
        val dailyTrigger = if (
            !forceWallClock && existingDaily != null && existingDaily.repeatDaily &&
            existingDaily.triggerAt > now && existingDaily.minuteOfDay == s.dailyBriefMinute
        ) {
            existingDaily.triggerAt
        } else {
            ScheduleCalc.nextDailyOccurrence(s.dailyBriefMinute, now, zone)
        }
        upsertBuiltIn(
            key = "daily_brief",
            title = "Morning brief",
            subtitle = "Your $event game plan for today",
            reason = CallReason.DAILY_BRIEF,
            triggerAt = dailyTrigger,
            repeatDaily = true,
            defaultEnabled = s.dailyBriefEnabled,
            minuteOfDay = s.dailyBriefMinute,
        )

        // ---- Calls scheduled on each hackathon day: a morning brief for every event day ----
        val desiredEventDayKeys = mutableSetOf<String>()
        if (s.startAt > 0L && s.deadlineAt > s.startAt) {
            val startDate = Instant.ofEpochMilli(s.startAt).atZone(zone).toLocalDate()
            val endDate = Instant.ofEpochMilli(s.deadlineAt).atZone(zone).toLocalDate()
            val minuteOfDay = s.dailyBriefMinute.coerceIn(0, 1439)
            val safeLastMoment = s.deadlineAt - 30 * 60 * 1000L
            var day = startDate
            var dayNumber = 1
            while (!day.isAfter(endDate) && dayNumber <= 14) {
                val at = day.atTime(minuteOfDay / 60, minuteOfDay % 60)
                    .atZone(zone)
                    .toInstant()
                    .toEpochMilli()
                // Skip a morning slot that is before kickoff or too close to the submission lock.
                if (at > s.startAt && at < safeLastMoment) {
                    val key = "event_day_${day.toEpochDay()}_brief"
                    desiredEventDayKeys += key
                    upsertBuiltIn(
                        key = key,
                        title = "Day $dayNumber morning brief",
                        subtitle = "${TimeFmt.formatDateTime(at, zone)} \u00b7 today's schedule, checkpoints and deadline",
                        reason = CallReason.DAILY_BRIEF,
                        triggerAt = at,
                        repeatDaily = false,
                        defaultEnabled = true,
                        minuteOfDay = minuteOfDay,
                    )
                }
                day = day.plusDays(1)
                dayNumber++
            }
        }
        // Remove event-day calls that no longer belong to the configured event window / zone.
        runCatching {
            for (row in dao.all()) {
                if (row.key.startsWith("event_day_") && row.key !in desiredEventDayKeys) {
                    scheduler.cancel(row.id)
                    dao.delete(row.id)
                }
            }
        }

        // Hackathon autopilot: stretch breaks, meals, hydration and milestone calls across the event.
        runCatching { HackathonPlanSync.sync(dao, scheduler, settings, now, zone) }
        Unit
    }
}

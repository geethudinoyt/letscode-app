package com.letscode.buddy.calls

import com.letscode.buddy.core.HackathonPlan
import com.letscode.buddy.core.PlannedCall
import com.letscode.buddy.core.TimeZones
import com.letscode.buddy.data.SettingsStore
import com.letscode.buddy.data.db.ScheduleDao
import com.letscode.buddy.data.db.ScheduledCallEntity
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.ZoneId

/**
 * Keeps the auto-generated `plan_` schedule rows in sync with the event window, the autopilot
 * on/off preference, the effective time zone and per-item toggles. Rows the participant
 * deliberately deleted are kept in [com.letscode.buddy.data.AppSettings.dismissedPlanKeys] so
 * they are not re-added on the next sync; an explicit "plan my hackathon" rebuild clears that list.
 *
 * All entry points are serialized with a [Mutex] so overlapping syncs (e.g. app start +
 * onboarding finishing, or a chat command during a profile save) can never duplicate rows.
 */
object HackathonPlanSync {
    const val KEY_PREFIX = "plan_"
    private val mutex = Mutex()

    suspend fun sync(
        dao: ScheduleDao,
        scheduler: CallScheduler,
        settings: SettingsStore,
        now: Long = System.currentTimeMillis(),
        zoneOverride: ZoneId? = null,
    ): List<PlannedCall> = mutex.withLock { syncLocked(dao, scheduler, settings, now, zoneOverride) }

    private suspend fun syncLocked(
        dao: ScheduleDao,
        scheduler: CallScheduler,
        settings: SettingsStore,
        now: Long,
        zoneOverride: ZoneId?,
    ): List<PlannedCall> {
        val s = settings.get()
        val zone = zoneOverride ?: TimeZones.zoneFor(s.timezoneId)
        val existing = dao.all().filter { it.key.startsWith(KEY_PREFIX) }
        if (!s.autoPlan || s.startAt <= 0L || s.deadlineAt <= s.startAt) {
            existing.forEach { row ->
                scheduler.cancel(row.id)
                dao.delete(row.id)
            }
            return emptyList()
        }
        val dismissed = s.dismissedPlanKeys.toSet()
        val desired = HackathonPlan.generate(s.startAt, s.deadlineAt, now, zone).filter { it.key !in dismissed }
        val desiredKeys = desired.map { it.key }.toSet()
        for (row in existing) {
            if (row.key !in desiredKeys) {
                scheduler.cancel(row.id)
                dao.delete(row.id)
            }
        }
        for (p in desired) {
            val prev = dao.byKey(p.key)
            // Preserve a manual off-toggle while the planned moment hasn't moved.
            val enabled = if (prev != null && prev.triggerAt == p.triggerAt) prev.enabled else true
            val row = ScheduledCallEntity(
                id = prev?.id ?: 0L,
                key = p.key,
                title = p.title,
                subtitle = p.subtitle,
                reason = p.reason.key,
                triggerAt = p.triggerAt,
                repeatDaily = false,
                enabled = enabled,
                isTest = false,
                note = p.note,
            )
            val id = dao.upsert(row)
            scheduler.schedule(row.copy(id = id))
        }
        return desired.filter { p -> dao.byKey(p.key)?.enabled == true }
    }

    /** Explicit "plan my hackathon": drop dismissals and rebuild every planned call enabled. */
    suspend fun enableAndSync(
        dao: ScheduleDao,
        scheduler: CallScheduler,
        settings: SettingsStore,
        now: Long = System.currentTimeMillis(),
        zoneOverride: ZoneId? = null,
    ): List<PlannedCall> = mutex.withLock {
        settings.update { it.copy(autoPlan = true, dismissedPlanKeys = emptyList()) }
        val old = dao.all().filter { it.key.startsWith(KEY_PREFIX) }
        old.forEach { row ->
            scheduler.cancel(row.id)
            dao.delete(row.id)
        }
        syncLocked(dao, scheduler, settings, now, zoneOverride)
    }

    /** Turns the autopilot off and removes planned rows. Returns how many rows were cleared. */
    suspend fun disable(
        dao: ScheduleDao,
        scheduler: CallScheduler,
        settings: SettingsStore,
        now: Long = System.currentTimeMillis(),
        zoneOverride: ZoneId? = null,
    ): Int = mutex.withLock {
        val removed = dao.all().count { it.key.startsWith(KEY_PREFIX) }
        settings.update { it.copy(autoPlan = false) }
        syncLocked(dao, scheduler, settings, now, zoneOverride)
        removed
    }
}

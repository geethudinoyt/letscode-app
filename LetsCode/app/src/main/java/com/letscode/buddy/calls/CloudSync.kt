package com.letscode.buddy.calls

import android.content.Context
import com.letscode.buddy.BuildConfig
import com.letscode.buddy.core.CallReason
import com.letscode.buddy.core.CallRequest
import com.letscode.buddy.data.SettingsStore
import com.letscode.buddy.data.db.AppDatabase
import com.letscode.buddy.data.db.CloudEventDao
import com.letscode.buddy.data.db.CloudEventEntity
import com.letscode.buddy.data.db.ScheduleDao
import com.letscode.buddy.data.db.ScheduledCallEntity
import com.letscode.buddy.net.CloudClient
import com.letscode.buddy.net.CloudGapReport
import com.letscode.buddy.net.CloudReminder
import com.letscode.buddy.net.CloudResult
import com.letscode.buddy.net.TeamInfo
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Keeps this phone connected to the shared Buddy Control Room and turns broadcasts into real
 * phone behaviour. Nothing needs pairing: every sync joins/heartbeats the room as this device
 * (auto-generated id) and fetches everything addressed to it — broadcasts to all phones plus
 * items targeted at this phone only.
 *
 *  - a due "call" rings the full-screen incoming-call experience (or posts the call notification),
 *  - a due "message" posts a heads-up reminder notification,
 *  - a future item is armed as a local AlarmManager alarm so it still fires on time,
 *  - delivered items send a per-phone receipt back to the Worker so the website shows
 *    "Delivered 2 of 2 phones" in real time.
 *
 * Fed by three sources (all funnel through the same serialized, idempotent pipeline):
 *  - [CloudLinkService]: a WebSocket push while the background connection is on → ~1 s delivery
 *    even when the app UI is closed,
 *  - the foreground poll loop in AppViewModel (every 15 s while the app is open),
 *  - [CloudSyncWorker]: a 15-minute WorkManager fallback.
 */
class CloudSync(
    private val context: Context,
    private val db: AppDatabase,
    private val settings: SettingsStore,
    private val scheduler: CallScheduler,
    private val cloud: CloudClient,
) {
    private val mutex = Mutex()

    data class Outcome(
        val ok: Boolean,
        val message: String,
        val delivered: Int = 0,
        val scheduled: Int = 0,
        val total: Int = 0,
        val online: Int = 0,
        val phones: Int = 0,
        val team: TeamInfo? = null,
    )

    private data class Wiring(val base: String, val deviceId: String)

    /** Uploads unsynced handbook gaps and marks them synced when the Control Room accepted them. */
    private suspend fun pushGaps(base: String, deviceId: String) {
        val dao = db.handbookGapDao()
        val pending = dao.unsynced(25)
        if (pending.isEmpty()) return
        val ok = cloud.reportGaps(
            base = base,
            deviceId = deviceId,
            gaps = pending.map { CloudGapReport(it.question, it.docTitle, it.count, it.lastAskedAt) },
        )
        if (ok) dao.markSynced(pending.map { it.id })
    }

    private suspend fun wiring(): Wiring? {
        val s = settings.get()
        val base = cloud.normalizeBase(s.workerUrl)
        val deviceId = cloud.normalizeCode(s.deviceId)
        if (base.isBlank() || !cloud.validCode(deviceId)) return null
        return Wiring(base, deviceId)
    }

    suspend fun syncNow(): Outcome = mutex.withLock {
        val s = settings.get()
        val w = wiring() ?: return@withLock Outcome(false, "Organizer alerts aren't reachable — check your connection")
        val feed = when (
            val res = cloud.joinRoom(
                base = w.base,
                deviceId = w.deviceId,
                name = s.name.ifBlank { "Buddy user" },
                role = s.role,
                event = s.eventName,
                appVersion = BuildConfig.VERSION_NAME,
                handbookSig = s.syncedHandbookSig,
            )
        ) {
            is CloudResult.Err -> return@withLock Outcome(false, res.message)
            is CloudResult.Ok -> res.value
        }
        val now = System.currentTimeMillis()
        // Organizer-published handbook / FAQ addenda: re-index locally when a new signature arrives.
        if (feed.handbook != null || feed.addenda.isNotEmpty()) {
            runCatching { OrganizerHandbookSync.apply(context, db, settings, feed, now) }
        }
        var delivered = 0
        var scheduled = 0
        val dao = db.cloudEventDao()
        val scheduleDao = db.scheduleDao()
        for (item in feed.items) {
            val (d, sc) = processItem(w.base, w.deviceId, item, now, dao, scheduleDao)
            delivered += d
            scheduled += sc
        }
        runCatching { dao.deleteOlderThan(now - 7L * 24 * 3600 * 1000) }
        // Push handbook gaps (questions Buddy couldn't answer) to the organizer Control Room.
        runCatching { pushGaps(w.base, w.deviceId) }
        val head = when {
            feed.items.isEmpty() -> "Connected"
            else -> "Synced · ${feed.items.size} item${if (feed.items.size == 1) "" else "s"}"
        }
        val presence = "${feed.online} of ${feed.total} phone${if (feed.total == 1) "" else "s"} online"
        Outcome(
            ok = true,
            message = "$head · $presence",
            delivered = delivered,
            scheduled = scheduled,
            total = feed.items.size,
            online = feed.online,
            phones = feed.total,
            team = feed.team,
        )
    }

    /**
     * Live push from the Worker's WebSocket: a brand-new broadcast addressed to this phone.
     * Runs through the same idempotent pipeline as [syncNow], so a push + poll race can never
     * deliver twice.
     */
    suspend fun handleStreamedItem(item: CloudReminder) = mutex.withLock {
        // Keep the CPU awake for a moment so the notification / full-screen call is posted and
        // the ringtone starts even if the device just woke from Doze for this socket packet.
        WakeBriefly.acquire(context, 20_000L)
        val w = wiring() ?: return@withLock
        processItem(w.base, w.deviceId, item, System.currentTimeMillis(), db.cloudEventDao(), db.scheduleDao())
        Unit
    }

    /** Live push: the organizer cancelled a scheduled broadcast → disarm it right away. */
    suspend fun handleCancel(id: String) = mutex.withLock {
        val dao = db.cloudEventDao()
        val scheduleDao = db.scheduleDao()
        val local = dao.get(id)
        scheduleDao.byKey("cloud_$id")?.let { row ->
            scheduler.cancel(row.id)
            scheduleDao.delete(row.id)
        }
        if (local != null && local.status != "cancelled") {
            dao.updateStatus(id, "cancelled")
        }
        Unit
    }

    /**
     * Applies one Control Room item to this phone (deliver now / arm alarm / disarm / re-ack) and
     * returns how many items were delivered and scheduled by this call.
     */
    private suspend fun processItem(
        base: String,
        deviceId: String,
        item: CloudReminder,
        now: Long,
        dao: CloudEventDao,
        scheduleDao: ScheduleDao,
    ): Pair<Int, Int> {
        var delivered = 0
        var scheduled = 0
        val cloudKey = "cloud_${item.id}"
        val local = dao.get(item.id)
        if (item.cancelled) {
            if (local == null || local.status != "cancelled") {
                scheduleDao.byKey(cloudKey)?.let { row ->
                    scheduler.cancel(row.id)
                    scheduleDao.delete(row.id)
                }
                dao.upsert(
                    CloudEventEntity(
                        id = item.id,
                        kind = item.kind,
                        title = item.title,
                        body = item.body,
                        at = item.at,
                        receivedAt = local?.receivedAt ?: now,
                        status = "cancelled",
                    ),
                )
            }
            return 0 to 0
        }
        if (local == null) {
            dao.upsert(
                CloudEventEntity(
                    id = item.id,
                    kind = item.kind,
                    title = item.title,
                    body = item.body,
                    at = item.at,
                    receivedAt = now,
                    status = "pending",
                ),
            )
        }
        val current = dao.get(item.id) ?: return 0 to 0
        when (current.status) {
            "cancelled" -> Unit
            "delivered" -> if (item.deliveredAt == null) {
                runCatching { cloud.ackDevice(base, deviceId, item.id) }
            }

            "scheduled" -> {
                val existing = scheduleDao.byKey(cloudKey)
                if (existing == null) {
                    if (item.at > now + 4000) {
                        armCloudRow(item, cloudKey)
                        scheduled++
                    } else {
                        deliverNow(item)
                        dao.updateStatus(item.id, "delivered")
                        delivered++
                        runCatching { cloud.ackDevice(base, deviceId, item.id) }
                    }
                } else if (
                    existing.triggerAt != item.at ||
                    existing.note != item.body ||
                    existing.title != displayTitle(item)
                ) {
                    val updated = existing.copy(
                        title = displayTitle(item),
                        subtitle = subtitleFor(item),
                        triggerAt = item.at,
                        note = item.body,
                        enabled = true,
                    )
                    scheduleDao.upsert(updated)
                    scheduler.schedule(updated)
                }
            }

            else -> {
                // "pending": decide between delivering now and arming a local alarm.
                if (item.at <= now + 4000) {
                    deliverNow(item)
                    dao.updateStatus(item.id, "delivered")
                    delivered++
                    runCatching { cloud.ackDevice(base, deviceId, item.id) }
                } else {
                    armCloudRow(item, cloudKey)
                    dao.updateStatus(item.id, "scheduled")
                    scheduled++
                }
            }
        }
        return delivered to scheduled
    }

    /** Removes every locally stored cloud reminder and cancels its alarm (used when this phone gets a fresh Control Room id). */
    suspend fun purgeLocal() = mutex.withLock {
        runCatching {
            val scheduleDao = db.scheduleDao()
            scheduleDao.all().filter { it.key.startsWith("cloud_") }.forEach { row ->
                scheduler.cancel(row.id)
                scheduleDao.delete(row.id)
            }
            db.cloudEventDao().clear()
        }
        Unit
    }

    private suspend fun armCloudRow(item: CloudReminder, key: String) {
        val scheduleDao = db.scheduleDao()
        val existing = scheduleDao.byKey(key)
        val row = ScheduledCallEntity(
            id = existing?.id ?: 0,
            key = key,
            title = displayTitle(item),
            subtitle = subtitleFor(item),
            reason = reasonFor(item).key,
            triggerAt = item.at,
            repeatDaily = false,
            enabled = true,
            isTest = false,
            note = item.body,
        )
        val id = scheduleDao.upsert(row)
        scheduler.schedule(row.copy(id = id))
    }

    private suspend fun deliverNow(item: CloudReminder) {
        WakeBriefly.acquire(context, 15_000L)
        val title = displayTitle(item)
        if (item.kind == "call") {
            val request = CallRequest(
                title = title,
                subtitle = subtitleFor(item),
                reason = CallReason.CLOUD_CALL,
                autoAccept = false,
                note = item.body,
            )
            if (AppVisibility.resumed) CallCoordinator.ring(request) else CallNotifier.showIncoming(context, request)
        } else {
            CallNotifier.showReminder(context, title, item.body, item.id)
        }
    }

    private fun kindOf(item: CloudReminder): CallReason =
        if (item.kind == "call") CallReason.CLOUD_CALL else CallReason.CLOUD_MESSAGE

    private fun reasonFor(item: CloudReminder): CallReason = kindOf(item)

    private fun displayTitle(item: CloudReminder): String =
        item.title.ifBlank { if (item.kind == "call") "Buddy is calling" else "Reminder from Buddy" }.take(80)

    private fun subtitleFor(item: CloudReminder): String =
        item.body.ifBlank { if (item.kind == "call") "Tap to answer" else "Tap to open Buddy" }.take(140)
}

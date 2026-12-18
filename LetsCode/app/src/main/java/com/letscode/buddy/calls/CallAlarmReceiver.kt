package com.letscode.buddy.calls

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.letscode.buddy.ServiceLocator
import com.letscode.buddy.core.CallReason
import com.letscode.buddy.core.CallRequest
import com.letscode.buddy.core.ScheduleCalc
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Fired by AlarmManager at the scheduled moment: updates the schedule row, then either rings
 * the full-screen incoming-call experience or (for control-room message reminders) posts a
 * heads-up notification. Cloud-originated rows are marked delivered and acknowledged back to
 * the Worker so the dashboard reflects it.
 */
class CallAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(CallNotifier.EXTRA_SCHEDULE_ID, -1L)
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = context.applicationContext
                ServiceLocator.init(app)
                val dao = ServiceLocator.database.scheduleDao()
                val row = if (id > 0) dao.get(id) else null
                if (row == null) return@launch

                val reason = CallReason.fromKey(row.reason)
                val isCloud = row.key.startsWith("cloud_")
                val request = CallRequest(
                    title = row.title,
                    subtitle = row.subtitle,
                    reason = reason,
                    note = row.note,
                    scheduleId = row.id,
                )
                val now = System.currentTimeMillis()
                when {
                    row.isTest -> dao.delete(row.id)
                    isCloud -> dao.delete(row.id)
                    row.repeatDaily -> {
                        val next = ScheduleCalc.advanceDaily(row.triggerAt, now)
                        val updated = row.copy(triggerAt = next)
                        dao.upsert(updated)
                        ServiceLocator.scheduler.schedule(updated)
                    }
                    else -> dao.upsert(row.copy(enabled = false))
                }

                val settingsNow = ServiceLocator.settings.get()
                val quietSuppressed = com.letscode.buddy.core.QuietHours.shouldSuppress(reason, now, settingsNow)
                if (!quietSuppressed) {
                    if (reason == CallReason.CLOUD_MESSAGE) {
                        // Message-type reminder from the control room: heads-up notification, not a ring.
                        CallNotifier.showReminder(app, row.title, row.note.ifBlank { row.subtitle }, row.key)
                    } else if (AppVisibility.resumed) {
                        // The app is on screen: ring directly in-app instead of double-ringing
                        // through a notification + in-app ringtone.
                        CallCoordinator.ring(request)
                    } else {
                        CallNotifier.showIncoming(app, request)
                    }
                } else if (reason == CallReason.CLOUD_MESSAGE) {
                    // Quiet hours: keep the message in the in-app notification centre but do not
                    // buzz the phone. (The delivery receipt below stops it being re-sent.)
                }

                if (isCloud) {
                    val cloudId = row.key.removePrefix("cloud_")
                    runCatching { ServiceLocator.database.cloudEventDao().updateStatus(cloudId, "delivered") }
                    val s = settingsNow
                    val base = ServiceLocator.cloudClient.normalizeBase(s.workerUrl)
                    val deviceId = ServiceLocator.cloudClient.normalizeCode(s.deviceId)
                    if (base.isNotBlank() && ServiceLocator.cloudClient.validCode(deviceId)) {
                        runCatching { ServiceLocator.cloudClient.ackDevice(base, deviceId, cloudId) }
                    }
                }
            } catch (_: Throwable) {
                // Never crash the receiver; the next alarm or app launch reschedules.
            } finally {
                runCatching { pending.finish() }
            }
        }
    }

    companion object {
        const val ACTION_CALL_ALARM = "com.letscode.buddy.action.CALL_ALARM"
    }
}

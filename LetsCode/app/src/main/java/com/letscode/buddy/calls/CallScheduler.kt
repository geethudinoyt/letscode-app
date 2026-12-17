package com.letscode.buddy.calls

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.letscode.buddy.core.ScheduleCalc
import com.letscode.buddy.data.db.AppDatabase
import com.letscode.buddy.data.db.ScheduledCallEntity

/** Arms exact alarms (with graceful fallbacks) for every enabled scheduled call. */
class CallScheduler(private val context: Context, private val db: AppDatabase) {
    private val alarmManager: AlarmManager
        get() = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    fun canScheduleExact(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) alarmManager.canScheduleExactAlarms() else true

    fun schedule(call: ScheduledCallEntity) {
        val pi = pendingIntent(call.id)
        if (!call.enabled) {
            runCatching { alarmManager.cancel(pi) }
            return
        }
        val now = System.currentTimeMillis()
        // Expired one-shots (e.g. missed while the phone was off) are dropped, never rung late.
        if (!call.repeatDaily && call.triggerAt <= now) {
            runCatching { alarmManager.cancel(pi) }
            return
        }
        // A repeating call whose stored moment already passed (e.g. after a reboot) jumps
        // to its next occurrence instead of firing late.
        val desired = if (call.repeatDaily && call.triggerAt <= now) {
            ScheduleCalc.advanceDaily(call.triggerAt, now)
        } else {
            call.triggerAt
        }
        val trigger = maxOf(desired, now + 300L)
        val exact = canScheduleExact()
        try {
            when {
                exact -> alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
                else -> alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
            }
        } catch (_: SecurityException) {
            runCatching { alarmManager.set(AlarmManager.RTC_WAKEUP, trigger, pi) }
        }
    }

    fun cancel(id: Long) {
        runCatching { alarmManager.cancel(pendingIntent(id)) }
    }

    suspend fun rescheduleAll() {
        val dao = db.scheduleDao()
        val now = System.currentTimeMillis()
        for (call in dao.all()) {
            if (!call.repeatDaily && call.triggerAt <= now) {
                cancel(call.id)
                // Clean up stale test rings; keep real one-shots visible as "passed" history.
                if (call.isTest) dao.delete(call.id) else if (call.enabled) dao.upsert(call.copy(enabled = false))
            } else {
                schedule(call)
            }
        }
    }

    private fun pendingIntent(id: Long): PendingIntent {
        val intent = Intent(context.applicationContext, CallAlarmReceiver::class.java).apply {
            action = CallAlarmReceiver.ACTION_CALL_ALARM
            putExtra(CallNotifier.EXTRA_SCHEDULE_ID, id)
        }
        return PendingIntent.getBroadcast(
            context.applicationContext,
            id.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}

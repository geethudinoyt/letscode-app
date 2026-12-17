package com.letscode.buddy.calls

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build

/**
 * Alarm-based keep-alive for the Control Room connection, so organizer messages and calls keep
 * waking the phone like a chat app even when the OS/OEM kills the foreground WebSocket service
 * or puts the phone into Doze:
 *
 *  - Foreground service + WebSocket: delivery in about a second while alive.
 *  - This watchdog: wakes roughly every 9 minutes (the Android limit for
 *    `setExactAndAllowWhileIdle` while idle), reconciles over HTTP (delivers anything queued and
 *    arms future items as alarms) and tries to restart the live link.
 *  - WorkManager cloud sync: 15-minute safety net.
 *  - [BootReceiver]: re-arms everything after a reboot or app update.
 *  - `onTaskRemoved` asks the watchdog for a quick 20 s check so swiping the app away is harmless.
 */
object RoomWatchdog {
    const val ACTION_WATCH = "com.letscode.buddy.action.ROOM_WATCH"
    private const val REQUEST_CODE = 6201
    const val INTERVAL_MS = 9 * 60_000L
    const val QUICK_CHECK_MS = 20_000L

    fun ensureScheduled(context: Context, delayMs: Long = INTERVAL_MS) {
        runCatching {
            val app = context.applicationContext
            val am = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val pi = PendingIntent.getBroadcast(
                app,
                REQUEST_CODE,
                Intent(app, RoomWatchReceiver::class.java).apply { action = ACTION_WATCH },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val trigger = System.currentTimeMillis() + delayMs.coerceAtLeast(5_000L)
            val exact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) am.canScheduleExactAlarms() else true
            when {
                exact && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ->
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)

                Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ->
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)

                exact -> am.setExact(AlarmManager.RTC_WAKEUP, trigger, pi)
                else -> am.set(AlarmManager.RTC_WAKEUP, trigger, pi)
            }
        }
    }

    fun quickCheck(context: Context) = ensureScheduled(context, QUICK_CHECK_MS)

    fun cancel(context: Context) {
        runCatching {
            val app = context.applicationContext
            val am = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val pi = PendingIntent.getBroadcast(
                app,
                REQUEST_CODE,
                Intent(app, RoomWatchReceiver::class.java).apply { action = ACTION_WATCH },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            am.cancel(pi)
        }
    }
}

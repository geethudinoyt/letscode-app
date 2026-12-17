package com.letscode.buddy.calls

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.letscode.buddy.ServiceLocator
import com.letscode.buddy.core.RuntimePrefs
import com.letscode.buddy.core.TimeZones
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Re-arms every enabled call after a reboot or app update, and re-plans wall-clock schedules
 * (morning briefs, autopilot breaks/meals) when the phone's time zone or clock changes while
 * "follow phone" is active. Alarms don't survive a reboot, and absolute alarm times for
 * wall-clock plans must move when the device zone changes.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val boot = action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED
        val zoneOrClock = action == Intent.ACTION_TIMEZONE_CHANGED || action == Intent.ACTION_TIME_CHANGED
        if (!boot && !zoneOrClock) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = context.applicationContext
                ServiceLocator.init(app)
                val settings = ServiceLocator.settings
                if (zoneOrClock) {
                    // Re-read the persisted timezone preference and regenerate wall-clock plans.
                    val s = settings.get()
                    RuntimePrefs.sync(app, s)
                    SystemScheduleSync.sync(
                        ServiceLocator.database,
                        settings,
                        ServiceLocator.scheduler,
                        zoneOverride = TimeZones.zoneFor(s.timezoneId),
                        forceWallClock = true,
                    )
                }
                ServiceLocator.scheduler.rescheduleAll()
                // Re-open the live Control Room link after a reboot or app update and re-arm the
                // alarm watchdog so alerts keep waking this phone even if an OEM kills the service.
                if (RuntimePrefs.backgroundLinkEnabled()) {
                    RoomWatchdog.ensureScheduled(app)
                    if (RuntimePrefs.cloudConfigured()) CloudLinkService.start(app)
                }
            } catch (_: Throwable) {
            } finally {
                runCatching { pending.finish() }
            }
        }
    }
}

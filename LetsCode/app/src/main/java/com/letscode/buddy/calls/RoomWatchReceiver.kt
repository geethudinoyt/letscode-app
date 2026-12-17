package com.letscode.buddy.calls

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.letscode.buddy.ServiceLocator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Fired by [RoomWatchdog] about every 9 minutes (and 20 s after the app is swiped from recents).
 * Reconciles the Control Room immediately even if Android refuses to start a foreground service
 * from the background, then tries to restart [CloudLinkService] and schedules the next check.
 */
class RoomWatchReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val pending = goAsync()
        WakeBriefly.acquire(app, 25_000L)
        CoroutineScope(Dispatchers.IO).launch {
            var keepWatching = false
            try {
                ServiceLocator.init(app)
                val s = ServiceLocator.settings.get()
                keepWatching = s.backgroundLink
                if (keepWatching) {
                    // HTTP reconcile works from any background context: delivers due/queued items,
                    // posts notifications or the full-screen call, and arms future items as alarms.
                    runCatching { ServiceLocator.cloudSync.syncNow() }
                    // Try to bring the live WebSocket back (may be refused if we are in the
                    // background on newer Android; the HTTP fallback above still delivered).
                    runCatching { CloudLinkService.start(app) }
                }
            } catch (_: Throwable) {
            } finally {
                if (keepWatching) RoomWatchdog.ensureScheduled(app)
                runCatching { pending.finish() }
            }
        }
    }
}

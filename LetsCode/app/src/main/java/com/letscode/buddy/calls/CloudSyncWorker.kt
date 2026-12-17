package com.letscode.buddy.calls

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.letscode.buddy.ServiceLocator

/**
 * Background sync for the Buddy Control Room (Cloudflare Worker inbox). Android's minimum
 * periodic WorkManager interval is 15 minutes; while the app is open a foreground poller
 * runs every ~15 seconds instead. Any future reminder discovered here is armed as an exact
 * local alarm, so scheduled calls/reminders still fire on time even if the next poll is late.
 */
class CloudSyncWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        ServiceLocator.init(applicationContext)
        return try {
            val outcome = ServiceLocator.cloudSync.syncNow()
            if (outcome.ok) {
                // A 15-minute safety-net sync is also a chance to revive the live WebSocket link.
                runCatching {
                    if (com.letscode.buddy.core.RuntimePrefs.backgroundLinkEnabled()) {
                        RoomWatchdog.ensureScheduled(applicationContext)
                        CloudLinkService.start(applicationContext)
                    }
                }
            }
            // Not configured yet or a permanent rejection: nothing to retry. Network-ish failures retry.
            if (outcome.ok || outcome.message.startsWith("Add your") || outcome.message.startsWith("Invalid pairing")) {
                Result.success()
            } else {
                Result.retry()
            }
        } catch (_: Throwable) {
            Result.retry()
        }
    }
}

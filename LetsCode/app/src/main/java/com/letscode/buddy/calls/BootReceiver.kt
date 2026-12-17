package com.letscode.buddy.calls

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.letscode.buddy.ServiceLocator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Re-arms every enabled call after a reboot or an app update (alarms don't survive either). */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = context.applicationContext
                ServiceLocator.init(app)
                ServiceLocator.scheduler.rescheduleAll()
                // Re-open the live Control Room link after a reboot or app update.
                if (com.letscode.buddy.core.RuntimePrefs.backgroundLinkEnabled() &&
                    com.letscode.buddy.core.RuntimePrefs.cloudConfigured()
                ) {
                    CloudLinkService.start(app)
                }
            } catch (_: Throwable) {
            } finally {
                runCatching { pending.finish() }
            }
        }
    }
}

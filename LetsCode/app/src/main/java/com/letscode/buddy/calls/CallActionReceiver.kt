package com.letscode.buddy.calls

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.letscode.buddy.ServiceLocator
import com.letscode.buddy.core.CallReason
import com.letscode.buddy.data.db.CallLogEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Handles notification actions: decline/end calls, mark reminders read, refresh the grouped summary. */
class CallActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        ServiceLocator.init(app)
        when (intent.action) {
            ACTION_END_ACTIVE_CALL -> {
                CallNotifier.cancelOngoingCall(app)
                CallCoordinator.requestEndActive()
            }

            ACTION_MARK_REMINDER_READ -> {
                val id = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)
                if (id > 0) CallNotifier.dismissReminder(app, id)
            }

            ACTION_REFRESH_REMINDER_SUMMARY -> {
                CallNotifier.refreshReminderSummary(app)
            }

            ACTION_DECLINE -> {
                CallNotifier.cancelIncoming(app)
                CallNotifier.cancelOngoingCall(app)
                CallCoordinator.consume()
                val title = intent.getStringExtra(CallNotifier.EXTRA_TITLE) ?: "Buddy"
                val subtitle = intent.getStringExtra(CallNotifier.EXTRA_SUBTITLE).orEmpty()
                val pending = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        ServiceLocator.database.callLogDao().insert(
                            CallLogEntity(
                                title = "Declined call — $title",
                                reason = CallReason.VOICE_ASK.key,
                                startedAt = System.currentTimeMillis(),
                                durationSec = 0,
                                transcript = "You declined this call. $subtitle".trim(),
                            ),
                        )
                    } catch (_: Throwable) {
                    } finally {
                        runCatching { pending.finish() }
                    }
                }
            }
        }
    }

    companion object {
        const val ACTION_DECLINE = "com.letscode.buddy.action.DECLINE_CALL"
        const val ACTION_END_ACTIVE_CALL = "com.letscode.buddy.action.END_ACTIVE_CALL"
        const val ACTION_MARK_REMINDER_READ = "com.letscode.buddy.action.MARK_REMINDER_READ"
        const val ACTION_REFRESH_REMINDER_SUMMARY = "com.letscode.buddy.action.REFRESH_REMINDER_SUMMARY"
        const val EXTRA_NOTIFICATION_ID = "notification_id"
    }
}

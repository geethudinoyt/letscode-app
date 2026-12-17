package com.letscode.buddy.calls

import android.content.Context
import android.os.PowerManager

/**
 * Short partial wake lock used while a pushed organizer message/call is being turned into a
 * notification or an incoming call from a background socket/receiver. Android may otherwise keep
 * the CPU asleep for a moment right after the socket packet arrives, delaying or dropping the
 * heads-up notification and the full-screen call on aggressive devices. The lock auto-releases
 * after [timeoutMs], so it can never leak.
 */
object WakeBriefly {
    fun acquire(context: Context, timeoutMs: Long = 15_000L) {
        runCatching {
            val pm = context.applicationContext.getSystemService(Context.POWER_SERVICE) as PowerManager
            val lock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "letscode:room-wake")
            lock.setReferenceCounted(false)
            lock.acquire(timeoutMs)
        }
    }
}

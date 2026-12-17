package com.letscode.buddy.calls

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.letscode.buddy.BuildConfig
import com.letscode.buddy.MainActivity
import com.letscode.buddy.R
import com.letscode.buddy.ServiceLocator
import com.letscode.buddy.core.RuntimePrefs
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.WebSocket

/**
 * Keeps this phone reachable from the Control Room **while the app is closed**.
 *
 * A low-priority foreground service ("Let's Code is connected") holds a WebSocket to the Worker's
 * shared room. The moment the organizer broadcasts a reminder or a Buddy call, the Worker pushes
 * it down that socket and [CloudSync] delivers it — a notification, a full-screen incoming call, or
 * a locally armed alarm — within about a second, with no app UI in the foreground. If the socket
 * drops (network change, etc.) it reconnects with backoff, falls back to HTTP reconciliation, and
 * re-syncs every 60 s as a safety net while connected.
 *
 * Started when the app opens or after a reboot / app update (if the "Stay reachable when closed"
 * switch is on, which is the default); survives the user swiping the app from recents (START_STICKY,
 * nothing in onTaskRemoved).
 */
class CloudLinkService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loopJob: Job? = null

    @Volatile
    private var socket: WebSocket? = null

    @Volatile
    private var connected = false

    override fun onCreate() {
        super.onCreate()
        ServiceLocator.init(applicationContext)
        ensureChannel()
        // Alarm-based watchdog: HTTP reconcile + attempt to revive this link if the OS kills us.
        RoomWatchdog.ensureScheduled(applicationContext)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val starting = loopJob?.isActive != true
        val status = when {
            connected -> "Connected — organizer reminders & calls arrive instantly"
            else -> "Connecting for organizer alerts…"
        }
        if (!startInForeground(status)) {
            stopSelf()
            return START_NOT_STICKY
        }
        RoomWatchdog.ensureScheduled(applicationContext)
        if (starting) loopJob = scope.launch { runLink() }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Keep running after the UI is swiped away. Also ask the watchdog for a quick 20 s check:
        // if an OEM kills this service when the task is removed, that alarm reconciles and tries
        // to bring the live link back almost immediately.
        RoomWatchdog.quickCheck(applicationContext)
    }

    override fun onDestroy() {
        connected = false
        runCatching { socket?.cancel() }
        socket = null
        loopJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    // ------------------------------------------------------------------ notification

    private fun ensureChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Background connection",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "A quiet, ongoing link for organizer reminders and Buddy calls, even when the app is closed."
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }
        nm.createNotificationChannel(channel)
    }

    private fun buildNotification(status: String): Notification {
        val open = PendingIntent.getActivity(
            this,
            6100,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_buddy)
            .setContentTitle("Let's Code is connected")
            .setContentText(status)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setOngoing(true)
            .setSilent(true)
            .setShowWhen(false)
            .setColor(Color.parseColor("#C9F73A"))
            .setContentIntent(open)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun startInForeground(status: String): Boolean = runCatching {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIF_ID, buildNotification(status), type)
    }.isSuccess

    private fun updateNotification(status: String) {
        runCatching {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(NOTIF_ID, buildNotification(status))
        }
    }

    // ------------------------------------------------------------------ link loop

    private suspend fun runLink() {
        var failures = 0
        while (currentCoroutineContext().isActive) {
            val s = runCatching { ServiceLocator.settings.get() }.getOrNull()
            if (s == null || !s.backgroundLink || !RuntimePrefs.backgroundLinkEnabled() || !RuntimePrefs.cloudConfigured()) {
                stopSelf()
                return
            }
            val cloud = ServiceLocator.cloudClient
            val sync = ServiceLocator.cloudSync
            val base = cloud.normalizeBase(s.workerUrl)
            val deviceId = cloud.normalizeCode(s.deviceId)

            // 1) Full reconcile over HTTP: presence + anything sent while we were disconnected.
            runCatching { sync.syncNow() }

            // 2) Live socket: broadcasts are pushed the instant the organizer sends them.
            val opened = CompletableDeferred<Unit>()
            val closed = CompletableDeferred<String>()
            var openedAt = 0L
            val ws = cloud.openRoomSocket(
                base = base,
                deviceId = deviceId,
                name = s.name.ifBlank { "Buddy user" },
                role = s.role,
                event = s.eventName,
                appVersion = BuildConfig.VERSION_NAME,
                onOpen = {
                    openedAt = SystemClock.elapsedRealtime()
                    opened.complete(Unit)
                },
                onItem = { item ->
                    scope.launch {
                        runCatching { sync.handleStreamedItem(item) }
                        if (BuildConfig.DEBUG) Log.d("CloudSync", "push received: ${item.kind} '${item.title}'")
                    }
                },
                onCancel = { id ->
                    scope.launch { runCatching { sync.handleCancel(id) } }
                },
                onClosed = { reason -> if (!closed.isCompleted) closed.complete(reason) },
                onHandbook = {
                    // Organizer published a handbook update or FAQ addendum: pull and re-index now.
                    scope.launch {
                        WakeBriefly.acquire(applicationContext, 25_000L)
                        runCatching { sync.syncNow() }
                    }
                },
            )
            if (ws == null) {
                failures++
                connected = false
                updateNotification("Reconnecting…")
                delay(1000L shl failures.coerceAtMost(4))
                continue
            }
            socket = ws
            val didOpen = withTimeoutOrNull(12_000) { opened.await(); true } ?: false
            if (didOpen) {
                failures = 0
                connected = true
                updateNotification("Connected — organizer reminders & calls arrive instantly")
                if (BuildConfig.DEBUG) Log.d("CloudSync", "live socket open for $deviceId")
            } else {
                connected = false
                updateNotification("Reconnecting…")
            }
            // While the socket is open, reconcile every 45 s as a safety net (also pushes profile changes).
            val resync = scope.launch {
                while (isActive) {
                    delay(45_000)
                    runCatching { sync.syncNow() }
                }
            }
            closed.await()
            resync.cancel()
            runCatching { ws.cancel() }
            socket = null
            connected = false
            val lived = if (didOpen) SystemClock.elapsedRealtime() - openedAt else 0L
            if (BuildConfig.DEBUG) Log.d("CloudSync", "live socket closed after ${lived}ms; reconnecting")
            failures = if (lived > 8000) 0 else failures + 1
            delay(if (lived > 8000) 1500 else (1000L shl failures.coerceAtMost(4)))
        }
    }

    companion object {
        const val CHANNEL_ID = "buddy_link"
        const val NOTIF_ID = 6101

        /** Start (or keep) the background link. Safe to call every time the app comes to the foreground. */
        fun start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, CloudLinkService::class.java)) }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, CloudLinkService::class.java)) }
        }
    }
}

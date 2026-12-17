package com.letscode.buddy.bridge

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
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.letscode.buddy.MainActivity
import com.letscode.buddy.R
import com.letscode.buddy.ServiceLocator

/**
 * Keeps the loopback OpenAI-compatible bridge alive while the app is in the background, with a
 * quiet ongoing notification. Users start/stop it from the AI Bridge screen.
 */
class AiBridgeService : Service() {
    override fun onCreate() {
        super.onCreate()
        ServiceLocator.init(applicationContext)
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!enterForeground("Starting AI Bridge…")) {
            stopSelf()
            return START_NOT_STICKY
        }
        val started = ServiceLocator.bridge.onServiceStart()
        if (!started) {
            stopSelf()
            return START_NOT_STICKY
        }
        updateNotification("OpenAI endpoint 127.0.0.1:${ServiceLocator.bridge.port()} · model kilo-auto/free")
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Keep serving local apps even if the user swipes the task away.
    }

    override fun onDestroy() {
        ServiceLocator.bridge.onServiceDestroyed()
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun ensureChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "AI Bridge",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Keeps the local OpenAI-compatible AI Bridge running for your app while Let's Code is in the background."
                setShowBadge(false)
                enableVibration(false)
                setSound(null, null)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(text: String): Notification {
        val open = PendingIntent.getActivity(
            this,
            6200,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_OPEN_AI_BRIDGE, true)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            this,
            6201,
            Intent(this, AiBridgeService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_buddy)
            .setContentTitle("Let's Code AI Bridge is live")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setOngoing(true)
            .setSilent(true)
            .setShowWhen(false)
            .setColor(Color.parseColor("#C9F73A"))
            .setContentIntent(open)
            .addAction(R.drawable.ic_stat_buddy, "Stop", stop)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun enterForeground(text: String): Boolean = runCatching {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIF_ID, buildNotification(text), type)
    }.isSuccess

    private fun updateNotification(text: String) {
        runCatching {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(NOTIF_ID, buildNotification(text))
        }
    }

    companion object {
        const val ACTION_START = "com.letscode.buddy.bridge.action.START"
        const val ACTION_STOP = "com.letscode.buddy.bridge.action.STOP"
        const val EXTRA_OPEN_AI_BRIDGE = "open_ai_bridge"
        private const val CHANNEL_ID = "ai_bridge"
        private const val NOTIF_ID = 6201

        fun start(context: Context) {
            val intent = Intent(context.applicationContext, AiBridgeService::class.java).setAction(ACTION_START)
            ContextCompat.startForegroundService(context.applicationContext, intent)
        }

        fun stop(context: Context) {
            runCatching { context.applicationContext.stopService(Intent(context.applicationContext, AiBridgeService::class.java)) }
        }
    }
}

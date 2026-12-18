package com.letscode.buddy.calls

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.media.AudioAttributes
import android.os.Build
import androidx.core.app.NotificationCompat
import com.letscode.buddy.MainActivity
import com.letscode.buddy.R
import com.letscode.buddy.core.CallReason
import com.letscode.buddy.core.CallRequest

/** Builds the "incoming call" notification with a full-screen intent, like a real phone call. */
object CallNotifier {
    // v2 channel ids: fresh channels pick up Buddy's custom bundled ringtone / chime on upgrade
    // (Android never changes the sound of an existing channel once it has been created).
    const val CHANNEL_CALLS = "incoming_calls_v2"
    const val CHANNEL_ONGOING_CALL = "ongoing_calls"
    const val CHANNEL_GENERAL = "buddy_updates"
    const val CHANNEL_REMINDERS = "buddy_reminders_v2"
    const val CHANNEL_ANSWERS = "buddy_answers_v2"
    const val GROUP_REMINDERS = "com.letscode.buddy.REMINDERS"
    private const val LEGACY_CHANNEL_CALLS = "incoming_calls"
    private const val LEGACY_CHANNEL_REMINDERS = "buddy_reminders"
    private const val LEGACY_CHANNEL_ANSWERS = "buddy_answers"

    /** Resource URI for a bundled raw sound, usable as a notification channel sound. */
    fun soundUri(context: Context, resId: Int) = android.net.Uri.parse("android.resource://${context.packageName}/$resId")

    const val ACTION_OPEN_CALL = "com.letscode.buddy.action.OPEN_CALL"
    const val EXTRA_TITLE = "call_title"
    const val EXTRA_SUBTITLE = "call_subtitle"
    const val EXTRA_REASON = "call_reason"
    const val EXTRA_NOTE = "call_note"
    const val EXTRA_ANSWER = "call_answer"
    const val EXTRA_SCHEDULE_ID = "call_schedule_id"

    const val NOTIF_CALL_ID = 7001
    const val NOTIF_ONGOING_ID = 7002
    private const val MISSED_NOTIF_BASE = 7050
    private const val REMINDER_NOTIF_BASE = 7300
    private const val REMINDER_SUMMARY_ID = 7399
    private const val ANSWER_NOTIF_BASE = 7800

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val calls = NotificationChannel(
            CHANNEL_CALLS,
            "Incoming buddy calls",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Rings like a phone call when the hackathon starts or a deadline is close."
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 420, 220, 420, 700)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setSound(
                soundUri(context, R.raw.buddy_ringtone),
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
        }
        val ongoing = NotificationChannel(
            CHANNEL_ONGOING_CALL,
            "Ongoing calls",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Quiet ongoing-call card shown while a Buddy call is in progress, like a phone call."
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }
        val general = NotificationChannel(
            CHANNEL_GENERAL,
            "Missed calls & updates",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Missed calls and other quiet updates from your hackathon organizers."
        }
        val reminders = NotificationChannel(
            CHANNEL_REMINDERS,
            "Reminders from Buddy",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Reminder messages from your organizers and scheduled message reminders."
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 250, 150, 250)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setSound(
                soundUri(context, R.raw.buddy_message),
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
        }
        val answers = NotificationChannel(
            CHANNEL_ANSWERS,
            "Async answers from Buddy",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Answers to questions you asked while Buddy was offline \u2014 answered in the background."
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 200, 120, 200)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setSound(
                soundUri(context, R.raw.buddy_message),
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
        }
        nm.createNotificationChannel(calls)
        nm.createNotificationChannel(ongoing)
        nm.createNotificationChannel(general)
        nm.createNotificationChannel(reminders)
        nm.createNotificationChannel(answers)
        // Remove the old v1 channels so Sound settings doesn't list duplicate Buddy channels.
        runCatching {
            nm.deleteNotificationChannel(LEGACY_CHANNEL_CALLS)
            nm.deleteNotificationChannel(LEGACY_CHANNEL_REMINDERS)
            nm.deleteNotificationChannel(LEGACY_CHANNEL_ANSWERS)
        }
    }

    fun openCallIntent(context: Context, request: CallRequest, answer: Boolean): Intent =
        Intent(context, MainActivity::class.java).apply {
            action = ACTION_OPEN_CALL
            putExtra(EXTRA_TITLE, request.title)
            putExtra(EXTRA_SUBTITLE, request.subtitle)
            putExtra(EXTRA_REASON, request.reason.key)
            putExtra(EXTRA_NOTE, request.note)
            putExtra(EXTRA_SCHEDULE_ID, request.scheduleId)
            putExtra(EXTRA_ANSWER, answer || request.autoAccept)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }

    fun showIncoming(context: Context, request: CallRequest) {
        ensureChannels(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val fullScreen = PendingIntent.getActivity(
            context, 5001, openCallIntent(context, request, answer = request.autoAccept),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val answer = PendingIntent.getActivity(
            context, 5002, openCallIntent(context, request, answer = true),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val decline = PendingIntent.getBroadcast(
            context, 5003,
            Intent(context, CallActionReceiver::class.java).apply {
                action = CallActionReceiver.ACTION_DECLINE
                putExtra(EXTRA_TITLE, request.title)
                putExtra(EXTRA_SUBTITLE, request.subtitle)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_CALLS)
            .setSmallIcon(R.drawable.ic_stat_buddy)
            .setContentTitle(request.title.ifBlank { "Buddy is calling" })
            .setContentText(request.subtitle.ifBlank { "Tap to answer" })
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .setAutoCancel(false)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setColor(Color.parseColor("#C9F73A"))
            .setColorized(false)
            .setContentIntent(answer)
            .setFullScreenIntent(fullScreen, true)
            .setTimeoutAfter(60_000L)
            .addAction(0, "Decline", decline)
            .addAction(0, "Answer", answer)
            .build()

        try {
            nm.notify(NOTIF_CALL_ID, notification)
        } catch (_: SecurityException) {
            // Notification permission missing; the in-app reliability card guides the user.
        }
    }

    /** Heads-up reminder message, grouped like chat messages from the Control Room. */
    fun showReminder(context: Context, title: String, text: String, key: String? = null) {
        ensureChannels(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val safeTitle = title.ifBlank { "Reminder from Buddy" }
        val id = REMINDER_NOTIF_BASE + ((key ?: safeTitle).hashCode() and 0x3ff)

        val open = PendingIntent.getActivity(
            context,
            5100 + id,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val markRead = PendingIntent.getBroadcast(
            context,
            5200 + id,
            Intent(context, CallActionReceiver::class.java).apply {
                action = CallActionReceiver.ACTION_MARK_REMINDER_READ
                putExtra(CallActionReceiver.EXTRA_NOTIFICATION_ID, id)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val refresh = PendingIntent.getBroadcast(
            context,
            5300 + id,
            Intent(context, CallActionReceiver::class.java).apply {
                action = CallActionReceiver.ACTION_REFRESH_REMINDER_SUMMARY
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_REMINDERS)
            .setSmallIcon(R.drawable.ic_stat_buddy)
            .setContentTitle(safeTitle)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setColor(Color.parseColor("#C9F73A"))
            .setGroup(GROUP_REMINDERS)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            .setContentIntent(open)
            .setDeleteIntent(refresh)
            .addAction(0, "Mark as read", markRead)
            .build()
        try {
            nm.notify(id, notification)
            refreshReminderSummary(context)
        } catch (_: SecurityException) {
            // Notification permission missing; organizer broadcasts still sync to the app.
        }
    }

    /** Keeps a WhatsApp-style stacked summary in sync with the currently visible reminder cards. */
    fun refreshReminderSummary(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val active = runCatching { nm.activeNotifications?.toList().orEmpty() }
            .getOrDefault(emptyList())
            .filter { it.notification.group == GROUP_REMINDERS && it.id != REMINDER_SUMMARY_ID }
        if (active.isEmpty()) {
            runCatching { nm.cancel(REMINDER_SUMMARY_ID) }
            return
        }
        val ordered = active.sortedBy { it.postTime }
        val latest = ordered.last()
        val latestTitle = latest.notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val latestText = latest.notification.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val open = PendingIntent.getActivity(
            context,
            5199,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val inbox = NotificationCompat.InboxStyle()
            .setBigContentTitle("Let's Code updates")
            .setSummaryText("${ordered.size} notification${if (ordered.size == 1) "" else "s"}")
        ordered.takeLast(5).forEach { sbn ->
            val title = sbn.notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
            val body = sbn.notification.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
            if (title.isNotBlank() || body.isNotBlank()) inbox.addLine(listOf(title, body).filter { it.isNotBlank() }.joinToString(" · "))
        }
        val summary = NotificationCompat.Builder(context, CHANNEL_REMINDERS)
            .setSmallIcon(R.drawable.ic_stat_buddy)
            .setContentTitle("Let's Code updates")
            .setContentText("$latestTitle${if (latestText.isBlank()) "" else " · $latestText"}")
            .setStyle(inbox)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setGroup(GROUP_REMINDERS)
            .setGroupSummary(true)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setColor(Color.parseColor("#C9F73A"))
            .setContentIntent(open)
            .build()
        try {
            nm.notify(REMINDER_SUMMARY_ID, summary)
        } catch (_: SecurityException) {
        }
    }

    fun dismissReminder(context: Context, notificationId: Int) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        runCatching { nm.cancel(notificationId) }
        refreshReminderSummary(context)
    }

    /** WhatsApp-style ongoing call card; tapping returns to the call and Hang up ends it. */
    fun showOngoingCall(context: Context, title: String, subtitle: String) {
        ensureChannels(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val open = PendingIntent.getActivity(
            context,
            5004,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val end = PendingIntent.getBroadcast(
            context,
            5005,
            Intent(context, CallActionReceiver::class.java).apply {
                action = CallActionReceiver.ACTION_END_ACTIVE_CALL
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ONGOING_CALL)
            .setSmallIcon(R.drawable.ic_stat_buddy)
            .setContentTitle("Buddy call in progress")
            .setContentText(title.ifBlank { "Buddy" })
            .setSubText(subtitle.take(120))
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setAutoCancel(false)
            .setSilent(true)
            .setShowWhen(true)
            .setWhen(System.currentTimeMillis())
            .setUsesChronometer(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setColor(Color.parseColor("#C9F73A"))
            .setContentIntent(open)
            .addAction(0, "Hang up", end)
            .build()
        try {
            nm.notify(NOTIF_ONGOING_ID, notification)
        } catch (_: SecurityException) {
        }
    }

    fun cancelOngoingCall(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        runCatching { nm.cancel(NOTIF_ONGOING_ID) }
    }

    /** Missed-call card with a one-tap Call back action, shown when a ring times out. */
    fun showMissedCall(context: Context, request: CallRequest) {
        ensureChannels(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val callBack = PendingIntent.getActivity(
            context,
            5400 + (request.title.hashCode() and 0x3ff),
            openCallIntent(context, request, answer = false),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_GENERAL)
            .setSmallIcon(R.drawable.ic_stat_buddy)
            .setContentTitle("Missed call from ${request.title.ifBlank { "Buddy" }}")
            .setContentText(request.subtitle.ifBlank { "Tap to call back" })
            .setStyle(NotificationCompat.BigTextStyle().bigText(request.subtitle.ifBlank { "Tap to call back" }))
            .setCategory("missed_call")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setColor(Color.parseColor("#C9F73A"))
            .setContentIntent(callBack)
            .addAction(0, "Call back", callBack)
            .build()
        try {
            nm.notify(MISSED_NOTIF_BASE + (request.title.hashCode() and 0x3ff), notification)
        } catch (_: SecurityException) {
        }
    }

    fun cancelIncoming(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(NOTIF_CALL_ID)
    }

    fun showSimple(context: Context, title: String, text: String) {
        ensureChannels(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val n = NotificationCompat.Builder(context, CHANNEL_GENERAL)
            .setSmallIcon(R.drawable.ic_stat_buddy)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        try {
            nm.notify(title.hashCode(), n)
        } catch (_: SecurityException) {
        }
    }

    /**
     * Async Q&A finished in the background: posts a heads-up notification with the question and
     * answer so the participant gets it even when the app is closed.
     */
    fun showAnswer(context: Context, question: String, answer: String, questionId: Long) {
        ensureChannels(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val clean = com.letscode.buddy.ai.Prompting.stripForSpeech(answer).ifBlank { "Buddy has an answer for you." }
        val open = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra("open_chat", true)
        }
        val pi = PendingIntent.getActivity(
            context,
            5600 + (questionId % 200).toInt(),
            open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(context, CHANNEL_ANSWERS)
            .setSmallIcon(R.drawable.ic_stat_buddy)
            .setContentTitle("Buddy answered your question")
            .setContentText(clean.take(140))
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "You asked: \u201c${question.take(180)}\u201d\n\n${clean.take(700)}",
                ),
            )
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setContentIntent(pi)
            .build()
        try {
            nm.notify(ANSWER_NOTIF_BASE + (questionId % 500).toInt(), n)
        } catch (_: SecurityException) {
        }
    }

    fun reasonOrVoice(key: String?): CallReason = CallReason.fromKey(key)
}

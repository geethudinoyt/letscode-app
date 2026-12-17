package com.letscode.buddy

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.letscode.buddy.calls.CallNotifier
import com.letscode.buddy.core.CallReason
import com.letscode.buddy.core.CallRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class CallNotifierTest {
    private lateinit var context: Context
    private lateinit var nm: NotificationManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancelAll()
        CallNotifier.ensureChannels(context)
    }

    @Test
    fun remindersAreGroupedWithSummaryAndCanBeMarkedRead() {
        CallNotifier.showReminder(context, "Pitch clinic", "Starts in 10 minutes", "item-1")
        CallNotifier.showReminder(context, "Submission deadline", "Upload before 09:00", "item-2")

        val first = shadowOf(nm).allNotifications.toList()
        val summary = first.firstOrNull {
            it.group == CallNotifier.GROUP_REMINDERS &&
                it.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() == "Let's Code updates"
        }
        assertNotNull(summary)
        assertTrue(summary!!.flags and Notification.FLAG_GROUP_SUMMARY != 0)
        val children = first.filter { it.group == CallNotifier.GROUP_REMINDERS && it !== summary }
        assertEquals(2, children.size)

        // Dismiss one child using the same "Mark as read" path as the notification action.
        val active1 = shadowOf(nm).activeNotifications
        val firstChildId = active1.first {
            it.notification.group == CallNotifier.GROUP_REMINDERS &&
                it.notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() != "Let's Code updates"
        }.id
        CallNotifier.dismissReminder(context, firstChildId)

        val afterOne = shadowOf(nm).allNotifications.toList()
        val summaryAfterOne = afterOne.firstOrNull {
            it.group == CallNotifier.GROUP_REMINDERS &&
                it.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() == "Let's Code updates"
        }
        assertNotNull(summaryAfterOne)
        assertEquals(1, afterOne.count { it.group == CallNotifier.GROUP_REMINDERS && it !== summaryAfterOne })

        val remainingId = shadowOf(nm).activeNotifications.first {
            it.notification.group == CallNotifier.GROUP_REMINDERS &&
                it.notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() != "Let's Code updates"
        }.id
        CallNotifier.dismissReminder(context, remainingId)

        val afterAll = shadowOf(nm).allNotifications.toList()
        assertTrue(afterAll.none { it.group == CallNotifier.GROUP_REMINDERS })
    }

    @Test
    fun ongoingAndMissedCallNotificationsHaveTheRightShape() {
        val request = CallRequest(
            title = "Demo Day briefing",
            subtitle = "Meet in Hall B",
            reason = CallReason.CLOUD_CALL,
            note = "The expo floor opens at 5 PM.",
        )
        CallNotifier.showOngoingCall(context, request.title, request.subtitle)

        val ongoing = shadowOf(nm).getNotification(CallNotifier.NOTIF_ONGOING_ID)
        assertNotNull(ongoing)
        assertEquals("Buddy call in progress", ongoing!!.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())
        assertEquals(Notification.CATEGORY_CALL, ongoing.category)
        assertTrue(ongoing.flags and Notification.FLAG_ONGOING_EVENT != 0)
        assertEquals(1, ongoing.actions?.size)

        CallNotifier.showMissedCall(context, request)
        val missed = shadowOf(nm).allNotifications.firstOrNull { it.category == "missed_call" }
        assertNotNull(missed)
        assertEquals(
            "Missed call from Demo Day briefing",
            missed!!.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
        )
        assertEquals(1, missed.actions?.size)

        CallNotifier.cancelOngoingCall(context)
        assertNull(shadowOf(nm).getNotification(CallNotifier.NOTIF_ONGOING_ID))
    }
}

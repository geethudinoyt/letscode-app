package com.letscode.buddy.core

enum class CallReason(val key: String) {
    EVENT_START("event_start"),
    DEADLINE_6H("deadline_6h"),
    DEADLINE_2H("deadline_2h"),
    DEADLINE_30M("deadline_30m"),
    DAILY_BRIEF("daily_brief"),
    CUSTOM("custom"),
    VOICE_ASK("voice_ask"),
    TEST("test"),

    /** Ringing phone call sent from the Cloudflare control-room website. */
    CLOUD_CALL("cloud_call"),

    /** Scheduled reminder message sent from the control-room website (delivered as a notification). */
    CLOUD_MESSAGE("cloud_message"),

    /** Reminder created by the participant talking/typing to Buddy Agent. */
    AGENT("agent"),

    /** Stretch / hydration break call (autopilot or "break in 30 minutes"). */
    BREAK("break"),

    /** Focus / pomodoro session check-in calls. */
    FOCUS("focus"),

    /** Breakfast, lunch, dinner or midnight fuel call from the autopilot. */
    MEAL("meal"),

    /** Milestone call from the hackathon autopilot (team check-in, checkpoint, demo, ...). */
    MILESTONE("milestone");

    companion object {
        fun fromKey(key: String?): CallReason = entries.firstOrNull { it.key == key } ?: VOICE_ASK
    }
}

/** A request to ring the full-screen "incoming call" experience. */
data class CallRequest(
    val title: String,
    val subtitle: String = "",
    val reason: CallReason = CallReason.VOICE_ASK,
    val autoAccept: Boolean = false,
    val note: String = "",
    val scheduleId: Long = -1L,
)

/** Participant-only app: every install uses the participant role. */
val ROLES = listOf("Participant")

package com.letscode.buddy.core

enum class CallReason(val key: String) {
    EVENT_START("event_start"),
    DEADLINE_2H("deadline_2h"),
    DEADLINE_30M("deadline_30m"),
    DAILY_BRIEF("daily_brief"),
    CUSTOM("custom"),
    VOICE_ASK("voice_ask"),
    TEST("test"),

    /** Ringing phone call sent from the Cloudflare control-room website. */
    CLOUD_CALL("cloud_call"),

    /** Scheduled reminder message sent from the control-room website (delivered as a notification). */
    CLOUD_MESSAGE("cloud_message");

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

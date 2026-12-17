package com.letscode.buddy.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "documents")
data class DocumentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val kind: String,
    val pageCount: Int,
    val chunkCount: Int,
    val charCount: Int,
    val addedAt: Long,
    val sizeBytes: Long = 0,
)

@Entity(tableName = "chunks", indices = [Index("docId")])
data class ChunkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val docId: Long,
    val page: Int,
    val ord: Int,
    val text: String,
)

@Entity(tableName = "messages", indices = [Index("docId")])
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val docId: Long,
    val role: String, // "user" | "assistant"
    val content: String,
    val citations: String = "", // comma separated page numbers
    val createdAt: Long,
    /** Human-readable label of the engine that produced an assistant message. */
    val engine: String = "",
) {
    fun citationList(): List<Int> = citations.split(',').mapNotNull { it.trim().toIntOrNull() }
}

@Entity(tableName = "call_logs")
data class CallLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val reason: String,
    val startedAt: Long,
    val durationSec: Int,
    val transcript: String,
)

@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val detail: String = "",
    val done: Boolean = false,
    val dueAt: Long? = null,
    val source: String = "MANUAL", // "AI" | "MANUAL"
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "scheduled_calls")
data class ScheduledCallEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val key: String,
    val title: String,
    val subtitle: String,
    val reason: String,
    val triggerAt: Long,
    val repeatDaily: Boolean = false,
    val enabled: Boolean = true,
    val isTest: Boolean = false,
    val minuteOfDay: Int = -1,
    val note: String = "",
)

/**
 * A reminder or call created from the Buddy Control Room website (Cloudflare Worker).
 * [status] is one of "pending", "scheduled", "delivered", "cancelled".
 */
@Entity(tableName = "cloud_events")
data class CloudEventEntity(
    @PrimaryKey val id: String,
    val kind: String, // "message" | "call"
    val title: String,
    val body: String,
    val at: Long,
    val receivedAt: Long,
    val status: String,
)

/**
 * A question queued for background ("async") answering: when Buddy can't answer right now
 * (offline, cloud unreachable and no on-device model installed) the question is saved here and
 * a WorkManager job answers it as soon as a model or connection is available, then notifies.
 * [status] is "pending", "answered" or "failed".
 */
@Entity(tableName = "async_questions", indices = [Index("status"), Index("docId")])
data class AsyncQuestionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val docId: Long,
    val question: String,
    val status: String = "pending",
    val answer: String = "",
    val citations: String = "",
    val engine: String = "",
    val error: String = "",
    val attempts: Int = 0,
    val createdAt: Long,
    val answeredAt: Long = 0L,
)

/**
 * A question Buddy couldn't answer from the handbook — a concrete "handbook gap" surfaced in
 * the app and synced to the organizer Control Room so organizers know what to update.
 */
@Entity(tableName = "handbook_gaps", indices = [Index("normKey"), Index("synced")])
data class HandbookGapEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val normKey: String,
    val question: String,
    val docTitle: String,
    val count: Int = 1,
    val createdAt: Long,
    val lastAskedAt: Long,
    val synced: Boolean = false,
)

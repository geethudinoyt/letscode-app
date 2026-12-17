package com.letscode.buddy.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface DocumentDao {
    @Query("SELECT * FROM documents ORDER BY addedAt DESC")
    fun observeAll(): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE id = :id")
    suspend fun get(id: Long): DocumentEntity?

    @Query("SELECT * FROM documents ORDER BY addedAt DESC LIMIT 1")
    suspend fun latest(): DocumentEntity?

    @Insert
    suspend fun insert(doc: DocumentEntity): Long

    @Query("DELETE FROM documents WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface ChunkDao {
    @Query("SELECT * FROM chunks WHERE docId = :docId ORDER BY ord")
    suspend fun forDoc(docId: Long): List<ChunkEntity>

    @Insert
    suspend fun insertAll(chunks: List<ChunkEntity>)

    @Query("DELETE FROM chunks WHERE docId = :docId")
    suspend fun deleteForDoc(docId: Long)
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE docId = :docId ORDER BY id")
    fun observe(docId: Long): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages ORDER BY id DESC LIMIT 30")
    fun observeRecent(): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE docId = :docId ORDER BY id DESC LIMIT :limit")
    suspend fun recent(docId: Long, limit: Int): List<MessageEntity>

    @Insert
    suspend fun insert(message: MessageEntity): Long

    @Query("DELETE FROM messages WHERE docId = :docId")
    suspend fun clear(docId: Long)
}

@Dao
interface CallLogDao {
    @Query("SELECT * FROM call_logs ORDER BY startedAt DESC LIMIT 40")
    fun observeAll(): Flow<List<CallLogEntity>>

    @Insert
    suspend fun insert(log: CallLogEntity): Long
}

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks ORDER BY done ASC, CASE WHEN dueAt IS NULL THEN 1 ELSE 0 END, dueAt ASC, id ASC")
    fun observeAll(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks")
    suspend fun all(): List<TaskEntity>

    @Insert
    suspend fun insert(task: TaskEntity): Long

    @Insert
    suspend fun insertAll(tasks: List<TaskEntity>)

    @Update
    suspend fun update(task: TaskEntity)

    @Delete
    suspend fun delete(task: TaskEntity)

    @Query("UPDATE tasks SET done = :done WHERE id = :id")
    suspend fun setDone(id: Long, done: Boolean)

    @Query("DELETE FROM tasks WHERE source = :source")
    suspend fun deleteBySource(source: String)
}

@Dao
interface ScheduleDao {
    @Query("SELECT * FROM scheduled_calls ORDER BY triggerAt ASC")
    fun observeAll(): Flow<List<ScheduledCallEntity>>

    @Query("SELECT * FROM scheduled_calls ORDER BY triggerAt ASC")
    suspend fun all(): List<ScheduledCallEntity>

    @Query("SELECT * FROM scheduled_calls WHERE id = :id")
    suspend fun get(id: Long): ScheduledCallEntity?

    @Query("SELECT * FROM scheduled_calls WHERE `key` = :key LIMIT 1")
    suspend fun byKey(key: String): ScheduledCallEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(call: ScheduledCallEntity): Long

    @Query("DELETE FROM scheduled_calls WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface CloudEventDao {
    @Query("SELECT * FROM cloud_events ORDER BY at DESC")
    fun observeAll(): Flow<List<CloudEventEntity>>

    @Query("SELECT * FROM cloud_events WHERE id = :id")
    suspend fun get(id: String): CloudEventEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(event: CloudEventEntity)

    @Query("UPDATE cloud_events SET status = :status WHERE id = :id")
    suspend fun updateStatus(id: String, status: String)

    @Query("DELETE FROM cloud_events WHERE receivedAt < :cutoff")
    suspend fun deleteOlderThan(cutoff: Long)

    @Query("DELETE FROM cloud_events")
    suspend fun clear()
}

@Dao
interface AsyncQuestionDao {
    @Query("SELECT * FROM async_questions WHERE docId = :docId AND status != 'answered' ORDER BY id ASC")
    fun observeOpen(docId: Long): Flow<List<AsyncQuestionEntity>>

    @Query("SELECT * FROM async_questions WHERE status = 'pending' ORDER BY id ASC LIMIT :limit")
    suspend fun pending(limit: Int): List<AsyncQuestionEntity>

    @Query("SELECT * FROM async_questions WHERE id = :id")
    suspend fun get(id: Long): AsyncQuestionEntity?

    @Insert
    suspend fun insert(question: AsyncQuestionEntity): Long

    @Query("UPDATE async_questions SET status = 'answered', answer = :answer, citations = :citations, engine = :engine, error = '', answeredAt = :answeredAt WHERE id = :id")
    suspend fun markAnswered(id: Long, answer: String, citations: String, engine: String, answeredAt: Long)

    @Query("UPDATE async_questions SET status = 'failed', error = :error, attempts = :attempts WHERE id = :id")
    suspend fun markFailed(id: Long, error: String, attempts: Int)

    @Query("UPDATE async_questions SET error = :error, attempts = :attempts WHERE id = :id AND status = 'pending'")
    suspend fun bumpAttempt(id: Long, error: String, attempts: Int)

    @Query("UPDATE async_questions SET status = 'pending', error = '', attempts = 0 WHERE id = :id")
    suspend fun retry(id: Long)

    @Query("DELETE FROM async_questions WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM async_questions WHERE docId = :docId")
    suspend fun deleteForDoc(docId: Long)
}

@Dao
interface HandbookGapDao {
    @Query("SELECT * FROM handbook_gaps ORDER BY count DESC, lastAskedAt DESC LIMIT :limit")
    fun observeTop(limit: Int): Flow<List<HandbookGapEntity>>

    @Query("SELECT * FROM handbook_gaps WHERE normKey = :normKey LIMIT 1")
    suspend fun byKey(normKey: String): HandbookGapEntity?

    @Insert
    suspend fun insert(gap: HandbookGapEntity): Long

    @Update
    suspend fun update(gap: HandbookGapEntity)

    @Query("SELECT * FROM handbook_gaps WHERE synced = 0 ORDER BY lastAskedAt ASC LIMIT :limit")
    suspend fun unsynced(limit: Int): List<HandbookGapEntity>

    @Query("UPDATE handbook_gaps SET synced = 1 WHERE id IN (:ids)")
    suspend fun markSynced(ids: List<Long>)

    @Query("SELECT COUNT(*) FROM handbook_gaps")
    suspend fun count(): Int

    @Query("DELETE FROM handbook_gaps")
    suspend fun clear()
}

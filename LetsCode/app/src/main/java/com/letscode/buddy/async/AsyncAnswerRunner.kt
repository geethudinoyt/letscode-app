package com.letscode.buddy.async

import android.content.Context
import com.letscode.buddy.ai.AnswerGaps
import com.letscode.buddy.ai.BuddyAnswer
import com.letscode.buddy.ai.ModelNotReadyException
import com.letscode.buddy.calls.CallNotifier
import com.letscode.buddy.data.db.AppDatabase
import com.letscode.buddy.data.db.DocumentEntity
import com.letscode.buddy.data.db.MessageEntity
import kotlinx.coroutines.CancellationException

data class AsyncRunSummary(
    val answered: Int,
    val failed: Int,
    val retried: Int,
    val shouldRetry: Boolean,
)

/**
 * Answers questions that were queued for background ("async") answering. Used by
 * [AsyncAnswerWorker] and directly unit/integration tested with a fake `ask` function.
 *
 * For each pending question: loads its handbook, asks the grounded Q&A engine (cloud when
 * reachable, otherwise the optional on-device model), appends the assistant message to the
 * chat thread, marks the queue row answered, records a handbook gap if the handbook had no
 * answer, and posts a notification. Offline/no-model errors keep the question pending with
 * backoff until [attemptLimit], then mark it failed so the chat can offer Retry.
 */
object AsyncAnswerRunner {
    const val MAX_PER_RUN = 3
    const val MAX_ATTEMPTS = 10

    /** True for "try again later" failures (offline, cloud unreachable, model not installed). */
    fun isQueueable(error: Throwable): Boolean {
        if (error is ModelNotReadyException) return true
        val m = error.message ?: return false
        return m.contains("Cloud AI couldn't be reached", ignoreCase = true) ||
            m.contains("couldn't be reached", ignoreCase = true) ||
            m.contains("no on-device model", ignoreCase = true) ||
            m.contains("timeout", ignoreCase = true) ||
            m.contains("timed out", ignoreCase = true) ||
            m.contains("network", ignoreCase = true) ||
            m.contains("Failed to connect", ignoreCase = true) ||
            m.contains("Unable to resolve host", ignoreCase = true)
    }

    suspend fun processPending(
        context: Context,
        db: AppDatabase,
        ask: suspend (DocumentEntity, String) -> BuddyAnswer,
        maxItems: Int = MAX_PER_RUN,
        attemptLimit: Int = MAX_ATTEMPTS,
        now: () -> Long = { System.currentTimeMillis() },
        notify: (question: String, answer: String, id: Long) -> Unit = { q, a, id -> CallNotifier.showAnswer(context, q, a, id) },
        /** General-knowledge answerer used for no-handbook questions (docId == 0) and as a fallback when the handbook doesn't cover a question. */
        askGeneral: (suspend (String) -> BuddyAnswer)? = null,
    ): AsyncRunSummary {
        val dao = db.asyncQuestionDao()
        val batch = dao.pending(maxItems)
        var answered = 0
        var failed = 0
        var retried = 0
        for (q in batch) {
            val ts = now()
            val doc = if (q.docId > 0) db.documentDao().get(q.docId) else null
            if (q.docId > 0 && doc == null && askGeneral == null) {
                dao.markFailed(q.id, "That handbook was removed from your library. Load a handbook and ask again.", q.attempts + 1)
                failed++
                continue
            }
            try {
                var gapTitle: String? = null
                val answer: BuddyAnswer = if (doc != null) {
                    val grounded = ask(doc, q.question)
                    if (AnswerGaps.isNotFound(grounded) && askGeneral != null) {
                        // The handbook doesn't cover it. Still record the gap so organizers can improve
                        // the handbook, but answer the participant using general AI instead of refusing.
                        gapTitle = doc.title
                        try {
                            askGeneral(q.question)
                        } catch (c: CancellationException) {
                            throw c
                        } catch (t: Throwable) {
                            if (isQueueable(t)) throw t
                            grounded
                        }
                    } else {
                        if (AnswerGaps.isNotFound(grounded)) gapTitle = doc.title
                        grounded
                    }
                } else if (askGeneral != null) {
                    askGeneral(q.question)
                } else {
                    throw ModelNotReadyException()
                }
                val finalText = answer.text.ifBlank { "I couldn't find that in the handbook." }
                db.messageDao().insert(
                    MessageEntity(
                        docId = q.docId,
                        role = "assistant",
                        content = finalText,
                        citations = answer.citations.joinToString(","),
                        createdAt = ts,
                        engine = answer.engine.ifBlank { "Buddy" } + " \u00b7 async",
                    ),
                )
                dao.markAnswered(q.id, finalText, answer.citations.joinToString(","), answer.engine, ts)
                gapTitle?.let { title -> runCatching { AnswerGaps.record(db, title, q.question, ts) } }
                runCatching { notify(q.question, finalText, q.id) }
                answered++
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                val attempts = q.attempts + 1
                if (!isQueueable(t) || attempts >= attemptLimit) {
                    dao.markFailed(q.id, friendly(t), attempts)
                    failed++
                } else {
                    dao.bumpAttempt(q.id, friendly(t), attempts)
                    retried++
                }
            }
        }
        val morePending = dao.pending(1).isNotEmpty()
        return AsyncRunSummary(
            answered = answered,
            failed = failed,
            retried = retried,
            shouldRetry = retried > 0 || morePending,
        )
    }

    fun friendly(t: Throwable): String = when (t) {
        is ModelNotReadyException ->
            "No AI brain was available when I tried to answer. Check your connection or download the optional offline model, then tap Retry."
        else -> (t.message ?: "Couldn't reach Buddy to answer this yet.").take(180)
    }
}

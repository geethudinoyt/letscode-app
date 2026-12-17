package com.letscode.buddy.ai

import com.letscode.buddy.data.db.AppDatabase
import com.letscode.buddy.data.db.HandbookGapEntity
import java.util.Locale

/**
 * Detects answers where Buddy honestly said "I couldn't find that" (no page citations) and
 * records the question as a handbook gap. Gaps are shown in the library and synced to the
 * organizer Control Room so organizers can update the handbook where participants are stuck.
 */
object AnswerGaps {
    private val NOT_FOUND = Regex(
        """^\s*i\s+(?:couldn['\u2019]?t|could\s+not|cannot|can['\u2019]?t)\s+find\b|""" +
            """\bcouldn['\u2019]?t\s+find\s+that\b|""" +
            """\bnot\s+(?:in|found\s+in)\s+(?:the\s+)?(?:document|handbook|excerpts?)\b|""" +
            """\bdon['\u2019]?t\s+(?:have|know)\b[^\n]{0,40}\b(?:handbook|document|answer)\b""",
        RegexOption.IGNORE_CASE,
    )

    /** True when the final answer is an honest "couldn't find it" with no citations. */
    fun isNotFound(answer: BuddyAnswer): Boolean =
        answer.citations.isEmpty() && NOT_FOUND.containsMatchIn(answer.text.trim())

    fun normKey(question: String): String =
        question.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9 ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(120)

    /** Records (or bumps) a gap for [question] in the local database. */
    suspend fun record(db: AppDatabase, docTitle: String, question: String, now: Long = System.currentTimeMillis()) {
        val cleanQ = question.trim().replace(Regex("\\s+"), " ").take(200)
        if (cleanQ.length < 3) return
        val key = normKey(cleanQ)
        if (key.isEmpty()) return
        val dao = db.handbookGapDao()
        val existing = dao.byKey(key)
        if (existing != null) {
            dao.update(
                existing.copy(
                    count = existing.count + 1,
                    lastAskedAt = now,
                    synced = false,
                    docTitle = docTitle.ifBlank { existing.docTitle }.take(80),
                ),
            )
        } else {
            dao.insert(
                HandbookGapEntity(
                    normKey = key,
                    question = cleanQ,
                    docTitle = docTitle.take(80),
                    count = 1,
                    createdAt = now,
                    lastAskedAt = now,
                    synced = false,
                ),
            )
        }
    }
}

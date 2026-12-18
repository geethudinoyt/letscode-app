package com.letscode.buddy.calls

import android.content.Context
import com.letscode.buddy.ServiceLocator
import com.letscode.buddy.ai.Chunker
import com.letscode.buddy.core.HandbookHealthAnalyzer
import com.letscode.buddy.data.SettingsStore
import com.letscode.buddy.data.db.AppDatabase
import com.letscode.buddy.data.db.ChunkEntity
import com.letscode.buddy.data.db.DocumentEntity
import com.letscode.buddy.net.CloudFeed

/**
 * Applies an organizer-published handbook version and/or Organizer FAQ addenda fetched from the
 * Control Room. The combined text is re-indexed on-device as the organizer handbook document
 * (replacing its chunks in place so chats keep working), set active when appropriate, and the
 * phone records the synced signature so the next join doesn't download it again.
 */
object OrganizerHandbookSync {
    suspend fun apply(
        context: Context,
        db: AppDatabase,
        settings: SettingsStore,
        feed: CloudFeed,
        now: Long = System.currentTimeMillis(),
    ): Boolean {
        val hb = feed.handbook
        val addenda = feed.addenda
        if (hb == null && addenda.isEmpty()) return false
        val sig = feed.handbookSig.ifBlank { "${hb?.version ?: 0}:${addenda.size}" }
        val s = settings.get()
        if (sig.isNotBlank() && sig == s.syncedHandbookSig) return false

        val baseText = hb?.text?.trim().orEmpty()
        val baseTitle = hb?.title?.trim().orEmpty()
        val faqBlock = buildString {
            append("ORGANIZER FAQ \u2014 LIVE ANSWERS FROM YOUR ORGANIZERS\n")
            for (a in addenda) {
                val q = a.question.replace(Regex("\\s+"), " ").trim().take(240)
                val ans = a.answer.replace(Regex("\\s+"), " ").trim().take(600)
                if (q.isNotEmpty() && ans.isNotEmpty()) {
                    append("Question: ").append(q).append('\n')
                    append("Answer: ").append(ans).append("\n\n")
                }
            }
        }.trim()
        val combined = listOf(baseText, faqBlock).filter { it.isNotBlank() }.joinToString("\n\n").trim()
        if (combined.length < 20) return false
        val title = (baseTitle.ifBlank { "Organizer Handbook" } + if (addenda.isNotEmpty()) " + Organizer FAQ" else "").take(80)

        val extracted = ServiceLocator.importer.fromPastedText(title, combined)
        val chunks = Chunker.chunkPages(extracted.pages)
        if (chunks.isEmpty()) return false

        val oldId = s.syncedHandbookDocId
        val oldDoc = if (oldId > 0) runCatching { db.documentDao().get(oldId) }.getOrNull() else null
        val docId: Long
        if (oldDoc != null) {
            // Update in place: same document id keeps existing chat history and active selection.
            db.chunkDao().deleteForDoc(oldId)
            db.documentDao().delete(oldId)
            db.documentDao().insert(
                DocumentEntity(
                    id = oldId,
                    title = extracted.title.take(80),
                    kind = extracted.kind,
                    pageCount = extracted.pages.size,
                    chunkCount = chunks.size,
                    charCount = extracted.charCount,
                    addedAt = now,
                    sizeBytes = extracted.sizeBytes,
                ),
            )
            db.chunkDao().insertAll(chunks.map { ChunkEntity(docId = oldId, page = it.page, ord = it.ord, text = it.text) })
            docId = oldId
        } else {
            docId = db.documentDao().insert(
                DocumentEntity(
                    title = extracted.title.take(80),
                    kind = extracted.kind,
                    pageCount = extracted.pages.size,
                    chunkCount = chunks.size,
                    charCount = extracted.charCount,
                    addedAt = now,
                    sizeBytes = extracted.sizeBytes,
                ),
            )
            db.chunkDao().insertAll(chunks.map { ChunkEntity(docId = docId, page = it.page, ord = it.ord, text = it.text) })
        }

        val oldActive = s.activeDocId
        val oldActiveExists = oldActive > 0 && runCatching { db.documentDao().get(oldActive) != null }.getOrDefault(false)
        // On upgrade, an older bundled "HackNite 2026 Handbook" sample may still be active.
        // The synced official handbook is newer, so activate it instead of leaving stale facts in front.
        val activeIsOldSample = oldActive > 0 && oldActive != docId &&
            runCatching { db.documentDao().get(oldActive)?.title?.startsWith("HackNite 2026 Handbook") == true }.getOrDefault(false)
        val shouldActivate = oldActive <= 0L || oldActive == oldId || !oldActiveExists || activeIsOldSample
        settings.update {
            it.copy(
                syncedHandbookSig = sig,
                syncedHandbookDocId = docId,
                activeDocId = if (shouldActivate) docId else it.activeDocId,
            )
        }
        runCatching {
            val health = HandbookHealthAnalyzer.analyze(
                extracted.pages.mapIndexed { index, text -> (index + 1) to text },
                now,
                chunks.size,
            )
            CallNotifier.showSimple(
                context,
                when {
                    addenda.isNotEmpty() && baseText.isNotBlank() -> "Handbook + Organizer FAQ updated"
                    baseText.isBlank() -> "Organizer FAQ updated"
                    else -> "Handbook updated by organizers"
                },
                "New version v${hb?.version ?: 0} is indexed on your phone (${health.score}% health). Tap to ask Buddy.",
            )
        }
        return true
    }
}

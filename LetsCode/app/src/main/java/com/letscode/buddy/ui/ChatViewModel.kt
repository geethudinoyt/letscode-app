package com.letscode.buddy.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.letscode.buddy.ServiceLocator
import com.letscode.buddy.agent.BuddyAgent
import com.letscode.buddy.ai.AnswerGaps
import com.letscode.buddy.ai.ModelNotReadyException
import com.letscode.buddy.ai.Prompting
import com.letscode.buddy.async.AsyncAnswerRunner
import com.letscode.buddy.async.AsyncAnswerWorker
import com.letscode.buddy.data.db.AsyncQuestionEntity
import com.letscode.buddy.data.db.MessageEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModel(application: Application) : AndroidViewModel(application) {
    private val db = ServiceLocator.database
    private val engine = ServiceLocator.buddy

    /** Document conversation id; `0` is the handbook-free agent thread. */
    private val _docId = MutableStateFlow(0L)
    val docId: StateFlow<Long> = _docId.asStateFlow()

    val messages: StateFlow<List<MessageEntity>> = _docId
        .flatMapLatest { id -> db.messageDao().observe(if (id > 0) id else 0L) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Questions waiting for (or failed to get) a background answer in this thread. */
    val pendingQuestions: StateFlow<List<AsyncQuestionEntity>> = _docId
        .flatMapLatest { id -> db.asyncQuestionDao().observeOpen(if (id > 0) id else 0L) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    data class GenState(
        val generating: Boolean = false,
        val streamingText: String = "",
        val error: String? = null,
    )

    private val _gen = MutableStateFlow(GenState())
    val gen: StateFlow<GenState> = _gen.asStateFlow()

    private val _queuedQuestion = MutableStateFlow<String?>(null)
    val queuedQuestion: StateFlow<String?> = _queuedQuestion.asStateFlow()

    private var job: Job? = null

    /** Incremented for every new request / document switch so stale stream deltas are ignored. */
    private var runId = 0
    private var discardPartialOnCancel = false

    fun bind(id: Long) {
        val next = if (id > 0) id else 0L
        if (_docId.value != next) {
            runId++
            discardPartialOnCancel = true
            job?.cancel()
            _docId.value = next
            _gen.value = GenState()
        }
    }

    fun queueQuestion(question: String) {
        _queuedQuestion.value = question
    }

    fun consumeQueued(): String? {
        val q = _queuedQuestion.value
        _queuedQuestion.value = null
        return q
    }

    fun dismissError() {
        _gen.update { it.copy(error = null) }
    }

    fun newChat() {
        val id = _docId.value
        runId++
        discardPartialOnCancel = true
        job?.cancel()
        _gen.value = GenState()
        viewModelScope.launch {
            val thread = if (id > 0) id else 0L
            db.messageDao().clear(thread)
            if (thread > 0) db.asyncQuestionDao().deleteForDoc(thread)
        }
    }

    /** Source passage shown when a citation pill ("p.3") is tapped. */
    data class CitationPreview(
        val page: Int,
        val docTitle: String,
        val text: String,
    )

    private val _citation = MutableStateFlow<CitationPreview?>(null)
    val citation: StateFlow<CitationPreview?> = _citation.asStateFlow()

    fun openCitation(page: Int) {
        val id = _docId.value
        viewModelScope.launch {
            val doc = if (id > 0) runCatching { db.documentDao().get(id) }.getOrNull() else null
            val chunks = if (id > 0) runCatching { db.chunkDao().forDoc(id) }.getOrDefault(emptyList()) else emptyList()
            val text = withContext(kotlinx.coroutines.Dispatchers.IO) {
                chunks.filter { it.page == page }.joinToString("\n\n") { it.text.trim() }.trim()
            }
            _citation.value = CitationPreview(
                page = page,
                docTitle = doc?.title ?: "Handbook",
                text = text.ifBlank { "No passage is stored for page $page in this handbook. It may have been updated or replaced \u2014 open the file to check the page." }.take(1600),
            )
        }
    }

    fun closeCitation() {
        _citation.value = null
    }

    /** Re-queues a failed async question and asks the background worker to try again. */
    fun retryAsync(q: AsyncQuestionEntity) {
        viewModelScope.launch {
            db.asyncQuestionDao().retry(q.id)
            AsyncAnswerWorker.enqueue(getApplication())
        }
    }

    /** Removes a failed/pending async question card. */
    fun dismissAsync(q: AsyncQuestionEntity) {
        viewModelScope.launch { db.asyncQuestionDao().delete(q.id) }
    }

    /**
     * Sends a chat message. Agent commands ("remind me in 20 minutes…", "plan my hackathon",
     * "add task…") are handled locally first — no handbook or model required. Everything else
     * goes to the grounded handbook Q&A engine when a document is active; if the handbook
     * doesn't cover the question (or no handbook is loaded), Buddy answers it as a general
     * question using the on-device model first and cloud AI as fallback. If AI can't run right
     * now (offline and no on-device model, or cloud unreachable), the question is queued for
     * **async answering**: a background worker answers it when a connection/model is
     * available, adds the answer to this thread and notifies the participant.
     */
    fun send(raw: String) {
        val text = raw.trim()
        val currentDocId = _docId.value
        if (text.isEmpty() || _gen.value.generating) return

        val myRun = ++runId
        discardPartialOnCancel = false
        job = viewModelScope.launch {
            val doc = if (currentDocId > 0) db.documentDao().get(currentDocId) else null
            if (currentDocId > 0 && doc == null) {
                if (runId == myRun) _gen.value = GenState(error = "That document is no longer in your library.")
                return@launch
            }
            fun streamDelta(delta: String) {
                if (runId == myRun) {
                    _gen.update { st ->
                        if (st.generating) st.copy(streamingText = st.streamingText + delta) else st
                    }
                }
            }
            try {
                val history = db.messageDao().recent(currentDocId, 4).reversed().map { it.role to it.content }
                db.messageDao().insert(
                    MessageEntity(docId = currentDocId, role = "user", content = text, createdAt = System.currentTimeMillis()),
                )
                if (runId == myRun) _gen.value = GenState(generating = true, streamingText = "")

                // 1) Buddy Agent: deterministic actions on this phone (reminders, breaks, focus,
                //    tasks, autopilot, schedule/countdown questions, help).
                val agentReply: String? = try {
                    BuddyAgent.handle(text)?.reply
                } catch (c: CancellationException) {
                    throw c
                } catch (_: Throwable) {
                    null
                }
                if (agentReply != null) {
                    db.messageDao().insert(
                        MessageEntity(
                            docId = currentDocId,
                            role = "assistant",
                            content = agentReply,
                            createdAt = System.currentTimeMillis(),
                            engine = "Buddy Agent",
                        ),
                    )
                    if (runId == myRun) _gen.value = GenState()
                    return@launch
                }

                // 2) No handbook loaded: answer basic & general questions with AI (on-device model
                //    first when installed, cloud fallback) instead of refusing or deflecting.
                if (doc == null) {
                    val answer = engine.answerGeneral(text, history) { delta -> streamDelta(delta) }
                    val finalText = answer.text.ifBlank { "I'm here! Ask me a short question and I'll do my best." }
                    db.messageDao().insert(
                        MessageEntity(
                            docId = currentDocId,
                            role = "assistant",
                            content = finalText,
                            citations = answer.citations.joinToString(","),
                            createdAt = System.currentTimeMillis(),
                            engine = answer.engine,
                        ),
                    )
                    if (runId == myRun) _gen.value = GenState()
                    return@launch
                }

                // 3) Grounded handbook Q&A (cloud or on-device model) with streaming + citations.
                val grounded = engine.ask(doc, text, history) { delta -> streamDelta(delta) }
                var answer = grounded
                if (AnswerGaps.isNotFound(grounded)) {
                    // The handbook doesn't cover this question. Record the gap for organizers,
                    // then answer it as a general question so "what is HTML?" never dead-ends.
                    runCatching { AnswerGaps.record(db, doc.title, text) }
                    try {
                        if (runId == myRun) _gen.update { it.copy(streamingText = "") }
                        answer = engine.answerGeneral(text, history) { delta -> streamDelta(delta) }
                    } catch (c: CancellationException) {
                        throw c
                    } catch (t: Throwable) {
                        // If general AI can't run right now (offline, no model), let the outer
                        // handler queue the question for background answering instead of
                        // leaving the participant with a refusal.
                        if (AsyncAnswerRunner.isQueueable(t)) throw t
                        answer = grounded
                    }
                }
                val finalText = answer.text.ifBlank { "I couldn't find that in the document." }
                db.messageDao().insert(
                    MessageEntity(
                        docId = currentDocId,
                        role = "assistant",
                        content = finalText,
                        citations = answer.citations.joinToString(","),
                        createdAt = System.currentTimeMillis(),
                        engine = answer.engine,
                    ),
                )
                if (runId == myRun) _gen.value = GenState()
            } catch (c: CancellationException) {
                // Keep whatever the model already produced when the user taps Stop.
                val partial = if (discardPartialOnCancel) {
                    ""
                } else {
                    Prompting.cleanOutput(_gen.value.streamingText).trim()
                }
                if (partial.length > 12) {
                    withContext(NonCancellable) {
                        runCatching {
                            db.messageDao().insert(
                                MessageEntity(
                                    docId = currentDocId,
                                    role = "assistant",
                                    content = "$partial \u2026",
                                    citations = Prompting.citationsIn(partial).joinToString(","),
                                    createdAt = System.currentTimeMillis(),
                                ),
                            )
                        }
                    }
                }
                if (runId == myRun) _gen.value = GenState()
                throw c
            } catch (t: Throwable) {
                // Offline / model not installed / cloud unreachable → answer asynchronously
                // (with or without a handbook: general questions queue too).
                val queueable = AsyncAnswerRunner.isQueueable(t)
                if (queueable) {
                    runCatching {
                        db.asyncQuestionDao().insert(
                            AsyncQuestionEntity(
                                docId = currentDocId,
                                question = text,
                                status = "pending",
                                createdAt = System.currentTimeMillis(),
                            ),
                        )
                        AsyncAnswerWorker.enqueue(getApplication())
                    }
                    if (runId == myRun) _gen.value = GenState()
                } else {
                    val message = when (t) {
                        is ModelNotReadyException -> "The on-device model isn't installed yet. Download it on the Home or Settings tab and ask me again."
                        else -> "Buddy hit a snag: ${t.message ?: "unknown error"}. Try asking once more."
                    }
                    if (runId == myRun) _gen.value = GenState(error = message)
                }
            }
        }
    }

    fun stop() {
        job?.cancel()
    }
}

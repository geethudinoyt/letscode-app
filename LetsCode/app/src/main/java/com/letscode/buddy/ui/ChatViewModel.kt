package com.letscode.buddy.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.letscode.buddy.ServiceLocator
import com.letscode.buddy.ai.ModelNotReadyException
import com.letscode.buddy.ai.Prompting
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
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModel(application: Application) : AndroidViewModel(application) {
    private val db = ServiceLocator.database
    private val engine = ServiceLocator.buddy

    private val _docId = MutableStateFlow(-1L)
    val docId: StateFlow<Long> = _docId.asStateFlow()

    val messages: StateFlow<List<MessageEntity>> = _docId
        .flatMapLatest { id -> if (id <= 0) flowOf(emptyList()) else db.messageDao().observe(id) }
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
        val next = if (id > 0) id else -1L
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
        if (id <= 0) return
        runId++
        discardPartialOnCancel = true
        job?.cancel()
        _gen.value = GenState()
        viewModelScope.launch { db.messageDao().clear(id) }
    }

    fun send(raw: String) {
        val text = raw.trim()
        val currentDocId = _docId.value
        if (text.isEmpty() || currentDocId <= 0 || _gen.value.generating) return

        val myRun = ++runId
        discardPartialOnCancel = false
        job = viewModelScope.launch {
            val doc = db.documentDao().get(currentDocId)
            if (doc == null) {
                if (runId == myRun) _gen.value = GenState(error = "That document is no longer in your library.")
                return@launch
            }
            try {
                val history = db.messageDao().recent(currentDocId, 4).reversed().map { it.role to it.content }
                db.messageDao().insert(
                    MessageEntity(docId = currentDocId, role = "user", content = text, createdAt = System.currentTimeMillis()),
                )
                if (runId == myRun) _gen.value = GenState(generating = true, streamingText = "")
                val answer = engine.ask(doc, text, history) { delta ->
                    if (runId == myRun) {
                        _gen.update { st ->
                            if (st.generating) st.copy(streamingText = st.streamingText + delta) else st
                        }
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
                                    content = "$partial …",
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
                val message = when (t) {
                    is ModelNotReadyException -> "The on-device model isn't installed yet. Download it on the Home or Settings tab and ask me again."
                    else -> "Buddy hit a snag: ${t.message ?: "unknown error"}. Try asking once more."
                }
                if (runId == myRun) _gen.value = GenState(error = message)
            }
        }
    }

    fun stop() {
        job?.cancel()
    }
}

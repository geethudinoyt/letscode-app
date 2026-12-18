package com.letscode.buddy.ui

import android.app.Application
import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.letscode.buddy.BuildConfig
import com.letscode.buddy.ServiceLocator
import com.letscode.buddy.agent.BuddyAgent
import com.letscode.buddy.ai.AnswerGaps
import com.letscode.buddy.ai.BuddyAnswer
import com.letscode.buddy.ai.Prompting
import com.letscode.buddy.async.AsyncAnswerRunner
import com.letscode.buddy.calls.CallCoordinator
import com.letscode.buddy.calls.CallNotifier
import com.letscode.buddy.core.CallReason
import com.letscode.buddy.core.CallRequest
import com.letscode.buddy.core.PermissionChecks
import com.letscode.buddy.core.RuntimePrefs
import com.letscode.buddy.core.TimeFmt
import com.letscode.buddy.data.AppSettings
import com.letscode.buddy.data.db.CallLogEntity
import com.letscode.buddy.data.db.DocumentEntity
import com.letscode.buddy.net.CloudResult
import com.letscode.buddy.voice.RingtonePlayer
import com.letscode.buddy.voice.SpeechRecognizerManager
import com.letscode.buddy.voice.TtsSpeaker
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

enum class CallPhase { INCOMING, CONNECTING, THINKING, SPEAKING, LISTENING, ENDED }

data class CallTurn(val fromUser: Boolean, val text: String)

data class CallUiState(
    val visible: Boolean = false,
    val phase: CallPhase = CallPhase.INCOMING,
    val request: CallRequest? = null,
    val elapsedSec: Int = 0,
    val turns: List<CallTurn> = emptyList(),
    val livePartial: String = "",
    val buddyDraft: String = "",
    val muted: Boolean = false,
    val speakerOn: Boolean = true,
    val micAvailable: Boolean = true,
    val typing: Boolean = false,
    val error: String? = null,
    val ended: CallLogEntity? = null,
)

/**
 * Drives the whole "phone call with Buddy" experience:
 * ringing -> greeting (TTS) -> LLM briefing -> hands-free voice Q&A (STT -> RAG -> LLM -> TTS).
 */
class CallViewModel(application: Application) : AndroidViewModel(application) {
    private val app: Context = application.applicationContext
    private val db = ServiceLocator.database
    private val settingsStore = ServiceLocator.settings
    private val engine = ServiceLocator.buddy
    private val tts = TtsSpeaker(app)
    private val stt = SpeechRecognizerManager(app)
    private val ringer = RingtonePlayer(app)
    private val audioManager = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val _state = MutableStateFlow(CallUiState())
    val state: StateFlow<CallUiState> = _state.asStateFlow()

    private var sessionJob: Job? = null
    private var timerJob: Job? = null
    private var ringTimeoutJob: Job? = null
    private var current: CallRequest? = null
    private var turns = mutableListOf<CallTurn>()
    private var startedAt = 0L
    private var speakingNow = false
    private var answering = false
    private var ttsWaiter: CancellableContinuation<Unit>? = null
    private var sttFailures = 0
    /** True after an online recogniser network error: retry with the on-device recogniser instead. */
    private var preferOfflineStt = false

    /** Bumped whenever a call starts/ends so stale LLM deltas from a previous turn are ignored. */
    private var callEpoch = 0

    /** Mirrors the user's haptics preference so ringing can honor it synchronously. */
    @Volatile
    private var haptics = true

    init {
        stt.onPartial = { text ->
            if (_state.value.phase == CallPhase.LISTENING) _state.update { it.copy(livePartial = text) }
        }
        stt.onFinal = { text -> onHeard(text) }
        stt.onError = { code -> onSttError(code) }

        viewModelScope.launch {
            settingsStore.settingsFlow.collect { haptics = it.haptics }
        }

        viewModelScope.launch {
            CallCoordinator.signal.filterNotNull().collect { signal ->
                CallCoordinator.consume()
                val st = _state.value
                // Idle -> ring. Also allow a fresh ring over an old "Call ended" card so a
                // "Ring in 10s" test still works if the user hasn't dismissed the summary yet.
                if (!st.visible || st.phase == CallPhase.ENDED) onIncoming(signal.request)
            }
        }

        viewModelScope.launch {
            CallCoordinator.endRequests.collect {
                val st = _state.value
                if (st.visible && st.phase != CallPhase.ENDED && st.phase != CallPhase.INCOMING) endCall()
            }
        }
    }

    // ------------------------------------------------------------------ ringing

    private fun onIncoming(request: CallRequest) {
        callEpoch++
        sessionJob?.cancel()
        sessionJob = null
        timerJob?.cancel()
        timerJob = null
        ringTimeoutJob?.cancel()
        ringer.stop()
        tts.stop()
        stt.cancel()
        restoreAudio()
        current = request
        turns = mutableListOf()
        startedAt = 0L
        answering = false
        speakingNow = false
        sttFailures = 0
        preferOfflineStt = false
        ttsWaiter = null
        _state.value = CallUiState(visible = true, phase = CallPhase.INCOMING, request = request)
        if (request.autoAccept) {
            viewModelScope.launch {
                delay(450)
                if (current === request && _state.value.phase == CallPhase.INCOMING) accept()
            }
        } else {
            ringer.start(vibrate = haptics)
            ringTimeoutJob?.cancel()
            ringTimeoutJob = viewModelScope.launch {
                delay(45_000)
                if (_state.value.phase == CallPhase.INCOMING) decline(missed = true)
            }
        }
    }

    fun accept() {
        if (_state.value.phase != CallPhase.INCOMING) return
        ringTimeoutJob?.cancel()
        ringer.stop()
        CallNotifier.cancelIncoming(app)
        val request = current ?: return
        CallNotifier.showOngoingCall(app, request.title, request.subtitle)
        startedAt = System.currentTimeMillis()
        applyAudio(speaker = true)
        _state.update { it.copy(phase = CallPhase.CONNECTING, speakerOn = true, muted = false) }
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (isActive) {
                delay(1000)
                val st = _state.value
                if (!st.visible || st.phase == CallPhase.ENDED) break
                _state.update { it.copy(elapsedSec = ((System.currentTimeMillis() - startedAt) / 1000).toInt()) }
            }
        }
        sessionJob?.cancel()
        sessionJob = viewModelScope.launch { runSession(request) }
    }

    fun decline(missed: Boolean = false) {
        val st = _state.value
        if (!st.visible || st.phase != CallPhase.INCOMING) return
        ringTimeoutJob?.cancel()
        ringer.stop()
        CallNotifier.cancelIncoming(app)
        CallNotifier.cancelOngoingCall(app)
        callEpoch++
        val request = current
        current = null
        _state.value = CallUiState()
        if (request != null) {
            if (missed && request.reason != CallReason.TEST) CallNotifier.showMissedCall(app, request)
            viewModelScope.launch {
                runCatching {
                    db.callLogDao().insert(
                        CallLogEntity(
                            title = (if (missed) "Missed call · " else "Declined · ") + request.title,
                            reason = request.reason.key,
                            startedAt = System.currentTimeMillis(),
                            durationSec = 0,
                            transcript = if (missed) "You missed this call. ${request.subtitle}" else "You declined this call.",
                        ),
                    )
                }
            }
        }
    }

    // ------------------------------------------------------------------ session

    private suspend fun runSession(request: CallRequest) {
        try {
            val s = settingsStore.get()
            tts.rate = s.speechRate
            val micOk = PermissionChecks.canRecordAudio(app) && stt.isAvailable()
            _state.update { it.copy(micAvailable = micOk, typing = !micOk) }
            val doc = activeDoc(s)

            val greeting = buildGreeting(request, s, doc)
            addTurn(CallTurn(false, greeting))
            setPhase(CallPhase.SPEAKING)
            speakSuspending(greeting)
            if (!_state.value.visible || _state.value.phase == CallPhase.ENDED) return

            if (request.reason == CallReason.TEST) {
                endCall()
                return
            }

            // Only the built-in hackathon calls get an AI handbook briefing after the greeting.
            // Reminders, breaks, meals and agent calls just speak their own message and listen.
            val wantsBriefing = when (request.reason) {
                CallReason.EVENT_START, CallReason.DEADLINE_6H, CallReason.DEADLINE_2H, CallReason.DEADLINE_30M, CallReason.DAILY_BRIEF -> true
                else -> false
            }
            if (wantsBriefing) {
                val aiOk = ServiceLocator.buddy.aiAvailable()
                if (aiOk) {
                    // Works with or without a handbook: with one it quotes excerpts, without
                    // one it gives a short general briefing — never "I have no handbook".
                    setPhase(CallPhase.THINKING)
                    val brief = try {
                        engine.briefing(request, doc)
                    } catch (c: CancellationException) {
                        throw c
                    } catch (_: Throwable) {
                        ""
                    }
                    if (brief.isNotBlank()) {
                        _state.update { it.copy(buddyDraft = brief) }
                        addTurn(CallTurn(false, brief))
                        _state.update { it.copy(buddyDraft = "") }
                        setPhase(CallPhase.SPEAKING)
                        speakSuspending(brief)
                    }
                } else {
                    val note = "By the way, I can't reach my AI right now, so I can only give you the headlines. " +
                        "Check your connection or download the offline model in Settings, then call me back and I'll brief you properly."
                    addTurn(CallTurn(false, note))
                    setPhase(CallPhase.SPEAKING)
                    speakSuspending(note)
                }
            }
            if (!_state.value.visible || _state.value.phase == CallPhase.ENDED) return
            setPhase(CallPhase.LISTENING)
            // Re-read state: the user may have granted the microphone while Buddy was speaking.
            val cur = _state.value
            if (cur.micAvailable && !cur.muted && !cur.typing) sttStartSafe()
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            _state.update { it.copy(error = "Something went wrong on this call: ${t.message ?: "unknown error"}") }
        }
    }

    private fun buildGreeting(request: CallRequest, s: AppSettings, doc: DocumentEntity?): String {
        val name = s.name.trim().ifBlank { "there" }
        val event = s.eventName.ifBlank { "the hackathon" }
        val docRef = if (doc != null) "I've got ${doc.title.take(40)} right in front of me."
        else "I can help with your hackathon or any question you have."
        return when (request.reason) {
            CallReason.VOICE_ASK -> "Hey $name, it's Buddy. $docRef What do you want to know?"
            CallReason.EVENT_START ->
                "Hey $name, it's Buddy calling! It's ${TimeFmt.formatClock(System.currentTimeMillis())}, and $event has officially started! Here's your quick kickoff brief."
            CallReason.DEADLINE_6H ->
                "Hey $name, Buddy here with a six-hour heads-up. Open your Submission Pack in Home to see what is still missing, then finish your demo video and README before the final rush."
            CallReason.DEADLINE_2H ->
                "Hey $name, Buddy here with a heads-up. The submission portal closes in two hours. Listen to this quick checklist before you keep building."
            CallReason.DEADLINE_30M ->
                "$name, thirty minutes to go! This is your final reminder before the portal locks. Listen carefully."
            CallReason.DAILY_BRIEF ->
                "${TimeFmt.greeting()} $name! Buddy here with your $event brief for today."
            CallReason.CUSTOM ->
                "Hey $name, Buddy here with a reminder: ${request.title}. ${request.subtitle}".trim()
            CallReason.AGENT, CallReason.BREAK, CallReason.FOCUS, CallReason.MEAL, CallReason.MILESTONE ->
                "Hey $name, Buddy here \u2014 ${request.title}. ${request.note.ifBlank { request.subtitle }}".trim()
            CallReason.CLOUD_CALL -> {
                val msg = request.note.ifBlank { request.subtitle }.trim()
                if (msg.isBlank()) "Hey $name, it's Buddy calling — just checking in. What can I do for you?"
                else "Hey $name, it's Buddy with a message from your organizers. $msg"
            }
            CallReason.CLOUD_MESSAGE ->
                "Hey $name, quick reminder from Buddy: ${request.note.ifBlank { request.subtitle }}"
            CallReason.TEST ->
                "Hey $name, it's Buddy. This is a test call from Let's Code. If you can hear my voice, your buddy can really ring you. That's all for now. Talk soon!"
        }
    }

    private suspend fun speakSuspending(text: String) {
        if (text.isBlank()) return
        speakingNow = true
        ttsWaiter?.let { if (it.isActive) it.resume(Unit) }
        try {
            // 1) Natural neural voice via the Control Room Worker (Deepgram Aura on Workers AI).
            val cloud = ServiceLocator.cloudClient
            if (RuntimePrefs.cloudVoiceEnabled() && cloud.isConfiguredFromPrefs()) {
                val base = cloud.normalizeBase(RuntimePrefs.workerUrl())
                val deviceId = cloud.normalizeCode(RuntimePrefs.deviceId())
                val ttsRes = cloud.tts(base, deviceId, text.take(860))
                if (ttsRes is CloudResult.Ok) {
                    val bytes = ttsRes.value
                    val timeout = 15_000L + bytes.size / 6L
                    val finished = withTimeoutOrNull(timeout) { ServiceLocator.cloudVoicePlayer.play(bytes) } ?: false
                    if (BuildConfig.DEBUG) Log.d("BuddyVoice", "cloud neural voice played=$finished bytes=${bytes.size}")
                    if (finished) return
                    if (BuildConfig.DEBUG) Log.d("BuddyVoice", "cloud voice playback failed; falling back to device TTS")
                } else if (BuildConfig.DEBUG) {
                    Log.d("BuddyVoice", "cloud tts unavailable: ${(ttsRes as CloudResult.Err).message}")
                }
            }
            if (!_state.value.visible || _state.value.phase == CallPhase.ENDED) return
            // 2) Device TextToSpeech (falls back to a paced silent caption run if no engine exists).
            tts.rate = RuntimePrefs.speechRate()
            suspendCancellableCoroutine<Unit> { cont ->
                ttsWaiter?.let { if (it.isActive) it.resume(Unit) }
                ttsWaiter = cont
                cont.invokeOnCancellation {
                    tts.stop()
                    if (ttsWaiter === cont) ttsWaiter = null
                }
                tts.speak(text) {
                    if (ttsWaiter === cont) ttsWaiter = null
                    if (cont.isActive) cont.resume(Unit)
                }
            }
        } finally {
            speakingNow = false
        }
    }

    // ------------------------------------------------------------------ voice input

    private fun sttStartSafe() {
        sttFailures = 0
        runCatching { stt.start(preferOffline = preferOfflineStt) }.onFailure { onSttError(SpeechRecognizer.ERROR_CLIENT) }
    }

    private fun onHeard(text: String) {
        val st = _state.value
        if (!st.visible || st.phase != CallPhase.LISTENING || answering) return
        val clean = text.trim()
        if (clean.isEmpty()) return
        _state.update { it.copy(livePartial = "") }
        sttFailures = 0
        preferOfflineStt = false
        addTurn(CallTurn(true, clean))
        answerQuestion(clean)
    }

    private fun appendDraft(epoch: Int, delta: String) {
        if (epoch == callEpoch) {
            _state.update { st ->
                if (st.phase == CallPhase.THINKING) st.copy(buddyDraft = st.buddyDraft + delta) else st
            }
        }
    }

    private fun answerQuestion(question: String) {
        if (answering) return
        answering = true
        val epoch = callEpoch
        sessionJob = viewModelScope.launch {
            try {
                setPhase(CallPhase.THINKING)
                _state.update { it.copy(buddyDraft = "") }
                val s = settingsStore.get()
                val doc = activeDoc(s)
                val history = turns.dropLast(1).takeLast(4).map {
                    (if (it.fromUser) "user" else "assistant") to it.text
                }
                // Agent commands work during a live call too: "remind me in 10 minutes to
                // push my branch", "break in 20 minutes", "plan my hackathon"...
                val agentReply: String? = try {
                    BuddyAgent.handle(question)?.let { Prompting.stripForSpeech(it.reply) }?.takeIf { it.isNotBlank() }
                } catch (c: CancellationException) {
                    throw c
                } catch (_: Throwable) {
                    null
                }
                val response: String = when {
                    agentReply != null -> agentReply
                    !ServiceLocator.buddy.aiAvailable() -> NO_AI_REPLY
                    doc == null -> {
                        // No handbook loaded: answer general questions (e.g. "what is HTML?")
                        // with the AI — on-device model first, cloud fallback.
                        val general = try {
                            engine.answerGeneral(question, history, spoken = true) { delta -> appendDraft(epoch, delta) }
                        } catch (c: CancellationException) {
                            throw c
                        } catch (t: Throwable) {
                            if (AsyncAnswerRunner.isQueueable(t)) null else throw t
                        }
                        if (general != null) {
                            Prompting.stripForSpeech(general.text).ifBlank { "Sorry, I didn't catch that. Ask me again." }
                        } else {
                            NO_AI_REPLY
                        }
                    }
                    else -> {
                        // Grounded handbook Q&A first; if the handbook doesn't cover the
                        // question, answer it generally instead of refusing.
                        val grounded: BuddyAnswer? = try {
                            engine.ask(doc, question, history) { delta -> appendDraft(epoch, delta) }
                        } catch (c: CancellationException) {
                            throw c
                        } catch (t: Throwable) {
                            if (!ServiceLocator.buddy.generalAvailable()) throw t
                            null
                        }
                        if (grounded != null && !AnswerGaps.isNotFound(grounded)) {
                            Prompting.stripForSpeech(grounded.text).ifBlank { "Sorry, I didn't catch that. Ask me again." }
                        } else {
                            if (grounded != null) runCatching { AnswerGaps.record(db, doc.title, question) }
                            // Drop any partial "I couldn't find..." draft before streaming the general answer.
                            if (epoch == callEpoch) _state.update { it.copy(buddyDraft = "") }
                            val general = try {
                                engine.answerGeneral(question, history, spoken = true) { delta -> appendDraft(epoch, delta) }
                            } catch (c: CancellationException) {
                                throw c
                            } catch (t: Throwable) {
                                if (AsyncAnswerRunner.isQueueable(t)) null else throw t
                            }
                            when {
                                general != null -> Prompting.stripForSpeech(general.text).ifBlank { "Sorry, I didn't catch that. Ask me again." }
                                grounded != null -> Prompting.stripForSpeech(grounded.text).ifBlank { NO_AI_REPLY }
                                else -> NO_AI_REPLY
                            }
                        }
                    }
                }
                if (epoch != callEpoch) return@launch
                _state.update { it.copy(buddyDraft = "") }
                addTurn(CallTurn(false, response))
                setPhase(CallPhase.SPEAKING)
                speakSuspending(response)
                if (_state.value.visible && _state.value.phase != CallPhase.ENDED) {
                    setPhase(CallPhase.LISTENING)
                    val cur = _state.value
                    if (cur.micAvailable && !cur.muted && !cur.typing) sttStartSafe()
                }
            } catch (c: CancellationException) {
                throw c
            } catch (_: Throwable) {
                if (epoch != callEpoch) return@launch
                val message = "Sorry, I hit a snag answering that. Please try again."
                _state.update { it.copy(buddyDraft = "") }
                addTurn(CallTurn(false, message))
                setPhase(CallPhase.SPEAKING)
                speakSuspending(message)
                if (_state.value.visible && _state.value.phase != CallPhase.ENDED) {
                    setPhase(CallPhase.LISTENING)
                    val cur = _state.value
                    if (cur.micAvailable && !cur.muted && !cur.typing) sttStartSafe()
                }
            } finally {
                answering = false
            }
        }
    }

    private fun onSttError(code: Int) {
        val st = _state.value
        if (!st.visible || st.phase != CallPhase.LISTENING) return
        when (code) {
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> _state.update {
                it.copy(
                    micAvailable = false,
                    typing = true,
                    livePartial = "",
                    error = "Microphone access is off - type your question below and Buddy will answer out loud.",
                )
            }

            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                sttFailures++
                retryListening(if (sttFailures > 5) 900L else 350L)
            }

            SpeechRecognizer.ERROR_SERVER, SpeechRecognizer.ERROR_NETWORK,
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
            -> {
                sttFailures++
                if (!preferOfflineStt) {
                    // Online recognition failed (patchy Wi-Fi / airplane mode): switch to the
                    // phone's on-device recogniser so the call keeps hearing the user.
                    preferOfflineStt = true
                    stt.recreate()
                    retryListening(300L)
                } else if (!stt.isAvailable() || sttFailures > 6) {
                    _state.update {
                        it.copy(
                            micAvailable = false,
                            typing = true,
                            livePartial = "",
                            error = "Voice input isn't available right now - type your question below and Buddy will answer out loud.",
                        )
                    }
                } else {
                    stt.recreate()
                    retryListening(500L)
                }
            }

            SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_CLIENT,
            SpeechRecognizer.ERROR_AUDIO,
            -> {
                sttFailures++
                if (!stt.isAvailable() || sttFailures > 4) {
                    _state.update {
                        it.copy(
                            micAvailable = false,
                            typing = true,
                            livePartial = "",
                            error = "Voice input isn't available right now - type your question below and Buddy will answer out loud.",
                        )
                    }
                } else {
                    // A fresh recogniser fixes most "busy"/"client" errors on the first retry.
                    if (sttFailures >= 2) stt.recreate()
                    retryListening(450L)
                }
            }

            else -> {
                sttFailures++
                if (sttFailures > 4) {
                    _state.update {
                        it.copy(
                            micAvailable = false,
                            typing = true,
                            livePartial = "",
                            error = "Voice input isn't available right now - type your question below and Buddy will answer out loud.",
                        )
                    }
                } else {
                    if (sttFailures >= 2) stt.recreate()
                    retryListening(500L)
                }
            }
        }
    }

    private fun retryListening(delayMs: Long) {
        viewModelScope.launch {
            delay(delayMs)
            val st = _state.value
            if (st.visible && st.phase == CallPhase.LISTENING && !st.muted && !st.typing && st.micAvailable && !answering && !speakingNow) {
                runCatching { stt.start(preferOffline = preferOfflineStt) }.onFailure { onSttError(SpeechRecognizer.ERROR_CLIENT) }
            }
        }
    }

    // ------------------------------------------------------------------ controls

    fun onMicGranted() {
        val st = _state.value
        if (!st.visible || st.phase == CallPhase.INCOMING || st.phase == CallPhase.ENDED) return
        if (!stt.isAvailable()) {
            _state.update {
                it.copy(
                    micAvailable = false,
                    typing = true,
                    error = "Voice input isn't available on this phone - type your question below and Buddy will answer out loud.",
                )
            }
            return
        }
        _state.update { it.copy(micAvailable = true, typing = false, error = null) }
        val cur = _state.value
        if (cur.phase == CallPhase.LISTENING && !cur.muted && !answering && !speakingNow) {
            sttFailures = 0
            preferOfflineStt = false
            sttStartSafe()
        }
    }

    fun toggleMute() {
        val st = _state.value
        if (!st.visible || st.phase == CallPhase.ENDED) return
        if (!st.muted) {
            stt.cancel()
            _state.update { it.copy(muted = true, livePartial = "") }
        } else {
            _state.update { it.copy(muted = false) }
            val cur = _state.value
            if (!speakingNow && cur.phase == CallPhase.SPEAKING) {
                setPhase(CallPhase.LISTENING)
                if (cur.micAvailable && !cur.typing) sttStartSafe()
            } else if (cur.phase == CallPhase.LISTENING && cur.micAvailable && !cur.typing) {
                sttStartSafe()
            }
        }
    }

    fun toggleSpeaker() {
        val next = !_state.value.speakerOn
        _state.update { it.copy(speakerOn = next) }
        applyAudio(next)
    }

    fun toggleTyping() {
        val st = _state.value
        if (!st.visible || st.phase == CallPhase.ENDED) return
        if (!st.typing) {
            stt.cancel()
            _state.update { it.copy(typing = true, livePartial = "", error = null) }
        } else {
            val cur = _state.value
            if (!cur.micAvailable) {
                // Without a microphone, typing is the only way to talk to Buddy: keep it open.
                _state.update { it.copy(error = "Microphone access is off — tap the mic banner above to enable voice, or keep typing.") }
                return
            }
            _state.update { it.copy(typing = false, error = null) }
            preferOfflineStt = false
            if (!cur.muted && cur.phase == CallPhase.LISTENING) sttStartSafe()
        }
    }

    fun sendTyped(text: String) {
        val clean = text.trim()
        val st = _state.value
        if (clean.isEmpty() || !st.visible || answering) return
        if (st.phase != CallPhase.LISTENING) return
        stt.cancel()
        _state.update { it.copy(livePartial = "") }
        addTurn(CallTurn(true, clean))
        answerQuestion(clean)
    }

    fun endCall() {
        val st = _state.value
        if (!st.visible || st.phase == CallPhase.ENDED) return
        val request = current ?: run {
            _state.value = CallUiState()
            return
        }
        ringTimeoutJob?.cancel()
        ringer.stop()
        sessionJob?.cancel()
        sessionJob = null
        timerJob?.cancel()
        timerJob = null
        stt.cancel()
        tts.stop()
        ServiceLocator.cloudVoicePlayer.stop()
        ttsWaiter?.let { if (it.isActive) it.resume(Unit) }
        ttsWaiter = null
        answering = false
        speakingNow = false
        restoreAudio()
        CallNotifier.cancelIncoming(app)
        CallNotifier.cancelOngoingCall(app)

        val now = System.currentTimeMillis()
        val duration = if (startedAt > 0) ((now - startedAt) / 1000).toInt() else 0
        val transcript = turns.joinToString("\n") { (if (it.fromUser) "You: " else "Buddy: ") + it.text }
        val log = CallLogEntity(
            title = request.title,
            reason = request.reason.key,
            startedAt = if (startedAt > 0) startedAt else now,
            durationSec = duration,
            transcript = transcript,
        )
        _state.update { it.copy(phase = CallPhase.ENDED, ended = log, livePartial = "", buddyDraft = "", muted = false) }
        if (turns.isNotEmpty()) {
            viewModelScope.launch {
                runCatching {
                    val id = db.callLogDao().insert(log)
                    _state.update { if (it.phase == CallPhase.ENDED) it.copy(ended = it.ended?.copy(id = id)) else it }
                }
            }
        }
    }

    fun dismissEnded() {
        if (_state.value.phase != CallPhase.ENDED) return
        current = null
        turns = mutableListOf()
        _state.value = CallUiState()
    }

    private fun addTurn(turn: CallTurn) {
        turns.add(turn)
        _state.update { it.copy(turns = turns.toList()) }
    }

    private fun setPhase(phase: CallPhase) {
        _state.update { it.copy(phase = phase) }
    }

    private suspend fun activeDoc(s: AppSettings): DocumentEntity? =
        runCatching { db.documentDao().get(s.activeDocId) }.getOrNull()
            ?: runCatching { db.documentDao().latest() }.getOrNull()

    override fun onCleared() {
        ringTimeoutJob?.cancel()
        sessionJob?.cancel()
        timerJob?.cancel()
        ringer.stop()
        stt.destroy()
        tts.shutdown()
        ServiceLocator.cloudVoicePlayer.stop()
        CallNotifier.cancelOngoingCall(app)
        restoreAudio()
        super.onCleared()
    }

    // ------------------------------------------------------------------ audio routing

    private fun applyAudio(speaker: Boolean) {
        runCatching {
            @Suppress("DEPRECATION")
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            @Suppress("DEPRECATION")
            audioManager.isSpeakerphoneOn = speaker
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val devices = audioManager.availableCommunicationDevices
                val wanted = if (speaker) {
                    devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                } else {
                    devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
                        ?: devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET }
                        ?: devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                }
                if (wanted != null) audioManager.setCommunicationDevice(wanted)
            }
        }
    }

    private fun restoreAudio() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) audioManager.clearCommunicationDevice()
            @Suppress("DEPRECATION")
            audioManager.isSpeakerphoneOn = false
            @Suppress("DEPRECATION")
            audioManager.mode = AudioManager.MODE_NORMAL
        }
    }

    private companion object {
        const val NO_AI_REPLY =
            "I can't reach my AI brain right now, and the optional offline model isn't downloaded yet. " +
                "Check your connection or download the model in Settings, then call me back. I can still set reminders, " +
                "plan your hackathon and run focus timers \u2014 try saying: remind me in twenty minutes to stretch."
    }
}

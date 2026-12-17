package com.letscode.buddy.voice

import android.content.Context
import android.media.AudioAttributes
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/**
 * Small suspend-friendly wrapper around Android's on-device TextToSpeech.
 * [speak] invokes its callback on the main thread when the utterance finishes
 * (or after a short fallback delay if TTS is unavailable).
 */
class TtsSpeaker(context: Context) {
    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var ready = false
    private var initFailed = false
    private var initSeq = 0
    private var onDone: (() -> Unit)? = null
    private var currentId: String? = null
    private val waiters = mutableListOf<() -> Unit>()
    var rate: Float = 1.0f

    fun warmUp() {
        ensureReady { }
    }

    private fun ensureReady(onReady: () -> Unit) {
        if (tts != null && ready) {
            onReady()
            return
        }
        // The engine didn't initialize in time (or there is no TTS service): don't wait again.
        if (initFailed) {
            onReady()
            return
        }
        if (tts != null) {
            waiters += onReady
            return
        }
        try {
            lateinit var engine: TextToSpeech
            val seq = ++initSeq
            val timeout = Runnable {
                if (seq == initSeq && !ready && waiters.isNotEmpty()) {
                    // Some devices/emulators never call onInit. Give up so callers take the
                    // silent fallback instead of hanging the call in "speaking".
                    initFailed = true
                    val pending = waiters.toList()
                    waiters.clear()
                    pending.forEach { runCatching { it() } }
                }
            }
            main.postDelayed(timeout, INIT_TIMEOUT_MS)
            engine = TextToSpeech(appContext) { status ->
                main.post {
                    main.removeCallbacks(timeout)
                    ready = status == TextToSpeech.SUCCESS
                    if (!ready) initFailed = true
                    if (ready) runCatching { configure(engine) }
                    val pending = waiters.toList()
                    waiters.clear()
                    // Run waiters even on failure: callers fall back to a timed no-op so a
                    // missing TTS engine never stalls a call.
                    pending.forEach { runCatching { it() } }
                }
            }
            tts = engine
            waiters += onReady
        } catch (_: Throwable) {
            // No TTS service at all: let the caller take its silent fallback path.
            tts = null
            ready = false
            initFailed = true
            runCatching { onReady() }
        }
    }

    private fun configure(engine: TextToSpeech) {
        val us = engine.setLanguage(Locale.US)
        if (us == TextToSpeech.LANG_MISSING_DATA || us == TextToSpeech.LANG_NOT_SUPPORTED) {
            engine.setLanguage(Locale.getDefault())
        }
        engine.setSpeechRate(rate.coerceIn(0.6f, 1.6f))
        @Suppress("DEPRECATION")
        engine.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build(),
        )
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) = complete(utteranceId)
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) = complete(utteranceId)
            override fun onError(utteranceId: String?, errorCode: Int) = complete(utteranceId)
            override fun onStop(utteranceId: String?, interrupted: Boolean) = complete(utteranceId)
        })
    }

    private fun complete(utteranceId: String?) {
        main.post {
            if (utteranceId != null && utteranceId != currentId) return@post
            val cb = onDone
            onDone = null
            currentId = null
            cb?.invoke()
        }
    }

    fun speak(text: String, onFinished: () -> Unit) {
        val clean = text.trim()
        if (clean.isEmpty()) {
            onFinished()
            return
        }
        val fallbackMs = estimateSpeechMs(clean, rate)
        ensureReady {
            val engine = tts
            if (engine == null || !ready) {
                main.postDelayed({ onFinished() }, fallbackMs)
                return@ensureReady
            }
            runCatching {
                engine.setSpeechRate(rate.coerceIn(0.6f, 1.6f))
                val id = "buddy-" + System.nanoTime()
                currentId = id
                onDone = onFinished
                val result = engine.speak(clean.take(MAX_CHARS), TextToSpeech.QUEUE_FLUSH, null, id)
                if (result != TextToSpeech.SUCCESS) {
                    onDone = null
                    main.postDelayed({ onFinished() }, fallbackMs)
                }
            }.onFailure {
                onDone = null
                main.postDelayed({ onFinished() }, fallbackMs)
            }
        }
    }

    fun stop() {
        currentId = null
        onDone = null
        runCatching { tts?.stop() }
    }

    fun test(text: String) {
        speak(text) { }
    }

    fun shutdown() {
        initSeq++
        onDone = null
        waiters.clear()
        runCatching { tts?.stop() }
        runCatching { tts?.shutdown() }
        tts = null
        ready = false
        initFailed = false
    }

    companion object {
        private const val MAX_CHARS = 3800

        /** How long to wait for TextToSpeech to initialize before falling back silently. */
        private const val INIT_TIMEOUT_MS = 2000L

        /**
         * When no TTS engine is available, captions still advance at a natural reading pace
         * instead of flashing instantly. Roughly 2.7 spoken words per second.
         */
        fun estimateSpeechMs(text: String, rate: Float = 1f): Long {
            val words = text.trim().split(Regex("\\s+")).count { it.isNotEmpty() }
            val ms = (words / 2.7f * 1000f).toLong()
            val r = rate.coerceIn(0.6f, 1.6f)
            return (ms.coerceIn(1200L, 14_000L) / r).toLong()
        }
    }
}

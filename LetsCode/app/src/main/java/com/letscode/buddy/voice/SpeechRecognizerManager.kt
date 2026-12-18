package com.letscode.buddy.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.util.Locale

/**
 * Wraps Android's SpeechRecognizer with partial results and robust error delivery.
 * Must be created and driven from the main thread (SpeechRecognizer's contract).
 */
class SpeechRecognizerManager(private val context: Context) {
    var onPartial: ((String) -> Unit)? = null
    var onFinal: ((String) -> Unit)? = null
    var onError: ((Int) -> Unit)? = null
    var onReady: (() -> Unit)? = null

    private var recognizer: SpeechRecognizer? = null
    var isListening: Boolean = false
        private set

    fun isAvailable(): Boolean = runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false)

    /**
     * Starts a listening session. The online recogniser is tried first (it is much more
     * accurate); if it keeps failing the caller can retry with [preferOffline] = true so a
     * phone with a downloaded offline speech model still understands the user. Shorter
     * end-of-speech timings make Buddy reply faster after the user stops talking.
     */
    fun start(preferOffline: Boolean = false) {
        if (!isAvailable()) {
            onError?.invoke(SpeechRecognizer.ERROR_CLIENT)
            return
        }
        // SpeechRecognizer.createSpeechRecognizer / startListening must run on the main looper.
        if (Looper.myLooper() != Looper.getMainLooper()) {
            Handler(Looper.getMainLooper()).post { start(preferOffline) }
            return
        }
        if (!ensureRecognizer()) {
            isListening = false
            onError?.invoke(SpeechRecognizer.ERROR_CLIENT)
            return
        }
        val language = Locale.getDefault().toLanguageTag().takeIf { it.isNotBlank() } ?: "en-US"
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, language)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            // Reply promptly once the user has finished a sentence.
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1050L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1050L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 500L)
            if (preferOffline) putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        }
        runCatching {
            if (isListening) recognizer?.cancel()
            recognizer?.startListening(intent)
            isListening = true
        }.onFailure {
            isListening = false
            recreate()
            onError?.invoke(SpeechRecognizer.ERROR_CLIENT)
        }
    }

    /** Tears down the speech recogniser so the next start gets a fresh connection. */
    fun recreate() {
        isListening = false
        runCatching { recognizer?.cancel() }
        runCatching { recognizer?.destroy() }
        recognizer = null
        ensureRecognizer()
    }

    fun stop() {
        isListening = false
        runCatching { recognizer?.stopListening() }
    }

    fun cancel() {
        isListening = false
        runCatching { recognizer?.cancel() }
    }

    fun destroy() {
        isListening = false
        runCatching { recognizer?.destroy() }
        recognizer = null
    }

    private fun ensureRecognizer(): Boolean {
        if (recognizer != null) return true
        return runCatching {
            recognizer = SpeechRecognizer.createSpeechRecognizer(context)?.also { r ->
                r.setRecognitionListener(listener)
            }
            recognizer != null
        }.getOrDefault(false)
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            onReady?.invoke()
        }

        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}

        override fun onEndOfSpeech() {}

        override fun onError(error: Int) {
            isListening = false
            onError?.invoke(error)
        }

        override fun onResults(results: Bundle?) {
            isListening = false
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            if (text.isNotBlank()) onFinal?.invoke(text.trim()) else onError?.invoke(SpeechRecognizer.ERROR_NO_MATCH)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            if (text.isNotBlank()) onPartial?.invoke(text)
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }
}

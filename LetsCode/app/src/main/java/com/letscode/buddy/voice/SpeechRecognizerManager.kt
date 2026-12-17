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

    fun start() {
        if (!isAvailable()) {
            onError?.invoke(SpeechRecognizer.ERROR_CLIENT)
            return
        }
        // SpeechRecognizer.createSpeechRecognizer / startListening must run on the main looper.
        if (Looper.myLooper() != Looper.getMainLooper()) {
            Handler(Looper.getMainLooper()).post { start() }
            return
        }
        ensureRecognizer()
        val language = Locale.getDefault().toLanguageTag().takeIf { it.isNotBlank() } ?: "en-US"
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            // Use the phone's language (e.g. en-IN / en-US) and allow the online recognizer.
            // Do NOT set EXTRA_PREFER_OFFLINE: it forces an offline model that many phones
            // don't have installed, which makes voice fail even when RECORD_AUDIO is granted.
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, language)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        }
        runCatching {
            if (isListening) recognizer?.cancel()
            recognizer?.startListening(intent)
            isListening = true
        }.onFailure {
            isListening = false
            onError?.invoke(SpeechRecognizer.ERROR_CLIENT)
        }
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

    private fun ensureRecognizer() {
        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(context).also { r ->
                r.setRecognitionListener(listener)
            }
        }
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

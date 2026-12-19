package com.letscode.buddy.ai

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.LogSeverity
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.MessageCallback
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import com.letscode.buddy.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class ModelNotReadyException : Exception("The on-device model isn't installed yet.")

interface Llm {
    val ready: Boolean
    suspend fun generate(prompt: String, onDelta: (String) -> Unit = {}): String
    fun close()
}

/**
 * Runs the optional on-device model behind a small suspend API with streaming deltas and
 * automatic loop protection. It uses **LiteRT-LM** (`.litertlm`, Google's production on-device
 * runtime) for the Gemma 4 E2B model: a native system instruction is sent with every request,
 * thinking mode is turned off for fast grounded answers, and each request runs in a fresh
 * conversation. The model weights are never bundled in the APK — they are an optional download
 * from the Home/Settings screen. Generation is cancelled when the user stops or the output
 * starts looping.
 */
class LlmEngine(private val context: Context, private val modelProvider: () -> File?) : Llm {
    private val loadMutex = Mutex()

    @Volatile
    private var liteEngine: Engine? = null
    @Volatile
    private var litePath: String? = null

    private val main = Handler(Looper.getMainLooper())
    private val callbackExecutor = Executors.newSingleThreadExecutor()

    override val ready: Boolean
        get() {
            val f = modelProvider() ?: return false
            return f.exists() && f.length() > 50_000_000L && f.name.endsWith(".litertlm", ignoreCase = true)
        }

    private fun currentModel(): File {
        val file = modelProvider()
        if (file == null || !file.exists() || file.length() <= 50_000_000L || !file.name.endsWith(".litertlm", ignoreCase = true)) {
            throw ModelNotReadyException()
        }
        return file
    }

    private fun closeLiteLocked() {
        liteEngine?.let { runCatching { it.close() } }
        liteEngine = null
        litePath = null
    }

    private suspend fun liteRtLmEngine(): Engine = withContext(Dispatchers.IO) {
        if (Build.SUPPORTED_ABIS.none { it == "arm64-v8a" }) {
            throw IllegalStateException(
                "The optional offline Gemma model needs a 64-bit (arm64) phone. Cloud AI and every built-in coaching tool still work on this device.",
            )
        }
        loadMutex.withLock {
            val file = currentModel()
            val path = file.absolutePath
            val existing = liteEngine
            if (existing != null && litePath == path) return@withLock existing
            closeLiteLocked()
            runCatching { Engine.setNativeMinLogSeverity(LogSeverity.ERROR) }
            val cacheDir = File(context.cacheDir, "litertlm-${file.nameWithoutExtension}").apply { mkdirs() }
            val config = EngineConfig(
                modelPath = path,
                backend = Backend.CPU(threadCount = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)),
                maxNumTokens = LITERTLM_MAX_TOKENS,
                cacheDir = cacheDir.absolutePath,
            )
            val created = try {
                Engine(config).also { it.initialize() }
            } catch (t: Throwable) {
                if (BuildConfig.DEBUG) Log.e("BuddyEngine", "LiteRT-LM load failed: ${t.message}", t)
                throw IllegalStateException(
                    "Couldn't load the on-device model (${t.message ?: "not enough memory?"}). Free up some RAM or keep using cloud AI.",
                    t,
                )
            }
            liteEngine = created
            litePath = path
            created
        }
    }

    private suspend fun generateLiteRtLm(prompt: String, onDelta: (String) -> Unit): String {
        val engine = liteRtLmEngine()
        return withContext(Dispatchers.Main.immediate) {
            suspendCancellableCoroutine { cont ->
                val lock = Any()
                var accumulated = ""
                var finished = false
                var conversation: Conversation? = null

                // Close from a separate thread a moment later: never from inside a native callback.
                fun scheduleClose(convo: Conversation?) {
                    if (convo == null) return
                    callbackExecutor.execute {
                        runCatching { Thread.sleep(40) }
                        runCatching { convo.close() }
                    }
                }

                fun finish(result: String?, error: Throwable?) {
                    val convo: Conversation?
                    synchronized(lock) {
                        if (finished) return
                        finished = true
                        convo = conversation
                    }
                    scheduleClose(convo)
                    if (!cont.isActive) return
                    if (error != null) cont.resumeWithException(error) else cont.resume(result ?: accumulated)
                }

                try {
                    val config = ConversationConfig(
                        systemInstruction = Contents.of(LITERTLM_SYSTEM_PROMPT),
                        samplerConfig = SamplerConfig(
                            topK = SAMPLING_TOP_K,
                            topP = SAMPLING_TOP_P.toDouble(),
                            temperature = SAMPLING_TEMPERATURE.toDouble(),
                            seed = SAMPLING_SEED,
                        ),
                        maxOutputToken = LITERTLM_MAX_OUTPUT_TOKENS,
                        thinkingConfig = ThinkingConfig(enableThinking = false),
                    )
                    val convo = engine.createConversation(config)
                    conversation = convo
                    val callback = object : MessageCallback {
                        override fun onMessage(message: Message) {
                            val text = message.toString()
                            var delta = ""
                            var stopForLoop = false
                            synchronized(lock) {
                                val next = reconcile(accumulated, text)
                                if (next.length > accumulated.length) {
                                    delta = next.substring(accumulated.length)
                                    accumulated = next
                                }
                                if (!finished && shouldStop(accumulated)) stopForLoop = true
                            }
                            if (stopForLoop) {
                                // Repetition detected: keep the clean prefix, stop decoding.
                                val good = TextGuard.trim(accumulated)
                                runCatching { convo.cancelProcess() }
                                finish(good, null)
                            } else if (delta.isNotEmpty() && cont.isActive) {
                                main.post { if (cont.isActive) runCatching { onDelta(delta) } }
                            }
                        }

                        override fun onDone() = finish(accumulated, null)

                        override fun onError(error: Throwable) = finish(null, error)
                    }
                    convo.sendMessageAsync(prompt, callback)
                    cont.invokeOnCancellation {
                        runCatching { conversation?.cancelProcess() }
                    }
                } catch (t: Throwable) {
                    finish(null, t)
                }
            }
        }
    }

    // ------------------------------------------------------------------ shared

    /** Tolerates both streaming styles: appended deltas and cumulative snapshots. */
    private fun reconcile(accumulated: String, text: String): String = when {
        text.startsWith(accumulated) -> text
        accumulated.isEmpty() -> text
        else -> accumulated + text
    }

    private fun shouldStop(accumulated: String): Boolean =
        accumulated.length > MAX_OUTPUT_CHARS || (accumulated.length >= 90 && TextGuard.hasLoop(accumulated))

    override suspend fun generate(prompt: String, onDelta: (String) -> Unit): String {
        currentModel()
        return generateLiteRtLm(prompt, onDelta)
    }

    override fun close() {
        runCatching { liteEngine?.close() }
        liteEngine = null
        litePath = null
    }

    companion object {
        /** Context window (prompt + answer tokens) requested from LiteRT-LM for Gemma 4 E2B. */
        const val LITERTLM_MAX_TOKENS = 3072

        /** Max generated tokens per LiteRT-LM answer (roughly 350-400 words). */
        const val LITERTLM_MAX_OUTPUT_TOKENS = 420

        /** Sampling tuned for grounded on-device answers: factual, repeatable, not degenerate. */
        const val SAMPLING_TEMPERATURE = 0.55f
        const val SAMPLING_TOP_K = 30
        const val SAMPLING_TOP_P = 0.9f
        const val SAMPLING_SEED = 42

        /** Hard cap on generated characters; also stops runaway outputs. */
        const val MAX_OUTPUT_CHARS = 1800

        /**
         * System instruction for LiteRT-LM models (Gemma 4 has native system-prompt support).
         * Task-specific rules and the document excerpts come in the user message.
         */
        const val LITERTLM_SYSTEM_PROMPT =
            "You are Buddy, a warm, sharp and reliable hackathon assistant. Follow the user's instructions exactly. " +
                "When the user provides excerpts from a handbook or document, answer using only those excerpts: " +
                "never invent facts, dates or times, copy days, dates, times and numbers exactly as written, and cite " +
                "the source page right after each fact in square brackets like [p.3] using only pages that appear in the excerpts. " +
                "Be concise and well organised, and answer in the same language the user writes in."
    }
}

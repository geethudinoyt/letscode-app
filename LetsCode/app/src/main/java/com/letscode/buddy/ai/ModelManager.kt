package com.letscode.buddy.ai

import android.content.Context
import android.os.Build
import android.os.StatFs
import com.letscode.buddy.BuildConfig
import com.letscode.buddy.core.ModelIds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** Description of an on-device model option that can be downloaded and run on the phone. */
data class ModelSpec(
    val id: String,
    val name: String,
    val shortName: String,
    val tagline: String,
    val params: String,
    val quant: String,
    val sizeLabel: String,
    val url: String,
    val expectedBytes: Long,
    val fileName: String,
    val recommendedRamGb: Int,
)

/**
 * The on-device models Buddy can run. Only the lightweight runtime ships in the core APK; model
 * weights are an optional download from Home / Settings so the APK stays small.
 *
 *  - **Gemma 4 E2B Instruct** — Google's Gemma 4 on-device model (2B effective parameters,
 *    mixed 2/4/8-bit "Gemma-4 mobile" quantization, native system prompt and configurable
 *    thinking, run by LiteRT-LM). It is dramatically better at grounded Q&A, multi-item lists,
 *    summaries and planning than smaller models, while still running completely offline on the
 *    phone's CPU. Apache-2.0 runtime; weights are governed by the Gemma Terms of Use.
 */
object BuddyModels {
    val SMART = ModelSpec(
        id = ModelIds.GEMMA_4_E2B,
        name = "Gemma 4 E2B Instruct",
        shortName = "Gemma 4 E2B",
        tagline = "Optional offline brain \u00b7 Gemma-class reasoning, lists & summaries",
        params = "2B effective params \u00b7 Gemma 4",
        quant = "Mixed 2/4/8-bit \u00b7 LiteRT-LM",
        sizeLabel = "2.5 GB",
        url = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm",
        expectedBytes = 2_481_831_936L,
        fileName = "gemma-4-e2b-it.litertlm",
        recommendedRamGb = 6,
    )

    val ALL: List<ModelSpec> = listOf(SMART)

    /** Unknown/legacy ids (e.g. retired Qwen models) fall back to the smart default. */
    fun byId(id: String?): ModelSpec = ALL.firstOrNull { it.id == id } ?: SMART
}

sealed interface ModelState {
    data object NotInstalled : ModelState
    data class Downloading(val downloaded: Long, val total: Long) : ModelState {
        val fraction: Float get() = if (total > 0) (downloaded.toFloat() / total).coerceIn(0f, 1f) else 0f
    }
    data object Ready : ModelState
    data class Error(val message: String, val downloaded: Long = 0L) : ModelState
}

/** Downloads and verifies the optional on-device LLM once; it never leaves the app's private storage. */
class ModelManager private constructor(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val modelDir: File get() = File(appContext.filesDir, "models")

    private val _states = MutableStateFlow<Map<String, ModelState>>(emptyMap())
    val states: StateFlow<Map<String, ModelState>> = _states.asStateFlow()

    private val jobs = ConcurrentHashMap<String, Job>()
    private val generations = ConcurrentHashMap<String, Int>()
    @Volatile
    private var closed = false

    init {
        refresh()
    }

    companion object {
        @Volatile
        private var instance: ModelManager? = null
        fun get(context: Context): ModelManager =
            instance ?: synchronized(this) {
                instance ?: ModelManager(context).also { instance = it }
            }
    }

    fun fileFor(spec: ModelSpec): File = File(modelDir, spec.fileName)
    private fun partFor(spec: ModelSpec): File = File(modelDir, spec.fileName + ".part")

    fun isReady(spec: ModelSpec): Boolean {
        val f = fileFor(spec)
        return f.exists() && f.length() >= spec.expectedBytes - 4096
    }

    fun refresh() {
        if (!closed && jobs.isEmpty()) sweepLegacyFiles()
        val map = HashMap<String, ModelState>()
        for (spec in BuddyModels.ALL) map[spec.id] = stateFor(spec)
        _states.value = map
    }

    /**
     * Deletes model files of retired options (e.g. old Qwen `.task` models) so their storage is
     * returned to the user. Only files that are not part of [BuddyModels.ALL] are touched.
     */
    private fun sweepLegacyFiles() {
        val keep = BuddyModels.ALL.flatMap { listOf(it.fileName, it.fileName + ".part") }.toSet()
        runCatching {
            modelDir.listFiles()?.forEach { f ->
                if (f.isFile && f.name !in keep) {
                    if (BuildConfig.DEBUG) android.util.Log.d("BuddyEngine", "Removing retired model file ${f.name} (${f.length()} bytes)")
                    runCatching { f.delete() }
                }
                if (f.isFile && f.name.endsWith(".part") && f.length() == 0L) runCatching { f.delete() }
            }
            // Drop MediaPipe/XNNPACK compile caches whose model file no longer exists; they can
            // be over a gigabyte each.
            appContext.cacheDir.listFiles()?.forEach { c ->
                if (c.isFile && c.name.contains(".xnnpack_cache_")) {
                    val modelName = c.name.substringBefore(".xnnpack_cache_")
                    if (File(modelDir, modelName).let { !it.exists() }) {
                        if (BuildConfig.DEBUG) android.util.Log.d("BuddyEngine", "Removing stale runtime cache ${c.name} (${c.length()} bytes)")
                        runCatching { c.delete() }
                    }
                }
            }
        }
    }

    private fun stateFor(spec: ModelSpec): ModelState {
        val file = fileFor(spec)
        val have = file.length()
        val part = partFor(spec).length()
        return when {
            file.exists() && have >= spec.expectedBytes - 4096 -> ModelState.Ready
            part > 0 -> ModelState.Error("Paused at ${percent(spec, part)}%. Tap resume to continue.", part)
            else -> ModelState.NotInstalled
        }
    }

    private fun setState(id: String, state: ModelState) {
        _states.update { it + (id to state) }
    }

    private fun percent(spec: ModelSpec, bytes: Long): Int =
        ((bytes * 100) / spec.expectedBytes).toInt().coerceIn(0, 100)

    private fun human(bytes: Long): String = String.format(Locale.US, "%.0f MB", bytes / 1_000_000.0)

    fun download(spec: ModelSpec) {
        if (closed) return
        if (jobs[spec.id]?.isActive == true) return
        if (isReady(spec)) {
            setState(spec.id, ModelState.Ready)
            return
        }
        // LiteRT-LM native libraries are only shipped in the arm64-v8a APK. On 32-bit phones
        // (for example Galaxy M13 4G) keep the app fully usable with cloud AI + built-in tools.
        if (Build.SUPPORTED_ABIS.none { it == "arm64-v8a" }) {
            setState(
                spec.id,
                ModelState.Error(
                    "The optional offline Gemma model needs a 64-bit (arm64) phone. Cloud AI and every built-in coaching tool still work on this device.",
                    0,
                ),
            )
            return
        }
        // Protect limited mobile data: wait for Wi-Fi unless the participant turned the limit off.
        if (com.letscode.buddy.core.RuntimePrefs.wifiOnlyModelDownload() && !onUnmeteredNetwork()) {
            val have = if (partFor(spec).exists()) partFor(spec).length() else 0L
            setState(
                spec.id,
                ModelState.Error(
                    "Waiting for Wi-Fi \u2014 connect to Wi-Fi, or turn off \u201cDownload over Wi-Fi only\u201d in Settings to use mobile data.",
                    have,
                ),
            )
            return
        }
        val gen = generations[spec.id] ?: 0
        jobs[spec.id] = scope.launch { runDownload(spec, gen) }
    }

    /** True when the active network is Wi-Fi/Ethernet/unmetered (or the device reports no metering). */
    private fun onUnmeteredNetwork(): Boolean {
        return runCatching {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
                ?: return true
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            if (!caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)) return false
            if (caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_METERED)) return true
            !caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR)
        }.getOrDefault(false)
    }

    fun pause(spec: ModelSpec) {
        val old = jobs.remove(spec.id)
        generations[spec.id] = (generations[spec.id] ?: 0) + 1
        old?.cancel()
        if (isReady(spec)) {
            setState(spec.id, ModelState.Ready)
            return
        }
        val have = if (partFor(spec).exists()) partFor(spec).length() else 0L
        setState(
            spec.id,
            if (have > 0) ModelState.Error("Paused at ${percent(spec, have)}%. Tap resume to continue.", have)
            else ModelState.NotInstalled,
        )
    }

    fun delete(spec: ModelSpec) {
        generations[spec.id] = (generations[spec.id] ?: 0) + 1
        jobs.remove(spec.id)?.cancel()
        runCatching { fileFor(spec).delete() }
        runCatching { partFor(spec).delete() }
        runCatching { File(appContext.cacheDir, "litertlm-${spec.fileName.substringBeforeLast('.')}").deleteRecursively() }
        setState(spec.id, ModelState.NotInstalled)
    }

    fun close() {
        closed = true
        jobs.values.forEach { runCatching { it.cancel() } }
    }

    private suspend fun runDownload(spec: ModelSpec, gen: Int) {
        modelDir.mkdirs()
        val part = partFor(spec)
        val file = fileFor(spec)
        fun currentGen() = generations[spec.id] ?: 0
        var existing = if (part.exists()) part.length() else 0L
        if (existing > spec.expectedBytes) {
            part.delete()
            existing = 0L
        }
        val needed = spec.expectedBytes - existing
        val usable = runCatching { StatFs(modelDir.absolutePath).availableBytes }.getOrDefault(Long.MAX_VALUE)
        if (usable < needed + 80L * 1024 * 1024) {
            setState(
                spec.id,
                ModelState.Error(
                    "Not enough storage. Free up about ${human(needed + 80L * 1024 * 1024 - usable)} and tap resume.",
                    existing,
                ),
            )
            return
        }

        var conn: HttpURLConnection? = null
        try {
            setState(spec.id, ModelState.Downloading(existing, spec.expectedBytes))
            conn = (URL(spec.url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 25_000
                readTimeout = 35_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "LetsCode-Android/3.0")
                if (existing > 0) setRequestProperty("Range", "bytes=$existing-")
            }
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK && code != 206) {
                throw IOException("Model server replied with HTTP $code. Try again in a moment.")
            }
            val append = code == 206 && existing > 0
            if (!append) existing = 0L
            val total = when {
                code == 206 && conn.contentLengthLong > 0 -> existing + conn.contentLengthLong
                else -> spec.expectedBytes
            }

            FileOutputStream(part, append).use { out ->
                conn.inputStream.use { input ->
                    val buffer = ByteArray(128 * 1024)
                    var done = existing
                    var lastEmit = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        if (gen != currentGen()) return
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        done += n
                        val now = System.currentTimeMillis()
                        if (now - lastEmit > 110) {
                            lastEmit = now
                            setState(spec.id, ModelState.Downloading(done, total))
                        }
                    }
                    out.flush()
                    setState(spec.id, ModelState.Downloading(done, total))
                }
            }

            if (gen != currentGen()) return
            val finalLen = part.length()
            if (finalLen < spec.expectedBytes - 4096) {
                throw IOException("Download stopped early (${human(finalLen)} of ${human(spec.expectedBytes)}). Tap resume.")
            }
            if (file.exists()) file.delete()
            if (!part.renameTo(file)) {
                part.copyTo(file, overwrite = true)
                part.delete()
            }
            if (file.length() < spec.expectedBytes - 4096) {
                throw IOException("The downloaded file looks incomplete. Please try again.")
            }
            setState(spec.id, ModelState.Ready)
        } catch (c: CancellationException) {
            if (gen == currentGen()) {
                val have = if (part.exists()) part.length() else 0L
                setState(
                    spec.id,
                    if (have > 0) ModelState.Error("Paused at ${percent(spec, have)}%. Tap resume to continue.", have)
                    else ModelState.NotInstalled,
                )
            }
            throw c
        } catch (t: Throwable) {
            if (gen == currentGen()) {
                val have = if (part.exists()) part.length() else 0L
                setState(
                    spec.id,
                    ModelState.Error(t.message ?: "Download failed. Check your connection and try again.", have),
                )
            }
        } finally {
            runCatching { conn?.disconnect() }
        }
    }
}

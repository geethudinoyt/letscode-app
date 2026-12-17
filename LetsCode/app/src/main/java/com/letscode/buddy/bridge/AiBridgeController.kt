package com.letscode.buddy.bridge

import android.content.Context
import android.os.Build
import android.util.Log
import com.letscode.buddy.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

data class DeviceFlowUi(
    val userCode: String,
    val verificationUri: String,
    val verificationUriComplete: String?,
    val expiresInSec: Int,
)

data class AiBridgeState(
    val running: Boolean = false,
    val starting: Boolean = false,
    val port: Int = 8787,
    val localKey: String = "",
    val model: String = "kilo-auto/free",
    val signedIn: Boolean = false,
    val authBusy: Boolean = false,
    val deviceFlow: DeviceFlowUi? = null,
    val authError: String = "",
    val lastError: String = "",
    val requestCount: Long = 0L,
    val lastStatus: Int? = null,
    val lastMode: String = "",
    val testRunning: Boolean = false,
    val testOk: Boolean? = null,
    val testResult: String = "",
) {
    val baseUrl: String get() = "http://127.0.0.1:$port/v1"
    val authModeLabel: String
        get() = when {
            signedIn -> "Kilo account"
            running -> "Guest · anonymous free route"
            else -> "Not connected"
        }
}

/**
 * App-wide state and orchestration for the AI Bridge. The HTTP server itself runs inside
 * [AiBridgeService] so it keeps serving while the UI is closed; this controller owns the
 * preferences, OAuth device flow and the latest status shown by the Bridge screen.
 */
class AiBridgeController(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("ai_bridge_prefs", Context.MODE_PRIVATE)
    private val isRobolectric = runCatching { Build.FINGERPRINT.equals("robolectric", ignoreCase = true) }.getOrDefault(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val serverLock = Any()

    val auth = KiloAuthManager(app)

    private val localKeyValue: String by lazy { ensureLocalKey() }
    private val _state = MutableStateFlow(
        AiBridgeState(
            port = PORT,
            localKey = localKeyValue,
            model = MODEL,
            signedIn = auth.hasSession(),
            authError = auth.lastError.orEmpty(),
        ),
    )
    val state: StateFlow<AiBridgeState> = _state.asStateFlow()

    @Volatile
    private var server: AiBridgeServer? = null
    private var deviceLoginJob: Job? = null

    init {
        auth.onSessionChanged = { signedIn ->
            _state.update { current ->
                current.copy(
                    signedIn = signedIn,
                    authError = if (signedIn) "" else (auth.lastError ?: current.authError),
                )
            }
        }
    }

    private fun ensureLocalKey(): String {
        val existing = prefs.getString(KEY_LOCAL, null)
        if (!existing.isNullOrBlank()) return existing
        val bytes = ByteArray(24)
        SecureRandom().nextBytes(bytes)
        val key = "lc_bridge_" + bytes.joinToString("") { "%02x".format(it) }
        prefs.edit().putString(KEY_LOCAL, key).commit()
        return key
    }

    private fun upstreamOrigin(): String {
        if (BuildConfig.DEBUG) {
            val override = prefs.getString(KEY_DEBUG_UPSTREAM, null)?.trim()
            if (!override.isNullOrEmpty() && (override.startsWith("http://") || override.startsWith("https://"))) {
                return override.trimEnd('/')
            }
        }
        return KiloOAuth.GATEWAY_ORIGIN
    }

    /** Restart the foreground service if the participant had the bridge enabled last time. */
    fun autoResume() {
        if (isRobolectric) return
        if (prefs.getBoolean(KEY_DESIRED, false)) {
            _state.update { it.copy(starting = true, lastError = "") }
            runCatching { AiBridgeService.start(app) }.onFailure { t ->
                _state.update { it.copy(starting = false, lastError = "Could not start the bridge: ${t.message}") }
            }
        }
    }

    fun startBridge() {
        prefs.edit().putBoolean(KEY_DESIRED, true).apply()
        _state.update { it.copy(starting = true, lastError = "") }
        runCatching { AiBridgeService.start(app) }.onFailure { t ->
            _state.update { it.copy(starting = false, lastError = "Could not start the bridge: ${t.message}") }
        }
    }

    fun stopBridge() {
        prefs.edit().putBoolean(KEY_DESIRED, false).apply()
        runCatching { AiBridgeService.stop(app) }
        _state.update { it.copy(starting = false) }
    }

    /** Called by the service after it has entered the foreground. */
    fun onServiceStart(): Boolean = synchronized(serverLock) {
        server?.takeIf { it.isRunning }?.let {
            _state.update { current -> current.copy(running = true, starting = false) }
            return true
        }
        val candidate = AiBridgeServer(
            port = PORT,
            localKey = localKeyValue,
            model = MODEL,
            auth = auth,
            upstreamOrigin = upstreamOrigin(),
            userAgent = KiloOAuth.USER_AGENT,
            onRequestFinished = { status, durationMs, mode ->
                Log.d(TAG, "request finished status=$status durationMs=$durationMs mode=$mode")
                _state.update { current ->
                    current.copy(
                        requestCount = current.requestCount + 1,
                        lastStatus = status,
                        lastMode = mode,
                    )
                }
            },
        )
        val result = candidate.start()
        if (result.isSuccess) {
            server = candidate
            _state.update { current ->
                current.copy(running = true, starting = false, lastError = "", signedIn = auth.hasSession())
            }
            true
        } else {
            val error = result.exceptionOrNull()?.message ?: "Could not start the local bridge."
            _state.update { current -> current.copy(running = false, starting = false, lastError = error) }
            false
        }
    }

    fun onServiceDestroyed() = synchronized(serverLock) {
        server?.stop()
        server = null
        _state.update { current -> current.copy(running = false, starting = false) }
    }

    // ------------------------------------------------------------------ Kilo OAuth

    fun beginSignIn() {
        if (isRobolectric) return
        cancelSignIn()
        _state.update { it.copy(authBusy = true, authError = "") }
        deviceLoginJob = scope.launch {
            try {
                val code = auth.requestDeviceCode()
                _state.update { current ->
                    current.copy(
                        authBusy = true,
                        authError = "",
                        deviceFlow = DeviceFlowUi(
                            userCode = code.userCode,
                            verificationUri = code.verificationUri,
                            verificationUriComplete = code.verificationUriComplete,
                            expiresInSec = code.expiresInSec,
                        ),
                    )
                }
                var intervalMs = code.intervalSec * 1000L
                val deadline = System.currentTimeMillis() + code.expiresInSec * 1000L
                while (isActive && System.currentTimeMillis() < deadline) {
                    delay(intervalMs)
                    val poll = auth.pollDeviceToken(code.deviceCode)
                    if (!isActive) return@launch
                    when (poll) {
                        is DevicePoll.Success -> {
                            _state.update { current ->
                                current.copy(
                                    signedIn = true,
                                    authBusy = false,
                                    deviceFlow = null,
                                    authError = "",
                                    lastError = "",
                                )
                            }
                            Log.i(TAG, "Kilo account connected")
                            return@launch
                        }
                        DevicePoll.Pending -> Unit
                        DevicePoll.SlowDown -> intervalMs += 5000L
                        DevicePoll.Expired -> {
                            failSignIn("Kilo sign-in code expired. Tap Sign in with Kilo to get a new one.")
                            return@launch
                        }
                        DevicePoll.Denied -> {
                            failSignIn("Kilo sign-in was declined.")
                            return@launch
                        }
                        is DevicePoll.Failure -> {
                            failSignIn(poll.message)
                            return@launch
                        }
                    }
                }
                if (isActive) failSignIn("Kilo sign-in timed out. Tap Sign in with Kilo to try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                failSignIn(t.message ?: "Could not start Kilo sign-in.")
            }
        }
    }

    private fun failSignIn(message: String) {
        _state.update { current ->
            current.copy(authBusy = false, deviceFlow = null, authError = message)
        }
    }

    fun cancelSignIn() {
        deviceLoginJob?.cancel()
        deviceLoginJob = null
        _state.update { current -> current.copy(authBusy = false, deviceFlow = null, authError = "") }
    }

    fun signOut() {
        cancelSignIn()
        auth.clearAndRevoke()
        _state.update { current -> current.copy(signedIn = false, authError = "", deviceFlow = null, authBusy = false) }
    }

    // ------------------------------------------------------------------ self-test

    fun testBridge() {
        if (_state.value.testRunning) return
        val snapshot = _state.value
        if (!snapshot.running) {
            _state.update { it.copy(testOk = false, testResult = "Start the bridge first, then try again.") }
            return
        }
        _state.update { it.copy(testRunning = true, testOk = null, testResult = "") }
        scope.launch {
            try {
                val client = OkHttpClient.Builder()
                    .connectTimeout(10, TimeUnit.SECONDS)
                    .readTimeout(120, TimeUnit.SECONDS)
                    .writeTimeout(30, TimeUnit.SECONDS)
                    .callTimeout(130, TimeUnit.SECONDS)
                    .build()
                val body = JSONObject()
                    .put("model", snapshot.model)
                    .put("stream", false)
                    .put("max_tokens", 512)
                    .put(
                        "messages",
                        JSONArray().put(
                            JSONObject()
                                .put("role", "user")
                                .put("content", "What is 2 + 2? Reply with only the number."),
                        ),
                    )
                    .toString()
                val request = Request.Builder()
                    .url("http://127.0.0.1:${snapshot.port}/v1/chat/completions")
                    .header("Authorization", "Bearer ${snapshot.localKey}")
                    .header("User-Agent", "LetsCode-AI-Bridge-Test")
                    .post(body.toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()
                client.newCall(request).execute().use { response ->
                    val text = response.body?.string().orEmpty()
                    val parsed = runCatching { JSONObject(text) }.getOrNull()
                    if (response.isSuccessful) {
                        val content = parsed?.optJSONArray("choices")?.optJSONObject(0)
                            ?.optJSONObject("message")?.optString("content").orEmpty().trim()
                        val resolved = response.header("X-Bridge-Upstream-Model")
                            ?: parsed?.optString("model").orEmpty()
                        val mode = response.header("X-Bridge-Mode") ?: snapshot.authModeLabel
                        val result = buildString {
                            append("HTTP ${response.code}")
                            if (resolved.isNotBlank()) append(" · $resolved")
                            append(" · mode=$mode")
                            append(" — ")
                            append(if (content.isBlank()) "response received" else content.take(240))
                        }
                        _state.update { it.copy(testRunning = false, testOk = true, testResult = result) }
                    } else {
                        val error = parsed?.optJSONObject("error")?.optString("message")
                            ?.takeIf { it.isNotBlank() }
                            ?: text.take(300).ifBlank { "empty error response" }
                        _state.update { it.copy(testRunning = false, testOk = false, testResult = "HTTP ${response.code}: $error") }
                    }
                }
            } catch (t: Throwable) {
                _state.update {
                    it.copy(testRunning = false, testOk = false, testResult = "Test failed: ${t.message ?: "network error"}")
                }
            }
        }
    }

    fun port(): Int = PORT

    private companion object {
        const val TAG = "AiBridgeController"
        const val PORT = 8787
        const val MODEL = "kilo-auto/free"
        const val KEY_LOCAL = "local_key"
        const val KEY_DESIRED = "desired_running"
        const val KEY_DEBUG_UPSTREAM = "debug_upstream_origin"
    }
}

package com.letscode.buddy.bridge

import android.content.Context
import android.util.Log
import okhttp3.Call
import okhttp3.Callback
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

/** Public OAuth client configuration for the in-app AI Bridge. No client secret is used. */
object KiloOAuth {
    const val CLIENT_ID = "https://letscode-buddy.djalokyt27.workers.dev/api/oauth/client.json"
    const val ISSUER = "https://uts.kiloapps.io"
    const val GATEWAY_ORIGIN = "https://ai-gateway.kilo.ai"
    const val SCOPE = "kilo-gateway:inference"
    const val USER_AGENT = "LetsCode-AI-Bridge/${com.letscode.buddy.BuildConfig.VERSION_NAME}"
    private const val DEVICE_GRANT = "urn:ietf:params:oauth:grant-type:device_code"
}

data class DeviceCode(
    val deviceCode: String,
    val userCode: String,
    val verificationUri: String,
    val verificationUriComplete: String?,
    val expiresInSec: Int,
    val intervalSec: Int,
)

sealed interface DevicePoll {
    data class Success(val session: BridgeSession) : DevicePoll
    data object Pending : DevicePoll
    data object SlowDown : DevicePoll
    data object Expired : DevicePoll
    data object Denied : DevicePoll
    data class Failure(val message: String) : DevicePoll
}

/**
 * Owns the participant's Kilo OAuth session. Access tokens live for 10 minutes; refresh tokens
 * rotate on every refresh and are persisted atomically before the new access token is used.
 * All refresh work is serialized so two concurrent requests can never burn the same refresh token.
 */
class KiloAuthManager(context: Context) {
    private val store = SecureTokenStore(context)
    private val refreshLock = Any()

    @Volatile
    private var session: BridgeSession? = store.readSession()

    @Volatile
    var lastError: String? = null
        private set

    /** Invoked with true when a session is saved, false when it is cleared/expired. */
    var onSessionChanged: ((Boolean) -> Unit)? = null

    init {
        if (com.letscode.buddy.BuildConfig.DEBUG) {
            Log.i(TAG, "Android Keystore AES-GCM round trip: ${store.keystoreRoundTripWorks()}")
        }
    }

    private val authClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .callTimeout(45, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    fun hasSession(): Boolean = session?.refreshToken?.isNotBlank() == true

    fun currentRefreshToken(): String? = session?.refreshToken?.takeIf { it.isNotBlank() }

    /**
     * Returns a usable access token, refreshing under a lock when it is within 60 s of expiry.
     * Returns null when there is no session or a refresh failed (the bridge then uses guest mode).
     */
    fun getAccessToken(forceRefresh: Boolean = false): String? {
        val current = session ?: return null
        if (!forceRefresh && current.accessToken.isNotBlank() && current.expiresAt > System.currentTimeMillis() + 60_000L) {
            return current.accessToken
        }
        synchronized(refreshLock) {
            val latest = session ?: return null
            if (!forceRefresh && latest.accessToken.isNotBlank() && latest.expiresAt > System.currentTimeMillis() + 60_000L) {
                return latest.accessToken
            }
            return refreshLocked(latest)
        }
    }

    private fun refreshLocked(current: BridgeSession): String? {
        if (current.refreshToken.isBlank()) {
            clearLocalSession("No Kilo refresh token. Sign in again.")
            return null
        }
        var retriedCooldown = false
        while (true) {
            val body = FormBody.Builder()
                .add("grant_type", "refresh_token")
                .add("client_id", KiloOAuth.CLIENT_ID)
                .add("refresh_token", current.refreshToken)
                .build()
            val request = Request.Builder()
                .url("${KiloOAuth.ISSUER}/token")
                .header("Accept", "application/json")
                .header("User-Agent", KiloOAuth.USER_AGENT)
                .post(body)
                .build()
            val response = try {
                authClient.newCall(request).execute()
            } catch (e: IOException) {
                lastError = friendlyNetworkError("Refreshing your Kilo session", e)
                return null
            }
            response.use { res ->
                val text = res.body?.string().orEmpty()
                if (res.isSuccessful) {
                    val parsed = parseSession(text, fallbackRefresh = current.refreshToken)
                    if (parsed == null) {
                        lastError = "Kilo returned an incomplete session. Sign in again."
                        clearLocalSession(lastError)
                        return null
                    }
                    // Persist the rotated refresh token before using the new access token.
                    store.writeSession(parsed)
                    session = parsed
                    lastError = null
                    onSessionChanged?.invoke(true)
                    return parsed.accessToken
                }

                val error = errorCode(text)
                when {
                    res.code == 429 && !retriedCooldown -> {
                        // Safe to retry: the auth server explicitly says the current refresh token was kept.
                        retriedCooldown = true
                        val seconds = (res.header("Retry-After")?.toIntOrNull() ?: 1).coerceIn(1, 5)
                        try {
                            Thread.sleep(seconds * 1000L)
                        } catch (_: InterruptedException) {
                            Thread.currentThread().interrupt()
                            lastError = "Kilo refresh was interrupted."
                            return null
                        }
                        continue
                    }
                    res.code == 400 && error == "invalid_grant" -> {
                        lastError = "Kilo session expired. Sign in again."
                        clearLocalSession(lastError)
                        return null
                    }
                    res.code == 503 -> {
                        // Token requests must not be replayed after an uncertain 503 response.
                        lastError = "Kilo sign-in is temporarily unavailable. Reconnect your account."
                        clearLocalSession(lastError)
                        return null
                    }
                    else -> {
                        lastError = "Kilo refresh failed (HTTP ${res.code}${if (error.isNullOrBlank()) "" else ": $error"})."
                        if (res.code == 400) clearLocalSession(lastError)
                        return null
                    }
                }
            }
        }
    }

    fun requestDeviceCode(): DeviceCode {
        val form = FormBody.Builder()
            .add("client_id", KiloOAuth.CLIENT_ID)
            .add("scope", KiloOAuth.SCOPE)
            .build()
        val request = Request.Builder()
            .url("${KiloOAuth.ISSUER}/device_authorization")
            .header("Accept", "application/json")
            .header("User-Agent", KiloOAuth.USER_AGENT)
            .post(form)
            .build()
        val response = authClient.newCall(request).execute()
        response.use { res ->
            val text = res.body?.string().orEmpty()
            if (!res.isSuccessful) {
                throw IOException("HTTP ${res.code}: ${errorDescription(text) ?: "Could not start Kilo sign-in"}")
            }
            val json = JSONObject(text)
            val deviceCode = json.optString("device_code")
            val userCode = json.optString("user_code")
            val verificationUri = json.optString("verification_uri")
            if (deviceCode.isBlank() || userCode.isBlank() || verificationUri.isBlank()) {
                throw IOException("Kilo returned an incomplete device-code response")
            }
            return DeviceCode(
                deviceCode = deviceCode,
                userCode = userCode,
                verificationUri = verificationUri,
                verificationUriComplete = json.optString("verification_uri_complete").takeIf { it.isNotBlank() },
                expiresInSec = json.optInt("expires_in", 600).coerceIn(30, 1800),
                intervalSec = json.optInt("interval", 5).coerceIn(1, 30),
            )
        }
    }

    fun pollDeviceToken(deviceCode: String): DevicePoll {
        val form = FormBody.Builder()
            .add("grant_type", "urn:ietf:params:oauth:grant-type:device_code")
            .add("device_code", deviceCode)
            .add("client_id", KiloOAuth.CLIENT_ID)
            .build()
        val request = Request.Builder()
            .url("${KiloOAuth.ISSUER}/token")
            .header("Accept", "application/json")
            .header("User-Agent", KiloOAuth.USER_AGENT)
            .post(form)
            .build()
        val response = try {
            authClient.newCall(request).execute()
        } catch (e: IOException) {
            return DevicePoll.Failure(friendlyNetworkError("Checking Kilo sign-in", e))
        }
        response.use { res ->
            val text = res.body?.string().orEmpty()
            if (res.isSuccessful) {
                val parsed = parseSession(text, fallbackRefresh = null)
                if (parsed == null) return DevicePoll.Failure("Kilo returned an incomplete session. Try again.")
                store.writeSession(parsed)
                session = parsed
                lastError = null
                onSessionChanged?.invoke(true)
                return DevicePoll.Success(parsed)
            }
            return when (errorCode(text)) {
                "authorization_pending" -> DevicePoll.Pending
                "slow_down" -> DevicePoll.SlowDown
                "expired_token" -> DevicePoll.Expired
                "access_denied" -> DevicePoll.Denied
                "invalid_grant" -> DevicePoll.Failure("Sign-in expired. Start again.")
                else -> DevicePoll.Failure(
                    errorDescription(text) ?: "Kilo sign-in failed (HTTP ${res.code})",
                )
            }
        }
    }

    fun clearLocalSession(reason: String? = null) {
        val had = session != null
        session = null
        store.clearSession()
        if (reason != null) lastError = reason
        if (had) onSessionChanged?.invoke(false)
    }

    /** Best-effort revocation of the current refresh token; local state is cleared first. */
    fun clearAndRevoke() {
        val refresh = currentRefreshToken()
        clearLocalSession()
        if (refresh.isNullOrBlank()) return
        val form = FormBody.Builder()
            .add("client_id", KiloOAuth.CLIENT_ID)
            .add("token", refresh)
            .build()
        val request = Request.Builder()
            .url("${KiloOAuth.ISSUER}/revoke")
            .header("User-Agent", KiloOAuth.USER_AGENT)
            .post(form)
            .build()
        authClient.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                Log.d(TAG, "Kilo revoke failed: ${e.message}")
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { Log.d(TAG, "Kilo revoke HTTP ${it.code}") }
            }
        })
    }

    private fun parseSession(text: String, fallbackRefresh: String?): BridgeSession? {
        val json = runCatching { JSONObject(text) }.getOrNull() ?: return null
        val issued = json.optJSONArray("issued_tokens")
        var access = json.optString("access_token").takeIf { it.isNotBlank() }
        if (access == null && issued != null) {
            for (i in 0 until issued.length()) {
                val item = issued.optJSONObject(i) ?: continue
                if (item.optString("scope") == KiloOAuth.SCOPE) {
                    access = item.optString("access_token").takeIf { it.isNotBlank() }
                    break
                }
            }
        }
        if (access == null && issued != null && issued.length() > 0) {
            access = issued.optJSONObject(0)?.optString("access_token")?.takeIf { it.isNotBlank() }
        }
        val refresh = json.optString("refresh_token").takeIf { it.isNotBlank() } ?: fallbackRefresh
        if (access.isNullOrBlank() || refresh.isNullOrBlank()) return null
        val expiresIn = json.optLong("expires_in", 600L).coerceIn(60L, 3600L)
        return BridgeSession(
            accessToken = access,
            refreshToken = refresh,
            expiresAt = System.currentTimeMillis() + expiresIn * 1000L,
        )
    }

    private fun errorCode(text: String): String? {
        val json = runCatching { JSONObject(text) }.getOrNull() ?: return null
        return json.optString("error").takeIf { it.isNotBlank() }
    }

    private fun errorDescription(text: String): String? {
        val json = runCatching { JSONObject(text) }.getOrNull() ?: return null
        return json.optString("error_description").takeIf { it.isNotBlank() }
            ?: json.optString("message").takeIf { it.isNotBlank() }
    }

    private fun friendlyNetworkError(action: String, e: IOException): String {
        return when (e) {
            is UnknownHostException -> "$action failed: no internet connection."
            else -> "$action failed: ${e.message ?: "network error"}"
        }
    }

    private companion object {
        const val TAG = "KiloAuth"
    }
}

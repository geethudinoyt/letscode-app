package com.letscode.buddy.core

import android.content.Context
import android.content.SharedPreferences
import com.letscode.buddy.data.AppSettings

/** Model ids shared between settings, the model manager and the runtime cache. */
object ModelIds {
    /** Gemma 4 E2B via LiteRT-LM — the optional on-device model. */
    const val GEMMA_4_E2B = "gemma4e2b"
}

/**
 * Synchronous mirror of the handful of settings that non-suspending code needs right away
 * (which model file to load, where the Cloudflare Worker is, this phone's Control Room id,
 * whether cloud AI/voice are on, speech rate). DataStore stays the source of truth; every write
 * to it updates this cache.
 */
object RuntimePrefs {
    private const val NAME = "buddy_runtime"
    private const val KEY_MODEL = "model_id"
    private const val KEY_URL = "worker_url"
    private const val KEY_DEVICE = "device_id"
    private const val KEY_CLOUD_AI = "cloud_ai"
    private const val KEY_CLOUD_VOICE = "cloud_voice"
    private const val KEY_SPEECH_RATE = "speech_rate"
    private const val KEY_LINK = "background_link"
    private const val KEY_TIMEZONE = "timezone_id"
    private const val KEY_WIFI_ONLY = "wifi_only_model"
    private val DEVICE_ID_RE = Regex("^[A-Z0-9_-]{6,40}$")

    @Volatile
    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)
        }
    }

    fun sync(context: Context, s: AppSettings) {
        init(context)
        prefs?.edit()
            ?.putString(KEY_MODEL, s.modelId)
            ?.putString(KEY_URL, s.workerUrl)
            ?.putString(KEY_DEVICE, s.deviceId)
            ?.putBoolean(KEY_CLOUD_AI, s.cloudAi)
            ?.putBoolean(KEY_CLOUD_VOICE, s.cloudVoice)
            ?.putFloat(KEY_SPEECH_RATE, s.speechRate)
            ?.putBoolean(KEY_LINK, s.backgroundLink)
            ?.putString(KEY_TIMEZONE, s.timezoneId)
            ?.putBoolean(KEY_WIFI_ONLY, s.wifiOnlyModelDownload)
            ?.apply()
    }

    fun activeModelId(): String = prefs?.getString(KEY_MODEL, null) ?: ModelIds.GEMMA_4_E2B

    fun workerUrl(): String = prefs?.getString(KEY_URL, "") ?: ""

    /** This phone's Control Room id (auto-generated on first run, e.g. "DK7M2QP9X4RT"). */
    fun deviceId(): String = prefs?.getString(KEY_DEVICE, "") ?: ""

    fun cloudAiEnabled(): Boolean = prefs?.getBoolean(KEY_CLOUD_AI, true) ?: true

    fun cloudVoiceEnabled(): Boolean = prefs?.getBoolean(KEY_CLOUD_VOICE, true) ?: true

    fun speechRate(): Float = prefs?.getFloat(KEY_SPEECH_RATE, 1.0f) ?: 1.0f

    fun backgroundLinkEnabled(): Boolean = prefs?.getBoolean(KEY_LINK, true) ?: true

    fun wifiOnlyModelDownload(): Boolean = prefs?.getBoolean(KEY_WIFI_ONLY, true) ?: true

    /** Pinned time-zone id; blank means "follow the phone's current time zone". */
    fun timeZoneId(): String = prefs?.getString(KEY_TIMEZONE, "") ?: ""

    /** Effective time zone for all user-facing times and wall-clock schedules. */
    fun zone(): java.time.ZoneId = com.letscode.buddy.core.TimeZones.zoneFor(timeZoneId())

    /** True when a Worker URL and this phone's room id are available (no pairing code needed). */
    fun cloudConfigured(): Boolean {
        val id = deviceId().trim().uppercase()
        return workerUrl().isNotBlank() && DEVICE_ID_RE.matches(id)
    }
}

package com.letscode.buddy.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.letscode.buddy.core.ModelIds
import com.letscode.buddy.core.RuntimePrefs
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private val Context.dataStore by preferencesDataStore(name = "buddy_settings")

@Serializable
data class AppSettings(
    val onboardingDone: Boolean = false,
    /** True once the first-run permission walkthrough has been shown/completed. */
    val permissionsSetupDone: Boolean = false,
    val name: String = "",
    val role: String = "Participant",
    val eventName: String = "HackNite 2026",
    val startAt: Long = 0L,
    val deadlineAt: Long = 0L,
    val wakeOnStart: Boolean = true,
    val dailyBriefEnabled: Boolean = false,
    val dailyBriefMinute: Int = 8 * 60,
    val themeMode: String = "system",
    val dynamicColor: Boolean = false,
    /** Automatically look for a newer release when the app opens / returns to the foreground. */
    val autoUpdateCheck: Boolean = true,
    val speechRate: Float = 1.0f,
    val haptics: Boolean = true,
    val activeDocId: Long = -1L,
    val checklistScannedDocId: Long = -1L,
    /** Which on-device model is selected: [ModelIds.GEMMA_4_E2B] (default, smart) or [ModelIds.QWEN_0_5B] (lite). */
    val modelId: String = ModelIds.GEMMA_4_E2B,
    /** Cloudflare Worker base URL of the Buddy Control Room (ships pointed at the hackathon Worker). */
    val workerUrl: String = com.letscode.buddy.BuildConfig.DEFAULT_WORKER_URL,
    /** Stable id of this phone in the Control Room; every app joins automatically, no pairing code. */
    val deviceId: String = "",
    /** Use the cloud LLM (Llama 3.3 70B / Gemma-class via Workers AI) when online. */
    val cloudAi: Boolean = true,
    /** Use the neural cloud voice (Deepgram Aura) for call speech when online. */
    val cloudVoice: Boolean = true,
    /**
     * Keep a live connection to the Control Room (foreground service + WebSocket) so organizer
     * broadcasts arrive within about a second even when the app is closed.
     */
    val backgroundLink: Boolean = true,
    /**
     * Hackathon autopilot: automatically schedule stretch breaks, meals, hydration and milestone
     * calls (team check-in, checkpoint, working draft, feature freeze, demo video) across the event.
     */
    val autoPlan: Boolean = true,
    /** Planned-call keys the participant removed on purpose so the autopilot doesn't re-add them. */
    val dismissedPlanKeys: List<String> = emptyList(),
    /**
     * Pinned IANA time zone id for wall-clock plans and displayed times (e.g. "Asia/Kolkata").
     * Blank means "follow the phone's current time zone".
     */
    val timezoneId: String = "",
    // ---- Submission Pack (v3.0) ----
    val submissionTitle: String = "",
    val submissionPitch: String = "",
    val submissionRepo: String = "",
    val submissionVideo: String = "",
    val submissionBuild: String = "",
    val submissionReadme: Boolean = false,
    val submissionJudgeAccess: Boolean = false,
    // ---- Organizer handbook sync bookkeeping (v3.0) ----
    /** Signature ("version:addendaRev") of the organizer handbook already indexed on this phone. */
    val syncedHandbookSig: String = "",
    /** Document id of the locally indexed organizer handbook, replaced when a new version arrives. */
    val syncedHandbookDocId: Long = -1L,
    /** Only download the optional on-device model over Wi-Fi (protects mobile data). */
    val wifiOnlyModelDownload: Boolean = true,
    // ---- HACKNITE 2026 first-timer coach (v4.0) ----
    /** Solo or Team (HACKNITE track; final at registration). */
    val track: String = "Solo",
    /** Beginner, Some experience or Experienced. */
    val skillLevel: String = "Beginner",
    /** Team size including the participant (1..4). */
    val teamSize: Int = 1,
    /** Roles, tools or languages the participant enjoys. */
    val interests: String = "",
    /** True once the first 30 minutes checklist has been seeded into tasks. */
    val first30Seeded: Boolean = false,
    /** One-time migration that aligns existing HackNite installs with the real 24-hour UTC window. */
    val hackniteScheduleMigrated: Boolean = false,
    /** Idea currently being scoped in Idea → MVP. */
    val projectIdea: String = "",
    /** Stack the participant plans to use. */
    val projectStack: String = "",
    /** What already works right now (used by the progress mirror, pitch coach and README). */
    val projectNotes: String = "",
    /** HACKNITE freewill problem statement (specific and testable). */
    val submissionProblem: String = "",
    /** Short build note for the final submission. */
    val submissionBuildNote: String = "",
    /** Last README drafted by the submission drafter (kept so it can be copied again). */
    val readmeDraft: String = "",
    /** Quiet hours: suppress non-urgent calls/notifications while sleeping. */
    val quietHoursEnabled: Boolean = true,
    val quietStartMinute: Int = 23 * 60,
    val quietEndMinute: Int = 7 * 60,
    /** Team Finder profile (visible on the event board when finderVisible is true). */
    val finderSkills: String = "",
    val finderInterests: String = "",
    val finderTimezone: String = "",
    val finderBio: String = "",
    val finderLookingFor: String = "",
    val finderVisible: Boolean = false,
)

class SettingsStore(private val context: Context) {
    private val key = stringPreferencesKey("settings_json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        decode(prefs[key])
    }

    suspend fun get(): AppSettings = decode(context.dataStore.data.first()[key])

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        context.dataStore.edit { prefs ->
            val next = transform(decode(prefs[key]))
            prefs[key] = json.encodeToString(AppSettings.serializer(), next)
            RuntimePrefs.sync(context, next)
        }
    }

    suspend fun setActiveDoc(docId: Long) = update { it.copy(activeDocId = docId) }
    suspend fun setChecklistScanned(docId: Long) = update { it.copy(checklistScannedDocId = docId) }

    private fun decode(raw: String?): AppSettings {
        val s = if (raw.isNullOrBlank()) AppSettings()
        else runCatching { json.decodeFromString(AppSettings.serializer(), raw) }.getOrDefault(AppSettings())
        // Migrate retired/unknown model ids (e.g. the old "qwen1.5b") to the smart default so the
        // UI shows the right active model and RuntimePrefs always carries a valid catalog id.
        val canonical = com.letscode.buddy.ai.BuddyModels.byId(s.modelId).id
        // Auto-connect: installs from before the built-in Control Room have a blank Worker URL —
        // they switch to the bundled hackathon Worker. (Saving a blank URL also snaps back to it.)
        val url = s.workerUrl.trim().ifBlank { com.letscode.buddy.BuildConfig.DEFAULT_WORKER_URL }
        val role = "Participant"
        // Existing installs carry the previous default event name — migrate to HackNite.
        val eventName = s.eventName.trim().let {
            if (it.isBlank() || it.equals("HackNova 2026", ignoreCase = true)) "HackNite 2026" else it
        }
        // Invalid/retired time-zone ids fall back to "follow the phone".
        val timezoneId = com.letscode.buddy.core.TimeZones.sanitize(s.timezoneId)
        // v4.0: earlier builds shipped a fictional 36-hour local-time HackNite window. Align
        // HackNite installs once with the real HACKNITE 2026 24-hour UTC window (19 Dec 20:00 UTC
        // → 20 Dec 20:00 UTC). Custom event names are left untouched.
        val hackNite = eventName.equals(com.letscode.buddy.core.HackNiteEvent.NAME, ignoreCase = true)
        val migrated = if (hackNite && !s.hackniteScheduleMigrated) {
            s.copy(
                startAt = com.letscode.buddy.core.HackNiteEvent.START_AT,
                deadlineAt = com.letscode.buddy.core.HackNiteEvent.DEADLINE_AT,
                hackniteScheduleMigrated = true,
                dismissedPlanKeys = emptyList(),
            )
        } else s
        return if (
            migrated.modelId != s.modelId || migrated.workerUrl != s.workerUrl || migrated.role != s.role ||
            migrated.eventName != s.eventName || migrated.timezoneId != s.timezoneId ||
            migrated.startAt != s.startAt || migrated.deadlineAt != s.deadlineAt ||
            migrated.hackniteScheduleMigrated != s.hackniteScheduleMigrated ||
            migrated.dismissedPlanKeys != s.dismissedPlanKeys
        ) {
            migrated.copy(modelId = canonical, workerUrl = url, role = role, eventName = eventName, timezoneId = timezoneId)
        } else migrated
    }
}

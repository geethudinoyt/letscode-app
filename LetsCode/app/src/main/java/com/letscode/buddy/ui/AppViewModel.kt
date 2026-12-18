package com.letscode.buddy.ui

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.letscode.buddy.BuildConfig
import com.letscode.buddy.ServiceLocator
import com.letscode.buddy.agent.BuddyAgent
import com.letscode.buddy.ai.BuddyModels
import com.letscode.buddy.async.AsyncAnswerWorker
import com.letscode.buddy.ai.Chunker
import com.letscode.buddy.ai.ModelManager
import com.letscode.buddy.ai.ModelState
import com.letscode.buddy.ai.Prompting
import com.letscode.buddy.bridge.AiBridgeState
import com.letscode.buddy.calls.AppVisibility
import com.letscode.buddy.calls.CallCoordinator
import com.letscode.buddy.calls.CloudLinkService
import com.letscode.buddy.calls.HackathonPlanSync
import com.letscode.buddy.calls.RoomWatchdog
import com.letscode.buddy.calls.SystemScheduleSync
import com.letscode.buddy.core.CallReason
import com.letscode.buddy.core.CallRequest
import com.letscode.buddy.core.FinderProfile
import com.letscode.buddy.core.HandbookHealth
import com.letscode.buddy.core.HandbookHealthAnalyzer
import com.letscode.buddy.core.RuntimePrefs
import com.letscode.buddy.core.ScheduleCalc
import com.letscode.buddy.core.TimeFmt
import com.letscode.buddy.data.AppSettings
import com.letscode.buddy.data.db.ChunkEntity
import com.letscode.buddy.data.db.DocumentEntity
import com.letscode.buddy.data.db.HandbookGapEntity
import com.letscode.buddy.data.db.MessageEntity
import com.letscode.buddy.data.db.ScheduledCallEntity
import com.letscode.buddy.data.db.TaskEntity
import com.letscode.buddy.docs.DocumentImporter
import com.letscode.buddy.net.CloudHealth
import com.letscode.buddy.net.CloudResult
import com.letscode.buddy.net.HelpRequest
import com.letscode.buddy.net.TeamActionOutcome
import com.letscode.buddy.net.TeamInfo
import com.letscode.buddy.net.prettyModelName
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import com.letscode.buddy.update.UpdateManager
import com.letscode.buddy.update.UpdatePhase
import com.letscode.buddy.update.UpdateUiState
import com.letscode.buddy.voice.TtsSpeaker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.security.SecureRandom
import java.time.Instant
import java.time.ZoneId

/** UI state for the Cloudflare Control Room connection (Settings → Control Room). */
data class CloudUiState(
    val syncing: Boolean = false,
    val connected: Boolean = false,
    val lastSyncAt: Long = 0L,
    val message: String = "",
    val delivered: Int = 0,
    val scheduled: Int = 0,
    val inboxSize: Int = 0,
    val online: Int = 0,
    val phones: Int = 0,
    val health: CloudHealth? = null,
)

/**
 * Single app-level view model: profile, documents, checklist, schedules, model state, the
 * Cloudflare Control Room (cloud AI / neural voice / reminders) and the on-device model
 * manager. Shared by every tab so the UI stays in sync.
 */
class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application
    private val db = ServiceLocator.database
    private val settingsStore = ServiceLocator.settings
    private val engine = ServiceLocator.buddy
    private val importer = ServiceLocator.importer
    private val cloud = ServiceLocator.cloudClient
    private val cloudSync = ServiceLocator.cloudSync
    private val scope = viewModelScope
    private val sampleTts: TtsSpeaker by lazy { TtsSpeaker(app) }

    val modelManager: ModelManager = ServiceLocator.modelManager

    val settings: StateFlow<AppSettings> =
        settingsStore.settingsFlow.stateIn(scope, SharingStarted.Eagerly, AppSettings())
    val documents: StateFlow<List<DocumentEntity>> =
        db.documentDao().observeAll().stateIn(scope, SharingStarted.Eagerly, emptyList())
    val tasks: StateFlow<List<TaskEntity>> =
        db.taskDao().observeAll().stateIn(scope, SharingStarted.Eagerly, emptyList())
    val schedules: StateFlow<List<ScheduledCallEntity>> =
        db.scheduleDao().observeAll().stateIn(scope, SharingStarted.Eagerly, emptyList())
    val callLogs: StateFlow<List<com.letscode.buddy.data.db.CallLogEntity>> =
        db.callLogDao().observeAll().stateIn(scope, SharingStarted.Eagerly, emptyList())
    val recentMessages: StateFlow<List<MessageEntity>> =
        db.messageDao().observeRecent().stateIn(scope, SharingStarted.Eagerly, emptyList())
    /** Most-asked questions the handbook didn't answer (shown in Docs and shared with organizers). */
    val handbookGaps: StateFlow<List<HandbookGapEntity>> =
        db.handbookGapDao().observeTop(8).stateIn(scope, SharingStarted.Eagerly, emptyList())
    private val _handbookHealth = MutableStateFlow<HandbookHealth?>(null)
    /** Offline topic coverage check of the active handbook (null until a handbook is loaded). */
    val handbookHealth: StateFlow<HandbookHealth?> = _handbookHealth.asStateFlow()

    val modelStates: StateFlow<Map<String, ModelState>> = modelManager.states
    val modelState: StateFlow<ModelState> =
        combine(settings, modelManager.states) { s, map ->
            map[BuddyModels.byId(s.modelId).id] ?: ModelState.NotInstalled
        }.stateIn(scope, SharingStarted.Eagerly, ModelState.NotInstalled)

    val activeDoc: StateFlow<DocumentEntity?> =
        combine(documents, settings) { docs, s ->
            docs.firstOrNull { it.id == s.activeDocId } ?: docs.firstOrNull()
        }.stateIn(scope, SharingStarted.Eagerly, null)

    val importing = MutableStateFlow(false)
    val extractingTasks = MutableStateFlow(false)

    private val _toasts = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toasts: SharedFlow<String> = _toasts

    private val _cloudStatus = MutableStateFlow(CloudUiState())
    val cloudStatus: StateFlow<CloudUiState> = _cloudStatus.asStateFlow()

    /** Local OpenAI-compatible AI Bridge for participants' own apps. */
    val bridgeState: StateFlow<AiBridgeState> = ServiceLocator.bridge.state

    // ---------------------------------------------------------------- in-app auto update (v4.4)
    private val updateManager = UpdateManager(app)
    private val _updateState = MutableStateFlow(UpdateUiState())
    val updateState: StateFlow<UpdateUiState> = _updateState.asStateFlow()
    private var updateCheckJob: Job? = null
    private var updateDownloadJob: Job? = null
    private var installAfterPermission = false

    // ---------------------------------------------------------------- Hackathon HQ (v3.0): team + mentor help
    /** Current Team Room for this phone (null when not in a team). */
    val team = MutableStateFlow<TeamInfo?>(null)
    val teamBusy = MutableStateFlow(false)
    val teamError = MutableStateFlow("")
    /** This phone's mentor help requests ("Get unstuck"), newest first. */
    val helpRequests = MutableStateFlow<List<HelpRequest>>(emptyList())
    val helpBusy = MutableStateFlow(false)
    val helpError = MutableStateFlow("")

    init {
        ServiceLocator.bridge.autoResume()
        modelManager.refresh()
        // Keep the synchronous runtime mirror up to date (model id, worker url, code, voice...).
        scope.launch {
            settingsStore.settingsFlow.collect { s -> RuntimePrefs.sync(app, s) }
        }
        // Handbook health check for the active handbook; recomputed whenever the active doc changes.
        scope.launch {
            activeDoc.collectLatest { doc ->
                _handbookHealth.value = if (doc == null) {
                    null
                } else {
                    withContext(Dispatchers.Default) {
                        val chunks = db.chunkDao().forDoc(doc.id)
                        HandbookHealthAnalyzer.analyze(chunks.map { it.page to it.text }, doc.addedAt, doc.chunkCount)
                    }
                }
            }
        }
        // Resume any async questions left pending from a previous session, and kick them again
        // when the optional on-device model finishes downloading.
        scope.launch {
            runCatching { if (db.asyncQuestionDao().pending(1).isNotEmpty()) AsyncAnswerWorker.enqueue(app) }
        }
        scope.launch {
            modelManager.states.collect { map ->
                if (map.values.any { it is ModelState.Ready }) {
                    runCatching { if (db.asyncQuestionDao().pending(1).isNotEmpty()) AsyncAnswerWorker.enqueue(app) }
                }
            }
        }
        scope.launch {
            runCatching {
                val initial = settingsStore.get()
                if (initial.deviceId.isBlank()) {
                    // First launch of the auto-connect build: mint this phone's Control Room id.
                    // Rows from the old manual pairing-code flow are dropped so they can't ring twice.
                    runCatching { cloudSync.purgeLocal() }
                    settingsStore.update { it.copy(deviceId = generateDeviceId()) }
                }
                RuntimePrefs.sync(app, settingsStore.get())
                // Only reconcile schedules here when onboarding was ALREADY finished when this
                // view model started. A fresh onboarding handles its own sync; doing both raced
                // and could briefly rebuild the default HACKNITE window over a custom one.
                if (initial.onboardingDone) {
                    val seeded = settingsStore.get()
                    // v4.0 upgrade: existing installs get the adaptive first-30-minutes checklist too.
                    if (!seeded.first30Seeded) {
                        seedFirst30IfNeeded(
                            com.letscode.buddy.core.CoachLogic.normalizeTrack(seeded.track),
                            com.letscode.buddy.core.CoachLogic.normalizeSkill(seeded.skillLevel),
                            seeded.teamSize,
                            seeded.interests,
                            force = false,
                        )
                    }
                    syncSchedules()
                } else {
                    ServiceLocator.scheduler.rescheduleAll()
                }
            }
            // Foreground Control Room polling: auto-join, presence heartbeat and near-instant
            // delivery of broadcasts while the app is open. No pairing code involved.
            if (RuntimePrefs.cloudConfigured()) {
                launchHealthCheck(silent = true)
                launchSync(manual = false)
                // Keep the room reachable after the UI goes away: a foreground service holds a
                // WebSocket so broadcasts arrive in ~1 s even when the app is closed.
                val isRobolectric = runCatching { android.os.Build.FINGERPRINT }.getOrNull().equals("robolectric", ignoreCase = true)
                if (!isRobolectric && runCatching { settingsStore.get().backgroundLink }.getOrDefault(true)) {
                    RoomWatchdog.ensureScheduled(app)
                    CloudLinkService.start(app)
                }
            }
            while (isActive) {
                delay(15_000)
                if (AppVisibility.resumed && RuntimePrefs.cloudConfigured() && !_cloudStatus.value.syncing) {
                    launchSync(manual = false)
                }
            }
        }
        // Automatic update check, a moment after launch so it never competes with startup work.
        scope.launch {
            delay(1_400)
            autoCheckForUpdate()
        }
    }

    private fun toast(message: String) {
        _toasts.tryEmit(message)
    }

    // ------------------------------------------------------------------ profile

    fun completeOnboarding(
        name: String,
        role: String,
        eventName: String,
        startAt: Long,
        deadlineAt: Long,
        wakeOnStart: Boolean,
        track: String = "Solo",
        skillLevel: String = "Beginner",
        teamSize: Int = 1,
        interests: String = "",
    ) {
        val cleanTrack = com.letscode.buddy.core.CoachLogic.normalizeTrack(track)
        val cleanSkill = com.letscode.buddy.core.CoachLogic.normalizeSkill(skillLevel)
        val cleanTeam = if (cleanTrack == "Team") teamSize.coerceIn(2, 4) else 1
        scope.launch {
            val before = settingsStore.get()
            settingsStore.update {
                it.copy(
                    onboardingDone = true,
                    name = name.trim().ifBlank { "Hacker" },
                    role = "Participant",
                    eventName = eventName.trim().ifBlank { "My Hackathon" },
                    startAt = startAt,
                    deadlineAt = deadlineAt,
                    wakeOnStart = wakeOnStart,
                    autoPlan = true,
                    dismissedPlanKeys = emptyList(),
                    // Explicit onboarding choices are never overwritten by the one-time v4 migration.
                    hackniteScheduleMigrated = true,
                    track = cleanTrack,
                    skillLevel = cleanSkill,
                    teamSize = cleanTeam,
                    interests = interests.trim().take(120),
                )
            }
            seedFirst30IfNeeded(cleanTrack, cleanSkill, cleanTeam, interests, force = !before.first30Seeded)
            syncSchedules()
        }
    }

    /** Inserts (or replaces) the "First 30 minutes" checklist for the current track/skill. */
    private suspend fun seedFirst30IfNeeded(track: String, skill: String, teamSize: Int, interests: String, force: Boolean) {
        val dao = db.taskDao()
        val existing = dao.all().count { it.source == "FIRST30" }
        if (!force && existing > 0) return
        val now = System.currentTimeMillis()
        val items = com.letscode.buddy.core.CoachLogic.first30(track, skill, teamSize, interests)
        dao.deleteBySource("FIRST30")
        dao.insertAll(
            items.map { item ->
                TaskEntity(
                    title = "${String.format(java.util.Locale.US, "%02d", item.minute)}:00 · ${item.title}",
                    detail = item.detail,
                    source = "FIRST30",
                    createdAt = now + item.minute,
                )
            },
        )
        settingsStore.update { it.copy(first30Seeded = true) }
    }

    /** Rebuilds the first-30-minutes checklist from the latest onboarding answers. */
    fun reseedFirst30() {
        scope.launch {
            val s = settingsStore.get()
            seedFirst30IfNeeded(com.letscode.buddy.core.CoachLogic.normalizeTrack(s.track), com.letscode.buddy.core.CoachLogic.normalizeSkill(s.skillLevel), s.teamSize, s.interests, force = true)
            toast("First 30 minutes checklist refreshed.")
        }
    }

    /** Remembers the idea and stack currently being scoped so plans stay personalised. */
    fun updateProjectIdea(idea: String, stack: String) {
        scope.launch {
            settingsStore.update { it.copy(projectIdea = idea.trim().take(600), projectStack = stack.trim().take(120)) }
        }
    }

    /** Saves "what works right now" — used by the progress mirror, pitch coach and README writer. */
    fun updateProjectNotes(notes: String) {
        scope.launch {
            settingsStore.update { it.copy(projectNotes = notes.trim().take(1500)) }
        }
    }

    /** Quiet hours preference: suppress non-urgent calls and notifications while sleeping. */
    fun updateQuietHours(enabled: Boolean, startMinute: Int, endMinute: Int) {
        scope.launch {
            settingsStore.update {
                it.copy(
                    quietHoursEnabled = enabled,
                    quietStartMinute = startMinute.coerceIn(0, 1439),
                    quietEndMinute = endMinute.coerceIn(0, 1439),
                )
            }
            toast(
                if (enabled) "Quiet hours ${com.letscode.buddy.core.QuietHours.formatMinute(startMinute)} – ${com.letscode.buddy.core.QuietHours.formatMinute(endMinute)}. Deadlines and organizer calls still ring."
                else "Quiet hours off \u2014 all calls can ring.",
            )
        }
    }

    /** AI completion for the first-timer coach screens; caller labels the answer as general AI. */
    suspend fun askCoach(prompt: com.letscode.buddy.ai.CoachPrompt): com.letscode.buddy.ai.BuddyAnswer =
        withContext(Dispatchers.IO) {
            engine.complete(prompt.system, prompt.prompt, prompt.maxTokens, prompt.temperature)
        }

    /** Marks the first-run permission walkthrough as finished so Home opens next. */
    fun completePermissionsSetup() {
        scope.launch {
            settingsStore.update { it.copy(permissionsSetupDone = true) }
        }
    }

    fun updateProfileFull(
        name: String,
        role: String,
        eventName: String,
        startAt: Long,
        deadlineAt: Long,
        wakeOnStart: Boolean,
    ) {
        scope.launch {
            settingsStore.update {
                val windowMoved = it.startAt != startAt || it.deadlineAt != deadlineAt
                it.copy(
                    onboardingDone = true,
                    name = name.trim().ifBlank { it.name.ifBlank { "Hacker" } },
                    role = "Participant",
                    eventName = eventName.trim().ifBlank { it.eventName },
                    startAt = startAt,
                    deadlineAt = deadlineAt,
                    wakeOnStart = wakeOnStart,
                    hackniteScheduleMigrated = true,
                    // A moved event window gets the full autopilot plan back; same window keeps dismissals.
                    dismissedPlanKeys = if (windowMoved) emptyList() else it.dismissedPlanKeys,
                )
            }
            syncSchedules()
            toast("Profile saved. Your call schedule is up to date.")
        }
    }

    // ------------------------------------------------------------------ schedules

    private suspend fun syncSchedules() {
        SystemScheduleSync.sync(db, settingsStore, ServiceLocator.scheduler)
    }

    /**
     * Pins an IANA time zone for wall-clock plans and displayed times, or passes blank to follow
     * the phone's current time zone again. Regenerates the autopilot + morning briefs in the new
     * zone and re-arms every alarm.
     */
    fun setTimezone(zoneId: String) {
        scope.launch {
            val sanitized = com.letscode.buddy.core.TimeZones.sanitize(zoneId)
            settingsStore.update { it.copy(timezoneId = sanitized) }
            SystemScheduleSync.sync(db, settingsStore, ServiceLocator.scheduler, forceWallClock = true)
            ServiceLocator.scheduler.rescheduleAll()
            val zone = com.letscode.buddy.core.TimeZones.zoneFor(sanitized)
            toast(
                if (sanitized.isBlank()) "Time zone: following your phone (${com.letscode.buddy.core.TimeZones.label(zone)})."
                else "Time zone set to ${com.letscode.buddy.core.TimeZones.label(zone)} \u2014 wall-clock calls updated.",
            )
        }
    }

    /**
     * Explicit "Plan my hackathon": turns the autopilot back on, restores any removed planned
     * calls and returns how many are upcoming.
     */
    fun applyHackathonPlan() {
        scope.launch {
            val s = settingsStore.get()
            if (s.startAt <= 0L || s.deadlineAt <= s.startAt) {
                toast("Set your hackathon start and deadline in Settings \u2192 Your profile first.")
                return@launch
            }
            val planned = HackathonPlanSync.enableAndSync(db.scheduleDao(), ServiceLocator.scheduler, settingsStore)
            val now = System.currentTimeMillis()
            toast(
                if (planned.isNotEmpty()) "Hackathon plan armed \u2014 ${planned.size} breaks, meals and milestone calls scheduled."
                else "Nothing left to plan in this event window \u2014 it may already be over.",
            )
        }
    }

    /** Plan screen switch: enable (and rebuild) or disable the hackathon autopilot. */
    fun setAutoPlan(enabled: Boolean) {
        scope.launch {
            if (enabled) {
                val s = settingsStore.get()
                if (s.startAt <= 0L || s.deadlineAt <= s.startAt) {
                    toast("Set your hackathon start and deadline in Settings \u2192 Your profile first.")
                    return@launch
                }
                val planned = HackathonPlanSync.enableAndSync(db.scheduleDao(), ServiceLocator.scheduler, settingsStore)
                toast(if (planned.isNotEmpty()) "Hackathon autopilot on \u2014 ${planned.size} breaks, meals and milestone calls armed." else "Autopilot is on, but there's nothing left to plan in this event window.")
            } else {
                val removed = HackathonPlanSync.disable(db.scheduleDao(), ServiceLocator.scheduler, settingsStore)
                toast("Hackathon autopilot off \u2014 cleared $removed planned calls.")
            }
        }
    }

    /** Runs a canned agent command from Home/Chat quick actions and toasts its first line. */
    fun runAgentCommand(text: String) {
        scope.launch {
            val reply = try {
                BuddyAgent.handle(text)?.reply
            } catch (c: CancellationException) {
                throw c
            } catch (_: Throwable) {
                null
            }
            val line = reply
                ?.lineSequence()
                ?.firstOrNull { it.isNotBlank() }
                ?.let { Prompting.stripForSpeech(it) }
                ?.trim()
                ?.trim('*')
            toast(line?.take(180) ?: "I couldn't do that one \u2014 try it from Chat.")
        }
    }

    fun setScheduleEnabled(id: Long, enabled: Boolean) {
        scope.launch {
            val dao = db.scheduleDao()
            val row = dao.get(id) ?: return@launch
            val now = System.currentTimeMillis()
            if (enabled && row.triggerAt <= now && !row.repeatDaily) {
                toast("That moment has already passed.")
                return@launch
            }
            var updated = row.copy(enabled = enabled)
            if (enabled && row.triggerAt <= now && row.repeatDaily) {
                updated = updated.copy(triggerAt = ScheduleCalc.nextDailyOccurrence(row.minuteOfDay.coerceAtLeast(0), now))
            }
            dao.upsert(updated)
            ServiceLocator.scheduler.schedule(updated)
            if (row.key == "daily_brief") {
                settingsStore.update { it.copy(dailyBriefEnabled = enabled) }
            }
        }
    }

    fun setDailyBriefTime(minuteOfDay: Int) {
        scope.launch {
            settingsStore.update { it.copy(dailyBriefMinute = minuteOfDay.coerceIn(0, 1439)) }
            syncSchedules()
            toast("Morning briefs moved to ${formatMinute(minuteOfDay)}.")
        }
    }

    private fun formatMinute(minuteOfDay: Int): String {
        val h = minuteOfDay / 60
        val m = minuteOfDay % 60
        val ampm = if (h < 12) "AM" else "PM"
        val h12 = when {
            h % 12 == 0 -> 12
            else -> h % 12
        }
        return String.format(java.util.Locale.US, "%d:%02d %s", h12, m, ampm)
    }

    fun addCustomCall(title: String, note: String, triggerAt: Long) {
        scope.launch {
            if (triggerAt <= System.currentTimeMillis() + 5_000) {
                toast("Pick a time at least a few seconds from now.")
                return@launch
            }
            val cleanTitle = title.trim().ifBlank { "Reminder from Buddy" }.take(48)
            val cleanNote = note.trim().take(160)
            val row = ScheduledCallEntity(
                key = "custom_${System.currentTimeMillis()}",
                title = cleanTitle,
                subtitle = cleanNote.ifBlank { "Tap to hear your reminder" },
                reason = CallReason.CUSTOM.key,
                triggerAt = triggerAt,
                repeatDaily = false,
                enabled = true,
                note = cleanNote,
            )
            val id = db.scheduleDao().upsert(row)
            ServiceLocator.scheduler.schedule(row.copy(id = id))
            toast("Buddy will call you ${TimeFmt.relative(triggerAt)}.")
        }
    }

    /** Deletes a scheduled call; cloud-originated reminders are also cancelled on the Worker. */
    fun deleteSchedule(id: Long) {
        scope.launch {
            val dao = db.scheduleDao()
            val row = dao.get(id)
            ServiceLocator.scheduler.cancel(id)
            if (row != null && row.key.startsWith(HackathonPlanSync.KEY_PREFIX)) {
                // Remember the removal so the autopilot doesn't re-add it on the next sync.
                settingsStore.update { it.copy(dismissedPlanKeys = (it.dismissedPlanKeys + row.key).distinct()) }
            }
            if (row != null && row.key.startsWith("cloud_")) {
                // Control Room items are broadcasts, so deleting here only drops it from THIS
                // phone (and marks it locally cancelled so the next sync doesn't re-arm it).
                val cloudId = row.key.removePrefix("cloud_")
                runCatching { db.cloudEventDao().updateStatus(cloudId, "cancelled") }
            }
            dao.delete(id)
        }
    }

    /** Arms a one-shot test call a few seconds from now to demo the full-screen call. */
    fun ringSoon(seconds: Int = 10) {
        scope.launch {
            val now = System.currentTimeMillis()
            val row = ScheduledCallEntity(
                key = "test_$now",
                title = "Let's Code · Test call",
                subtitle = "Proof that your buddy can really ring you",
                reason = CallReason.TEST.key,
                triggerAt = now + seconds * 1000L,
                repeatDaily = false,
                enabled = true,
                isTest = true,
                note = "test",
            )
            val id = db.scheduleDao().upsert(row)
            ServiceLocator.scheduler.schedule(row.copy(id = id))
            val exact = ServiceLocator.scheduler.canScheduleExact()
            toast(
                if (exact) {
                    "Ring armed for $seconds seconds from now. Lock your screen to see the full incoming-call UI."
                } else {
                    "Ring armed for about $seconds seconds from now. For on-time calls, allow exact alarms in Plan → Reliability check."
                },
            )
        }
    }

    /** Starts an in-app call immediately (connects straight away). */
    fun callMeNow() {
        CallCoordinator.ring(
            CallRequest(
                title = "Buddy · Voice call",
                subtitle = "Ask anything — handbook or general",
                reason = CallReason.VOICE_ASK,
                autoAccept = true,
            ),
        )
    }

    fun previewCall(reason: CallReason) {
        val s = settings.value
        val (title, subtitle) = when (reason) {
            CallReason.EVENT_START -> "Hackathon starts now" to "${s.eventName} is kicking off"
            CallReason.DEADLINE_6H -> "6 hours to submit" to "Open your Submission Pack and lock in your final checks"
            CallReason.DEADLINE_2H -> "2 hours to submit" to "Final checks before the portal closes"
            CallReason.DAILY_BRIEF -> "Morning brief" to "Your ${s.eventName} game plan"
            CallReason.TEST -> "Let's Code · Test call" to "A quick hello from Buddy"
            else -> "Buddy · Voice call" to "Ask anything — handbook or general"
        }
        CallCoordinator.ring(CallRequest(title = title, subtitle = subtitle, reason = reason, autoAccept = true))
    }

    // ------------------------------------------------------------------ documents

    fun importUri(uri: Uri, displayName: String? = null) {
        if (importing.value) return
        scope.launch {
            importing.value = true
            try {
                val extracted = withContext(Dispatchers.IO) { importer.fromUri(uri, displayName) }
                val id = persistExtracted(extracted)
                settingsStore.setActiveDoc(id)
                toast("“${extracted.title}” is ready. Ask Buddy anything about it.")
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                toast(t.message ?: "Couldn't import that file. Try a different PDF or TXT.")
            } finally {
                importing.value = false
            }
        }
    }

    fun importPasted(title: String, text: String) {
        if (importing.value) return
        scope.launch {
            importing.value = true
            try {
                val extracted = withContext(Dispatchers.IO) { importer.fromPastedText(title, text) }
                val id = persistExtracted(extracted)
                settingsStore.setActiveDoc(id)
                toast("“${extracted.title}” is ready. Ask Buddy anything about it.")
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                toast(t.message ?: "Paste some text first.")
            } finally {
                importing.value = false
            }
            Unit
        }
    }

    fun importSample() {
        if (importing.value) return
        scope.launch {
            importing.value = true
            try {
                val extracted = withContext(Dispatchers.IO) { importer.loadSample() }
                val chunks = Chunker.chunkPages(extracted.pages)
                val existing = documents.value.firstOrNull { it.title == extracted.title }
                val id: Long
                if (existing != null) {
                    // Refresh the bundled sample in place so installs from older handbook editions
                    // (and their chat history) move to the current HACKNITE 2026 facts.
                    db.chunkDao().deleteForDoc(existing.id)
                    db.documentDao().delete(existing.id)
                    db.documentDao().insert(
                        DocumentEntity(
                            id = existing.id,
                            title = extracted.title.take(80),
                            kind = extracted.kind,
                            pageCount = extracted.pages.size,
                            chunkCount = chunks.size,
                            charCount = extracted.charCount,
                            addedAt = System.currentTimeMillis(),
                            sizeBytes = extracted.sizeBytes,
                        ),
                    )
                    db.chunkDao().insertAll(chunks.map { ChunkEntity(docId = existing.id, page = it.page, ord = it.ord, text = it.text) })
                    id = existing.id
                } else {
                    id = persistExtracted(extracted)
                }
                settingsStore.setActiveDoc(id)
                toast(
                    if (existing != null) "Sample handbook refreshed to the current HACKNITE 2026 edition."
                    else "Sample handbook loaded. Try asking about the submission deadline!",
                )
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                toast(t.message ?: "Couldn't load the sample handbook.")
            } finally {
                importing.value = false
            }
        }
    }

    private suspend fun persistExtracted(extracted: DocumentImporter.Extracted): Long {
        val chunks = Chunker.chunkPages(extracted.pages)
        if (chunks.isEmpty()) throw IOException("No readable text found in this document.")
        val docId = db.documentDao().insert(
            DocumentEntity(
                title = extracted.title.take(80),
                kind = extracted.kind,
                pageCount = extracted.pages.size,
                chunkCount = chunks.size,
                charCount = extracted.charCount,
                addedAt = System.currentTimeMillis(),
                sizeBytes = extracted.sizeBytes,
            ),
        )
        db.chunkDao().insertAll(chunks.map { ChunkEntity(docId = docId, page = it.page, ord = it.ord, text = it.text) })
        return docId
    }

    fun setActiveDoc(id: Long) {
        scope.launch { settingsStore.setActiveDoc(id) }
    }

    fun deleteDoc(doc: DocumentEntity) {
        scope.launch {
            db.chunkDao().deleteForDoc(doc.id)
            db.messageDao().clear(doc.id)
            db.asyncQuestionDao().deleteForDoc(doc.id)
            db.documentDao().delete(doc.id)
            val s = settingsStore.get()
            if (s.activeDocId == doc.id) {
                settingsStore.setActiveDoc(db.documentDao().latest()?.id ?: -1L)
            }
            toast("Removed “${doc.title}” from your library.")
        }
    }

    // ------------------------------------------------------------------ checklist

    fun toggleTask(task: TaskEntity) {
        scope.launch { db.taskDao().setDone(task.id, !task.done) }
    }

    fun addTask(title: String, detail: String = "") {
        val clean = title.trim()
        if (clean.isEmpty()) return
        scope.launch {
            db.taskDao().insert(TaskEntity(title = clean.take(90), detail = detail.trim().take(160), source = "MANUAL"))
        }
    }

    fun deleteTask(task: TaskEntity) {
        scope.launch { db.taskDao().delete(task) }
    }

    fun generateChecklist() {
        val doc = activeDoc.value
        if (doc == null) {
            toast("Load a handbook first — then I'll pull out the action items.")
            return
        }
        if (!ServiceLocator.buddy.aiAvailable()) {
            toast("Buddy needs a brain first — check your connection or download an on-device model in Settings.")
            return
        }
        if (extractingTasks.value) return
        extractingTasks.value = true
        scope.launch {
            try {
                val found = engine.extractChecklist(doc)
                if (found.isEmpty()) {
                    toast("I couldn't spot clear action items in this one. Add them manually below.")
                    return@launch
                }
                val doneByTitle = db.taskDao().all().filter { it.source == "AI" }.associate { it.title.lowercase() to it.done }
                db.taskDao().deleteBySource("AI")
                db.taskDao().insertAll(
                    found.map { t ->
                        val detail = listOfNotNull(
                            t.whenText.takeIf { it.isNotBlank() && !it.equals("anytime", true) },
                            t.detail.takeIf { it.isNotBlank() },
                        ).joinToString(" · ")
                        TaskEntity(
                            title = t.title.take(80),
                            detail = detail.take(160),
                            done = doneByTitle[t.title.lowercase()] ?: false,
                            source = "AI",
                        )
                    },
                )
                settingsStore.setChecklistScanned(doc.id)
                toast("Added ${found.size} action items from “${doc.title.take(28)}”.")
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                toast("Checklist scan failed: ${t.message ?: "unknown error"}")
            } finally {
                extractingTasks.value = false
            }
        }
    }

    // ------------------------------------------------------------------ on-device models

    fun selectModel(id: String) {
        val spec = BuddyModels.byId(id)
        if (settings.value.modelId == spec.id) return
        scope.launch {
            val ready = modelManager.isReady(spec)
            if (ready) runCatching { ServiceLocator.llm.close() }
            settingsStore.update { it.copy(modelId = spec.id) }
            toast(
                if (ready) "${spec.name} is now the on-device model."
                else "${spec.name} selected. Download it to use it offline.",
            )
        }
    }

    fun downloadModel(id: String = settings.value.modelId) {
        modelManager.download(BuddyModels.byId(id))
    }

    fun pauseModelDownload(id: String = settings.value.modelId) {
        modelManager.pause(BuddyModels.byId(id))
    }

    fun deleteModel(id: String = settings.value.modelId) {
        val spec = BuddyModels.byId(id)
        scope.launch {
            if (settings.value.modelId == spec.id) runCatching { ServiceLocator.llm.close() }
            modelManager.delete(spec)
            toast("${spec.name} removed from this phone.")
        }
    }

    // ------------------------------------------------------------------ settings

    fun setThemeMode(mode: String) {
        scope.launch { settingsStore.update { it.copy(themeMode = mode) } }
    }

    fun setDynamicColor(enabled: Boolean) {
        scope.launch { settingsStore.update { it.copy(dynamicColor = enabled) } }
    }

    fun setSpeechRate(rate: Float) {
        scope.launch { settingsStore.update { it.copy(speechRate = rate.coerceIn(0.7f, 1.4f)) } }
    }

    fun setHaptics(enabled: Boolean) {
        scope.launch { settingsStore.update { it.copy(haptics = enabled) } }
    }

    fun setWifiOnlyModelDownload(enabled: Boolean) {
        scope.launch {
            settingsStore.update { it.copy(wifiOnlyModelDownload = enabled) }
            toast(if (enabled) "Model download set to Wi-Fi only." else "Model download can now use mobile data.")
        }
    }

    /** Saves the Submission Pack fields (title, pitch, links, README & judge-access confirmations). */
    fun updateSubmission(
        title: String,
        pitch: String,
        repo: String,
        video: String,
        build: String,
        readme: Boolean,
        judge: Boolean,
        problem: String? = null,
        buildNote: String? = null,
        notes: String? = null,
        readmeDraft: String? = null,
    ) {
        scope.launch {
            settingsStore.update {
                it.copy(
                    submissionTitle = title.trim().take(80),
                    submissionPitch = pitch.trim().take(1200),
                    submissionRepo = repo.trim().take(300),
                    submissionVideo = video.trim().take(300),
                    submissionBuild = build.trim().take(300),
                    submissionReadme = readme,
                    submissionJudgeAccess = judge,
                    submissionProblem = (problem ?: it.submissionProblem).trim().take(400),
                    submissionBuildNote = (buildNote ?: it.submissionBuildNote).trim().take(1200),
                    projectNotes = (notes ?: it.projectNotes).trim().take(1500),
                    readmeDraft = (readmeDraft ?: it.readmeDraft).trim().take(8000),
                )
            }
            toast("Submission Pack saved.")
        }
    }

    /** Saves project facts collected in the pitch coach without touching submission checks. */
    fun savePitchFacts(title: String, problem: String, notes: String) {
        scope.launch {
            settingsStore.update {
                it.copy(
                    submissionTitle = title.trim().take(80),
                    submissionProblem = problem.trim().take(400),
                    projectNotes = notes.trim().take(1500),
                )
            }
        }
    }

    // ------------------------------------------------------------------ Team Finder (v4.0)

    val finderProfiles = MutableStateFlow<List<FinderProfile>>(emptyList())
    val finderBusy = MutableStateFlow(false)
    val finderError = MutableStateFlow("")
    val finderNotice = MutableStateFlow("")

    private suspend fun finderContext(): Pair<String, String>? {
        val s = settingsStore.get()
        val base = cloud.normalizeBase(s.workerUrl)
        val deviceId = cloud.normalizeCode(s.deviceId)
        if (base.isBlank() || !cloud.validCode(deviceId)) return null
        return base to deviceId
    }

    fun refreshTeamFinder() {
        scope.launch {
            val (base, deviceId) = finderContext() ?: run {
                finderError.value = "Organizer alerts aren't connected, so Team Finder is unavailable right now."
                return@launch
            }
            finderBusy.value = true
            when (val res = cloud.finderList(base, deviceId)) {
                is CloudResult.Ok -> {
                    finderProfiles.value = res.value
                    finderError.value = ""
                }
                is CloudResult.Err -> finderError.value = res.message
            }
            finderBusy.value = false
        }
    }

    fun publishFinderProfile(
        name: String,
        skills: String,
        interests: String,
        timezone: String,
        bio: String,
        lookingFor: String,
        track: String,
    ) {
        scope.launch {
            val (base, deviceId) = finderContext() ?: run {
                finderError.value = "Organizer alerts aren't connected, so Team Finder is unavailable right now."
                return@launch
            }
            finderBusy.value = true
            val profile = FinderProfile(
                deviceId = deviceId,
                name = name.trim().take(40).ifBlank { settingsStore.get().name.ifBlank { "Hacker" } },
                track = com.letscode.buddy.core.CoachLogic.normalizeTrack(track),
                skills = skills.trim().take(160),
                interests = interests.trim().take(160),
                timezone = timezone.trim().take(48),
                bio = bio.trim().take(240),
                lookingFor = lookingFor.trim().take(120),
                updatedAt = System.currentTimeMillis(),
            )
            when (val res = cloud.finderUpsert(base, profile)) {
                is CloudResult.Ok -> {
                    settingsStore.update {
                        it.copy(
                            finderVisible = true,
                            finderSkills = profile.skills,
                            finderInterests = profile.interests,
                            finderTimezone = profile.timezone,
                            finderBio = profile.bio,
                            finderLookingFor = profile.lookingFor,
                        )
                    }
                    finderNotice.value = "You're on the Team Finder board. Teammates can now send you a hello."
                    finderError.value = ""
                    refreshTeamFinder()
                }
                is CloudResult.Err -> {
                    finderError.value = res.message
                    finderNotice.value = ""
                }
            }
            finderBusy.value = false
        }
    }

    fun removeFinderProfile() {
        scope.launch {
            val ctx = finderContext()
            if (ctx != null) cloud.finderRemove(ctx.first, ctx.second)
            settingsStore.update { it.copy(finderVisible = false) }
            finderProfiles.value = emptyList()
            finderNotice.value = "Your Team Finder profile was removed."
            finderError.value = ""
        }
    }

    fun waveFinder(targetDeviceId: String, message: String, onDone: (Boolean) -> Unit = {}) {
        scope.launch {
            val (base, deviceId) = finderContext() ?: run {
                finderError.value = "Team Finder needs organizer alerts to be connected."
                onDone(false)
                return@launch
            }
            finderBusy.value = true
            val s = settingsStore.get()
            val res = cloud.finderWave(base, deviceId, s.name.ifBlank { "A builder" }, targetDeviceId, message)
            when (res) {
                is CloudResult.Ok -> {
                    finderNotice.value = "Hello sent. It arrives on their phone as a Buddy notification."
                    finderError.value = ""
                    onDone(true)
                }
                is CloudResult.Err -> {
                    finderError.value = res.message
                    onDone(false)
                }
            }
            finderBusy.value = false
        }
    }

    // ------------------------------------------------------------------ Cloudflare Control Room

    /** This phone's stable Control Room id, e.g. "DK7M2QP9X4RT" (A–Z/0–9, 13 chars). */
    private fun generateDeviceId(): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val random = SecureRandom()
        return "D" + (1..12).map { alphabet[random.nextInt(alphabet.length)] }.joinToString("")
    }

    /**
     * Saves the Control Room options. The Worker URL ships pre-filled with the hackathon Worker
     * (blank snaps back to it), so every install stays auto-connected to the same room — there
     * is no pairing code to manage.
     */
    fun updateCloudConfig(workerUrl: String, cloudAi: Boolean, cloudVoice: Boolean) {
        scope.launch {
            val cleanUrl = cloud.normalizeBase(workerUrl).ifBlank { BuildConfig.DEFAULT_WORKER_URL }
            val s = settingsStore.get()
            var deviceId = cloud.normalizeCode(s.deviceId)
            if (!cloud.validCode(deviceId)) deviceId = generateDeviceId()
            val changed = s.workerUrl != cleanUrl || s.deviceId != deviceId
            settingsStore.update {
                it.copy(workerUrl = cleanUrl, deviceId = deviceId, cloudAi = cloudAi, cloudVoice = cloudVoice)
            }
            RuntimePrefs.sync(app, settingsStore.get())
            if (changed) {
                runCatching { cloudSync.purgeLocal() }
                _cloudStatus.value = CloudUiState()
            }
            toast("Preferences saved. Connecting for alerts…")
            launchHealthCheck(silent = false)
            launchSync(manual = true)
        }
    }

    fun syncCloudNow() {
        if (!RuntimePrefs.cloudConfigured()) {
            toast("Connecting for organizer alerts…")
            scope.launch {
                val s = settingsStore.get()
                var deviceId = cloud.normalizeCode(s.deviceId)
                if (!cloud.validCode(deviceId)) deviceId = generateDeviceId()
                if (s.deviceId != deviceId) settingsStore.update { it.copy(deviceId = deviceId) }
                RuntimePrefs.sync(app, settingsStore.get())
                launchSync(manual = true)
            }
            return
        }
        launchSync(manual = true)
    }

    fun testCloudConnection() {
        launchHealthCheck(silent = false)
    }

    /**
     * "Stay reachable when closed": keeps a foreground service + WebSocket to the Control Room so
     * organizer broadcasts, reminders and Buddy calls arrive within about a second even when the
     * app UI is closed or swiped away.
     */
    fun setBackgroundLink(enabled: Boolean) {
        scope.launch {
            settingsStore.update { it.copy(backgroundLink = enabled) }
            RuntimePrefs.sync(app, settingsStore.get())
            if (enabled) {
                com.letscode.buddy.calls.RoomWatchdog.ensureScheduled(app)
                CloudLinkService.start(app)
                toast("Buddy stays reachable — broadcasts arrive even when the app is closed.")
            } else {
                CloudLinkService.stop(app)
                com.letscode.buddy.calls.RoomWatchdog.cancel(app)
                toast("Background connection off — broadcasts arrive when you next open the app.")
            }
        }
    }

    private fun launchHealthCheck(silent: Boolean) {
        scope.launch {
            val s = settingsStore.get()
            val base = cloud.normalizeBase(s.workerUrl)
            if (base.isBlank()) {
                if (!silent) toast("Alert service is not configured.")
                return@launch
            }
            when (val res = cloud.health(base)) {
                is CloudResult.Ok -> {
                    _cloudStatus.update {
                        it.copy(
                            connected = true,
                            health = res.value,
                            message = if (it.online > 0 || it.lastSyncAt > 0) it.message else "Connected · ${prettyModelName(res.value.textModel)} + ${prettyModelName(res.value.ttsModel)}",
                        )
                    }
                    if (!silent) {
                        toast("Worker online · ${prettyModelName(res.value.textModel)} + ${prettyModelName(res.value.ttsModel)}")
                    }
                }

                is CloudResult.Err -> {
                    _cloudStatus.update { it.copy(connected = false, message = "Worker error: ${res.message}") }
                    if (!silent) toast("Worker check failed: ${res.message}")
                }
            }
        }
    }

    private fun launchSync(manual: Boolean) {
        if (_cloudStatus.value.syncing) {
            if (manual) toast("Sync is already running…")
            return
        }
        scope.launch {
            _cloudStatus.update { it.copy(syncing = true) }
            try {
                val out = cloudSync.syncNow()
                if (out.ok) team.value = out.team
                _cloudStatus.update { st ->
                    if (out.ok) {
                        st.copy(
                            syncing = false,
                            connected = true,
                            lastSyncAt = System.currentTimeMillis(),
                            message = out.message,
                            delivered = out.delivered,
                            scheduled = out.scheduled,
                            inboxSize = out.total,
                            online = out.online,
                            phones = out.phones,
                        )
                    } else {
                        st.copy(syncing = false, connected = false, message = out.message)
                    }
                }
                if (BuildConfig.DEBUG) Log.d("CloudSync", "manual=$manual ok=${out.ok} msg=${out.message} delivered=${out.delivered} scheduled=${out.scheduled}")
                if (manual) {
                    toast(
                        if (out.ok) {
                            if (out.delivered > 0 || out.scheduled > 0) "Synced · ${out.delivered} delivered now, ${out.scheduled} scheduled"
                            else out.message
                        } else {
                            "Sync failed: ${out.message}"
                        },
                    )
                }
            } catch (c: CancellationException) {
                _cloudStatus.update { it.copy(syncing = false) }
                throw c
            } catch (t: Throwable) {
                _cloudStatus.update { it.copy(syncing = false, connected = false, message = t.message ?: "Sync failed") }
                if (manual) toast("Sync failed: ${t.message ?: "unknown error"}")
            }
        }
    }

    /** "Hear a sample": plays text with the neural cloud voice when connected, else device TTS. */
    fun playVoiceSample(text: String) {
        scope.launch {
            val s = settingsStore.get()
            if (s.cloudVoice && cloud.isConfiguredFromPrefs()) {
                val base = cloud.normalizeBase(s.workerUrl)
                val deviceId = cloud.normalizeCode(s.deviceId)
                val res = cloud.tts(base, deviceId, text.take(500))
                if (res is CloudResult.Ok) {
                    val played = ServiceLocator.cloudVoicePlayer.play(res.value)
                    if (played) {
                        toast("Sample played with the neural cloud voice.")
                        return@launch
                    }
                }
            }
            sampleTts.rate = s.speechRate.coerceIn(0.7f, 1.4f)
            sampleTts.speak(text) { }
            toast("Playing with your device's text-to-speech.")
        }
    }

    // ------------------------------------------------------------------ Hackathon HQ: team room + mentor help (v3.0)

    /** Shared wiring for Team Room actions: adds this phone's id/name and applies the returned team. */
    private fun teamRequest(
        action: String,
        fill: (kotlinx.serialization.json.JsonObjectBuilder) -> Unit = {},
        onResult: (TeamActionOutcome) -> Unit = {},
    ) {
        scope.launch {
            val s = settingsStore.get()
            val base = cloud.normalizeBase(s.workerUrl)
            val id = cloud.normalizeCode(s.deviceId)
            if (base.isBlank() || !cloud.validCode(id)) {
                teamError.value = "Organizer alerts aren't connected yet \u2014 check your internet and try again."
                onResult(TeamActionOutcome(false, teamError.value))
                return@launch
            }
            teamBusy.value = true
            val payload = buildJsonObject {
                put("deviceId", id)
                put("name", s.name.ifBlank { "Teammate" }.take(32))
                fill(this)
            }
            val out = cloud.teamAction(base, action, payload)
            teamBusy.value = false
            if (out.ok) {
                team.value = out.team
                teamError.value = ""
            } else {
                teamError.value = out.error.ifBlank { "Couldn't reach the team room. Check your internet and try again." }
            }
            onResult(out)
        }
    }

    /** Refreshes the Team Room state (safe to call repeatedly while the Team screen is open). */
    fun refreshTeam() {
        teamRequest("state")
    }

    fun createTeam(teamName: String) = teamRequest("create", { b -> b.put("teamName", teamName.trim().take(40)) })

    fun joinTeam(code: String) = teamRequest("join", { b -> b.put("code", code.trim().uppercase().take(8)) })

    fun leaveTeam() = teamRequest("leave")

    fun addTeamTask(title: String) = teamRequest("task/add", { b -> b.put("title", title.trim().take(90)) })

    fun toggleTeamTask(taskId: String) = teamRequest("task/toggle", { b -> b.put("taskId", taskId) })

    fun deleteTeamTask(taskId: String) = teamRequest("task/delete", { b -> b.put("taskId", taskId) })

    fun setTeamStatus(status: String, note: String) = teamRequest("status", { b ->
        b.put("status", status.take(16))
        b.put("note", note.trim().take(60))
    })

    fun nudgeTeam(message: String) = teamRequest(
        "nudge",
        { b -> b.put("message", message.trim().take(180)) },
        { out ->
            if (out.ok) {
                toast(
                    if (out.sent > 0) "Nudged ${out.sent} teammate${if (out.sent == 1) "" else "s"}."
                    else "No teammates to nudge yet \u2014 share your team code.",
                )
            }
        },
    )

    /** Loads this phone's mentor help requests ("Get unstuck"). */
    fun refreshHelp() {
        scope.launch {
            val s = settingsStore.get()
            val base = cloud.normalizeBase(s.workerUrl)
            val id = cloud.normalizeCode(s.deviceId)
            if (base.isBlank() || !cloud.validCode(id)) return@launch
            when (val res = cloud.helpList(base, id)) {
                is CloudResult.Ok -> {
                    helpRequests.value = res.value
                    helpError.value = ""
                }
                is CloudResult.Err -> {
                    if (helpRequests.value.isEmpty()) helpError.value = res.message
                }
            }
        }
    }

    /** Sends a structured "I'm stuck" request to the organizer mentor queue. */
    fun submitHelp(track: String, blocker: String, tried: String, link: String, onDone: (Boolean) -> Unit = {}) {
        scope.launch {
            val s = settingsStore.get()
            val base = cloud.normalizeBase(s.workerUrl)
            val id = cloud.normalizeCode(s.deviceId)
            if (base.isBlank() || !cloud.validCode(id)) {
                val msg = "Organizer alerts aren't connected yet \u2014 check your internet and try again."
                helpError.value = msg
                toast(msg)
                onDone(false)
                return@launch
            }
            helpBusy.value = true
            val res = cloud.helpAsk(base, id, s.name.ifBlank { "Participant" }, track, blocker, tried, link)
            helpBusy.value = false
            when (res) {
                is CloudResult.Ok -> {
                    helpError.value = ""
                    refreshHelp()
                    toast("Sent to mentors \u2014 you'll get a notification when they answer.")
                    onDone(true)
                }
                is CloudResult.Err -> {
                    helpError.value = res.message
                    toast(res.message)
                    onDone(false)
                }
            }
        }
    }

    // ------------------------------------------------------------------ AI Bridge

    fun startBridge() = ServiceLocator.bridge.startBridge()

    fun stopBridge() = ServiceLocator.bridge.stopBridge()

    fun beginBridgeSignIn() = ServiceLocator.bridge.beginSignIn()

    fun cancelBridgeSignIn() = ServiceLocator.bridge.cancelSignIn()

    fun signOutBridge() = ServiceLocator.bridge.signOut()

    fun testBridge() = ServiceLocator.bridge.testBridge()

    // ------------------------------------------------------------------ in-app auto update (v4.4)

    private fun updateCheckBusy(): Boolean = updateCheckJob?.isActive == true || updateDownloadJob?.isActive == true

    /** Called on app launch / resume. Respects the setting and throttles checks to once per 30 min. */
    fun autoCheckForUpdate() {
        if (!settings.value.autoUpdateCheck) return
        if (updateCheckBusy()) return
        val phase = _updateState.value.phase
        if (phase == UpdatePhase.DOWNLOADING || phase == UpdatePhase.READY_TO_INSTALL) return
        val now = System.currentTimeMillis()
        val checkedAt = _updateState.value.checkedAt
        if (checkedAt > 0L && now - checkedAt < 30 * 60 * 1000L) return
        checkForUpdate(silent = true)
    }

    /** Manual check from the update screen, or a silent automatic check. */
    fun checkForUpdate(silent: Boolean = false) {
        if (updateCheckBusy()) return
        updateCheckJob = scope.launch {
            val isRobolectric = runCatching { android.os.Build.FINGERPRINT.equals("robolectric", ignoreCase = true) }.getOrDefault(false)
            if (silent && isRobolectric) return@launch
            _updateState.update { it.copy(phase = UpdatePhase.CHECKING, error = "", message = "") }
            try {
                val release = updateManager.fetchRelease()
                val newer = release.build > BuildConfig.VERSION_CODE
                val cached = if (newer) updateManager.cachedApk(release) else null
                val now = System.currentTimeMillis()
                _updateState.update { prev ->
                    if (newer) {
                        prev.copy(
                            phase = if (cached != null) UpdatePhase.READY_TO_INSTALL else UpdatePhase.AVAILABLE,
                            latest = release,
                            checkedAt = now,
                            progress = if (cached != null) 1f else 0f,
                            downloadedBytes = cached?.length() ?: 0L,
                            totalBytes = release.sizeBytes,
                            downloadPath = cached?.absolutePath ?: "",
                            needsInstallPermission = cached != null && !updateManager.canRequestPackageInstalls(),
                            error = "",
                            message = if (cached != null) "Update already downloaded and verified." else "",
                        )
                    } else {
                        prev.copy(
                            phase = UpdatePhase.UP_TO_DATE,
                            latest = release,
                            checkedAt = now,
                            progress = 0f,
                            downloadedBytes = 0L,
                            totalBytes = release.sizeBytes,
                            downloadPath = "",
                            needsInstallPermission = false,
                            error = "",
                            message = "",
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.message?.takeIf { it.isNotBlank() }
                    ?: "Could not check for updates. Check your connection and try again."
                val now = System.currentTimeMillis()
                _updateState.update { prev ->
                    if (silent) prev.copy(checkedAt = now, error = msg)
                    else prev.copy(phase = UpdatePhase.ERROR, checkedAt = now, error = msg)
                }
            }
        }
    }

    /** Downloads the newer APK, verifying size + SHA-256 before exposing Install. */
    fun downloadUpdate() {
        val release = _updateState.value.latest ?: return
        if (updateDownloadJob?.isActive == true || updateCheckJob?.isActive == true) return
        updateDownloadJob = scope.launch {
            _updateState.update {
                it.copy(
                    phase = UpdatePhase.DOWNLOADING,
                    progress = 0f,
                    downloadedBytes = 0L,
                    totalBytes = release.sizeBytes,
                    error = "",
                    message = "",
                )
            }
            try {
                val file = updateManager.downloadApk(release) { done, total ->
                    val denom = if (total > 0L) total else release.sizeBytes
                    val p = if (denom > 0L) (done.toFloat() / denom).coerceIn(0f, 1f) else 0f
                    _updateState.update { it.copy(progress = p, downloadedBytes = done, totalBytes = denom) }
                }
                val needsPermission = !updateManager.canRequestPackageInstalls()
                _updateState.update {
                    it.copy(
                        phase = UpdatePhase.READY_TO_INSTALL,
                        progress = 1f,
                        downloadedBytes = file.length(),
                        totalBytes = if (release.sizeBytes > 0L) release.sizeBytes else file.length(),
                        downloadPath = file.absolutePath,
                        needsInstallPermission = needsPermission,
                        error = "",
                        message = "Update downloaded and verified with SHA-256.",
                    )
                }
            } catch (e: CancellationException) {
                _updateState.update { it.copy(phase = UpdatePhase.AVAILABLE, progress = 0f, downloadedBytes = 0L, error = "", message = "Download cancelled.") }
                throw e
            } catch (e: Exception) {
                _updateState.update {
                    it.copy(
                        phase = UpdatePhase.AVAILABLE,
                        progress = 0f,
                        downloadedBytes = 0L,
                        error = e.message?.takeIf { msg -> msg.isNotBlank() } ?: "Download failed. Please try again.",
                    )
                }
            }
        }
    }

    /** Opens Android's package installer for the verified APK; requests the one-time install permission if needed. */
    fun installUpdate() {
        val state = _updateState.value
        val file = state.downloadPath.takeIf { it.isNotBlank() }?.let { java.io.File(it) }
        if (file == null || !file.isFile) {
            _updateState.update {
                it.copy(
                    phase = UpdatePhase.AVAILABLE,
                    error = "The update file is missing. Download the update again before installing.",
                )
            }
            return
        }
        if (!updateManager.canRequestPackageInstalls()) {
            installAfterPermission = true
            _updateState.update {
                it.copy(
                    phase = UpdatePhase.READY_TO_INSTALL,
                    needsInstallPermission = true,
                    error = "",
                    message = "Allow installs from Let's Code, then come back \u2014 the installer opens automatically.",
                )
            }
            if (!updateManager.openInstallPermissionSettings()) {
                installAfterPermission = false
                _updateState.update {
                    it.copy(error = "Could not open Android's install permission screen. Open Settings \u2192 Apps \u2192 Let's Code \u2192 Install unknown apps.")
                }
            }
            return
        }
        installAfterPermission = false
        updateManager.openInstaller(file)
            .onSuccess {
                _updateState.update {
                    it.copy(
                        needsInstallPermission = false,
                        error = "",
                        message = "Installer opened. Confirm Install to finish \u2014 your notes, chats and settings stay.",
                    )
                }
            }
            .onFailure { e ->
                _updateState.update { it.copy(error = e.message?.takeIf { msg -> msg.isNotBlank() } ?: "Could not open Android's installer.") }
            }
    }

    /** Called from the lifecycle ON_RESUME: refreshes install permission and runs a throttled auto-check. */
    fun onAppResumedForUpdate() {
        val state = _updateState.value
        if (state.phase == UpdatePhase.READY_TO_INSTALL) {
            val canInstall = updateManager.canRequestPackageInstalls()
            _updateState.update { it.copy(needsInstallPermission = !canInstall) }
            if (canInstall && installAfterPermission) {
                installAfterPermission = false
                installUpdate()
            }
        }
        autoCheckForUpdate()
    }

    fun setAutoUpdateCheck(enabled: Boolean) {
        scope.launch {
            settingsStore.update { it.copy(autoUpdateCheck = enabled) }
            toast(if (enabled) "Automatic update checks are on." else "Automatic update checks are off.")
            if (enabled && updateCheckJob?.isActive != true && updateDownloadJob?.isActive != true) {
                _updateState.update { it.copy(checkedAt = 0L) }
                checkForUpdate(silent = true)
            }
        }
    }
}

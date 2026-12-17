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
import com.letscode.buddy.ai.Chunker
import com.letscode.buddy.ai.ModelManager
import com.letscode.buddy.ai.ModelState
import com.letscode.buddy.ai.Prompting
import com.letscode.buddy.bridge.AiBridgeState
import com.letscode.buddy.calls.AppVisibility
import com.letscode.buddy.calls.CallCoordinator
import com.letscode.buddy.calls.CloudLinkService
import com.letscode.buddy.calls.HackathonPlanSync
import com.letscode.buddy.core.CallReason
import com.letscode.buddy.core.CallRequest
import com.letscode.buddy.core.RuntimePrefs
import com.letscode.buddy.core.ScheduleCalc
import com.letscode.buddy.core.TimeFmt
import com.letscode.buddy.data.AppSettings
import com.letscode.buddy.data.db.ChunkEntity
import com.letscode.buddy.data.db.DocumentEntity
import com.letscode.buddy.data.db.MessageEntity
import com.letscode.buddy.data.db.ScheduledCallEntity
import com.letscode.buddy.data.db.TaskEntity
import com.letscode.buddy.docs.DocumentImporter
import com.letscode.buddy.net.CloudHealth
import com.letscode.buddy.net.CloudResult
import com.letscode.buddy.net.prettyModelName
import com.letscode.buddy.voice.TtsSpeaker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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

    init {
        ServiceLocator.bridge.autoResume()
        modelManager.refresh()
        // Keep the synchronous runtime mirror up to date (model id, worker url, code, voice...).
        scope.launch {
            settingsStore.settingsFlow.collect { s -> RuntimePrefs.sync(app, s) }
        }
        scope.launch {
            runCatching {
                val s = settingsStore.get()
                if (s.deviceId.isBlank()) {
                    // First launch of the auto-connect build: mint this phone's Control Room id.
                    // Rows from the old manual pairing-code flow are dropped so they can't ring twice.
                    runCatching { cloudSync.purgeLocal() }
                    settingsStore.update { it.copy(deviceId = generateDeviceId()) }
                }
                RuntimePrefs.sync(app, settingsStore.get())
                val now = settingsStore.get()
                if (now.onboardingDone) syncSchedules() else ServiceLocator.scheduler.rescheduleAll()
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
    ) {
        scope.launch {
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
                )
            }
            syncSchedules()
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
                    // A moved event window gets the full autopilot plan back; same window keeps dismissals.
                    dismissedPlanKeys = if (windowMoved) emptyList() else it.dismissedPlanKeys,
                )
            }
            syncSchedules()
            toast("Profile saved. Your call schedule is up to date.")
        }
    }

    // ------------------------------------------------------------------ schedules

    /** Serializes schedule syncs so overlapping triggers can never duplicate rows. */
    private val scheduleSyncMutex = Mutex()

    private suspend fun syncSchedules() = scheduleSyncMutex.withLock {
        val s = settingsStore.get()
        val dao = db.scheduleDao()
        val scheduler = ServiceLocator.scheduler
        val now = System.currentTimeMillis()

        suspend fun upsertBuiltIn(
            key: String,
            title: String,
            subtitle: String,
            reason: CallReason,
            triggerAt: Long,
            repeatDaily: Boolean,
            defaultEnabled: Boolean,
            minuteOfDay: Int = -1,
        ) {
            if (triggerAt <= 0L) return
            val existing = dao.byKey(key)
            val future = triggerAt > now
            val enabled = future && if (existing != null && existing.triggerAt == triggerAt) existing.enabled else defaultEnabled
            val row = ScheduledCallEntity(
                id = existing?.id ?: 0,
                key = key,
                title = title,
                subtitle = subtitle,
                reason = reason.key,
                triggerAt = triggerAt,
                repeatDaily = repeatDaily,
                enabled = enabled,
                isTest = false,
                minuteOfDay = minuteOfDay,
            )
            val id = dao.upsert(row)
            scheduler.schedule(row.copy(id = id))
        }

        val event = s.eventName.ifBlank { "Hackathon" }
        upsertBuiltIn(
            key = "event_start",
            title = "Hackathon starts now",
            subtitle = "$event is kicking off — tap to get your brief",
            reason = CallReason.EVENT_START,
            triggerAt = s.startAt,
            repeatDaily = false,
            defaultEnabled = s.wakeOnStart,
        )
        upsertBuiltIn(
            key = "deadline_2h",
            title = "2 hours to submit",
            subtitle = "Portal closes at ${TimeFmt.formatClock(s.deadlineAt)} — final checks",
            reason = CallReason.DEADLINE_2H,
            triggerAt = s.deadlineAt - 2 * 60 * 60 * 1000L,
            repeatDaily = false,
            defaultEnabled = true,
        )
        upsertBuiltIn(
            key = "deadline_30m",
            title = "30 minutes left",
            subtitle = "Submit now: README, demo video, repository",
            reason = CallReason.DEADLINE_30M,
            triggerAt = s.deadlineAt - 30 * 60 * 1000L,
            repeatDaily = false,
            defaultEnabled = true,
        )
        val existingDaily = dao.byKey("daily_brief")
        val dailyTrigger = if (
            existingDaily != null && existingDaily.repeatDaily &&
            existingDaily.triggerAt > now && existingDaily.minuteOfDay == s.dailyBriefMinute
        ) existingDaily.triggerAt else ScheduleCalc.nextDailyOccurrence(s.dailyBriefMinute, now)
        upsertBuiltIn(
            key = "daily_brief",
            title = "Morning brief",
            subtitle = "Your $event game plan for today",
            reason = CallReason.DAILY_BRIEF,
            triggerAt = dailyTrigger,
            repeatDaily = true,
            defaultEnabled = s.dailyBriefEnabled,
            minuteOfDay = s.dailyBriefMinute,
        )

        // ---- Calls scheduled on each hackathon day: a morning brief for every event day ----
        val desiredEventDayKeys = mutableSetOf<String>()
        if (s.startAt > 0L && s.deadlineAt > s.startAt) {
            val zone = ZoneId.systemDefault()
            val startDate = Instant.ofEpochMilli(s.startAt).atZone(zone).toLocalDate()
            val endDate = Instant.ofEpochMilli(s.deadlineAt).atZone(zone).toLocalDate()
            val minuteOfDay = s.dailyBriefMinute.coerceIn(0, 1439)
            val safeLastMoment = s.deadlineAt - 30 * 60 * 1000L
            var day = startDate
            var dayNumber = 1
            while (!day.isAfter(endDate) && dayNumber <= 14) {
                val at = day.atTime(minuteOfDay / 60, minuteOfDay % 60)
                    .atZone(zone)
                    .toInstant()
                    .toEpochMilli()
                // Skip a morning slot that is before kickoff or too close to the submission lock.
                if (at > s.startAt && at < safeLastMoment) {
                    val key = "event_day_${day.toEpochDay()}_brief"
                    desiredEventDayKeys += key
                    upsertBuiltIn(
                        key = key,
                        title = "Day $dayNumber morning brief",
                        subtitle = "${TimeFmt.formatDateTime(at)} · today's schedule, checkpoints and deadline",
                        reason = CallReason.DAILY_BRIEF,
                        triggerAt = at,
                        repeatDaily = false,
                        defaultEnabled = true,
                        minuteOfDay = minuteOfDay,
                    )
                }
                day = day.plusDays(1)
                dayNumber++
            }
        }
        // Remove event-day calls that no longer belong to the configured event window.
        runCatching {
            for (row in dao.all()) {
                if (row.key.startsWith("event_day_") && row.key !in desiredEventDayKeys) {
                    scheduler.cancel(row.id)
                    dao.delete(row.id)
                }
            }
        }

        // Hackathon autopilot: stretch breaks, meals, hydration and milestone calls across the event.
        runCatching { HackathonPlanSync.sync(dao, scheduler, settingsStore, now) }
        Unit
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
                subtitle = "Ask anything about your handbook",
                reason = CallReason.VOICE_ASK,
                autoAccept = true,
            ),
        )
    }

    fun previewCall(reason: CallReason) {
        val s = settings.value
        val (title, subtitle) = when (reason) {
            CallReason.EVENT_START -> "Hackathon starts now" to "${s.eventName} is kicking off"
            CallReason.DEADLINE_2H -> "2 hours to submit" to "Final checks before the portal closes"
            CallReason.DAILY_BRIEF -> "Morning brief" to "Your ${s.eventName} game plan"
            CallReason.TEST -> "Let's Code · Test call" to "A quick hello from Buddy"
            else -> "Buddy · Voice call" to "Ask anything about your handbook"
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
        if (documents.value.any { it.title.startsWith("HackNite 2026 Handbook") }) {
            val existing = documents.value.first { it.title.startsWith("HackNite 2026 Handbook") }
            scope.launch { settingsStore.setActiveDoc(existing.id) }
            toast("Sample handbook is already in your library — set as active.")
            return
        }
        scope.launch {
            importing.value = true
            try {
                val extracted = withContext(Dispatchers.IO) { importer.loadSample() }
                val id = persistExtracted(extracted)
                settingsStore.setActiveDoc(id)
                toast("Sample handbook loaded. Try asking about the submission deadline!")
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
                CloudLinkService.start(app)
                toast("Buddy stays reachable — broadcasts arrive even when the app is closed.")
            } else {
                CloudLinkService.stop(app)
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

    // ------------------------------------------------------------------ AI Bridge

    fun startBridge() = ServiceLocator.bridge.startBridge()

    fun stopBridge() = ServiceLocator.bridge.stopBridge()

    fun beginBridgeSignIn() = ServiceLocator.bridge.beginSignIn()

    fun cancelBridgeSignIn() = ServiceLocator.bridge.cancelSignIn()

    fun signOutBridge() = ServiceLocator.bridge.signOut()

    fun testBridge() = ServiceLocator.bridge.testBridge()
}

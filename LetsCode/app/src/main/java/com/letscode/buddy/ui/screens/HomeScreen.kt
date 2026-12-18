package com.letscode.buddy.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Api
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Assignment
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.letscode.buddy.ai.BuddyModels
import com.letscode.buddy.ai.ModelState
import com.letscode.buddy.core.CallReason
import com.letscode.buddy.core.CoachLogic
import com.letscode.buddy.core.HackNiteEvent
import com.letscode.buddy.core.HandbookHealth
import com.letscode.buddy.core.PermissionChecks
import com.letscode.buddy.core.SubmissionPack
import com.letscode.buddy.core.TimeFmt
import com.letscode.buddy.core.TimeZones
import com.letscode.buddy.data.AppSettings
import com.letscode.buddy.data.db.DocumentEntity
import com.letscode.buddy.data.db.ScheduledCallEntity
import com.letscode.buddy.data.db.TaskEntity
import com.letscode.buddy.ui.HqRoutes
import com.letscode.buddy.ui.components.BuddyOrb
import com.letscode.buddy.ui.components.BuddyTextField
import com.letscode.buddy.ui.components.GhostButton
import com.letscode.buddy.ui.components.IconTile
import com.letscode.buddy.ui.components.OrbMode
import com.letscode.buddy.ui.components.Overline
import com.letscode.buddy.ui.components.Pill
import com.letscode.buddy.ui.components.PrimaryButton
import com.letscode.buddy.ui.components.SectionHeader
import com.letscode.buddy.ui.components.SurfaceCard
import com.letscode.buddy.ui.theme.Buddy
import com.letscode.buddy.ui.theme.JetBrainsMono
import com.letscode.buddy.ui.theme.SpaceGrotesk
import com.letscode.buddy.update.UpdatePhase
import com.letscode.buddy.update.UpdateUiState
import com.letscode.buddy.update.formatUpdateBytes
import kotlinx.coroutines.delay

/**
 * Home (UI 2.0): a compact "Today" dashboard. One contextual Focus card answers "what should I
 * do next?", four action tiles cover the common jobs, then only the essentials follow: Up next,
 * a slim progress strip, the handbook and the action plan. Right below the Focus card sits the
 * highlighted AI Bridge connector card, so the OpenAI-compatible endpoint for the app being built
 * is always one tap away.
 */
@Composable
fun HomeScreen(
    settings: AppSettings,
    activeDoc: DocumentEntity?,
    schedules: List<ScheduledCallEntity>,
    tasks: List<TaskEntity>,
    modelState: ModelState,
    onOpenChat: () -> Unit,
    onOpenDocs: () -> Unit,
    onOpenPlan: () -> Unit,
    onOpenSettings: () -> Unit,
    onCallMeNow: () -> Unit,
    onRingSoon: () -> Unit,
    onLoadSample: () -> Unit,
    onDownloadModel: () -> Unit,
    onOpenBridge: () -> Unit,
    bridgeRunning: Boolean,
    bridgeSignedIn: Boolean,
    autoPlan: Boolean,
    onAutoPlan: () -> Unit,
    onAgentCommand: (String) -> Unit,
    health: HandbookHealth? = null,
    onOpenSubmission: () -> Unit = {},
    onOpenTeam: () -> Unit = {},
    onOpenHelp: () -> Unit = {},
    onAskBuddy: (String) -> Unit = {},
    onOpenHq: () -> Unit = {},
    onOpenHqRoute: (String) -> Unit = {},
    updateState: UpdateUiState = UpdateUiState(),
    onOpenUpdate: () -> Unit = {},
) {
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(1000)
            value = System.currentTimeMillis()
        }
    }
    val keyboard = LocalSoftwareKeyboardController.current
    var askText by rememberSaveable { mutableStateOf("") }
    val panic = HackNiteEvent.inPanicWindow(now, settings.deadlineAt)
    val submitReport = SubmissionPack.evaluate(settings)
    val mirror = CoachLogic.progressMirror(settings, tasks, now)
    val zone = TimeZones.zoneFor(settings.timezoneId)
    val beforeStart = settings.startAt > now
    val afterDeadline = settings.deadlineAt in 1..now
    val stageLabel = when {
        panic -> "FINAL STRETCH"
        afterDeadline -> "EVENT WRAPPED"
        beforeStart -> "BEFORE KICKOFF"
        else -> "LIVE BUILD"
    }
    val zoneAware = settings.deadlineAt > 0
    val upcoming = schedules.filter { it.enabled && it.triggerAt > now }.take(2)

    fun submitAsk() {
        val q = askText.trim()
        if (q.isEmpty()) return
        askText = ""
        keyboard?.hide()
        onAskBuddy(q)
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 14.dp, bottom = 34.dp),
    ) {
        // ---------------------------------------------------------------- header
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Overline("${settings.eventName.ifBlank { "HackNite 2026" }} \u00b7 $stageLabel", color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Hey, ${settings.name.ifBlank { "hacker" }}",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = when {
                        panic -> "Submission closes in ${CoachLogic.fmtSpan(HackNiteEvent.remainingMs(now, settings.deadlineAt))}. Stop building."
                        afterDeadline -> "The clock has stopped. Nice work showing up."
                        beforeStart -> "Next up: Kickoff \u00b7 ${TimeFmt.relative(settings.startAt, now)}"
                        else -> "Focus on one task. Buddy handles the clock."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                BuddyOrb(
                    size = 48.dp,
                    mode = OrbMode.IDLE,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onCallMeNow)
                        .semantics { contentDescription = "Call Buddy" },
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Call Buddy",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, letterSpacing = 0.2.sp),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onCallMeNow)
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        // ---------------------------------------------------------------- update available banner
        if (updateState.hasUpdate) {
            HomeUpdateBanner(state = updateState, onClick = onOpenUpdate)
            Spacer(Modifier.height(12.dp))
        }

        // ---------------------------------------------------------------- ask bar (single calm pill, no nested border)
        SurfaceCard(
            padding = PaddingValues(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
            borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.42f),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.AutoAwesome, null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                BasicTextField(
                    value = askText,
                    onValueChange = { askText = it.take(240) },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { submitAsk() }),
                    decorationBox = { inner ->
                        Box(contentAlignment = Alignment.CenterStart, modifier = Modifier.padding(vertical = 11.dp)) {
                            if (askText.isEmpty()) {
                                Text(
                                    "Ask Buddy anything\u2026",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                                    maxLines = 1,
                                )
                            }
                            inner()
                        }
                    },
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(if (askText.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f))
                        .clickable(enabled = askText.isNotBlank()) { submitAsk() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.ArrowUpward,
                        contentDescription = "Ask Buddy",
                        tint = if (askText.isNotBlank()) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(21.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // ---------------------------------------------------------------- slim reliability nudge
        val ctx = androidx.compose.ui.platform.LocalContext.current
        if (settings.workerUrl.isNotBlank() && !panic) {
            val missing = buildList {
                if (!PermissionChecks.canPostNotifications(ctx)) add("notifications")
                if (!PermissionChecks.canUseFullScreenIntent(ctx)) add("full-screen calls")
                if (!PermissionChecks.canScheduleExact(ctx)) add("exact alarms")
                if (!PermissionChecks.isIgnoringBatteryOptimizations(ctx)) add("battery")
                if (!settings.backgroundLink) add("stay reachable")
            }
            if (missing.isNotEmpty()) {
                SurfaceCard(
                    onClick = onOpenPlan,
                    padding = PaddingValues(horizontal = 13.dp, vertical = 10.dp),
                    shape = RoundedCornerShape(16.dp),
                    borderColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        Icon(Icons.Rounded.Alarm, null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(17.dp))
                        Text("Finish alert setup", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            missing.joinToString(" \u00b7 "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text("Fix", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }

        // ---------------------------------------------------------------- focus card / panic
        if (panic) {
            HomePanicCard(
                settings = settings,
                report = submitReport,
                now = now,
                onOpenPanic = { onOpenHqRoute(HqRoutes.PANIC) },
                onOpenSubmission = onOpenSubmission,
            )
        } else {
            HomeFocusCard(
                settings = settings,
                now = now,
                submitReport = submitReport,
                beforeStart = beforeStart,
                afterDeadline = afterDeadline,
                onOpenHqRoute = onOpenHqRoute,
                onOpenHq = onOpenHq,
                onOpenSubmission = onOpenSubmission,
            )
        }

        // ---------------------------------------------------------------- AI Bridge connector (core feature, always easy to find)
        Spacer(Modifier.height(14.dp))
        HomeConnectorCard(
            bridgeRunning = bridgeRunning,
            bridgeSignedIn = bridgeSignedIn,
            onOpenBridge = onOpenBridge,
        )

        Spacer(Modifier.height(16.dp))

        // ---------------------------------------------------------------- action tiles (2 x 2)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            HomeActionTile(
                icon = Icons.Rounded.Forum,
                title = "Ask Buddy",
                caption = if (activeDoc != null) "Handbook + AI" else "General AI chat",
                tint = MaterialTheme.colorScheme.secondary,
                onClick = onOpenChat,
                modifier = Modifier.weight(1f),
            )
            HomeActionTile(
                icon = Icons.Rounded.ErrorOutline,
                title = "I'm stuck",
                caption = "Triage & fix",
                tint = MaterialTheme.colorScheme.secondary,
                onClick = { onOpenHqRoute(HqRoutes.STUCK) },
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            HomeActionTile(
                icon = Icons.Rounded.Psychology,
                title = "Pitch coach",
                caption = "AI judge Q&A",
                tint = MaterialTheme.colorScheme.secondary,
                onClick = { onOpenHqRoute(HqRoutes.PITCH) },
                modifier = Modifier.weight(1f),
            )
            HomeActionTile(
                icon = Icons.Rounded.Assignment,
                title = "Submission",
                caption = if (submitReport.allReady) "Ready \u2713" else "${submitReport.ready}/${submitReport.total} ready",
                tint = if (submitReport.allReady) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                onClick = onOpenSubmission,
                modifier = Modifier.weight(1f),
            )
        }

        // ---------------------------------------------------------------- up next
        if (!panic && upcoming.isNotEmpty()) {
            Spacer(Modifier.height(24.dp))
            SectionHeader(title = "Up next", actionLabel = "Full plan", onAction = onOpenPlan)
            Spacer(Modifier.height(9.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                upcoming.forEach { call -> UpcomingRow(call = call, now = now) }
            }
        }

        // ---------------------------------------------------------------- progress strip
        if (!panic) {
            Spacer(Modifier.height(20.dp))
            SurfaceCard(
                onClick = { onOpenHqRoute(HqRoutes.PROGRESS) },
                padding = PaddingValues(14.dp),
                borderColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.28f),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    ProgressRing(
                        percent = mirror.percentile,
                        size = 60.dp,
                        stroke = 6.dp,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                    Column(Modifier.weight(1f)) {
                        Text("Progress mirror", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            mirror.nextAction.removePrefix("Next: ").ifBlank { mirror.nudge },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                }
            }
        }

        // ---------------------------------------------------------------- handbook
        Spacer(Modifier.height(22.dp))
        if (activeDoc != null) {
            SectionHeader(title = "Handbook", actionLabel = "Library", onAction = onOpenDocs)
            Spacer(Modifier.height(9.dp))
            SurfaceCard(onClick = onOpenChat, padding = PaddingValues(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    IconTile(Icons.Rounded.MenuBook, tint = MaterialTheme.colorScheme.primary, size = 40.dp)
                    Column(Modifier.weight(1f)) {
                        Text(activeDoc.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold)
                        Text(
                            "${activeDoc.pageCount} pages \u00b7 tap to ask \u2014 answers cite the page",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    val h = health
                    if (h != null) {
                        val tint = if (h.score >= 90) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary
                        Pill(text = "${h.score}%", tint = tint, container = tint.copy(alpha = 0.14f))
                    }
                    Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                }
            }
        } else {
            SurfaceCard(padding = PaddingValues(15.dp), borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    IconTile(Icons.Rounded.MenuBook, tint = MaterialTheme.colorScheme.primary, size = 40.dp)
                    Column(Modifier.weight(1f)) {
                        Text("Add the HACKNITE handbook", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "Optional. Buddy already answers general questions; load the handbook for page-cited event answers.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton("Load sample", onLoadSample, Modifier.weight(1f))
                    GhostButton("Import file", onOpenDocs, Modifier.weight(1f))
                }
            }
        }

        // ---------------------------------------------------------------- action plan preview
        Spacer(Modifier.height(22.dp))
        val openTasks = tasks.filter { !it.done }
        val doneCount = tasks.count { it.done }
        SectionHeader(title = "Action plan", actionLabel = "Open", onAction = onOpenPlan)
        Spacer(Modifier.height(9.dp))
        SurfaceCard(padding = PaddingValues(15.dp)) {
            if (tasks.isEmpty()) {
                Text(
                    "No checklist yet. Open Plan to add tasks or scan your handbook.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                GhostButton("Open Plan", onOpenPlan, Modifier.fillMaxWidth(), icon = Icons.Rounded.Schedule)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LinearProgressIndicator(
                        progress = { doneCount.toFloat() / tasks.size.coerceAtLeast(1) },
                        modifier = Modifier.weight(1f).height(6.dp).clip(CircleShape),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                    Text("$doneCount / ${tasks.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(11.dp))
                if (openTasks.isEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(18.dp))
                        Text("Everything on your list is done. Nice.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                    }
                } else {
                    openTasks.take(2).forEachIndexed { i, task ->
                        if (i > 0) Spacer(Modifier.height(9.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                            Icon(Icons.Rounded.RadioButtonUnchecked, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(17.dp))
                            Text(task.title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (openTasks.size > 2) {
                        Spacer(Modifier.height(8.dp))
                        Text("+${openTasks.size - 2} more open in Plan", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        Spacer(Modifier.height(22.dp))
        Text(
            "HACKNITE 2026 \u00b7 19 Dec 20:00 UTC \u2192 20 Dec 20:00 UTC \u00b7 times shown in ${TimeZones.label(zone, now)}" +
                if (zoneAware) "" else " \u00b7 set your event window in Settings",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

// ------------------------------------------------------------------ Focus card

@Composable
private fun HomeFocusCard(
    settings: AppSettings,
    now: Long,
    submitReport: com.letscode.buddy.core.SubmissionReport,
    beforeStart: Boolean,
    afterDeadline: Boolean,
    onOpenHqRoute: (String) -> Unit,
    onOpenHq: () -> Unit,
    onOpenSubmission: () -> Unit,
) {
    val startAt = settings.startAt
    val deadlineAt = settings.deadlineAt
    val next = HackNiteEvent.nextMilestone(now)
    val elapsed = if (startAt in 1..now && deadlineAt > startAt) {
        ((now - startAt).coerceAtLeast(0L)).toDouble() / ((deadlineAt - startAt).coerceAtLeast(1L)).toDouble()
    } else 0.0
    val title: String
    val body: String
    val badge: String
    val primaryLabel: String
    val primaryRoute: (() -> Unit)?
    val ghostA: Pair<String, () -> Unit>
    val ghostB: Pair<String, () -> Unit>

    when {
        afterDeadline || deadlineAt in 1..now -> {
            title = "Event wrapped"
            body = "The submission window has closed. Your handbook, notes and Submission Pack stay available."
            badge = "WRAPPED"
            primaryLabel = "See your progress mirror"
            primaryRoute = { onOpenHqRoute(HqRoutes.PROGRESS) }
            ghostA = "Submission Pack" to onOpenSubmission
            ghostB = "All tools" to onOpenHq
        }
        beforeStart || startAt > now -> {
            title = "Scope your idea before kickoff"
            body = "Use the 24-hour build window to pick one testable task and a cut-this-if-behind list before the clock starts."
            badge = "KICKOFF IN ${CoachLogic.fmtSpan(startAt - now).uppercase()}"
            primaryLabel = "Scope my idea \u2192"
            primaryRoute = { onOpenHqRoute(HqRoutes.MVP) }
            ghostA = "First 30 min" to { onOpenHqRoute(HqRoutes.FIRST30) }
            ghostB = "All tools" to onOpenHq
        }
        else -> {
            val focusTitle = next?.title ?: "Keep shipping"
            title = when {
                focusTitle.contains("Checkpoint 1") -> "Checkpoint 1: one full task"
                focusTitle.contains("Checkpoint 2") -> "Checkpoint 2: freeze features"
                focusTitle.contains("Halfway") -> "Halfway mark: support pass"
                focusTitle.contains("Final hour") -> "Final hour: build note + demo"
                else -> focusTitle
            }
            body = when {
                elapsed < 0.18 -> "Make your agent finish one full task by itself. One reliable end-to-end path beats five half-features."
                elapsed < 0.42 -> "Stop adding features. Make the demo path reliable, then write the build note while it is fresh."
                elapsed < 0.72 -> "Post blockers, cut what cannot ship, and look at your progress mirror for the next tiny step."
                else -> "Rehearse the pitch, finish the build note, check every link and submit early. Submissions close hard at 20:00 UTC."
            }
            badge = if (next != null) "NEXT IN ${CoachLogic.fmtSpan(next.at - now).uppercase()}" else "FINAL STRETCH"
            val (label, route) = when {
                submitReport.nextStep != null && deadlineAt > now && (deadlineAt - now) <= 6 * 3_600_000L ->
                    "Finish Submission Pack" to HqRoutes.SUBMISSION
                elapsed < 0.18 -> "Plan my MVP" to HqRoutes.MVP
                elapsed < 0.42 -> "Check progress mirror" to HqRoutes.PROGRESS
                elapsed < 0.72 -> "I'm stuck \u2014 help me" to HqRoutes.STUCK
                else -> "Open pitch coach" to HqRoutes.PITCH
            }
            primaryLabel = label
            primaryRoute = { onOpenHqRoute(route) }
            ghostA = (if (submitReport.allReady) "Submission \u00b7 ready \u2713" else "Submission \u00b7 ${submitReport.ready}/${submitReport.total}") to onOpenSubmission
            ghostB = "All tools" to onOpenHq
        }
    }

    SurfaceCard(
        padding = PaddingValues(18.dp),
        borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.36f),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Overline(if (afterDeadline) "WRAP-UP" else "DO THIS NEXT", color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.weight(1f))
            Pill(text = badge, tint = MaterialTheme.colorScheme.primary, container = MaterialTheme.colorScheme.primary.copy(alpha = 0.13f))
        }
        Spacer(Modifier.height(9.dp))
        Text(
            title,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(6.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (beforeStart && startAt > 0) {
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.tertiary))
                Text(
                    "Kickoff ${TimeFmt.formatDateTime(startAt, TimeZones.zoneFor(settings.timezoneId))} \u00b7 24h clock",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        PrimaryButton(
            text = primaryLabel,
            onClick = primaryRoute ?: onOpenHq,
            modifier = Modifier.fillMaxWidth(),
            icon = Icons.Rounded.AutoAwesome,
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GhostButton(ghostA.first, ghostA.second, Modifier.weight(1f), tint = MaterialTheme.colorScheme.onSurface)
            GhostButton(ghostB.first, ghostB.second, Modifier.weight(1f), tint = MaterialTheme.colorScheme.onSurface)
        }
    }
}

// ------------------------------------------------------------------ action tile

@Composable
private fun HomeActionTile(
    icon: ImageVector,
    title: String,
    caption: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SurfaceCard(
        modifier = modifier,
        onClick = onClick,
        padding = PaddingValues(horizontal = 13.dp, vertical = 13.dp),
        shape = RoundedCornerShape(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            IconTile(icon, tint = tint, size = 34.dp)
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontSize = 14.sp),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    caption,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp, lineHeight = 15.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

// ------------------------------------------------------------------ panic card

@Composable
private fun HomePanicCard(
    settings: AppSettings,
    report: com.letscode.buddy.core.SubmissionReport,
    now: Long,
    onOpenPanic: () -> Unit,
    onOpenSubmission: () -> Unit,
) {
    val left = HackNiteEvent.remainingMs(now, settings.deadlineAt)
    val steps = CoachLogic.panicNext15(settings, report, now)
    SurfaceCard(
        padding = PaddingValues(18.dp),
        borderColor = MaterialTheme.colorScheme.error.copy(alpha = 0.65f),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "SUBMISSION PANIC MODE",
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.weight(1f),
            )
            Pill(text = "${CoachLogic.fmtSpan(left)} left", tint = MaterialTheme.colorScheme.error, container = MaterialTheme.colorScheme.error.copy(alpha = 0.14f))
        }
        Spacer(Modifier.height(8.dp))
        Text(
            if (report.allReady) "All checks ready \u2014 submit now." else "${report.missing.size} of ${report.total} checks still missing",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (report.missing.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                report.missing.take(4).forEach { c ->
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(5.dp).clip(CircleShape).background(MaterialTheme.colorScheme.error))
                        Text(c.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (report.missing.size > 4) {
                    Text("+${report.missing.size - 4} more", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (steps.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            SurfaceCard(
                padding = PaddingValues(12.dp),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.error.copy(alpha = 0.08f),
                borderColor = MaterialTheme.colorScheme.error.copy(alpha = 0.25f),
            ) {
                Text("FIRST ${steps.first().minutes} MIN", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.error)
                Spacer(Modifier.height(3.dp))
                Text(steps.first().text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
            }
        }
        Spacer(Modifier.height(14.dp))
        PrimaryButton(
            text = "Open panic mode \u00b7 next 15 minutes",
            onClick = onOpenPanic,
            modifier = Modifier.fillMaxWidth(),
            container = MaterialTheme.colorScheme.error,
            contentColor = MaterialTheme.colorScheme.onError,
        )
        Spacer(Modifier.height(8.dp))
        GhostButton(
            text = "Submission checks (${report.ready}/${report.total} ready)",
            onClick = onOpenSubmission,
            modifier = Modifier.fillMaxWidth(),
            tint = MaterialTheme.colorScheme.onSurface,
        )
    }
}

// ------------------------------------------------------------------ update banner

@Composable
private fun HomeUpdateBanner(state: UpdateUiState, onClick: () -> Unit) {
    val latest = state.latest ?: return
    val tint = when (state.phase) {
        UpdatePhase.READY_TO_INSTALL -> Buddy.Mint
        else -> MaterialTheme.colorScheme.primary
    }
    val title = when (state.phase) {
        UpdatePhase.READY_TO_INSTALL -> "Update ready to install"
        UpdatePhase.DOWNLOADING -> "Downloading update ${(state.progress.coerceIn(0f, 1f) * 100).toInt()}%"
        else -> "Update available \u00b7 v${latest.version}"
    }
    val subtitle = when (state.phase) {
        UpdatePhase.READY_TO_INSTALL -> "v${latest.version} downloaded & verified \u00b7 tap to install"
        UpdatePhase.DOWNLOADING -> "${formatUpdateBytes(state.downloadedBytes)} of ${formatUpdateBytes(state.totalBytes)} \u00b7 keeps downloading in the app"
        else -> "Let's Code v${latest.version} \u00b7 ${formatUpdateBytes(latest.sizeBytes)} \u00b7 tap to view"
    }
    SurfaceCard(
        onClick = onClick,
        padding = PaddingValues(0.dp),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        borderColor = tint.copy(alpha = 0.5f),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(tint.copy(alpha = 0.22f), Color.Transparent, tint.copy(alpha = 0.08f)),
                    ),
                )
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                Box(
                    Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.SystemUpdateAlt, null, tint = tint, modifier = Modifier.size(20.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(1.dp))
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (state.phase == UpdatePhase.DOWNLOADING) {
                    Text(
                        "${(state.progress.coerceIn(0f, 1f) * 100).toInt()}%",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = tint,
                    )
                } else {
                    Pill(
                        text = if (state.phase == UpdatePhase.READY_TO_INSTALL) "INSTALL" else "NEW",
                        tint = tint,
                        container = tint.copy(alpha = 0.16f),
                    )
                }
                Icon(Icons.Rounded.ChevronRight, null, tint = tint, modifier = Modifier.size(18.dp))
            }
            if (state.phase == UpdatePhase.DOWNLOADING) {
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { state.progress.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
            }
        }
    }
}

// ------------------------------------------------------------------ AI Bridge connector card

@Composable
private fun HomeConnectorCard(
    bridgeRunning: Boolean,
    bridgeSignedIn: Boolean,
    onOpenBridge: () -> Unit,
) {
    val accent = MaterialTheme.colorScheme.secondary
    val liveTint = MaterialTheme.colorScheme.tertiary
    val border = if (bridgeRunning) liveTint.copy(alpha = 0.55f) else accent.copy(alpha = 0.45f)
    val wash = Brush.linearGradient(
        colors = listOf(
            accent.copy(alpha = 0.22f),
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0f),
            liveTint.copy(alpha = if (bridgeRunning) 0.16f else 0.07f),
        ),
    )
    SurfaceCard(
        onClick = onOpenBridge,
        padding = PaddingValues(0.dp),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        borderColor = border,
    ) {
        Column(Modifier.fillMaxWidth().background(wash).padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(accent.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Api, null, tint = accent, modifier = Modifier.size(24.dp))
                }
                Column(Modifier.weight(1f)) {
                    Overline("APP CONNECTOR", color = accent)
                    Spacer(Modifier.height(2.dp))
                    Text("AI Bridge", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                }
                Pill(
                    text = when {
                        bridgeRunning && bridgeSignedIn -> "LIVE \u00b7 KILO"
                        bridgeRunning -> "LIVE \u00b7 GUEST"
                        else -> "SET UP"
                    },
                    tint = if (bridgeRunning) liveTint else accent,
                    container = (if (bridgeRunning) liveTint else accent).copy(alpha = 0.14f),
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "Use Buddy's local OpenAI-compatible endpoint in the app you're building \u2014 streaming, models and requests, already wired.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                        .padding(horizontal = 9.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(if (bridgeRunning) liveTint else accent.copy(alpha = 0.7f)))
                    Text(
                        if (bridgeRunning) "127.0.0.1:8787/v1" else "OpenAI-compatible \u00b7 local",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    if (bridgeRunning) "Open bridge" else "Open AI Bridge",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = accent,
                    maxLines = 1,
                )
                Icon(Icons.Rounded.ChevronRight, null, tint = accent, modifier = Modifier.size(18.dp))
            }
        }
    }
}

// ------------------------------------------------------------------ rows

@Composable
fun UpcomingRow(call: ScheduledCallEntity, now: Long, modifier: Modifier = Modifier) {
    val reason = CallReason.fromKey(call.reason)
    val tint = when (reason) {
        CallReason.EVENT_START -> MaterialTheme.colorScheme.primary
        CallReason.DEADLINE_6H, CallReason.DEADLINE_2H, CallReason.DEADLINE_30M -> MaterialTheme.colorScheme.error
        CallReason.DAILY_BRIEF -> MaterialTheme.colorScheme.tertiary
        CallReason.CUSTOM, CallReason.AGENT, CallReason.MILESTONE -> MaterialTheme.colorScheme.secondary
        CallReason.BREAK, CallReason.MEAL -> MaterialTheme.colorScheme.tertiary
        CallReason.FOCUS -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.primary
    }
    val icon = when (reason) {
        CallReason.CUSTOM, CallReason.AGENT -> Icons.Rounded.Alarm
        CallReason.BREAK, CallReason.MEAL -> Icons.Rounded.Schedule
        CallReason.FOCUS, CallReason.MILESTONE -> Icons.Rounded.AutoAwesome
        else -> if (call.repeatDaily) Icons.Rounded.Schedule else Icons.Rounded.Alarm
    }
    SurfaceCard(modifier = modifier, padding = PaddingValues(horizontal = 13.dp, vertical = 11.dp), shape = RoundedCornerShape(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
            IconTile(icon, tint = tint, size = 36.dp)
            Column(Modifier.weight(1f)) {
                Text(call.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    TimeFmt.formatDateTime(call.triggerAt, TimeZones.zoneFor(com.letscode.buddy.core.RuntimePrefs.zone().id)) + if (call.repeatDaily) " \u00b7 daily" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = TimeFmt.relative(call.triggerAt, now),
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
                color = tint,
            )
        }
    }
}

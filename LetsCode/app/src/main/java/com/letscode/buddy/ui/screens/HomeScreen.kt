package com.letscode.buddy.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Api
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Schedule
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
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
import com.letscode.buddy.ui.components.BuddyOrb
import com.letscode.buddy.ui.components.BuddyTextField
import com.letscode.buddy.ui.components.GhostButton
import com.letscode.buddy.ui.components.IconTile
import com.letscode.buddy.ui.components.OrbMode
import com.letscode.buddy.ui.components.Pill
import com.letscode.buddy.ui.components.PrimaryButton
import com.letscode.buddy.ui.components.SectionHeader
import com.letscode.buddy.ui.components.SurfaceCard
import com.letscode.buddy.ui.theme.JetBrainsMono
import com.letscode.buddy.ui.theme.SpaceGrotesk
import kotlinx.coroutines.delay

/**
 * Home: a calm, single-column overview. Greeting -> countdown -> what's next -> Hackathon HQ
 * -> quick actions -> agent, handbook and connected services. Heavy boxes and decorative
 * telemetry from earlier versions were removed so the important next action is obvious.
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
            .padding(horizontal = 22.dp)
            .padding(top = 16.dp, bottom = 28.dp),
    ) {
        // ---------------------------------------------------------------- greeting
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Hey, ${settings.name.ifBlank { "hacker" }}",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = settings.eventName.ifBlank { "Your hackathon" },
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            BuddyOrb(
                size = 54.dp,
                mode = OrbMode.IDLE,
                modifier = Modifier.clip(CircleShape).clickable(onClick = onCallMeNow),
            )
        }

        Spacer(Modifier.height(14.dp))

        // ---------------------------------------------------------------- ask Buddy bar
        // Type any question right from Home (handbook or general) — it jumps to Chat and answers.
        SurfaceCard(padding = PaddingValues(8.dp), shape = RoundedCornerShape(24.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BuddyTextField(
                    value = askText,
                    onValueChange = { askText = it.take(240) },
                    modifier = Modifier.weight(1f),
                    placeholder = "Ask Buddy anything \u2014 e.g. what is HTML?",
                    shape = RoundedCornerShape(18.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { submitAsk() }),
                )
                Box(
                    Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(if (askText.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                        .clickable(enabled = askText.isNotBlank()) { submitAsk() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.ArrowUpward,
                        contentDescription = "Ask Buddy",
                        tint = if (askText.isNotBlank()) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // ---------------------------------------------------------------- submission panic mode
        // In the last two hours the clock and schedule step back; missing checks and the next
        // 15 minutes step forward.
        if (panic) {
            HomePanicCard(
                settings = settings,
                report = submitReport,
                now = now,
                onOpenPanic = { onOpenHqRoute(com.letscode.buddy.ui.HqRoutes.PANIC) },
                onOpenSubmission = onOpenSubmission,
            )
            Spacer(Modifier.height(14.dp))
        }

        // ---------------------------------------------------------------- slim reliability banner
        val ctx = LocalContext.current
        if (settings.workerUrl.isNotBlank()) {
            val missing = buildList {
                if (!PermissionChecks.canPostNotifications(ctx)) add("notifications")
                if (!PermissionChecks.canUseFullScreenIntent(ctx)) add("full-screen calls")
                if (!PermissionChecks.canScheduleExact(ctx)) add("exact alarms")
                if (!PermissionChecks.isIgnoringBatteryOptimizations(ctx)) add("unrestricted battery")
                if (!settings.backgroundLink) add("stay reachable")
            }
            if (missing.isNotEmpty()) {
                SurfaceCard(
                    onClick = onOpenPlan,
                    padding = PaddingValues(horizontal = 14.dp, vertical = 11.dp),
                    shape = RoundedCornerShape(20.dp),
                    borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Rounded.Alarm, null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
                        Text(
                            text = "Finish alert setup",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = missing.joinToString(" \u00b7 "),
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

        // ---------------------------------------------------------------- countdown hero
        CountdownHero(settings = settings, now = now, onOpenPlan = onOpenPlan)

        Spacer(Modifier.height(14.dp))

        // ---------------------------------------------------------------- quick actions
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            QuickAction(
                icon = Icons.Rounded.Forum,
                label = "Ask Buddy",
                tint = MaterialTheme.colorScheme.secondary,
                onClick = onOpenChat,
                modifier = Modifier.weight(1f),
            )
            QuickAction(
                icon = Icons.Rounded.PhoneInTalk,
                label = "Call me now",
                tint = MaterialTheme.colorScheme.primary,
                onClick = onCallMeNow,
                modifier = Modifier.weight(1f),
            )
            QuickAction(
                icon = Icons.Rounded.Alarm,
                label = "Ring in 10s",
                tint = MaterialTheme.colorScheme.tertiary,
                onClick = onRingSoon,
                modifier = Modifier.weight(1f),
            )
        }

        Spacer(Modifier.height(20.dp))

        // ---------------------------------------------------------------- progress mirror
        ProgressMirrorCard(
            mirror = mirror,
            panic = panic,
            hoursLeft = CoachLogic.hoursLeft(settings.deadlineAt, now),
            onOpen = { onOpenHqRoute(com.letscode.buddy.ui.HqRoutes.PROGRESS) },
        )

        Spacer(Modifier.height(22.dp))

        // ---------------------------------------------------------------- up next (hidden in panic mode)
        val upcoming = schedules.filter { it.enabled && it.triggerAt > now }.take(3)
        if (!panic) {
            SectionHeader(
                title = "Up next",
                actionLabel = if (schedules.isNotEmpty()) "Plan" else null,
                onAction = onOpenPlan,
            )
            Spacer(Modifier.height(10.dp))
            if (upcoming.isEmpty()) {
                SurfaceCard(onClick = onOpenPlan, padding = PaddingValues(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Rounded.Schedule, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                        Text(
                            "No calls armed \u2014 add a reminder or update your event times in Plan.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    upcoming.forEach { call -> UpcomingRow(call = call, now = now) }
                }
            }
            Spacer(Modifier.height(22.dp))
        }

        // ---------------------------------------------------------------- Hackathon HQ
        SurfaceCard(padding = PaddingValues(16.dp), borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Column(Modifier.weight(1f)) {
                    Text("Hackathon HQ", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        if (submitReport.allReady) "Submission checks all ready \u00b7 pitch coach, progress mirror, Team Finder and more."
                        else "Submission ${submitReport.ready}/${submitReport.total} \u00b7 MVP planner, pitch coach, stuck triage, progress mirror, panic mode & more.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            PrimaryButton(
                text = if (panic) "Open panic mode" else if (submitReport.allReady) "Open Hackathon HQ \u00b7 ready \u2713" else "Open Hackathon HQ \u00b7 ${submitReport.ready}/${submitReport.total} ready",
                onClick = if (panic) { { onOpenHqRoute(com.letscode.buddy.ui.HqRoutes.PANIC) } } else onOpenHq,
                modifier = Modifier.fillMaxWidth(),
                icon = Icons.Rounded.CheckCircle,
                container = if (panic) MaterialTheme.colorScheme.error else if (submitReport.allReady) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                contentColor = if (panic) MaterialTheme.colorScheme.onError else if (submitReport.allReady) Color(0xFF04231B) else MaterialTheme.colorScheme.onPrimary,
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GhostButton(
                    text = "I'm stuck",
                    onClick = { onOpenHqRoute(com.letscode.buddy.ui.HqRoutes.STUCK) },
                    modifier = Modifier.weight(1f),
                    icon = Icons.Rounded.PhoneInTalk,
                    tint = MaterialTheme.colorScheme.onSurface,
                )
                GhostButton(
                    text = if (panic) "All tools" else "Pitch coach",
                    onClick = { if (panic) onOpenHq() else onOpenHqRoute(com.letscode.buddy.ui.HqRoutes.PITCH) },
                    modifier = Modifier.weight(1f),
                    icon = Icons.Rounded.AutoAwesome,
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        Spacer(Modifier.height(22.dp))

        // ---------------------------------------------------------------- Buddy Agent / autopilot
        val planned = schedules.filter { it.key.startsWith("plan_") && it.enabled && it.triggerAt > now }
        val nextPlanned = planned.minByOrNull { it.triggerAt }
        if (!panic) {
            SurfaceCard(padding = PaddingValues(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Buddy Agent", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Pill(
                        text = if (autoPlan) "AUTOPILOT ON" else "READY",
                        tint = if (autoPlan) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary,
                        container = if (autoPlan) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.secondary.copy(alpha = 0.12f),
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    when {
                        autoPlan && planned.isNotEmpty() ->
                            "${planned.size} calls planned. Next: ${nextPlanned?.title?.take(32)} ${nextPlanned?.let { TimeFmt.relative(it.triggerAt, now) }.orEmpty()}."
                        autoPlan -> "Autopilot is on. Nothing left to plan in this event window."
                        else -> "Reminders, breaks, focus sessions and a full hackathon autopilot."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                PrimaryButton(
                    text = if (autoPlan) "Rebuild hackathon plan" else "Turn on hackathon autopilot",
                    onClick = onAutoPlan,
                    modifier = Modifier.fillMaxWidth(),
                    icon = Icons.Rounded.AutoAwesome,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GhostButton(
                        text = "Focus 50 min",
                        onClick = { onAgentCommand("Start a 50-minute focus session") },
                        modifier = Modifier.weight(1f),
                        icon = Icons.Rounded.Schedule,
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                    GhostButton(
                        text = "Break in 30m",
                        onClick = { onAgentCommand("Break in 30 minutes") },
                        modifier = Modifier.weight(1f),
                        icon = Icons.Rounded.Alarm,
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            Spacer(Modifier.height(22.dp))
        }

        // ---------------------------------------------------------------- active handbook / empty state
        val doc = activeDoc
        if (doc != null) {
            SectionHeader(title = "Active handbook", actionLabel = "Library", onAction = onOpenDocs)
            Spacer(Modifier.height(10.dp))
            SurfaceCard(onClick = onOpenChat, padding = PaddingValues(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Rounded.MenuBook, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                    Column(Modifier.weight(1f)) {
                        Text(doc.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${doc.kind} \u00b7 ${doc.pageCount} pages \u00b7 tap to ask \u2014 answers cite the page",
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
            SurfaceCard(padding = PaddingValues(16.dp), borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Rounded.MenuBook, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Add a handbook (optional)", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "Buddy already answers general questions like \u201cwhat is HTML?\u201d in Chat and on calls. Load the sample handbook or import a PDF / TXT for page-cited answers too.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PrimaryButton("Load sample", onLoadSample, Modifier.weight(1.1f))
                    GhostButton("Import file", onOpenDocs, Modifier.weight(1f))
                }
            }
        }

        Spacer(Modifier.height(22.dp))

        // ---------------------------------------------------------------- connected services (compact rows)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SlimRow(
                icon = Icons.Rounded.Api,
                title = "AI Bridge for your app",
                status = when {
                    bridgeRunning && bridgeSignedIn -> "Live \u00b7 Kilo account"
                    bridgeRunning -> "Live \u00b7 Guest"
                    else -> "Set up"
                },
                statusTint = if (bridgeRunning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                onClick = onOpenBridge,
            )
            val modelSpec = BuddyModels.byId(settings.modelId)
            SlimRow(
                icon = Icons.Rounded.AutoAwesome,
                title = "Offline model",
                status = when (modelState) {
                    is ModelState.Ready -> "${modelSpec.shortName} installed"
                    is ModelState.Downloading -> "Downloading ${((modelState as ModelState.Downloading).fraction * 100).toInt()}%"
                    is ModelState.Error -> if (modelState.downloaded > 0) "Paused \u00b7 tap to resume" else "Tap to set up"
                    else -> if (settings.workerUrl.isNotBlank()) "Optional \u00b7 not installed" else "Not installed \u00b7 tap to download"
                },
                statusTint = if (modelState is ModelState.Ready) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                onClick = if (modelState is ModelState.NotInstalled || modelState is ModelState.Error) onDownloadModel else onOpenSettings,
            )
            SlimRow(
                icon = Icons.Rounded.CloudDone,
                title = "Organizer alerts",
                status = if (settings.workerUrl.isNotBlank()) {
                    if (settings.backgroundLink) "On \u00b7 instant alerts" else "Off \u00b7 tap to turn on"
                } else "Not connected",
                statusTint = if (settings.workerUrl.isNotBlank() && settings.backgroundLink) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                onClick = onOpenSettings,
            )
        }

        Spacer(Modifier.height(22.dp))

        // ---------------------------------------------------------------- checklist preview
        val open = tasks.filter { !it.done }
        val doneCount = tasks.count { it.done }
        SectionHeader(
            title = "Action plan",
            actionLabel = "Open",
            onAction = onOpenPlan,
        )
        Spacer(Modifier.height(10.dp))
        SurfaceCard(padding = PaddingValues(16.dp)) {
            if (tasks.isEmpty()) {
                Text(
                    if (activeDoc == null) "Load a handbook and Buddy turns it into a time-ordered checklist \u2014 or ask Buddy anything in Chat."
                    else "Let Buddy scan \u201c${activeDoc.title.take(32)}\u201d and turn it into a time-ordered checklist.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                GhostButton(
                    text = "Build my checklist",
                    onClick = onOpenPlan,
                    icon = Icons.Rounded.AutoAwesome,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                LinearProgressIndicator(
                    progress = { doneCount.toFloat() / tasks.size.coerceAtLeast(1) },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                if (open.isEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(18.dp))
                        Text("Everything on your list is done. Go celebrate!", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                    }
                } else {
                    open.take(3).forEachIndexed { i, task ->
                        if (i > 0) Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Rounded.RadioButtonUnchecked, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Column(Modifier.weight(1f)) {
                                Text(task.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (task.detail.isNotBlank()) {
                                    Text(task.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                    if (open.size > 3) {
                        Spacer(Modifier.height(10.dp))
                        Text("+${open.size - 3} more in Plan", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun CountdownHero(settings: AppSettings, now: Long, onOpenPlan: () -> Unit) {
    val zone = TimeZones.zoneFor(settings.timezoneId)
    val zoneLabel = TimeZones.label(zone, now)
    val startAt = settings.startAt
    val deadlineAt = settings.deadlineAt
    val (label, target, sub, finished) = when {
        startAt > now -> HeroMoment(
            label = "Kickoff in",
            target = startAt,
            sub = TimeFmt.formatDateTime(startAt, zone),
            finished = false,
        )
        deadlineAt > now -> HeroMoment(
            label = "Submission closes in",
            target = deadlineAt,
            sub = TimeFmt.formatDateTime(deadlineAt, zone),
            finished = false,
        )
        else -> HeroMoment(
            label = "Hackathon wrapped",
            target = 0L,
            sub = if (deadlineAt > 0) "Deadline was ${TimeFmt.formatDateTime(deadlineAt, zone)}. Hope you shipped!" else "Set your event times in Plan to arm countdowns.",
            finished = true,
        )
    }
    val bigCountdown = if (finished) {
        "All done"
    } else {
        val cd = TimeFmt.countdown(target, now)
        when {
            cd.days > 0 -> "${cd.days}d ${cd.hours}h ${cd.minutes}m"
            cd.hours > 0 -> "${cd.hours}h ${cd.minutes}m ${cd.seconds}s"
            else -> "${cd.minutes}m ${cd.seconds}s"
        }
    }

    SurfaceCard(
        onClick = onOpenPlan,
        padding = PaddingValues(20.dp),
        borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(fontFamily = SpaceGrotesk, fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = bigCountdown,
            style = MaterialTheme.typography.displaySmall.copy(
                fontFamily = SpaceGrotesk,
                fontWeight = FontWeight.Bold,
                fontSize = 38.sp,
                letterSpacing = (-0.5).sp,
            ),
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(6.dp))
        Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(2.dp))
        Text(
            "$zoneLabel" + if (settings.timezoneId.isBlank()) " \u00b7 follows your phone" else " \u00b7 pinned in Settings",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private data class HeroMoment(val label: String, val target: Long, val sub: String, val finished: Boolean)

@Composable
private fun QuickAction(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SurfaceCard(
        modifier = modifier,
        onClick = onClick,
        padding = PaddingValues(horizontal = 8.dp, vertical = 13.dp),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
    ) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(21.dp))
            Spacer(Modifier.height(6.dp))
            Text(
                label,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.sp),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SlimRow(
    icon: ImageVector,
    title: String,
    status: String,
    statusTint: Color,
    onClick: () -> Unit,
) {
    SurfaceCard(
        onClick = onClick,
        padding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(19.dp))
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                status,
                style = MaterialTheme.typography.labelSmall,
                color = statusTint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        }
    }
}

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
    SurfaceCard(padding = PaddingValues(16.dp), borderColor = MaterialTheme.colorScheme.error.copy(alpha = 0.65f)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "SUBMISSION PANIC MODE",
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.weight(1f),
            )
            Pill(
                text = "${CoachLogic.fmtSpan(left)} left",
                tint = MaterialTheme.colorScheme.error,
                container = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            if (report.allReady) "All checks ready \u2014 submit now." else "${report.missing.size} of ${report.total} checks still missing",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (report.missing.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text(
                report.missing.joinToString(" \u00b7 ") { it.label },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (steps.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(
                "First ${steps.first().minutes} min: ${steps.first().text}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Spacer(Modifier.height(12.dp))
        PrimaryButton(
            text = "Open panic mode \u00b7 next 15 minutes",
            onClick = onOpenPanic,
            modifier = Modifier.fillMaxWidth(),
            container = MaterialTheme.colorScheme.error,
            contentColor = MaterialTheme.colorScheme.onError,
        )
        Spacer(Modifier.height(6.dp))
        GhostButton(
            text = "Missing checks (${report.ready}/${report.total} ready)",
            onClick = onOpenSubmission,
            modifier = Modifier.fillMaxWidth(),
            tint = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun ProgressMirrorCard(
    mirror: com.letscode.buddy.core.CoachLogic.ProgressSummary,
    panic: Boolean,
    hoursLeft: Double,
    onOpen: () -> Unit,
) {
    SurfaceCard(onClick = onOpen, padding = PaddingValues(16.dp), borderColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "PROGRESS MIRROR",
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.weight(1f),
            )
            Pill(
                text = "${mirror.percentile}% judge-ready",
                tint = MaterialTheme.colorScheme.secondary,
                container = MaterialTheme.colorScheme.secondary.copy(alpha = 0.12f),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            if (panic) "Submit what you have. Do not add features." else "You're further than you think.",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            mirror.nudge,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            mirror.nextAction,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            mirror.rubric.joinToString("  \u00b7  ") { (if (it.ready) "\u2713 " else "\u25cb ") + it.label },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun UpcomingRow(call: ScheduledCallEntity, now: Long, modifier: Modifier = Modifier) {
    val reason = CallReason.fromKey(call.reason)
    val tint = when (reason) {
        CallReason.EVENT_START -> MaterialTheme.colorScheme.primary
        CallReason.DEADLINE_6H, CallReason.DEADLINE_2H -> MaterialTheme.colorScheme.secondary
        CallReason.DEADLINE_30M -> MaterialTheme.colorScheme.error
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
        else -> if (call.repeatDaily) Icons.Rounded.Schedule else Icons.Rounded.PhoneInTalk
    }
    SurfaceCard(modifier = modifier, padding = PaddingValues(horizontal = 14.dp, vertical = 12.dp), shape = RoundedCornerShape(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconTile(icon, tint = tint, size = 36.dp)
            Column(Modifier.weight(1f)) {
                Text(call.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    TimeFmt.formatDateTime(call.triggerAt) + if (call.repeatDaily) " \u00b7 daily" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = TimeFmt.relative(call.triggerAt, now),
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono),
                color = tint,
            )
        }
    }
}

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Api
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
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
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.letscode.buddy.ai.BuddyModels
import com.letscode.buddy.ai.ModelState
import com.letscode.buddy.core.CallReason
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
import com.letscode.buddy.ui.components.EmptyState
import com.letscode.buddy.ui.components.GhostButton
import com.letscode.buddy.ui.components.IconTile
import com.letscode.buddy.ui.components.OrbMode
import com.letscode.buddy.ui.components.Overline
import com.letscode.buddy.ui.components.Pill
import com.letscode.buddy.ui.components.PrimaryButton
import com.letscode.buddy.ui.components.SectionHeader
import com.letscode.buddy.ui.components.SurfaceCard
import com.letscode.buddy.ui.theme.JetBrainsMono
import com.letscode.buddy.ui.theme.SpaceGrotesk
import kotlinx.coroutines.delay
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
) {
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(1000)
            value = System.currentTimeMillis()
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 12.dp, bottom = 28.dp),
    ) {
        // ---------------------------------------------------------------- greeting
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Overline("${TimeFmt.greeting(now)} · ${settings.role.ifBlank { "Participant" }}", color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                    text = settings.eventName.ifBlank { "Your hackathon" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            BuddyOrb(
                size = 64.dp,
                mode = OrbMode.IDLE,
                modifier = Modifier.clip(CircleShape).clickable(onClick = onCallMeNow),
            )
        }

        Spacer(Modifier.height(20.dp))

        // ---------------------------------------------------------------- wake reliability banner
        val ctx = LocalContext.current
        if (settings.workerUrl.isNotBlank()) {
            val missing = buildList {
                if (!PermissionChecks.canPostNotifications(ctx)) add("notifications")
                if (!PermissionChecks.canUseFullScreenIntent(ctx)) add("full-screen call alerts")
                if (!PermissionChecks.canScheduleExact(ctx)) add("exact alarms")
                if (!PermissionChecks.isIgnoringBatteryOptimizations(ctx)) add("unrestricted battery")
                if (!settings.backgroundLink) add("Stay reachable when closed")
            }
            if (missing.isNotEmpty()) {
                SurfaceCard(
                    onClick = onOpenPlan,
                    padding = PaddingValues(14.dp),
                    borderColor = MaterialTheme.colorScheme.error.copy(alpha = 0.45f),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        IconTile(Icons.Rounded.Alarm, tint = MaterialTheme.colorScheme.error, size = 40.dp)
                        Column(Modifier.weight(1f)) {
                            Text("Make alerts wake your phone reliably", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "Still needed: ${missing.joinToString(" \u00b7 ")}. Tap to fix in Plan \u2192 Reliability check.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }

        // ---------------------------------------------------------------- countdown hero
        CountdownHero(settings = settings, now = now, onOpenPlan = onOpenPlan)

        Spacer(Modifier.height(16.dp))

        // ---------------------------------------------------------------- Buddy Agent / autopilot
        val planned = schedules.filter { it.key.startsWith("plan_") && it.enabled && it.triggerAt > now }
        val nextPlanned = planned.minByOrNull { it.triggerAt }
        SurfaceCard(
            padding = PaddingValues(16.dp),
            borderColor = MaterialTheme.colorScheme.secondary.copy(alpha = if (autoPlan) 0.55f else 0.35f),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                IconTile(Icons.Rounded.AutoAwesome, tint = MaterialTheme.colorScheme.secondary, size = 44.dp)
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Buddy Agent", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                        Pill(
                            text = if (autoPlan) "AUTOPILOT ON" else "AGENT READY",
                            tint = if (autoPlan) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary,
                            container = if (autoPlan) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f),
                        )
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        when {
                            autoPlan && planned.isNotEmpty() ->
                                "Breaks, meals, hydration and milestone calls are auto-scheduled \u2014 ${planned.size} ahead. Next: ${nextPlanned?.title?.take(34)} ${nextPlanned?.let { TimeFmt.relative(it.triggerAt, now) }.orEmpty()}."
                            autoPlan -> "Autopilot is on, but there's nothing left to plan in this event window."
                            else -> "Reminders, breaks, focus sessions and a full hackathon autopilot \u2014 turn it on to schedule breaks, meals and milestones automatically."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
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
            Spacer(Modifier.height(10.dp))
            Text(
                "Or just ask in Chat or on a call: \u201cRemind me in 20 minutes to stretch\u201d.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(Modifier.height(16.dp))

        // ---------------------------------------------------------------- Hackathon HQ: submission, team, help
        val submitReport = SubmissionPack.evaluate(settings)
        SurfaceCard(
            padding = PaddingValues(16.dp),
            borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                IconTile(Icons.Rounded.CheckCircle, tint = MaterialTheme.colorScheme.primary, size = 44.dp)
                Column(Modifier.weight(1f)) {
                    Text("Hackathon HQ", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "Your submission checks, team room and mentor help \u2014 everything beyond the clock.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            PrimaryButton(
                text = if (submitReport.allReady) "Submission Pack \u00b7 ready \u2713" else "Submission Pack \u00b7 ${submitReport.ready}/${submitReport.total} ready",
                onClick = onOpenSubmission,
                modifier = Modifier.fillMaxWidth(),
                icon = Icons.Rounded.CheckCircle,
                container = if (submitReport.allReady) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                contentColor = if (submitReport.allReady) Color(0xFF04231B) else MaterialTheme.colorScheme.onPrimary,
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GhostButton(
                    text = "Team Room",
                    onClick = onOpenTeam,
                    modifier = Modifier.weight(1f),
                    icon = Icons.Rounded.Forum,
                    tint = MaterialTheme.colorScheme.onSurface,
                )
                GhostButton(
                    text = "Get unstuck",
                    onClick = onOpenHelp,
                    modifier = Modifier.weight(1f),
                    icon = Icons.Rounded.PhoneInTalk,
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        // ---------------------------------------------------------------- quick actions
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            QuickAction(
                icon = Icons.Rounded.Forum,
                label = "Ask Buddy",
                sub = "Cited answers",
                tint = MaterialTheme.colorScheme.secondary,
                onClick = onOpenChat,
                modifier = Modifier.weight(1f),
            )
            QuickAction(
                icon = Icons.Rounded.PhoneInTalk,
                label = "Call me now",
                sub = "Voice Q&A",
                tint = MaterialTheme.colorScheme.primary,
                onClick = onCallMeNow,
                modifier = Modifier.weight(1f),
            )
            QuickAction(
                icon = Icons.Rounded.Alarm,
                label = "Ring in 10s",
                sub = "Test the call",
                tint = MaterialTheme.colorScheme.tertiary,
                onClick = onRingSoon,
                modifier = Modifier.weight(1f),
            )
        }

        Spacer(Modifier.height(16.dp))

        // ---------------------------------------------------------------- AI Bridge for the app they're building
        SurfaceCard(
            onClick = onOpenBridge,
            padding = PaddingValues(16.dp),
            borderColor = if (bridgeRunning) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
            else MaterialTheme.colorScheme.secondary.copy(alpha = 0.42f),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                IconTile(
                    Icons.Rounded.Api,
                    tint = if (bridgeRunning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                )
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "AI Bridge for your app",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Pill(
                            text = when {
                                bridgeRunning && bridgeSignedIn -> "LIVE · KILO ACCOUNT"
                                bridgeRunning -> "LIVE · GUEST"
                                else -> "SET UP"
                            },
                            tint = if (bridgeRunning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                        )
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        if (bridgeRunning) {
                            "Your local OpenAI-compatible endpoint is running. Tap for the base URL, key, snippets and the copy-paste agent prompt."
                        } else {
                            "Turn this phone into a local OpenAI-compatible endpoint for the app you're building. One tap, then copy the base URL, key and agent prompt."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    Icons.Rounded.ArrowForward,
                    contentDescription = "Open AI Bridge",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        // ---------------------------------------------------------------- brain / handbook nudges
        val modelSpec = BuddyModels.byId(settings.modelId)
        when {
            settings.workerUrl.isNotBlank() -> {
                SurfaceCard(
                    padding = PaddingValues(16.dp),
                    borderColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        IconTile(Icons.Rounded.AutoAwesome, tint = MaterialTheme.colorScheme.tertiary)
                        Column(Modifier.weight(1f)) {
                            Text("Organizer alerts are on", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "Your organizers can send reminders and Buddy calls straight to this phone · " +
                                    (if (settings.cloudAi) "large cloud model for answers & briefings" else "cloud AI off") +
                                    (if (settings.cloudVoice) " + natural neural voice." else ".") +
                                    " Optional offline model: " +
                                    (if (modelState is ModelState.Ready) "${modelSpec.shortName} installed." else "not downloaded (not needed online)."),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
            }

            modelState is ModelState.Ready -> Unit

            modelState is ModelState.Downloading -> {
                val ms = modelState as ModelState.Downloading
                SurfaceCard(padding = PaddingValues(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        IconTile(Icons.Rounded.Download, tint = MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f)) {
                            Text("Downloading ${modelSpec.shortName}", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                            Spacer(Modifier.height(6.dp))
                            LinearProgressIndicator(
                                progress = { ms.fraction },
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "${(ms.fraction * 100).toInt()}% · ${modelSpec.sizeLabel} · keep the app open for the fastest download",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
            }

            else -> {
                val ms = modelState
                SurfaceCard(
                    padding = PaddingValues(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    borderColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        IconTile(Icons.Rounded.AutoAwesome, tint = MaterialTheme.colorScheme.secondary)
                        Column(Modifier.weight(1f)) {
                            Text("Get Buddy's offline brain", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                if (ms is ModelState.Error) ms.message
                                else "${modelSpec.name} · ${modelSpec.sizeLabel}. Downloads once, then answers offline on your phone even with no signal. (The cloud brain is already connected for online use.)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    PrimaryButton(
                        text = when {
                            ms is ModelState.Error && ms.downloaded > 0 -> "Resume download"
                            ms is ModelState.Error -> "Try again"
                            else -> "Download ${modelSpec.sizeLabel}"
                        },
                        onClick = onDownloadModel,
                        modifier = Modifier.fillMaxWidth(),
                        icon = Icons.Rounded.Download,
                    )
                }
                Spacer(Modifier.height(14.dp))
            }
        }

        if (activeDoc == null) {
            SurfaceCard(
                padding = PaddingValues(16.dp),
                borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    IconTile(Icons.Rounded.MenuBook, tint = MaterialTheme.colorScheme.primary)
                    Column(Modifier.weight(1f)) {
                        Text("No handbook yet", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "Load the sample HackNite handbook or import your own PDF / TXT. Buddy answers only from your docs, with page numbers.",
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
            Spacer(Modifier.height(22.dp))
        }

        // ---------------------------------------------------------------- up next calls
        val upcoming = schedules.filter { it.enabled && it.triggerAt > now }.take(3)
        SectionHeader(
            title = "Up next",
            overline = "Buddy will ring you",
            actionLabel = if (schedules.isNotEmpty()) "Plan" else null,
            onAction = onOpenPlan,
        )
        Spacer(Modifier.height(10.dp))
        if (upcoming.isEmpty()) {
            SurfaceCard(padding = PaddingValues(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    IconTile(Icons.Rounded.Schedule, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Column(Modifier.weight(1f)) {
                        Text("No calls armed", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            "Add a custom reminder or update your event times in Plan.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                upcoming.forEach { call -> UpcomingRow(call = call, now = now) }
            }
        }

        Spacer(Modifier.height(22.dp))

        // ---------------------------------------------------------------- checklist preview
        val open = tasks.filter { !it.done }
        val doneCount = tasks.count { it.done }
        SectionHeader(
            title = "Action plan",
            overline = if (tasks.isEmpty()) "Checklist" else "$doneCount of ${tasks.size} done",
            actionLabel = "Open",
            onAction = onOpenPlan,
        )
        Spacer(Modifier.height(10.dp))
        SurfaceCard(padding = PaddingValues(16.dp)) {
            if (tasks.isEmpty()) {
                Text(
                    if (activeDoc == null) "Load a handbook first, then Buddy can pull out deadlines and to-dos for you."
                    else "Let Buddy scan “${activeDoc.title.take(32)}” and turn it into a time-ordered checklist.",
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
                if (tasks.isNotEmpty()) {
                    LinearProgressIndicator(
                        progress = { doneCount.toFloat() / tasks.size.coerceAtLeast(1) },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                }
                if (open.isEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.tertiary)
                        Text("Everything on your list is done. Go celebrate!", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                    }
                } else {
                    open.take(3).forEachIndexed { i, task ->
                        if (i > 0) Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Rounded.RadioButtonUnchecked, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp))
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

        Spacer(Modifier.height(22.dp))

        // ---------------------------------------------------------------- active handbook
        val doc = activeDoc
        if (doc != null) {
            SectionHeader(title = "Active handbook", overline = "Buddy is reading", actionLabel = "Library", onAction = onOpenDocs)
            Spacer(Modifier.height(10.dp))
            SurfaceCard(onClick = onOpenChat, padding = PaddingValues(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    IconTile(Icons.Rounded.MenuBook, tint = MaterialTheme.colorScheme.primary)
                    Column(Modifier.weight(1f)) {
                        Text(doc.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "${doc.kind} · ${doc.pageCount} pages · ${doc.chunkCount} passages indexed",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(Icons.Rounded.ArrowForward, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.height(12.dp))
                val h = health
                if (h != null) {
                    val tint = if (h.score >= 90) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pill(
                            text = "HANDBOOK ${h.score}% \u00b7 ${h.statusLabel.uppercase()}",
                            tint = tint,
                            container = tint.copy(alpha = 0.14f),
                        )
                        if (h.gaps.isNotEmpty()) {
                            Text(
                                "${h.gaps.size} topic gap${if (h.gaps.size == 1) "" else "s"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (h.gaps.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Missing: ${h.gaps.joinToString { it.label }} \u2014 add them or import an updated handbook in Docs.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                }
                Text(
                    "Tap to ask Buddy anything about it \u2014 every answer cites the page.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
            sub = "${TimeFmt.formatWeekday(startAt, zone)} · ${TimeFmt.formatDateTime(startAt, zone)} · ${TimeZones.offsetLabel(zone, startAt)}",
            finished = false,
        )
        deadlineAt > now -> HeroMoment(
            label = "Submission closes in",
            target = deadlineAt,
            sub = "${TimeFmt.formatWeekday(deadlineAt, zone)} · ${TimeFmt.formatDateTime(deadlineAt, zone)} · ${TimeZones.offsetLabel(zone, deadlineAt)}",
            finished = false,
        )
        else -> HeroMoment(
            label = "Hackathon wrapped",
            target = 0L,
            sub = if (deadlineAt > 0) "Deadline was ${TimeFmt.formatDateTime(deadlineAt, zone)}. Hope you shipped!" else "Set your event times in Plan to arm countdowns.",
            finished = true,
        )
    }
    val cd = if (finished) null else TimeFmt.countdown(target, now)
    val shape = RoundedCornerShape(28.dp)
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary

    Box(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(
                        primary.copy(alpha = 0.20f),
                        secondary.copy(alpha = 0.16f),
                        MaterialTheme.colorScheme.surface,
                    ),
                ),
            )
            .border(1.dp, primary.copy(alpha = 0.35f), shape)
            .clickable(onClick = onOpenPlan)
            .padding(20.dp),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Overline(label, color = primary)
                Spacer(Modifier.weight(1f))
                if (!finished) {
                    Pill("LIVE", tint = tertiary, container = tertiary.copy(alpha = 0.16f))
                }
            }
            Spacer(Modifier.height(14.dp))
            if (cd != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CountBlock(cd.days, "DAYS", Modifier.weight(1f))
                    CountBlock(cd.hours, "HRS", Modifier.weight(1f))
                    CountBlock(cd.minutes, "MIN", Modifier.weight(1f))
                    CountBlock(cd.seconds, "SEC", Modifier.weight(1f))
                }
                Spacer(Modifier.height(14.dp))
                // Progress bar across the whole hackathon window.
                if (startAt > 0 && deadlineAt > startAt) {
                    val total = (deadlineAt - startAt).coerceAtLeast(1L)
                    val elapsed = ((now - startAt).coerceIn(0L, total)).toFloat() / total
                    LinearProgressIndicator(
                        progress = { elapsed },
                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                        color = primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                }
            } else {
                Text(
                    text = "GG",
                    style = MaterialTheme.typography.displayLarge.copy(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Bold),
                    color = primary,
                )
                Spacer(Modifier.height(8.dp))
            }
            Text(sub, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(4.dp))
            Text(
                "Times in $zoneLabel" + if (settings.timezoneId.isBlank()) " \u00b7 following your phone" else " \u00b7 pinned in Settings",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (finished) {
                Spacer(Modifier.height(6.dp))
                PrimaryButton("Adjust event times", onClick = onOpenPlan, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

private data class HeroMoment(val label: String, val target: Long, val sub: String, val finished: Boolean)

@Composable
private fun CountBlock(value: Long, unit: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.72f))
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = String.format(java.util.Locale.US, "%02d", value),
            style = MaterialTheme.typography.headlineMedium.copy(
                fontFamily = JetBrainsMono,
                fontWeight = FontWeight.Bold,
                fontSize = 26.sp,
            ),
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = unit,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, letterSpacing = 1.2.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun QuickAction(
    icon: ImageVector,
    label: String,
    sub: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SurfaceCard(modifier = modifier, onClick = onClick, padding = PaddingValues(horizontal = 8.dp, vertical = 14.dp)) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            IconTile(icon, tint = tint, size = 42.dp)
            Spacer(Modifier.height(9.dp))
            Text(label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center, maxLines = 1)
            Spacer(Modifier.height(2.dp))
            Text(
                sub,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = SpaceGrotesk,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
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
    SurfaceCard(modifier = modifier, padding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconTile(icon, tint = tint, size = 40.dp)
            Column(Modifier.weight(1f)) {
                Text(call.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(1.dp))
                Text(
                    "${TimeFmt.formatDateTime(call.triggerAt)}" + if (call.repeatDaily) " · daily" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Pill(TimeFmt.relative(call.triggerAt, now), tint = tint, container = tint.copy(alpha = 0.14f))
        }
    }
}

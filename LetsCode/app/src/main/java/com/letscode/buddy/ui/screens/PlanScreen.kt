package com.letscode.buddy.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.PhoneMissed
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.letscode.buddy.core.CallReason
import com.letscode.buddy.core.PermissionChecks
import com.letscode.buddy.core.TimeFmt
import com.letscode.buddy.data.AppSettings
import com.letscode.buddy.data.db.CallLogEntity
import com.letscode.buddy.data.db.DocumentEntity
import com.letscode.buddy.data.db.ScheduledCallEntity
import com.letscode.buddy.data.db.TaskEntity
import com.letscode.buddy.ui.components.BuddyTextField
import com.letscode.buddy.ui.components.CircleIconButton
import com.letscode.buddy.ui.components.DateTimeField
import com.letscode.buddy.ui.components.GhostButton
import com.letscode.buddy.ui.components.IconTile
import com.letscode.buddy.ui.components.Overline
import com.letscode.buddy.ui.components.Pill
import com.letscode.buddy.ui.components.PrimaryButton
import com.letscode.buddy.ui.components.SectionHeader
import com.letscode.buddy.ui.components.SurfaceCard
import com.letscode.buddy.ui.components.TimeOfDayField
import com.letscode.buddy.calls.HackathonPlanSync

@Composable
fun PlanScreen(
    settings: AppSettings,
    activeDoc: DocumentEntity?,
    tasks: List<TaskEntity>,
    schedules: List<ScheduledCallEntity>,
    callLogs: List<CallLogEntity>,
    extracting: Boolean,
    autoPlan: Boolean,
    onToggleTask: (TaskEntity) -> Unit,
    onAddTask: (String, String) -> Unit,
    onDeleteTask: (TaskEntity) -> Unit,
    onGenerateChecklist: () -> Unit,
    onSetAutoPlan: (Boolean) -> Unit,
    onRebuildPlan: () -> Unit,
    onSetScheduleEnabled: (Long, Boolean) -> Unit,
    onAddCustomCall: (String, String, Long) -> Unit,
    onDeleteSchedule: (Long) -> Unit,
    onSetDailyBriefTime: (Int) -> Unit,
    onRingSoon: () -> Unit,
    onPreviewCall: (CallReason) -> Unit,
    onOpenDocs: () -> Unit,
    onOpenSettings: () -> Unit,
    onSetQuietHours: (Boolean, Int, Int) -> Unit = { _, _, _ -> },
) {
    val context = LocalContext.current
    val now by androidx.compose.runtime.produceState(System.currentTimeMillis()) {
        while (true) {
            kotlinx.coroutines.delay(30_000)
            value = System.currentTimeMillis()
        }
    }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var showAddCall by remember { mutableStateOf(false) }
    var newTask by remember { mutableStateOf("") }
    var historyOpen by rememberSaveable { mutableStateOf(false) }
    val tabs = listOf("Schedule", "Checklist", "Automate", "Reliability")
    val sorted = schedules.sortedWith(compareBy<ScheduledCallEntity> { it.isTest }.thenBy { it.triggerAt })
    val nextCall = sorted.firstOrNull { it.enabled && !it.isTest && it.triggerAt > now }
    val openTasks = tasks.filter { !it.done }
    val doneTasks = tasks.count { it.done }
    val plannedAhead = schedules.count { it.key.startsWith(HackathonPlanSync.KEY_PREFIX) && it.enabled && it.triggerAt > now }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 34.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // ------------------------------------------------------------ header + segmented tabs
        item(key = "header") {
            Column {
                Overline("Plan", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(3.dp))
                Text("Your day, organized.", style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.onBackground)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Official HACKNITE times are UTC. Calls use ${com.letscode.buddy.core.TimeZones.label(com.letscode.buddy.core.TimeZones.zoneFor(settings.timezoneId))}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                CoachSegmentedTabs(tabs = tabs, selected = tab, onSelect = { tab = it })
            }
        }

        // ============================================================ SCHEDULE
        if (tab == 0) {
            item(key = "next-call-hero") {
                if (nextCall != null) {
                    SurfaceCard(
                        padding = PaddingValues(16.dp),
                        borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.38f),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Overline("NEXT CALL", color = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.weight(1f))
                            Pill(
                                text = TimeFmt.relative(nextCall.triggerAt, now),
                                tint = MaterialTheme.colorScheme.primary,
                                container = MaterialTheme.colorScheme.primary.copy(alpha = 0.13f),
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(nextCall.title, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            TimeFmt.formatDateTime(nextCall.triggerAt) + (if (nextCall.subtitle.isNotBlank()) " \u00b7 ${nextCall.subtitle.take(72)}" else ""),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    SurfaceCard(padding = PaddingValues(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            IconTile(Icons.Rounded.Schedule, tint = MaterialTheme.colorScheme.onSurfaceVariant, size = 40.dp)
                            Column(Modifier.weight(1f)) {
                                Text("No calls armed", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                                Text("Add a custom call below, or turn on the autopilot in Automation.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            item(key = "schedules-header") {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                    Text("Scheduled calls", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                    Text("${sorted.size} total", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            if (sorted.isEmpty()) {
                item(key = "no-schedules") {
                    SurfaceCard(padding = PaddingValues(16.dp)) {
                        Text(
                            "Nothing scheduled yet. Set your event window in Settings \u2192 Profile & event, turn on the autopilot, or add a call below.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                items(sorted.size, key = { "sched-${sorted[it].id}" }) { index ->
                    val call = sorted[index]
                    ScheduleRow(
                        call = call,
                        now = now,
                        onToggle = { onSetScheduleEnabled(call.id, it) },
                        onDelete = { onDeleteSchedule(call.id) },
                    )
                }
            }

            val daily = schedules.firstOrNull { it.key == "daily_brief" }
            if (daily != null) {
                item(key = "daily-time") {
                    TimeOfDayField(
                        label = "Morning brief time",
                        minuteOfDay = settings.dailyBriefMinute,
                        onChange = onSetDailyBriefTime,
                        supporting = "Daily call with today's key times and focus. Toggle it with the switch above.",
                    )
                }
            }

            item(key = "add-custom") {
                GhostButton(
                    text = "Schedule a custom call",
                    onClick = { showAddCall = true },
                    modifier = Modifier.fillMaxWidth(),
                    icon = Icons.Rounded.Add,
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }

            item(key = "history-toggle") {
                SurfaceCard(
                    onClick = { historyOpen = !historyOpen },
                    padding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        IconTile(Icons.Rounded.PhoneInTalk, tint = MaterialTheme.colorScheme.onSurfaceVariant, size = 36.dp)
                        Column(Modifier.weight(1f)) {
                            Text("Call history", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                            Text(
                                if (callLogs.isEmpty()) "No calls yet" else "${callLogs.size} recent call${if (callLogs.size == 1) "" else "s"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            if (historyOpen) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
            if (historyOpen) {
                if (callLogs.isEmpty()) {
                    item(key = "no-history") {
                        SurfaceCard(padding = PaddingValues(14.dp)) {
                            Text(
                                "No calls yet. Open Automation \u2192 Test tools, tap Ring in 10s, lock your phone, and Buddy will ring you like a real call.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else {
                    items(callLogs.size.coerceAtMost(10), key = { "log-${callLogs[it].id}" }) { index ->
                        CallLogRow(callLogs[index])
                    }
                }
            }
        }

        // ============================================================ CHECKLIST
        if (tab == 1) {
            item(key = "task-progress") {
                val pct = if (tasks.isEmpty()) 0 else (doneTasks * 100) / tasks.size
                SurfaceCard(padding = PaddingValues(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        com.letscode.buddy.ui.screens.ProgressRing(
                            percent = pct,
                            size = 62.dp,
                            stroke = 6.dp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (tasks.isEmpty()) "No tasks yet" else "$doneTasks of ${tasks.size} done",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                if (openTasks.isEmpty() && tasks.isNotEmpty()) "Everything is checked off. Nice."
                                else "${openTasks.size} open \u00b7 ${tasks.count { it.source == "FIRST30" }} in your first-30 plan",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            item(key = "checklist") {
                SurfaceCard(padding = PaddingValues(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        IconTile(Icons.Rounded.AutoAwesome, tint = MaterialTheme.colorScheme.secondary, size = 38.dp)
                        Column(Modifier.weight(1f)) {
                            Text("AI action plan", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                when {
                                    activeDoc == null -> "Add a handbook and Buddy can pull out the must-do items."
                                    extracting -> "Reading \u201c${activeDoc.title.take(28)}\u201d\u2026"
                                    else -> "Scan your handbook for deadlines and must-dos."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    GhostButton(
                        text = when {
                            activeDoc == null -> "Open Library to add a handbook"
                            extracting -> "Scanning handbook\u2026"
                            tasks.any { it.source == "AI" } -> "Re-scan handbook"
                            else -> "Generate my checklist"
                        },
                        onClick = if (activeDoc == null) onOpenDocs else onGenerateChecklist,
                        modifier = Modifier.fillMaxWidth(),
                        icon = if (activeDoc == null) null else Icons.Rounded.AutoAwesome,
                        enabled = !extracting,
                        tint = MaterialTheme.colorScheme.primary,
                        container = MaterialTheme.colorScheme.primary.copy(alpha = if (activeDoc == null) 0.08f else 0.14f),
                    )
                }
            }

            if (tasks.isNotEmpty()) {
                item(key = "tasks-label") {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                        Text("Your checklist", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                        Text("${tasks.size} items", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                items(tasks.size, key = { "task-${tasks[it].id}" }) { index ->
                    TaskRow(task = tasks[index], onToggle = { onToggleTask(tasks[index]) }, onDelete = { onDeleteTask(tasks[index]) })
                }
            }

            item(key = "add-task") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BuddyTextField(
                        value = newTask,
                        onValueChange = { newTask = it.take(90) },
                        modifier = Modifier.weight(1f),
                        placeholder = "Add your own to-do\u2026",
                        shape = RoundedCornerShape(16.dp),
                    )
                    Box(
                        Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(if (newTask.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                            .clickable(enabled = newTask.isNotBlank()) {
                                onAddTask(newTask, "")
                                newTask = ""
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.Add,
                            contentDescription = "Add task",
                            tint = if (newTask.isNotBlank()) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // ============================================================ AUTOMATION
        if (tab == 2) {
            item(key = "autopilot") {
                SurfaceCard(
                    padding = PaddingValues(15.dp),
                    borderColor = if (autoPlan) MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.28f),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        IconTile(Icons.Rounded.AutoAwesome, tint = MaterialTheme.colorScheme.secondary, size = 40.dp)
                        Column(Modifier.weight(1f)) {
                            Text("Hackathon autopilot", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                if (autoPlan) "$plannedAhead planned \u00b7 official checkpoints, meals, breaks"
                                else "Off \u00b7 no automatic checkpoints, meals or breaks",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = autoPlan,
                            onCheckedChange = onSetAutoPlan,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                checkedTrackColor = MaterialTheme.colorScheme.primary,
                                uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                                uncheckedBorderColor = MaterialTheme.colorScheme.outline,
                            ),
                        )
                    }
                    if (autoPlan) {
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "Checkpoint 1 \u00b7 freeze features \u00b7 halfway \u00b7 final hour",
                                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.1.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "Rebuild plan",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable(onClick = onRebuildPlan)
                                    .padding(horizontal = 9.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
            }

            item(key = "quiet-hours") {
                QuietHoursCard(settings = settings, onSetQuietHours = onSetQuietHours)
            }

            item(key = "calendar-export") {
                GhostButton(
                    text = "Export schedule to calendar (.ics)",
                    onClick = { com.letscode.buddy.ui.ShareUtils.exportCalendar(context, settings, schedules) },
                    modifier = Modifier.fillMaxWidth(),
                    tint = MaterialTheme.colorScheme.primary,
                    icon = Icons.Rounded.Schedule,
                )
            }

            item(key = "test-tools") {
                SurfaceCard(padding = PaddingValues(15.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        IconTile(Icons.Rounded.PhoneInTalk, tint = MaterialTheme.colorScheme.tertiary, size = 38.dp)
                        Column(Modifier.weight(1f)) {
                            Text("Test tools", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                            Text("Preview how Buddy rings you. Hidden from Home to keep it calm.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PrimaryButton("Ring in 10s", onRingSoon, Modifier.weight(1f), icon = Icons.Rounded.Alarm)
                        GhostButton("Preview call", { onPreviewCall(CallReason.EVENT_START) }, Modifier.weight(1f), icon = Icons.Rounded.PhoneInTalk, tint = MaterialTheme.colorScheme.onSurface)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Saving profile changes or rebuilding the plan re-arms calls automatically.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // ============================================================ RELIABILITY
        if (tab == 3) {
            item(key = "permissions") {
                PermissionsCard(onOpenSettings = onOpenSettings)
            }
        }
    }

    if (showAddCall) {
        AddCallDialog(
            onDismiss = { showAddCall = false },
            onConfirm = { title, note, at ->
                onAddCustomCall(title, note, at)
                showAddCall = false
            },
        )
    }
}

@Composable
private fun TaskRow(task: TaskEntity, onToggle: () -> Unit, onDelete: () -> Unit) {
    SurfaceCard(padding = PaddingValues(start = 12.dp, end = 8.dp, top = 10.dp, bottom = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                Modifier.size(38.dp).clip(CircleShape).clickable(onClick = onToggle),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (task.done) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = if (task.done) "Mark as not done" else "Mark as done",
                    tint = if (task.done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp),
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = task.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (task.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    textDecoration = if (task.done) TextDecoration.LineThrough else null,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (task.detail.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        task.detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (task.source == "AI") {
                    Spacer(Modifier.height(4.dp))
                    Pill(
                        text = "EXTRACTED BY BUDDY",
                        tint = MaterialTheme.colorScheme.secondary,
                        container = MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp, letterSpacing = 0.6.sp),
                    )
                }
            }
            CircleIconButton(
                icon = Icons.Rounded.Close,
                contentDescription = "Delete task",
                onClick = onDelete,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                container = Color.Transparent,
                size = 36.dp,
            )
        }
    }
}

@Composable
private fun ScheduleRow(
    call: ScheduledCallEntity,
    now: Long,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    val reason = CallReason.fromKey(call.reason)
    val tint = when (reason) {
        CallReason.EVENT_START -> MaterialTheme.colorScheme.primary
        CallReason.DEADLINE_6H, CallReason.DEADLINE_2H -> MaterialTheme.colorScheme.secondary
        CallReason.DEADLINE_30M -> MaterialTheme.colorScheme.error
        CallReason.DAILY_BRIEF -> MaterialTheme.colorScheme.tertiary
        CallReason.CLOUD_MESSAGE -> MaterialTheme.colorScheme.tertiary
        CallReason.BREAK, CallReason.MEAL -> MaterialTheme.colorScheme.tertiary
        CallReason.FOCUS -> MaterialTheme.colorScheme.primary
        CallReason.AGENT, CallReason.MILESTONE -> MaterialTheme.colorScheme.secondary
        else -> MaterialTheme.colorScheme.secondary
    }
    val icon = when (reason) {
        CallReason.EVENT_START -> Icons.Rounded.PhoneInTalk
        CallReason.DEADLINE_6H, CallReason.DEADLINE_2H -> Icons.Rounded.Snooze
        CallReason.DEADLINE_30M -> Icons.Rounded.Alarm
        CallReason.DAILY_BRIEF -> Icons.Rounded.Schedule
        CallReason.TEST -> Icons.Rounded.Alarm
        CallReason.CLOUD_MESSAGE -> Icons.Rounded.Notifications
        CallReason.AGENT -> Icons.Rounded.Notifications
        CallReason.BREAK, CallReason.MEAL -> Icons.Rounded.Schedule
        CallReason.FOCUS -> Icons.Rounded.AutoAwesome
        CallReason.MILESTONE -> Icons.Rounded.Alarm
        else -> Icons.Rounded.PhoneInTalk
    }
    val upcoming = call.triggerAt > now
    val past = !call.repeatDaily && !upcoming && !call.isTest

    SurfaceCard(
        padding = PaddingValues(14.dp),
        borderColor = if (call.enabled && !past) tint.copy(alpha = 0.4f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconTile(icon, tint = if (past) MaterialTheme.colorScheme.onSurfaceVariant else tint, size = 42.dp)
            Column(Modifier.weight(1f)) {
                Text(
                    call.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (past) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    when {
                        call.isTest -> "One-shot test · ${TimeFmt.relative(call.triggerAt, now)}"
                        call.repeatDaily -> "${TimeFmt.formatClock(call.triggerAt)} daily · next ${TimeFmt.relative(call.triggerAt, now)}"
                        past -> "Passed · ${TimeFmt.formatDateTime(call.triggerAt)}"
                        else -> "${TimeFmt.formatDateTime(call.triggerAt)} · ${TimeFmt.relative(call.triggerAt, now)}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            when {
                call.isTest || past || reason == CallReason.CUSTOM || reason == CallReason.AGENT ||
                    reason == CallReason.CLOUD_CALL || reason == CallReason.CLOUD_MESSAGE -> CircleIconButton(
                    icon = Icons.Rounded.Delete,
                    contentDescription = "Delete call",
                    onClick = onDelete,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    container = Color.Transparent,
                    size = 38.dp,
                )

                else -> Switch(
                    checked = call.enabled,
                    onCheckedChange = onToggle,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                        checkedTrackColor = MaterialTheme.colorScheme.primary,
                        uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                        uncheckedBorderColor = MaterialTheme.colorScheme.outline,
                    ),
                )
            }
        }
    }
}

@Composable
private fun PermissionsCard(onOpenSettings: () -> Unit) {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) tick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val notifOk = remember(tick) { PermissionChecks.canPostNotifications(context) }
    val fullScreenOk = remember(tick) { PermissionChecks.canUseFullScreenIntent(context) }
    val exactOk = remember(tick) { PermissionChecks.canScheduleExact(context) }
    val micOk = remember(tick) { PermissionChecks.canRecordAudio(context) }
    val batteryOk = remember(tick) { PermissionChecks.isIgnoringBatteryOptimizations(context) }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }

    fun openSystem(intent: Intent) {
        val ok = runCatching { context.startActivity(intent) }.isSuccess
        if (!ok) onOpenSettings()
    }

    SurfaceCard(padding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            IconTile(Icons.Rounded.Shield, tint = MaterialTheme.colorScheme.tertiary, size = 38.dp)
            Column(Modifier.weight(1f)) {
                Overline("Reliability check", color = MaterialTheme.colorScheme.tertiary)
                Text("Make sure Buddy can reach you", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            }
        }
        Spacer(Modifier.height(12.dp))
        PermissionRow(
            icon = Icons.Rounded.Notifications,
            title = "Notifications",
            body = "Shows the incoming-call notification and reminders.",
            ok = notifOk,
            actionLabel = "Allow",
            onAction = { notifLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS) },
        )
        PermissionRow(
            icon = Icons.Rounded.PhoneInTalk,
            title = "Full-screen call alerts",
            body = if (Build.VERSION.SDK_INT >= 34) "Lets the call screen take over while your phone is locked." else "Handled automatically on this Android version.",
            ok = fullScreenOk,
            actionLabel = "Open",
            onAction = {
                if (Build.VERSION.SDK_INT >= 34) {
                    openSystem(
                        Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).setData(Uri.parse("package:${context.packageName}")),
                    )
                } else {
                    openSystem(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).setData(Uri.parse("package:${context.packageName}")))
                }
            },
        )
        PermissionRow(
            icon = Icons.Rounded.Alarm,
            title = "Exact alarms",
            body = if (Build.VERSION.SDK_INT >= 31) "Rings at the exact kickoff and deadline moment, even in Doze." else "Exact timing is granted automatically on this Android version.",
            ok = exactOk,
            actionLabel = "Allow",
            onAction = {
                if (Build.VERSION.SDK_INT >= 31) {
                    openSystem(
                        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).setData(Uri.parse("package:${context.packageName}")),
                    )
                } else {
                    openSystem(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).setData(Uri.parse("package:${context.packageName}")))
                }
            },
        )
        PermissionRow(
            icon = Icons.Rounded.BatterySaver,
            title = "Unrestricted battery",
            body = "Stops Android and phone makers from sleeping Buddy's alert link. Keep \u201cStay reachable when closed\u201d on too.",
            ok = batteryOk,
            actionLabel = "Allow",
            onAction = {
                openSystem(
                    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).setData(Uri.parse("package:${context.packageName}")),
                )
            },
        )
        PermissionRow(
            icon = Icons.Rounded.Mic,
            title = "Microphone",
            body = "Powers hands-free voice questions during a call. Typing always works too.",
            ok = micOk,
            actionLabel = "Allow",
            onAction = { micLauncher.launch(android.Manifest.permission.RECORD_AUDIO) },
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "If a call doesn't pop up over your lock screen, Buddy still posts a high-priority notification you can tap to answer.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PermissionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    body: String,
    ok: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icon, null, tint = if (ok) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (ok) {
            Pill(
                text = "READY",
                icon = Icons.Rounded.CheckCircle,
                tint = MaterialTheme.colorScheme.tertiary,
                container = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f),
            )
        } else {
            Box(
                Modifier
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
                    .clickable(onClick = onAction)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(
                    actionLabel,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun CallLogRow(log: CallLogEntity) {
    val missed = log.durationSec == 0
    val reason = CallReason.fromKey(log.reason)
    val tint = when {
        missed -> MaterialTheme.colorScheme.error
        reason == CallReason.TEST -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.primary
    }
    SurfaceCard(padding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconTile(
                icon = if (missed) Icons.Rounded.PhoneMissed else Icons.Rounded.PhoneInTalk,
                tint = tint,
                size = 40.dp,
            )
            Column(Modifier.weight(1f)) {
                Text(log.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                Text(
                    "${TimeFmt.formatDateTime(log.startedAt)} · ${if (missed) "no answer" else TimeFmt.duration(log.durationSec)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (log.transcript.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        log.transcript.replace("\n", " · ").take(150),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun AddCallDialog(onDismiss: () -> Unit, onConfirm: (String, String, Long) -> Unit) {
    var title by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var at by remember { mutableLongStateOf(System.currentTimeMillis() + 60 * 60 * 1000L) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(28.dp),
        title = { Text("Schedule a call", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Buddy rings at the time you pick and briefs you on what you wrote below — out loud, on-device.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                BuddyTextField(
                    value = title,
                    onValueChange = { title = it.take(48) },
                    placeholder = "What's the call about?",
                    modifier = Modifier.fillMaxWidth(),
                )
                BuddyTextField(
                    value = note,
                    onValueChange = { note = it.take(160) },
                    placeholder = "Optional note for Buddy (e.g. push final build to GitHub)",
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = false,
                    minLines = 2,
                    maxLines = 4,
                    textStyle = MaterialTheme.typography.bodyMedium,
                )
                DateTimeField(
                    label = "When should Buddy ring?",
                    valueMillis = at,
                    onChange = { at = it },
                    supporting = TimeFmt.relative(at),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = title.isNotBlank() && at > System.currentTimeMillis() + 5_000,
                onClick = { onConfirm(title, note, at) },
            ) {
                Text("Schedule call", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        },
    )
}

@Composable
private fun QuietHoursCard(
    settings: AppSettings,
    onSetQuietHours: (Boolean, Int, Int) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val quietNow = com.letscode.buddy.core.QuietHours.inWindow(
        System.currentTimeMillis(), settings.quietStartMinute, settings.quietEndMinute,
        com.letscode.buddy.core.TimeZones.zoneFor(settings.timezoneId),
    )
    SurfaceCard(
        onClick = { if (settings.quietHoursEnabled) expanded = !expanded },
        padding = PaddingValues(horizontal = 15.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconTile(Icons.Rounded.Snooze, tint = MaterialTheme.colorScheme.tertiary, size = 40.dp)
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text("Quiet hours", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                    if (settings.quietHoursEnabled && quietNow) {
                        Pill("QUIET NOW", tint = MaterialTheme.colorScheme.tertiary, container = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f))
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    if (settings.quietHoursEnabled) "${com.letscode.buddy.core.QuietHours.formatMinute(settings.quietStartMinute)} – ${com.letscode.buddy.core.QuietHours.formatMinute(settings.quietEndMinute)} · deadlines & checkpoints still ring"
                    else "Off · all calls and reminders can ring",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = settings.quietHoursEnabled,
                onCheckedChange = { onSetQuietHours(it, settings.quietStartMinute, settings.quietEndMinute) },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                    checkedTrackColor = MaterialTheme.colorScheme.primary,
                    uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                    uncheckedBorderColor = MaterialTheme.colorScheme.outline,
                ),
            )
        }
        if (expanded && settings.quietHoursEnabled) {
            Spacer(Modifier.height(10.dp))
            Text(
                "Suppresses breaks, meals, focus reminders, custom reminders and organizer messages during these hours. Kickoff, deadline warnings, official checkpoints, organizer calls and test calls always ring.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            TimeOfDayField(
                label = "Quiet from",
                minuteOfDay = settings.quietStartMinute,
                onChange = { onSetQuietHours(true, it, settings.quietEndMinute) },
                supporting = "Calls pause from ${com.letscode.buddy.core.QuietHours.formatMinute(settings.quietStartMinute)}.",
            )
            Spacer(Modifier.height(4.dp))
            TimeOfDayField(
                label = "Quiet until",
                minuteOfDay = settings.quietEndMinute,
                onChange = { onSetQuietHours(true, settings.quietStartMinute, it) },
                supporting = "Calls resume at ${com.letscode.buddy.core.QuietHours.formatMinute(settings.quietEndMinute)}. Uses your chosen time zone.",
            )
        }
    }
}

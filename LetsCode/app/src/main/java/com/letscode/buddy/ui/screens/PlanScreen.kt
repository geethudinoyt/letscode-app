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
    var showAddCall by remember { mutableStateOf(false) }
    var newTask by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // ------------------------------------------------------------ header
        item(key = "header") {
            Column {
                Overline("Plan", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                Text("Stay ahead of the clock", style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.onBackground)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Turn your handbook into a checklist and decide exactly when Buddy should ring you. Official HACKNITE times are UTC; wall-clock calls use ${com.letscode.buddy.core.TimeZones.label(com.letscode.buddy.core.TimeZones.zoneFor(settings.timezoneId))} \u2014 change it in Settings \u2192 Time zone.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                GhostButton(
                    text = "Export schedule to calendar (.ics)",
                    onClick = { com.letscode.buddy.ui.ShareUtils.exportCalendar(context, settings, schedules) },
                    modifier = Modifier.fillMaxWidth(),
                    tint = MaterialTheme.colorScheme.primary,
                    icon = Icons.Rounded.Schedule,
                )
            }
        }

        // ------------------------------------------------------------ hackathon autopilot
        item(key = "autopilot") {
            val plannedAhead = schedules.count { it.key.startsWith(HackathonPlanSync.KEY_PREFIX) && it.enabled && it.triggerAt > now }
            SurfaceCard(
                padding = PaddingValues(16.dp),
                borderColor = MaterialTheme.colorScheme.secondary.copy(alpha = if (autoPlan) 0.5f else 0.35f),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    IconTile(Icons.Rounded.AutoAwesome, tint = MaterialTheme.colorScheme.secondary, size = 44.dp)
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Hackathon autopilot", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                            Pill(
                                text = if (autoPlan) "ON" else "OFF",
                                tint = if (autoPlan) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                                container = if (autoPlan) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant,
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "Auto-schedules stretch breaks, meals, hydration and official HACKNITE checkpoint calls (Checkpoint 1, freeze features, halfway support pass, final hour) across your event.",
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
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "$plannedAhead planned call${if (plannedAhead == 1) "" else "s"} ahead",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            "Rebuild plan",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable(onClick = onRebuildPlan)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }

        // ------------------------------------------------------------ quiet hours
        item(key = "quiet-hours") {
            QuietHoursCard(settings = settings, onSetQuietHours = onSetQuietHours)
        }

        // ------------------------------------------------------------ AI checklist
        item(key = "checklist") {
            SurfaceCard(padding = PaddingValues(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    IconTile(Icons.Rounded.AutoAwesome, tint = MaterialTheme.colorScheme.secondary, size = 44.dp)
                    Column(Modifier.weight(1f)) {
                        Text("AI action plan", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            when {
                                activeDoc == null -> "Load a handbook and Buddy will pull out the must-do items in order."
                                extracting -> "Buddy is reading “${activeDoc.title.take(30)}” and extracting action items…"
                                else -> "Buddy scans “${activeDoc.title.take(34)}” and extracts deadlines and must-dos."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                PrimaryButton(
                    text = when {
                        activeDoc == null -> "Open Library to add a handbook"
                        extracting -> "Scanning handbook…"
                        tasks.any { it.source == "AI" } -> "Re-scan handbook"
                        else -> "Generate my checklist"
                    },
                    onClick = if (activeDoc == null) onOpenDocs else onGenerateChecklist,
                    modifier = Modifier.fillMaxWidth(),
                    icon = if (activeDoc == null) null else Icons.Rounded.AutoAwesome,
                    loading = extracting,
                    enabled = !extracting,
                    container = if (tasks.any { it.source == "AI" }) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                    contentColor = if (tasks.any { it.source == "AI" }) Color(0xFF140C3A) else MaterialTheme.colorScheme.onPrimary,
                )
            }
        }

        if (tasks.isNotEmpty()) {
            item(key = "task-progress") {
                val done = tasks.count { it.done }
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("$done of ${tasks.size} done", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                        Spacer(Modifier.weight(1f))
                        Text(
                            "${((done.toFloat() / tasks.size) * 100).toInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { done.toFloat() / tasks.size },
                        modifier = Modifier.fillMaxWidth().height(7.dp).clip(CircleShape),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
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
                    placeholder = "Add your own to-do…",
                    shape = RoundedCornerShape(18.dp),
                )
                Box(
                    Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .clickable(enabled = newTask.isNotBlank()) {
                            onAddTask(newTask, "")
                            newTask = ""
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    IconTile(Icons.Rounded.Add, tint = MaterialTheme.colorScheme.primary, size = 46.dp)
                }
            }
        }

        // ------------------------------------------------------------ scheduled calls
        item(key = "schedules-header") {
            Column(Modifier.padding(top = 8.dp)) {
                SectionHeader(title = "Scheduled calls", overline = "Buddy rings you")
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton(
                        text = "Ring in 10s",
                        onClick = onRingSoon,
                        modifier = Modifier.weight(1f),
                        icon = Icons.Rounded.Alarm,
                    )
                    GhostButton(
                        text = "Preview call",
                        onClick = { onPreviewCall(CallReason.EVENT_START) },
                        modifier = Modifier.weight(1f),
                        icon = Icons.Rounded.PhoneInTalk,
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }

        val sorted = schedules.sortedWith(compareBy<ScheduledCallEntity> { it.isTest }.thenBy { it.triggerAt })
        if (sorted.isEmpty()) {
            item(key = "no-schedules") {
                SurfaceCard(padding = PaddingValues(16.dp)) {
                    Text(
                        "No calls scheduled yet. Set your event times in Settings → Profile, or add a custom call below.",
                        style = MaterialTheme.typography.bodyMedium,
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

        // ------------------------------------------------------------ permissions
        item(key = "permissions") {
            PermissionsCard(onOpenSettings = onOpenSettings)
        }

        // ------------------------------------------------------------ call history
        item(key = "history-header") {
            Column(Modifier.padding(top = 6.dp)) {
                SectionHeader(title = "Call history", overline = "Recent calls")
            }
        }
        if (callLogs.isEmpty()) {
            item(key = "no-history") {
                SurfaceCard(padding = PaddingValues(16.dp)) {
                    Text(
                        "No calls yet. Tap “Ring in 10s”, lock your phone, and Buddy will ring you like a real call.",
                        style = MaterialTheme.typography.bodyMedium,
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

    if (showAddCall) {
        AddCallDialog(
            onDismiss = { showAddCall = false },
            onConfirm = { title, note, at ->
                showAddCall = false
                onAddCustomCall(title, note, at)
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
    val quietNow = com.letscode.buddy.core.QuietHours.inWindow(
        System.currentTimeMillis(), settings.quietStartMinute, settings.quietEndMinute,
        com.letscode.buddy.core.TimeZones.zoneFor(settings.timezoneId),
    )
    SurfaceCard(padding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconTile(Icons.Rounded.Snooze, tint = MaterialTheme.colorScheme.tertiary, size = 42.dp)
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Quiet hours", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    if (settings.quietHoursEnabled && quietNow) {
                        Pill("QUIET NOW", tint = MaterialTheme.colorScheme.tertiary, container = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f))
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    "No stretch breaks, meals, focus reminders, custom reminders or organizer messages buzz you during these hours. Kickoff, deadline warnings, official checkpoints, organizer calls and test calls always ring.",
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
        if (settings.quietHoursEnabled) {
            Spacer(Modifier.height(8.dp))
            TimeOfDayField(
                label = "Quiet from",
                minuteOfDay = settings.quietStartMinute,
                onChange = { onSetQuietHours(true, it, settings.quietEndMinute) },
                supporting = "Non-urgent calls paused from ${com.letscode.buddy.core.QuietHours.formatMinute(settings.quietStartMinute)}.",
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

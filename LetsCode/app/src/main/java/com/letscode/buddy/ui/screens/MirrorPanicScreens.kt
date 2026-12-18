package com.letscode.buddy.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.letscode.buddy.core.CoachLogic
import com.letscode.buddy.core.HackNiteEvent
import com.letscode.buddy.core.SubmissionPack
import com.letscode.buddy.ui.AppViewModel
import com.letscode.buddy.ui.HqRoutes
import com.letscode.buddy.ui.components.BuddyTextField
import com.letscode.buddy.ui.components.GhostButton
import com.letscode.buddy.ui.components.Pill
import com.letscode.buddy.ui.components.PrimaryButton
import com.letscode.buddy.ui.components.SurfaceCard
import com.letscode.buddy.ui.theme.JetBrainsMono
import kotlinx.coroutines.delay

/** Progress mirror: judge-loved evidence from the participant's own checklist and submission pack. */
@Composable
fun ProgressMirrorScreen(
    appVm: AppViewModel,
    onBack: () -> Unit,
    onOpenPitch: () -> Unit = {},
    onOpenSubmission: () -> Unit = {},
) {
    val settings by appVm.settings.collectAsStateWithLifecycle()
    val tasks by appVm.tasks.collectAsStateWithLifecycle()
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(15_000)
            value = System.currentTimeMillis()
        }
    }
    val mirror = CoachLogic.progressMirror(settings, tasks, now)
    val hours = availableBuildMs(settings.startAt, settings.deadlineAt, now) / 3_600_000.0
    var notes by rememberSaveable { mutableStateOf(settings.projectNotes) }
    var savedTick by rememberSaveable { mutableStateOf(false) }

    CoachScaffold(title = "Progress mirror", overline = "HACKATHON HQ · CONFIDENCE", onBack = onBack) {
        CoachHint("The low point around halfway is normal. This mirror only uses real evidence: your checked tasks, what you say works and your submission pack. No invented progress.")
        SurfaceCard(padding = PaddingValues(16.dp), borderColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (mirror.percentile >= 56) "You're further than you think" else "Here's your honest start",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Pill("${mirror.percentile}% judge-ready", tint = MaterialTheme.colorScheme.tertiary, container = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f))
            }
            Spacer(Modifier.height(8.dp))
            mirror.headlines.forEach { line ->
                Text("\u2022 $line", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(2.dp))
            }
            if (settings.deadlineAt > now) {
                Spacer(Modifier.height(4.dp))
                Text("Effective time left: ${CoachLogic.fmtHours(hours)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(8.dp))
            Text(mirror.nudge, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(10.dp))
            SurfaceCard(padding = PaddingValues(12.dp), color = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f), borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)) {
                Text("NEXT TINY STEP", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(3.dp))
                Text(mirror.nextAction, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            }
        }

        Text("What a judge will love (from your proof)", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        SurfaceCard(padding = PaddingValues(16.dp)) {
            mirror.rubric.forEachIndexed { i, r ->
                if (i > 0) Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        imageVector = if (r.ready) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                        contentDescription = if (r.ready) "Evidence found" else "No evidence yet",
                        tint = if (r.ready) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        "${r.label} — ${r.proof}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }

        Text("What works right now", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        CoachHint("Write one honest line per working feature or proof (e.g. “agent imports 3 receipts and outputs a sorted table”). This feeds the mirror, pitch coach and README.")
        SurfaceCard(padding = PaddingValues(16.dp)) {
            BuddyTextField(
                value = notes,
                onValueChange = {
                    notes = it.take(1500)
                    savedTick = false
                },
                modifier = Modifier.fillMaxWidth(),
                placeholder = "What already works? Be specific and honest…",
                singleLine = false,
                minLines = 3,
                maxLines = 8,
                textStyle = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (savedTick) {
                    Text("Saved \u2713", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.tertiary, modifier = Modifier.weight(1f))
                } else {
                    Spacer(Modifier.weight(1f))
                }
                GhostButton(
                    text = "Save progress",
                    onClick = {
                        appVm.updateProjectNotes(notes)
                        savedTick = true
                    },
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        val doneTasks = tasks.filter { it.done }
        val open = tasks.filter { !it.done }
        SurfaceCard(padding = PaddingValues(16.dp)) {
            Text("Milestones & checklist", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(4.dp))
            CoachHint("${doneTasks.size} completed · ${open.size} open")
            if (doneTasks.isEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text("Nothing checked off yet — that's fine. Tick the smallest item in Plan, or add one line above under “What works right now”.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Spacer(Modifier.height(6.dp))
                doneTasks.take(6).forEach { t ->
                    Text("\u2713 ${t.title}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
                    Spacer(Modifier.height(2.dp))
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GhostButton("Submission Pack", onOpenSubmission, Modifier.weight(1f), tint = MaterialTheme.colorScheme.onSurface)
            PrimaryButton("Open pitch coach", onOpenPitch, Modifier.weight(1f))
        }
    }
}

/** Submission panic mode: final two hours — missing checks + exactly what to do in the next 15 minutes. */
@Composable
fun PanicModeScreen(
    appVm: AppViewModel,
    onBack: () -> Unit,
    onNavigate: (String) -> Unit,
) {
    val settings by appVm.settings.collectAsStateWithLifecycle()
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(1_000)
            value = System.currentTimeMillis()
        }
    }
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val report = SubmissionPack.evaluate(settings)
    val left = HackNiteEvent.remainingMs(now, settings.deadlineAt)
    val steps = CoachLogic.panicNext15(settings, report, now)
    val activePanic = HackNiteEvent.inPanicWindow(now, settings.deadlineAt)
    val afterDeadline = settings.deadlineAt in 1..now

    CoachScaffold(title = "Submission panic mode", overline = "HACKATHON HQ · FINAL STRETCH", onBack = onBack) {
        SurfaceCard(
            padding = PaddingValues(16.dp),
            borderColor = (if (activePanic) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline).copy(alpha = 0.6f),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    when {
                        afterDeadline -> "SUBMISSION CLOSED"
                        activePanic -> "FINAL ${CoachLogic.fmtSpan(left).uppercase()} \u00b7 STOP BUILDING"
                        else -> "PANIC MODE STANDBY"
                    },
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
                    color = if (activePanic || afterDeadline) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                Pill(
                    text = "${report.ready}/${report.total} READY",
                    tint = if (report.allReady) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error,
                    container = (if (report.allReady) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error).copy(alpha = 0.14f),
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                when {
                    afterDeadline -> "The form window has closed."
                    report.allReady -> "All checks ready. Submit the official form now."
                    activePanic -> "${report.missing.size} check${if (report.missing.size == 1) "" else "s"} missing. Do only what is on this page."
                    else -> "Nothing to panic about yet — this is your rehearsal checklist."
                },
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                when {
                    afterDeadline -> "Keep your repo, demo and build note as a portfolio piece."
                    activePanic -> "No new features. No redesign. Submit an early entry, then improve it only if there is time."
                    else -> "Panic mode switches on automatically in the final 2 hours. Until then, use the Submission Pack to keep checks green."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (settings.deadlineAt > now) {
                Spacer(Modifier.height(8.dp))
                Text(
                    CoachLogic.fmtSpan(left) + " left",
                    style = MaterialTheme.typography.displaySmall.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold, fontSize = 34.sp),
                    color = if (activePanic) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        if (report.missing.isNotEmpty()) {
            Text("What's missing", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            SurfaceCard(padding = PaddingValues(16.dp)) {
                report.missing.forEachIndexed { i, c ->
                    if (i > 0) Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.RadioButtonUnchecked, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                        Text("${c.label} — ${c.hint}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        } else {
            SurfaceCard(padding = PaddingValues(16.dp), borderColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(20.dp))
                    Text("Every submission check is green. Copy the pack, open the official form and submit.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }

        Text("Do this next (15 minutes)", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        SurfaceCard(padding = PaddingValues(16.dp)) {
            steps.forEachIndexed { i, step ->
                if (i > 0) Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SurfaceCard(
                        padding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                    ) {
                        Text("${step.minutes}m", style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.error)
                    }
                    Text(step.text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                }
            }
        }

        PrimaryButton(
            text = "Open Submission Pack · fix missing checks",
            onClick = { onNavigate(HqRoutes.SUBMISSION) },
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GhostButton(
                text = "2-min README",
                onClick = { onNavigate(HqRoutes.README) },
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.Description,
                tint = MaterialTheme.colorScheme.onSurface,
            )
            GhostButton(
                text = "Copy checklist",
                onClick = {
                    val text = buildString {
                        appendLine("SUBMISSION — ${CoachLogic.fmtSpan(left)} left · ${report.ready}/${report.total} ready")
                        if (report.missing.isNotEmpty()) {
                            appendLine()
                            appendLine("MISSING:")
                            report.missing.forEach { appendLine("- ${it.label}: ${it.hint}") }
                        }
                        appendLine()
                        appendLine("NEXT 15 MINUTES:")
                        steps.forEach { appendLine("- ${it.minutes} min: ${it.text}") }
                    }
                    clipboard.setText(AnnotatedString(text))
                    android.widget.Toast.makeText(context, "Copied panic checklist", android.widget.Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.AutoAwesome,
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
        GhostButton(
            text = "Recheck my progress mirror",
            onClick = { onNavigate(HqRoutes.PROGRESS) },
            modifier = Modifier.fillMaxWidth(),
            icon = Icons.Rounded.Refresh,
            tint = MaterialTheme.colorScheme.onSurface,
        )
        CoachHint("Official submission: repository link, demo link and short build note through the HACKNITE submission form before Sunday 20 Dec 2026, 20:00 UTC. The form timestamp is the official record.")
    }
}

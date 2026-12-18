package com.letscode.buddy.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.style.TextOverflow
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
import com.letscode.buddy.ui.components.IconTile
import com.letscode.buddy.ui.components.Pill
import com.letscode.buddy.ui.components.PrimaryButton
import com.letscode.buddy.ui.components.SurfaceCard
import com.letscode.buddy.ui.theme.JetBrainsMono
import kotlinx.coroutines.delay

/** Progress mirror (UI 2.0): ring + evidence tiles from the participant's real checklist and pack. */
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
    val tint = if (mirror.percentile >= 56) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary

    CoachScaffold(title = "Progress mirror", overline = "Hackathon HQ \u00b7 Confidence", onBack = onBack) {
        CoachHint("The low point around halfway is normal. This mirror only reflects evidence: checked tasks, what you say works and your submission pack.")
        SurfaceCard(
            padding = PaddingValues(18.dp),
            borderColor = tint.copy(alpha = 0.4f),
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                ProgressRing(
                    percent = mirror.percentile,
                    size = 88.dp,
                    stroke = 8.dp,
                    color = tint,
                    label = "judge-ready",
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        if (mirror.percentile >= 56) "You're further than you think" else "Here's your honest start",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        "${mirror.rubric.count { it.ready }} of 4 judge criteria have proof" +
                            if (settings.deadlineAt > now) " \u00b7 ${CoachLogic.fmtHours(hours)} left" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (settings.deadlineAt in 1..now) {
                        Spacer(Modifier.height(4.dp))
                        Pill("EVENT WINDOW CLOSED", tint = MaterialTheme.colorScheme.onSurfaceVariant, container = MaterialTheme.colorScheme.surfaceVariant)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(mirror.nudge, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(12.dp))
            SurfaceCard(
                padding = PaddingValues(12.dp),
                shape = RoundedCornerShape(15.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.09f),
                borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
            ) {
                Text("NEXT TINY STEP", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp), color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(4.dp))
                Text(mirror.nextAction, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            }
        }

        // ------------------------------------------------------------ rubric 2 x 2
        Text("What a judge will love", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            mirror.rubric.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { r ->
                        val readyTint = MaterialTheme.colorScheme.tertiary
                        SurfaceCard(
                            modifier = Modifier.weight(1f),
                            padding = PaddingValues(13.dp),
                            shape = RoundedCornerShape(19.dp),
                            borderColor = if (r.ready) readyTint.copy(alpha = 0.32f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(
                                    imageVector = if (r.ready) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                    contentDescription = if (r.ready) "Evidence found" else "No evidence yet",
                                    tint = if (r.ready) readyTint else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    r.label,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontSize = 13.5.sp),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                r.proof,
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp, lineHeight = 17.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        // ------------------------------------------------------------ what works
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("What works right now", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
            if (savedTick) {
                Text("Saved \u2713", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.tertiary)
            }
        }
        SurfaceCard(padding = PaddingValues(15.dp)) {
            BuddyTextField(
                value = notes,
                onValueChange = {
                    notes = it.take(1500)
                    savedTick = false
                },
                modifier = Modifier.fillMaxWidth(),
                placeholder = "One honest line per working feature or proof\u2026",
                singleLine = false,
                minLines = 3,
                maxLines = 8,
                textStyle = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CoachHint("Feeds the mirror, pitch coach and README.")
                Spacer(Modifier.weight(1f))
                GhostButton(
                    text = "Save progress",
                    onClick = {
                        appVm.updateProjectNotes(notes)
                        savedTick = true
                    },
                    tint = MaterialTheme.colorScheme.primary,
                    container = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                )
            }
        }

        // ------------------------------------------------------------ completed milestones
        val doneTasks = tasks.filter { it.done }
        val open = tasks.filter { !it.done }
        SurfaceCard(padding = PaddingValues(15.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Milestones & checklist", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Pill("${doneTasks.size} done \u00b7 ${open.size} open", tint = MaterialTheme.colorScheme.onSurfaceVariant, container = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
            }
            Spacer(Modifier.height(8.dp))
            if (doneTasks.isEmpty()) {
                CoachHint("Nothing checked off yet \u2014 that's fine. Tick the smallest item in Plan, or add one line above under \u201cWhat works right now\u201d.")
            } else {
                doneTasks.take(4).forEach { t ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(15.dp))
                        Text(t.title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.height(3.dp))
                }
                if (doneTasks.size > 4) {
                    Text("+${doneTasks.size - 4} more completed", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GhostButton("Submission Pack", onOpenSubmission, Modifier.weight(1f), tint = MaterialTheme.colorScheme.onSurface)
            PrimaryButton("Open pitch coach", onOpenPitch, Modifier.weight(1f), icon = Icons.Rounded.AutoAwesome)
        }
    }
}

/** Submission panic mode (UI 2.0): ring + countdown, compact missing checks, next-15 plan, primary CTA first. */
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
    val tint = if (report.allReady) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error

    CoachScaffold(title = "Panic mode", overline = "Hackathon HQ \u00b7 Final stretch", onBack = onBack) {
        SurfaceCard(
            padding = PaddingValues(18.dp),
            borderColor = (if (activePanic) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline).copy(alpha = 0.6f),
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                ProgressRing(percent = report.percent, size = 86.dp, stroke = 8.dp, color = tint, label = "ready")
                Column(Modifier.weight(1f)) {
                    Text(
                        when {
                            afterDeadline -> "SUBMISSION CLOSED"
                            activePanic -> "FINAL ${CoachLogic.fmtSpan(left).uppercase()} \u00b7 STOP BUILDING"
                            else -> "PANIC MODE STANDBY"
                        },
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
                        color = if (activePanic || afterDeadline) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        when {
                            afterDeadline -> "The form window has closed."
                            report.allReady -> "All checks ready. Submit the official form now."
                            activePanic -> "${report.missing.size} check${if (report.missing.size == 1) "" else "s"} missing. Do only what is on this page."
                            else -> "Nothing to panic about yet \u2014 this is your rehearsal checklist."
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        when {
                            afterDeadline -> "Keep your repo, demo and build note as a portfolio piece."
                            activePanic -> "No new features. No redesign. Submit an early entry, then improve it only if there is time."
                            else -> "Panic mode switches on automatically in the final 2 hours. Until then, keep checks green in Submission Pack."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (settings.deadlineAt > now) {
                Spacer(Modifier.height(12.dp))
                SurfaceCard(
                    padding = PaddingValues(horizontal = 12.dp, vertical = 9.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = if (activePanic) MaterialTheme.colorScheme.error.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    borderColor = if (activePanic) MaterialTheme.colorScheme.error.copy(alpha = 0.25f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Time left", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                        Text(
                            CoachLogic.fmtSpan(left),
                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
                            color = if (activePanic) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }

        if (report.missing.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("What's missing", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                Text("${report.missing.size} left", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                report.missing.forEach { c ->
                    SurfaceCard(padding = PaddingValues(13.dp), borderColor = MaterialTheme.colorScheme.error.copy(alpha = 0.25f)) {
                        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                            Icon(Icons.Rounded.RadioButtonUnchecked, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 1.dp).size(18.dp))
                            Column(Modifier.weight(1f)) {
                                Text(c.label, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onSurface)
                                Text(c.hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        } else {
            SurfaceCard(padding = PaddingValues(15.dp), borderColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(20.dp))
                    Text("Every submission check is green. Copy the pack, open the official form and submit.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }

        PrimaryButton(
            text = "Open Submission Pack \u00b7 fix missing checks",
            onClick = { onNavigate(HqRoutes.SUBMISSION) },
            modifier = Modifier.fillMaxWidth(),
            container = if (activePanic) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            contentColor = if (activePanic) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary,
        )

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconTile(Icons.Rounded.Refresh, tint = MaterialTheme.colorScheme.onSurfaceVariant, size = 34.dp)
            Text("Do this next", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
            Text(if (left in 1..900_000) CoachLogic.fmtSpan(left) + " left" else "Next 15 minutes", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            steps.forEachIndexed { i, step ->
                SurfaceCard(padding = PaddingValues(13.dp)) {
                    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SurfaceCard(
                            padding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.error.copy(alpha = 0.13f),
                            borderColor = MaterialTheme.colorScheme.error.copy(alpha = 0.25f),
                        ) {
                            Text("${step.minutes}m", style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.error)
                        }
                        Text(step.text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                    }
                }
            }
        }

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
                        appendLine("SUBMISSION \u2014 ${CoachLogic.fmtSpan(left)} left \u00b7 ${report.ready}/${report.total} ready")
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
            text = "Recheck progress mirror",
            onClick = { onNavigate(HqRoutes.PROGRESS) },
            modifier = Modifier.fillMaxWidth(),
            icon = Icons.Rounded.Refresh,
            tint = MaterialTheme.colorScheme.onSurface,
        )
        CoachHint("Official submission: repository link, demo link and short build note via the HACKNITE form before Sunday 20 Dec 2026, 20:00 UTC. The form timestamp is the official record.")
    }
}

package com.letscode.buddy.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Architecture
import androidx.compose.material.icons.rounded.Assignment
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material.icons.rounded.TipsAndUpdates
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.letscode.buddy.core.CoachLogic
import com.letscode.buddy.core.HackNiteEvent
import com.letscode.buddy.core.SubmissionPack
import com.letscode.buddy.ui.AppViewModel
import com.letscode.buddy.ui.HqRoutes
import com.letscode.buddy.ui.components.GhostButton
import com.letscode.buddy.ui.components.Overline
import com.letscode.buddy.ui.components.Pill
import com.letscode.buddy.ui.components.PrimaryButton
import com.letscode.buddy.ui.components.SurfaceCard
import kotlinx.coroutines.delay

/**
 * Hackathon HQ: one hub for the participant survival toolkit. It reads the event clock and puts
 * the right tool first — scope before kickoff, unblock during the build, pitch near the end and
 * panic mode in the final two hours.
 */
@Composable
fun HqScreen(
    appVm: AppViewModel,
    onBack: () -> Unit,
    onNavigate: (String) -> Unit,
) {
    val settings by appVm.settings.collectAsStateWithLifecycle()
    val tasks by appVm.tasks.collectAsStateWithLifecycle()
    val schedules by appVm.schedules.collectAsStateWithLifecycle()
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(5_000)
            value = System.currentTimeMillis()
        }
    }
    BackHandler(onBack = onBack)
    val report = SubmissionPack.evaluate(settings)
    val mirror = CoachLogic.progressMirror(settings, tasks, now)
    val panic = HackNiteEvent.inPanicWindow(now, settings.deadlineAt)
    val hoursLeft = CoachLogic.hoursLeft(settings.deadlineAt, now)
    val beforeStart = settings.startAt > now
    val afterDeadline = settings.deadlineAt in 1..now
    val next = HackNiteEvent.nextMilestone(now)

    CoachScaffold(title = "Hackathon HQ", overline = "PARTICIPANT TOOLKIT", onBack = onBack) {
        // ------------------------------------------------------------ smart "now" card
        SurfaceCard(
            padding = PaddingValues(16.dp),
            borderColor = (if (panic) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary).copy(alpha = 0.45f),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    when {
                        panic -> "FINAL STRETCH"
                        afterDeadline -> "EVENT WINDOW CLOSED"
                        beforeStart -> "BEFORE KICKOFF"
                        else -> "RIGHT NOW"
                    },
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = MaterialTheme.typography.labelMedium.letterSpacing),
                    color = if (panic) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                if (!afterDeadline && settings.deadlineAt > 0) {
                    Pill(
                        text = "${CoachLogic.fmtHours(hoursLeft)} left",
                        tint = if (panic) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        container = (if (panic) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary).copy(alpha = 0.12f),
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            if (panic) {
                Text(
                    if (report.allReady) "All checks ready — submit now." else "Stop adding features. Fix ${report.missing.size} missing check${if (report.missing.size == 1) "" else "s"} and submit.",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    report.missing.take(3).joinToString(" \u00b7 ") { it.label }.ifBlank { "Open the form and submit the pack." },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                PrimaryButton(
                    text = "Open panic mode",
                    onClick = { onNavigate(HqRoutes.PANIC) },
                    modifier = Modifier.fillMaxWidth(),
                    container = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GhostButton("Submission Pack", { onNavigate(HqRoutes.SUBMISSION) }, Modifier.weight(1f), tint = MaterialTheme.colorScheme.onSurface)
                    GhostButton("Draft README", { onNavigate(HqRoutes.README) }, Modifier.weight(1f), tint = MaterialTheme.colorScheme.onSurface)
                }
            } else if (beforeStart) {
                Text("Kickoff is ${CoachLogic.fmtSpan(settings.startAt - now)} away. Walk in ready.", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Do the First 30 minutes checklist, read the plain-language event guide, and scope your idea before the clock starts.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                PrimaryButton("Scope my idea → MVP", { onNavigate(HqRoutes.MVP) }, Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GhostButton("Event guide", { onNavigate(HqRoutes.GUIDE) }, Modifier.weight(1f), tint = MaterialTheme.colorScheme.onSurface)
                    GhostButton("First 30 min", { onNavigate(HqRoutes.FIRST30) }, Modifier.weight(1f), tint = MaterialTheme.colorScheme.onSurface)
                }
            } else if (afterDeadline) {
                Text("The submission window has closed. Great effort.", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Keep your repository and build note as a portfolio piece. The progress mirror still shows what you proved.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                PrimaryButton("Open progress mirror", { onNavigate(HqRoutes.PROGRESS) }, Modifier.fillMaxWidth())
            } else {
                val elapsed = ((now - settings.startAt).coerceAtLeast(0L)).toDouble() /
                    ((settings.deadlineAt - settings.startAt).coerceAtLeast(1L)).toDouble()
                val headline = when {
                    elapsed < 0.18 -> "Checkpoint 1: make your agent finish one full task by itself."
                    elapsed < 0.42 -> "Freeze the feature list. One reliable demo path beats five half-features."
                    elapsed < 0.72 -> "Halfway mark. Post blockers, cut what cannot ship, and look at your progress mirror."
                    else -> "Final stretch. Rehearse the pitch, finish the build note, submit early."
                }
                Text(headline, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(4.dp))
                Text(
                    next?.let { "Next on the official schedule: ${it.title} · ${it.utc} (${CoachLogic.fmtSpan(it.at - now)} away)." }
                        ?: "No more official checkpoints — submit before the deadline.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                val primaryRoute = when {
                    elapsed < 0.18 -> HqRoutes.MVP
                    elapsed < 0.42 -> HqRoutes.PROGRESS
                    elapsed < 0.72 -> HqRoutes.STUCK
                    else -> HqRoutes.PITCH
                }
                val primaryLabel = when {
                    elapsed < 0.18 -> "Plan my MVP"
                    elapsed < 0.42 -> "Check progress mirror"
                    elapsed < 0.72 -> "I'm stuck — help me triage"
                    else -> "Open pitch coach"
                }
                PrimaryButton(primaryLabel, { onNavigate(primaryRoute) }, Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GhostButton("Idea → MVP", { onNavigate(HqRoutes.MVP) }, Modifier.weight(1f), tint = MaterialTheme.colorScheme.onSurface)
                    GhostButton("Realistic build", { onNavigate(HqRoutes.REALISTIC) }, Modifier.weight(1f), tint = MaterialTheme.colorScheme.onSurface)
                }
            }
        }

        // ------------------------------------------------------------ section: get unstuck
        HqSectionLabel("GET UNSTUCK")
        HqToolCard(
            Icons.Rounded.ErrorOutline, "I'm stuck — triage me",
            "Technical error, scope panic or motivation dip? Three different routes, one button.",
            onClick = { onNavigate(HqRoutes.STUCK) }, tint = MaterialTheme.colorScheme.secondary,
        )
        HqToolCard(
            Icons.Rounded.PhoneInTalk, "Get unstuck · mentor queue",
            "Send a structured blocker to the mentor queue and get the answer as a notification.",
            onClick = { onNavigate(HqRoutes.HELP) },
        )

        // ------------------------------------------------------------ section: build
        HqSectionLabel("PLAN & BUILD")
        HqToolCard(
            Icons.Rounded.AutoAwesome, "Idea → scoped MVP",
            "One-line pitch, a timed plan that fits the time left, and a cut-this-if-behind list.",
            badge = "WOW", onClick = { onNavigate(HqRoutes.MVP) }, tint = MaterialTheme.colorScheme.primary,
        )
        HqToolCard(
            Icons.Rounded.Architecture, "What can I realistically build?",
            "Three scoped-down versions of your idea for the hours left, your skill level and stack.",
            onClick = { onNavigate(HqRoutes.REALISTIC) },
        )
        HqToolCard(
            Icons.Rounded.Schedule, "First 30 minutes",
            "A guided start that adapts to Solo/Team and beginner/experienced. Seeded into Plan.",
            onClick = { onNavigate(HqRoutes.FIRST30) },
        )
        HqToolCard(
            Icons.Rounded.Explore, "HackNite in plain English",
            "The whole flow, schedule in your local time, rules, judging, prize and contacts.",
            onClick = { onNavigate(HqRoutes.GUIDE) },
        )
        HqToolCard(
            Icons.Rounded.School, "10-minute crash courses",
            "Never used it before? A just-in-time micro-tutorial for APIs, Git, prompting, demos and more.",
            onClick = { onNavigate(HqRoutes.COURSES) },
        )

        // ------------------------------------------------------------ section: pitch & submit
        HqSectionLabel("PITCH & SUBMIT")
        HqToolCard(
            Icons.Rounded.Psychology, "Pitch coach + AI judge Q&A",
            "A 60-second demo script, a 3-slide outline and a live mock pitch against a judge.",
            badge = "WOW", onClick = { onNavigate(HqRoutes.PITCH) }, tint = MaterialTheme.colorScheme.secondary,
        )
        HqToolCard(
            Icons.Rounded.TipsAndUpdates, "Progress mirror",
            "What a judge already loves, your rubric evidence and the next tiny step.",
            badge = "${mirror.percentile}%", onClick = { onNavigate(HqRoutes.PROGRESS) },
        )
        HqToolCard(
            Icons.Rounded.Description, "Explain my project · README drafter",
            "Turn your notes into an honest, paste-ready README and a sharper submission description.",
            onClick = { onNavigate(HqRoutes.README) },
        )
        HqToolCard(
            Icons.Rounded.Assignment, "Submission Pack · ${report.ready}/${report.total} ready",
            if (report.allReady) "Everything is ready — copy the pack and submit." else "Checks for the problem statement, repo, demo, build note and more.",
            badge = if (report.allReady) "READY" else null,
            onClick = { onNavigate(HqRoutes.SUBMISSION) },
            tint = if (report.allReady) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
        )
        HqToolCard(
            Icons.Rounded.Bolt, "Submission panic mode",
            "Final 2 hours: missing checks, the exact next 15 minutes and a 2-minute README.",
            onClick = { onNavigate(HqRoutes.PANIC) },
            tint = MaterialTheme.colorScheme.error,
        )

        // ------------------------------------------------------------ section: team
        HqSectionLabel("TEAM & SUPPORT")
        HqToolCard(
            Icons.Rounded.People, "Team Finder",
            "Solo or remote? Opt-in profile, matched skills/time zone, icebreakers, role split and one-tap hello.",
            onClick = { onNavigate(HqRoutes.FINDER) },
        )
        HqToolCard(
            Icons.Rounded.Forum, "Team Room",
            "Share a 6-character code (max 4 people), one checklist, status dots and nudges.",
            onClick = { onNavigate(HqRoutes.TEAM) },
        )
        HqToolCard(
            Icons.Rounded.Favorite, "Get unstuck · confidence check",
            "A grounded pep talk from your real progress, not empty motivation.",
            onClick = { onNavigate(HqRoutes.STUCK) },
        )
    }
}

@Composable
internal fun HqSectionLabel(text: String) {
    Spacer(Modifier.height(6.dp))
    Overline(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun HqToolCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    badge: String? = null,
    tint: Color = MaterialTheme.colorScheme.primary,
) {
    SurfaceCard(onClick = onClick, padding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            com.letscode.buddy.ui.components.IconTile(icon, tint = tint, size = 42.dp)
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f, fill = false))
                    if (badge != null) {
                        Pill(text = badge, tint = tint, container = tint.copy(alpha = 0.14f))
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
    }
}

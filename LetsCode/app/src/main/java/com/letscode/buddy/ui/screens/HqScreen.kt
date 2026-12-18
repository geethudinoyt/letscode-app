package com.letscode.buddy.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Architecture
import androidx.compose.material.icons.rounded.Assignment
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.School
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.letscode.buddy.core.CoachLogic
import com.letscode.buddy.core.HackNiteEvent
import com.letscode.buddy.core.SubmissionPack
import com.letscode.buddy.ui.AppViewModel
import com.letscode.buddy.ui.HqRoutes
import com.letscode.buddy.ui.components.GhostButton
import com.letscode.buddy.ui.components.IconTile
import com.letscode.buddy.ui.components.Overline
import com.letscode.buddy.ui.components.Pill
import com.letscode.buddy.ui.components.PrimaryButton
import com.letscode.buddy.ui.components.SurfaceCard
import kotlinx.coroutines.delay

private data class HqTool(
    val route: String,
    val icon: ImageVector,
    val title: String,
    val subtitle: String,
    val tint: Color = Color.Unspecified,
    val badge: String? = null,
)

/**
 * Hackathon HQ (UI 2.0): a contextual "right now" card followed by compact 2-column tool tiles.
 * The hub reads the event clock and surfaces the most useful job first — scope before kickoff,
 * unblock during the build, pitch near the end and panic mode in the final two hours.
 */
@Composable
fun HqScreen(
    appVm: AppViewModel,
    onBack: () -> Unit,
    onNavigate: (String) -> Unit,
) {
    val settings by appVm.settings.collectAsStateWithLifecycle()
    val tasks by appVm.tasks.collectAsStateWithLifecycle()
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
    val primaryTint = MaterialTheme.colorScheme.primary
    val secondaryTint = MaterialTheme.colorScheme.secondary

    CoachScaffold(title = "Hackathon HQ", overline = "Your toolkit", onBack = onBack) {
        // ------------------------------------------------------------ smart "now" card
        SurfaceCard(
            padding = PaddingValues(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f),
            borderColor = (if (panic) MaterialTheme.colorScheme.error else primaryTint).copy(alpha = 0.42f),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Overline(
                    when {
                        panic -> "Final stretch"
                        afterDeadline -> "Event wrapped"
                        beforeStart -> "Before kickoff"
                        else -> "Right now"
                    },
                    color = if (panic) MaterialTheme.colorScheme.error else primaryTint,
                )
                Spacer(Modifier.weight(1f))
                if (!afterDeadline && settings.deadlineAt > 0) {
                    Pill(
                        text = if (beforeStart) "Kickoff in ${CoachLogic.fmtSpan(settings.startAt - now)}" else "${CoachLogic.fmtHours(hoursLeft)} left",
                        tint = if (panic) MaterialTheme.colorScheme.error else primaryTint,
                        container = (if (panic) MaterialTheme.colorScheme.error else primaryTint).copy(alpha = 0.13f),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            when {
                panic -> {
                    Text(
                        if (report.allReady) "All checks ready \u2014 submit now."
                        else "Stop adding features. Fix ${report.missing.size} missing check${if (report.missing.size == 1) "" else "s"} and submit.",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        report.missing.take(3).joinToString(" \u00b7 ") { it.label }.ifBlank { "Open the form and submit the pack." },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(14.dp))
                    PrimaryButton(
                        text = "Open panic mode",
                        onClick = { onNavigate(HqRoutes.PANIC) },
                        modifier = Modifier.fillMaxWidth(),
                        container = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    )
                }
                beforeStart -> {
                    Text("Kickoff is ${CoachLogic.fmtSpan(settings.startAt - now)} away. Walk in ready.", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Do the First 30 minutes checklist, read the event guide, and scope your idea before the clock starts.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(14.dp))
                    PrimaryButton("Scope my idea \u2192 MVP", { onNavigate(HqRoutes.MVP) }, Modifier.fillMaxWidth(), icon = Icons.Rounded.AutoAwesome)
                }
                afterDeadline -> {
                    Text("Submission window closed. Great effort.", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Keep your repository and build note as a portfolio piece. The progress mirror still shows what you proved.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(14.dp))
                    PrimaryButton("Open progress mirror", { onNavigate(HqRoutes.PROGRESS) }, Modifier.fillMaxWidth())
                }
                else -> {
                    val elapsed = ((now - settings.startAt).coerceAtLeast(0L)).toDouble() /
                        ((settings.deadlineAt - settings.startAt).coerceAtLeast(1L)).toDouble()
                    val headline = when {
                        elapsed < 0.18 -> "Make your agent finish one full task by itself."
                        elapsed < 0.42 -> "Freeze the feature list and make the demo path reliable."
                        elapsed < 0.72 -> "Halfway mark: post blockers, cut what cannot ship."
                        else -> "Final stretch: rehearse the pitch, finish the build note, submit early."
                    }
                    Text(headline, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        next?.let { "Next on the official schedule: ${it.title} \u00b7 ${it.utc} (${CoachLogic.fmtSpan(it.at - now)} away)." }
                            ?: "No more official checkpoints \u2014 submit before the deadline.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(14.dp))
                    val (label, route) = when {
                        elapsed < 0.18 -> "Plan my MVP" to HqRoutes.MVP
                        elapsed < 0.42 -> "Check progress mirror" to HqRoutes.PROGRESS
                        elapsed < 0.72 -> "I'm stuck \u2014 help me triage" to HqRoutes.STUCK
                        else -> "Open pitch coach" to HqRoutes.PITCH
                    }
                    PrimaryButton(label, { onNavigate(route) }, Modifier.fillMaxWidth(), icon = Icons.Rounded.AutoAwesome)
                }
            }
            if (!afterDeadline) {
                Spacer(Modifier.height(9.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (panic) {
                        GhostButton("Submission Pack", { onNavigate(HqRoutes.SUBMISSION) }, Modifier.weight(1f), tint = MaterialTheme.colorScheme.onSurface)
                        GhostButton("Draft README", { onNavigate(HqRoutes.README) }, Modifier.weight(1f), tint = MaterialTheme.colorScheme.onSurface)
                    } else {
                        GhostButton("First 30 min", { onNavigate(HqRoutes.FIRST30) }, Modifier.weight(1f), tint = MaterialTheme.colorScheme.onSurface)
                        GhostButton("Event guide", { onNavigate(HqRoutes.GUIDE) }, Modifier.weight(1f), tint = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }

        // ------------------------------------------------------------ GET UNSTUCK
        HqSectionLabel("Get unstuck")
        HqToolGrid(
            listOf(
                HqTool(HqRoutes.STUCK, Icons.Rounded.ErrorOutline, "I'm stuck", "Error, scope or nerves", secondaryTint),
                HqTool(HqRoutes.HELP, Icons.Rounded.PhoneInTalk, "Mentor queue", "Ask a human mentor", secondaryTint),
            ),
            onNavigate,
        )

        // ------------------------------------------------------------ PLAN & BUILD
        HqSectionLabel("Plan & build")
        HqToolGrid(
            listOf(
                HqTool(HqRoutes.MVP, Icons.Rounded.AutoAwesome, "Idea \u2192 MVP", "Timed plan + cut list", primaryTint),
                HqTool(HqRoutes.REALISTIC, Icons.Rounded.Architecture, "Realistic build", "What fits the clock", primaryTint),
                HqTool(HqRoutes.FIRST30, Icons.Rounded.Schedule, "First 30 min", "Guided calm start", primaryTint),
                HqTool(HqRoutes.GUIDE, Icons.Rounded.Explore, "Event guide", "HACKNITE in plain English", primaryTint),
                HqTool(HqRoutes.COURSES, Icons.Rounded.School, "Crash courses", "10-minute just-in-time", primaryTint),
            ),
            onNavigate,
        )

        // ------------------------------------------------------------ PITCH & SUBMIT
        HqSectionLabel("Pitch & submit")
        HqToolGrid(
            listOf(
                HqTool(HqRoutes.PITCH, Icons.Rounded.Psychology, "Pitch coach", "Script + AI judge Q&A", secondaryTint),
                HqTool(HqRoutes.PROGRESS, Icons.Rounded.TipsAndUpdates, "Progress mirror", "What a judge will love", secondaryTint, badge = "${mirror.percentile}%"),
                HqTool(HqRoutes.README, Icons.Rounded.Description, "README drafter", "Describe your project", secondaryTint),
                HqTool(
                    HqRoutes.SUBMISSION, Icons.Rounded.Assignment, "Submission Pack",
                    if (report.allReady) "All checks ready" else "${report.ready}/${report.total} checks ready",
                    if (report.allReady) MaterialTheme.colorScheme.tertiary else primaryTint,
                    badge = if (report.allReady) "READY" else null,
                ),
                HqTool(HqRoutes.PANIC, Icons.Rounded.Bolt, "Panic mode", "Next 15 minutes", MaterialTheme.colorScheme.error),
            ),
            onNavigate,
        )

        // ------------------------------------------------------------ TEAM & SUPPORT
        HqSectionLabel("Team & support")
        HqToolGrid(
            listOf(
                HqTool(HqRoutes.FINDER, Icons.Rounded.Groups, "Team Finder", "Meet remote teammates", MaterialTheme.colorScheme.secondary),
                HqTool(HqRoutes.TEAM, Icons.Rounded.Forum, "Team Room", "Shared checklist, max 4", MaterialTheme.colorScheme.secondary),
                HqTool(HqRoutes.PROGRESS, Icons.Rounded.Favorite, "Confidence check", "Evidence from your progress", MaterialTheme.colorScheme.tertiary),
            ),
            onNavigate,
        )
    }
}

@Composable
internal fun HqSectionLabel(text: String) {
    Spacer(Modifier.height(4.dp))
    Overline(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun HqToolGrid(
    tools: List<HqTool>,
    onNavigate: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        tools.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { tool ->
                    HqToolTile(tool = tool, onClick = { onNavigate(tool.route) }, modifier = Modifier.weight(1f))
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun HqToolTile(
    tool: HqTool,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tint = if (tool.tint == Color.Unspecified) MaterialTheme.colorScheme.primary else tool.tint
    SurfaceCard(
        modifier = modifier,
        onClick = onClick,
        padding = PaddingValues(13.dp),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            IconTile(tool.icon, tint = tint, size = 36.dp)
            Spacer(Modifier.weight(1f))
            if (tool.badge != null) {
                Pill(text = tool.badge, tint = tint, container = tint.copy(alpha = 0.14f))
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            tool.title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontSize = 14.5.sp),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            tool.subtitle,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp, lineHeight = 17.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

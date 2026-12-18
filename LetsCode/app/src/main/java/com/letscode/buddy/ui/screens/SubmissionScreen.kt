package com.letscode.buddy.ui.screens

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.letscode.buddy.core.CoachLogic
import com.letscode.buddy.core.HackNiteEvent
import com.letscode.buddy.core.SubmissionPack
import com.letscode.buddy.data.AppSettings
import com.letscode.buddy.ui.components.BuddyTextField
import com.letscode.buddy.ui.components.CircleIconButton
import com.letscode.buddy.ui.components.GhostButton
import com.letscode.buddy.ui.components.Overline
import com.letscode.buddy.ui.components.Pill
import com.letscode.buddy.ui.components.PrimaryButton
import com.letscode.buddy.ui.components.SurfaceCard
import com.letscode.buddy.ui.theme.JetBrainsMono
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * Submission Pack for HACKNITE 2026: problem statement, title/description, repository link, demo
 * link, short build note, run instructions, README and judge-open links — with live checks, the
 * 3-minute demo rehearsal timer, a portal-ready copy/share block and a shortcut into the AI
 * README drafter and panic mode.
 */
@Composable
fun SubmissionScreen(
    settings: AppSettings,
    onBack: () -> Unit,
    onSave: (
        title: String, pitch: String, repo: String, video: String, build: String, readme: Boolean, judge: Boolean,
        problem: String, buildNote: String,
    ) -> Unit,
    onOpenReadme: () -> Unit = {},
    onOpenPanic: () -> Unit = {},
) {
    var title by rememberSaveable(settings.submissionTitle) { mutableStateOf(settings.submissionTitle) }
    var pitch by rememberSaveable(settings.submissionPitch) { mutableStateOf(settings.submissionPitch) }
    var problem by rememberSaveable(settings.submissionProblem) { mutableStateOf(settings.submissionProblem) }
    var repo by rememberSaveable(settings.submissionRepo) { mutableStateOf(settings.submissionRepo) }
    var video by rememberSaveable(settings.submissionVideo) { mutableStateOf(settings.submissionVideo) }
    var build by rememberSaveable(settings.submissionBuild) { mutableStateOf(settings.submissionBuild) }
    var buildNote by rememberSaveable(settings.submissionBuildNote) { mutableStateOf(settings.submissionBuildNote) }
    var readme by rememberSaveable(settings.submissionReadme) { mutableStateOf(settings.submissionReadme) }
    var judge by rememberSaveable(settings.submissionJudgeAccess) { mutableStateOf(settings.submissionJudgeAccess) }
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val now by androidx.compose.runtime.produceState(System.currentTimeMillis()) {
        while (true) {
            delay(5_000)
            value = System.currentTimeMillis()
        }
    }
    val panic = HackNiteEvent.inPanicWindow(now, settings.deadlineAt)
    val left = HackNiteEvent.remainingMs(now, settings.deadlineAt)

    val draft = remember(title, pitch, problem, repo, video, build, buildNote, readme, judge) {
        settings.copy(
            submissionTitle = title,
            submissionPitch = pitch,
            submissionProblem = problem,
            submissionRepo = repo,
            submissionVideo = video,
            submissionBuild = build,
            submissionBuildNote = buildNote,
            submissionReadme = readme,
            submissionJudgeAccess = judge,
        )
    }
    val report = remember(draft) { SubmissionPack.evaluate(draft) }
    val words = report.wordCount
    val dirty = title != settings.submissionTitle || pitch != settings.submissionPitch || problem != settings.submissionProblem ||
        repo != settings.submissionRepo || video != settings.submissionVideo || build != settings.submissionBuild ||
        buildNote != settings.submissionBuildNote || readme != settings.submissionReadme || judge != settings.submissionJudgeAccess

    fun save() = onSave(title, pitch, repo, video, build, readme, judge, problem, buildNote)
    fun close() {
        if (dirty) save()
        onBack()
    }
    BackHandler { close() }

    // ---- demo timer (3:00) ----
    var running by remember { mutableStateOf(false) }
    var remaining by remember { mutableIntStateOf(180) }
    LaunchedEffect(running) {
        while (running && remaining > 0) {
            delay(1000)
            remaining -= 1
            if (remaining <= 0) running = false
        }
    }
    val timerTint = when {
        remaining <= 30 -> MaterialTheme.colorScheme.error
        remaining <= 60 -> MaterialTheme.colorScheme.secondary
        else -> MaterialTheme.colorScheme.primary
    }
    val progressTint = if (report.allReady) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CircleIconButton(Icons.Rounded.Close, "Close Submission Pack", { close() })
            Column(Modifier.weight(1f)) {
                Overline("Hackathon HQ", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Submission Pack", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
            }
            Pill(
                text = "${report.ready}/${report.total} READY",
                tint = progressTint,
                container = progressTint.copy(alpha = 0.14f),
            )
        }

        if (panic) {
            SurfaceCard(padding = PaddingValues(14.dp), borderColor = MaterialTheme.colorScheme.error.copy(alpha = 0.6f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Final stretch · ${CoachLogic.fmtSpan(left)} left", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                        Text("Stop adding features. Missing checks: ${report.missing.joinToString { it.label }.ifBlank { "none — submit now!" }}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    GhostButton("Panic mode", onOpenPanic, tint = MaterialTheme.colorScheme.error)
                }
            }
        }

        // ------------------------------------------------------------ readiness
        SurfaceCard(padding = PaddingValues(16.dp), borderColor = progressTint.copy(alpha = 0.45f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (report.allReady) "Ready to submit" else "${report.ready} of ${report.total} checks ready",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Text("${report.percent}%", style = MaterialTheme.typography.labelLarge, color = progressTint, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { report.percent / 100f },
                modifier = Modifier.fillMaxWidth().height(7.dp),
                color = progressTint,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            report.checks.forEach { c ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = if (c.ready) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                        contentDescription = if (c.ready) "Ready" else "Not ready",
                        tint = if (c.ready) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 1.dp).size(18.dp),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(c.label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            c.detail,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (c.ready) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary,
                        )
                        if (!c.ready) {
                            Text(c.hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        // ------------------------------------------------------------ demo timer
        SurfaceCard(padding = PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("3-minute demo timer", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        "Structure: problem \u2192 live agent run \u2192 stack & proof \u2192 what's next.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Pill(
                    text = when {
                        remaining == 0 -> "TIME"
                        running -> "RUNNING"
                        remaining < 180 -> "PAUSED"
                        else -> "READY"
                    },
                    tint = timerTint,
                    container = timerTint.copy(alpha = 0.14f),
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                String.format(Locale.US, "%d:%02d", remaining / 60, remaining % 60),
                style = MaterialTheme.typography.displayMedium.copy(
                    fontFamily = JetBrainsMono,
                    fontWeight = FontWeight.Bold,
                    fontSize = 44.sp,
                ),
                color = timerTint,
            )
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton(
                    text = when {
                        running -> "Pause"
                        remaining == 0 -> "Restart 3:00"
                        remaining < 180 -> "Resume"
                        else -> "Start 3:00"
                    },
                    onClick = {
                        if (remaining == 0) remaining = 180
                        running = !running
                    },
                    modifier = Modifier.weight(1f),
                )
                GhostButton(
                    text = "Reset",
                    onClick = {
                        running = false
                        remaining = 180
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // ------------------------------------------------------------ project details
        SurfaceCard(padding = PaddingValues(16.dp)) {
            Text("Project", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(8.dp))
            BuddyTextField(
                value = title,
                onValueChange = { title = it.take(80) },
                placeholder = "Project title",
                modifier = Modifier.fillMaxWidth(),
                textStyle = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(8.dp))
            BuddyTextField(
                value = problem,
                onValueChange = { problem = it.take(400) },
                placeholder = "Freewill problem statement — one specific, testable sentence (who + task + result)",
                modifier = Modifier.fillMaxWidth(),
                singleLine = false,
                minLines = 2,
                maxLines = 4,
                textStyle = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(8.dp))
            BuddyTextField(
                value = pitch,
                onValueChange = { pitch = it.take(1200) },
                placeholder = "Short description for the portal (max 100 words)",
                modifier = Modifier.fillMaxWidth(),
                singleLine = false,
                minLines = 4,
                maxLines = 8,
                textStyle = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "$words / ${SubmissionPack.MAX_PITCH_WORDS} words" +
                    if (words > SubmissionPack.MAX_PITCH_WORDS) " \u2014 trim ${words - SubmissionPack.MAX_PITCH_WORDS}" else "",
                style = MaterialTheme.typography.labelSmall,
                color = when {
                    words in 1..SubmissionPack.MAX_PITCH_WORDS -> MaterialTheme.colorScheme.tertiary
                    words > SubmissionPack.MAX_PITCH_WORDS -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            Spacer(Modifier.height(10.dp))
            GhostButton(
                text = "Draft description + README with AI",
                onClick = onOpenReadme,
                modifier = Modifier.fillMaxWidth(),
                tint = MaterialTheme.colorScheme.primary,
                icon = Icons.Rounded.AutoAwesome,
            )
            Spacer(Modifier.height(4.dp))
            Text("Opens the drafter with your notes — it never invents links or results.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        // ------------------------------------------------------------ links & confirmations
        SurfaceCard(padding = PaddingValues(16.dp)) {
            Text("Links, deliverables & build note", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(8.dp))
            BuddyTextField(
                value = repo,
                onValueChange = { repo = it.take(300) },
                placeholder = "Repository link (https://github.com/\u2026)",
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Uri,
                ),
            )
            Spacer(Modifier.height(8.dp))
            BuddyTextField(
                value = video,
                onValueChange = { video = it.take(300) },
                placeholder = "Demo link (unlisted YouTube / Drive / live URL)",
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Uri,
                ),
            )
            Spacer(Modifier.height(8.dp))
            BuddyTextField(
                value = build,
                onValueChange = { build = it.take(300) },
                placeholder = "Run command, deployed URL or APK link",
                modifier = Modifier.fillMaxWidth(),
                textStyle = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(8.dp))
            BuddyTextField(
                value = buildNote,
                onValueChange = { buildNote = it.take(1200) },
                placeholder = "Short build note: problem, what the agent does, what you built in the 24h window, templates/boilerplate used, what's unfinished",
                modifier = Modifier.fillMaxWidth(),
                singleLine = false,
                minLines = 4,
                maxLines = 8,
                textStyle = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "${buildNote.trim().length} characters" + if (buildNote.trim().length < 40) " \u2014 at least 40 recommended" else "",
                style = MaterialTheme.typography.labelSmall,
                color = if (buildNote.trim().length >= 40) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            SubmitToggleRow(
                title = "README is ready in the repository",
                body = "Problem \u00b7 Solution \u00b7 Demo \u00b7 How to run \u00b7 Built during HACKNITE \u00b7 Templates & licenses",
                checked = readme,
                onCheckedChange = { readme = it },
            )
            SubmitToggleRow(
                title = "Repo & demo open for judges",
                body = "Both links open in a private window without requesting access",
                checked = judge,
                onCheckedChange = { judge = it },
            )
        }

        // ------------------------------------------------------------ actions
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircleIconButton(
                icon = Icons.Rounded.Share,
                contentDescription = "Share Submission Pack",
                onClick = {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "Submission Pack \u00b7 ${title.trim().ifBlank { "Project" }}")
                        putExtra(Intent.EXTRA_TEXT, SubmissionPack.portalText(draft))
                    }
                    runCatching { context.startActivity(Intent.createChooser(send, "Share Submission Pack")) }
                },
                tint = MaterialTheme.colorScheme.primary,
                container = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                size = 48.dp,
            )
            GhostButton(
                text = "Copy pack",
                onClick = {
                    clipboard.setText(AnnotatedString(SubmissionPack.portalText(draft)))
                    Toast.makeText(context, "Copied submission text", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.weight(1f),
            )
            PrimaryButton(
                text = if (dirty) "Save & close" else "Close",
                onClick = {
                    save()
                    onBack()
                },
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            "HACKNITE submission needs your repository link, demo link and short build note through the official form before Sunday 20 December 2026, 20:00 UTC. The form timestamp is the official record. Late or incomplete entries are not reviewed. This pack stays on your phone.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SubmitToggleRow(
    title: String,
    body: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(4.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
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

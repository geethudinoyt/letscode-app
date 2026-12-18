package com.letscode.buddy.ui.screens

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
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
import com.letscode.buddy.core.CoachLogic
import com.letscode.buddy.core.HackNiteEvent
import com.letscode.buddy.core.SubmissionPack
import com.letscode.buddy.data.AppSettings
import com.letscode.buddy.ui.components.BuddyTextField
import com.letscode.buddy.ui.components.CircleIconButton
import com.letscode.buddy.ui.components.GhostButton
import com.letscode.buddy.ui.components.Pill
import com.letscode.buddy.ui.components.PrimaryButton
import com.letscode.buddy.ui.components.SurfaceCard
import com.letscode.buddy.ui.theme.JetBrainsMono
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * Submission Pack (UI 2.0): a calm Overview (progress ring, only missing checks expanded, passed
 * checks tucked away, demo timer) and a focused Edit pack mode with all fields. Back returns to
 * Hackathon HQ; edits auto-save when closing.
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
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var showPassed by rememberSaveable { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val now by produceState(System.currentTimeMillis()) {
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
    val progressTint = if (report.allReady) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary

    CoachScaffold(title = "Submission Pack", overline = "Hackathon HQ \u00b7 HACKNITE 2026", onBack = { close() }) {
        // ------------------------------------------------------------ panic banner
        if (panic) {
            SurfaceCard(padding = PaddingValues(13.dp), borderColor = MaterialTheme.colorScheme.error.copy(alpha = 0.6f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Final stretch \u00b7 ${CoachLogic.fmtSpan(left)} left", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                        Text(
                            "Stop adding features. Missing: ${report.missing.joinToString { it.label }.ifBlank { "none \u2014 submit now!" }}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    GhostButton("Panic mode", onOpenPanic, tint = MaterialTheme.colorScheme.error, container = MaterialTheme.colorScheme.error.copy(alpha = 0.12f))
                }
            }
        }

        CoachSegmentedTabs(listOf("Overview", "Edit pack"), tab, { tab = it })

        if (tab == 0) {
            // ------------------------------------------------------------ overview hero
            SurfaceCard(
                padding = PaddingValues(16.dp),
                borderColor = progressTint.copy(alpha = 0.4f),
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    ProgressRing(percent = report.percent, size = 88.dp, stroke = 8.dp, color = progressTint)
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (report.allReady) "Ready to submit" else "${report.ready} of ${report.total} checks ready",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            if (report.allReady) "Copy the pack into the official HACKNITE form and submit before the deadline."
                            else "Next: ${report.nextStep?.label ?: "finish your checks"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (dirty) {
                            Spacer(Modifier.height(4.dp))
                            Pill("UNSAVED CHANGES", tint = MaterialTheme.colorScheme.secondary, container = MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f))
                        }
                    }
                }
            }

            // ------------------------------------------------------------ missing checks
            if (report.missing.isNotEmpty()) {
                Text("What's missing", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    report.missing.forEach { c ->
                        SurfaceCard(padding = PaddingValues(13.dp), borderColor = MaterialTheme.colorScheme.error.copy(alpha = 0.25f)) {
                            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                Icon(Icons.Rounded.RadioButtonUnchecked, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 1.dp).size(18.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(c.label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                                    Text(c.detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                                    Spacer(Modifier.height(2.dp))
                                    Text(c.hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
                PrimaryButton(
                    text = "Fix missing checks \u00b7 edit pack",
                    onClick = { tab = 1 },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            // ------------------------------------------------------------ passed checks (collapsed)
            if (report.ready > 0) {
                SurfaceCard(
                    onClick = { showPassed = !showPassed },
                    padding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(18.dp))
                        Text(
                            "${report.ready} check${if (report.ready == 1) "" else "s"} already ready",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            if (showPassed) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    if (showPassed) {
                        Spacer(Modifier.height(8.dp))
                        report.checks.filter { it.ready }.forEach { c ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                                Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(15.dp))
                                Text(c.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                                Text(c.detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary, maxLines = 1)
                            }
                        }
                    }
                }
            }

            // ------------------------------------------------------------ demo timer
            DemoTimerCard()

            // ------------------------------------------------------------ drafter shortcut
            SurfaceCard(onClick = onOpenReadme, padding = PaddingValues(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    com.letscode.buddy.ui.components.IconTile(Icons.Rounded.AutoAwesome, tint = MaterialTheme.colorScheme.secondary, size = 38.dp)
                    Column(Modifier.weight(1f)) {
                        Text("Draft description + README", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                        Text("Turn your notes into a 100-word description and README a judge can follow.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        } else {
            // ============================================================ EDIT PACK
            SurfaceCard(padding = PaddingValues(16.dp)) {
                Text("Project", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(10.dp))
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
                    placeholder = "Freewill problem statement \u2014 one specific, testable sentence",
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
                    placeholder = "Short description (max 100 words)",
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = false,
                    minLines = 3,
                    maxLines = 8,
                    textStyle = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "$words / ${SubmissionPack.MAX_PITCH_WORDS} words" + if (words > SubmissionPack.MAX_PITCH_WORDS) " \u2014 trim ${words - SubmissionPack.MAX_PITCH_WORDS}" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = when {
                        words in 1..SubmissionPack.MAX_PITCH_WORDS -> MaterialTheme.colorScheme.tertiary
                        words > SubmissionPack.MAX_PITCH_WORDS -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }

            SurfaceCard(padding = PaddingValues(16.dp)) {
                Text("Links, deliverables & build note", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(10.dp))
                BuddyTextField(
                    value = repo,
                    onValueChange = { repo = it.take(300) },
                    placeholder = "Repository link (https://github.com/\u2026)",
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Uri),
                    textStyle = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(8.dp))
                BuddyTextField(
                    value = video,
                    onValueChange = { video = it.take(300) },
                    placeholder = "Demo link (unlisted YouTube / Drive / live URL)",
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Uri),
                    textStyle = MaterialTheme.typography.bodyMedium,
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
                    placeholder = "Short build note: problem, what the agent does, built during the 24h window, templates used, what's unfinished",
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = false,
                    minLines = 4,
                    maxLines = 9,
                    textStyle = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "${buildNote.trim().length} characters" + if (buildNote.trim().length < 40) " \u2014 at least 40 recommended" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (buildNote.trim().length >= 40) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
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
            GhostButton(
                text = "Draft description + README with AI",
                onClick = {
                    if (dirty) save()
                    onOpenReadme()
                },
                modifier = Modifier.fillMaxWidth(),
                icon = Icons.Rounded.AutoAwesome,
                tint = MaterialTheme.colorScheme.secondary,
                container = MaterialTheme.colorScheme.secondary.copy(alpha = 0.12f),
            )
        }

        // ------------------------------------------------------------ actions (both tabs)
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                onClick = { close() },
                modifier = Modifier.weight(1f),
            )
        }
        CoachHint("HACKNITE submission: repository link, demo link and a short build note through the official form before Sunday 20 December 2026, 20:00 UTC. The form timestamp is the official record; late or incomplete entries are not reviewed.")
    }
}

@Composable
private fun DemoTimerCard() {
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
    SurfaceCard(padding = PaddingValues(15.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                Text("3-minute demo rehearsal", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                Text("Problem \u2192 live run \u2192 proof \u2192 what's next.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                String.format(Locale.US, "%d:%02d", remaining / 60, remaining % 60),
                style = MaterialTheme.typography.headlineMedium.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold, fontSize = 30.sp),
                color = timerTint,
            )
        }
        Spacer(Modifier.height(10.dp))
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

package com.letscode.buddy.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.letscode.buddy.ai.CoachPrompts
import com.letscode.buddy.core.CoachLogic
import com.letscode.buddy.ui.AppViewModel
import com.letscode.buddy.ui.components.BuddyTextField
import com.letscode.buddy.ui.components.GhostButton
import com.letscode.buddy.ui.components.IconTile
import com.letscode.buddy.ui.components.Pill
import com.letscode.buddy.ui.components.PrimaryButton
import com.letscode.buddy.ui.components.SurfaceCard
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * "I'm stuck" triage: instead of one generic help box, it asks what kind of stuck and routes:
 * technical → error explainer, scope → cut list, motivation → grounded confidence check.
 */
@Composable
fun StuckCoachScreen(
    appVm: AppViewModel,
    onBack: () -> Unit,
    onOpenHelp: () -> Unit = {},
    onOpenProgress: () -> Unit = {},
) {
    val settings by appVm.settings.collectAsStateWithLifecycle()
    val tasks by appVm.tasks.collectAsStateWithLifecycle()
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(30_000)
            value = System.currentTimeMillis()
        }
    }
    var mode by rememberSaveable { mutableStateOf("choose") }

    val title = when (mode) {
        "technical" -> "Error explainer"
        "scope" -> "Scope cut"
        "motivation" -> "Confidence check"
        else -> "I'm stuck"
    }

    CoachScaffold(title = title, overline = "HACKATHON HQ · TRIAGE", onBack = if (mode == "choose") onBack else { { mode = "choose" } }) {
        when (mode) {
            "choose" -> {
                CoachHint("Being stuck is normal — the trick is naming what kind of stuck. Pick one and get a specific next step, not a pep talk.")
                TriageCard(
                    icon = Icons.Rounded.ErrorOutline, tint = MaterialTheme.colorScheme.secondary,
                    title = "Technical blocker",
                    body = "An error, stack trace, failing API call or code that just won't run. Paste it and get a plain-language cause and fix.",
                    action = "Explain my error", onClick = { mode = "technical" },
                )
                TriageCard(
                    icon = Icons.Rounded.Flag, tint = MaterialTheme.colorScheme.primary,
                    title = "Scope issue",
                    body = "Too much left, too little time. Decide what to cut and what the smallest demoable piece is.",
                    action = "Help me cut scope", onClick = { mode = "scope" },
                )
                TriageCard(
                    icon = Icons.Rounded.Favorite, tint = MaterialTheme.colorScheme.tertiary,
                    title = "Motivation dip",
                    body = "You feel behind and want to give up. Get an honest look at what you already have and one tiny next step.",
                    action = "Reality check", onClick = { mode = "motivation" },
                )
                Spacer(Modifier.height(4.dp))
                SurfaceCard(onClick = onOpenHelp, padding = PaddingValues(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        IconTile(Icons.Rounded.PhoneInTalk, tint = MaterialTheme.colorScheme.onSurfaceVariant, size = 40.dp)
                        Text(
                            "Still stuck after this? Send it to the mentor queue — a human answers as a notification.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            "technical" -> {
                CoachHint("Paste the full error or stack trace. Buddy explains what it means in plain words, names the most likely cause and gives fixes you can try now.")
                var errorText by rememberSaveable { mutableStateOf("") }
                var context by rememberSaveable { mutableStateOf("") }
                var result by rememberSaveable { mutableStateOf("") }
                var engine by rememberSaveable { mutableStateOf("") }
                var isAi by rememberSaveable { mutableStateOf(false) }
                var pending by rememberSaveable { mutableStateOf(false) }
                var note by rememberSaveable { mutableStateOf("") }
                val scope = rememberCoroutineScope()
                SurfaceCard(padding = PaddingValues(16.dp)) {
                    BuddyTextField(
                        value = errorText,
                        onValueChange = { errorText = it.take(3500) },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = "Paste the error / stack trace here…",
                        singleLine = false,
                        minLines = 5,
                        maxLines = 10,
                        textStyle = MaterialTheme.typography.bodySmall,
                    )
                    Spacer(Modifier.height(8.dp))
                    BuddyTextField(
                        value = context,
                        onValueChange = { context = it.take(300) },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = "What were you doing? (language, tool, command) — optional",
                        textStyle = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(12.dp))
                    PrimaryButton(
                        text = if (pending) "Reading the error…" else "Explain this error",
                        onClick = {
                            if (errorText.trim().length < 5) return@PrimaryButton
                            result = CoachLogic.errorFallback(errorText, context)
                            isAi = false
                            engine = ""
                            note = ""
                            pending = true
                            scope.launch {
                                runCatching {
                                    appVm.askCoach(CoachPrompts.errorExplain(errorText, context, settings.interests.ifBlank { settings.projectStack }))
                                }.onSuccess {
                                    result = it.text
                                    engine = it.engine
                                    isAi = true
                                }.onFailure {
                                    note = "AI is unavailable right now (${it.message?.take(120) ?: "no connection"}). Showing the built-in explainer."
                                }
                                pending = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = errorText.trim().length >= 5 && !pending,
                        loading = pending,
                    )
                }
                if (note.isNotBlank()) CoachErrorCard(note)
                CoachResultCard(
                    text = result,
                    engine = engine,
                    isAi = isAi,
                    pending = pending && result.isNotBlank(),
                    pendingLabel = "Buddy is reading the error… the built-in explainer is below.",
                    footerLabel = "Built-in error checklist · works offline, no AI needed.",
                )
                if (result.isNotBlank()) {
                    GhostButton(
                        text = "Still stuck? Ask a mentor",
                        onClick = onOpenHelp,
                        modifier = Modifier.fillMaxWidth(),
                        tint = MaterialTheme.colorScheme.onSurface,
                        icon = Icons.Rounded.PhoneInTalk,
                    )
                    CoachHint("A good mentor request includes the error text, what you tried, and your repo or file link.")
                }
            }

            "scope" -> {
                val available = availableBuildMs(settings.startAt, settings.deadlineAt, now)
                var unfinished by rememberSaveable { mutableStateOf(settings.projectNotes) }
                var result by rememberSaveable { mutableStateOf("") }
                var engine by rememberSaveable { mutableStateOf("") }
                var isAi by rememberSaveable { mutableStateOf(false) }
                var pending by rememberSaveable { mutableStateOf(false) }
                var note by rememberSaveable { mutableStateOf("") }
                val scope = rememberCoroutineScope()
                CoachHint("Tell Buddy what is unfinished. It will cut the plan down to the smallest demoable piece that fits the time left.")
                SurfaceCard(padding = PaddingValues(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Time left", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                        Pill(
                            text = if (available <= 0L) "CLOSED" else CoachLogic.fmtSpan(available),
                            tint = MaterialTheme.colorScheme.primary,
                            container = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    BuddyTextField(
                        value = unfinished,
                        onValueChange = { unfinished = it.take(700) },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = "What's unfinished? e.g. auth, dashboard, payment API — only the ledger export works",
                        singleLine = false,
                        minLines = 3,
                        maxLines = 6,
                        textStyle = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(12.dp))
                    PrimaryButton(
                        text = if (pending) "Cutting scope…" else "Cut my scope now",
                        onClick = {
                            if (unfinished.trim().length < 6) return@PrimaryButton
                            val snap = settings.copy(projectNotes = unfinished.trim())
                            val idea = "My agent project. What's unfinished or worrying me: ${unfinished.trim()}. Idea: ${settings.projectIdea.ifBlank { "a Gen AI agent for my chosen problem" }}"
                            result = CoachLogic.mvpMarkdown(idea, available, snap.skillLevel, snap.projectStack.ifBlank { snap.interests }, if (snap.track == "Team") snap.teamSize else 1)
                            isAi = false
                            engine = ""
                            note = ""
                            pending = true
                            appVm.updateProjectNotes(unfinished)
                            scope.launch {
                                runCatching { appVm.askCoach(CoachPrompts.mvp(snap, idea, available / 3_600_000.0)) }
                                    .onSuccess {
                                        result = it.text
                                        engine = it.engine
                                        isAi = true
                                    }
                                    .onFailure {
                                        note = "AI is unavailable right now (${it.message?.take(120) ?: "no connection"}). Showing the built-in cut plan."
                                    }
                                pending = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = unfinished.trim().length >= 6 && !pending,
                        loading = pending,
                    )
                }
                if (note.isNotBlank()) CoachErrorCard(note)
                CoachResultCard(
                    text = result,
                    engine = engine,
                    isAi = isAi,
                    pending = pending && result.isNotBlank(),
                    pendingLabel = "Buddy is cutting the scope… the built-in cut plan is below.",
                    footerLabel = "Built-in scope cut from your clock and skill level · works offline.",
                )
            }

            else -> {
                val mirror = CoachLogic.progressMirror(settings, tasks, now)
                val hours = availableBuildMs(settings.startAt, settings.deadlineAt, now) / 3_600_000.0
                var result by rememberSaveable { mutableStateOf("") }
                var engine by rememberSaveable { mutableStateOf("") }
                var isAi by rememberSaveable { mutableStateOf(false) }
                var pending by rememberSaveable { mutableStateOf(false) }
                var note by rememberSaveable { mutableStateOf("") }
                val scope = rememberCoroutineScope()
                CoachHint("No toxic positivity: here is your actual evidence, from your own checklist and submission pack.")
                SurfaceCard(padding = PaddingValues(16.dp), borderColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        IconTile(Icons.Rounded.Favorite, tint = MaterialTheme.colorScheme.tertiary, size = 38.dp)
                        Text(
                            if (mirror.percentile >= 56) "You're further than you think" else "You have more than you feel",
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
                    Spacer(Modifier.height(6.dp))
                    Text("Judge criteria you've started", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(4.dp))
                    mirror.rubric.forEach { r ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(if (r.ready) "\u2713" else "\u25cb", color = if (r.ready) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold)
                            Text("${r.label}: ${r.proof}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(mirror.nudge, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(6.dp))
                    Text(mirror.nextAction, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GhostButton("Open progress mirror", onOpenProgress, Modifier.weight(1f), tint = MaterialTheme.colorScheme.onSurface)
                    PrimaryButton(
                        text = if (pending) "Thinking…" else "Give me a reality check",
                        onClick = {
                            val fallback = buildString {
                                appendLine("### What you already have")
                                if (mirror.strengths.isEmpty()) appendLine("- A blank page and a clear next tiny step — that still counts as a start.")
                                mirror.strengths.forEach { appendLine("- $it") }
                                appendLine()
                                appendLine("### Next tiny step")
                                appendLine(mirror.nextAction)
                            }.trim()
                            result = fallback
                            isAi = false
                            engine = ""
                            note = ""
                            pending = true
                            scope.launch {
                                runCatching { appVm.askCoach(CoachPrompts.realityCheck(settings, mirror, hours)) }
                                    .onSuccess {
                                        result = it.text
                                        engine = it.engine
                                        isAi = true
                                    }
                                    .onFailure {
                                        note = "AI is unavailable right now (${it.message?.take(120) ?: "no connection"}). Showing the built-in reality check."
                                    }
                                pending = false
                            }
                        },
                        modifier = Modifier.weight(1.4f),
                        enabled = !pending,
                        loading = pending,
                    )
                }
                if (note.isNotBlank()) CoachErrorCard(note)
                CoachResultCard(
                    text = result,
                    engine = engine,
                    isAi = isAi,
                    pending = pending && result.isNotBlank(),
                    pendingLabel = "Buddy is reading your evidence… the built-in check is below.",
                    footerLabel = "Built-in check from your real checklist and submission pack · works offline.",
                )
            }
        }
    }
}

@Composable
private fun TriageCard(
    icon: ImageVector,
    tint: Color,
    title: String,
    body: String,
    action: String,
    onClick: () -> Unit,
) {
    SurfaceCard(onClick = onClick, padding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconTile(icon, tint = tint, size = 44.dp)
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
            Text(action, style = MaterialTheme.typography.labelMedium, color = tint, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(6.dp))
        Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

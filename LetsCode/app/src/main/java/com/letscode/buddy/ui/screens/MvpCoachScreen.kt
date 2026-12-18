package com.letscode.buddy.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Architecture
import androidx.compose.material.icons.rounded.AutoAwesome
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.letscode.buddy.ai.CoachPrompts
import com.letscode.buddy.core.CoachLogic
import com.letscode.buddy.ui.AppViewModel
import com.letscode.buddy.ui.components.BuddyTextField
import com.letscode.buddy.ui.components.IconTile
import com.letscode.buddy.ui.components.Pill
import com.letscode.buddy.ui.components.PrimaryButton
import com.letscode.buddy.ui.components.SurfaceCard
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.ceil

internal fun availableBuildMs(startAt: Long, deadlineAt: Long, now: Long): Long {
    if (deadlineAt <= 0L) return 0L
    val start = if (startAt > now) startAt else now
    return (deadlineAt - start).coerceAtLeast(0L)
}

/** Idea → scoped MVP: time-aware plan, one-line pitch and a cut list. Built-in plan first, AI polish second. */
@Composable
fun MvpCoachScreen(appVm: AppViewModel, onBack: () -> Unit) {
    val settings by appVm.settings.collectAsStateWithLifecycle()
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(30_000)
            value = System.currentTimeMillis()
        }
    }
    val scope = rememberCoroutineScope()
    var idea by rememberSaveable { mutableStateOf(settings.projectIdea) }
    var stack by rememberSaveable { mutableStateOf(settings.projectStack.ifBlank { settings.interests }) }
    var skill by rememberSaveable { mutableStateOf(CoachLogic.normalizeSkill(settings.skillLevel)) }
    var result by rememberSaveable { mutableStateOf("") }
    var engine by rememberSaveable { mutableStateOf("") }
    var isAi by rememberSaveable { mutableStateOf(false) }
    var pending by rememberSaveable { mutableStateOf(false) }
    var note by rememberSaveable { mutableStateOf("") }

    val available = availableBuildMs(settings.startAt, settings.deadlineAt, now)
    val beforeKickoff = settings.startAt > now && settings.startAt > 0L
    val timeLabel = when {
        settings.deadlineAt <= 0L -> "Set your deadline in Settings → Your profile"
        available <= 0L -> "Deadline has passed"
        beforeKickoff -> "24h build window · clock starts at kickoff (${CoachLogic.fmtSpan(settings.startAt - now)} away)"
        else -> "${CoachLogic.fmtSpan(available)} build time left"
    }

    CoachScaffold(title = "Idea → scoped MVP", overline = "HACKATHON HQ · BUILD COACH", onBack = onBack) {
        CoachHint("First-timers over-scope. Type your idea and Buddy turns the real time left into a one-line pitch, a timed build plan and a cut-this-if-behind list. The plan respects the HACKNITE rule: build during the 24-hour window.")
        SurfaceCard(padding = PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconTile(Icons.Rounded.AutoAwesome, tint = MaterialTheme.colorScheme.primary, size = 38.dp)
                Column(Modifier.weight(1f)) {
                    Text("Your time left", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(timeLabel, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                }
                Pill(
                    text = if (available <= 0L) "CLOSED" else CoachLogic.fmtHours(available / 3_600_000.0),
                    tint = if (available <= 0L) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    container = (if (available <= 0L) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary).copy(alpha = 0.14f),
                )
            }
            Spacer(Modifier.height(12.dp))
            BuddyTextField(
                value = idea,
                onValueChange = { idea = it.take(500) },
                modifier = Modifier.fillMaxWidth(),
                placeholder = "e.g. an agent that reads a folder of messy receipts and makes a monthly ledger",
                singleLine = false,
                minLines = 3,
                maxLines = 6,
                textStyle = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(8.dp))
            BuddyTextField(
                value = stack,
                onValueChange = { stack = it.take(120) },
                modifier = Modifier.fillMaxWidth(),
                placeholder = "Stack you know (e.g. Python, React, Google Sheets, no-code)",
                textStyle = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(10.dp))
            Text("Experience", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            CoachChipRow(CoachLogic.SKILL_LEVELS, skill, { skill = it })
            Spacer(Modifier.height(12.dp))
            PrimaryButton(
                text = if (pending) "Scoping…" else "Scope my idea",
                onClick = {
                    val q = idea.trim()
                    if (q.length < 8) return@PrimaryButton
                    val snapshot = settings.copy(projectIdea = q, projectStack = stack.trim(), skillLevel = skill)
                    appVm.updateProjectIdea(q, stack.trim())
                    // Instant deterministic plan so there is never a blank screen.
                    result = CoachLogic.mvpMarkdown(q, available, skill, stack, if (snapshot.track == "Team") snapshot.teamSize else 1)
                    isAi = false
                    engine = ""
                    note = ""
                    pending = true
                    scope.launch {
                        runCatching { appVm.askCoach(CoachPrompts.mvp(snapshot, q, available / 3_600_000.0)) }
                            .onSuccess {
                                result = it.text
                                engine = it.engine
                                isAi = true
                            }
                            .onFailure {
                                note = "AI is unavailable right now (${it.message?.take(120) ?: "no connection"}). Showing the built-in plan."
                            }
                        pending = false
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = idea.trim().length >= 8 && !pending,
                loading = pending,
            )
            Spacer(Modifier.height(6.dp))
            CoachHint("Tip: describe the input and the result you want. “Receipt folder → monthly ledger” beats “help people”.")
        }

        if (note.isNotBlank()) CoachErrorCard(note)
        CoachResultCard(
            text = result,
            engine = engine,
            isAi = isAi,
            pending = pending && result.isNotBlank(),
            pendingLabel = "Buddy is polishing the plan with AI… you can read the built-in plan below.",
            footerLabel = "Built-in plan from your clock, skill level and stack · works offline, no AI needed.",
        )
        if (result.isBlank()) {
            SurfaceCard(padding = PaddingValues(16.dp)) {
                Text("Your plan will appear here.", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(4.dp))
                CoachHint("It always starts with a built-in plan (pitch, timed blocks, cut list) and then upgrades to AI if Buddy can reach a model.")
            }
        }
    }
}

/** "What can I realistically build in the time left?" — three scoped-down options. */
@Composable
fun RealisticCoachScreen(appVm: AppViewModel, onBack: () -> Unit) {
    val settings by appVm.settings.collectAsStateWithLifecycle()
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(30_000)
            value = System.currentTimeMillis()
        }
    }
    val scope = rememberCoroutineScope()
    val available = availableBuildMs(settings.startAt, settings.deadlineAt, now)
    val autoHours = if (available > 0L) (available / 3_600_000.0) else 12.0
    var hoursText by rememberSaveable { mutableStateOf(ceil(autoHours).toInt().coerceAtLeast(1).toString()) }
    var stack by rememberSaveable { mutableStateOf(settings.projectStack.ifBlank { settings.interests }) }
    var skill by rememberSaveable { mutableStateOf(CoachLogic.normalizeSkill(settings.skillLevel)) }
    var result by rememberSaveable { mutableStateOf("") }
    var engine by rememberSaveable { mutableStateOf("") }
    var isAi by rememberSaveable { mutableStateOf(false) }
    var pending by rememberSaveable { mutableStateOf(false) }
    var note by rememberSaveable { mutableStateOf("") }
    val hours = hoursText.toDoubleOrNull()?.coerceIn(0.25, 48.0) ?: 0.0

    CoachScaffold(title = "Realistic build", overline = "HACKATHON HQ · SCOPE", onBack = onBack) {
        CoachHint("At hour 8 everything feels possible. Pick the version that actually fits the clock. Tell Buddy how many hours you really have (sleep included) and what you're comfortable with.")
        SurfaceCard(padding = PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconTile(Icons.Rounded.Architecture, tint = MaterialTheme.colorScheme.secondary, size = 38.dp)
                Column(Modifier.weight(1f)) {
                    Text("Clock", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        when {
                            available <= 0L -> "No active build window"
                            settings.startAt > now -> "24h window at kickoff"
                            else -> "${CoachLogic.fmtSpan(available)} until submission"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            BuddyTextField(
                value = hoursText,
                onValueChange = { v -> hoursText = v.filter { it.isDigit() || it == '.' }.take(4) },
                modifier = Modifier.fillMaxWidth(),
                placeholder = "Hours you can realistically work (e.g. 8)",
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal,
                ),
                textStyle = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(8.dp))
            BuddyTextField(
                value = stack,
                onValueChange = { stack = it.take(120) },
                modifier = Modifier.fillMaxWidth(),
                placeholder = "Stack you know (Python, React, n8n, spreadsheets…)",
                textStyle = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(10.dp))
            Text("Experience", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            CoachChipRow(CoachLogic.SKILL_LEVELS, skill, { skill = it })
            Spacer(Modifier.height(12.dp))
            PrimaryButton(
                text = if (pending) "Thinking…" else "Show 3 realistic options",
                onClick = {
                    if (hours <= 0.0) return@PrimaryButton
                    val snapshot = settings.copy(projectStack = stack.trim(), skillLevel = skill)
                    appVm.updateProjectIdea(settings.projectIdea, stack.trim())
                    result = CoachLogic.realisticMarkdown(hours, skill, stack)
                    isAi = false
                    engine = ""
                    note = ""
                    pending = true
                    scope.launch {
                        runCatching { appVm.askCoach(CoachPrompts.realistic(snapshot, hours, stack.trim())) }
                            .onSuccess {
                                result = it.text
                                engine = it.engine
                                isAi = true
                            }
                            .onFailure {
                                note = "AI is unavailable right now (${it.message?.take(120) ?: "no connection"}). Showing the built-in options."
                            }
                        pending = false
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = hours > 0.0 && !pending,
                loading = pending,
            )
        }
        if (note.isNotBlank()) CoachErrorCard(note)
        CoachResultCard(
            text = result,
            engine = engine,
            isAi = isAi,
            pending = pending && result.isNotBlank(),
            pendingLabel = "Buddy is tailoring the options… the built-in options are below.",
            footerLabel = "Built-in options from the hours, skill and stack you entered · works offline.",
        )
        if (result.isBlank()) {
            SurfaceCard(padding = PaddingValues(16.dp)) {
                Text("Three options, from safe win to stretch", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(4.dp))
                CoachHint("Option 1 is a one-task agent. Option 2 adds a tiny interface. Option 3 is only if you're ahead. Each one says what to skip.")
            }
        }
    }
}

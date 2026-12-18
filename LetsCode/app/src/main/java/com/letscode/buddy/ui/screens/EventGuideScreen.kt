package com.letscode.buddy.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.letscode.buddy.ai.CoachPrompts
import com.letscode.buddy.core.CoachLogic
import com.letscode.buddy.core.HackNiteEvent
import com.letscode.buddy.core.TimeFmt
import com.letscode.buddy.core.TimeZones
import com.letscode.buddy.ui.AppViewModel
import com.letscode.buddy.ui.ShareUtils
import com.letscode.buddy.ui.components.BuddyTextField
import com.letscode.buddy.ui.components.GhostButton
import com.letscode.buddy.ui.components.IconTile
import com.letscode.buddy.ui.components.Pill
import com.letscode.buddy.ui.components.PrimaryButton
import com.letscode.buddy.ui.components.SurfaceCard
import kotlinx.coroutines.launch

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun EventGuideScreen(
    appVm: AppViewModel,
    onBack: () -> Unit,
    onAskBuddy: (String) -> Unit = {},
) {
    val settings by appVm.settings.collectAsStateWithLifecycle()
    val schedules by appVm.schedules.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val uri = LocalUriHandler.current
    val zone = TimeZones.zoneFor(settings.timezoneId)
    var tab by rememberSaveable { mutableStateOf(0) }
    val tabs = listOf("At a glance", "Schedule", "Rules", "Submit & win", "Contacts")

    CoachScaffold(title = "HACKNITE in plain English", overline = "Hackathon HQ \u00b7 Event guide", onBack = onBack) {
        CoachHint("Never done a buildathon? Pick a topic below. Official times are always UTC; local times use your phone's time zone.")
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            tabs.forEachIndexed { index, label ->
                FilterChip(
                    selected = tab == index,
                    onClick = { tab = index },
                    label = { Text(label) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                        selectedLabelColor = MaterialTheme.colorScheme.primary,
                    ),
                )
            }
        }

        if (tab == 0) {
            SurfaceCard(padding = PaddingValues(16.dp), borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.36f)) {
                Text("HACKNITE 2026 at a glance", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(8.dp))
                GuideLine("What", "A 24-hour online hackathon (a \u201cbuildathon\u201d) for Gen AI agents. You build an AI agent that solves a problem you choose yourself \u2014 there is no given problem statement.")
                GuideLine("When", "Kickoff Saturday 19 December 2026 at 20:00 UTC. Submission closes Sunday 20 December 2026 at 20:00 UTC. The clock runs 24 hours and does not pause.")
                GuideLine("Your time", "Kickoff: ${TimeFmt.formatDateTime(HackNiteEvent.START_AT, zone)} \u00b7 Deadline: ${TimeFmt.formatDateTime(HackNiteEvent.DEADLINE_AT, zone)} (${TimeZones.label(zone)}).")
                GuideLine("Where", "Fully online at hacknite-three.vercel.app.")
                GuideLine("Who", "Solo builders, or teams of up to 4. Every member must be named at registration.")
                GuideLine("Cost", "Free. No card needed.")
                GuideLine("Prize", "One prize: a CommandCode subscription worth \$10. A solo winner gets one; every member of a winning team gets one of their own. No cash.")
            }
            SurfaceCard(padding = PaddingValues(15.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    IconTile(Icons.Rounded.Event, tint = MaterialTheme.colorScheme.primary, size = 40.dp)
                    Column(Modifier.weight(1f)) {
                        Text("Put the schedule on your phone", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                        Text("Kickoff, checkpoints and deadline warnings as a calendar file.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(10.dp))
                PrimaryButton(
                    text = "Export schedule (.ics)",
                    onClick = { ShareUtils.exportCalendar(context, settings, schedules) },
                    modifier = Modifier.fillMaxWidth(),
                    icon = Icons.Rounded.Schedule,
                )
            }
            GhostButton(
                text = "Next: the 24 hours, step by step \u2192",
                onClick = { tab = 1 },
                modifier = Modifier.fillMaxWidth(),
                tint = MaterialTheme.colorScheme.primary,
                container = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
            )
        }

        if (tab == 1) {
            GuideSection(
                "The 24 hours, step by step",
                listOf(
                    "Sat 23:00 UTC \u2014 Checkpoint 1: your agent finishes one full task by itself.",
                    "Sun 02:00 UTC \u2014 Checkpoint 2: freeze the feature list, make the demo path reliable.",
                    "Sun 08:00 UTC \u2014 Halfway mark: post blockers, use the Resources page, cut what cannot ship.",
                    "Sun 19:00 UTC \u2014 Final hour: write the build note, record the demo, push your repository.",
                    "Sun 20:00 UTC \u2014 Submissions close. Hard deadline. No late entries.",
                ),
            )
            SurfaceCard(padding = PaddingValues(16.dp)) {
                Text("Official schedule in ${TimeZones.label(zone)}", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                HackNiteEvent.MILESTONES.forEachIndexed { index, m ->
                    val isPast = m.at <= System.currentTimeMillis()
                    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 5.dp)) {
                        Box(
                            Modifier
                                .padding(top = 5.dp)
                                .size(8.dp)
                                .clip(androidx.compose.foundation.shape.CircleShape)
                                .background(if (isPast) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary),
                        )
                        Column(Modifier.weight(1f)) {
                            Text(m.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                            Text("UTC: ${m.utc}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(TimeFmt.formatDateTime(m.at, zone), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1)
                            Text(TimeFmt.relative(m.at), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        if (tab == 2) {
            GuideSection(
                "Tracks, teams and the freewill problem",
                listOf(
                    "Pick Solo or Team at registration. Your track is final. Team = up to 4 people, every member named at registration.",
                    "Teams cannot add or replace members after kickoff. One person cannot be on two teams. Every member must contribute.",
                    "You write the problem yourself \u2014 specific and testable. \u201cHelp people\u201d is vague; \u201cread a messy receipt folder and make a sorted monthly ledger\u201d works.",
                    "You can sharpen the statement during the build, but cannot change it to a different problem after submissions close.",
                    "Give a working email at registration \u2014 it is the only channel for judging and reward messages.",
                ),
            )
            GuideSection(
                "Build rules (the short version)",
                listOf(
                    "All agent logic, prompts and interface work must be made during the 24-hour window (Sat 19 Dec 20:00 UTC \u2192 Sun 20 Dec 20:00 UTC).",
                    "Open-source libraries, model APIs, hosted services and public data are allowed. Templates and boilerplate are allowed if disclosed in the build note.",
                    "Submitting an existing product or pre-built agent as new work is not allowed.",
                    "You keep ownership; you allow HACKNITE to show your project name, description and demo to promote the event.",
                    "No unlawful, harmful or deceptive content. HACKNITE may ask for repo history, commit timestamps, a walkthrough or a recorded demo \u2014 refusing can lead to disqualification.",
                ),
            )
            GuideSection(
                "Disqualification (avoid these)",
                listOf(
                    "Work built before the window, not disclosed; plagiarism or using another person's project without credit.",
                    "Faked commits, demos or proof; a build note that overstates what the agent does.",
                    "Harassment; breaking the rules or a tool provider's terms; refusing a proof check.",
                ),
            )
        }

        if (tab == 3) {
            GuideSection(
                "What you actually submit",
                listOf(
                    "Repository link \u2014 open to judges (or clearly shown in the demo).",
                    "Demo link \u2014 shows the agent doing the task by itself. Test it in a private window; a private/broken demo is replaced by your build note.",
                    "Short build note \u2014 problem, what the agent does, what you built in the 24-hour window, templates/boilerplate used, what's unfinished. Never overstate it.",
                    "Use the official submission form before Sunday 20:00 UTC. The form timestamp is the official record. Late or incomplete entries are not reviewed.",
                ),
            )
            GuideSection(
                "Judging, feedback and prize",
                listOf(
                    "Round 1 \u2014 AI screening: every valid entry is scored on problem clarity, agent behaviour, technical execution and originality.",
                    "Round 2 \u2014 Management review: the shortlist is read and the demo run where possible; they decide the winners.",
                    "Judges' decisions are final. Every valid submission gets written feedback, even if it does not pass Round 1.",
                    "Prize: one CommandCode subscription worth \$10. Solo winner gets one; each member of a winning team gets one. No cash or other credit.",
                ),
            )
            GhostButton(
                text = "Cheat sheet: what a judge looks for \u2192",
                onClick = { onAskBuddy("Explain how HACKNITE judging works like I've never done a hackathon.") },
                modifier = Modifier.fillMaxWidth(),
                tint = MaterialTheme.colorScheme.secondary,
                container = MaterialTheme.colorScheme.secondary.copy(alpha = 0.12f),
                icon = Icons.Rounded.AutoAwesome,
            )
        }

        if (tab == 4) {
            SurfaceCard(padding = PaddingValues(16.dp)) {
                Text("Official contacts (the only ones)", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                GuideLink("Website \u00b7 hacknite-three.vercel.app") { runCatching { uri.openUri(HackNiteEvent.WEBSITE) } }
                GuideLink("Email \u00b7 ${HackNiteEvent.EMAIL}") { runCatching { uri.openUri("mailto:${HackNiteEvent.EMAIL}") } }
                GuideLink("Discord \u00b7 discord.gg/jKFhDgPSB") { runCatching { uri.openUri(HackNiteEvent.DISCORD) } }
                GuideLink("Instagram \u00b7 @hacknite_htg") { runCatching { uri.openUri(HackNiteEvent.INSTAGRAM) } }
                Spacer(Modifier.height(8.dp))
                CoachHint("Full rules are on the Terms page of the official site. The site may change the schedule, judges or prize with notice by email to registered participants. The bundled handbook lives in Docs.")
            }
            SurfaceCard(padding = PaddingValues(16.dp)) {
                Text("Still unsure? Ask Buddy", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                CoachHint("With the HACKNITE handbook active, answers cite the page. Without it, Buddy answers generally and says so.")
                Spacer(Modifier.height(10.dp))
                PrimaryButton(
                    text = "Explain the judging like I'm new",
                    onClick = { onAskBuddy("Explain how HACKNITE judging works like I've never done a hackathon.") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    com.letscode.buddy.ui.components.GhostButton(
                        text = "What do I submit?",
                        onClick = { onAskBuddy("What exactly do I need to submit for HACKNITE, and by when?") },
                        modifier = Modifier.weight(1f),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                    com.letscode.buddy.ui.components.GhostButton(
                        text = "What's the prize?",
                        onClick = { onAskBuddy("What is the HACKNITE prize and who gets it?") },
                        modifier = Modifier.weight(1f),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

@Composable
private fun GuideLine(label: String, value: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 3.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 1.dp))
        Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun GuideSection(title: String, bullets: List<String>) {
    SurfaceCard(padding = PaddingValues(16.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(8.dp))
        bullets.forEachIndexed { i, b ->
            if (i > 0) Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("\u2022", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                Text(b, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun GuideLink(label: String, onClick: () -> Unit) {
    SurfaceCard(onClick = onClick, padding = PaddingValues(horizontal = 12.dp, vertical = 10.dp), shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)) {
        Text(label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    }
}

/** 10-minute just-in-time crash courses. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun CrashCoursesScreen(appVm: AppViewModel, onBack: () -> Unit) {
    val settings by appVm.settings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val topics = CoachPrompts.COURSE_TOPICS.split(",").map { it.trim() }.filter { it.isNotBlank() }
    var topic by rememberSaveable { mutableStateOf(topics.first()) }
    var custom by rememberSaveable { mutableStateOf("") }
    var result by rememberSaveable { mutableStateOf("") }
    var engine by rememberSaveable { mutableStateOf("") }
    var isAi by rememberSaveable { mutableStateOf(false) }
    var pending by rememberSaveable { mutableStateOf(false) }
    var note by rememberSaveable { mutableStateOf("") }
    val chosen = custom.trim().ifBlank { topic }

    CoachScaffold(title = "10-minute crash courses", overline = "HACKATHON HQ · LEARN JUST IN TIME", onBack = onBack) {
        CoachHint("Never used it before? Pick one topic. You get a mental model, the four things that matter, a tiny exercise in your stack and a way to check you got it — sized for a buildathon, not a semester.")
        SurfaceCard(padding = PaddingValues(16.dp)) {
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                topics.forEach { t ->
                    FilterChip(
                        selected = custom.isBlank() && topic == t,
                        onClick = {
                            topic = t
                            custom = ""
                        },
                        label = { Text(t) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                            selectedLabelColor = MaterialTheme.colorScheme.primary,
                        ),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            BuddyTextField(
                value = custom,
                onValueChange = { custom = it.take(60) },
                modifier = Modifier.fillMaxWidth(),
                placeholder = "Or type another topic (e.g. WebSockets, SQL, Streamlit)",
                textStyle = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(12.dp))
            PrimaryButton(
                text = if (pending) "Preparing your 10 minutes…" else "Teach me “$chosen” in 10 minutes",
                onClick = {
                    if (chosen.isBlank()) return@PrimaryButton
                    result = CoachLogic.courseFallback(chosen)
                    isAi = false
                    engine = ""
                    note = ""
                    pending = true
                    scope.launch {
                        runCatching { appVm.askCoach(CoachPrompts.tutorial(chosen, settings)) }
                            .onSuccess {
                                result = it.text
                                engine = it.engine
                                isAi = true
                            }
                            .onFailure {
                                note = "AI is unavailable right now (${it.message?.take(120) ?: "no connection"}). Showing the built-in crash course."
                            }
                        pending = false
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = chosen.isNotBlank() && !pending,
                loading = pending,
            )
        }
        if (note.isNotBlank()) CoachErrorCard(note)
        CoachResultCard(
            text = result,
            engine = engine,
            isAi = isAi,
            pending = pending && result.isNotBlank(),
            pendingLabel = "Buddy is preparing the crash course… the built-in lesson is below.",
            footerLabel = "Built-in crash course · works offline, no AI needed.",
        )
        if (result.isBlank()) {
            SurfaceCard(padding = PaddingValues(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    IconTile(Icons.Rounded.School, tint = MaterialTheme.colorScheme.secondary, size = 40.dp)
                    Text("Pick a topic and Buddy will build a 0–10 minute lesson around your stack and skill level.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

package com.letscode.buddy.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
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
import com.letscode.buddy.ui.components.IconTile
import com.letscode.buddy.ui.components.Pill
import com.letscode.buddy.ui.components.PrimaryButton
import com.letscode.buddy.ui.components.SurfaceCard
import kotlinx.coroutines.launch

/** Plain-language HACKNITE 2026 explainer, built from the official facts in the sample handbook. */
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

    CoachScaffold(title = "HackNite in plain English", overline = "HACKATHON HQ · EVENT GUIDE", onBack = onBack) {
        CoachHint("Never done a buildathon? Here is the whole event as a short story: what it is, the rules that matter, how the 24 hours run, what to submit and how you win. Official times are always in UTC.")
        SurfaceCard(padding = PaddingValues(16.dp), borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)) {
            Text("HACKNITE 2026 at a glance", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(6.dp))
            GuideLine("What", "A 24-hour online hackathon (a “buildathon”) for Gen AI agents. You build an AI agent that solves a problem you choose yourself — there is no given problem statement.")
            GuideLine("When", "Kickoff Saturday 19 December 2026 at 20:00 UTC. Submission closes Sunday 20 December 2026 at 20:00 UTC. The clock runs 24 hours and does not pause.")
            GuideLine("In your time zone", "Kickoff: ${TimeFmt.formatDateTime(HackNiteEvent.START_AT, zone)} · Deadline: ${TimeFmt.formatDateTime(HackNiteEvent.DEADLINE_AT, zone)} (${TimeZones.label(zone)}).")
            GuideLine("Where", "Fully online. Kickoff, support and submission all happen online at hacknite-three.vercel.app.")
            GuideLine("Who", "Solo builders, or teams of up to 4 people. Every team member must be named at registration.")
            GuideLine("Cost", "Free. No card needed.")
            GuideLine("Prize", "One prize: a CommandCode subscription worth \$10. A solo winner gets one; every member of a winning team gets one of their own. No cash, no other credit.")
            Spacer(Modifier.height(8.dp))
            PrimaryButton(
                text = "Export schedule to calendar (.ics)",
                onClick = { ShareUtils.exportCalendar(context, settings, schedules) },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        GuideSection(
            "The 24 hours, step by step",
            listOf(
                "Saturday 20:00 UTC — Kickoff. The clock starts for everyone. Register and declare your problem if you haven't already.",
                "Saturday 23:00 UTC — Checkpoint 1: your agent should finish one full task by itself.",
                "Sunday 02:00 UTC — Checkpoint 2: freeze the feature list and make the demo path reliable.",
                "Sunday 08:00 UTC — Halfway mark: support pass. Post blockers, use the Resources page, cut what cannot ship.",
                "Sunday 19:00 UTC — Final hour: write the build note, record the demo, push your repository.",
                "Sunday 20:00 UTC — Submissions close. Hard deadline. No late entries.",
            ),
        )

        SurfaceCard(padding = PaddingValues(16.dp)) {
            Text("Official schedule in ${TimeZones.label(zone)}", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(4.dp))
            CoachHint("All official times are UTC; local times below use your phone's time zone.")
            Spacer(Modifier.height(8.dp))
            HackNiteEvent.MILESTONES.forEach { m ->
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 5.dp)) {
                    Pill(
                        text = TimeFmt.formatDateTime(m.at, zone),
                        tint = MaterialTheme.colorScheme.primary,
                        container = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(m.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                        Text("UTC: ${m.utc}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        GuideSection(
            "Tracks, teams and the freewill problem",
            listOf(
                "Tracks: pick Solo or Team at registration. Your track is final. Team track is up to 4 people; every member must be named at registration.",
                "Teams cannot add or replace members after kickoff, and one person cannot be on two teams. Every team member must contribute.",
                "You write the problem yourself at registration or before kickoff. It must be specific and testable: “help people” is too vague; “read a messy receipt folder and make a sorted monthly ledger” works.",
                "You can sharpen the statement during the build but cannot change it to a different problem after submissions close.",
                "Give a working email at registration — it is the only channel for judging and reward messages.",
            ),
        )

        GuideSection(
            "What you actually submit",
            listOf(
                "Repository link — your code repository, open to judges (or clearly shown in the demo).",
                "Demo link — a working demo or recorded demo showing the agent doing the task by itself. Test it in a private window. A private/broken demo is replaced by your written build note.",
                "Short build note — the problem, what your agent does, what you built during the 24-hour window, templates/boilerplate used, and what is not finished. Never overstate what it does.",
                "Submit through the official submission form before Sunday 20:00 UTC. The form timestamp is the official record. Late or incomplete entries are not reviewed.",
            ),
        )

        GuideSection(
            "Build rules (the short version)",
            listOf(
                "All agent logic, prompts and interface work must be made during the 24-hour window (Sat 19 Dec 20:00 UTC → Sun 20 Dec 20:00 UTC).",
                "Open-source libraries, model APIs, hosted services and public data are allowed. Templates and boilerplate are allowed if you say so in the build note.",
                "Submitting an existing product or pre-built agent as new work is not allowed. Undisclosed pre-existing work can get an entry removed.",
                "You keep ownership of your work; you allow HACKNITE to show your project name, description and demo to promote the event.",
                "No unlawful, harmful or deceptive content. HACKNITE may ask for repo history, commit timestamps, a live walkthrough or a recorded demo — refusing a check can lead to disqualification.",
            ),
        )

        GuideSection(
            "Judging, feedback and prize",
            listOf(
                "Round 1 — AI screening. Every valid entry is scored on four points: problem clarity, agent behaviour, technical execution and originality.",
                "Round 2 — Management review. The shortlist is checked by the management team: they read the build note, run the demo where possible and decide the winners.",
                "Judges' decisions are final. Scores are not published one by one, but every valid submission gets written feedback, even if it does not pass Round 1.",
                "A demo that is private or broken at review time is replaced by the written build note.",
                "Prize: one CommandCode subscription worth \$10. Solo winner gets one; each member of a winning team gets one. No cash or other credit. Disqualified entries get no prize and no feedback.",
            ),
        )

        GuideSection(
            "Disqualification (avoid these)",
            listOf(
                "Work built before the event window, not disclosed; plagiarism or using another person's project without credit.",
                "Faked commits, demos or proof; a build note that overstates what the agent does.",
                "Harassment of participants, judges or organisers; breaking the rules or a tool provider's terms; refusing a proof check.",
            ),
        )

        SurfaceCard(padding = PaddingValues(16.dp)) {
            Text("Official contacts (the only ones)", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(6.dp))
            GuideLink("Website · hacknite-three.vercel.app") { runCatching { uri.openUri(HackNiteEvent.WEBSITE) } }
            GuideLink("Email · ${HackNiteEvent.EMAIL}") { runCatching { uri.openUri("mailto:${HackNiteEvent.EMAIL}") } }
            GuideLink("Discord · discord.gg/jKFhDgPSB") { runCatching { uri.openUri(HackNiteEvent.DISCORD) } }
            GuideLink("Instagram · @hacknite_htg") { runCatching { uri.openUri(HackNiteEvent.INSTAGRAM) } }
            Spacer(Modifier.height(6.dp))
            CoachHint("Full rules are on the Terms page of the official site. The site may change the schedule, judges or prize structure if needed, with notice by email to registered participants. The bundled handbook lives in Docs.")
        }

        SurfaceCard(padding = PaddingValues(16.dp)) {
            Text("Still unsure? Ask Buddy", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(4.dp))
            CoachHint("With the HACKNITE handbook loaded, answers cite the page. Without it, Buddy answers generally and says so.")
            Spacer(Modifier.height(8.dp))
            PrimaryButton(
                text = "Explain the judging like I'm new",
                onClick = { onAskBuddy("Explain how HACKNITE judging works like I've never done a hackathon.") },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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

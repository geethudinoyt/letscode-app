package com.letscode.buddy.ui.onboarding

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.letscode.buddy.core.ROLES
import com.letscode.buddy.core.TimeFmt
import com.letscode.buddy.data.AppSettings
import com.letscode.buddy.ui.components.BuddyOrb
import com.letscode.buddy.ui.components.BuddyTextField
import com.letscode.buddy.ui.components.DateTimeField
import com.letscode.buddy.ui.components.IconTile
import com.letscode.buddy.ui.components.OrbMode
import com.letscode.buddy.ui.components.Overline
import com.letscode.buddy.ui.components.PrimaryButton
import com.letscode.buddy.ui.components.Pill
import com.letscode.buddy.ui.components.SurfaceCard
import com.letscode.buddy.ui.theme.JetBrainsMono

@Composable
fun OnboardingScreen(
    initial: AppSettings,
    onDone: (
        name: String, role: String, eventName: String, startAt: Long, deadlineAt: Long, wakeOnStart: Boolean,
        track: String, skillLevel: String, teamSize: Int, interests: String,
    ) -> Unit,
    onSkip: (() -> Unit)? = null,
) {
    val defaults = remember { defaultMoments() }
    var step by rememberSaveable { mutableIntStateOf(0) }
    var name by rememberSaveable { mutableStateOf(initial.name) }
    var eventName by rememberSaveable { mutableStateOf(initial.eventName.ifBlank { "HackNite 2026" }) }
    var startAt by rememberSaveable { mutableLongStateOf(if (initial.startAt > 0) initial.startAt else defaults.first) }
    var deadlineAt by rememberSaveable { mutableLongStateOf(if (initial.deadlineAt > 0) initial.deadlineAt else defaults.second) }
    var wakeOnStart by rememberSaveable { mutableStateOf(initial.wakeOnStart) }
    var track by rememberSaveable { mutableStateOf(com.letscode.buddy.core.CoachLogic.normalizeTrack(initial.track)) }
    var skillLevel by rememberSaveable { mutableStateOf(com.letscode.buddy.core.CoachLogic.normalizeSkill(initial.skillLevel)) }
    var teamSize by rememberSaveable { mutableIntStateOf(initial.teamSize.coerceIn(1, 4)) }
    var interests by rememberSaveable { mutableStateOf(initial.interests) }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 24.dp),
    ) {
        // Header: brand + progress dots
        Row(
            Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "</>",
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "LET'S CODE",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                letterSpacing = 2.sp,
            )
            Spacer(Modifier.weight(1f))
            StepDots(current = step, total = 4)
        }

        AnimatedContent(
            targetState = step,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            transitionSpec = {
                (slideInHorizontally { it / 4 } + fadeIn()) togetherWith (slideOutHorizontally { -it / 4 } + fadeOut())
            },
            label = "onboardingStep",
        ) { page ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = 16.dp),
            ) {
                when (page) {
                    0 -> WelcomePage()
                    1 -> AboutYouPage(
                        name = name,
                        onName = { name = it.take(28) },
                        eventName = eventName,
                        onEventName = { eventName = it.take(40) },
                    )
                    2 -> MomentsPage(
                        startAt = startAt,
                        onStart = { startAt = it },
                        deadlineAt = deadlineAt,
                        onDeadline = { deadlineAt = it },
                        wakeOnStart = wakeOnStart,
                        onWake = { wakeOnStart = it },
                    )
                    else -> HowYouBuildPage(
                        track = track,
                        onTrack = {
                            track = it
                            if (it == "Team" && teamSize < 2) teamSize = 2
                        },
                        teamSize = teamSize,
                        onTeamSize = { teamSize = it },
                        skillLevel = skillLevel,
                        onSkillLevel = { skillLevel = it },
                        interests = interests,
                        onInterests = { interests = it.take(120) },
                    )
                }
            }
        }

        // Footer actions
        Column(Modifier.fillMaxWidth().padding(bottom = 14.dp)) {
            when (step) {
                0 -> {
                    PrimaryButton(
                        text = "Set up my buddy",
                        onClick = { step = 1 },
                        modifier = Modifier.fillMaxWidth(),
                        icon = Icons.Rounded.ArrowForward,
                    )
                    if (onSkip != null) {
                        Spacer(Modifier.height(8.dp))
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Text(
                                "Back to the app",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable(onClick = onSkip)
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                            )
                        }
                    }
                }
                1 -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecondaryAction("Back", Modifier.weight(1f)) { step = 0 }
                    PrimaryButton(
                        text = "Next: key moments",
                        onClick = { step = 2 },
                        modifier = Modifier.weight(1.7f),
                    )
                }
                2 -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecondaryAction("Back", Modifier.weight(1f)) { step = 1 }
                    PrimaryButton(
                        text = "Next: how you build",
                        onClick = { step = 3 },
                        modifier = Modifier.weight(1.7f),
                    )
                }
                else -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PrimaryButton(
                        text = "Start hacking",
                        onClick = {
                            onDone(
                                name,
                                "Participant",
                                eventName.ifBlank { "My Hackathon" },
                                startAt,
                                deadlineAt,
                                wakeOnStart,
                                track,
                                skillLevel,
                                if (track == "Team") teamSize.coerceIn(2, 4) else 1,
                                interests.trim().take(120),
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                        icon = Icons.Rounded.AutoAwesome,
                    )
                    SecondaryAction("Back", Modifier.fillMaxWidth()) { step = 2 }
                }
            }
        }
    }
}

@Composable
private fun SecondaryAction(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun StepDots(current: Int, total: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(total) { i ->
            val w by animateDpAsState(if (i == current) 24.dp else 8.dp, label = "dot")
            Box(
                Modifier
                    .size(width = w, height = 8.dp)
                    .clip(CircleShape)
                    .background(
                        if (i == current) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.outline.copy(alpha = 0.7f),
                    ),
            )
        }
    }
}

@Composable
private fun WelcomePage() {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(10.dp))
        BuddyOrb(size = 150.dp, mode = OrbMode.SPEAKING)
        Spacer(Modifier.height(18.dp))
        Text(
            text = "Meet Buddy.\nYour hackathon wingman.",
            style = MaterialTheme.typography.displaySmall,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = "An AI companion for HACKNITE 2026: it answers questions (with page citations when you load the handbook), scopes your idea to the time left, coaches your pitch and calls you before deadlines.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 6.dp),
        )
        Spacer(Modifier.height(24.dp))
        FeatureRow(
            icon = Icons.Rounded.MenuBook,
            title = "Knows the event",
            body = "Load the HACKNITE handbook. Buddy finds the rule, time or prize in seconds, with the page.",
        )
        FeatureRow(
            icon = Icons.Rounded.PhoneInTalk,
            title = "Coaches the scary parts",
            body = "Idea \u2192 scoped MVP, stuck triage, pitch Q&A, progress mirror and submission panic mode.",
        )
        FeatureRow(
            icon = Icons.Rounded.Lock,
            title = "Connected, yet private",
            body = "Organizer alerts, cloud answers and a neural voice connect automatically. Your handbook stays on your phone.",
        )
    }
}

@Composable
private fun FeatureRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, body: String) {
    SurfaceCard(padding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            IconTile(icon, size = 46.dp, tint = MaterialTheme.colorScheme.secondary)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(2.dp))
                Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun AboutYouPage(
    name: String,
    onName: (String) -> Unit,
    eventName: String,
    onEventName: (String) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Overline("Step 1 · About you")
        Spacer(Modifier.height(8.dp))
        Text("Who's hacking?", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
        Spacer(Modifier.height(6.dp))
        Text(
            "Buddy uses your name to greet you on calls and to tailor the brief.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(22.dp))
        BuddyTextField(
            value = name,
            onValueChange = onName,
            placeholder = "First name or nickname",
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(22.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            Pill("PARTICIPANT", tint = MaterialTheme.colorScheme.secondary)
            Text(
                "This app is built for hackathon participants.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(22.dp))
        Text("Hackathon name", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        BuddyTextField(
            value = eventName,
            onValueChange = onEventName,
            placeholder = "e.g. HackNite 2026",
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun MomentsPage(
    startAt: Long,
    onStart: (Long) -> Unit,
    deadlineAt: Long,
    onDeadline: (Long) -> Unit,
    wakeOnStart: Boolean,
    onWake: (Boolean) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Overline("Step 2 · Key moments")
        Spacer(Modifier.height(8.dp))
        Text("When does it all happen?", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
        Spacer(Modifier.height(6.dp))
        Text(
            "HACKNITE is a 24-hour online buildathon for Gen AI agents. Buddy schedules kickoff and deadline calls plus a 24-hour autopilot plan of checkpoints, meals and breaks around these two moments. Times use your phone's time zone; the official schedule is in UTC. Fine-tune everything later in Plan.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(22.dp))
        DateTimeField(
            label = "Hackathon starts",
            valueMillis = startAt,
            onChange = {
                onStart(it)
                if (deadlineAt <= it) onDeadline(it + 24 * 60 * 60 * 1000L)
            },
            supporting = "Kickoff call at ${TimeFmt.formatClock(startAt)}",
        )
        Spacer(Modifier.height(14.dp))
        DateTimeField(
            label = "Submission deadline",
            valueMillis = deadlineAt,
            onChange = onDeadline,
            supporting = "Reminders ${TimeFmt.formatWeekday(deadlineAt)} at ${TimeFmt.formatClock(deadlineAt - 2 * 60 * 60 * 1000L)} and ${TimeFmt.formatClock(deadlineAt - 30 * 60 * 1000L)}",
        )
        Spacer(Modifier.height(18.dp))
        SurfaceCard(padding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("Wake me when it starts", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "Buddy rings at kickoff with a 20-second briefing. You'll need notification and exact-alarm access for reliable wake-ups.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = wakeOnStart,
                    onCheckedChange = onWake,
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
        Spacer(Modifier.height(12.dp))
        Text(
            "Buddy connects automatically for organizer alerts, cloud answers and the neural voice — nothing to pair. You can also download the offline Gemma 4 E2B brain in Settings (2.5 GB) for airplane mode.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun HowYouBuildPage(
    track: String,
    onTrack: (String) -> Unit,
    teamSize: Int,
    onTeamSize: (Int) -> Unit,
    skillLevel: String,
    onSkillLevel: (String) -> Unit,
    interests: String,
    onInterests: (String) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Overline("Step 3 of 3 \u00b7 How you build")
        Spacer(Modifier.height(8.dp))
        Text("Let's tune your coach.", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
        Spacer(Modifier.height(6.dp))
        Text(
            "These answers shape your first 30 minutes checklist, MVP plans and pitch coaching. Your HACKNITE track is final once registered \u2014 pick what you registered as.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(18.dp))
        Text("Track", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(
                Triple("Solo", Icons.Rounded.Person, "You build alone"),
                Triple("Team", Icons.Rounded.Groups, "Up to 4 people"),
            ).forEach { (option, icon, hint) ->
                val selected = track == option
                SurfaceCard(
                    onClick = { onTrack(option) },
                    modifier = Modifier.weight(1f),
                    padding = androidx.compose.foundation.layout.PaddingValues(14.dp),
                    borderColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                    color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.10f) else MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconTile(icon, tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, size = 36.dp)
                        Spacer(Modifier.weight(1f))
                        Icon(
                            if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                            contentDescription = if (selected) "$option selected" else "Select $option",
                            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(option, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                    Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (track == "Team") {
            Spacer(Modifier.height(12.dp))
            Text("Team size (max 4)", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(2, 3, 4).forEach { n ->
                    FilterChip(
                        selected = teamSize == n,
                        onClick = { onTeamSize(n) },
                        label = { Text("$n people") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                            selectedLabelColor = MaterialTheme.colorScheme.primary,
                        ),
                    )
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        Text("Experience", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            com.letscode.buddy.core.CoachLogic.SKILL_LEVELS.forEach { option ->
                val selected = skillLevel == option
                SurfaceCard(
                    onClick = { onSkillLevel(option) },
                    padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    borderColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                    color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.09f) else MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                        Icon(
                            if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                            contentDescription = null,
                            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp),
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                when (option) {
                                    com.letscode.buddy.core.CoachLogic.SKILL_BEGINNER -> "Beginner"
                                    com.letscode.buddy.core.CoachLogic.SKILL_SOME -> "Some experience"
                                    else -> "Experienced"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                when (option) {
                                    com.letscode.buddy.core.CoachLogic.SKILL_BEGINNER -> "First hackathon or first AI agent"
                                    com.letscode.buddy.core.CoachLogic.SKILL_SOME -> "I've built small projects before"
                                    else -> "I ship projects often"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        Text("What do you enjoy? (optional)", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        BuddyTextField(
            value = interests,
            onValueChange = onInterests,
            placeholder = "e.g. Python, web apps, prompts, design, demo video",
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "We'll add a first-30-minutes checklist to Plan and tune your idea plan to the time left.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** HACKNITE 2026 official window: 19 Dec 2026 20:00 UTC → 20 Dec 2026 20:00 UTC. */
private fun defaultMoments(): Pair<Long, Long> =
    com.letscode.buddy.core.HackNiteEvent.START_AT to com.letscode.buddy.core.HackNiteEvent.DEADLINE_AT

package com.letscode.buddy.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.letscode.buddy.core.CoachLogic
import com.letscode.buddy.core.FinderProfile
import com.letscode.buddy.core.TimeZones
import com.letscode.buddy.ui.AppViewModel
import com.letscode.buddy.ui.components.BuddyTextField
import com.letscode.buddy.ui.components.GhostButton
import com.letscode.buddy.ui.components.IconTile
import com.letscode.buddy.ui.components.Pill
import com.letscode.buddy.ui.components.PrimaryButton
import com.letscode.buddy.ui.components.SurfaceCard

/**
 * Team Finder for solo/remote participants: an opt-in profile on the event board, ranked matches
 * (complementary skills, shared interests, same time zone), ready-made icebreakers, role splits
 * and a one-tap hello that lands on the other phone as a Buddy notification. No emails shared.
 */
@Composable
fun TeamFinderScreen(appVm: AppViewModel, onBack: () -> Unit) {
    val settings by appVm.settings.collectAsStateWithLifecycle()
    val profiles by appVm.finderProfiles.collectAsStateWithLifecycle()
    val busy by appVm.finderBusy.collectAsStateWithLifecycle()
    val error by appVm.finderError.collectAsStateWithLifecycle()
    val notice by appVm.finderNotice.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current

    var editing by rememberSaveable { mutableStateOf(!settings.finderVisible) }
    var name by rememberSaveable { mutableStateOf(settings.name) }
    var skills by rememberSaveable { mutableStateOf(settings.finderSkills) }
    var interests by rememberSaveable { mutableStateOf(settings.finderInterests) }
    var timezone by rememberSaveable { mutableStateOf(settings.finderTimezone.ifBlank { TimeZones.zoneFor(settings.timezoneId).id }) }
    var bio by rememberSaveable { mutableStateOf(settings.finderBio) }
    var lookingFor by rememberSaveable { mutableStateOf(settings.finderLookingFor) }
    val waved = remember { mutableStateListOf<String>() }

    LaunchedEffect(Unit) { appVm.refreshTeamFinder() }

    val me = FinderProfile(
        deviceId = settings.deviceId,
        name = name.trim().ifBlank { settings.name.ifBlank { "Hacker" } },
        track = settings.track,
        skills = settings.finderSkills,
        interests = settings.finderInterests,
        timezone = settings.finderTimezone.ifBlank { TimeZones.zoneFor(settings.timezoneId).id },
        bio = settings.finderBio,
        lookingFor = settings.finderLookingFor,
        updatedAt = System.currentTimeMillis(),
    )
    val matches = remember(profiles, settings.deviceId, settings.finderSkills, settings.finderInterests, settings.finderTimezone) {
        CoachLogic.rankTeamFinder(me, profiles, System.currentTimeMillis())
    }

    CoachScaffold(title = "Team Finder", overline = "HACKATHON HQ · FIND TEAMMATES", onBack = onBack) {
        CoachHint("Remote and solo doesn't have to mean alone. Put up an opt-in profile (no email needed), see who complements your skills and time zone, copy a ready-made icebreaker and send a hello that arrives as a Buddy notification. HACKNITE teams are up to 4 people and the track you chose at registration is final.")
        if (settings.track == "Solo") {
            SurfaceCard(padding = PaddingValues(12.dp), borderColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)) {
                Text(
                    "You picked the Solo track. You can still meet people, swap ideas and find mock-pitch partners here — but HACKNITE does not let you switch Solo to Team after registration.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (error.isNotBlank()) CoachErrorCard(error)
        if (notice.isNotBlank()) {
            SurfaceCard(padding = PaddingValues(12.dp), borderColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f)) {
                Text(notice, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
            }
        }

        if (!settings.finderVisible || editing) {
            SurfaceCard(padding = PaddingValues(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    IconTile(Icons.Rounded.People, tint = MaterialTheme.colorScheme.primary, size = 40.dp)
                    Column(Modifier.weight(1f)) {
                        Text(if (settings.finderVisible) "Edit your Team Finder profile" else "Put yourself on the board", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                        CoachHint("Visible to other HACKNITE participants for 36 hours. No email or phone number.")
                    }
                }
                Spacer(Modifier.height(10.dp))
                BuddyTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(), placeholder = "Display name or nickname", textStyle = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(8.dp))
                BuddyTextField(
                    skills, { skills = it.take(160) }, Modifier.fillMaxWidth(),
                    placeholder = "Skills you bring (e.g. Python, Flutter, prompt design, UI)",
                    textStyle = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(8.dp))
                BuddyTextField(
                    interests, { interests = it.take(160) }, Modifier.fillMaxWidth(),
                    placeholder = "What you enjoy (e.g. agents, healthcare, data, demo video)",
                    textStyle = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(8.dp))
                BuddyTextField(
                    lookingFor, { lookingFor = it.take(120) }, Modifier.fillMaxWidth(),
                    placeholder = "Who you're looking for (e.g. frontend teammate, 2 more people)",
                    textStyle = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(8.dp))
                BuddyTextField(timezone, { timezone = it.take(48) }, Modifier.fillMaxWidth(), placeholder = "Time zone (IANA, e.g. Asia/Kolkata)", textStyle = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(8.dp))
                BuddyTextField(
                    bio, { bio = it.take(240) }, Modifier.fillMaxWidth(),
                    placeholder = "One honest line about you / what you want to build",
                    singleLine = false, minLines = 2, maxLines = 4, textStyle = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(12.dp))
                PrimaryButton(
                    text = if (busy) "Publishing…" else if (settings.finderVisible) "Save changes" else "Publish my profile",
                    onClick = {
                        appVm.publishFinderProfile(name, skills, interests, timezone, bio, lookingFor, settings.track)
                        editing = false
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = (skills.isNotBlank() || interests.isNotBlank() || bio.isNotBlank()) && !busy,
                    loading = busy,
                )
                if (skills.isBlank() && interests.isBlank() && bio.isBlank()) {
                    Spacer(Modifier.height(6.dp))
                    CoachHint("Add at least skills, interests or a short bio so teammates can match with you.")
                }
                if (settings.finderVisible) {
                    Spacer(Modifier.height(8.dp))
                    GhostButton(
                        text = "Cancel edit",
                        onClick = { editing = false },
                        modifier = Modifier.fillMaxWidth(),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        } else {
            SurfaceCard(padding = PaddingValues(16.dp), borderColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.tertiary)
                    Text("Your profile is live", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                    Pill("ON THE BOARD", tint = MaterialTheme.colorScheme.tertiary, container = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f))
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    listOf(settings.finderSkills, settings.finderInterests).filter { it.isNotBlank() }.joinToString(" \u00b7 ").ifBlank { "Teammates will see your hello request." },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GhostButton("Sync", { appVm.refreshTeamFinder() }, Modifier.weight(1f), icon = Icons.Rounded.Refresh, tint = MaterialTheme.colorScheme.onSurface, enabled = !busy)
                    GhostButton("Edit", { editing = true }, Modifier.weight(1f), tint = MaterialTheme.colorScheme.onSurface)
                    GhostButton("Remove", { appVm.removeFinderProfile() }, Modifier.weight(1f), tint = MaterialTheme.colorScheme.error, enabled = !busy)
                }
            }
        }

        // ------------------------------------------------------------ matches
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Matches for you", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
            Pill("${matches.size} open", tint = MaterialTheme.colorScheme.primary, container = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
        }
        if (matches.isEmpty()) {
            SurfaceCard(padding = PaddingValues(16.dp)) {
                Text(
                    if (busy) "Looking for teammates…" else "No one else is on the board yet. Publish your profile and pull to refresh in a minute — or share your Team Room code directly with someone you meet on the HACKNITE Discord.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            matches.forEach { m ->
                SurfaceCard(padding = PaddingValues(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                m.name.trim().split(Regex("\\s+")).take(2).joinToString("") { it.take(1).uppercase() }.ifBlank { "H" },
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.secondary,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Column(Modifier.weight(1f)) {
                            Text(m.name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOfNotNull(m.timezone.takeIf { it.isNotBlank() }, m.track.takeIf { it.isNotBlank() }?.let { "${it} track" }).joinToString(" \u00b7 "),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Pill("${m.score}% match", tint = MaterialTheme.colorScheme.tertiary, container = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f))
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        m.reasons.take(2).forEach { reason ->
                            Pill(reason, tint = MaterialTheme.colorScheme.secondary, container = MaterialTheme.colorScheme.secondary.copy(alpha = 0.12f))
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    if (m.skills.isNotBlank()) Text("Skills: ${m.skills}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                    if (m.interests.isNotBlank()) Text("Interests: ${m.interests}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                    if (m.bio.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(m.bio, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(8.dp))
                    SurfaceCard(padding = PaddingValues(12.dp), color = MaterialTheme.colorScheme.primary.copy(alpha = 0.07f), borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)) {
                        Text("ICE BREAKER · suggested role for you: ${m.role}", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(4.dp))
                        Text(m.icebreaker, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GhostButton(
                            text = "Copy intro",
                            onClick = {
                                clipboard.setText(AnnotatedString(m.icebreaker))
                                Toast.makeText(context, "Copied icebreaker", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.weight(1f),
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                        PrimaryButton(
                            text = if (m.deviceId in waved) "Hello sent \u2713" else "Say hello",
                            onClick = {
                                appVm.waveFinder(m.deviceId, m.icebreaker) { ok -> if (ok && m.deviceId !in waved) waved.add(m.deviceId) }
                            },
                            modifier = Modifier.weight(1f),
                            enabled = m.deviceId !in waved && !busy,
                        )
                    }
                }
            }
        }

        // ------------------------------------------------------------ role split + icebreakers
        SurfaceCard(padding = PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                IconTile(Icons.Rounded.Groups, tint = MaterialTheme.colorScheme.secondary, size = 40.dp)
                Column(Modifier.weight(1f)) {
                    Text(
                        if (settings.track == "Team") "Role split for your team of ${settings.teamSize.coerceIn(2, 4)}" else "If you had a team, split it like this",
                        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface,
                    )
                    CoachHint("Agree on one demo path first, then split. HACKNITE teams can have up to 4 people and every member must contribute.")
                }
            }
            Spacer(Modifier.height(8.dp))
            CoachLogic.roleSplit(if (settings.track == "Team") settings.teamSize.coerceIn(2, 4) else 3).forEach { line ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("\u2022", color = MaterialTheme.colorScheme.secondary)
                    Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(4.dp))
            }
            Spacer(Modifier.height(8.dp))
            Text("Icebreakers if the chat stalls", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(4.dp))
            CoachLogic.icebreakers().forEach { q ->
                Text("\u201c$q\u201d", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(2.dp))
            }
        }
    }
}

/** The guided first-30-minutes checklist, adapted to Solo/Team and beginner/experienced. */
@Composable
fun First30Screen(
    appVm: AppViewModel,
    onBack: () -> Unit,
    onOpenPlan: () -> Unit = {},
    onOpenGuide: () -> Unit = {},
) {
    val settings by appVm.settings.collectAsStateWithLifecycle()
    val tasks by appVm.tasks.collectAsStateWithLifecycle()
    val items = CoachLogic.first30(settings.track, settings.skillLevel, settings.teamSize, settings.interests)
    val seeded = tasks.count { it.source == "FIRST30" }
    val seededDone = tasks.count { it.source == "FIRST30" && it.done }

    CoachScaffold(title = "First 30 minutes", overline = "HACKATHON HQ · GUIDED START", onBack = onBack) {
        CoachHint("Your first half hour decides how calm the next 24 feel. This checklist adapts to your track, experience and interests — and the same items are already in your Action plan in Plan.")
        SurfaceCard(padding = PaddingValues(16.dp), borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Pill("Track: ${settings.track}", tint = MaterialTheme.colorScheme.primary, container = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                Pill("Skill: ${CoachLogic.normalizeSkill(settings.skillLevel)}", tint = MaterialTheme.colorScheme.secondary, container = MaterialTheme.colorScheme.secondary.copy(alpha = 0.12f))
                if (settings.track == "Team") {
                    Pill("Team of ${settings.teamSize.coerceIn(2, 4)}", tint = MaterialTheme.colorScheme.tertiary, container = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.12f))
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                if (seeded > 0) "$seededDone of $seeded first-30 tasks checked off in Plan." else "These items are not in Plan yet — tap below to add them.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GhostButton(
                    text = "Refresh in Plan",
                    onClick = { appVm.reseedFirst30() },
                    modifier = Modifier.weight(1f),
                    icon = Icons.Rounded.Schedule,
                    tint = MaterialTheme.colorScheme.onSurface,
                )
                PrimaryButton("Open Action plan", onOpenPlan, Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            CoachHint("Change track or experience in Settings → Replay setup, then refresh here. HACKNITE track is final once registered.")
        }
        items.forEach { item ->
            SurfaceCard(padding = PaddingValues(15.dp)) {
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SurfaceCard(
                        padding = PaddingValues(horizontal = 8.dp, vertical = 5.dp),
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    ) {
                        Text(String.format(java.util.Locale.US, "%02d:00", item.minute), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(item.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                        Spacer(Modifier.height(2.dp))
                        Text(item.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        GhostButton(
            text = "Read the HackNite event guide",
            onClick = onOpenGuide,
            modifier = Modifier.fillMaxWidth(),
            tint = MaterialTheme.colorScheme.onSurface,
        )
    }
}

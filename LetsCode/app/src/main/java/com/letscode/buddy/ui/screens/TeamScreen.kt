package com.letscode.buddy.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.letscode.buddy.net.TeamInfo
import com.letscode.buddy.net.TeamMember
import com.letscode.buddy.ui.AppViewModel
import com.letscode.buddy.ui.components.BuddyTextField
import com.letscode.buddy.ui.components.CircleIconButton
import com.letscode.buddy.ui.components.GhostButton
import com.letscode.buddy.ui.components.Overline
import com.letscode.buddy.ui.components.Pill
import com.letscode.buddy.ui.components.PrimaryButton
import com.letscode.buddy.ui.components.SurfaceCard
import com.letscode.buddy.ui.theme.JetBrainsMono
import kotlinx.coroutines.delay

private val TEAM_STATUSES = listOf(
    "building" to "Building",
    "break" to "On a break",
    "sleeping" to "Sleeping",
    "blocked" to "Blocked",
    "demo" to "Demo time",
)

private val TEAM_NUDGES = listOf(
    "Standup check \u2014 what are you building?",
    "Food break? Let's eat together.",
    "Push your code so we can merge.",
    "Demo time in 10 minutes!",
    "I'm blocked \u2014 can someone take a look?",
)

private fun statusLabel(key: String): String =
    TEAM_STATUSES.firstOrNull { it.first == key }?.second ?: "Building"

/**
 * Team Room (v3.0): create or join a team with a 6-character code, share a checklist, show
 * what everyone is doing, and nudge teammates (their phones get a Buddy notification).
 * Polls the Control Room every 5 s while open; all state lives on the Worker so every
 * teammate sees the same room on any phone.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TeamScreen(appVm: AppViewModel, onBack: () -> Unit) {
    val team by appVm.team.collectAsStateWithLifecycle()
    val busy by appVm.teamBusy.collectAsStateWithLifecycle()
    val error by appVm.teamError.collectAsStateWithLifecycle()
    val settings by appVm.settings.collectAsStateWithLifecycle()
    val myId = settings.deviceId.uppercase()
    BackHandler(onBack = onBack)

    var createdName by rememberSaveable { mutableStateOf("") }
    var joinCode by rememberSaveable { mutableStateOf("") }
    var newTask by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(Unit) {
        appVm.refreshTeam()
        while (true) {
            delay(5_000)
            appVm.refreshTeam()
        }
    }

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
            CircleIconButton(Icons.Rounded.Close, "Close Team Room", onBack)
            Column(Modifier.weight(1f)) {
                Overline("Hackathon HQ", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Team Room", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
            }
            if (busy) {
                Pill("SYNCING", tint = MaterialTheme.colorScheme.secondary)
            }
        }
        if (error.isNotBlank()) {
            SurfaceCard(padding = PaddingValues(12.dp), borderColor = MaterialTheme.colorScheme.error.copy(alpha = 0.45f)) {
                Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }

        val current = team
        if (current == null) {
            Text(
                "HACKNITE teams can have up to 4 members. Create a room or join with a 6-character code \u2014 teammates see the same checklist and can nudge each other like chat. (If you are registering a new HACKNITE team, remember every member must be listed at registration and teams can't add or replace members after kickoff.)",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SurfaceCard(padding = PaddingValues(16.dp)) {
                Text("Create a team", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(8.dp))
                BuddyTextField(
                    value = createdName,
                    onValueChange = { createdName = it.take(40) },
                    placeholder = "Team name (optional)",
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                PrimaryButton(
                    text = "Create a team room",
                    onClick = { appVm.createTeam(createdName) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy,
                )
            }
            SurfaceCard(padding = PaddingValues(16.dp)) {
                Text("Join with a code", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(8.dp))
                BuddyTextField(
                    value = joinCode,
                    onValueChange = { raw ->
                        joinCode = raw.uppercase().filter { it.isLetterOrDigit() }.take(6)
                    },
                    placeholder = "6-character team code",
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono, letterSpacing = 3.sp),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { if (joinCode.length >= 4) appVm.joinTeam(joinCode) }),
                )
                Spacer(Modifier.height(10.dp))
                GhostButton(
                    text = "Join team",
                    onClick = { appVm.joinTeam(joinCode) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = joinCode.length >= 4 && !busy,
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
            return@Column
        }

        // ------------------------------------------------------------ team header
        SurfaceCard(padding = PaddingValues(16.dp), borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(
                        current.code,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = JetBrainsMono,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 2.sp,
                        ),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        current.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${current.members.size} / 4 member${if (current.members.size == 1) "" else "s"} \u00b7 share this code to invite teammates",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Team tasks are separate from your personal Plan checklist.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                GhostButton(
                    text = "Leave team",
                    onClick = { appVm.leaveTeam() },
                    enabled = !busy,
                    tint = MaterialTheme.colorScheme.error,
                    container = MaterialTheme.colorScheme.error.copy(alpha = 0.1f),
                )
            }
        }

        // ------------------------------------------------------------ status
        val me = current.members.firstOrNull { it.id.equals(myId, ignoreCase = true) }
        var selectedStatus by rememberSaveable(current.code) { mutableStateOf(me?.status ?: "building") }
        var note by rememberSaveable(current.code) { mutableStateOf(me?.note ?: "") }
        SurfaceCard(padding = PaddingValues(16.dp)) {
            Text("Your status", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TEAM_STATUSES.forEach { (key, label) ->
                    TeamChip(
                        text = label,
                        selected = selectedStatus == key,
                        onClick = {
                            selectedStatus = key
                            appVm.setTeamStatus(key, note)
                        },
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BuddyTextField(
                    value = note,
                    onValueChange = { note = it.take(60) },
                    placeholder = "What are you working on? (optional)",
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { appVm.setTeamStatus(selectedStatus, note) }),
                )
                GhostButton(
                    text = "Save",
                    onClick = { appVm.setTeamStatus(selectedStatus, note) },
                    enabled = !busy,
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        // ------------------------------------------------------------ members
        SurfaceCard(padding = PaddingValues(16.dp)) {
            Text("Teammates", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(6.dp))
            current.members.forEachIndexed { index, m ->
                if (index > 0) Spacer(Modifier.height(8.dp))
                MemberRow(member = m, isMe = m.id.equals(myId, ignoreCase = true))
            }
        }

        // ------------------------------------------------------------ shared checklist
        SurfaceCard(padding = PaddingValues(16.dp)) {
            Text(
                "Shared checklist \u00b7 ${current.tasks.count { !it.done }}/${current.tasks.size} open",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BuddyTextField(
                    value = newTask,
                    onValueChange = { newTask = it.take(90) },
                    placeholder = "Add a shared task\u2026",
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = {
                        if (newTask.trim().length >= 2) {
                            appVm.addTeamTask(newTask)
                            newTask = ""
                        }
                    }),
                )
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(if (newTask.trim().length >= 2) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                        .clickable(enabled = newTask.trim().length >= 2 && !busy) {
                            appVm.addTeamTask(newTask)
                            newTask = ""
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.Add,
                        contentDescription = "Add shared task",
                        tint = if (newTask.trim().length >= 2) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            if (current.tasks.isEmpty()) {
                Text(
                    "No shared tasks yet \u2014 add the demo video, README, repo link and working build so nobody forgets.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                current.tasks.forEachIndexed { index, t ->
                    if (index > 0) Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .clickable { appVm.toggleTeamTask(t.id) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (t.done) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                contentDescription = if (t.done) "Mark team task not done" else "Mark team task done",
                                tint = if (t.done) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                t.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = if (t.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                textDecoration = if (t.done) TextDecoration.LineThrough else null,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                if (t.done) {
                                    "Done" + (if (t.doneBy.isNotBlank()) " by ${t.doneBy}" else "") + (if (t.createdBy.isNotBlank()) " \u00b7 added by ${t.createdBy}" else "")
                                } else {
                                    if (t.createdBy.isNotBlank()) "Added by ${t.createdBy}" else "Open"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        CircleIconButton(
                            icon = Icons.Rounded.Delete,
                            contentDescription = "Delete team task",
                            onClick = { appVm.deleteTeamTask(t.id) },
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            container = Color.Transparent,
                            size = 34.dp,
                        )
                    }
                }
            }
        }

        // ------------------------------------------------------------ nudge teammates
        SurfaceCard(padding = PaddingValues(16.dp)) {
            Text("Nudge teammates", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(2.dp))
            Text(
                "Sends a Buddy notification to every other member of your team, instantly \u2014 like a WhatsApp ping.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TEAM_NUDGES.forEach { msg ->
                    TeamChip(text = "\uD83D\uDCE3 ${msg.take(34)}", selected = false, onClick = { appVm.nudgeTeam(msg) })
                }
            }
        }
    }
}

@Composable
private fun MemberRow(member: TeamMember, isMe: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(if (member.online) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outline),
        )
        Column(Modifier.weight(1f)) {
            Text(
                member.name + if (isMe) " (you)" else "",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                statusLabel(member.status) + (if (member.note.isNotBlank()) " \u00B7 ${member.note}" else ""),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Pill(
            text = if (member.online) "ONLINE" else "OFFLINE",
            tint = if (member.online) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
            container = if (member.online) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant,
        )
    }
}

@Composable
private fun TeamChip(text: String, selected: Boolean, onClick: () -> Unit) {
    val bg = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
    val fg = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    val border = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
    Row(
        Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = MaterialTheme.typography.titleSmall, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

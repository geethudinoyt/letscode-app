package com.letscode.buddy.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.letscode.buddy.core.TimeFmt
import com.letscode.buddy.net.HelpRequest
import com.letscode.buddy.ui.AppViewModel
import com.letscode.buddy.ui.components.BuddyTextField
import com.letscode.buddy.ui.components.CircleIconButton
import com.letscode.buddy.ui.components.Overline
import com.letscode.buddy.ui.components.Pill
import com.letscode.buddy.ui.components.PrimaryButton
import com.letscode.buddy.ui.components.SurfaceCard
import kotlinx.coroutines.delay

/**
 * "Get unstuck" (v3.0): a structured mentor help request. The request lands in the organizer
 * Control Room's help queue; a mentor's answer arrives on this phone as a Buddy notification
 * (and shows here). Requests and answers refresh every 5 s while this screen is open.
 */
@Composable
fun HelpScreen(appVm: AppViewModel, onBack: () -> Unit) {
    val requests by appVm.helpRequests.collectAsStateWithLifecycle()
    val busy by appVm.helpBusy.collectAsStateWithLifecycle()
    val error by appVm.helpError.collectAsStateWithLifecycle()
    BackHandler(onBack = onBack)

    var track by rememberSaveable { mutableStateOf("") }
    var blocker by rememberSaveable { mutableStateOf("") }
    var tried by rememberSaveable { mutableStateOf("") }
    var link by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(Unit) {
        appVm.refreshHelp()
        while (true) {
            delay(5_000)
            appVm.refreshHelp()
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
            CircleIconButton(Icons.Rounded.Close, "Close Get unstuck", onBack)
            Column(Modifier.weight(1f)) {
                Overline("Hackathon HQ", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Get unstuck", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
            }
        }
        Text(
            "Stuck on a bug, your pitch or the build? Send a short request \u2014 organizers see it in the mentor queue and their answer arrives on your phone as a Buddy notification, even if you close the app.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (error.isNotBlank()) {
            SurfaceCard(padding = PaddingValues(12.dp), borderColor = MaterialTheme.colorScheme.error.copy(alpha = 0.45f)) {
                Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }

        SurfaceCard(padding = PaddingValues(16.dp)) {
            Text("Ask a mentor", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(8.dp))
            BuddyTextField(
                value = track,
                onValueChange = { track = it.take(40) },
                placeholder = "Track or area (e.g. Android, AI, pitch, submission)",
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            BuddyTextField(
                value = blocker,
                onValueChange = { blocker = it.take(300) },
                placeholder = "What are you stuck on? One or two sentences\u2026",
                modifier = Modifier.fillMaxWidth(),
                singleLine = false,
                minLines = 2,
                maxLines = 4,
                textStyle = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(8.dp))
            BuddyTextField(
                value = tried,
                onValueChange = { tried = it.take(240) },
                placeholder = "What have you already tried? (optional)",
                modifier = Modifier.fillMaxWidth(),
                singleLine = false,
                minLines = 2,
                maxLines = 3,
                textStyle = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(8.dp))
            BuddyTextField(
                value = link,
                onValueChange = { link = it.take(200) },
                placeholder = "Link to code, error or screenshot (optional)",
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Uri,
                ),
            )
            Spacer(Modifier.height(12.dp))
            PrimaryButton(
                text = if (busy) "Sending\u2026" else "Send help request",
                onClick = {
                    appVm.submitHelp(track, blocker, tried, link) { ok ->
                        if (ok) {
                            blocker = ""
                            tried = ""
                            link = ""
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = blocker.trim().length >= 5 && !busy,
                loading = busy,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "Please don't include passwords or private keys. A mentor's answer is general guidance \u2014 always check the handbook and portal.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(Modifier.height(2.dp))
        Text(
            "Your requests" + if (requests.isNotEmpty()) " (${requests.size})" else "",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (requests.isEmpty()) {
            SurfaceCard(padding = PaddingValues(16.dp)) {
                Text(
                    "No help requests yet \u2014 when you send one it appears here with the mentor's answer.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            requests.forEach { req -> HelpRequestCard(req) }
        }
    }
}

@Composable
private fun HelpRequestCard(r: HelpRequest) {
    val open = r.status == "open"
    val tint = if (open) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary
    SurfaceCard(padding = PaddingValues(16.dp), borderColor = tint.copy(alpha = 0.45f)) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(
                    r.blocker,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    listOfNotNull(
                        r.track.takeIf { it.isNotBlank() },
                        "asked ${TimeFmt.relative(r.createdAt)}",
                    ).joinToString(" \u00b7 "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Pill(
                text = if (open) "WAITING FOR MENTOR" else "ANSWERED",
                tint = tint,
                container = tint.copy(alpha = 0.14f),
            )
        }
        if (r.tried.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text("You tried: ${r.tried}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!open && r.answer.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.1f))
                    .padding(12.dp),
            ) {
                Column {
                    Text("Mentor's answer", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.tertiary, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text(r.answer, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                    if (r.answeredBy.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text("\u2014 ${r.answeredBy}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

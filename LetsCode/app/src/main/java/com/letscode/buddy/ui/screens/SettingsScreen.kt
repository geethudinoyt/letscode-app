package com.letscode.buddy.ui.screens

import androidx.activity.compose.BackHandler
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.letscode.buddy.ai.BuddyModels
import com.letscode.buddy.ai.ModelSpec
import com.letscode.buddy.ai.ModelState
import com.letscode.buddy.core.ROLES
import com.letscode.buddy.core.TimeFmt
import com.letscode.buddy.core.TimeZones
import com.letscode.buddy.data.AppSettings
import com.letscode.buddy.ui.CloudUiState
import com.letscode.buddy.ui.components.BuddyOrb
import com.letscode.buddy.ui.components.BuddyTextField
import com.letscode.buddy.ui.components.CircleIconButton
import com.letscode.buddy.ui.components.DateTimeField
import com.letscode.buddy.ui.components.GhostButton
import com.letscode.buddy.ui.components.IconTile
import com.letscode.buddy.ui.components.OrbMode
import com.letscode.buddy.ui.components.Overline
import com.letscode.buddy.ui.components.Pill
import com.letscode.buddy.ui.components.PrimaryButton
import com.letscode.buddy.ui.components.SurfaceCard
import com.letscode.buddy.ui.theme.JetBrainsMono
import com.letscode.buddy.ui.theme.SpaceGrotesk
import com.letscode.buddy.update.UpdatePhase
import com.letscode.buddy.update.UpdateUiState
import java.text.NumberFormat
import java.time.ZoneId
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    modelStates: Map<String, ModelState>,
    cloudStatus: CloudUiState,
    onSaveProfile: (name: String, role: String, eventName: String, startAt: Long, deadlineAt: Long, wakeOnStart: Boolean) -> Unit,
    onSaveCloud: (workerUrl: String, cloudAi: Boolean, cloudVoice: Boolean) -> Unit,
    onSetBackgroundLink: (Boolean) -> Unit,
    onHearSample: (String) -> Unit,
    onSelectModel: (String) -> Unit,
    onDownloadModel: (String) -> Unit,
    onPauseModel: (String) -> Unit,
    onDeleteModel: (String) -> Unit,
    onSetThemeMode: (String) -> Unit,
    onSetDynamicColor: (Boolean) -> Unit,
    onSetSpeechRate: (Float) -> Unit,
    onSetHaptics: (Boolean) -> Unit,
    onSetWifiOnly: (Boolean) -> Unit,
    onReplayOnboarding: () -> Unit,
    onSetTimezone: (String) -> Unit,
    updateState: UpdateUiState = UpdateUiState(),
    onOpenUpdate: () -> Unit = {},
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var showTimezonePicker by remember { mutableStateOf(false) }
    // UI 2.0 master-detail: "" = settings overview, otherwise one focused section.
    var section by rememberSaveable { mutableStateOf("") }
    BackHandler(enabled = section.isNotEmpty()) { section = "" }

    // ---------------------------------------------------------------- profile draft
    var name by rememberSaveable(settings.name) { mutableStateOf(settings.name) }
    val role = "Participant"
    var eventName by rememberSaveable(settings.eventName) { mutableStateOf(settings.eventName) }
    var startAt by rememberSaveable(settings.startAt) { mutableLongStateOf(settings.startAt) }
    var deadlineAt by rememberSaveable(settings.deadlineAt) { mutableLongStateOf(settings.deadlineAt) }
    var wakeOnStart by rememberSaveable(settings.wakeOnStart) { mutableStateOf(settings.wakeOnStart) }
    val profileDirty = name.trim() != settings.name ||
        eventName.trim() != settings.eventName ||
        startAt != settings.startAt ||
        deadlineAt != settings.deadlineAt ||
        wakeOnStart != settings.wakeOnStart

    // ---------------------------------------------------------------- alert preferences draft
    var cloudAiDraft by rememberSaveable(settings.cloudAi) { mutableStateOf(settings.cloudAi) }
    var cloudVoiceDraft by rememberSaveable(settings.cloudVoice) { mutableStateOf(settings.cloudVoice) }
    val cloudDirty = cloudAiDraft != settings.cloudAi || cloudVoiceDraft != settings.cloudVoice

    Column(Modifier.fillMaxSize()) {
        // The Settings header (and, in a detail screen, its Back arrow) stays pinned while content scrolls.
        Box(Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 14.dp)) {
            if (section.isEmpty()) {
                Column {
                    Overline("Settings", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(4.dp))
                    Text("Make Buddy yours", style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.onBackground)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Profile, AI, appearance and privacy \u2014 grouped so nothing gets lost.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                    CircleIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back to settings", { section = "" })
                    Column(Modifier.weight(1f)) {
                        Overline("Settings", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            when (section) {
                                "profile" -> "Profile & event"
                                "cloud" -> "Alerts & cloud AI"
                                "model" -> "Offline brain"
                                "voice" -> "Voice & calls"
                                "appearance" -> "Appearance"
                                "guide" -> "Help & how-to"
                                "about" -> "About Let's Code"
                                else -> "Settings"
                            },
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 28.dp),
            // Spacing is added inside active detail items only, so skipped items do not create gaps.
            verticalArrangement = Arrangement.Top,
        ) {
        if (section.isEmpty()) {
            item(key = "settings-nav") {
                val modelSpec = BuddyModels.byId(settings.modelId)
                val modelSummary = when (modelStates[modelSpec.id]) {
                    is ModelState.Ready -> "Installed"
                    is ModelState.Downloading -> "Downloading\u2026"
                    is ModelState.Error -> "Paused"
                    else -> "Not installed"
                }
                val themeSummary = when (settings.themeMode) {
                    "dark" -> "Dark"
                    "light" -> "Light"
                    else -> "System"
                }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SettingsCategoryCard(
                        icon = Icons.Rounded.Person,
                        title = "Profile & event",
                        subtitle = "Name, event window, time zone",
                        value = "${settings.name.ifBlank { "Not set" }} \u00b7 ${settings.eventName.ifBlank { "No event" }}",
                        tint = MaterialTheme.colorScheme.primary,
                        onClick = { section = "profile" },
                    )
                    SettingsCategoryCard(
                        icon = Icons.Rounded.Cloud,
                        title = "Alerts & cloud AI",
                        subtitle = "Organizer alerts, cloud brain, natural voice",
                        value = when {
                            cloudStatus.connected -> "Connected"
                            cloudStatus.syncing -> "Syncing\u2026"
                            else -> "Auto-connecting"
                        },
                        tint = MaterialTheme.colorScheme.tertiary,
                        onClick = { section = "cloud" },
                    )
                    SettingsCategoryCard(
                        icon = Icons.Rounded.AutoAwesome,
                        title = "Offline brain",
                        subtitle = "Optional on-device model for offline answers",
                        value = modelSummary,
                        tint = MaterialTheme.colorScheme.secondary,
                        onClick = { section = "model" },
                    )
                    SettingsCategoryCard(
                        icon = Icons.Rounded.RecordVoiceOver,
                        title = "Voice & calls",
                        subtitle = "Speech rate, haptics, quick links",
                        value = "${"%.1f".format(settings.speechRate)}\u00d7",
                        tint = MaterialTheme.colorScheme.secondary,
                        onClick = { section = "voice" },
                    )
                    SettingsCategoryCard(
                        icon = Icons.Rounded.Palette,
                        title = "Appearance",
                        subtitle = "Theme and wallpaper colours",
                        value = themeSummary,
                        tint = MaterialTheme.colorScheme.primary,
                        onClick = { section = "appearance" },
                    )
                    SettingsCategoryCard(
                        icon = Icons.Rounded.SystemUpdateAlt,
                        title = "App update",
                        subtitle = "Automatic checks, download and install",
                        value = when (updateState.phase) {
                            UpdatePhase.CHECKING -> "Checking\u2026"
                            UpdatePhase.DOWNLOADING -> "Downloading ${(updateState.progress.coerceIn(0f, 1f) * 100).toInt()}%"
                            UpdatePhase.READY_TO_INSTALL -> "Ready to install"
                            UpdatePhase.ERROR -> "Check failed"
                            UpdatePhase.IDLE -> if (updateState.error.isNotBlank()) "Tap to check" else "Up to date \u00b7 v${com.letscode.buddy.BuildConfig.VERSION_NAME}"
                            else -> if (updateState.hasUpdate) "v${updateState.latest?.version.orEmpty()} available"
                            else "Up to date \u00b7 v${com.letscode.buddy.BuildConfig.VERSION_NAME}"
                        },
                        tint = if (updateState.hasUpdate) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary,
                        onClick = onOpenUpdate,
                    )
                    SettingsCategoryCard(
                        icon = Icons.Rounded.HelpOutline,
                        title = "Help & how-to",
                        subtitle = "How Buddy works, calls, HQ and privacy",
                        value = "30-second guide",
                        tint = MaterialTheme.colorScheme.secondary,
                        onClick = { section = "guide" },
                    )
                    SettingsCategoryCard(
                        icon = Icons.Rounded.Info,
                        title = "About Let's Code",
                        subtitle = "Version, share app, replay setup",
                        value = "v${com.letscode.buddy.BuildConfig.VERSION_NAME}",
                        tint = MaterialTheme.colorScheme.tertiary,
                        onClick = { section = "about" },
                    )
                }
            }
        }

        // ------------------------------------------------------------ profile
        item(key = "profile") {
            if (section != "profile") return@item
            Spacer(Modifier.height(14.dp))
            SurfaceCard(padding = PaddingValues(16.dp)) {
                CardTitle(Icons.Rounded.Person, "Your profile", "Used to greet you on calls and brief you.")
                Spacer(Modifier.height(12.dp))
                BuddyTextField(value = name, onValueChange = { name = it.take(28) }, placeholder = "Your name", modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                BuddyTextField(value = eventName, onValueChange = { eventName = it.take(40) }, placeholder = "Hackathon name", modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    Pill("PARTICIPANT", tint = MaterialTheme.colorScheme.secondary)
                    Text(
                        "Shown on your briefs and calls.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(12.dp))
                DateTimeField(
                    label = "Hackathon starts",
                    valueMillis = startAt,
                    onChange = {
                        startAt = it
                        if (deadlineAt <= it) deadlineAt = it + 24 * 60 * 60 * 1000L
                    },
                    icon = Icons.Rounded.AutoAwesome,
                )
                Spacer(Modifier.height(10.dp))
                DateTimeField(label = "Submission deadline", valueMillis = deadlineAt, onChange = { deadlineAt = it })
                Spacer(Modifier.height(12.dp))
                SettingSwitchRow(
                    icon = Icons.Rounded.Download,
                    title = "Wake me at kickoff",
                    body = "Ring when the event starts.",
                    checked = wakeOnStart,
                    onCheckedChange = { wakeOnStart = it },
                    showIcon = false,
                )
                if (profileDirty) {
                    Spacer(Modifier.height(12.dp))
                    PrimaryButton(
                        text = "Save profile & reschedule calls",
                        onClick = { onSaveProfile(name, role, eventName, startAt, deadlineAt, wakeOnStart) },
                        modifier = Modifier.fillMaxWidth(),
                        icon = Icons.Rounded.CheckCircle,
                    )
                } else {
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(15.dp))
                        Text("Saved automatically", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        // ------------------------------------------------------------ time zone
        item(key = "timezone") {
            if (section != "profile") return@item
            Spacer(Modifier.height(14.dp))
            val effectiveZone = remember(settings.timezoneId) { TimeZones.zoneFor(settings.timezoneId) }
            val pinned = settings.timezoneId.isNotBlank()
            SurfaceCard(padding = PaddingValues(16.dp)) {
                CardTitle(
                    Icons.Rounded.Public,
                    "Time zone",
                    "Keeps breaks, meals, morning briefs and every displayed time aligned.",
                    tint = MaterialTheme.colorScheme.tertiary,
                )
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            TimeZones.label(effectiveZone),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            if (pinned) "Pinned to the event time zone \u2014 stays the same when you travel."
                            else "Following your phone's time zone \u2014 updates automatically when you travel.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Pill(if (pinned) "PINNED" else "FOLLOW PHONE", tint = MaterialTheme.colorScheme.tertiary)
                }
                Spacer(Modifier.height(12.dp))
                GhostButton(
                    text = "Change time zone",
                    onClick = { showTimezonePicker = true },
                    modifier = Modifier.fillMaxWidth(),
                    icon = Icons.Rounded.Public,
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        // ------------------------------------------------------------ organizer alerts (participant)
        item(key = "cloud") {
            if (section != "cloud") return@item
            Spacer(Modifier.height(14.dp))
            SurfaceCard(
                padding = PaddingValues(16.dp),
                borderColor = if (settings.workerUrl.isNotBlank()) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)
                else MaterialTheme.colorScheme.outline.copy(alpha = 0.55f),
            ) {
                CardTitle(
                    Icons.Rounded.Cloud,
                    "Organizer alerts",
                    "Reminders, Buddy calls, cloud AI & natural voice",
                    tint = MaterialTheme.colorScheme.tertiary,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    "Your phone connects automatically to receive reminders and Buddy calls from your hackathon organizers. There is nothing to configure here — no links, URLs or organizer controls in the participant app.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))

                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(15.dp))
                        .background(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.10f))
                        .border(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f), RoundedCornerShape(15.dp))
                        .padding(horizontal = 13.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(11.dp),
                ) {
                    Icon(Icons.Rounded.Cloud, null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(20.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "CONNECTED FOR UPDATES",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono, letterSpacing = 1.sp, fontSize = 9.5.sp),
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "${settings.name.ifBlank { "Hackathon participant" }} · Participant" +
                                if (settings.eventName.isNotBlank()) " · ${settings.eventName}" else "",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            "Alert ID ${settings.deviceId.ifBlank { "—" }}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono, fontSize = 9.5.sp, letterSpacing = 0.1.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Pill("AUTO", tint = MaterialTheme.colorScheme.tertiary, container = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f))
                }
                Spacer(Modifier.height(12.dp))

                SettingSwitchRow(
                    icon = Icons.Rounded.AutoAwesome,
                    title = "Cloud AI brain",
                    body = "Answer, brief and plan with a large model when online. Offline, Buddy uses the on-device model.",
                    checked = cloudAiDraft,
                    onCheckedChange = { cloudAiDraft = it },
                )
                Spacer(Modifier.height(10.dp))
                SettingSwitchRow(
                    icon = Icons.Rounded.RecordVoiceOver,
                    title = "Natural neural voice",
                    body = "Speak call lines with a natural cloud voice instead of the device's robotic voice.",
                    checked = cloudVoiceDraft,
                    onCheckedChange = { cloudVoiceDraft = it },
                )
                Spacer(Modifier.height(10.dp))
                SettingSwitchRow(
                    icon = Icons.Rounded.Cloud,
                    title = "Stay reachable when closed",
                    body = "Keeps a quiet live link open (with an ongoing notification) so organizer reminders and Buddy calls arrive in about a second even when the app is closed.",
                    checked = settings.backgroundLink,
                    onCheckedChange = onSetBackgroundLink,
                )
                Spacer(Modifier.height(12.dp))

                val statusLine = when {
                    cloudStatus.syncing -> "Updating organizer alerts…"
                    cloudStatus.connected -> "Connected for organizer alerts"
                    cloudStatus.message.isNotBlank() -> cloudStatus.message
                    else -> "Connecting automatically…"
                }
                val statusColor = when {
                    cloudStatus.connected && !cloudStatus.syncing -> MaterialTheme.colorScheme.tertiary
                    cloudStatus.message.isNotBlank() && settings.workerUrl.isNotBlank() && !cloudStatus.connected -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(statusColor.copy(alpha = 0.10f))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    if (cloudStatus.syncing) {
                        CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                    } else {
                        Box(
                            Modifier.size(8.dp).clip(CircleShape).background(if (cloudStatus.connected) MaterialTheme.colorScheme.tertiary else statusColor),
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text(statusLine, style = MaterialTheme.typography.bodySmall, color = statusColor)
                        val health = cloudStatus.health
                        if (cloudStatus.connected && health != null) {
                            Text(
                                "Text: ${prettyCloud(health.textModel)} · Voice: ${prettyCloud(health.ttsModel)}" +
                                    if (cloudStatus.lastSyncAt > 0) " · synced ${TimeFmt.relative(cloudStatus.lastSyncAt)}" else "",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, letterSpacing = 0.1.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                if (cloudDirty) {
                    Spacer(Modifier.height(12.dp))
                    PrimaryButton(
                        text = "Save preferences",
                        onClick = { onSaveCloud(settings.workerUrl, cloudAiDraft, cloudVoiceDraft) },
                        modifier = Modifier.fillMaxWidth(),
                        icon = Icons.Rounded.CheckCircle,
                        loading = cloudStatus.syncing,
                        enabled = !cloudStatus.syncing,
                    )
                }
            }
        }

        // ------------------------------------------------------------ on-device models
        item(key = "model") {
            if (section != "model") return@item
            Spacer(Modifier.height(14.dp))
            SurfaceCard(padding = PaddingValues(16.dp)) {
                CardTitle(
                    Icons.Rounded.AutoAwesome,
                    "Optional offline brain",
                    "Gemma 4 E2B · 2.5 GB download (not bundled in the APK)",
                    tint = MaterialTheme.colorScheme.secondary,
                )
                Spacer(Modifier.height(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    BuddyModels.ALL.forEach { spec ->
                        ModelRow(
                            spec = spec,
                            state = modelStates[spec.id] ?: ModelState.NotInstalled,
                            active = settings.modelId == spec.id,
                            onSelect = { onSelectModel(spec.id) },
                            onDownload = { onDownloadModel(spec.id) },
                            onPause = { onPauseModel(spec.id) },
                            onDelete = { onDeleteModel(spec.id) },
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                SettingSwitchRow(
                    icon = Icons.Rounded.Download,
                    title = "Download over Wi-Fi only",
                    body = "Wait for Wi-Fi before starting or resuming the 2.5 GB model download, so it never eats mobile data.",
                    checked = settings.wifiOnlyModelDownload,
                    onCheckedChange = onSetWifiOnly,
                    showIcon = false,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "The core APK stays lightweight: no model weights are bundled and the model is never required. Download Gemma 4 E2B once (2.5 GB, a Gemma-class model with 2B effective parameters, mixed 2/4/8-bit, running fully offline on LiteRT-LM) only if you want answers without a connection. With Cloud AI connected it is your offline fallback; Buddy Agent, calls, alarms and the autopilot work without either.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // ------------------------------------------------------------ voice & calls
        item(key = "voice") {
            if (section != "voice") return@item
            Spacer(Modifier.height(14.dp))
            var rate by rememberSaveable(settings.speechRate) { mutableFloatStateOf(settings.speechRate) }
            SurfaceCard(padding = PaddingValues(16.dp)) {
                CardTitle(
                    Icons.Rounded.GraphicEq,
                    "Voice & calls",
                    if (cloudVoiceDraft) "Natural neural voice when online · device TTS offline."
                    else "How Buddy sounds on the line.",
                    tint = MaterialTheme.colorScheme.tertiary,
                )
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Speech rate", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.weight(1f))
                    Pill(
                        text = String.format(Locale.US, "%.2fx", rate),
                        tint = MaterialTheme.colorScheme.primary,
                        container = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    )
                }
                Slider(
                    value = rate,
                    onValueChange = { rate = it.coerceIn(0.7f, 1.4f) },
                    onValueChangeFinished = { onSetSpeechRate(rate) },
                    valueRange = 0.7f..1.4f,
                    modifier = Modifier.fillMaxWidth(),
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                        inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                        activeTickColor = MaterialTheme.colorScheme.onPrimary,
                        inactiveTickColor = MaterialTheme.colorScheme.outline,
                    ),
                )
                Row {
                    Text("Relaxed", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.weight(1f))
                    Text("Brisk", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(6.dp))
                GhostButton(
                    text = "Hear a sample",
                    onClick = {
                        onHearSample(
                            "Hey ${name.trim().ifBlank { "there" }}, it's Buddy. This is how I'll sound when I call you about ${eventName.trim().ifBlank { "your hackathon" }}.",
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    icon = Icons.Rounded.RecordVoiceOver,
                )
                Spacer(Modifier.height(12.dp))
                SettingSwitchRow(
                    icon = Icons.Rounded.TouchApp,
                    title = "Haptic feedback",
                    body = "Vibrate in the ring pattern while Buddy calls you.",
                    checked = settings.haptics,
                    onCheckedChange = onSetHaptics,
                )
            }
        }

        // ------------------------------------------------------------ appearance
        item(key = "appearance") {
            if (section != "appearance") return@item
            Spacer(Modifier.height(14.dp))
            SurfaceCard(padding = PaddingValues(16.dp)) {
                CardTitle(Icons.Rounded.Palette, "Appearance", "Ink, acid lime and a little violet.", tint = MaterialTheme.colorScheme.secondary)
                Spacer(Modifier.height(14.dp))
                Text("Theme", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf("system" to "System", "dark" to "Dark", "light" to "Light").forEach { (key, label) ->
                        val selected = settings.themeMode == key
                        Row(
                            Modifier
                                .weight(1f)
                                .clip(CircleShape)
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.surfaceVariant,
                                )
                                .border(
                                    1.dp,
                                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
                                    CircleShape,
                                )
                                .clickable { onSetThemeMode(key) }
                                .padding(vertical = 11.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                label,
                                style = MaterialTheme.typography.titleSmall,
                                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            )
                        }
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Spacer(Modifier.height(12.dp))
                    SettingSwitchRow(
                        icon = Icons.Rounded.Palette,
                        title = "Wallpaper colors",
                        body = "Let Android tint accents from your wallpaper (Android 12+).",
                        checked = settings.dynamicColor,
                        onCheckedChange = onSetDynamicColor,
                    )
                }
            }
        }

        // ------------------------------------------------------------ help & how-to (static, always available)
        item(key = "guide") {
            if (section != "guide") return@item
            Spacer(Modifier.height(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SurfaceCard(padding = PaddingValues(16.dp), borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.34f)) {
                    Text("Let's Code in 30 seconds", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(8.dp))
                    HowToRow("1", "Ask anything", "Type in the Ask Buddy bar on Home or in Chat. Handbook questions get page citations; everything else gets a general AI answer.")
                    HowToRow("2", "Let Buddy call you", "Tap Call Buddy on Home (or the phone icon in Chat). Allow microphone + notifications for the full experience. On calls, read captions of what you say and what Buddy answers.")
                    HowToRow("3", "Open Hackathon HQ", "On Home tap All tools. There you'll find Idea → MVP, I'm stuck, Pitch coach, Progress mirror, Panic mode, Team Finder and more.")
                    HowToRow("4", "Submit before the deadline", "Tap the Submission tile on Home. It shows what is missing and what to fix next; in the final two hours Home switches to panic mode automatically.")
                }
                GuideHelpCard(
                    "Handbook answers vs general AI",
                    listOf(
                        "With a handbook active, Buddy answers from it and cites the page. Tap a page chip to read the source.",
                        "Questions the handbook doesn't cover are answered with AI. Those answers are clearly marked as general AI and not from your handbook.",
                        "No handbook yet? Tap Load sample on Home or import a PDF/TXT in Docs. Until then, general questions and every HQ tool still work.",
                    ),
                )
                GuideHelpCard(
                    "Calls, reminders & quiet hours",
                    listOf(
                        "Buddy rings at kickoff, official checkpoints and deadline warnings, plus any reminders or breaks you ask for.",
                        "Calls appear full-screen over the lock screen. If they don't, open Plan → Reliability and allow the five checks.",
                        "Quiet hours (Plan → Automate) pause breaks and non-urgent reminders overnight. Kickoff, deadlines, checkpoints and organizer calls always ring.",
                        "You can also set reminders by typing in Chat: “Remind me in 20 minutes to stretch”.",
                    ),
                )
                GuideHelpCard(
                    "Where things live",
                    listOf(
                        "Home: what to do next, Ask Buddy, quick actions and your progress.",
                        "Plan: Schedule, Checklist, Automate and Reliability tabs.",
                        "Docs: your handbook library and handbook health.",
                        "Hackathon HQ (All tools on Home): every coach and team tool.",
                        "Settings → this guide: change profile, AI, voice, look or replay setup.",
                    ),
                )
                GuideHelpCard(
                    "Privacy, offline use & permissions",
                    listOf(
                        "No account, no ads and no analytics. Your documents, chats and call transcripts stay in the app's private storage.",
                        "The app asks only for notifications, microphone, exact alarms, full-screen calls and unrestricted battery — all for reliable calls.",
                        "When Cloud AI is on, your question (or the relevant handbook excerpts) is sent to the event's AI service. Turn it off in Settings → Alerts & cloud AI.",
                        "The optional Gemma 4 E2B offline brain (~2.5 GB, Wi-Fi only by default) lets general answers work without a connection.",
                    ),
                )
            }
        }

        // ------------------------------------------------------------ about
        item(key = "about") {
            if (section != "about") return@item
            Spacer(Modifier.height(14.dp))
            SurfaceCard(padding = PaddingValues(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    BuddyOrb(size = 52.dp, mode = OrbMode.IDLE)
                    Column(Modifier.weight(1f)) {
                        Text("Let's Code", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                        Text("Buddy · v${com.letscode.buddy.BuildConfig.VERSION_NAME} · hybrid cloud + on-device", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    "Buddy indexes your handbooks locally, retrieves the best passages for every question, and answers with citations. Cloud AI, the natural neural voice and organizer alerts connect automatically — no links or controls to configure. Or stay fully offline with Gemma 4 E2B on your phone's CPU (LiteRT-LM). Documents, chats and call transcripts never leave this device except for the excerpts needed for a cloud answer when Cloud AI is on.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Lock, null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(16.dp))
                    Text("No account, no ads, no third-party cloud inference. Works in airplane mode once a model is downloaded.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    "AI models can make mistakes. Always double-check deadlines and rules in your official handbook or submission portal.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                GhostButton(
                    text = "Update Let's Code",
                    onClick = onOpenUpdate,
                    modifier = Modifier.fillMaxWidth(),
                    icon = Icons.Rounded.SystemUpdateAlt,
                )
                Spacer(Modifier.height(8.dp))
                GhostButton(
                    text = "Replay setup",
                    onClick = onReplayOnboarding,
                    modifier = Modifier.fillMaxWidth(),
                    icon = Icons.Rounded.Refresh,
                )
                Spacer(Modifier.height(8.dp))
                GhostButton(
                    text = "Share Let's Code",
                    onClick = {
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "Let's Code \u2014 HackNite 2026")
                            putExtra(
                                Intent.EXTRA_TEXT,
                                "Let's Code is a free Android hackathon buddy \u2014 AI answers anything, live call captions, reminder calls, handbook Q&A with citations and more.\nDownload: https://letscode-app.djalokyt27.workers.dev/",
                            )
                        }
                        runCatching { context.startActivity(Intent.createChooser(send, "Share Let's Code")) }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    icon = Icons.Rounded.Share,
                )
            }
        }
        }
    }

    if (showTimezonePicker) {
        TimezoneDialog(
            currentId = settings.timezoneId,
            onDismiss = { showTimezonePicker = false },
            onPick = { id ->
                showTimezonePicker = false
                onSetTimezone(id)
            },
        )
    }
}

/**
 * Searchable time-zone picker: "Follow phone" (updates automatically when you travel) or a
 * pinned IANA zone for the event, so wall-clock breaks, meals and briefs stay aligned.
 */
@Composable
private fun TimezoneDialog(
    currentId: String,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val deviceZone = remember { ZoneId.systemDefault() }
    val zones = remember(query) { TimeZones.filterZones(query) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(28.dp),
        title = { Text("Time zone", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface) },
        text = {
            Column(Modifier.fillMaxWidth()) {
                Text(
                    "Pick the zone used for breaks, meals, morning briefs and displayed times.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onPick("") }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = currentId.isBlank(), onClick = { onPick("") })
                    Column(Modifier.weight(1f)) {
                        Text("Follow phone", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            "Currently ${TimeZones.label(TimeZones.zoneFor("", deviceZone))}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                BuddyTextField(
                    value = query,
                    onValueChange = { query = it.take(40) },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = "Search city or region\u2026",
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.fillMaxWidth().height(340.dp)) {
                    items(zones, key = { it }) { id ->
                        val zone = remember(id) { ZoneId.of(id) }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onPick(id) }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = currentId == id, onClick = { onPick(id) })
                            Column(Modifier.weight(1f)) {
                                Text(
                                    TimeZones.pretty(id),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                )
                                Text(
                                    TimeZones.offsetLabel(zone),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            }
        },
    )
}

/** One on-device model option: name, specs and state-aware actions. */
@Composable
private fun ModelRow(
    spec: ModelSpec,
    state: ModelState,
    active: Boolean,
    onSelect: () -> Unit,
    onDownload: () -> Unit,
    onPause: () -> Unit,
    onDelete: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(19.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f))
            .border(
                1.dp,
                if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                RoundedCornerShape(19.dp),
            )
            .padding(13.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(spec.name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f), maxLines = 1)
            when {
                active && state is ModelState.Ready -> Pill("ACTIVE", icon = Icons.Rounded.CheckCircle, tint = MaterialTheme.colorScheme.primary, container = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f))
                active -> Pill("SELECTED", tint = MaterialTheme.colorScheme.secondary, container = MaterialTheme.colorScheme.secondary.copy(alpha = 0.15f))
                state is ModelState.Ready -> Pill("INSTALLED", tint = MaterialTheme.colorScheme.tertiary, container = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f))
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(spec.tagline, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(2.dp))
        Text(
            "${spec.params} · ${spec.quant} · ${spec.sizeLabel} · needs ${spec.recommendedRamGb} GB+ RAM",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, letterSpacing = 0.1.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(9.dp))
        when (state) {
            is ModelState.Ready -> {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!active) {
                        GhostButton(
                            text = "Use this model",
                            onClick = onSelect,
                            icon = Icons.Rounded.CheckCircle,
                            tint = MaterialTheme.colorScheme.onSurface,
                            container = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    ExtraSmallAction("Delete", onDelete)
                }
            }

            is ModelState.Downloading -> {
                val pct = (state.fraction * 100).toInt().coerceIn(0, 100)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Downloading", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.weight(1f))
                    Text("$pct%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { state.fraction },
                    modifier = Modifier.fillMaxWidth().height(7.dp).clip(CircleShape),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${mb(state.downloaded)} of ${spec.sizeLabel} · resumable",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    GhostButton(text = "Pause", onClick = onPause, icon = Icons.Rounded.Pause)
                }
            }

            is ModelState.Error -> {
                Text(state.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GhostButton(
                        text = if (state.downloaded > 0) "Resume download" else "Try again",
                        onClick = onDownload,
                        icon = Icons.Rounded.Download,
                        tint = MaterialTheme.colorScheme.secondary,
                        container = MaterialTheme.colorScheme.secondary.copy(alpha = 0.16f),
                    )
                    Spacer(Modifier.weight(1f))
                    ExtraSmallAction("Delete", onDelete)
                }
            }

            ModelState.NotInstalled -> {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!active) {
                        GhostButton(
                            text = "Use",
                            onClick = onSelect,
                            tint = MaterialTheme.colorScheme.onSurface,
                            container = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    GhostButton(
                        text = "Download ${spec.sizeLabel}",
                        onClick = onDownload,
                        icon = Icons.Rounded.Download,
                        tint = MaterialTheme.colorScheme.secondary,
                        container = MaterialTheme.colorScheme.secondary.copy(alpha = 0.16f),
                    )
                }
            }
        }
    }
}

@Composable
private fun ExtraSmallAction(text: String, onClick: () -> Unit) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    )
}

@Composable
private fun HowToRow(number: String, title: String, body: String) {
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 5.dp)) {
        Box(
            Modifier.size(24.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(number, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(2.dp))
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun GuideHelpCard(title: String, bullets: List<String>) {
    SurfaceCard(padding = PaddingValues(15.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(7.dp))
        bullets.forEachIndexed { index, line ->
            if (index > 0) Spacer(Modifier.height(5.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.padding(top = 7.dp).size(5.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun SettingsCategoryCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    value: String,
    tint: Color,
    onClick: () -> Unit,
) {
    SurfaceCard(onClick = onClick, padding = PaddingValues(horizontal = 14.dp, vertical = 13.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconTile(icon, tint = tint, size = 42.dp)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(2.dp))
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                Spacer(Modifier.height(3.dp))
                Text(value, style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.1.sp), color = tint, maxLines = 1)
            }
            Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun CardTitle(icon: ImageVector, title: String, subtitle: String, tint: Color = MaterialTheme.colorScheme.primary) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        IconTile(icon, tint = tint, size = 42.dp)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(1.dp))
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SettingSwitchRow(
    icon: ImageVector,
    title: String,
    body: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    showIcon: Boolean = true,
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (showIcon) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(1.dp))
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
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

private fun mb(bytes: Long): String = String.format(Locale.US, "%.0f MB", bytes / 1_000_000.0)

private fun prettyCloud(raw: String): String = com.letscode.buddy.net.prettyModelName(raw)

/** Kept for formatting large byte counts elsewhere if needed. */
@Suppress("unused")
private fun grouped(n: Long): String = NumberFormat.getIntegerInstance().format(n)

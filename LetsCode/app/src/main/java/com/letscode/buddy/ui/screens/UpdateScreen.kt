package com.letscode.buddy.ui.screens

import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.letscode.buddy.ui.components.CircleIconButton
import com.letscode.buddy.ui.components.GhostButton
import com.letscode.buddy.ui.components.IconTile
import com.letscode.buddy.ui.components.Overline
import com.letscode.buddy.ui.components.Pill
import com.letscode.buddy.ui.components.PrimaryButton
import com.letscode.buddy.ui.components.SurfaceCard
import com.letscode.buddy.ui.theme.Buddy
import com.letscode.buddy.update.UpdatePhase
import com.letscode.buddy.update.UpdateUiState
import com.letscode.buddy.update.formatUpdateBytes

/**
 * In-app updater — automatically checks the official release feed, downloads over HTTPS, verifies
 * SHA-256 + byte size, then hands the APK to Android's package installer. The header stays pinned.
 */
@Composable
fun UpdateScreen(
    state: UpdateUiState,
    autoCheckEnabled: Boolean,
    onBack: () -> Unit,
    onCheck: () -> Unit,
    onDownload: () -> Unit,
    onInstall: () -> Unit,
    onSetAutoCheck: (Boolean) -> Unit,
) {
    BackHandler(onBack = onBack)
    val latest = state.latest
    val newest = latest != null && latest.build > state.currentBuild
    val accent = when (state.phase) {
        UpdatePhase.AVAILABLE, UpdatePhase.DOWNLOADING -> MaterialTheme.colorScheme.primary
        UpdatePhase.READY_TO_INSTALL -> Buddy.Mint
        UpdatePhase.UP_TO_DATE -> Buddy.Mint
        UpdatePhase.ERROR -> Buddy.Coral
        else -> MaterialTheme.colorScheme.secondary
    }
    val stateLabel = when (state.phase) {
        UpdatePhase.IDLE -> "READY"
        UpdatePhase.CHECKING -> "CHECKING"
        UpdatePhase.UP_TO_DATE -> "UP TO DATE"
        UpdatePhase.AVAILABLE -> "UPDATE"
        UpdatePhase.DOWNLOADING -> "DOWNLOAD"
        UpdatePhase.READY_TO_INSTALL -> "INSTALL"
        UpdatePhase.ERROR -> "ERROR"
    }
    val heroIcon = when (state.phase) {
        UpdatePhase.DOWNLOADING -> Icons.Rounded.CloudDownload
        UpdatePhase.READY_TO_INSTALL -> Icons.Rounded.InstallMobile
        UpdatePhase.UP_TO_DATE -> Icons.Rounded.CheckCircle
        UpdatePhase.ERROR -> Icons.Rounded.ErrorOutline
        else -> Icons.Rounded.SystemUpdateAlt
    }
    val heroTitle = when (state.phase) {
        UpdatePhase.IDLE -> "Stay on the latest version"
        UpdatePhase.CHECKING -> "Checking for updates\u2026"
        UpdatePhase.UP_TO_DATE -> "You're on the latest version"
        UpdatePhase.AVAILABLE -> "Version ${latest?.version.orEmpty()} is available"
        UpdatePhase.DOWNLOADING -> "Downloading version ${latest?.version.orEmpty()}"
        UpdatePhase.READY_TO_INSTALL -> "Version ${latest?.version.orEmpty()} is ready to install"
        UpdatePhase.ERROR -> "Couldn't check for updates"
    }
    val heroBody = when (state.phase) {
        UpdatePhase.IDLE -> if (state.error.isNotBlank()) {
            "The last automatic check couldn't reach the update feed. Tap Check for updates to try again."
        } else {
            "Automatic checks are on. Let's Code looks for a newer release when the app opens and when you come back after a while."
        }
        UpdatePhase.CHECKING -> "Asking the official release feed for the newest version."
        UpdatePhase.UP_TO_DATE -> "Let's Code v${state.currentVersion} (build ${state.currentBuild}) is the newest release right now."
        UpdatePhase.AVAILABLE -> "A newer build is ready to download (${formatUpdateBytes(latest?.sizeBytes ?: 0L)}). Download it, then confirm Android's install prompt."
        UpdatePhase.DOWNLOADING -> "Saving ${latest?.fileName.orEmpty()} and checking its SHA-256 before the installer opens."
        UpdatePhase.READY_TO_INSTALL -> "Downloaded and SHA-256 verified (${formatUpdateBytes(latest?.sizeBytes ?: 0L)}). Android will ask you to confirm the install."
        UpdatePhase.ERROR -> state.error.ifBlank { "Check your connection and try again." }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        // ---------------------------------------------------------------- pinned header
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CircleIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack, size = 44.dp)
            Column(Modifier.weight(1f)) {
                Overline("KEEP IT FRESH", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(1.dp))
                Text("App update", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
            }
            Pill(text = stateLabel, tint = accent, container = accent.copy(alpha = 0.15f))
        }

        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 34.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // ---------------------------------------------------------------- hero status
            SurfaceCard(
                padding = PaddingValues(0.dp),
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                borderColor = accent.copy(alpha = 0.5f),
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    accent.copy(alpha = 0.24f),
                                    MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0f),
                                    accent.copy(alpha = 0.10f),
                                ),
                            ),
                        )
                        .padding(18.dp),
                ) {
                    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(
                            Modifier.size(50.dp).clip(RoundedCornerShape(16.dp)).background(accent.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(heroIcon, null, tint = accent, modifier = Modifier.size(26.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(heroTitle, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
                            Spacer(Modifier.height(4.dp))
                            Text(heroBody, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pill(
                            text = "INSTALLED v${state.currentVersion} \u00b7 ${state.currentBuild}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            container = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        )
                        if (latest != null && latest.build > 0 && state.phase != UpdatePhase.IDLE) {
                            Pill(
                                text = "LATEST v${latest.version} \u00b7 ${latest.build}",
                                tint = if (newest) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                container = (if (newest) accent else MaterialTheme.colorScheme.onSurfaceVariant).copy(alpha = 0.14f),
                            )
                        }
                    }

                    if (state.phase == UpdatePhase.DOWNLOADING) {
                        Spacer(Modifier.height(14.dp))
                        LinearProgressIndicator(
                            progress = { state.progress.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        )
                        Spacer(Modifier.height(7.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${(state.progress.coerceIn(0f, 1f) * 100).toInt()}% \u00b7 ${formatUpdateBytes(state.downloadedBytes)} of ${formatUpdateBytes(state.totalBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                if (latest != null) latest.fileName else "Downloading",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    if (state.error.isNotBlank() && state.phase != UpdatePhase.DOWNLOADING) {
                        Spacer(Modifier.height(12.dp))
                        InlineNotice(text = state.error, tint = Buddy.Coral, icon = Icons.Rounded.ErrorOutline)
                    } else if (state.message.isNotBlank() && state.phase != UpdatePhase.AVAILABLE) {
                        Spacer(Modifier.height(12.dp))
                        InlineNotice(text = state.message, tint = accent, icon = Icons.Rounded.CheckCircle)
                    }

                    Spacer(Modifier.height(14.dp))
                    when (state.phase) {
                        UpdatePhase.CHECKING -> PrimaryButton(
                            text = "Checking for updates\u2026",
                            onClick = {},
                            modifier = Modifier.fillMaxWidth(),
                            icon = Icons.Rounded.Refresh,
                            enabled = false,
                            loading = true,
                        )
                        UpdatePhase.DOWNLOADING -> PrimaryButton(
                            text = "Downloading update\u2026",
                            onClick = {},
                            modifier = Modifier.fillMaxWidth(),
                            icon = Icons.Rounded.CloudDownload,
                            enabled = false,
                            loading = true,
                        )
                        UpdatePhase.READY_TO_INSTALL -> PrimaryButton(
                            text = if (state.needsInstallPermission) "Allow installs & continue" else "Install update",
                            onClick = onInstall,
                            modifier = Modifier.fillMaxWidth(),
                            icon = if (state.needsInstallPermission) Icons.Rounded.OpenInNew else Icons.Rounded.InstallMobile,
                        )
                        UpdatePhase.AVAILABLE -> PrimaryButton(
                            text = "Download update",
                            onClick = onDownload,
                            modifier = Modifier.fillMaxWidth(),
                            icon = Icons.Rounded.CloudDownload,
                        )
                        UpdatePhase.IDLE, UpdatePhase.ERROR -> PrimaryButton(
                            text = "Check for updates",
                            onClick = onCheck,
                            modifier = Modifier.fillMaxWidth(),
                            icon = Icons.Rounded.Refresh,
                        )
                        UpdatePhase.UP_TO_DATE -> PrimaryButton(
                            text = "Check again",
                            onClick = onCheck,
                            modifier = Modifier.fillMaxWidth(),
                            icon = Icons.Rounded.Refresh,
                            container = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    if (state.phase == UpdatePhase.AVAILABLE) {
                        Spacer(Modifier.height(8.dp))
                        GhostButton(
                            text = "Check again",
                            onClick = onCheck,
                            modifier = Modifier.fillMaxWidth(),
                            icon = Icons.Rounded.Refresh,
                        )
                    }
                }
            }

            // ---------------------------------------------------------------- install permission guide
            if (state.phase == UpdatePhase.READY_TO_INSTALL && state.needsInstallPermission) {
                SurfaceCard(padding = PaddingValues(14.dp), borderColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.38f)) {
                    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Rounded.Info, null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
                        Column(Modifier.weight(1f)) {
                            Text("One Android setting", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onSurface)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "Android needs your permission to install updates from Let's Code. Tap \u201cAllow installs & continue\u201d above, turn on \u201cAllow from this source\u201d on the page that opens, then come back \u2014 the installer opens automatically.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // ---------------------------------------------------------------- what's new
            if (latest != null && latest.releaseNotes.isNotEmpty()) {
                SurfaceCard(padding = PaddingValues(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (newest) "What's new in ${latest.version}" else "Release notes \u00b7 v${latest.version}",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                "Build ${latest.build} \u00b7 ${formatUpdateBytes(latest.sizeBytes)} \u00b7 Android ${latest.minAndroid}+",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (newest) Pill(text = "NEW", tint = accent, container = accent.copy(alpha = 0.14f))
                    }
                    Spacer(Modifier.height(11.dp))
                    latest.releaseNotes.forEachIndexed { index, note ->
                        if (index > 0) Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.Top) {
                            Box(
                                Modifier.padding(top = 6.dp).size(6.dp).clip(CircleShape).background(accent),
                            )
                            Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            // ---------------------------------------------------------------- automatic checks
            SurfaceCard(padding = PaddingValues(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    IconTile(Icons.Rounded.SystemUpdateAlt, tint = MaterialTheme.colorScheme.primary, size = 40.dp)
                    Column(Modifier.weight(1f)) {
                        Text("Automatic update checks", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onSurface)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "Look for a newer version when Let's Code opens and when you come back after 30+ minutes. Nothing installs without your confirmation.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = autoCheckEnabled,
                        onCheckedChange = onSetAutoCheck,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                            checkedTrackColor = MaterialTheme.colorScheme.primary,
                            uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                            uncheckedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f),
                        ),
                    )
                }
                if (state.checkedAt > 0L && state.phase != UpdatePhase.CHECKING && state.phase != UpdatePhase.DOWNLOADING) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Last checked " + DateUtils.getRelativeTimeSpanString(
                            state.checkedAt,
                            System.currentTimeMillis(),
                            DateUtils.MINUTE_IN_MILLIS,
                        ).toString().replaceFirstChar { it.lowercase() },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // ---------------------------------------------------------------- good to know
            SurfaceCard(
                padding = PaddingValues(16.dp),
                borderColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f),
            ) {
                Text("How updates work", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(7.dp))
                Text(
                    "\u2022 Updates come only from the official release feed over HTTPS and are checked against the published SHA-256 and byte size before Android's installer can open them.\n" +
                        "\u2022 Android always shows its own install screen so you stay in control \u2014 there is no silent background install.\n" +
                        "\u2022 Your handbook, chats, notes, checklist, submission pack and settings stay exactly as they are after updating.\n" +
                        "\u2022 If the download is interrupted, the partial file is deleted and you can simply try again.\n" +
                        "\u2022 Release feed: letscode-app.djalokyt27.workers.dev/release.json",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 19.sp,
                )
            }
        }
    }
}

@Composable
private fun InlineNotice(text: String, tint: Color, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(tint.copy(alpha = 0.10f))
            .border(1.dp, tint.copy(alpha = 0.38f), RoundedCornerShape(14.dp))
            .padding(12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.Top) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
        }
    }
}

package com.letscode.buddy.ui.onboarding

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.letscode.buddy.core.PermissionChecks
import com.letscode.buddy.ui.components.GhostButton
import com.letscode.buddy.ui.components.IconTile
import com.letscode.buddy.ui.components.Overline
import com.letscode.buddy.ui.components.Pill
import com.letscode.buddy.ui.components.PrimaryButton
import com.letscode.buddy.ui.components.SurfaceCard

private enum class SpecialStep { EXACT_ALARMS, FULL_SCREEN_CALLS, BATTERY }

/**
 * First-run permission walkthrough shown right after onboarding. One tap on "Allow all
 * permissions" asks for notifications + microphone, then walks through the three special
 * Android access pages (exact alarms, full-screen call alerts, unrestricted battery) that
 * let Buddy ring like a phone call even when the app is closed. Every row can also be granted
 * individually, and "Continue to app" is always available.
 */
@Composable
fun PermissionSetupScreen(onContinue: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var tick by remember { mutableIntStateOf(0) }

    // Re-check permissions whenever we come back to this screen from a system dialog or Settings.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) tick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notifications = remember(tick) { PermissionChecks.canPostNotifications(context) }
    val microphone = remember(tick) { PermissionChecks.canRecordAudio(context) }
    val exactAlarms = remember(tick) { PermissionChecks.canScheduleExact(context) }
    val fullScreen = remember(tick) { PermissionChecks.canUseFullScreenIntent(context) }
    val battery = remember(tick) { PermissionChecks.isIgnoringBatteryOptimizations(context) }
    val allGranted = notifications && microphone && exactAlarms && fullScreen && battery

    var autoContinueAfterStandard by remember { mutableStateOf(false) }
    var specialQueue by remember { mutableStateOf(listOf<SpecialStep>()) }
    var waitingForSettings by remember { mutableStateOf(false) }

    fun missingSpecials(): List<SpecialStep> = buildList {
        if (!PermissionChecks.canScheduleExact(context)) add(SpecialStep.EXACT_ALARMS)
        if (!PermissionChecks.canUseFullScreenIntent(context)) add(SpecialStep.FULL_SCREEN_CALLS)
        if (!PermissionChecks.isIgnoringBatteryOptimizations(context)) add(SpecialStep.BATTERY)
    }

    fun openAppDetails() {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    fun settingsIntent(step: SpecialStep): Intent? {
        val pkg = Uri.parse("package:${context.packageName}")
        return when (step) {
            SpecialStep.EXACT_ALARMS ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkg) else null
            SpecialStep.FULL_SCREEN_CALLS ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkg)
                } else null
            SpecialStep.BATTERY -> Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg)
        }
    }

    val settingsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        tick++
        waitingForSettings = false
        specialQueue = specialQueue.drop(1)
    }

    // Launch queued special-access settings pages one at a time, advancing when each returns.
    LaunchedEffect(specialQueue, waitingForSettings) {
        if (!waitingForSettings && specialQueue.isNotEmpty()) {
            val step = specialQueue.first()
            val intent = settingsIntent(step)
            if (intent == null) {
                // Not needed on this Android version — skip it.
                specialQueue = specialQueue.drop(1)
            } else {
                waitingForSettings = true
                tick++
                runCatching { settingsLauncher.launch(intent) }.onFailure {
                    waitingForSettings = false
                    specialQueue = emptyList()
                    openAppDetails()
                }
            }
        }
    }

    val standardLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        tick++
        if (autoContinueAfterStandard) {
            autoContinueAfterStandard = false
            val next = missingSpecials()
            if (next.isNotEmpty()) specialQueue = next
        }
    }

    fun requestStandard(alsoSpecials: Boolean) {
        val missing = buildList {
            if (Build.VERSION.SDK_INT >= 33 && !PermissionChecks.canPostNotifications(context)) add(Manifest.permission.POST_NOTIFICATIONS)
            if (!PermissionChecks.canRecordAudio(context)) add(Manifest.permission.RECORD_AUDIO)
        }
        if (missing.isEmpty()) {
            if (alsoSpecials) {
                val next = missingSpecials()
                if (next.isNotEmpty()) specialQueue = next
            }
            tick++
            return
        }
        autoContinueAfterStandard = alsoSpecials
        runCatching { standardLauncher.launch(missing.toTypedArray()) }.onFailure {
            autoContinueAfterStandard = false
            tick++
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp)
            .padding(top = 18.dp, bottom = 22.dp),
    ) {
        Overline("Almost done", color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(8.dp))
        Text(
            "Let Buddy reach you",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "These five permissions let Buddy ring you at checkpoints, hear you on calls and caption what you say. Tap Allow all permissions, or skip for now \u2014 you can change them any time in Plan \u2192 Reliability.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(18.dp))

        SurfaceCard(padding = androidx.compose.foundation.layout.PaddingValues(6.dp)) {
            PermissionRow(
                icon = Icons.Rounded.Notifications,
                title = "Notifications",
                body = "Organizer messages, reminders and incoming call alerts.",
                granted = notifications,
                onClick = { requestStandard(false) },
            )
            RowDivider()
            PermissionRow(
                icon = Icons.Rounded.Mic,
                title = "Microphone",
                body = "Talk to Buddy on calls and see what you say as live captions.",
                granted = microphone,
                onClick = { requestStandard(false) },
            )
            RowDivider()
            PermissionRow(
                icon = Icons.Rounded.Alarm,
                title = "Exact alarms",
                body = "Ring at the exact minute for kickoff, breaks and deadlines.",
                granted = exactAlarms,
                onClick = { specialQueue = listOf(SpecialStep.EXACT_ALARMS) },
            )
            RowDivider()
            PermissionRow(
                icon = Icons.Rounded.PhoneInTalk,
                title = "Full-screen calls",
                body = "Show incoming Buddy calls over the lock screen.",
                granted = fullScreen,
                onClick = { specialQueue = listOf(SpecialStep.FULL_SCREEN_CALLS) },
            )
            RowDivider()
            PermissionRow(
                icon = Icons.Rounded.BatterySaver,
                title = "Unrestricted battery",
                body = "Keep calls and messages arriving when the app is closed or the phone is dozing.",
                granted = battery,
                onClick = { specialQueue = listOf(SpecialStep.BATTERY) },
            )
        }

        Spacer(Modifier.height(18.dp))
        PrimaryButton(
            text = if (allGranted) "Continue to app" else "Allow all permissions",
            onClick = { if (allGranted) onContinue() else requestStandard(true) },
            modifier = Modifier.fillMaxWidth(),
            loading = specialQueue.isNotEmpty() || waitingForSettings,
        )
        if (!allGranted) {
            Spacer(Modifier.height(10.dp))
            GhostButton(
                text = "Continue to app",
                onClick = onContinue,
                modifier = Modifier.fillMaxWidth(),
                tint = MaterialTheme.colorScheme.onSurface,
                container = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            "Android opens a small settings page for each special permission. Come back to the app after each one and its check turns green.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun RowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 12.dp),
        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
    )
}

@Composable
private fun PermissionRow(
    icon: ImageVector,
    title: String,
    body: String,
    granted: Boolean,
    onClick: () -> Unit,
) {
    val tint = if (granted) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(enabled = !granted, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        IconTile(icon = icon, tint = tint, size = 40.dp)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(1.dp))
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.size(2.dp))
        Pill(
            text = if (granted) "ALLOWED" else "ALLOW",
            tint = tint,
            container = tint.copy(alpha = 0.14f),
        )
    }
}

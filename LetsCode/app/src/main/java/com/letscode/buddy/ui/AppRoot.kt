package com.letscode.buddy.ui

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.letscode.buddy.calls.CallNotifier
import com.letscode.buddy.core.CallReason
import com.letscode.buddy.ui.call.CallScreen
import com.letscode.buddy.ui.components.BuddyBackground
import com.letscode.buddy.ui.components.BuddyBottomBar
import com.letscode.buddy.ui.components.BuddyOrb
import com.letscode.buddy.ui.components.BuddyTab
import com.letscode.buddy.ui.components.OrbMode
import com.letscode.buddy.ui.components.Overline
import com.letscode.buddy.ui.onboarding.OnboardingScreen
import com.letscode.buddy.ui.screens.BridgeScreen
import com.letscode.buddy.ui.screens.ChatScreen
import com.letscode.buddy.ui.screens.CoachScreen
import com.letscode.buddy.ui.screens.DocsScreen
import com.letscode.buddy.ui.screens.HqScreen
import com.letscode.buddy.ui.screens.HomeScreen
import com.letscode.buddy.ui.screens.HelpScreen
import com.letscode.buddy.ui.screens.PlanScreen
import com.letscode.buddy.ui.screens.SettingsScreen
import com.letscode.buddy.ui.screens.SubmissionScreen
import com.letscode.buddy.ui.screens.TeamScreen
import com.letscode.buddy.ui.screens.UpdateScreen
import com.letscode.buddy.ui.theme.LetsCodeTheme
import com.letscode.buddy.ui.theme.SpaceGrotesk
import kotlinx.coroutines.delay

enum class MainTab(val label: String) {
    HOME("Home"),
    CHAT("Chat"),
    DOCS("Docs"),
    PLAN("Plan"),
    SETTINGS("Settings"),
}

private val MainTabs = listOf(
    BuddyTab("Home", Icons.Outlined.Home, Icons.Rounded.Home),
    BuddyTab("Chat", Icons.Outlined.Forum, Icons.Rounded.Forum),
    BuddyTab("Docs", Icons.Outlined.MenuBook, Icons.Rounded.MenuBook),
    BuddyTab("Plan", Icons.Outlined.Checklist, Icons.Rounded.Checklist),
    BuddyTab("Settings", Icons.Outlined.Settings, Icons.Rounded.Settings),
)

@Composable
fun AppRoot(appVm: AppViewModel, chatVm: ChatViewModel, callVm: CallViewModel) {
    val settings by appVm.settings.collectAsStateWithLifecycle()
    val activeDoc by appVm.activeDoc.collectAsStateWithLifecycle()
    val callState by callVm.state.collectAsStateWithLifecycle()
    val bridgeState by appVm.bridgeState.collectAsStateWithLifecycle()
    val bridgeOpenSignal by AiBridgeNavigation.openSignal.collectAsStateWithLifecycle()
    val updateState by appVm.updateState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val darkTheme = when (settings.themeMode) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }

    LetsCodeTheme(darkTheme = darkTheme, dynamicColor = settings.dynamicColor) {
        LaunchedEffect(activeDoc?.id) { chatVm.bind(activeDoc?.id ?: -1L) }
        LaunchedEffect(Unit) {
            appVm.toasts.collect { message ->
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            }
        }
        DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) appVm.onAppResumedForUpdate()
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }

        var booted by rememberSaveable { mutableStateOf(false) }
        var replayOnboarding by rememberSaveable { mutableStateOf(false) }
        var bridgeOpen by rememberSaveable { mutableStateOf(false) }
        var updateOpen by rememberSaveable { mutableStateOf(false) }
        var hqScreen by rememberSaveable { mutableStateOf("") }
        var tabName by rememberSaveable { mutableStateOf(MainTab.HOME.name) }
        val tab = runCatching { MainTab.valueOf(tabName) }.getOrDefault(MainTab.HOME)

        LaunchedEffect(bridgeOpenSignal) {
            if (bridgeOpenSignal > 0L) bridgeOpen = true
        }

        LaunchedEffect(Unit) {
            delay(1150)
            booted = true
        }

        Box(Modifier.fillMaxSize()) {
            BuddyBackground {
                when {
                    !booted -> SplashView()
                    !settings.onboardingDone || replayOnboarding -> OnboardingScreen(
                        initial = settings,
                        onDone = { name, role, eventName, startAt, deadlineAt, wakeOnStart, track, skillLevel, teamSize, interests ->
                            appVm.completeOnboarding(name, role, eventName, startAt, deadlineAt, wakeOnStart, track, skillLevel, teamSize, interests)
                            replayOnboarding = false
                            tabName = MainTab.HOME.name
                        },
                        onSkip = if (replayOnboarding) {
                            { replayOnboarding = false }
                        } else null,
                    )

                    // First run: ask for every permission Buddy needs (notifications, microphone,
                    // exact alarms, full-screen calls, unrestricted battery) before Home opens.
                    !settings.permissionsSetupDone -> com.letscode.buddy.ui.onboarding.PermissionSetupScreen(
                        onContinue = { appVm.completePermissionsSetup() },
                    )

                    else -> {
                        Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            when (tab) {
                                MainTab.HOME -> {
                                    val tasks by appVm.tasks.collectAsStateWithLifecycle()
                                    val schedules by appVm.schedules.collectAsStateWithLifecycle()
                                    val modelState by appVm.modelState.collectAsStateWithLifecycle()
                                    val handbookHealth by appVm.handbookHealth.collectAsStateWithLifecycle()
                                    HomeScreen(
                                        settings = settings,
                                        activeDoc = activeDoc,
                                        schedules = schedules,
                                        tasks = tasks,
                                        modelState = modelState,
                                        onOpenChat = { tabName = MainTab.CHAT.name },
                                        onOpenDocs = { tabName = MainTab.DOCS.name },
                                        onOpenPlan = { tabName = MainTab.PLAN.name },
                                        onOpenSettings = { tabName = MainTab.SETTINGS.name },
                                        onCallMeNow = { appVm.callMeNow() },
                                        onRingSoon = { appVm.ringSoon(10) },
                                        onLoadSample = { appVm.importSample() },
                                        onDownloadModel = { appVm.downloadModel() },
                                        onOpenBridge = { bridgeOpen = true },
                                        bridgeRunning = bridgeState.running,
                                        bridgeSignedIn = bridgeState.signedIn,
                                        autoPlan = settings.autoPlan,
                                        onAutoPlan = { appVm.applyHackathonPlan() },
                                        onAgentCommand = { cmd -> appVm.runAgentCommand(cmd) },
                                        health = handbookHealth,
                                        onOpenSubmission = { hqScreen = "submission" },
                                        onOpenTeam = { hqScreen = "team" },
                                        onOpenHelp = { hqScreen = "help" },
                                        onAskBuddy = { question ->
                                            chatVm.queueQuestion(question)
                                            tabName = MainTab.CHAT.name
                                        },
                                        onOpenHq = { hqScreen = HqRoutes.HQ },
                                        onOpenHqRoute = { hqScreen = it },
                                        updateState = updateState,
                                        onOpenUpdate = { updateOpen = true },
                                    )
                                }

                                MainTab.CHAT -> ChatScreen(
                                    chatVm = chatVm,
                                    appVm = appVm,
                                    doc = activeDoc,
                                    settings = settings,
                                    onOpenDocs = { tabName = MainTab.DOCS.name },
                                    onOpenSettings = { tabName = MainTab.SETTINGS.name },
                                )

                                MainTab.DOCS -> {
                                    val docs by appVm.documents.collectAsStateWithLifecycle()
                                    val importing by appVm.importing.collectAsStateWithLifecycle()
                                    val handbookHealth by appVm.handbookHealth.collectAsStateWithLifecycle()
                                    val handbookGaps by appVm.handbookGaps.collectAsStateWithLifecycle()
                                    DocsScreen(
                                        docs = docs,
                                        activeDoc = activeDoc,
                                        importing = importing,
                                        onImportUri = { uri -> appVm.importUri(uri) },
                                        onImportPasted = { title, text -> appVm.importPasted(title, text) },
                                        onLoadSample = { appVm.importSample() },
                                        onSetActive = { appVm.setActiveDoc(it) },
                                        onDelete = { appVm.deleteDoc(it) },
                                        onOpenChat = { tabName = MainTab.CHAT.name },
                                        health = handbookHealth,
                                        gaps = handbookGaps,
                                    )
                                }

                                MainTab.PLAN -> {
                                    val tasks by appVm.tasks.collectAsStateWithLifecycle()
                                    val schedules by appVm.schedules.collectAsStateWithLifecycle()
                                    val callLogs by appVm.callLogs.collectAsStateWithLifecycle()
                                    val extracting by appVm.extractingTasks.collectAsStateWithLifecycle()
                                    PlanScreen(
                                        settings = settings,
                                        activeDoc = activeDoc,
                                        tasks = tasks,
                                        schedules = schedules,
                                        callLogs = callLogs,
                                        extracting = extracting,
                                        autoPlan = settings.autoPlan,
                                        onToggleTask = { appVm.toggleTask(it) },
                                        onAddTask = { title, detail -> appVm.addTask(title, detail) },
                                        onDeleteTask = { appVm.deleteTask(it) },
                                        onGenerateChecklist = { appVm.generateChecklist() },
                                        onSetAutoPlan = { enabled -> appVm.setAutoPlan(enabled) },
                                        onRebuildPlan = { appVm.applyHackathonPlan() },
                                        onSetScheduleEnabled = { id, enabled -> appVm.setScheduleEnabled(id, enabled) },
                                        onAddCustomCall = { title, note, at -> appVm.addCustomCall(title, note, at) },
                                        onDeleteSchedule = { appVm.deleteSchedule(it) },
                                        onSetDailyBriefTime = { appVm.setDailyBriefTime(it) },
                                        onRingSoon = { appVm.ringSoon(10) },
                                        onPreviewCall = { reason: CallReason -> appVm.previewCall(reason) },
                                        onOpenDocs = { tabName = MainTab.DOCS.name },
                                        onOpenSettings = { tabName = MainTab.SETTINGS.name },
                                        onSetQuietHours = { enabled, start, end -> appVm.updateQuietHours(enabled, start, end) },
                                    )
                                }

                                MainTab.SETTINGS -> {
                                    val modelStates by appVm.modelStates.collectAsStateWithLifecycle()
                                    val cloudStatus by appVm.cloudStatus.collectAsStateWithLifecycle()
                                    SettingsScreen(
                                        settings = settings,
                                        modelStates = modelStates,
                                        cloudStatus = cloudStatus,
                                        onSaveProfile = { name, role, eventName, startAt, deadlineAt, wakeOnStart ->
                                            appVm.updateProfileFull(name, role, eventName, startAt, deadlineAt, wakeOnStart)
                                        },
                                        onSaveCloud = { url, cloudAi, cloudVoice ->
                                            appVm.updateCloudConfig(url, cloudAi, cloudVoice)
                                        },
                                        onSetBackgroundLink = { enabled -> appVm.setBackgroundLink(enabled) },
                                        onHearSample = { text -> appVm.playVoiceSample(text) },
                                        onSelectModel = { id -> appVm.selectModel(id) },
                                        onDownloadModel = { id -> appVm.downloadModel(id) },
                                        onPauseModel = { id -> appVm.pauseModelDownload(id) },
                                        onDeleteModel = { id -> appVm.deleteModel(id) },
                                        onSetThemeMode = { appVm.setThemeMode(it) },
                                        onSetDynamicColor = { appVm.setDynamicColor(it) },
                                        onSetSpeechRate = { appVm.setSpeechRate(it) },
                                        onSetHaptics = { appVm.setHaptics(it) },
                                        onSetWifiOnly = { appVm.setWifiOnlyModelDownload(it) },
                                        onReplayOnboarding = { replayOnboarding = true },
                                        onSetTimezone = { id -> appVm.setTimezone(id) },
                                        updateState = updateState,
                                        onOpenUpdate = { updateOpen = true },
                                    )
                                }
                            }
                        }
                        BuddyBottomBar(
                            tabs = MainTabs,
                            selected = tab.ordinal,
                            onSelect = { tabName = MainTab.entries[it].name },
                        )
                        }

                        if (bridgeOpen) {
                            Surface(
                                modifier = Modifier.fillMaxSize(),
                                color = MaterialTheme.colorScheme.background,
                            ) {
                                BridgeScreen(
                                    state = bridgeState,
                                    onBack = { bridgeOpen = false },
                                    onStart = { appVm.startBridge() },
                                    onStop = { appVm.stopBridge() },
                                    onSignIn = { appVm.beginBridgeSignIn() },
                                    onCancelSignIn = { appVm.cancelBridgeSignIn() },
                                    onSignOut = { appVm.signOutBridge() },
                                    onTest = { appVm.testBridge() },
                                )
                            }
                        }

                        if (updateOpen) {
                            Surface(
                                modifier = Modifier.fillMaxSize(),
                                color = MaterialTheme.colorScheme.background,
                            ) {
                                UpdateScreen(
                                    state = updateState,
                                    autoCheckEnabled = settings.autoUpdateCheck,
                                    onBack = { updateOpen = false },
                                    onCheck = { appVm.checkForUpdate(silent = false) },
                                    onDownload = { appVm.downloadUpdate() },
                                    onInstall = { appVm.installUpdate() },
                                    onSetAutoCheck = { appVm.setAutoUpdateCheck(it) },
                                )
                            }
                        }

                        if (hqScreen.isNotEmpty()) {
                            Surface(
                                modifier = Modifier.fillMaxSize(),
                                color = MaterialTheme.colorScheme.background,
                            ) {
                                when (hqScreen) {
                                    HqRoutes.HQ -> HqScreen(
                                        appVm = appVm,
                                        onBack = { hqScreen = "" },
                                        onNavigate = { hqScreen = it },
                                    )

                                    HqRoutes.SUBMISSION -> SubmissionScreen(
                                        settings = settings,
                                        onBack = { hqScreen = HqRoutes.HQ },
                                        onSave = { t, p, r, v, b, rd, j, prob, bn ->
                                            appVm.updateSubmission(t, p, r, v, b, rd, j, problem = prob, buildNote = bn)
                                        },
                                        onOpenReadme = { hqScreen = HqRoutes.README },
                                        onOpenPanic = { hqScreen = HqRoutes.PANIC },
                                    )

                                    HqRoutes.TEAM -> TeamScreen(appVm = appVm, onBack = { hqScreen = HqRoutes.HQ })

                                    HqRoutes.HELP -> HelpScreen(appVm = appVm, onBack = { hqScreen = HqRoutes.HQ })

                                    else -> CoachScreen(
                                        route = hqScreen,
                                        appVm = appVm,
                                        onBack = { hqScreen = HqRoutes.HQ },
                                        onNavigate = { hqScreen = it },
                                        onOpenPlan = {
                                            hqScreen = ""
                                            tabName = MainTab.PLAN.name
                                        },
                                        onAskBuddy = { question ->
                                            hqScreen = ""
                                            chatVm.queueQuestion(question)
                                            tabName = MainTab.CHAT.name
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = callState.visible,
                enter = slideInVertically(animationSpec = tween(320)) { it } + fadeIn(tween(220)),
                exit = slideOutVertically(animationSpec = tween(260)) { it } + fadeOut(tween(200)),
            ) {
                CallScreen(
                    state = callState,
                    onAccept = callVm::accept,
                    onDecline = { callVm.decline(missed = false) },
                    onToggleMute = callVm::toggleMute,
                    onToggleSpeaker = callVm::toggleSpeaker,
                    onToggleTyping = callVm::toggleTyping,
                    onSendTyped = { callVm.sendTyped(it) },
                    onEnd = { callVm.endCall() },
                    onDismissEnded = { callVm.dismissEnded() },
                    onMicGranted = { callVm.onMicGranted() },
                )
            }
        }
    }
}

@Composable
private fun SplashView() {
    val transition = rememberInfiniteTransition(label = "splash")
    val glow by transition.animateFloat(
        0.55f, 1f,
        infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Reverse),
        label = "glow",
    )
    Box(
        Modifier.fillMaxSize().padding(horizontal = 32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            BuddyOrb(size = 132.dp, mode = OrbMode.THINKING)
            Spacer(Modifier.height(26.dp))
            Text(
                text = "Let's Code",
                style = MaterialTheme.typography.displayMedium.copy(
                    fontFamily = SpaceGrotesk,
                    brush = Brush.horizontalGradient(
                        listOf(
                            MaterialTheme.colorScheme.onBackground,
                            MaterialTheme.colorScheme.primary,
                        ),
                    ),
                    fontSize = 44.sp,
                ),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(10.dp))
            Overline("Your on-device hackathon buddy", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = glow))
        }
    }
}

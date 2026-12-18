package com.letscode.buddy.ui.call

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.letscode.buddy.ai.Prompting
import com.letscode.buddy.core.CallReason
import com.letscode.buddy.core.PermissionChecks
import com.letscode.buddy.core.CallRequest
import com.letscode.buddy.core.TimeFmt
import com.letscode.buddy.ui.CallPhase
import com.letscode.buddy.ui.CallTurn
import com.letscode.buddy.ui.CallUiState
import com.letscode.buddy.ui.components.BuddyOrb
import com.letscode.buddy.ui.components.OrbMode
import com.letscode.buddy.ui.components.Overline
import com.letscode.buddy.ui.components.Pill
import com.letscode.buddy.ui.components.PrimaryButton
import com.letscode.buddy.ui.components.TypingDots
import com.letscode.buddy.ui.components.WaveformBars
import com.letscode.buddy.ui.theme.Buddy
import com.letscode.buddy.ui.theme.JetBrainsMono
import com.letscode.buddy.ui.theme.SpaceGrotesk
import kotlinx.coroutines.delay

private val CallText = Color(0xFFF5F7F1)
private val CallDim = Color(0xFF9BA4B4)

@Composable
fun CallScreen(
    state: CallUiState,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onToggleTyping: () -> Unit,
    onSendTyped: (String) -> Unit,
    onEnd: () -> Unit,
    onDismissEnded: () -> Unit,
    onMicGranted: () -> Unit,
) {
    // The call surface is always dark ink, so force light system-bar icons while visible,
    // then restore whatever the app theme uses (light theme = dark icons) on exit.
    val view = LocalView.current
    val context = LocalContext.current
    val appUsesLightBars = MaterialTheme.colorScheme.background.luminance() > 0.5f
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) onMicGranted()
    }
    var micAsked by remember { mutableStateOf(false) }
    LaunchedEffect(state.phase) {
        // Ask for the microphone as soon as a call becomes active, instead of waiting for the user
        // to discover the banner. If they decline, the in-call banner still lets them retry or type.
        if (state.phase != CallPhase.INCOMING && state.phase != CallPhase.ENDED &&
            !PermissionChecks.canRecordAudio(context) && !micAsked
        ) {
            micAsked = true
            runCatching { micLauncher.launch(android.Manifest.permission.RECORD_AUDIO) }
        }
    }
    val enableMic: (() -> Unit)? = if (state.phase != CallPhase.INCOMING && state.phase != CallPhase.ENDED && !state.micAvailable) {
        { micLauncher.launch(android.Manifest.permission.RECORD_AUDIO) }
    } else null
    DisposableEffect(Unit) {
        val window = (view.context as? Activity)?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = false
            controller.isAppearanceLightNavigationBars = false
            // Keep the screen awake while the call surface is on screen.
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = appUsesLightBars
                controller.isAppearanceLightNavigationBars = appUsesLightBars
                window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }

    // System Back behaves like the phone app: decline while ringing, hang up while talking,
    // close the summary once ended — never silently leaves a call running behind the app.
    BackHandler(enabled = true) {
        when (state.phase) {
            CallPhase.INCOMING -> onDecline()
            CallPhase.ENDED -> onDismissEnded()
            else -> onEnd()
        }
    }

    Box(Modifier.fillMaxSize().background(Buddy.Ink)) {
        // Ambient call backdrop
        Canvas(Modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color(0xFF101A0A),
                    0.45f to Color(0xFF0A0C10),
                    1f to Color(0xFF0C1018),
                ),
            )
            drawRect(
                brush = Brush.radialGradient(
                    listOf(Buddy.Lime.copy(alpha = 0.16f), Color.Transparent),
                    center = androidx.compose.ui.geometry.Offset(size.width * 0.5f, size.height * 0.32f),
                    radius = size.width * 0.85f,
                ),
            )
            drawRect(
                brush = Brush.radialGradient(
                    listOf(Buddy.Violet.copy(alpha = 0.16f), Color.Transparent),
                    center = androidx.compose.ui.geometry.Offset(size.width * 0.95f, size.height * 0.95f),
                    radius = size.width * 0.8f,
                ),
            )
        }

        when (state.phase) {
            CallPhase.INCOMING -> IncomingCall(state, onAccept, onDecline)
            CallPhase.ENDED -> EndedCall(state, onDismissEnded)
            else -> ActiveCall(
                state = state,
                onToggleMute = onToggleMute,
                onToggleSpeaker = onToggleSpeaker,
                onToggleTyping = onToggleTyping,
                onSendTyped = onSendTyped,
                onEnd = onEnd,
                onEnableMic = enableMic,
            )
        }
    }
}

// ---------------------------------------------------------------------------- incoming

@Composable
private fun IncomingCall(state: CallUiState, onAccept: () -> Unit, onDecline: () -> Unit) {
    val request = state.request
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(22.dp))
        Overline("Incoming call · Let's Code", color = Buddy.Lime.copy(alpha = 0.85f))
        Spacer(Modifier.height(4.dp))
        Text(
            text = incomingKind(request),
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
            color = CallDim,
        )

        Spacer(Modifier.weight(0.8f))
        BuddyOrb(size = 200.dp, mode = OrbMode.RINGING)
        Spacer(Modifier.height(30.dp))
        Text(
            text = request?.title?.ifBlank { "Buddy is calling" } ?: "Buddy is calling",
            style = MaterialTheme.typography.displaySmall.copy(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Bold),
            color = CallText,
            textAlign = TextAlign.Center,
        )
        if (!request?.subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = request?.subtitle.orEmpty(),
                style = MaterialTheme.typography.bodyLarge,
                color = CallDim,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }
        Spacer(Modifier.height(18.dp))
        Pill(
            text = if (request?.autoAccept == true) "Answering…" else "Tap answer to hear your brief",
            tint = Buddy.Lime,
            container = Buddy.Lime.copy(alpha = 0.14f),
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
        )
        Spacer(Modifier.weight(1f))

        Row(
            Modifier.fillMaxWidth().padding(bottom = 34.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.Top,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                BigCallButton(
                    icon = Icons.Rounded.CallEnd,
                    container = Color(0xFFFF5A52),
                    tint = Color.White,
                    contentDescription = "Decline call",
                    onClick = onDecline,
                )
                Spacer(Modifier.height(10.dp))
                Text("Decline", style = MaterialTheme.typography.titleSmall, color = CallDim)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                BigCallButton(
                    icon = Icons.Rounded.Call,
                    container = Buddy.Lime,
                    tint = Buddy.LimeInk,
                    contentDescription = "Answer call",
                    onClick = onAccept,
                    pulse = true,
                )
                Spacer(Modifier.height(10.dp))
                Text("Answer", style = MaterialTheme.typography.titleSmall, color = CallText, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun BigCallButton(
    icon: ImageVector,
    container: Color,
    tint: Color,
    contentDescription: String,
    onClick: () -> Unit,
    pulse: Boolean = false,
) {
    val transition = rememberInfiniteTransition(label = "callBtn")
    val ringScale by transition.animateFloat(
        initialValue = 1f,
        targetValue = if (pulse) 1.22f else 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (pulse) 1100 else 1600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "ring",
    )
    Box(contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(104.dp)) {
            val r = (size.minDimension / 2f) * ringScale
            drawCircle(
                color = container.copy(alpha = (1f - ((ringScale - 1f) / 0.24f)).coerceIn(0f, 0.45f)),
                radius = r,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3.dp.toPx()),
            )
        }
        Box(
            Modifier
                .size(76.dp)
                .clip(CircleShape)
                .background(container)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription, tint = tint, modifier = Modifier.size(34.dp))
        }
    }
}

private fun incomingKind(request: CallRequest?): String = when (request?.reason) {
    CallReason.EVENT_START -> "Kickoff briefing"
    CallReason.DEADLINE_6H -> "Deadline reminder · 6 hours left"
    CallReason.DEADLINE_2H -> "Deadline reminder · 2 hours left"
    CallReason.DEADLINE_30M -> "Final call · 30 minutes left"
    CallReason.DAILY_BRIEF -> "Morning brief"
    CallReason.CUSTOM -> "Custom reminder"
    CallReason.AGENT -> "Reminder from Buddy Agent"
    CallReason.BREAK -> "Break time"
    CallReason.FOCUS -> "Focus session"
    CallReason.MEAL -> "Meal break"
    CallReason.MILESTONE -> "Hackathon milestone"
    CallReason.CLOUD_CALL -> "Call from your organizers"
    CallReason.CLOUD_MESSAGE -> "Reminder from your organizers"
    CallReason.TEST -> "Test call"
    else -> "Voice call"
}

// ---------------------------------------------------------------------------- active

@Composable
private fun ActiveCall(
    state: CallUiState,
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onToggleTyping: () -> Unit,
    onSendTyped: (String) -> Unit,
    onEnd: () -> Unit,
    onEnableMic: (() -> Unit)?,
) {
    var typed by remember { mutableStateOf("") }
    val typedFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val micPermitted = PermissionChecks.canRecordAudio(LocalContext.current)
    LaunchedEffect(state.typing, state.phase) {
        if (state.typing && state.phase == CallPhase.LISTENING) {
            delay(140)
            runCatching { typedFocus.requestFocus() }
            keyboard?.show()
        }
    }
    val request = state.request
    val orbMode = when (state.phase) {
        CallPhase.SPEAKING -> OrbMode.SPEAKING
        CallPhase.LISTENING -> OrbMode.LISTENING
        else -> OrbMode.THINKING
    }
    val statusText = when (state.phase) {
        CallPhase.CONNECTING -> "Connecting…"
        CallPhase.THINKING -> if (request?.reason == CallReason.VOICE_ASK && state.turns.isEmpty()) "Connecting…" else "Buddy is thinking…"
        CallPhase.SPEAKING -> "Buddy is speaking"
        CallPhase.LISTENING -> when {
            state.muted -> "Microphone muted"
            state.typing -> "Type your question - Buddy answers out loud"
            else -> "Listening…"
        }
        else -> ""
    }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 22.dp),
    ) {
        // Header
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            val cloudBrain = remember { com.letscode.buddy.ServiceLocator.buddy.cloudAiConfigured() }
            Pill(
                text = if (cloudBrain) "BUDDY · CLOUD + ON-DEVICE" else "BUDDY · ON-DEVICE",
                tint = Buddy.Lime,
                container = Buddy.Lime.copy(alpha = 0.14f),
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
            )
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(Buddy.Lime))
                Text(
                    text = TimeFmt.duration(state.elapsedSec),
                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
                    color = CallText,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = request?.title?.ifBlank { "Buddy call" } ?: "Buddy call",
            style = MaterialTheme.typography.titleLarge.copy(fontFamily = SpaceGrotesk),
            color = CallText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!request?.subtitle.isNullOrBlank()) {
            Text(
                text = request?.subtitle.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = CallDim,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // Orb
        Spacer(Modifier.weight(0.55f))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            BuddyOrb(size = 148.dp, mode = orbMode)
        }
        Spacer(Modifier.height(12.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Spacer(Modifier.weight(1f))
            if (state.phase == CallPhase.LISTENING && !state.muted && !state.typing) {
                WaveformBars(active = true, color = Buddy.Lime)
            }
            Text(
                text = statusText,
                style = MaterialTheme.typography.titleSmall.copy(fontFamily = SpaceGrotesk, fontWeight = FontWeight.SemiBold),
                color = CallText,
            )
            if (state.phase == CallPhase.THINKING) {
                TypingDots(color = Buddy.Lime)
            }
            Spacer(Modifier.weight(1f))
        }

        // Captions
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(top = 14.dp),
        ) {
            val scroll = rememberScrollState()
            val visibleTurns = state.turns.takeLast(4)
            val draft = Prompting.cleanOutput(state.buddyDraft).trim()
            LaunchedEffect(visibleTurns.size, draft.length, state.error) {
                scroll.animateScrollTo(scroll.maxValue)
            }
            Column(
                Modifier.fillMaxWidth().weight(1f).verticalScroll(scroll),
                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom),
                horizontalAlignment = Alignment.Start,
            ) {
                if (visibleTurns.isEmpty() && draft.isEmpty()) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(
                            if (request?.reason == CallReason.VOICE_ASK) "Connecting you to Buddy…" else "Buddy is getting your brief ready…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = CallDim,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                visibleTurns.forEach { turn -> CaptionRow(turn) }
                if (state.phase == CallPhase.THINKING && draft.isNotEmpty()) {
                    CaptionRow(CallTurn(false, draft), typing = true)
                }
                if (state.error != null) {
                    Text(
                        text = state.error,
                        style = MaterialTheme.typography.bodySmall,
                        color = Buddy.Amber,
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(Buddy.Amber.copy(alpha = 0.12f))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
        }

        // Live listening strip: what YOU are saying right now appears here while you speak,
        // so you can always see whether Buddy heard you even before the final answer.
        if (state.phase == CallPhase.LISTENING && !state.muted && !state.typing) {
            val liveSpeech = state.livePartial.trim()
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Buddy.Lime.copy(alpha = if (liveSpeech.isEmpty()) 0.08f else 0.16f))
                    .border(1.dp, Buddy.Lime.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.Rounded.Mic, contentDescription = null, tint = Buddy.Lime, modifier = Modifier.size(18.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "YOU'RE SAYING",
                        style = TextStyle(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold, fontSize = 9.5.sp, letterSpacing = 1.2.sp),
                        color = Buddy.Lime.copy(alpha = 0.9f),
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (liveSpeech.isNotEmpty()) liveSpeech else "Listening\u2026 speak naturally and your words show up here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (liveSpeech.isNotEmpty()) CallText else CallDim,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // Typed input fallback — works hands-free: the keyboard returns after each Buddy answer.
        AnimatedVisibility(visible = state.typing && state.phase != CallPhase.ENDED) {
            val canSend = typed.isNotBlank() && state.phase == CallPhase.LISTENING && state.buddyDraft.isBlank()
            val submitTyped: () -> Unit = {
                if (canSend) {
                    val q = typed.trim()
                    typed = ""
                    keyboard?.hide()
                    onSendTyped(q)
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(22.dp))
                        .padding(horizontal = 16.dp, vertical = 13.dp),
                ) {
                    if (typed.isEmpty()) {
                        Text("Type what you want to say to Buddy…", style = MaterialTheme.typography.bodyMedium, color = CallDim)
                    }
                    BasicTextField(
                        value = typed,
                        onValueChange = { typed = it.take(240) },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = CallText),
                        cursorBrush = SolidColor(Buddy.Lime),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { submitTyped() }),
                        modifier = Modifier.fillMaxWidth().focusRequester(typedFocus),
                    )
                }
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(if (canSend) Buddy.Lime else Color.White.copy(alpha = 0.1f))
                        .clickable(enabled = canSend) { submitTyped() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.KeyboardArrowUp,
                        "Send question",
                        tint = if (canSend) Buddy.LimeInk else CallDim,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
        }

        // Voice-off hint: offer a one-tap permission request when the mic isn't allowed yet,
        // otherwise simply explain that speech recognition isn't available and typing works.
        if (onEnableMic != null && state.phase != CallPhase.CONNECTING && state.phase != CallPhase.THINKING) {
            val canAsk = !micPermitted
            val tint = if (canAsk) Buddy.Lime else Buddy.Amber
            Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                Row(
                    Modifier
                        .clip(CircleShape)
                        .background(tint.copy(alpha = 0.12f))
                        .border(1.dp, tint.copy(alpha = 0.4f), CircleShape)
                        .then(if (canAsk) Modifier.clickable(onClick = onEnableMic) else Modifier)
                        .padding(horizontal = 16.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        if (canAsk) Icons.Rounded.Mic else Icons.Rounded.MicOff,
                        null,
                        tint = tint,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        if (canAsk) "Tap to allow microphone" else "Voice input unavailable · type below",
                        style = MaterialTheme.typography.titleSmall,
                        color = tint,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }

        // Controls
        Row(
            Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 20.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.Top,
        ) {
            CallControl(
                icon = if (state.muted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                label = if (state.muted) "Unmute" else "Mute",
                active = state.muted,
                activeContainer = CallText,
                activeTint = Buddy.Ink,
                onClick = onToggleMute,
            )
            CallControl(
                icon = if (state.speakerOn) Icons.Rounded.VolumeUp else Icons.Rounded.VolumeOff,
                label = "Speaker",
                active = state.speakerOn,
                activeContainer = Buddy.Lime,
                activeTint = Buddy.LimeInk,
                onClick = onToggleSpeaker,
            )
            CallControl(
                icon = Icons.Rounded.Keyboard,
                label = "Type",
                active = state.typing,
                activeContainer = CallText,
                activeTint = Buddy.Ink,
                onClick = onToggleTyping,
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFFF5A52))
                        .clickable(onClick = onEnd),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.CallEnd, "End call", tint = Color.White, modifier = Modifier.size(28.dp))
                }
                Spacer(Modifier.height(7.dp))
                Text("End", style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono), color = CallDim)
            }
        }
    }
}

@Composable
private fun CaptionRow(turn: CallTurn, typing: Boolean = false) {
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = if (turn.fromUser) Alignment.End else Alignment.Start,
    ) {
        Text(
            text = if (turn.fromUser) "YOU" else "BUDDY",
            style = TextStyle(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold, fontSize = 9.5.sp, letterSpacing = 1.2.sp),
            color = if (turn.fromUser) Buddy.Lime else Buddy.Violet,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
        )
        Text(
            text = turn.text + if (typing) "…" else "",
            style = MaterialTheme.typography.bodyMedium.copy(
                color = if (turn.fromUser) CallText else CallText.copy(alpha = if (typing) 0.72f else 0.92f),
                lineHeight = 21.sp,
            ),
            modifier = Modifier
                .clip(
                    RoundedCornerShape(
                        topStart = if (turn.fromUser) 18.dp else 6.dp,
                        topEnd = if (turn.fromUser) 6.dp else 18.dp,
                        bottomStart = 18.dp,
                        bottomEnd = 18.dp,
                    ),
                )
                .background(
                    if (turn.fromUser) Buddy.Lime.copy(alpha = 0.12f)
                    else Color.White.copy(alpha = 0.07f),
                )
                .padding(horizontal = 14.dp, vertical = 9.dp),
            textAlign = if (turn.fromUser) TextAlign.End else TextAlign.Start,
        )
    }
}

@Composable
private fun CallControl(
    icon: ImageVector,
    label: String,
    active: Boolean,
    activeContainer: Color,
    activeTint: Color,
    onClick: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(60.dp)
                .clip(CircleShape)
                .background(if (active) activeContainer else Color.White.copy(alpha = 0.1f))
                .border(1.dp, if (active) Color.Transparent else Color.White.copy(alpha = 0.14f), CircleShape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, label, tint = if (active) activeTint else CallText, modifier = Modifier.size(25.dp))
        }
        Spacer(Modifier.height(7.dp))
        Text(label, style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono), color = CallDim)
    }
}

// ---------------------------------------------------------------------------- ended

@Composable
private fun EndedCall(state: CallUiState, onDismiss: () -> Unit) {
    val log = state.ended
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 22.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(30.dp))
                .background(Color(0xFF151821))
                .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(30.dp))
                .padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BuddyOrb(size = 80.dp, mode = OrbMode.IDLE)
            Spacer(Modifier.height(12.dp))
            Text("Call ended", style = MaterialTheme.typography.headlineSmall, color = CallText)
            Spacer(Modifier.height(4.dp))
            Text(
                text = log?.title ?: state.request?.title ?: "Buddy call",
                style = MaterialTheme.typography.bodyMedium,
                color = CallDim,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(10.dp))
            Pill(
                text = if ((log?.durationSec ?: 0) == 0 && state.turns.isEmpty()) "No answer" else "Duration ${TimeFmt.duration(log?.durationSec ?: 0)}",
                tint = Buddy.Lime,
                container = Buddy.Lime.copy(alpha = 0.14f),
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
            )
            val transcript = log?.transcript.orEmpty()
            if (transcript.isNotBlank()) {
                Spacer(Modifier.height(14.dp))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 230.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.White.copy(alpha = 0.05f))
                        .verticalScroll(rememberScrollState())
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    transcript.lines().filter { it.isNotBlank() }.forEach { line ->
                        val isUser = line.startsWith("You: ")
                        Text(
                            text = line,
                            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                            color = if (isUser) Buddy.Lime.copy(alpha = 0.9f) else CallText.copy(alpha = 0.9f),
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Saved to Call history in Plan.",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                        color = CallDim,
                        modifier = Modifier.weight(1f),
                    )
                    val context = LocalContext.current
                    Text(
                        "Share transcript",
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
                        color = Buddy.Lime,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable {
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "Buddy call transcript \u00b7 ${log?.title ?: state.request?.title ?: "Buddy call"}")
                                    putExtra(Intent.EXTRA_TEXT, transcript)
                                }
                                runCatching { context.startActivity(Intent.createChooser(send, "Share call transcript")) }
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            PrimaryButton(
                text = "Done",
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
                container = Buddy.Lime,
                contentColor = Buddy.LimeInk,
            )
        }
    }
}

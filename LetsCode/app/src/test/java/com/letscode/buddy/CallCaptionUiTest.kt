package com.letscode.buddy

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.letscode.buddy.core.CallReason
import com.letscode.buddy.core.CallRequest
import com.letscode.buddy.ui.CallPhase
import com.letscode.buddy.ui.CallUiState
import com.letscode.buddy.ui.call.CallScreen
import com.letscode.buddy.ui.theme.LetsCodeTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/**
 * Renders the real call surface with synthetic call state to verify the live "YOU'RE SAYING"
 * caption strip: what the participant says appears while Buddy is listening.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class CallCaptionUiTest {
    @get:Rule
    val rule = createComposeRule()

    private fun setCall(state: CallUiState) {
        rule.setContent {
            LetsCodeTheme {
                CallScreen(
                    state = state,
                    onAccept = {},
                    onDecline = {},
                    onToggleMute = {},
                    onToggleSpeaker = {},
                    onToggleTyping = {},
                    onSendTyped = {},
                    onEnd = {},
                    onDismissEnded = {},
                    onMicGranted = {},
                )
            }
        }
    }

    private fun listening(live: String) = CallUiState(
        visible = true,
        phase = CallPhase.LISTENING,
        request = CallRequest(
            title = "Buddy \u00b7 Voice call",
            subtitle = "Ask anything about your handbook",
            reason = CallReason.VOICE_ASK,
            autoAccept = true,
        ),
        micAvailable = true,
        livePartial = live,
    )

    @Test
    fun listeningStripShowsWhatTheUserIsSayingLive() {
        setCall(listening("what is html"))
        rule.waitForIdle()
        rule.onNodeWithText("YOU'RE SAYING").assertExists()
        rule.onNodeWithText("what is html").assertExists()
    }

    @Test
    fun listeningStripShowsPromptWhileWaitingForSpeech() {
        setCall(listening(""))
        rule.waitForIdle()
        rule.onNodeWithText("YOU'RE SAYING").assertExists()
        rule.onNodeWithText("Listening\u2026 speak naturally and your words show up here.").assertExists()
    }

    @Test
    fun mutedMicrophoneHidesTheListeningStrip() {
        setCall(listening("hidden words").copy(muted = true))
        rule.waitForIdle()
        rule.onNodeWithText("YOU'RE SAYING").assertDoesNotExist()
        rule.onNodeWithText("Microphone muted").assertExists()
    }
}

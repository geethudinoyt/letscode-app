package com.letscode.buddy

import android.os.Looper
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import java.time.Duration

/**
 * Launches the real MainActivity with Compose under Robolectric and walks the first-run
 * journey: splash -> onboarding -> Home -> sample handbook -> every tab. Uses SDK 34 so it
 * gets its own Robolectric sandbox (and thus its own ServiceLocator) separate from
 * [AppIntegrationTest].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class UiSmokeTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private fun pump(timeoutMs: Long = 15_000, label: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            // Compose's test clock drives coroutine delays (splash, TypingDots, etc.) on Robolectric.
            rule.mainClock.advanceTimeBy(60)
            shadowOf(Looper.getMainLooper()).idle()
            rule.waitForIdle()
            if (condition()) return
            Thread.sleep(15)
        }
        shadowOf(Looper.getMainLooper()).idle()
        rule.waitForIdle()
        assertTrue("Timed out waiting for: $label", condition())
    }

    private fun showsText(text: String, substring: Boolean = false): Boolean =
        rule.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()

    private fun waitText(text: String, substring: Boolean = false, timeoutMs: Long = 15_000) {
        pump(timeoutMs, "text '$text'") { showsText(text, substring) }
    }

    private fun clickText(text: String, scrollFirst: Boolean = false) {
        val node = rule.onAllNodesWithText(text).fetchSemanticsNodes()
        assertTrue("No node with text '$text'", node.isNotEmpty())
        val interaction = rule.onAllNodesWithText(text).onFirst()
        if (scrollFirst) interaction.performScrollTo()
        interaction.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        rule.waitForIdle()
    }

    private fun clickTab(label: String) {
        rule.onNodeWithContentDescription(label).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        rule.waitForIdle()
    }

    @Test
    fun firstRunJourneyWorks() {
        // Splash lasts ~1.15s of coroutine delay on the main looper; advance virtual time.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1_400))

        // ---------------------------------------------------------------- splash -> onboarding
        waitText("Set up my buddy")
        assertTrue(showsText("Meet Buddy.", substring = true))

        clickText("Set up my buddy")
        waitText("Who's hacking?")

        // Type a name into the first text field.
        rule.onAllNodes(hasSetTextAction()).onFirst().performTextInput("Ari")
        clickText("Next: key moments")

        waitText("When does it all happen?")
        assertTrue(showsText("Hackathon starts"))
        assertTrue(showsText("Submission deadline"))
        assertTrue(showsText("Wake me when it starts"))

        clickText("Next: how you build")
        waitText("Let's tune your coach.")
        assertTrue(showsText("Track"))
        assertTrue(showsText("Solo"))
        assertTrue(showsText("Team"))
        assertTrue(showsText("Experience"))
        clickText("Start hacking")

        // ---------------------------------------------------------------- first-run permissions
        pump(10_000, "permission walkthrough") { showsText("Let Buddy reach you") || showsText("Hey, Ari") }
        if (showsText("Let Buddy reach you")) {
            assertTrue(showsText("Allow all permissions"))
            assertTrue(showsText("Notifications"))
            assertTrue(showsText("Microphone"))
            assertTrue(showsText("Exact alarms"))
            assertTrue(showsText("Full-screen calls"))
            assertTrue(showsText("Unrestricted battery"))
            clickText("Continue to app", scrollFirst = true)
        }

        // ---------------------------------------------------------------- home
        waitText("Hey, Ari")
        waitText("Add a handbook (optional)")
        assertTrue(showsText("HackNite 2026"))
        assertTrue(showsText("Ask Buddy"))
        assertTrue(showsText("Call me now"))
        assertTrue(showsText("Ring in 10s"))
        assertTrue(showsText("Ask Buddy anything", substring = true))
        // v4.0: the first-30-minutes checklist adapts to Solo + Beginner and is seeded into Plan.
        assertTrue(showsText("PROGRESS MIRROR", substring = true))
        assertTrue(showsText("Hackathon HQ", substring = true))
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Action plan"))
        assertTrue(showsText("Read the event guide", substring = true))
        assertTrue(showsText("Solo track plan", substring = true))

        // Load the bundled sample handbook from the empty state (scroll it into view first).
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Add a handbook (optional)"))
        clickText("Load sample", scrollFirst = true)
        waitText("HackNite 2026 Handbook", timeoutMs = 15_000)
        waitText("Active handbook")
        waitText("Up next")

        // ---------------------------------------------------------------- docs tab
        clickTab("Docs")
        waitText("Your handbooks")
        waitText("Handbook health", timeoutMs = 15_000)
        assertTrue(showsText("Import updated handbook"))
        assertTrue(showsText("Import a PDF or text file"))
        assertTrue(showsText("Paste text"))
        // The health card sits above the library list; scroll down to the handbook card itself.
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("HackNite 2026 Handbook"))
        waitText("HackNite 2026 Handbook")
        assertTrue(showsText("ACTIVE"))

        // ---------------------------------------------------------------- chat tab: ask via the composer
        clickTab("Chat")
        waitText("ASK BUDDY \u00b7 AGENT")
        waitText("What do you want to know?")
        assertTrue(showsText("Plan my hackathon"))
        assertTrue(showsText("What is the submission deadline?"))
        val composer = rule.onAllNodes(hasSetTextAction()).onFirst()
        composer.performTextInput("How are projects judged?")
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Send").performClick()
        shadowOf(Looper.getMainLooper()).idle()
        rule.waitForIdle()
        // The app is auto-connected to the Control Room, but in this offline sandbox neither the
        // cloud Worker nor an on-device model is reachable -> the question is queued for async
        // background answering (no crash, no dead-end error).
        pump(12_000, "async queued card") { showsText("Answering in the background", substring = true) }
        assertTrue(showsText("Answering in the background", substring = true))
        assertTrue(showsText("How are projects judged?"))
        assertTrue(showsText("notify you", substring = true))

        // Buddy Agent in chat: a natural-language reminder is scheduled locally, no model needed.
        rule.onAllNodes(hasSetTextAction()).onFirst().performTextInput("Remind me in 30 minutes to stretch")
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Send").performClick()
        shadowOf(Looper.getMainLooper()).idle()
        rule.waitForIdle()
        pump(10_000, "agent reminder reply") { showsText("Reminder set", substring = true) }
        assertTrue(showsText("Reminder set", substring = true))
        assertTrue(showsText("Buddy Agent", substring = true))

        // ---------------------------------------------------------------- plan tab
        clickTab("Plan")
        waitText("Stay ahead of the clock")
        waitText("Hackathon autopilot")
        assertTrue(showsText("Rebuild plan"))
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("AI action plan"))
        waitText("AI action plan")
        assertTrue(showsText("Generate my checklist"))
        // The plan is a LazyColumn: scroll each section into composition before checking it.
        val planList = rule.onAllNodes(hasScrollAction()).onFirst()
        planList.performScrollToNode(hasText("Scheduled calls"))
        assertTrue(showsText("Scheduled calls"))
        assertTrue(showsText("Ring in 10s"))
        // The autopilot schedules the official HACKNITE checkpoints plus breaks/meals in the same list.
        planList.performScrollToNode(hasText("Checkpoint 1 \u00b7 one full task"))
        assertTrue(showsText("Checkpoint 1 \u00b7 one full task"))
        planList.performScrollToNode(hasText("Stretch & hydrate break"))
        assertTrue(showsText("Stretch & hydrate break"))
        planList.performScrollToNode(hasText("Hackathon starts now"))
        assertTrue(showsText("Hackathon starts now"))
        planList.performScrollToNode(hasText("2 hours to submit"))
        assertTrue(showsText("2 hours to submit"))
        planList.performScrollToNode(hasText("30 minutes left"))
        assertTrue(showsText("30 minutes left"))
        planList.performScrollToNode(hasText("RELIABILITY CHECK"))
        assertTrue(showsText("RELIABILITY CHECK"))
        assertTrue(showsText("Notifications"))
        assertTrue(showsText("Microphone"))
        planList.performScrollToNode(hasText("Call history"))
        assertTrue(showsText("Call history"))

        // ---------------------------------------------------------------- settings tab
        clickTab("Settings")
        waitText("Make Buddy yours")
        val settingsList = rule.onAllNodes(hasScrollAction()).onFirst()
        settingsList.performScrollToNode(hasText("Your profile"))
        assertTrue(showsText("Your profile"))
        settingsList.performScrollToNode(hasText("Time zone"))
        assertTrue(showsText("Time zone"))
        assertTrue(showsText("Change time zone"))
        settingsList.performScrollToNode(hasText("Optional offline brain"))
        assertTrue(showsText("Optional offline brain"))
        assertTrue(
            showsText("Download 2.5 GB") || showsText("Resume download") || showsText("Try again"),
        )
        settingsList.performScrollToNode(hasText("Voice & calls"))
        assertTrue(showsText("Hear a sample"))
        settingsList.performScrollToNode(hasText("Appearance"))
        assertTrue(showsText("Wallpaper colors"))
        settingsList.performScrollToNode(hasText("Replay setup"))
        assertTrue(showsText("Let's Code"))

        // ---------------------------------------------------------------- back home via dock
        clickTab("Home")
        waitText("Hey, Ari")
        assertTrue(showsText("HackNite 2026"))

        // ---------------------------------------------------------------- incoming call overlay (scheduled-call look)
        com.letscode.buddy.calls.CallCoordinator.ring(
            com.letscode.buddy.core.CallRequest(
                title = "2 hours to submit",
                subtitle = "Portal closes at 09:00",
                reason = com.letscode.buddy.core.CallReason.DEADLINE_2H,
            ),
        )
        pump(10_000, "incoming call UI") {
            showsText("INCOMING CALL", substring = true) && showsText("2 hours to submit")
        }
        assertTrue(showsText("INCOMING CALL", substring = true))
        assertTrue(showsText("Portal closes at 09:00"))
        assertTrue(showsText("Answer"))
        assertTrue(showsText("Decline"))
        // Note: "2 hours to submit" also exists in Home's Up next list, so detect the
        // overlay by its own unique text instead.
        assertTrue(showsText("Tap answer to hear your brief"))
        rule.onNodeWithContentDescription("Decline call").performClick()
        shadowOf(Looper.getMainLooper()).idle()
        rule.waitForIdle()
        pump(10_000, "call overlay dismissed") { !showsText("Tap answer to hear your brief") && !showsText("INCOMING CALL", substring = true) }

        // ---------------------------------------------------------------- "Call me now": active call -> end -> summary
        clickText("Call me now", scrollFirst = true)
        pump(15_000, "active call screen") {
            // The app auto-joins the Control Room, so the header shows the hybrid brain pill.
            (showsText("BUDDY · CLOUD + ON-DEVICE") || showsText("BUDDY · ON-DEVICE")) && showsText("Buddy · Voice call")
        }
        assertTrue(showsText("Buddy · Voice call"))
        // The greeting caption is added before speech starts, so it should be on screen.
        pump(10_000, "greeting caption") { showsText("What do you want to know?", substring = true) }
        // End the call from the red hang-up button.
        rule.onNodeWithContentDescription("End call").performClick()
        shadowOf(Looper.getMainLooper()).idle()
        rule.waitForIdle()
        pump(10_000, "call summary") { showsText("Call ended") && showsText("Done") }
        assertTrue(showsText("Call ended"))
        assertTrue(showsText("Duration", substring = true))
        clickText("Done")
        pump(10_000, "back on home") { showsText("Hey, Ari") && !showsText("Call ended") }
    }
}

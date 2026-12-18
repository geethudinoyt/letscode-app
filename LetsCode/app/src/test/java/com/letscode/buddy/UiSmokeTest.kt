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

        // ---------------------------------------------------------------- home (UI 2.0 "Today" dashboard)
        waitText("Hey, Ari")
        waitText("Add the HACKNITE handbook")
        assertTrue(showsText("HACKNITE 2026 \u00b7 BEFORE KICKOFF", substring = true))
        assertTrue(showsText("Ask Buddy"))
        assertTrue(showsText("I'm stuck"))
        assertTrue(showsText("Pitch coach"))
        assertTrue(showsText("Submission"))
        assertTrue(showsText("Ask Buddy anything", substring = true))
        // v4.3: AI Bridge connector is promoted right below the Focus card and opens its own screen.
        assertTrue(showsText("AI Bridge"))
        assertTrue(showsText("Open AI Bridge"))
        assertTrue(showsText("APP CONNECTOR", substring = true))
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Open AI Bridge"))
        clickText("Open AI Bridge")
        waitText("Connect the app you're building")
        assertTrue(showsText("Start bridge"))
        assertTrue(showsText("How the connector works"))
        assertTrue(showsText("Use it in your app"))
        assertTrue(showsText("Agent prompt"))
        assertTrue(showsText("Kilo account"))
        rule.onNodeWithContentDescription("Back").performClick()
        waitText("Hey, Ari")
        // v4.0: the first-30-minutes checklist adapts to Solo + Beginner and is seeded into Plan.
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Progress mirror"))
        assertTrue(showsText("Progress mirror", substring = true))
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Action plan"))
        assertTrue(showsText("Read the event guide", substring = true))
        assertTrue(showsText("Solo track plan", substring = true))

        // Load the bundled sample handbook from the empty state (scroll it into view first).
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Add the HACKNITE handbook"))
        clickText("Load sample", scrollFirst = true)
        waitText("HackNite 2026 Handbook", timeoutMs = 15_000)
        assertTrue(showsText("Up next"))
        assertTrue(showsText("Action plan"))

        // ---------------------------------------------------------------- docs tab
        clickTab("Docs")
        waitText("Your handbooks")
        waitText("Handbook health", timeoutMs = 15_000)
        assertTrue(showsText("Import a PDF or text file"))
        assertTrue(showsText("Paste text"))
        // UI 2.0: health details (import button, gaps) stay collapsed until tapped.
        clickText("Handbook health")
        assertTrue(showsText("Import updated handbook"))
        // The health card sits above the library list; scroll down to the handbook card itself.
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("HackNite 2026 Handbook"))
        waitText("HackNite 2026 Handbook")
        assertTrue(showsText("ACTIVE"))
        assertTrue(showsText("pages", substring = true))

        // ---------------------------------------------------------------- chat tab: ask via the composer
        clickTab("Chat")
        waitText("BUDDY CHAT \u00b7 HANDBOOK")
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

        // ---------------------------------------------------------------- plan tab (UI 2.0 tabbed Plan)
        clickTab("Plan")
        waitText("Your day, organized.")
        val planList = rule.onAllNodes(hasScrollAction()).onFirst()
        assertTrue(showsText("Schedule"))
        assertTrue(showsText("Checklist"))
        assertTrue(showsText("Automate"))
        assertTrue(showsText("Reliability"))
        // --- Schedule tab: upcoming official calls and history
        planList.performScrollToNode(hasText("Scheduled calls"))
        assertTrue(showsText("Scheduled calls"))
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
        planList.performScrollToNode(hasText("Call history"))
        assertTrue(showsText("Call history"))
        // --- Checklist tab: progress ring, AI action plan, seeded first-30 tasks
        planList.performScrollToNode(hasText("Checklist"))
        clickText("Checklist")
        pump(5_000, "checklist tab") { showsText("AI action plan") }
        assertTrue(showsText("AI action plan"))
        assertTrue(showsText("Generate my checklist"))
        planList.performScrollToNode(hasText("Your checklist"))
        assertTrue(showsText("Read the event guide", substring = true))
        planList.performScrollToNode(hasText("Add your own to-do\u2026"))
        assertTrue(showsText("Add your own to-do\u2026"))
        // --- Automation tab: autopilot, quiet hours, calendar export, test tools
        planList.performScrollToNode(hasText("Automate"))
        clickText("Automate")
        pump(5_000, "automate tab") { showsText("Hackathon autopilot") }
        assertTrue(showsText("Hackathon autopilot"))
        assertTrue(showsText("Rebuild plan"))
        assertTrue(showsText("Quiet hours"))
        planList.performScrollToNode(hasText("Ring in 10s"))
        assertTrue(showsText("Ring in 10s"))
        assertTrue(showsText("Preview call"))
        planList.performScrollToNode(hasText("Export schedule to calendar (.ics)"))
        assertTrue(showsText("Export schedule to calendar (.ics)"))
        // --- Reliability tab
        planList.performScrollToNode(hasText("Reliability"))
        clickText("Reliability")
        pump(5_000, "reliability tab") { showsText("RELIABILITY CHECK") }
        assertTrue(showsText("RELIABILITY CHECK"))
        assertTrue(showsText("Notifications"))
        assertTrue(showsText("Microphone"))

        // ---------------------------------------------------------------- settings tab (UI 2.0 master-detail)
        clickTab("Settings")
        waitText("Make Buddy yours")
        // Master-detail: the overview lists categories only; detail forms must stay hidden until opened.
        assertTrue(!showsText("Your profile"))
        assertTrue(!showsText("Let's Code in 30 seconds"))
        val settingsList = rule.onAllNodes(hasScrollAction()).onFirst()
        assertTrue(showsText("Profile & event"))
        assertTrue(showsText("Alerts & cloud AI"))
        assertTrue(showsText("Offline brain"))
        assertTrue(showsText("Voice & calls"))
        assertTrue(showsText("Appearance"))
        assertTrue(showsText("App update"))
        settingsList.performScrollToNode(hasText("About Let's Code"))
        assertTrue(showsText("About Let's Code"))
        // Profile & event detail
        settingsList.performScrollToNode(hasText("Profile & event"))
        clickText("Profile & event")
        waitText("Your profile")
        assertTrue(showsText("Saved automatically"))
        settingsList.performScrollToNode(hasText("Time zone"))
        assertTrue(showsText("Time zone"))
        assertTrue(showsText("Change time zone"))
        rule.onNodeWithContentDescription("Back to settings").performClick()
        rule.waitForIdle()
        // About detail
        settingsList.performScrollToNode(hasText("About Let's Code"))
        clickText("About Let's Code")
        pump(6_000, "about detail") { showsText("Replay setup") }
        assertTrue(showsText("Replay setup"))
        assertTrue(showsText("Let's Code"))
        rule.onNodeWithContentDescription("Back to settings").performClick()
        rule.waitForIdle()
        // Help & how-to detail (v4.2.0)
        waitText("Make Buddy yours")
        settingsList.performScrollToNode(hasText("Help & how-to"))
        assertTrue(showsText("Help & how-to"))
        clickText("Help & how-to")
        waitText("Let's Code in 30 seconds")
        assertTrue(showsText("Ask anything"))
        assertTrue(showsText("Let Buddy call you"))
        assertTrue(showsText("Open Hackathon HQ"))
        assertTrue(showsText("Submit before the deadline"))
        val helpList = rule.onAllNodes(hasScrollAction()).onFirst()
        helpList.performScrollToNode(hasText("Privacy, offline use & permissions"))
        assertTrue(showsText("Privacy, offline use & permissions"))
        rule.onNodeWithContentDescription("Back to settings").performClick()
        rule.waitForIdle()
        waitText("Make Buddy yours")
        // In-app auto update screen (v4.4): opened from Settings → App update.
        settingsList.performScrollToNode(hasText("App update"))
        clickText("App update")
        waitText("Automatic update checks")
        assertTrue(showsText("Stay on the latest version"))
        assertTrue(showsText("Check for updates"))
        assertTrue(showsText("How updates work"))
        assertTrue(showsText("Automatic checks are on", substring = true))
        rule.onNodeWithContentDescription("Back").performClick()
        rule.waitForIdle()
        waitText("Make Buddy yours")
        // Offline brain detail is reachable from the overview
        settingsList.performScrollToNode(hasText("Offline brain"))
        assertTrue(showsText("Offline brain"))

        // ---------------------------------------------------------------- back home via dock
        clickTab("Home")
        waitText("Hey, Ari")
        assertTrue(showsText("HACKNITE 2026", substring = true))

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
        // Let the declined call finish its short fade-out before starting the next call.
        Thread.sleep(450)
        rule.mainClock.advanceTimeBy(1_200)
        shadowOf(Looper.getMainLooper()).idle()
        rule.waitForIdle()

        // ---------------------------------------------------------------- active call -> end -> summary
        com.letscode.buddy.calls.CallCoordinator.ring(
            com.letscode.buddy.core.CallRequest(
                title = "Buddy \u00b7 Voice call",
                subtitle = "Ask anything \u2014 handbook or general",
                reason = com.letscode.buddy.core.CallReason.VOICE_ASK,
                autoAccept = true,
            ),
        )
        pump(15_000, "active call screen") { showsText("Buddy \u00b7 Voice call") }
        assertTrue(showsText("Buddy \u00b7 Voice call"))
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

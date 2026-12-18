package com.letscode.buddy

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.net.Uri
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.letscode.buddy.agent.AgentOutcome
import com.letscode.buddy.agent.BuddyAgent
import com.letscode.buddy.ai.BuddyEngine
import com.letscode.buddy.ai.Llm
import com.letscode.buddy.calls.CallNotifier
import com.letscode.buddy.core.CallReason
import com.letscode.buddy.core.CallRequest
import com.letscode.buddy.core.TimeFmt
import com.letscode.buddy.ui.AppViewModel
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File

private class FakeLlm(private val responder: (String) -> String) : Llm {
    override val ready: Boolean = true
    var lastPrompt: String = ""
        private set

    override suspend fun generate(prompt: String, onDelta: (String) -> Unit): String {
        lastPrompt = prompt
        val out = responder(prompt)
        // Emit in two chunks like the real streaming engine.
        val mid = out.length / 2
        if (mid > 0) onDelta(out.substring(0, mid))
        if (out.length > mid) onDelta(out.substring(mid))
        return out
    }

    override fun close() = Unit
}

/**
 * Runs the real Android stack (Room, DataStore, AlarmManager, NotificationManager, PDFBox)
 * on the JVM through Robolectric. One method on purpose: ServiceLocator is a process-wide
 * singleton bound to a single Application instance.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppIntegrationTest {

    private fun pumpUntil(timeoutMs: Long = 10_000, label: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(12)
        }
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("Timed out waiting for: $label", condition())
    }

    private fun runAgent(text: String): AgentOutcome? {
        var result: AgentOutcome? = null
        var finished = false
        CoroutineScope(Dispatchers.Main).launch {
            try {
                result = BuddyAgent.handle(text)
            } finally {
                finished = true
            }
        }
        pumpUntil(15_000, "agent command: $text") { finished }
        return result
    }

    @Test
    fun fullAppFlowWorksOnRealAndroidApis() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.RECORD_AUDIO)

        // ---------------------------------------------------------------- onboarding + schedules
        val vm = AppViewModel(app)
        assertFalse(vm.settings.value.onboardingDone)

        val now = System.currentTimeMillis()
        // Deterministic event window: kickoff 10:00 local three days from now, deadline 09:00 two days later.
        // Morning briefs land at 08:00 on event day 2 and event day 3 (day 1's 08:00 is before kickoff).
        val day0 = TimeFmt.startOfDay(now + 3 * 24 * 3_600_000L)
        val startAt = day0 + 10 * 3_600_000L
        val deadlineAt = day0 + 2 * 24 * 3_600_000L + 9 * 3_600_000L
        val day1 = TimeFmt.zdt(day0).toLocalDate().plusDays(1)
        val day2 = day1.plusDays(1)
        val day1Key = "event_day_${day1.toEpochDay()}_brief"
        val day2Key = "event_day_${day2.toEpochDay()}_brief"
        val baseKeys = setOf("event_start", "deadline_6h", "deadline_2h", "deadline_30m", "daily_brief")

        vm.completeOnboarding("Ari", "Participant", "HackNite 2026", startAt, deadlineAt, true)
        pumpUntil(label = "onboarding saved") { vm.settings.value.onboardingDone }
        // First run: the permission walkthrough flag starts off and is persisted once finished.
        assertFalse(vm.settings.value.permissionsSetupDone)
        vm.completePermissionsSetup()
        pumpUntil(label = "permission walkthrough done") { vm.settings.value.permissionsSetupDone }
        pumpUntil(label = "permission walkthrough persisted") {
            runBlocking { ServiceLocator.settings.get().permissionsSetupDone }
        }
        pumpUntil(label = "built-in + hackathon-day + autopilot calls scheduled") {
            val keys = vm.schedules.value.map { it.key }.toSet()
            keys.containsAll(baseKeys + setOf(day1Key, day2Key)) &&
                keys.any { it.startsWith("plan_") } &&
                vm.schedules.value.count { it.key.startsWith("plan_") } ==
                com.letscode.buddy.core.HackathonPlan.generate(startAt, deadlineAt, System.currentTimeMillis()).size
        }

        // Auto-connect: the app ships pointed at the hackathon Control Room and mints its own
        // device id on first launch — no pairing code, no URL to paste.
        pumpUntil(label = "Control Room identity minted") { Regex("^D[A-Z0-9]{12}$").matches(vm.settings.value.deviceId) }
        val s = vm.settings.value
        assertEquals(BuildConfig.DEFAULT_WORKER_URL, s.workerUrl)
        assertEquals("https://letscode-buddy.djalokyt27.workers.dev", s.workerUrl)
        assertTrue(Regex("^D[A-Z0-9]{12}$").matches(s.deviceId))
        assertEquals("Ari", s.name)
        assertEquals("Participant", s.role)
        val byKey = vm.schedules.value.associateBy { it.key }
        assertEquals(baseKeys + setOf(day1Key, day2Key), byKey.keys.filterNot { it.startsWith("plan_") }.toSet())
        // Hackathon autopilot is on by default: breaks, meals and milestones are planned across the window.
        assertTrue(vm.settings.value.autoPlan)
        val planRows = byKey.values.filter { it.key.startsWith("plan_") }
        assertTrue("expected autopilot calls, got ${planRows.size}", planRows.size >= 10)
        assertTrue(planRows.all { it.enabled && it.triggerAt > now && it.triggerAt < deadlineAt })
        assertTrue(planRows.any { it.reason == CallReason.MEAL.key })
        assertTrue(planRows.any { it.reason == CallReason.BREAK.key })
        assertTrue(planRows.any { it.reason == CallReason.MILESTONE.key })
        assertTrue(byKey.containsKey("plan_milestone_checkpoint1"))
        assertTrue(byKey.containsKey("plan_milestone_checkpoint2"))
        assertTrue(byKey.containsKey("plan_milestone_halfway"))
        assertTrue(byKey.containsKey("plan_milestone_final_hour"))
        // The first-30-minutes checklist is seeded from onboarding (Solo + Beginner defaults).
        pumpUntil(label = "first 30 checklist seeded") { vm.tasks.value.count { it.source == "FIRST30" } == 7 }
        val seededTasks = vm.tasks.value.filter { it.source == "FIRST30" }
        assertTrue(seededTasks.any { it.title.contains("Read the event guide") })
        assertTrue(seededTasks.any { it.detail.contains("Solo") || it.title.contains("Solo") })
        assertFalse(seededTasks.any { it.title.contains("Team Room") || it.title.contains("Team Finder") && false })
        assertTrue(vm.settings.value.first30Seeded)
        assertTrue(byKey.getValue("event_start").enabled)
        assertEquals(startAt, byKey.getValue("event_start").triggerAt)
        assertTrue(byKey.getValue("deadline_2h").enabled)
        assertEquals(deadlineAt - 2 * 3_600_000L, byKey.getValue("deadline_2h").triggerAt)
        assertTrue(byKey.getValue("deadline_30m").enabled)
        assertEquals(deadlineAt - 30 * 60_000L, byKey.getValue("deadline_30m").triggerAt)
        val dailyInit = byKey.getValue("daily_brief")
        assertTrue(dailyInit.repeatDaily)
        assertFalse(dailyInit.enabled) // daily brief is opt-in
        assertTrue(dailyInit.triggerAt > now)

        // Calls scheduled on the hackathon days themselves: a morning brief per event day.
        val zone = java.time.ZoneId.systemDefault()
        val day1Row = byKey.getValue(day1Key)
        assertEquals("Day 2 morning brief", day1Row.title)
        assertEquals(CallReason.DAILY_BRIEF.key, day1Row.reason)
        assertFalse(day1Row.repeatDaily)
        assertTrue(day1Row.enabled)
        assertEquals(day1.atTime(8, 0).atZone(zone).toInstant().toEpochMilli(), day1Row.triggerAt)
        val day2Row = byKey.getValue(day2Key)
        assertEquals("Day 3 morning brief", day2Row.title)
        assertTrue(day2Row.enabled)
        assertEquals(day2.atTime(8, 0).atZone(zone).toInstant().toEpochMilli(), day2Row.triggerAt)

        // AlarmManager really got armed for the enabled calls (kickoff, 2h, 30m, day-2 brief, day-3 brief).
        val am = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val armed = shadowOf(am).scheduledAlarms
        assertTrue("expected at least 5 alarms armed, got ${armed.size}", armed.size >= 5)

        // ---------------------------------------------------------------- import sample handbook
        vm.importSample()
        pumpUntil(label = "sample handbook active") { vm.activeDoc.value?.title == "HackNite 2026 Handbook" }
        pumpUntil(label = "sample import finished") { !vm.importing.value }
        val doc = vm.activeDoc.value!!
        assertEquals("TXT", doc.kind)
        assertTrue("pages=${doc.pageCount}", doc.pageCount >= 4)
        assertTrue("chunks=${doc.chunkCount}", doc.chunkCount > doc.pageCount)
        assertTrue("chars=${doc.charCount}", doc.charCount > 8_000)
        val chunks = runBlocking { ServiceLocator.database.chunkDao().forDoc(doc.id) }
        assertEquals(doc.chunkCount, chunks.size)
        assertTrue(chunks.all { it.text.isNotBlank() && it.text.length < 700 })
        assertEquals(1.0, chunks.first().page.toDouble(), 0.0)
        assertTrue(chunks.any { it.page > 1 })
        // Sample handbook content is searchable.
        assertTrue(chunks.any { it.text.contains("submission", ignoreCase = true) })
        // Handbook health: the bundled sample covers every required topic → 100%, no gaps.
        pumpUntil(label = "handbook health computed") { vm.handbookHealth.value?.score == 100 }
        val health100 = vm.handbookHealth.value!!
        assertTrue(health100.gaps.isEmpty())
        assertEquals(9, health100.checks.size)
        assertTrue("words=${health100.wordCount}", health100.wordCount > 500)


        // ---------------------------------------------------------------- PDF import through real PDFBox
        val pdfFile = File(app.cacheDir, "Event Guide.pdf")
        val pdf = PDDocument()
        val lines = listOf(
            "EVENT GUIDE 2026",
            "",
            "Opening ceremony starts Friday at 18:00 in Aurora Hall.",
            "Every team must register two to four members by Friday 19:30.",
            "",
            "SUBMISSION CHECKLIST",
            "",
            "Upload the repository link, a two minute demo video and a README.",
            "The submission portal closes on Sunday at 09:00 sharp.",
        )
        for (p in 1..2) {
            val page = PDPage()
            pdf.addPage(page)
            PDPageContentStream(pdf, page).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 11f)
                cs.newLineAtOffset(64f, 720f)
                for (line in lines) {
                    if (line.isNotEmpty()) cs.showText(if (p == 2) "PAGE TWO: $line" else line)
                    cs.newLineAtOffset(0f, -18f)
                }
                cs.endText()
            }
        }
        val pdfBytes = ByteArrayOutputStream().also { pdf.save(it) }.toByteArray()
        pdf.close()
        pdfFile.writeBytes(pdfBytes)

        val directExtract = runBlocking { runCatching { ServiceLocator.importer.fromUri(Uri.fromFile(pdfFile), "Event Guide.pdf") } }
        assertTrue(
            "Direct PDF extraction failed: ${directExtract.exceptionOrNull()?.stackTraceToString()}",
            directExtract.isSuccess,
        )
        val direct = directExtract.getOrThrow()
        assertEquals("PDF", direct.kind)
        assertEquals(2, direct.pages.size)
        assertTrue("charCount=${direct.charCount}", direct.charCount > 40)

        vm.importUri(Uri.fromFile(pdfFile), "Event Guide.pdf")
        pumpUntil(label = "pdf imported") { vm.activeDoc.value?.title == "Event Guide" }
        pumpUntil(label = "pdf import finished") { !vm.importing.value }
        val pdfDoc = vm.activeDoc.value!!
        assertEquals("PDF", pdfDoc.kind)
        assertEquals(2, pdfDoc.pageCount)
        assertTrue(pdfDoc.chunkCount >= 2)
        val pdfChunks = runBlocking { ServiceLocator.database.chunkDao().forDoc(pdfDoc.id) }
        assertEquals(listOf(1, 2), pdfChunks.map { it.page }.distinct().sorted())
        assertTrue(pdfChunks.any { it.text.contains("PAGE TWO") || it.text.contains("demo video") })

        // ---------------------------------------------------------------- pasted text + doc management
        vm.importPasted(
            "My Notes",
            "Submission deadline is Sunday at 09:00.\n\nBring a laptop and charger for the sprint weekend.",
        )
        pumpUntil(label = "pasted note active") { vm.activeDoc.value?.title == "My Notes" }
        pumpUntil(label = "paste import finished") { !vm.importing.value }
        assertEquals(3, vm.documents.value.size)
        val notes = vm.activeDoc.value!!
        assertTrue(notes.chunkCount >= 1)
        // A thin handbook surfaces concrete topics to add in the health checkup.
        pumpUntil(label = "thin handbook health") { (vm.handbookHealth.value?.score ?: 100) < 50 }
        val weakHealth = vm.handbookHealth.value!!
        assertTrue(weakHealth.gaps.any { it.id == "support" })
        assertTrue("expected a thin handbook to score low, got ${weakHealth.score}", weakHealth.score < 60)


        vm.setActiveDoc(doc.id)
        pumpUntil(label = "sample re-activated") { vm.activeDoc.value?.id == doc.id }
        pumpUntil(label = "sample health restored") { vm.handbookHealth.value?.score == 100 }
        vm.deleteDoc(notes)
        pumpUntil(label = "note deleted") { vm.documents.value.size == 2 }
        vm.deleteDoc(pdfDoc)
        pumpUntil(label = "pdf deleted") { vm.documents.value.size == 1 }
        val orphanChunks = runBlocking { ServiceLocator.database.chunkDao().forDoc(pdfDoc.id) }
        assertTrue(orphanChunks.isEmpty())
        assertEquals(doc.id, vm.activeDoc.value?.id)

        // ---------------------------------------------------------------- RAG fixture document
        // A compact known document isolates the retrieval/citation mechanics from the bundled
        // HACKNITE handbook, which changes as the event details are updated.
        val ragText = listOf(
            "EVENT GUIDE 2026 \u2014 official participant information for every team, mentor and organizer at the event.",
            "Submission portal closes: Sunday at 09:00 sharp. Upload your repository and a demo video before then.",
            "Kickoff is Friday at 18:00 in Aurora Hall. Hacking begins at 18:45 and doors open at 17:15.",
            "WELCOME TO HACKNITE",
            "HackNite 2026 is the official 36-hour build sprint for students and indie builders. Every team must register two to four members on the portal by Friday 19:30. Bring a laptop, charger and student ID.",
            "WHAT YOU MUST SUBMIT",
            "Every team must submit all of the following before the portal closes:\n- Project title and a short description (100 words max)\n- Repository link with a README (Problem, Solution, How to run, Resources and Licenses)\n- A 3-minute demo video showing the working project\n- Working build or run instructions and judge access\n- Confirm every team member contributed",
            "JUDGING AND PRIZES",
            "Projects are judged in two rounds on impact, technical execution, originality and the quality of the live demo. Prizes include cash awards, credits and mentorship for the top three teams. The judges' decision is final.",
            "VENUE, FOOD AND SUPPORT",
            "The venue is the Aurora Hall innovation block with Wi-Fi, meals, snacks and quiet rooms. The help desk and mentors are available all weekend. Contact the organizers at help@hacknite.example for support or accessibility requests.",
        ).joinToString("\n\n")
        vm.importPasted("RAG Fixture", ragText)
        pumpUntil(label = "rag fixture active") { vm.activeDoc.value?.title == "RAG Fixture" }
        pumpUntil(label = "rag fixture imported") { !vm.importing.value }
        val ragDoc = vm.activeDoc.value!!

        // ---------------------------------------------------------------- RAG engine with a fake streaming LLM
        val fake = FakeLlm { prompt ->
            when {
                prompt.contains("participant's to-do list") ->
                    "Register your team | Friday 19:30 | 2 to 4 members on the portal\n" +
                        "- Submit project | Sunday 09:00 | README, demo video and repository link\n" +
                        "Watch the first evening | Friday | Doors open at 17:15"
                prompt.contains("voice buddy calling") ->
                    "Hey Ari, Buddy here calling! HackNite 2026 just kicked off, and hacking begins right after the opening ceremony. [p.2] You need to register your team before Friday at 19:30. [p.3]<|im_end|>"
                prompt.contains("Which day does the submission portal close?") ->
                    // The model hallucinates a page that was never supplied.
                    "The submission portal closes Sunday at 09:00 sharp [p.99]. Upload your repository before then.<|im_end|>"
                prompt.contains("What time does the submission portal close?") ->
                    // The model forgets to cite anything and leaks a stray numeric artifact.
                    "[20] The submission portal closes Sunday at 09:00 sharp.<|im_end|>"
                prompt.contains("What is HTML?") ->
                    // General-knowledge answer (no handbook): page-citation markers are stripped.
                    "HTML stands for HyperText Markup Language. It describes the structure of web pages using tags like `<h1>` and `<p>`.\n\n```html\n<h1>Hello, hackathon!</h1>\n```\nBrowsers read HTML and display the page [p.9].<|im_end|>"
                prompt.contains("Who won the football world cup") ->
                    // The model emits a nonsense token instead of admitting it doesn't know.
                    "[football]"
                prompt.contains("Who is the prime minister") ->
                    // Garbage that reuses only a few title words from the document.
                    "\n1. None\n2. First Runner-up\n3. The winner of the overall world cup\n\n[1] The official terms, schedule and everything-in-between for HackNite 2026"
                else ->
                    "The submission portal closes Sunday at 09:00 sharp [p.1]. Upload your repository, demo video and README before then.<|im_end|>"
            }
        }
        val engine = BuddyEngine(ServiceLocator.database, fake, ServiceLocator.settings)

        val deltas = StringBuilder()
        val answer = runBlocking {
            engine.ask(ragDoc, "When does the submission portal close?", emptyList()) { d -> deltas.append(d) }
        }
        assertTrue(deltas.toString().contains("The submission portal closes"))
        assertTrue(deltas.contains("<|im_end|>")) // raw stream, cleaned in answer.text
        // The .task bundle applies Qwen's ChatML affixes itself: prompts must stay plain text.
        assertFalse(fake.lastPrompt.contains("<|im_start|>"))
        assertFalse(fake.lastPrompt.contains("<|im_end|>"))
        val excerptsBlock = fake.lastPrompt.substringAfter("HANDBOOK EXCERPTS:")
        // The paragraph that actually answers the question is ranked first and tagged with its page.
        assertTrue("first excerpt was: ${excerptsBlock.take(200)}", excerptsBlock.trimStart().contains("[p.1] Submission portal closes: Sunday at 09:00"))
        assertTrue(fake.lastPrompt.contains("Cite the page of every fact in square brackets like [p.3]"))
        assertTrue(fake.lastPrompt.contains("Question: When does the submission portal close?"))
        assertTrue("prompt too large: ${fake.lastPrompt.length}", fake.lastPrompt.length < 3_500)
        assertEquals(listOf(1), answer.citations)
        assertTrue(answer.text.contains("[p.1]"))
        assertFalse(answer.text.contains("<|im_end|>"))
        assertTrue(answer.text.startsWith("The submission portal closes"))

        // A made-up page number is remapped to the excerpt the answer actually overlaps.
        val remapped = runBlocking {
            engine.ask(ragDoc, "Which day does the submission portal close?", emptyList()) {}
        }
        assertEquals(listOf(1), remapped.citations)
        assertTrue(remapped.text.contains("[p.1]"))
        assertFalse(remapped.text.contains("[p.99]"))

        // A missing citation is added automatically from the best-matching excerpt.
        val autoCited = runBlocking {
            engine.ask(ragDoc, "What time does the submission portal close?", emptyList()) {}
        }
        assertEquals(listOf(1), autoCited.citations)
        assertTrue(autoCited.text.contains("[p.1]"))
        assertFalse(autoCited.text.contains("[20]"))

        // An answer with no overlap with any excerpt is rejected as "not found" instead of
        // being shown with an invented citation.
        val ungrounded = runBlocking {
            engine.ask(ragDoc, "Who won the football world cup?", emptyList()) {}
        }
        assertTrue(ungrounded.text.startsWith("I couldn't find that"))
        assertTrue(ungrounded.citations.isEmpty())
        assertFalse(ungrounded.text.contains("football"))

        // Confabulated list that only echoes the document title is rejected too.
        val confabulated = runBlocking {
            engine.ask(ragDoc, "Who is the prime minister?", emptyList()) {}
        }
        assertTrue(confabulated.text.startsWith("I couldn't find that"))
        assertTrue(confabulated.citations.isEmpty())

        // ---------------------------------------------------------------- general AI (no handbook, local model first)
        assertTrue(engine.generalAvailable())
        val generalDeltas = StringBuilder()
        val general = runBlocking {
            engine.answerGeneral("What is HTML?", emptyList()) { d -> generalDeltas.append(d) }
        }
        assertTrue("general answer should stream on the local model", generalDeltas.isNotEmpty())
        assertTrue(general.text.contains("HyperText Markup Language"))
        assertTrue(general.text.contains("<h1>Hello, hackathon!</h1>"))
        assertFalse("general answers never carry page citations", general.text.contains("[p.9]"))
        assertTrue(general.citations.isEmpty())
        assertTrue("local model must be preferred: ${general.engine}", general.engine.contains("on-device"))
        assertTrue(fake.lastPrompt.contains("general question", ignoreCase = true))
        assertTrue(fake.lastPrompt.contains("What is HTML?"))
        assertFalse(fake.lastPrompt.contains("HANDBOOK EXCERPTS"))
        // The answer always ends with an explicit "not from your handbook" note (also streamed),
        // and never says "I don't have a handbook".
        assertTrue("general answer must end with handbook note: ${general.text}", general.text.trimEnd().endsWith("_Not from your handbook \u2014 this is a general AI answer._"))
        assertFalse(general.text.contains("I don't have a handbook", ignoreCase = true))
        assertTrue("stream should include the closing note", generalDeltas.toString().contains("Not from your handbook"))
        // On a live call the general answer prompt asks for short, plain spoken sentences and
        // the spoken answer ends with a plain sentence the TTS reads out loud.
        val spokenGeneral = runBlocking { engine.answerGeneral("What is HTML?", emptyList(), spoken = true) {} }
        assertTrue(fake.lastPrompt.contains("speaking OUT LOUD"))
        assertFalse(fake.lastPrompt.contains("fenced code block"))
        assertTrue("spoken general answer must end with disclaimer: ${spokenGeneral.text}", spokenGeneral.text.trimEnd().endsWith("This is not from your handbook."))
        assertFalse(spokenGeneral.text.contains("_Not from your handbook"))
        // Briefings work with no handbook too and never ask the model to say "no handbook".
        val generalBrief = runBlocking {
            engine.briefing(com.letscode.buddy.core.CallRequest(title = "Your hackathon starts now", reason = CallReason.EVENT_START), null)
        }
        assertTrue(generalBrief.isNotBlank())
        assertTrue(fake.lastPrompt.contains("Never say you lack a handbook"))
        assertFalse(fake.lastPrompt.contains("No handbook is loaded"))

        // A section lead-in pulls in the list items that follow it on the page.
        runBlocking { engine.ask(ragDoc, "What do I need to submit?", emptyList()) {} }
        val submitPrompt = fake.lastPrompt
        assertTrue(submitPrompt.contains("WHAT YOU MUST SUBMIT"))
        assertTrue(submitPrompt.contains("Project title and a short description"))
        assertTrue(submitPrompt.length < 3_500)

        val brief = runBlocking {
            engine.briefing(
                CallRequest(title = "Hackathon starts now", reason = CallReason.EVENT_START),
                ragDoc,
            )
        }
        assertFalse(brief.contains("[p."))
        assertFalse(brief.contains("<|im_end|>"))
        assertTrue(brief.contains("Ari"))
        assertTrue(fake.lastPrompt.contains("HANDBOOK EXCERPTS"))

        val extracted = runBlocking { engine.extractChecklist(ragDoc) }
        assertEquals(3, extracted.size)
        assertEquals("Register your team", extracted[0].title)
        assertEquals("Friday 19:30", extracted[0].whenText)
        assertEquals("Submit project", extracted[1].title)
        assertTrue(extracted[1].detail.contains("README"))

        // ---------------------------------------------------------------- checklist without a model degrades gracefully
        // (The first-30-minutes checklist seeded at onboarding is the only thing in tasks right now.)
        vm.generateChecklist()
        pumpUntil(label = "checklist guard") { !vm.extractingTasks.value }
        assertTrue(vm.tasks.value.all { it.source == "FIRST30" })
        runBlocking { ServiceLocator.database.taskDao().deleteBySource("FIRST30") }
        pumpUntil(label = "first-30 checklist cleared for agent tests") { vm.tasks.value.isEmpty() }

        vm.addTask("Push final build", "Before 09:00")
        pumpUntil(label = "task added") { vm.tasks.value.size == 1 }
        val task = vm.tasks.value.first()
        assertEquals("Push final build", task.title)
        assertEquals("MANUAL", task.source)
        vm.toggleTask(task)
        pumpUntil(label = "task toggled") { vm.tasks.value.first().done }
        vm.deleteTask(vm.tasks.value.first())
        pumpUntil(label = "task deleted") { vm.tasks.value.isEmpty() }

        // ---------------------------------------------------------------- custom / test calls + schedule controls
        vm.addCustomCall("Standup", "Meet the team at the booth", now + 45 * 60_000L)
        pumpUntil(label = "custom call added") { vm.schedules.value.any { it.key.startsWith("custom_") } }
        val custom = vm.schedules.value.first { it.key.startsWith("custom_") }
        assertTrue(custom.enabled)
        assertEquals("Standup", custom.title)
        assertEquals(now + 45 * 60_000L, custom.triggerAt)

        vm.ringSoon(10)
        pumpUntil(label = "test call armed") { vm.schedules.value.any { it.isTest } }
        val testCall = vm.schedules.value.first { it.isTest }
        assertTrue(testCall.triggerAt > System.currentTimeMillis())
        assertTrue(testCall.triggerAt < System.currentTimeMillis() + 30_000L)

        vm.setScheduleEnabled(custom.id, false)
        pumpUntil(label = "custom disabled") { !vm.schedules.value.first { it.id == custom.id }.enabled }
        vm.deleteSchedule(testCall.id)
        pumpUntil(label = "test call removed") { vm.schedules.value.none { it.isTest } }

        // ---------------------------------------------------------------- Buddy Agent (chat + call actions)
        assertNull(runAgent("What are the judging criteria?")) // falls through to Q&A
        val remindAtBefore = System.currentTimeMillis()
        val agentRem = runAgent("Remind me in 20 minutes to drink water")
        assertNotNull(agentRem)
        assertTrue(agentRem!!.reply.contains("Reminder set"))
        assertTrue(agentRem.reply.contains("Drink water"))
        pumpUntil(label = "agent reminder saved") { vm.schedules.value.any { it.key.startsWith("agent_rem_") } }
        val remRow = vm.schedules.value.first { it.key.startsWith("agent_rem_") }
        assertEquals("Drink water", remRow.title)
        assertEquals(CallReason.AGENT.key, remRow.reason)
        assertTrue(remRow.enabled)
        assertTrue(remRow.triggerAt in (remindAtBefore + 19 * 60_000L)..(System.currentTimeMillis() + 21 * 60_000L))
        assertTrue(remRow.note.contains("remind", ignoreCase = true))

        // "What's next?" lists the reminder straight from the local database.
        val listOut = runAgent("what's next?")
        assertNotNull(listOut)
        assertTrue(listOut!!.reply.contains("Drink water"))
        assertTrue(listOut.reply.contains("open task"))

        // Break and focus commands create the right schedule rows.
        val breakOut = runAgent("break in 30 minutes")
        assertNotNull(breakOut)
        assertTrue(breakOut!!.reply.contains("Break scheduled"))
        pumpUntil(label = "agent break saved") {
            vm.schedules.value.any { it.key.startsWith("agent_break_") && it.reason == CallReason.BREAK.key }
        }
        val focusOut = runAgent("Start a 50-minute focus session")
        assertNotNull(focusOut)
        assertTrue(focusOut!!.reply.contains("Focus session started"))
        pumpUntil(label = "focus calls saved") {
            vm.schedules.value.count { it.key.startsWith("agent_focus_") } == 2
        }
        val focusRows = vm.schedules.value.filter { it.key.startsWith("agent_focus_") }.sortedBy { it.triggerAt }
        assertEquals(10 * 60_000L, focusRows[1].triggerAt - focusRows[0].triggerAt)

        // Checklist via chat: add, list, complete.
        val addTaskOut = runAgent("add task: record the demo video")
        assertNotNull(addTaskOut)
        assertTrue(addTaskOut!!.reply.contains("Added to your checklist"))
        pumpUntil(label = "agent task added") { vm.tasks.value.any { it.title == "Record the demo video" && it.source == "AGENT" } }
        val tasksOut = runAgent("what's on my checklist?")
        assertTrue(tasksOut!!.reply.contains("Record the demo video"))
        val doneOut = runAgent("mark demo video as done")
        assertNotNull(doneOut)
        assertTrue(doneOut!!.reply.contains("Done"))
        pumpUntil(label = "agent task completed") { vm.tasks.value.first { it.title == "Record the demo video" }.done }

        // Chat without a handbook: agent commands still work and are persisted as agent messages.
        val chatVm = com.letscode.buddy.ui.ChatViewModel(app)
        chatVm.bind(0)
        chatVm.send("Remind me in 10 minutes to stretch")
        pumpUntil(label = "agent chat reply persisted") {
            val msgs = chatVm.messages.value
            msgs.size >= 2 && msgs.last().role == "assistant" && msgs.last().engine == "Buddy Agent" &&
                msgs.last().content.contains("Reminder set")
        }
        // A general question with no handbook goes to the general AI (not a canned refusal).
        // In this offline sandbox it is queued for background answering instead of failing.
        chatVm.send("What is HTML?")
        pumpUntil(label = "no-handbook general question queued for AI") {
            chatVm.pendingQuestions.value.any { it.question == "What is HTML?" && it.docId == 0L }
        }
        assertTrue(chatVm.messages.value.none { it.role == "assistant" && it.content.contains("no handbook needed") })
        runBlocking {
            ServiceLocator.database.asyncQuestionDao().deleteForDoc(0L)
            ServiceLocator.database.messageDao().clear(0L)
        }

        // Cancel the next reminder (the 10-minute stretch reminder is earliest), then cancel all timers.
        val cancelledOut = runAgent("cancel my next reminder")
        assertNotNull(cancelledOut)
        assertTrue("reply was: ${cancelledOut!!.reply}", cancelledOut.reply.contains("Cancelled"))
        pumpUntil(label = "next reminder deleted") { vm.schedules.value.none { it.title == "Stretch" } }
        val timersOut = runAgent("cancel my breaks")
        assertNotNull(timersOut)
        assertTrue(timersOut!!.reply.contains("Cleared"))
        pumpUntil(label = "break/focus timers cleared") {
            vm.schedules.value.none { it.key.startsWith("agent_break") || it.key.startsWith("agent_focus") }
        }

        // Autopilot toggle: cancel plan clears only `plan_` rows; rebuild restores them all.
        val beforeCancel = vm.schedules.value.filter { it.key.startsWith("plan_") }.size
        assertTrue(beforeCancel > 5)
        val cancelPlanOut = runAgent("cancel my hackathon plan")
        assertNotNull(cancelPlanOut)
        assertTrue(cancelPlanOut!!.reply.contains("Hackathon autopilot off"))
        pumpUntil(label = "plan cleared") { vm.schedules.value.none { it.key.startsWith("plan_") } }
        pumpUntil(label = "autoPlan off") { !vm.settings.value.autoPlan }
        // Built-ins and the agent reminder survive.
        assertTrue(vm.schedules.value.any { it.key == "deadline_2h" })
        assertTrue(vm.schedules.value.any { it.key.startsWith("agent_rem_") })

        val rebuildOut = runAgent("Plan my hackathon")
        assertNotNull(rebuildOut)
        assertTrue(rebuildOut!!.reply.contains("Hackathon autopilot armed"))
        pumpUntil(label = "plan rebuilt") { vm.schedules.value.count { it.key.startsWith("plan_") } == beforeCancel }
        assertTrue(vm.settings.value.autoPlan)

        // Removing one planned call sticks across syncs until an explicit rebuild.
        val dropRow = vm.schedules.value.first { it.key == "plan_milestone_checkpoint1" }
        vm.deleteSchedule(dropRow.id)
        pumpUntil(label = "planned call dismissed") {
            vm.schedules.value.none { it.key == "plan_milestone_checkpoint1" } &&
                vm.settings.value.dismissedPlanKeys.contains("plan_milestone_checkpoint1")
        }
        vm.setDailyBriefTime(8 * 60)
        pumpUntil(label = "brief time unchanged") {
            vm.schedules.value.none { it.key == "plan_milestone_checkpoint1" }
        }
        val rebuild2 = runAgent("rebuild my hackathon plan")
        assertNotNull(rebuild2)
        pumpUntil(label = "dismissed planned call restored") {
            vm.schedules.value.any { it.key == "plan_milestone_checkpoint1" } && vm.settings.value.dismissedPlanKeys.isEmpty()
        }

        // Toggling the autopilot off/on from Plan UI.
        vm.setAutoPlan(false)
        pumpUntil(label = "autopilot toggled off") { !vm.settings.value.autoPlan && vm.schedules.value.none { it.key.startsWith("plan_") } }
        vm.setAutoPlan(true)
        pumpUntil(label = "autopilot toggled on") { vm.settings.value.autoPlan && vm.schedules.value.count { it.key.startsWith("plan_") } == beforeCancel }

        // Countdown / status uses local settings, no model needed.
        val statusOut = runAgent("how long until the deadline?")
        assertNotNull(statusOut)
        assertTrue(statusOut!!.reply.contains("Submission deadline"))
        assertTrue(statusOut.reply.contains("Open tasks"))
        val helpOut = runAgent("what can you do?")
        assertTrue(helpOut!!.reply.contains("Plan my hackathon"))
        val focusRunOut = runAgent("pomodoro")
        assertTrue(focusRunOut!!.reply.contains("Focus session started \u2014 25 min"))
        runAgent("cancel my focus session")
        pumpUntil(label = "pomodoro timers cleared") { vm.schedules.value.none { it.key.startsWith("agent_focus") } }
        // ---------------------------------------------------------------- Async Q&A queue, gaps + background answering
        val asyncDao = ServiceLocator.database.asyncQuestionDao()
        val answeredQid = runBlocking {
            asyncDao.insert(
                com.letscode.buddy.data.db.AsyncQuestionEntity(
                    docId = doc.id, question = "What must I submit?", status = "pending", createdAt = System.currentTimeMillis(),
                ),
            )
        }
        val asyncSummary = runBlocking {
            com.letscode.buddy.async.AsyncAnswerRunner.processPending(
                context = app,
                db = ServiceLocator.database,
                ask = { _, _ -> com.letscode.buddy.ai.BuddyAnswer("Upload the repository, a demo video and a README. [p.2]", listOf(2), "Fake Cloud") },
            )
        }
        assertEquals(1, asyncSummary.answered)
        assertFalse(asyncSummary.shouldRetry)
        val answeredRow = runBlocking { asyncDao.get(answeredQid) }!!
        assertEquals("answered", answeredRow.status)
        assertTrue(answeredRow.answer.contains("repository"))
        assertEquals(0, runBlocking { asyncDao.pending(5) }.size)
        val asyncMsg = runBlocking { ServiceLocator.database.messageDao().recent(doc.id, 1).first() }
        assertEquals("assistant", asyncMsg.role)
        assertTrue(asyncMsg.engine.contains("async"))
        assertEquals(listOf(2), asyncMsg.citationList())
        val nmAsync = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        assertNotNull("async answer channel expected", nmAsync.getNotificationChannel(CallNotifier.CHANNEL_ANSWERS))
        val postedAnswer = shadowOf(nmAsync).allNotifications.firstOrNull { n ->
            n.extras.getString(Notification.EXTRA_TITLE) == "Buddy answered your question"
        }
        assertNotNull("async answer notification expected", postedAnswer)
        nmAsync.cancelAll()

        // A question the handbook can't answer becomes a handbook gap (bumped on repeats).
        val gapsBefore = vm.handbookGaps.value.size
        val gapQid = runBlocking {
            asyncDao.insert(
                com.letscode.buddy.data.db.AsyncQuestionEntity(
                    docId = doc.id, question = "Is there a helicopter shuttle from the airport?", status = "pending", createdAt = System.currentTimeMillis(),
                ),
            )
        }
        val gapSummary = runBlocking {
            com.letscode.buddy.async.AsyncAnswerRunner.processPending(
                context = app,
                db = ServiceLocator.database,
                ask = { _, _ -> com.letscode.buddy.ai.BuddyAnswer("I couldn't find that in the handbook.", emptyList(), "Fake Cloud") },
                notify = { _, _, _ -> },
            )
        }
        assertEquals(1, gapSummary.answered)
        pumpUntil(label = "handbook gap recorded") {
            vm.handbookGaps.value.any { it.question.contains("helicopter", ignoreCase = true) && it.count == 1 }
        }
        val gapKey = com.letscode.buddy.ai.AnswerGaps.normKey("Is there a helicopter shuttle from the airport?")
        assertFalse(runBlocking { ServiceLocator.database.handbookGapDao().byKey(gapKey) }!!.synced)
        runBlocking { com.letscode.buddy.ai.AnswerGaps.record(ServiceLocator.database, doc.title, "Is there a helicopter shuttle from the airport?") }
        pumpUntil(label = "handbook gap bumped") { vm.handbookGaps.value.first { it.normKey == gapKey }.count == 2 }
        assertTrue(com.letscode.buddy.ai.AnswerGaps.isNotFound(com.letscode.buddy.ai.BuddyAnswer("I couldn't find that in the handbook.", emptyList(), "x")))
        assertFalse(com.letscode.buddy.ai.AnswerGaps.isNotFound(com.letscode.buddy.ai.BuddyAnswer("Upload the README. [p.1]", listOf(1), "x")))
        assertEquals(gapsBefore + 1, vm.handbookGaps.value.size)

        // Offline/model errors keep the question pending for retry; a non-retryable error marks it failed.
        val retryQid = runBlocking {
            asyncDao.insert(
                com.letscode.buddy.data.db.AsyncQuestionEntity(
                    docId = doc.id, question = "When is lunch?", status = "pending", createdAt = System.currentTimeMillis(),
                ),
            )
        }
        val retrySummary = runBlocking {
            com.letscode.buddy.async.AsyncAnswerRunner.processPending(
                context = app,
                db = ServiceLocator.database,
                ask = { _, _ -> throw com.letscode.buddy.ai.ModelNotReadyException() },
                notify = { _, _, _ -> },
            )
        }
        assertEquals(1, retrySummary.retried)
        assertTrue(retrySummary.shouldRetry)
        val retryRow = runBlocking { asyncDao.get(retryQid) }!!
        assertEquals("pending", retryRow.status)
        assertEquals(1, retryRow.attempts)
        val failedSummary = runBlocking {
            com.letscode.buddy.async.AsyncAnswerRunner.processPending(
                context = app,
                db = ServiceLocator.database,
                ask = { _, _ -> throw com.letscode.buddy.ai.ModelNotReadyException() },
                attemptLimit = 1,
                notify = { _, _, _ -> },
            )
        }
        assertEquals(1, failedSummary.failed)
        val failedRow = runBlocking { asyncDao.get(retryQid) }!!
        assertEquals("failed", failedRow.status)
        assertTrue(failedRow.error.contains("Retry"))
        runBlocking {
            ServiceLocator.database.asyncQuestionDao().delete(retryQid)
            ServiceLocator.database.asyncQuestionDao().delete(gapQid)
            ServiceLocator.database.asyncQuestionDao().delete(answeredQid)
        }

        // Async general Q&A: no-handbook questions (docId 0) are answered by the general AI.
        val genQid = runBlocking {
            asyncDao.insert(
                com.letscode.buddy.data.db.AsyncQuestionEntity(
                    docId = 0, question = "What is HTML?", status = "pending", createdAt = System.currentTimeMillis(),
                ),
            )
        }
        val genSummary = runBlocking {
            com.letscode.buddy.async.AsyncAnswerRunner.processPending(
                context = app,
                db = ServiceLocator.database,
                ask = { _, _ -> error("grounded ask must not run for a no-handbook question") },
                askGeneral = { q ->
                    val text = com.letscode.buddy.ai.BuddyEngine.withHandbookNote("HTML structures web pages ($q).")
                    com.letscode.buddy.ai.BuddyAnswer(text, emptyList(), "Fake \u00b7 on-device")
                },
                notify = { _, _, _ -> },
            )
        }
        assertEquals(1, genSummary.answered)
        val genRow = runBlocking { asyncDao.get(genQid) }!!
        assertEquals("answered", genRow.status)
        assertTrue(genRow.answer.contains("HTML structures web pages"))
        assertTrue("async general answer keeps the closing note", genRow.answer.contains("HTML structures web pages") && genRow.answer.contains("not from your handbook", ignoreCase = true))
        val genMsg = runBlocking { ServiceLocator.database.messageDao().recent(0L, 1).first() }
        assertEquals("assistant", genMsg.role)
        assertTrue(genMsg.engine.contains("async"))
        assertEquals("", genMsg.citations)
        runBlocking {
            asyncDao.delete(genQid)
            ServiceLocator.database.messageDao().clear(0L)
        }

        // Handbook gap: when the handbook can't answer, the gap is recorded AND the participant
        // still gets a helpful general answer instead of a refusal.
        val fbQid = runBlocking {
            asyncDao.insert(
                com.letscode.buddy.data.db.AsyncQuestionEntity(
                    docId = doc.id,
                    question = "Explain what a variable is in programming",
                    status = "pending",
                    createdAt = System.currentTimeMillis(),
                ),
            )
        }
        val fbSummary = runBlocking {
            com.letscode.buddy.async.AsyncAnswerRunner.processPending(
                context = app,
                db = ServiceLocator.database,
                ask = { _, _ -> com.letscode.buddy.ai.BuddyAnswer("I couldn't find that in the handbook.", emptyList(), "Fake Cloud") },
                askGeneral = { _ ->
                    val text = com.letscode.buddy.ai.BuddyEngine.withHandbookNote("A variable is a named box that stores a value.")
                    com.letscode.buddy.ai.BuddyAnswer(text, emptyList(), "Fake \u00b7 on-device")
                },
                notify = { _, _, _ -> },
            )
        }
        assertEquals(1, fbSummary.answered)
        val fbRow = runBlocking { asyncDao.get(fbQid) }!!
        assertEquals("answered", fbRow.status)
        assertTrue(fbRow.answer.contains("named box"))
        pumpUntil(label = "fallback gap recorded") {
            vm.handbookGaps.value.any { it.question.contains("variable is in programming", ignoreCase = true) }
        }
        runBlocking { asyncDao.delete(fbQid) }

        val daily = vm.schedules.value.first { it.key == "daily_brief" }
        vm.setScheduleEnabled(daily.id, true)
        pumpUntil(label = "daily enabled") { vm.schedules.value.first { it.key == "daily_brief" }.enabled }
        pumpUntil(label = "daily preference stored") { vm.settings.value.dailyBriefEnabled }

        vm.setDailyBriefTime(7 * 60 + 30)
        pumpUntil(label = "daily time moved") {
            val st = vm.settings.value
            val row = vm.schedules.value.first { it.key == "daily_brief" }
            val z = TimeFmt.zdt(row.triggerAt)
            st.dailyBriefMinute == 450 && z.hour == 7 && z.minute == 30 && row.triggerAt > System.currentTimeMillis()
        }
        val dailyRow = vm.schedules.value.first { it.key == "daily_brief" }
        assertTrue(dailyRow.enabled)
        val zoned = TimeFmt.zdt(dailyRow.triggerAt)
        assertEquals(7, zoned.hour)
        assertEquals(30, zoned.minute)
        assertEquals(0, zoned.second)

        // Toggling a built-in off is preserved across a profile save with unchanged moments.
        val eventStart = vm.schedules.value.first { it.key == "event_start" }
        vm.setScheduleEnabled(eventStart.id, false)
        pumpUntil(label = "event start off") { !vm.schedules.value.first { it.key == "event_start" }.enabled }
        val newDeadline = startAt + 40 * 3_600_000L
        vm.updateProfileFull("Ari", "Mentor", "HackNite 2026", startAt, newDeadline, false)
        pumpUntil(label = "deadline moved") {
            val rows = vm.schedules.value.associateBy { it.key }
            rows.getValue("deadline_2h").triggerAt == newDeadline - 2 * 3_600_000L &&
                rows.getValue("deadline_30m").triggerAt == newDeadline - 30 * 60_000L &&
                rows.keys.filter { it.startsWith("event_day_") }.toSet() == setOf(day1Key) &&
                vm.settings.value.role == "Participant"
        }
        val after = vm.schedules.value.associateBy { it.key }
        assertFalse("explicitly disabled kickoff call must stay off", after.getValue("event_start").enabled)
        // The new deadline (day 2, 02:00) is before day 3's morning slot, so that hackathon-day call is removed.
        assertFalse(after.containsKey(day2Key))
        assertEquals("Day 2 morning brief", after.getValue(day1Key).title)
        assertEquals(newDeadline - 30 * 60_000L, after.getValue("deadline_30m").triggerAt)
        assertEquals("Participant", vm.settings.value.role)

        // Settings persistence (DataStore round trip).
        vm.setThemeMode("dark")
        vm.setDynamicColor(true)
        vm.setSpeechRate(1.2f)
        vm.setHaptics(false)
        pumpUntil(label = "settings stored") {
            val st = vm.settings.value
            st.themeMode == "dark" && st.dynamicColor && !st.haptics && st.speechRate > 1.19f
        }
        val reread = runBlocking { ServiceLocator.settings.get() }
        assertEquals("dark", reread.themeMode)
        assertFalse(reread.haptics)
        assertEquals(1.2f, reread.speechRate, 0.001f)
        assertEquals("Ari", reread.name)

        // ---------------------------------------------------------------- Submission Pack + WhatNow coach (v4.0)
        val emptyPack = com.letscode.buddy.core.SubmissionPack.evaluate(vm.settings.value)
        assertEquals(0, emptyPack.ready)
        assertEquals(8, emptyPack.total)
        val whatFirst = runAgent("what should I do now?")
        assertNotNull(whatFirst)
        assertTrue(whatFirst!!.reply.contains("Do this next"))
        assertTrue("reply was: ${whatFirst.reply}", whatFirst.reply.contains("project title", ignoreCase = true))
        assertTrue(whatFirst.reply.contains("Submission Pack: **0/8 ready**"))
        vm.updateSubmission(
            "Let's Code",
            "An offline-first hackathon buddy that answers from your handbook, rings you like a phone call and keeps your team on schedule.",
            "https://github.com/example/lets-code",
            "https://youtu.be/demo",
            "Install the Android debug APK or run ./gradlew assembleDebug",
            true,
            true,
            "First-time participants miss checkpoints and submit a good agent badly because the rules are scattered.",
            "Built during the 24-hour HACKNITE window. Uses a starter template (disclosed) and a hosted model API; honest about what is unfinished.",
        )
        pumpUntil(label = "submission pack saved") {
            com.letscode.buddy.core.SubmissionPack.evaluate(vm.settings.value).allReady
        }
        val savedPack = com.letscode.buddy.core.SubmissionPack.evaluate(runBlocking { ServiceLocator.settings.get() })
        assertTrue(savedPack.allReady)
        assertEquals(8, savedPack.ready)
        val portal = com.letscode.buddy.core.SubmissionPack.portalText(runBlocking { ServiceLocator.settings.get() })
        assertTrue(portal.contains("PROJECT TITLE: Let's Code"))
        assertTrue(portal.contains("FREEWILL PROBLEM STATEMENT:"))
        assertTrue(portal.contains("SHORT BUILD NOTE:"))
        assertTrue(portal.contains("LINKS OPEN FOR JUDGES: Confirmed"))
        val whatReady = runAgent("coach me")
        assertNotNull(whatReady)
        assertTrue("reply was: ${whatReady!!.reply}", whatReady.reply.contains("submission-ready"))
        assertTrue(whatReady.reply.contains("Submission Pack: **8/8 ready**"))
        val statusPack = runAgent("time left")
        assertTrue(statusPack!!.reply.contains("Submission Pack:** 8/8 ready"))

        // v4.0: quiet hours suppress non-urgent calls only.
        vm.updateQuietHours(true, 23 * 60, 7 * 60)
        pumpUntil(label = "quiet hours stored") {
            val s = vm.settings.value
            s.quietHoursEnabled && s.quietStartMinute == 23 * 60 && s.quietEndMinute == 7 * 60
        }
        val quietZone = java.time.ZoneId.of("UTC")
        val twoAm = java.time.ZonedDateTime.of(2026, 12, 20, 2, 0, 0, 0, quietZone).toInstant().toEpochMilli()
        val quietSettings = vm.settings.value.copy(timezoneId = "UTC")
        assertTrue(com.letscode.buddy.core.QuietHours.shouldSuppress(CallReason.BREAK, twoAm, quietSettings))
        assertTrue(com.letscode.buddy.core.QuietHours.shouldSuppress(CallReason.MEAL, twoAm, quietSettings))
        assertFalse(com.letscode.buddy.core.QuietHours.shouldSuppress(CallReason.DEADLINE_2H, twoAm, quietSettings))
        assertFalse(com.letscode.buddy.core.QuietHours.shouldSuppress(CallReason.EVENT_START, twoAm, quietSettings))
        assertFalse(com.letscode.buddy.core.QuietHours.shouldSuppress(CallReason.CLOUD_CALL, twoAm, quietSettings))
        assertFalse(com.letscode.buddy.core.QuietHours.shouldSuppress(CallReason.BREAK, twoAm, quietSettings.copy(quietHoursEnabled = false)))
        vm.updateQuietHours(false, 23 * 60, 7 * 60)
        pumpUntil(label = "quiet hours disabled") { !vm.settings.value.quietHoursEnabled }

        // v4.0: the offline survival toolkit always has a deterministic answer.
        val mirror = com.letscode.buddy.core.CoachLogic.progressMirror(vm.settings.value, vm.tasks.value, System.currentTimeMillis())
        assertEquals(4, mirror.rubric.size)
        assertTrue(mirror.rubric.all { it.ready })
        assertTrue(mirror.percentile >= 88)
        val mvp = com.letscode.buddy.core.CoachLogic.mvpBlueprint("an agent that reads receipts and makes a ledger", 6 * 3_600_000L, "Beginner", "Python")
        assertTrue(mvp.pitch.contains("agent", ignoreCase = true))
        assertTrue(mvp.blocks.sumOf { it.minutes } == 360)
        assertTrue(mvp.cuts.isNotEmpty())
        val scopeOptions = com.letscode.buddy.core.CoachLogic.realisticOptions(4.0, "Beginner", "Python")
        assertEquals(3, scopeOptions.size)
        val pitchMd = com.letscode.buddy.core.CoachLogic.pitchMarkdown(
            "Let's Code", vm.settings.value.submissionProblem, "pitch", "the happy path works", "Kotlin", "Solo",
        )
        assertTrue(pitchMd.contains("60-second demo script"))
        assertTrue(pitchMd.contains("3-slide outline"))
        val ics = com.letscode.buddy.core.IcsExporter.build(vm.settings.value, vm.schedules.value, System.currentTimeMillis())
        assertTrue(ics.startsWith("BEGIN:VCALENDAR"))
        assertTrue(ics.contains("BEGIN:VEVENT"))
        assertTrue(ics.contains("END:VCALENDAR"))
        val first30Team = com.letscode.buddy.core.CoachLogic.first30("Team", "Experienced", 4, "AI agents")
        assertTrue(first30Team.any { it.title == "Open Team Room" })
        assertFalse(first30Team.any { it.title == "Solo track plan" })
        assertTrue(first30Team.any { it.title == "Write the demo path" })
        val teamRanked = com.letscode.buddy.core.CoachLogic.rankTeamFinder(
            com.letscode.buddy.core.FinderProfile(deviceId = "DME", name = "Ari", skills = "Python", interests = "agents", timezone = "Asia/Kolkata"),
            listOf(
                com.letscode.buddy.core.FinderProfile(deviceId = "DOTHER", name = "Sam", skills = "Flutter", interests = "agents, Python", timezone = "Asia/Kolkata", lookingFor = "backend", updatedAt = 1000L),
            ),
            2000L,
        )
        assertEquals(1, teamRanked.size)
        assertTrue(teamRanked.first().score > 60)
        assertTrue(teamRanked.first().icebreaker.contains("Sam"))
        assertTrue(teamRanked.first().reasons.contains("Same time zone"))

        // Wi-Fi-only model downloads default on and toggle from Settings (mirrored into RuntimePrefs).
        assertTrue(vm.settings.value.wifiOnlyModelDownload)
        vm.setWifiOnlyModelDownload(false)
        pumpUntil(label = "wifi-only model download off") {
            !vm.settings.value.wifiOnlyModelDownload && !com.letscode.buddy.core.RuntimePrefs.wifiOnlyModelDownload()
        }
        vm.setWifiOnlyModelDownload(true)
        pumpUntil(label = "wifi-only model download on") {
            vm.settings.value.wifiOnlyModelDownload && com.letscode.buddy.core.RuntimePrefs.wifiOnlyModelDownload()
        }

        // ---------------------------------------------------------------- Time-zone-aware wall-clock plans
        val ny = java.time.ZoneId.of("America/New_York")
        vm.setTimezone("America/New_York")
        pumpUntil(label = "timezone pinned to New York") {
            vm.settings.value.timezoneId == "America/New_York" &&
                vm.schedules.value.any {
                    it.key.startsWith("plan_meal_lunch_") && TimeFmt.zdt(it.triggerAt, ny).hour == 13 && TimeFmt.zdt(it.triggerAt, ny).minute == 0
                }
        }
        // The morning brief is also computed at 07:30 in the pinned zone.
        val dailyNy = vm.schedules.value.first { it.key == "daily_brief" }
        assertEquals(7, TimeFmt.zdt(dailyNy.triggerAt, ny).hour)
        assertEquals(30, TimeFmt.zdt(dailyNy.triggerAt, ny).minute)
        // Breakfast lands at 08:10 New York local time.
        pumpUntil(label = "breakfast in New York local time") {
            vm.schedules.value.any {
                it.key.startsWith("plan_meal_breakfast_") && TimeFmt.zdt(it.triggerAt, ny).hour == 8 && TimeFmt.zdt(it.triggerAt, ny).minute == 10
            }
        }
        // Switching to Kolkata moves every wall-clock plan: lunch 13:00 IST and breakfast 08:10 IST.
        val kolkata = java.time.ZoneId.of("Asia/Kolkata")
        vm.setTimezone("Asia/Kolkata")
        pumpUntil(label = "timezone pinned to Kolkata") {
            vm.settings.value.timezoneId == "Asia/Kolkata" &&
                vm.schedules.value.any {
                    it.key.startsWith("plan_meal_lunch_") && TimeFmt.zdt(it.triggerAt, kolkata).hour == 13 && TimeFmt.zdt(it.triggerAt, kolkata).minute == 0
                } &&
                vm.schedules.value.any {
                    it.key.startsWith("plan_meal_breakfast_") && TimeFmt.zdt(it.triggerAt, kolkata).hour == 8 && TimeFmt.zdt(it.triggerAt, kolkata).minute == 10
                }
        }
        // An invalid zone id falls back to "follow phone" (blank) instead of crashing.
        vm.setTimezone("Mars/Olympus_Mons")
        pumpUntil(label = "invalid timezone sanitized") { vm.settings.value.timezoneId.isBlank() }
        val deviceZone = java.time.ZoneId.systemDefault()
        pumpUntil(label = "plans follow device timezone again") {
            vm.schedules.value.any {
                it.key.startsWith("plan_meal_lunch_") && TimeFmt.zdt(it.triggerAt, deviceZone).hour == 13
            }
        }
        assertEquals("", runBlocking { ServiceLocator.settings.get() }.timezoneId)

        // ---------------------------------------------------------------- incoming-call notification
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        CallNotifier.ensureChannels(app)
        val channel = nm.getNotificationChannel(CallNotifier.CHANNEL_CALLS)
        assertNotNull(channel)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, channel.importance)
        // Custom bundled sounds: Buddy's musical ringtone for calls, chime for messages/answers.
        assertEquals(CallNotifier.soundUri(app, R.raw.buddy_ringtone), channel.sound)
        val msgChannel = nm.getNotificationChannel(CallNotifier.CHANNEL_REMINDERS)
        assertNotNull(msgChannel)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, msgChannel.importance)
        assertEquals(CallNotifier.soundUri(app, R.raw.buddy_message), msgChannel.sound)
        val ansChannel = nm.getNotificationChannel(CallNotifier.CHANNEL_ANSWERS)
        assertNotNull(ansChannel)
        assertEquals(CallNotifier.soundUri(app, R.raw.buddy_message), ansChannel.sound)
        assertNull("legacy v1 call channel should be removed", nm.getNotificationChannel("incoming_calls"))

        val request = CallRequest(
            title = "2 hours to submit",
            subtitle = "Portal closes at 09:00",
            reason = CallReason.DEADLINE_2H,
        )
        CallNotifier.showIncoming(app, request)
        val posted = shadowOf(nm).allNotifications
        assertEquals(1, posted.size)
        val notif = posted.first()
        assertEquals(Notification.CATEGORY_CALL, notif.category)
        assertNotNull("full-screen intent must be present", notif.fullScreenIntent)
        assertNotNull(notif.contentIntent)
        assertEquals(2, notif.actions.size)
        val titles = notif.actions.map { it.title.toString() }
        assertTrue(titles.contains("Decline"))
        assertTrue(titles.contains("Answer"))
        CallNotifier.cancelIncoming(app)
        assertTrue(shadowOf(nm).allNotifications.isEmpty())
    }
}

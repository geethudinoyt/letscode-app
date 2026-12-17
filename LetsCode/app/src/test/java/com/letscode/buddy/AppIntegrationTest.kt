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
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
        val baseKeys = setOf("event_start", "deadline_2h", "deadline_30m", "daily_brief")

        vm.completeOnboarding("Ari", "Participant", "HackNite 2026", startAt, deadlineAt, true)
        pumpUntil(label = "onboarding saved") { vm.settings.value.onboardingDone }
        pumpUntil(label = "built-in + hackathon-day calls scheduled") {
            vm.schedules.value.map { it.key }.toSet() == baseKeys + setOf(day1Key, day2Key)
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
        assertEquals(baseKeys + setOf(day1Key, day2Key), byKey.keys)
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

        vm.setActiveDoc(doc.id)
        pumpUntil(label = "sample re-activated") { vm.activeDoc.value?.id == doc.id }
        vm.deleteDoc(notes)
        pumpUntil(label = "note deleted") { vm.documents.value.size == 2 }
        vm.deleteDoc(pdfDoc)
        pumpUntil(label = "pdf deleted") { vm.documents.value.size == 1 }
        val orphanChunks = runBlocking { ServiceLocator.database.chunkDao().forDoc(pdfDoc.id) }
        assertTrue(orphanChunks.isEmpty())
        assertEquals(doc.id, vm.activeDoc.value?.id)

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
            engine.ask(doc, "When does the submission portal close?", emptyList()) { d -> deltas.append(d) }
        }
        assertTrue(deltas.toString().contains("The submission portal closes"))
        assertTrue(deltas.contains("<|im_end|>")) // raw stream, cleaned in answer.text
        // The .task bundle applies Qwen's ChatML affixes itself: prompts must stay plain text.
        assertFalse(fake.lastPrompt.contains("<|im_start|>"))
        assertFalse(fake.lastPrompt.contains("<|im_end|>"))
        val excerptsBlock = fake.lastPrompt.substringAfter("HANDBOOK EXCERPTS:")
        // The paragraph that actually answers the question is ranked first and tagged with its page.
        assertTrue("first excerpt was: ${excerptsBlock.take(160)}", excerptsBlock.trimStart().startsWith("[p.1] Submission portal closes: Sunday at 09:00"))
        assertTrue(fake.lastPrompt.contains("Cite the page of every fact in square brackets like [p.3]"))
        assertTrue(fake.lastPrompt.contains("Question: When does the submission portal close?"))
        assertTrue("prompt too large: ${fake.lastPrompt.length}", fake.lastPrompt.length < 3_500)
        assertEquals(listOf(1), answer.citations)
        assertTrue(answer.text.contains("[p.1]"))
        assertFalse(answer.text.contains("<|im_end|>"))
        assertTrue(answer.text.startsWith("The submission portal closes"))

        // A made-up page number is remapped to the excerpt the answer actually overlaps.
        val remapped = runBlocking {
            engine.ask(doc, "Which day does the submission portal close?", emptyList()) {}
        }
        assertEquals(listOf(1), remapped.citations)
        assertTrue(remapped.text.contains("[p.1]"))
        assertFalse(remapped.text.contains("[p.99]"))

        // A missing citation is added automatically from the best-matching excerpt.
        val autoCited = runBlocking {
            engine.ask(doc, "What time does the submission portal close?", emptyList()) {}
        }
        assertEquals(listOf(1), autoCited.citations)
        assertTrue(autoCited.text.contains("[p.1]"))
        assertFalse(autoCited.text.contains("[20]"))

        // An answer with no overlap with any excerpt is rejected as "not found" instead of
        // being shown with an invented citation.
        val ungrounded = runBlocking {
            engine.ask(doc, "Who won the football world cup?", emptyList()) {}
        }
        assertTrue(ungrounded.text.startsWith("I couldn't find that"))
        assertTrue(ungrounded.citations.isEmpty())
        assertFalse(ungrounded.text.contains("football"))

        // Confabulated list that only echoes the document title is rejected too.
        val confabulated = runBlocking {
            engine.ask(doc, "Who is the prime minister?", emptyList()) {}
        }
        assertTrue(confabulated.text.startsWith("I couldn't find that"))
        assertTrue(confabulated.citations.isEmpty())

        // A section lead-in pulls in the list items that follow it on the page.
        runBlocking { engine.ask(doc, "What do I need to submit?", emptyList()) {} }
        val submitPrompt = fake.lastPrompt
        assertTrue(submitPrompt.contains("WHAT YOU MUST SUBMIT"))
        assertTrue(submitPrompt.contains("Project title and a short description"))
        assertTrue(submitPrompt.length < 3_500)

        val brief = runBlocking {
            engine.briefing(
                CallRequest(title = "Hackathon starts now", reason = CallReason.EVENT_START),
                doc,
            )
        }
        assertFalse(brief.contains("[p."))
        assertFalse(brief.contains("<|im_end|>"))
        assertTrue(brief.contains("Ari"))
        assertTrue(fake.lastPrompt.contains("HANDBOOK EXCERPTS"))

        val extracted = runBlocking { engine.extractChecklist(doc) }
        assertEquals(3, extracted.size)
        assertEquals("Register your team", extracted[0].title)
        assertEquals("Friday 19:30", extracted[0].whenText)
        assertEquals("Submit project", extracted[1].title)
        assertTrue(extracted[1].detail.contains("README"))

        // ---------------------------------------------------------------- checklist without a model degrades gracefully
        vm.generateChecklist()
        pumpUntil(label = "checklist guard") { !vm.extractingTasks.value }
        assertTrue(vm.tasks.value.isEmpty())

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

        // ---------------------------------------------------------------- incoming-call notification
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        CallNotifier.ensureChannels(app)
        val channel = nm.getNotificationChannel(CallNotifier.CHANNEL_CALLS)
        assertNotNull(channel)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, channel.importance)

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

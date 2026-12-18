package com.letscode.buddy

import com.letscode.buddy.core.SubmissionPack
import com.letscode.buddy.data.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubmissionPackTest {
    private val readyPack = AppSettings(
        submissionTitle = "Let's Code",
        submissionPitch = "An offline-first hackathon companion that answers from your handbook, scopes your idea to the time left and wakes you before deadlines.",
        submissionProblem = "First-time hackathon participants miss checkpoints and submit a good agent badly because the rules are scattered.",
        submissionRepo = "https://github.com/example/lets-code",
        submissionVideo = "https://youtu.be/dQw4w9WgXcQ",
        submissionBuild = "Install the Android debug APK or run ./gradlew assembleDebug",
        submissionBuildNote = "Built during the 24-hour HACKNITE window. Uses a Flutter starter template (disclosed) and a hosted model API.",
        submissionReadme = true,
        submissionJudgeAccess = true,
    )

    @Test
    fun emptyPackReportsEverythingMissing() {
        val report = SubmissionPack.evaluate(AppSettings())
        assertEquals(8, report.total)
        assertEquals(0, report.ready)
        assertEquals(0, report.percent)
        assertFalse(report.allReady)
        assertEquals("identity", report.nextStep?.id)
        assertEquals(listOf("identity", "problem", "repo", "video", "buildNote", "build", "readme", "judge"), report.checks.map { it.id })
        assertTrue(report.checks.none { it.ready })
        assertEquals(8, report.missing.size)
    }

    @Test
    fun completePackPassesAllEightChecks() {
        val report = SubmissionPack.evaluate(readyPack)
        assertEquals(8, report.ready)
        assertEquals(8, report.total)
        assertEquals(100, report.percent)
        assertTrue(report.allReady)
        assertNull(report.nextStep)
        assertTrue(report.missing.isEmpty())
        assertTrue("words=${report.wordCount}", report.wordCount in 1..SubmissionPack.MAX_PITCH_WORDS)
    }

    @Test
    fun pitchWordLimitIsEnforced() {
        val over = (1..101).joinToString(" ") { "word" }
        val report = SubmissionPack.evaluate(readyPack.copy(submissionPitch = over))
        assertEquals(101, report.wordCount)
        assertEquals(7, report.ready)
        val identity = report.checks.first { it.id == "identity" }
        assertFalse(identity.ready)
        assertTrue(identity.detail.contains("over the limit"))
        assertTrue(identity.detail.contains("101/100"))
    }

    @Test
    fun problemStatementMustBeSpecificAndTestable() {
        val vague = SubmissionPack.evaluate(readyPack.copy(submissionProblem = "help people"))
        val p = vague.checks.first { it.id == "problem" }
        assertFalse(p.ready)
        assertTrue(p.detail.contains("more specific"))
        val empty = SubmissionPack.evaluate(readyPack.copy(submissionProblem = "   "))
        assertFalse(empty.checks.first { it.id == "problem" }.ready)
        assertTrue(empty.checks.first { it.id == "problem" }.detail.contains("Declare"))
        val specific = SubmissionPack.evaluate(readyPack.copy(submissionProblem = "Read a messy receipt folder and make a sorted monthly ledger."))
        assertTrue(specific.checks.first { it.id == "problem" }.ready)
    }

    @Test
    fun buildNoteNeedsHonestDetail() {
        val short = SubmissionPack.evaluate(readyPack.copy(submissionBuildNote = "it works"))
        val c = short.checks.first { it.id == "buildNote" }
        assertFalse(c.ready)
        assertTrue(c.detail.contains("more characters"))
        val empty = SubmissionPack.evaluate(readyPack.copy(submissionBuildNote = ""))
        assertTrue(empty.checks.first { it.id == "buildNote" }.detail.contains("Write"))
    }

    @Test
    fun urlValidationIsStrictButPractical() {
        assertTrue(SubmissionPack.isWebUrl("https://github.com/team/project"))
        assertTrue(SubmissionPack.isWebUrl("http://localhost:3000/demo"))
        assertTrue(SubmissionPack.isWebUrl("https://youtu.be/abc?t=12"))
        assertFalse(SubmissionPack.isWebUrl(""))
        assertFalse(SubmissionPack.isWebUrl("github.com/team/project"))
        assertFalse(SubmissionPack.isWebUrl("https://"))
        assertFalse(SubmissionPack.isWebUrl("https://no spaces here.com"))
        assertFalse(SubmissionPack.isWebUrl("ftp://example.com/file"))
        assertFalse(SubmissionPack.isWebUrl("https://x"))
    }

    @Test
    fun checksAreIndependent() {
        val noRepo = SubmissionPack.evaluate(readyPack.copy(submissionRepo = "not a link"))
        assertEquals(7, noRepo.ready)
        assertEquals("repo", noRepo.nextStep?.id)
        val noVideo = SubmissionPack.evaluate(readyPack.copy(submissionVideo = ""))
        assertEquals(7, noVideo.ready)
        assertEquals("video", noVideo.nextStep?.id)
        val shortBuild = SubmissionPack.evaluate(readyPack.copy(submissionBuild = "apk"))
        assertEquals(7, shortBuild.ready)
        assertEquals("build", shortBuild.nextStep?.id)
        val readmeOff = SubmissionPack.evaluate(readyPack.copy(submissionReadme = false))
        assertEquals("readme", readmeOff.nextStep?.id)
        val judgeOff = SubmissionPack.evaluate(readyPack.copy(submissionJudgeAccess = false))
        assertEquals(7, judgeOff.ready)
        assertEquals("judge", judgeOff.nextStep?.id)
    }

    @Test
    fun portalTextIsPasteReady() {
        val text = SubmissionPack.portalText(readyPack)
        assertTrue(text.contains("PROJECT TITLE: Let's Code"))
        assertTrue(text.contains("SHORT DESCRIPTION ("))
        assertTrue(text.contains("FREEWILL PROBLEM STATEMENT:"))
        assertTrue(text.contains("First-time hackathon participants miss checkpoints"))
        assertTrue(text.contains("REPOSITORY: https://github.com/example/lets-code"))
        assertTrue(text.contains("DEMO: https://youtu.be/"))
        assertTrue(text.contains("RUN INSTRUCTIONS / BUILD: Install the Android debug APK"))
        assertTrue(text.contains("SHORT BUILD NOTE:"))
        assertTrue(text.contains("Flutter starter template"))
        assertTrue(text.contains("README READY: Yes"))
        assertTrue(text.contains("LINKS OPEN FOR JUDGES: Confirmed"))
        assertFalse(text.contains("(not set)"))

        val empty = SubmissionPack.portalText(AppSettings())
        assertTrue(empty.contains("(not set)"))
        assertTrue(empty.contains("README READY: No"))
        assertTrue(empty.contains("LINKS OPEN FOR JUDGES: Not confirmed"))
    }

    @Test
    fun wordCountHandlesWhitespace() {
        assertEquals(0, SubmissionPack.wordCount("   "))
        assertEquals(1, SubmissionPack.wordCount("Hello"))
        assertEquals(3, SubmissionPack.wordCount("  one\n two\tthree  "))
    }
}

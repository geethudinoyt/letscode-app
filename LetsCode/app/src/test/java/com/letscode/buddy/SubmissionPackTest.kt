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
        submissionPitch = "An offline-first hackathon buddy that answers from your handbook, wakes you like a phone call and keeps your team on schedule.",
        submissionRepo = "https://github.com/example/lets-code",
        submissionVideo = "https://youtu.be/dQw4w9WgXcQ",
        submissionBuild = "Install the Android debug APK or run ./gradlew assembleDebug",
        submissionReadme = true,
        submissionJudgeAccess = true,
    )

    @Test
    fun emptyPackReportsEverythingMissing() {
        val report = SubmissionPack.evaluate(AppSettings())
        assertEquals(6, report.total)
        assertEquals(0, report.ready)
        assertEquals(0, report.percent)
        assertFalse(report.allReady)
        assertEquals("identity", report.nextStep?.id)
        assertEquals(listOf("identity", "repo", "readme", "video", "build", "judge"), report.checks.map { it.id })
        assertTrue(report.checks.none { it.ready })
    }

    @Test
    fun completePackPassesAllSixChecks() {
        val report = SubmissionPack.evaluate(readyPack)
        assertEquals(6, report.ready)
        assertEquals(6, report.total)
        assertEquals(100, report.percent)
        assertTrue(report.allReady)
        assertNull(report.nextStep)
        assertTrue("words=${report.wordCount}", report.wordCount in 1..SubmissionPack.MAX_PITCH_WORDS)
    }

    @Test
    fun pitchWordLimitIsEnforced() {
        val over = (1..101).joinToString(" ") { "word" }
        val report = SubmissionPack.evaluate(readyPack.copy(submissionPitch = over))
        assertEquals(101, report.wordCount)
        assertEquals(5, report.ready)
        val identity = report.checks.first { it.id == "identity" }
        assertFalse(identity.ready)
        assertTrue(identity.detail.contains("over the limit"))
        assertTrue(identity.detail.contains("101/100"))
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
    fun linkChecksAreIndependent() {
        val noRepo = SubmissionPack.evaluate(readyPack.copy(submissionRepo = "not a link"))
        assertEquals(5, noRepo.ready)
        assertEquals("repo", noRepo.nextStep?.id)
        val noVideo = SubmissionPack.evaluate(readyPack.copy(submissionVideo = ""))
        assertEquals(5, noVideo.ready)
        assertEquals("video", noVideo.nextStep?.id)
        val shortBuild = SubmissionPack.evaluate(readyPack.copy(submissionBuild = "apk"))
        assertEquals(5, shortBuild.ready)
        assertEquals("build", shortBuild.nextStep?.id)
        val readmeOff = SubmissionPack.evaluate(readyPack.copy(submissionReadme = false))
        assertEquals("readme", readmeOff.nextStep?.id)
        val judgeOff = SubmissionPack.evaluate(readyPack.copy(submissionJudgeAccess = false))
        assertEquals(5, judgeOff.ready)
        assertEquals("judge", judgeOff.nextStep?.id)
    }

    @Test
    fun portalTextIsPasteReady() {
        val text = SubmissionPack.portalText(readyPack)
        assertTrue(text.contains("PROJECT TITLE: Let's Code"))
        assertTrue(text.contains("SHORT DESCRIPTION ("))
        assertTrue(text.contains("REPOSITORY: https://github.com/example/lets-code"))
        assertTrue(text.contains("DEMO VIDEO: https://youtu.be/"))
        assertTrue(text.contains("BUILD / RUN INSTRUCTIONS: Install the Android debug APK"))
        assertTrue(text.contains("README SECTIONS READY: Yes"))
        assertTrue(text.contains("JUDGE ACCESS: Confirmed"))
        assertFalse(text.contains("(not set)"))

        val empty = SubmissionPack.portalText(AppSettings())
        assertTrue(empty.contains("(not set)"))
        assertTrue(empty.contains("README SECTIONS READY: No"))
        assertTrue(empty.contains("JUDGE ACCESS: Not confirmed"))
    }

    @Test
    fun wordCountHandlesWhitespace() {
        assertEquals(0, SubmissionPack.wordCount("   "))
        assertEquals(1, SubmissionPack.wordCount("Hello"))
        assertEquals(3, SubmissionPack.wordCount("  one\n two\tthree  "))
    }
}

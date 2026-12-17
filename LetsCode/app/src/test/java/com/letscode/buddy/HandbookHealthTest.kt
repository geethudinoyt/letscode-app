package com.letscode.buddy

import com.letscode.buddy.core.HandbookHealthAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HandbookHealthTest {
    @Test
    fun completeHandbookScoresHundred() {
        val pages = listOf(
            1 to "Key dates: kickoff Friday 18:00. The submission portal closes Sunday 09:00.",
            2 to "What to submit: upload the repository link, a demo video and a README.",
            3 to "Teams and eligibility: teams of 2 to 4 members; the team lead registers everyone.",
            4 to "Judging criteria: three judges score a 100-point rubric.",
            5 to "Tracks and prizes: five tracks with cash prizes and special awards.",
            6 to "Agenda: opening ceremony, mentor office hours, a checkpoint and a demo showcase.",
            7 to "Rules: pre-existing code is not allowed; plagiarism leads to disqualification.",
            8 to "Venue: Aurora Hall with Wi-Fi, meals, quiet rooms and showers.",
            9 to "Support and contacts: help desk, email the organizers, emergency hotline.",
        )
        val h = HandbookHealthAnalyzer.analyze(pages, 1000L, 12)
        assertEquals(100, h.score)
        assertTrue(h.gaps.isEmpty())
        assertEquals("Complete", h.statusLabel)
        assertEquals(9, h.checks.size)
        assertEquals(1, h.checks.first { it.id == "dates" }.page)
        assertEquals(9, h.checks.first { it.id == "support" }.page)
        assertTrue("words=${h.wordCount}", h.wordCount > 50)
    }

    @Test
    fun sparseHandbookListsEveryGapWithAHint() {
        val h = HandbookHealthAnalyzer.analyze(listOf(1 to "Welcome to our hackathon! Have fun and build something cool."), 1000L, 1)
        assertEquals(0, h.score)
        assertEquals(9, h.gaps.size)
        assertEquals("Incomplete", h.statusLabel)
        assertTrue(h.gaps.any { it.id == "support" && it.hint.contains("help desk") })
        assertTrue(h.gaps.any { it.id == "submission" && it.hint.contains("demo video") })
        assertTrue(h.checks.all { it.page == null })
    }

    @Test
    fun partialCoverageRoundsScoreAndKeepsMissingTopics() {
        val pages = listOf(
            1 to "Deadline is Sunday 09:00. Submit your demo video to the portal.",
            1 to "Eligibility: teams of 2 to 4 members can join.",
            2 to "Judges use a rubric and prizes are awarded.",
            2 to "Check the timetable for mentor office hours.",
            3 to "Rules: no plagiarism or disqualification.",
        )
        val h = HandbookHealthAnalyzer.analyze(pages, 500L, 5)
        // dates, submission, eligibility, judging, tracks_prizes, agenda, rules = 7 of 9
        assertEquals(78, h.score)
        assertEquals(setOf("venue", "support"), h.gaps.map { it.id }.toSet())
        assertEquals("Needs updates", h.statusLabel)
    }

    @Test
    fun emptyHandbookScoresZero() {
        val h = HandbookHealthAnalyzer.analyze(emptyList(), 0L, 0)
        assertEquals(0, h.score)
        assertEquals(9, h.gaps.size)
        assertEquals(0, h.wordCount)
    }
}

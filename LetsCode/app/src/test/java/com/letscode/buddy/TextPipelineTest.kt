package com.letscode.buddy

import com.letscode.buddy.ai.Chunker
import com.letscode.buddy.ai.Retriever
import com.letscode.buddy.ai.TextChunk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextPipelineTest {

    @Test
    fun emptyInputProducesNoPagesOrChunks() {
        assertTrue(Chunker.paginatePlainText("   \n\n  ").isEmpty())
        assertTrue(Chunker.chunkPages(listOf("   ", "")).isEmpty())
    }

    @Test
    fun paginationKeepsEveryParagraphInOrder() {
        val paragraphs = (1..12).map { i ->
            "Paragraph $i talks about deadline rules, submission items and judging criteria for teams."
        }
        val text = paragraphs.joinToString("\n\n")
        val pages = Chunker.paginatePlainText(text, targetChars = 300)
        assertTrue("expected multiple pages", pages.size > 1)
        val joined = pages.joinToString("\n\n")
        paragraphs.forEach { p -> assertTrue("missing paragraph: $p", joined.contains(p)) }
        // Order is preserved.
        var cursor = -1
        paragraphs.forEach { p ->
            val at = joined.indexOf(p)
            assertTrue(at > cursor)
            cursor = at
        }
    }

    @Test
    fun oversizedParagraphIsSplitIntoPageSizedBlocks() {
        val sentence = "This is one fairly long sentence about the hackathon schedule and rules. "
        val text = sentence.repeat(40) // ~3200 chars, no blank lines
        val pages = Chunker.paginatePlainText(text, targetChars = 800)
        assertTrue(pages.size >= 3)
        pages.forEach { assertTrue("page too big: ${it.length}", it.length <= 1000) }
        assertTrue(Chunker.chunkPages(pages).isNotEmpty())
    }

    @Test
    fun chunksRespectBoundsAndCarryPageNumbers() {
        val page1 = "Kickoff is Friday at 18:00 in the Main Hall. ".repeat(30)
        val page2 = "Submit your project on the portal before Sunday 09:00. ".repeat(30)
        val chunks = Chunker.chunkPages(listOf(page1, page2), targetChars = 400)
        assertTrue(chunks.size > 4)
        assertEquals((0 until chunks.size).toList(), chunks.map { it.ord })
        assertTrue(chunks.all { it.text.isNotBlank() && it.text.length <= 400 })
        assertEquals(1, chunks.first().page)
        assertEquals(2, chunks.last().page)
        assertTrue(chunks.any { it.page == 1 && it.text.contains("Kickoff") })
        assertTrue(chunks.any { it.page == 2 && it.text.contains("portal") })
        // Oversized paragraphs are split on sentence boundaries, never mid-sentence.
        assertTrue(chunks.all { it.text.startsWith("Kickoff") || it.text.startsWith("Submit") })
        assertTrue(chunks.all { it.text.endsWith(".") || it.text.endsWith(":") || it.text.endsWith("?") })
    }

    @Test
    fun paragraphsStayFocusedAndHeadingsGlueToTheirBody() {
        val page = listOf(
            "Check-in and team formation deadline: Friday at 19:30. Teams must register on the portal.",
            "Submission portal closes: Sunday at 09:00 sharp. Late uploads are not accepted.",
            "5. WHAT YOU MUST SUBMIT",
            "The Team Lead must submit all five items on the portal before Sunday 09:00.",
            "9. SUPPORT AND CONTACTS",
            "The help desk is next to Aurora Hall and is staffed all night. Bring your student ID to borrow hardware kits from the desk.",
        ).joinToString("\n\n")
        val chunks = Chunker.chunkPages(listOf(page), targetChars = 420)
        // The two deadline paragraphs must never land in the same chunk.
        val checkIn = chunks.single { it.text.contains("Check-in and team formation deadline") }
        val closes = chunks.single { it.text.contains("Submission portal closes") }
        assertEquals(false, checkIn.text.contains("Submission portal closes"))
        assertEquals(false, closes.text.contains("Check-in"))
        // Numbered headings are attached to the paragraph that follows them.
        val submit = chunks.single { it.text.contains("WHAT YOU MUST SUBMIT") }
        assertTrue(submit.text.contains("The Team Lead must submit all five items"))
        // A second numbered heading also rides with its body paragraph.
        val support = chunks.single { it.text.contains("9. SUPPORT AND CONTACTS") }
        assertTrue(support.text.contains("The help desk is next to Aurora Hall"))
        assertEquals(4, chunks.size)
        assertEquals((0 until chunks.size).toList(), chunks.map { it.ord })
    }

    @Test
    fun shortPagesBecomeASingleChunk() {
        val chunks = Chunker.chunkPages(listOf("Short page one.", "Short page two."))
        assertEquals(2, chunks.size)
        assertEquals(1, chunks[0].page)
        assertEquals(2, chunks[1].page)
    }

    @Test
    fun retrieverRanksTheRelevantChunkFirst() {
        val chunks = listOf(
            TextChunk(1, 0, "Teams may have up to four members. Solo hackers are welcome too."),
            TextChunk(2, 1, "The submission portal closes on Sunday at 09:00 sharp. Late uploads are not accepted."),
            TextChunk(3, 2, "Judging looks at originality, technical difficulty, polish and the live demo."),
            TextChunk(4, 3, "Breakfast burritos and coffee are served in the atrium from 08:00."),
        )
        val ranked = Retriever.rank("When does the submission portal close?", chunks, topK = 2, maxChars = 500)
        assertTrue(ranked.isNotEmpty())
        assertEquals(2, ranked.first().chunk.page)
        assertTrue(ranked.first().score > 0.0)
        assertTrue(ranked.size <= 2)
    }

    @Test
    fun retrieverRespectsContextCharBudget() {
        val chunks = (1..6).map { i ->
            TextChunk(i, i - 1, "Deadline rule number $i: the submission deadline is strict and late entries are rejected. ".repeat(3))
        }
        val ranked = Retriever.rank("submission deadline rules", chunks, topK = 5, maxChars = 500)
        assertTrue(ranked.isNotEmpty())
        // First chunk is always included even if oversized; the rest must fit the budget.
        val extra = ranked.drop(1).sumOf { it.chunk.text.length }
        assertTrue(extra <= 500)
    }

    @Test
    fun retrieverHandlesEmptyOrStopwordOnlyQueries() {
        assertTrue(Retriever.rank("deadline", emptyList()).isEmpty())
        val chunks = listOf(TextChunk(1, 0, "Alpha"), TextChunk(2, 1, "Beta"), TextChunk(3, 2, "Gamma"))
        val ranked = Retriever.rank("what is the of and", chunks, topK = 2)
        assertEquals(listOf(1, 2), ranked.map { it.chunk.page })
    }
}

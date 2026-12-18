package com.letscode.buddy

import com.letscode.buddy.ai.Prompting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PromptingTest {

    @Test
    fun userPromptIsPlainTextWithInstructionsContextHistoryAndQuestion() {
        val prompt = Prompting.userPrompt(
            instructions = "Answer from the handbook excerpts.",
            context = "HANDBOOK EXCERPTS:\n[p.2] The portal closes Sunday at 09:00.",
            history = listOf("user" to "Hi", "assistant" to "Hello!", "user" to "Thanks", "assistant" to "Anytime."),
            question = "When does the portal close?",
        )
        // The .task bundle applies Qwen's ChatML affixes itself; we must not embed role tokens.
        assertFalse(prompt.contains("<|im_start|>"))
        assertFalse(prompt.contains("<|im_end|>"))
        assertFalse(prompt.contains("<|im_start|>system"))
        val order = listOf(
            "Answer from the handbook excerpts.",
            "HANDBOOK EXCERPTS:",
            "[p.2] The portal closes Sunday at 09:00.",
            "Recent conversation:",
            "User: Thanks",
            "Buddy: Anytime.",
            "Question: When does the portal close?",
        ).map { prompt.indexOf(it) }
        assertTrue("missing pieces: $order in\n$prompt", order.all { it >= 0 })
        assertEquals(order.sorted(), order)
        // Only the last two turns of history are kept.
        assertFalse(prompt.contains("User: Hi"))
        assertFalse(prompt.contains("Buddy: Hello!"))
    }

    @Test
    fun userPromptWithoutContextOrHistoryIsInstructionsThenQuestion() {
        val prompt = Prompting.userPrompt(
            instructions = "Speak briefly.",
            question = "Situation: kickoff just started.",
        )
        assertEquals("Speak briefly.\n\nSituation: kickoff just started.", prompt)
        assertFalse(prompt.contains("Question:"))
    }

    @Test
    fun cleanOutputStripsSpecialTokensAndStopMarkers() {
        assertEquals("The deadline is Sunday.", Prompting.cleanOutput("The deadline is Sunday.<|im_end|>\n<|im_start|>user"))
        assertEquals("Hello there", Prompting.cleanOutput("  Hello there<|endoftext|>"))
        assertEquals("answer", Prompting.cleanOutput("assistant\nanswer"))
        assertEquals("answer", Prompting.cleanOutput("assistant: answer"))
        assertEquals("partial", Prompting.cleanOutput("partial<|im_en"))
        assertEquals("", Prompting.cleanOutput("<|im_end|>"))
        // Literal escaped newlines from the model become real line breaks.
        assertEquals("First line.\nSecond line.", Prompting.cleanOutput("First line.\\nSecond line."))
    }

    @Test
    fun citationsAreParsedInAllSupportedFormats() {
        val text = "Kickoff is Friday [p.3]. Teams are up to four (p. 7). See page 9 for prizes, and [p.3] again."
        assertEquals(listOf(3, 7, 9), Prompting.citationsIn(text))
        assertTrue(Prompting.citationsIn("No citations here.").isEmpty())
        assertEquals(listOf(12), Prompting.citationsIn("Deadline [page 12]"))
    }

    @Test
    fun stripForSpeechRemovesMarkupAndCitations() {
        val raw = "**Deadline:** Sunday at 09:00 [p.2].\n- Submit the README and demo video.\n- Push your code. [see docs](https://example.com)"
        val spoken = Prompting.stripForSpeech(raw)
        assertFalse(spoken.contains("*"))
        assertFalse(spoken.contains("[p.2]"))
        assertFalse(spoken.contains("#"))
        assertTrue(spoken.contains("Deadline: Sunday at 09:00 ."))
        assertTrue(spoken.contains("Submit the README and demo video."))
        assertTrue(spoken.contains("see docs"))
        assertFalse(spoken.contains("\n"))
    }

    @Test
    fun stripForSpeechRemovesHtmlTags() {
        val spoken = Prompting.stripForSpeech("HTML uses <p>Hello World!</p> for a paragraph. [p.3]")
        assertFalse(spoken.contains("<"))
        assertFalse(spoken.contains(">"))
        assertFalse(spoken.contains("[p.3]"))
        assertTrue(spoken.contains("Hello World!"))
    }

    @Test
    fun extractTasksParsesPipeFormatAndSanitises() {
        val raw = """
            Here are the action items:
            - Register your team | Friday 19:00 | Up to four members
            * Check in at the Main Hall | Friday 18:00 | Bring your student ID
            3. Submit project | Sunday 09:00 | README, demo video, repo on the portal
            TASK | Push code to GitHub | Sunday 08:30 | public repo with a README
            Submit project | duplicate should be ignored | x
            Not a task line without pipes
            TASK | anytime | placeholder header only
            Todo: this is not a pipe line
            | missing title | detail
        """.trimIndent()
        val tasks = Prompting.extractTasks(raw)
        assertEquals(4, tasks.size)
        assertEquals("Register your team", tasks[0].title)
        assertEquals("Friday 19:00", tasks[0].whenText)
        assertEquals("Up to four members", tasks[0].detail)
        assertEquals("Check in at the Main Hall", tasks[1].title)
        assertEquals("Friday 18:00", tasks[1].whenText)
        assertEquals("Submit project", tasks[2].title)
        assertTrue(tasks.any { it.detail == "README, demo video, repo on the portal" })
        assertEquals("Push code to GitHub", tasks[3].title)
        assertEquals("Sunday 08:30", tasks[3].whenText)
        assertEquals("public repo with a README", tasks[3].detail)
    }

    @Test
    fun extractTasksReturnsEmptyForGarbage() {
        assertTrue(Prompting.extractTasks("Sorry, I cannot help with that.").isEmpty())
        assertTrue(Prompting.extractTasks("").isEmpty())
    }

    @Test
    fun looseParserHandlesNumberedAndBulletedLists() {
        val raw = "Here is your plan:\n1. Register your team by Friday 19:30\n2. Push the code to a public repo\n- Upload the demo video before Sunday 09:00\n* Go\n7. Submission portal closes: Sunday at 09:00\n3. register your team by Friday 19:30"
        val tasks = Prompting.extractTasksLoose(raw)
        assertEquals(4, tasks.size)
        assertEquals("Register your team by Friday 19:30", tasks[0].title)
        assertEquals("Friday 19:30", tasks[0].whenText)
        assertEquals("Push the code to a public repo", tasks[1].title)
        assertEquals("", tasks[1].whenText)
        assertEquals("Upload the demo video before Sunday 09:00", tasks[2].title)
        assertEquals("Sunday 09:00", tasks[2].whenText)
        assertEquals("Submission portal closes", tasks[3].title)
        assertEquals("Sunday at 09:00", tasks[3].whenText)
        assertEquals("", tasks[3].detail)
    }
}

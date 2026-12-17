package com.letscode.buddy

import com.letscode.buddy.ai.TextGuard
import com.letscode.buddy.net.CloudClient
import com.letscode.buddy.net.prettyModelName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextGuardTest {

    @Test
    fun normalAnswersAreNotFlagged() {
        val answer = "The submission portal closes on Sunday at 09:00 (9:00 AM) sharp [p.1]. " +
            "Upload your repository, demo video and README before then. Late submissions are not judged."
        assertFalse(TextGuard.hasLoop(answer))
        assertEquals(answer, TextGuard.trim(answer))
    }

    @Test
    fun repeatedSentenceIsDetectedAndTrimmed() {
        val looped = "The portal closes on Sunday at nine in the morning. " +
            "The portal closes on Sunday at nine in the morning. " +
            "The portal closes on Sunday at nine in the morning."
        assertTrue(TextGuard.hasLoop(looped))
        assertEquals("The portal closes on Sunday at nine in the morning.", TextGuard.trim(looped))
    }

    @Test
    fun repeatedLinesAreDetectedAndTrimmed() {
        val looped = "Kickoff is Friday at 18:00.\nRegister your team by 19:30.\nRegister your team by 19:30.\nRegister your team by 19:30."
        assertTrue(TextGuard.hasLoop(looped))
        val trimmed = TextGuard.trim(looped)
        assertEquals("Kickoff is Friday at 18:00.\nRegister your team by 19:30.", trimmed)
        assertFalse(TextGuard.hasLoop(trimmed))
    }

    @Test
    fun repeatedPhraseWithoutPunctuationIsCut() {
        val looped = "Bring a laptop and charger to the venue " + "and remember to bring your student ID card ".repeat(3)
        assertTrue(TextGuard.hasLoop(looped))
        val trimmed = TextGuard.trim(looped)
        assertTrue(trimmed.length < looped.length)
        assertFalse(trimmed.contains("student ID card and remember to bring your student ID card"))
    }

    @Test
    fun longRepeatedBlockIsDetected() {
        val block = "every team must submit the readme the demo video and the repository link before the portal closes"
        assertTrue(TextGuard.hasLoop("$block $block $block"))
    }

    @Test
    fun cloudModelNamesAreFriendly() {
        assertEquals("Llama 3.3 70B", prettyModelName("@cf/meta/llama-3.3-70b-instruct-fp8-fast"))
        assertEquals("Mistral Small 3.1 24B", prettyModelName("@cf/mistralai/mistral-small-3.1-24b-instruct"))
        assertEquals("Llama 4 Scout 17B", prettyModelName("@cf/meta/llama-4-scout-17b-16e-instruct"))
        assertEquals("Gemma-family SEA-LION 27B", prettyModelName("@cf/aisingapore/gemma-sea-lion-v4-27b-it"))
        assertEquals("Gemma 3 12B", prettyModelName("@cf/google/gemma-3-12b-it"))
        assertEquals("Deepgram Aura", prettyModelName("@cf/deepgram/aura-1"))
    }

    @Test
    fun workerUrlAndPairCodeAreNormalised() {
        val client = CloudClient()
        assertEquals("https://letscode-buddy.foo.workers.dev", client.normalizeBase(" letscode-buddy.foo.workers.dev/ "))
        assertEquals("https://letscode-buddy.foo.workers.dev", client.normalizeBase("https://letscode-buddy.foo.workers.dev/"))
        assertEquals("http://localhost:8787", client.normalizeBase("http://localhost:8787"))
        assertEquals("", client.normalizeBase("   "))
        assertEquals("ARI7K2", client.normalizeCode(" ari-7k2 "))
        assertEquals("CNUZ8Y", client.normalizeCode("CNU-Z8Y"))
        assertTrue(client.validCode("ARI7K2"))
        assertTrue(client.validCode("ARI-7K2"))
        assertFalse(client.validCode("AB"))
        assertFalse(client.validCode("bad code!"))
    }
}

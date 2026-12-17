package com.letscode.buddy

import com.letscode.buddy.ai.BuddyModels
import com.letscode.buddy.ai.ModelFormat
import com.letscode.buddy.core.ModelIds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelCatalogTest {

    @Test
    fun defaultModelIsGemma4E2BOnLiteRtLm() {
        val smart = BuddyModels.SMART
        assertEquals(ModelIds.GEMMA_4_E2B, smart.id)
        assertEquals("Gemma 4 E2B Instruct", smart.name)
        assertEquals(ModelFormat.LITERT_LM, smart.format)
        assertTrue(smart.fileName.endsWith(".litertlm"))
        assertTrue(smart.url.endsWith("/gemma-4-E2B-it.litertlm"))
        assertEquals(2_481_831_936L, smart.expectedBytes)
        assertEquals(2.5, smart.sizeLabel.removeSuffix(" GB").toDouble(), 0.001)
        assertEquals(smart, BuddyModels.byId(null))
        assertEquals(smart, BuddyModels.byId(smart.id))
    }

    @Test
    fun retiredModelsFallBackToTheSmartDefault() {
        // Installs that still have the old 1.5B id saved transparently switch to Gemma 4 E2B.
        assertEquals(BuddyModels.SMART, BuddyModels.byId("qwen1.5b"))
        assertTrue(BuddyModels.ALL.none { it.id == "qwen1.5b" })
    }

    @Test
    fun liteModelStaysOnMediaPipeAsASmallFallback() {
        val lite = BuddyModels.LITE
        assertEquals(ModelIds.QWEN_0_5B, lite.id)
        assertEquals(ModelFormat.MEDIAPIPE_TASK, lite.format)
        assertTrue(lite.fileName.endsWith(".task"))
        assertTrue(lite.expectedBytes < BuddyModels.SMART.expectedBytes)
        assertEquals(listOf(BuddyModels.SMART, BuddyModels.LITE), BuddyModels.ALL)
        assertEquals(setOf("gemma4e2b", "qwen0.5b"), BuddyModels.ALL.map { it.id }.toSet())
    }
}

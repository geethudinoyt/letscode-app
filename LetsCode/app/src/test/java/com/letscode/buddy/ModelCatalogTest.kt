package com.letscode.buddy

import com.letscode.buddy.ai.BuddyModels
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
        assertTrue(smart.fileName.endsWith(".litertlm"))
        assertTrue(smart.url.endsWith("/gemma-4-E2B-it.litertlm"))
        assertEquals(2_481_831_936L, smart.expectedBytes)
        assertEquals(2.5, smart.sizeLabel.removeSuffix(" GB").toDouble(), 0.001)
        assertEquals(smart, BuddyModels.byId(null))
        assertEquals(smart, BuddyModels.byId(smart.id))
    }

    @Test
    fun retiredModelsFallBackToTheSmartDefault() {
        // Installs that still have an old Qwen id saved transparently switch to Gemma 4 E2B.
        assertEquals(BuddyModels.SMART, BuddyModels.byId("qwen1.5b"))
        assertEquals(BuddyModels.SMART, BuddyModels.byId("qwen0.5b"))
        assertTrue(BuddyModels.ALL.none { it.id.startsWith("qwen") })
    }

    @Test
    fun coreShipsOneOptionalModelOnly() {
        // The lightweight core APK bundles no model weights; Gemma 4 E2B is the single
        // optional download, and the catalog no longer carries a second MediaPipe model.
        assertEquals(listOf(BuddyModels.SMART), BuddyModels.ALL)
        assertEquals(setOf("gemma4e2b"), BuddyModels.ALL.map { it.id }.toSet())
    }
}

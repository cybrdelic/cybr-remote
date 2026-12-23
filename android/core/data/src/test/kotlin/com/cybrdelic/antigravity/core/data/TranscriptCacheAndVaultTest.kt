package com.cybrdelic.antigravity.core.data

import com.cybrdelic.antigravity.core.model.TimelineItem
import com.cybrdelic.antigravity.core.model.TranscriptPayload
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TranscriptCacheAndVaultTest {
    @get:Rule
    val tmpFolder = TemporaryFolder()

    @Test
    fun `transcript cache stores atomically to disk and survives cold restart`() = runTest {
        val dir = tmpFolder.newFolder("tr_cache")
        val cache1 = TranscriptCache(cacheDir = dir)
        val payload = TranscriptPayload(
            derivedState = "idle",
            items = listOf(
                TimelineItem(id = "u1", kind = "user", text = "Hello"),
                TimelineItem(id = "a1", kind = "assistant", text = "Hi there"),
            ),
        )
        cache1.put("conv:abc/123", payload)
        assertNotNull(cache1.getMemory("conv:abc/123"))

        // Simulate cold process restart with fresh cache instance on same dir
        val cache2 = TranscriptCache(cacheDir = dir)
        assertNull(cache2.getMemory("conv:abc/123"))
        val restored = cache2.getOrLoadDisk("conv:abc/123")
        assertNotNull(restored)
        assertEquals(2, restored!!.items.size)
        assertEquals("Hi there", restored.items[1].text)
        // Warmed back into memory
        assertNotNull(cache2.getMemory("conv:abc/123"))
    }

    @Test
    fun `user preferences resolve provider specific defaults and yolo summary`() {
        val prefs = UserPreferences(
            geminiModel = "gemini-4-neon-high",
            codexModel = "gpt-5.3-codex",
            claudeModel = "claude-sonnet-4-5",
            geminiApproval = "yolo",
            codexApproval = "yolo",
            claudeApproval = "yolo",
        )
        assertEquals("gpt-5.3-codex", prefs.modelFor("codex"))
        assertEquals("claude-sonnet-4-5", prefs.modelFor("claude-code"))
        assertEquals("gemini-4-neon-high", prefs.modelFor("gemini"))
        assertTrue(prefs.allYolo)
    }
}

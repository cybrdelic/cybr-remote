package com.cybrdelic.antigravity.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelAndFormattersTest {

    @Test
    fun `conversation status properties prioritize waiting and stopping over running`() {
        val waiting = ConversationItem(
            id = "c1",
            derivedState = "waiting_permission",
            isWorking = true,
            pendingPermissionCount = 1,
            statusDetail = "Allow shell command?",
        )
        assertTrue(waiting.isWaiting)
        assertFalse(waiting.isRunning)
        assertEquals("Allow shell command?", waiting.displayPreview())

        val running = ConversationItem(
            id = "c2",
            derivedState = "running",
            isWorking = true,
            currentFocus = "Running tests",
        )
        assertTrue(running.isRunning)
        assertFalse(running.isWaiting)
        assertEquals("Running tests", running.displayPreview())

        val stopped = ConversationItem(id = "c3", derivedState = "stopped", stoppedMidTurn = true)
        assertTrue(stopped.isStopped)
        assertFalse(stopped.isRunning)
    }

    @Test
    fun `quota percent normalization preserves zero and bounds extremes`() {
        assertEquals(0.0, Formatters.normalizeQuotaPercent(0.0, isFractionScale = true)!!, 0.001)
        assertEquals(50.0, Formatters.normalizeQuotaPercent(0.5, isFractionScale = true)!!, 0.001)
        assertEquals(0.5, Formatters.normalizeQuotaPercent(0.5, isFractionScale = false)!!, 0.001)
        assertEquals(100.0, Formatters.normalizeQuotaPercent(140.0, isFractionScale = false)!!, 0.001)
        assertNull(Formatters.normalizeQuotaPercent(-1.0))
        assertNull(Formatters.normalizeQuotaPercent(Double.NaN))
    }

    @Test
    fun `wire parser decodes nested bridge conversation feed and SSE events`() {
        val raw = """
            {
              "feedStatus": "ready",
              "conversations": [{
                "id": "codex:thr_1",
                "provider": "codex",
                "providerLabel": "Codex",
                "annotations": {"title": "Refactor Core", "pinned": true, "approvalMode": "yolo"},
                "state": {"runState": "RUN_STATE_RUNNING", "updateTime": "2026-12-22T20:00:00Z"},
                "metadata": {"projectId": "CybrRemote", "cwd": "/repo"},
                "telemetry": {"derivedState": "running", "currentFocus": "Compiling Kotlin", "isWorking": true, "contextPct": 42.5},
                "queuedCount": 2
              }]
            }
        """.trimIndent()
        val feed = BridgeJson.parseFeedResponse(raw)
        assertEquals("ready", feed.feedStatus)
        assertEquals(1, feed.conversations.size)
        val c = feed.conversations.first()
        assertEquals("Refactor Core", c.displayTitle())
        assertTrue(c.isCodex)
        assertTrue(c.pinned)
        assertTrue(c.isRunning)
        assertEquals(2, c.queuedCount)
        assertEquals(42.5, c.contextPct, 0.01)

        val ev = BridgeJson.parseSseEvent("text_delta", """{"convId":"codex:thr_1","delta":"hello"}""")
        assertEquals(BridgeEvent.TextDelta("codex:thr_1", "hello"), ev)
    }

    @Test
    fun `model compatibility and approval normalization work across all providers`() {
        assertTrue(Formatters.isModelCompatibleWithProvider("gpt-5.3-codex", "codex"))
        assertFalse(Formatters.isModelCompatibleWithProvider("gemini-4-neon-high", "codex"))
        assertTrue(Formatters.isModelCompatibleWithProvider("claude-sonnet-4-5", "claude"))
        assertEquals("yolo", Formatters.normalizeApprovalMode("bypassPermissions"))
        assertEquals("auto", Formatters.normalizeApprovalMode("acceptEdits"))
        assertEquals("plan", Formatters.normalizeApprovalMode("read-only"))
        assertEquals("ask", Formatters.normalizeApprovalMode("unknown"))
    }
}

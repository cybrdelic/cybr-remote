package com.cybrdelic.antigravity.feature.chat

import com.cybrdelic.antigravity.core.model.ConversationItem
import com.cybrdelic.antigravity.core.model.PendingPermission
import com.cybrdelic.antigravity.core.model.TimelineItem
import com.cybrdelic.antigravity.core.model.TranscriptPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatReducerTest {

    @Test
    fun `optimistic send appends immediately and reconciles cleanly when server echoes`() {
        val initial = ChatUiState(convId = "c1", draftText = "Run unit tests")
        val afterSend = ChatReducer.appendOptimisticUserMessage(
            state = initial,
            prompt = "Run unit tests",
            attachments = emptyList(),
            optimisticId = "opt_1",
            nowIso = "2026-12-23T00:00:00Z",
        )
        assertEquals(1, afterSend.items.size)
        assertTrue(afterSend.items.first().optimistic)
        assertEquals("", afterSend.draftText)
        assertTrue(afterSend.isWorking)

        // Server echoes the user turn + starts assistant response
        val synced = ChatReducer.applyTranscript(
            state = afterSend,
            payload = TranscriptPayload(
                items = listOf(
                    TimelineItem(id = "u1", kind = "user", text = "Run unit tests"),
                    TimelineItem(id = "a1", kind = "assistant", text = "Running tests now.", isLive = true),
                ),
                isWorking = true,
                activeSinceMs = 1_000L,
            ),
            nowMs = 16_000L,
        )
        assertEquals(2, synced.items.size)
        assertFalse(synced.items.any { it.optimistic })
        assertEquals(15, synced.elapsedSec)
        assertEquals("Working 15s", synced.canonicalStatusText)
    }

    @Test
    fun `send failure rolls back optimistic turn and restores draft`() {
        val att = listOf(ComposerAttachment("/tmp/a.png", "a.png", 1024))
        val sent = ChatReducer.appendOptimisticUserMessage(
            ChatUiState(convId = "c1", draftText = "Check this", attachments = att),
            prompt = "Check this",
            attachments = att,
            optimisticId = "opt_fail",
        )
        val rolledBack = ChatReducer.rollbackOptimisticMessage(
            state = sent,
            optimisticId = "opt_fail",
            restorePrompt = "Check this",
            restoreAttachments = att,
            errorMessage = "Bridge unreachable",
        )
        assertTrue(rolledBack.items.isEmpty())
        assertEquals("Check this", rolledBack.draftText)
        assertEquals(1, rolledBack.attachments.size)
        assertEquals("Bridge unreachable", rolledBack.error)
    }

    @Test
    fun `streaming text deltas accumulate and clear when turn completes`() {
        var s = ChatUiState(convId = "c1")
        s = ChatReducer.applyTextDelta(s, "Hello ")
        s = ChatReducer.applyTextDelta(s, "world")
        assertEquals("Hello world", s.streamingText)
        assertTrue(s.isWorking)

        s = ChatReducer.applyTranscript(
            state = s,
            payload = TranscriptPayload(
                items = listOf(TimelineItem(id = "a1", kind = "assistant", text = "Hello world")),
                isWorking = false,
            ),
        )
        assertEquals("", s.streamingText)
        assertFalse(s.isWorking)
    }

    @Test
    fun `prepend older deduplicates existing timeline ids`() {
        val current = ChatUiState(
            convId = "c1",
            items = listOf(
                TimelineItem(id = "t2", kind = "user", text = "Second"),
                TimelineItem(id = "t3", kind = "assistant", text = "Reply"),
            ),
        )
        val merged = ChatReducer.applyTranscript(
            state = current,
            payload = TranscriptPayload(
                items = listOf(
                    TimelineItem(id = "t1", kind = "user", text = "First"),
                    TimelineItem(id = "t2", kind = "user", text = "Second"),
                ),
                hasMoreOlder = false,
            ),
            prependOlder = true,
        )
        assertEquals(listOf("t1", "t2", "t3"), merged.items.map { it.id })
    }

    @Test
    fun `canonical status prioritizes pending permission over working`() {
        val state = ChatUiState(
            convId = "c1",
            isWorking = true,
            elapsedSec = 42,
            pendingPermissions = listOf(PendingPermission(requestId = "r1", title = "Run shell")),
            conversation = ConversationItem(id = "c1", activeModel = "gemini-4-neon-high"),
        )
        assertEquals("Needs input", state.canonicalStatusText)
    }
}

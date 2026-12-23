package com.cybrdelic.antigravity.feature.home

import com.cybrdelic.antigravity.core.model.ConversationItem
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeReducerTest {

    @Test
    fun `links child conversations under parent and boosts waiting and running items`() {
        val parent = ConversationItem(
            id = "p1",
            title = "Orchestrator",
            updateTime = "2026-12-22T18:00:00Z",
        )
        val child = ConversationItem(
            id = "c1",
            title = "Worker",
            parentConversationId = "p1",
            derivedState = "running",
            isWorking = true,
            updateTime = "2026-12-22T19:00:00Z",
        )
        val waiting = ConversationItem(
            id = "w1",
            title = "Needs Approval",
            derivedState = "waiting_permission",
            pendingPermissionCount = 1,
            updateTime = "2026-12-22T17:00:00Z",
        )

        val rows = HomeReducer.projectRows(
            conversations = listOf(parent, child, waiting),
            filter = HomeFilter.ALL,
            query = "",
            sortByRecent = false,
        )
        assertEquals(2, rows.size)
        assertEquals("w1", rows[0].conversation.id)
        assertEquals("p1", rows[1].conversation.id)
        assertEquals(1, rows[1].childConversations.size)
        assertEquals(1, rows[1].liveChildCount)

        val recentRows = HomeReducer.projectRows(
            conversations = listOf(parent, child, waiting),
            filter = HomeFilter.ALL,
            query = "",
            sortByRecent = true,
        )
        assertEquals("p1", recentRows[0].conversation.id)
        assertEquals("w1", recentRows[1].conversation.id)
    }

    @Test
    fun `filters archived and running cleanly`() {
        val list = listOf(
            ConversationItem(id = "a", derivedState = "running", isWorking = true),
            ConversationItem(id = "b", archived = true),
            ConversationItem(id = "c", pinned = true),
        )
        val counts = HomeReducer.computeCounts(list)
        assertEquals(1, counts.running)
        assertEquals(1, counts.pinned)
        assertEquals(1, counts.archived)

        assertEquals(listOf("b"), HomeReducer.projectRows(list, HomeFilter.ARCHIVED, "", false).map { it.conversation.id })
        assertEquals(listOf("a"), HomeReducer.projectRows(list, HomeFilter.RUNNING, "", false).map { it.conversation.id })
    }
}

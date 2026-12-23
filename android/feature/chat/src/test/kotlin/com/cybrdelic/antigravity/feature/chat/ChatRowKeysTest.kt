package com.cybrdelic.antigravity.feature.chat

import com.cybrdelic.antigravity.core.model.PendingPermission
import com.cybrdelic.antigravity.core.model.TimelineItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatRowKeysTest {
    @Test
    fun `repeated blank IDs and provider IDs keep every row uniquely keyed`() {
        val repeat = TimelineItem(kind = "user", text = "Continue")
        val rows = listOf(repeat, repeat, TimelineItem(id = "shared", text = "first"),
            TimelineItem(id = "shared", text = "second"),
            TimelineItem(text = "Aa"), TimelineItem(text = "BB"),
            TimelineItem(id = "load_older"))
        val keyed = timelineRows(rows)
        assertEquals(rows, keyed.map { it.second })
        assertEquals(rows.size, keyed.map { it.first }.toSet().size)
        assertEquals(keyed, timelineRows(rows))
        assertEquals(keyed, timelineRows(rows + repeat).take(rows.size))
        assertTrue(keyed.none { it.first == "load_older" })
    }

    @Test
    fun `permission keys cannot collide with timeline or each other`() {
        val permissions = listOf(PendingPermission(), PendingPermission(),
            PendingPermission(requestId = "same"), PendingPermission(requestId = "same"))
        val keys = permissionRows(permissions).map { it.first } +
            timelineRows(listOf(TimelineItem(id = "same"))).map { it.first }
        assertEquals(keys.size, keys.toSet().size)
    }
}

package com.cybrdelic.antigravity.feature.chat

import com.cybrdelic.antigravity.core.model.PendingPermission
import com.cybrdelic.antigravity.core.model.TimelineItem

// Provider IDs can be blank or repeated. Keep every row and assign a distinct
// UI-only identity; never use message content hashes alone as LazyColumn keys.
private fun <T> keyedRows(
    items: List<T>,
    namespace: String,
    identity: (T) -> String,
): List<Pair<String, T>> {
    val occurrences = HashMap<String, Int>()
    return items.map { item ->
        val base = identity(item)
        val occurrence = occurrences.getOrDefault(base, 0)
        occurrences[base] = occurrence + 1
        "$namespace:$base:$occurrence" to item
    }
}

internal fun timelineRows(items: List<TimelineItem>) = keyedRows(items, "timeline") { item ->
    if (item.id.isNotBlank()) "id:${item.id}"
    else "fallback:${item.kind}:${item.timestamp}:${item.text.hashCode()}"
}

internal fun permissionRows(items: List<PendingPermission>) =
    keyedRows(items, "permission") { it.requestId }

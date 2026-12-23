package com.cybrdelic.antigravity.feature.home

import com.cybrdelic.antigravity.core.model.ConversationItem
import com.cybrdelic.antigravity.core.model.SubagentItem
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

enum class HomeFilter(val key: String, val label: String) {
    ALL("all", "All"),
    RUNNING("running", "Running"),
    ATTENTION("attention", "Attention"),
    TODAY("today", "Today"),
    GEMINI("gemini", "Gemini"),
    CODEX("codex", "Codex"),
    CLAUDE("claude", "Claude"),
    PINNED("pinned", "Pinned"),
    STARRED("starred", "Starred"),
    STOPPED("stopped", "Stopped"),
    ARCHIVED("archived", "Archived"),
}

data class HomeFeedRow(
    val conversation: ConversationItem,
    val childConversations: List<ConversationItem> = emptyList(),
    val extraSubagents: List<SubagentItem> = emptyList(),
) {
    val liveChildCount: Int
        get() = childConversations.count { it.isRunning } +
            extraSubagents.count { it.derivedState.equals("running", true) }

    val waitingChildCount: Int
        get() = childConversations.count { it.isWaiting }

    val totalChildCount: Int
        get() = childConversations.size + extraSubagents.size
}

data class HomeFilterCounts(
    val running: Int = 0,
    val attention: Int = 0,
    val today: Int = 0,
    val pinned: Int = 0,
    val starred: Int = 0,
    val stopped: Int = 0,
    val archived: Int = 0,
)

data class HomeUiState(
    val rows: List<HomeFeedRow> = emptyList(),
    val counts: HomeFilterCounts = HomeFilterCounts(),
    val filter: HomeFilter = HomeFilter.ALL,
    val searchQuery: String = "",
    val searchVisible: Boolean = false,
    val expandedParentIds: Set<String> = emptySet(),
    val selectedIds: Set<String> = emptySet(),
    val isRefreshing: Boolean = false,
    val routeLabel: String = "Offline",
    val latencyMs: Long = -1L,
    val error: String? = null,
    val warnings: List<String> = emptyList(),
    val sortByRecent: Boolean = false,
    val groupByProject: Boolean = false,
) {
    val inSelectionMode: Boolean get() = selectedIds.isNotEmpty()
}

/** Pure, deterministic feed projection & sorting logic (100% JVM unit testable). */
object HomeReducer {

    fun computeCounts(
        conversations: List<ConversationItem>,
        today: LocalDate = LocalDate.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): HomeFilterCounts {
        var running = 0
        var attention = 0
        var todayCount = 0
        var pinned = 0
        var starred = 0
        var stopped = 0
        var archived = 0
        for (c in conversations) {
            if (c.archived) {
                archived++
                continue
            }
            if (c.isRunning) running++
            if (c.isWaiting) attention++
            if (c.pinned) pinned++
            if (c.starred) starred++
            if (c.isStopped) stopped++
            if (isToday(c.updateTime, today, zone)) todayCount++
        }
        return HomeFilterCounts(running, attention, todayCount, pinned, starred, stopped, archived)
    }

    fun projectRows(
        conversations: List<ConversationItem>,
        filter: HomeFilter,
        query: String,
        sortByRecent: Boolean,
        today: LocalDate = LocalDate.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<HomeFeedRow> {
        val byId = conversations.associateBy { it.id }
        val childrenByParent = LinkedHashMap<String, MutableList<ConversationItem>>()
        val linkedChildIds = HashSet<String>()

        for (c in conversations) {
            val pid = c.parentConversationId
            if (pid.isNotEmpty() && pid != c.id && byId.containsKey(pid)) {
                childrenByParent.getOrPut(pid) { mutableListOf() }.add(c)
                linkedChildIds.add(c.id)
            }
        }

        val q = query.trim().lowercase()
        val topLevel = conversations.filter { c ->
            if (linkedChildIds.contains(c.id) && q.isEmpty() && filter != HomeFilter.ARCHIVED) {
                return@filter false
            }
            matchesFilter(c, filter, today, zone) && matchesQuery(c, q)
        }

        val comparator = Comparator<ConversationItem> { a, b ->
            if (!sortByRecent && filter != HomeFilter.ARCHIVED) {
                val prioDiff = priorityRank(b) - priorityRank(a)
                if (prioDiff != 0) return@Comparator prioDiff
            }
            compareIsoDesc(a.updateTime, b.updateTime)
        }

        return topLevel.sortedWith(comparator).map { parent ->
            val kids = childrenByParent[parent.id].orEmpty().sortedWith { a, b ->
                compareIsoDesc(a.updateTime, b.updateTime)
            }
            val kidIds = kids.map { it.id }.toSet()
            val extraSubs = parent.subagents.filter { it.id.isNotEmpty() && !kidIds.contains(it.id) }
            HomeFeedRow(parent, kids, extraSubs)
        }
    }

    private fun priorityRank(c: ConversationItem): Int = when {
        c.isWaiting -> 4
        c.isRunning -> 3
        c.pinned -> 2
        c.starred -> 1
        else -> 0
    }

    private fun matchesFilter(
        c: ConversationItem,
        filter: HomeFilter,
        today: LocalDate,
        zone: ZoneId,
    ): Boolean = when (filter) {
        HomeFilter.ARCHIVED -> c.archived
        HomeFilter.ALL -> !c.archived
        HomeFilter.RUNNING -> !c.archived && c.isRunning
        HomeFilter.ATTENTION -> !c.archived && c.isWaiting
        HomeFilter.TODAY -> !c.archived && isToday(c.updateTime, today, zone)
        HomeFilter.GEMINI -> !c.archived && !c.isCodex && !c.isClaude
        HomeFilter.CODEX -> !c.archived && c.isCodex
        HomeFilter.CLAUDE -> !c.archived && c.isClaude
        HomeFilter.PINNED -> !c.archived && c.pinned
        HomeFilter.STARRED -> !c.archived && c.starred
        HomeFilter.STOPPED -> !c.archived && c.isStopped
    }

    fun timeBucketFor(
        c: ConversationItem,
        today: LocalDate = LocalDate.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        if (c.isWaiting) return "Needs Input"
        if (c.isRunning) return "Active"
        if (c.pinned) return "Pinned"
        val date = runCatching { Instant.parse(c.updateTime.trim()).atZone(zone).toLocalDate() }.getOrNull()
            ?: return "Earlier"
        return when {
            date == today -> "Today"
            date == today.minusDays(1) -> "Yesterday"
            !date.isBefore(today.minusDays(7)) -> "This Week"
            else -> "Earlier"
        }
    }

    fun projectLabelFor(c: ConversationItem): String {
        val raw = c.projectId.ifBlank { c.cwd }.trimEnd('/', '\\')
        if (raw.isEmpty()) return "General"
        return raw.substringAfterLast('\\').substringAfterLast('/').ifBlank { "General" }
    }

    private fun matchesQuery(c: ConversationItem, q: String): Boolean {
        if (q.isEmpty()) return true
        return c.displayTitle().lowercase().contains(q) ||
            c.displayPreview().lowercase().contains(q) ||
            c.projectId.lowercase().contains(q) ||
            c.provider.lowercase().contains(q)
    }

    private fun isToday(iso: String, today: LocalDate, zone: ZoneId): Boolean {
        if (iso.isBlank()) return false
        val inst = runCatching { Instant.parse(iso.trim()) }.getOrNull() ?: return false
        return inst.atZone(zone).toLocalDate() == today
    }

    private fun compareIsoDesc(a: String, b: String): Int {
        val ta = runCatching { Instant.parse(a.trim()).toEpochMilli() }.getOrDefault(0L)
        val tb = runCatching { Instant.parse(b.trim()).toEpochMilli() }.getOrDefault(0L)
        return tb.compareTo(ta)
    }
}

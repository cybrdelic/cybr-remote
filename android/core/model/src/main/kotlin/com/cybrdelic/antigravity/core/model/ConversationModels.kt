package com.cybrdelic.antigravity.core.model

import kotlinx.serialization.Serializable

/** Immutable conversation summary shown in the Home Feed and Thread Switcher. */
@Serializable
data class ConversationItem(
    val id: String = "",
    val title: String = "",
    val summary: String = "",
    val preview: String = "",
    val provider: String = "gemini",
    val providerLabel: String = "Gemini",
    val source: String = "",
    val projectId: String = "",
    val cwd: String = "",
    val runState: String = "",
    val derivedState: String = "idle",
    val statusLabel: String = "",
    val statusDetail: String = "",
    val currentFocus: String = "",
    val activeModel: String = "",
    val effort: String = "",
    val approvalMode: String = "",
    val createTime: String = "",
    val updateTime: String = "",
    val activeSinceMs: Long = 0L,
    val contextPct: Double = 0.0,
    val isWorking: Boolean = false,
    val stoppedMidTurn: Boolean = false,
    val pinned: Boolean = false,
    val starred: Boolean = false,
    val archived: Boolean = false,
    val readOnly: Boolean = false,
    val canRename: Boolean = true,
    val canArchive: Boolean = true,
    val canFork: Boolean = false,
    val canDelete: Boolean = false,
    val queuedCount: Int = 0,
    val pendingPermissionCount: Int = 0,
    val parentConversationId: String = "",
    val spawnedBy: String = "",
    val subagents: List<SubagentItem> = emptyList(),
) {
    val isCodex: Boolean get() = provider.equals("codex", ignoreCase = true) || id.startsWith("codex:")
    val isClaude: Boolean get() = provider.equals("claude", ignoreCase = true) || provider.equals("claude-code", ignoreCase = true) || id.startsWith("claude:")
    val isAcp: Boolean get() = source.equals("acp", ignoreCase = true) || id.startsWith("acp:")

    val isWaiting: Boolean
        get() = pendingPermissionCount > 0 ||
            derivedState.equals("waiting_input", ignoreCase = true) ||
            derivedState.equals("waiting_question", ignoreCase = true) ||
            derivedState.equals("waiting_permission", ignoreCase = true)

    val isStopping: Boolean get() = derivedState.equals("stopping", ignoreCase = true)

    val isRunning: Boolean
        get() = !isWaiting && !isStopping && !stoppedMidTurn &&
            (derivedState.equals("running", ignoreCase = true) ||
                (isWorking && derivedState.isEmpty()) ||
                (runState == "RUN_STATE_RUNNING" && derivedState.isEmpty()))

    val isStopped: Boolean
        get() = stoppedMidTurn || derivedState.equals("stopped", ignoreCase = true)

    fun displayTitle(): String {
        val t = title.trim()
        if (t.isNotEmpty()) return t
        val s = summary.trim()
        if (s.isNotEmpty()) return s
        val p = preview.trim()
        if (p.isNotEmpty()) return p.take(72)
        return "Untitled Conversation"
    }

    fun displayPreview(): String {
        if (isWaiting && statusDetail.isNotBlank()) return statusDetail.trim()
        if (isRunning && currentFocus.isNotBlank()) return currentFocus.trim()
        val p = preview.trim()
        if (p.isNotEmpty() && !p.equals(displayTitle(), ignoreCase = true)) return p
        val s = summary.trim()
        if (s.isNotEmpty() && !s.equals(displayTitle(), ignoreCase = true)) return s
        return ""
    }
}

@Serializable
data class ConversationFeedResponse(
    val conversations: List<ConversationItem> = emptyList(),
    val feedStatus: String = "ready",
    val providerHistoryErrors: List<String> = emptyList(),
    val nextPageToken: String = "",
    val codexCursor: String = "",
    val claudeCursor: String = "",
)

@Serializable
data class SubagentItem(
    val id: String = "",
    val role: String = "",
    val typeName: String = "",
    val provider: String = "",
    val model: String = "",
    val status: String = "",
    val derivedState: String = "idle",
    val activeTool: String = "",
    val focus: String = "",
    val promptPreview: String = "",
    val replySnippet: String = "",
    val updateTime: String = "",
    val startedMs: Long = 0L,
    val durationSec: Int = 0,
    val stepCount: Int = 0,
)

@Serializable
data class QueuedMessage(
    val id: String = "",
    val text: String = "",
    val mode: String = "send",
    val model: String = "",
    val effort: String = "",
    val approvalMode: String = "",
    val createdAt: String = "",
    val attempts: Int = 0,
    val lastError: String = "",
)

@Serializable
data class QueueState(
    val paused: Boolean = false,
    val items: List<QueuedMessage> = emptyList(),
    val version: Int = 0,
)

@Serializable
data class SearchHit(
    val conversation: ConversationItem,
    val matchSource: String = "",
    val matchSnippet: String = "",
)

@Serializable
data class BridgeHealth(
    val ok: Boolean = false,
    val authenticated: Boolean = false,
    val lsConnected: Boolean = false,
    val lsReachable: Boolean = false,
    val codexEnabled: Boolean = false,
    val claudeEnabled: Boolean = false,
    val agyInstalled: Boolean = false,
    val agyReady: Boolean = false,
    val claudeAuthMode: String = "",
    val codexRunningCount: Int = 0,
    val claudeRunningCount: Int = 0,
    val acpActiveCount: Int = 0,
    val uptimeSec: Long = 0L,
)

/** Strongly typed SSE event stream pushed from `/api/events`. */
sealed interface BridgeEvent {
    data class ConversationsDirty(val convId: String = "", val scope: String = "") : BridgeEvent
    data class TranscriptDirty(val convId: String) : BridgeEvent
    data class TextDelta(val convId: String, val delta: String) : BridgeEvent
    data class TurnCompleted(val convId: String, val title: String = "") : BridgeEvent
    data class PermissionRequest(val convId: String, val kind: String = "", val title: String = "") : BridgeEvent
    data class SettingsDirty(val scope: String = "") : BridgeEvent
    data class TerminalOutput(
        val sessionId: String,
        val chunk: String,
        val done: Boolean,
        val exitCode: Int?,
    ) : BridgeEvent
    data object Connected : BridgeEvent
    data class Disconnected(val reason: String) : BridgeEvent
}

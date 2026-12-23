package com.cybrdelic.antigravity.feature.chat

import com.cybrdelic.antigravity.core.model.ArtifactMeta
import com.cybrdelic.antigravity.core.model.BgTaskItem
import com.cybrdelic.antigravity.core.model.BtwResult
import com.cybrdelic.antigravity.core.model.ContextInfo
import com.cybrdelic.antigravity.core.model.ConversationItem
import com.cybrdelic.antigravity.core.model.FileChangeItem
import com.cybrdelic.antigravity.core.model.FileEntry
import com.cybrdelic.antigravity.core.model.Formatters
import com.cybrdelic.antigravity.core.model.FullStepDetail
import com.cybrdelic.antigravity.core.model.LinkItem
import com.cybrdelic.antigravity.core.model.MediaItem
import com.cybrdelic.antigravity.core.model.PendingPermission
import com.cybrdelic.antigravity.core.model.ProviderModelCatalog
import com.cybrdelic.antigravity.core.model.QueueState
import com.cybrdelic.antigravity.core.model.RevertPoint
import com.cybrdelic.antigravity.core.model.SlashCommandItem
import com.cybrdelic.antigravity.core.model.StepItem
import com.cybrdelic.antigravity.core.model.SubagentItem
import com.cybrdelic.antigravity.core.model.TimelineItem
import com.cybrdelic.antigravity.core.model.ToolCallItem
import com.cybrdelic.antigravity.core.model.TranscriptPayload
import com.cybrdelic.antigravity.core.model.WorkspaceInfo
import java.time.Instant

data class ComposerAttachment(
    val path: String,
    val name: String,
    val sizeBytes: Long = 0L,
)

sealed interface ChatModal {
    data object None : ChatModal
    data object Overview : ChatModal
    data object Manage : ChatModal
    data object ModelPicker : ChatModal
    data object Queue : ChatModal
    data object Subagents : ChatModal
    data object Btw : ChatModal
    data object Handoff : ChatModal
    data object TurnJumper : ChatModal
    data object ThreadSwitcher : ChatModal
    data class ToolInspector(val step: ToolCallItem, val fullDetail: FullStepDetail? = null, val loading: Boolean = false) : ChatModal
    data class LiveTaskLog(val taskId: String, val title: String, val content: String = "", val running: Boolean = true) : ChatModal
    data class SubagentDetail(val subagent: SubagentItem, val transcript: TranscriptPayload? = null, val loading: Boolean = true) : ChatModal
    data class ArtifactPreview(val artifact: ArtifactMeta, val content: String = "", val loading: Boolean = true) : ChatModal
}

data class ChatUiState(
    val convId: String = "",
    val isNewDraft: Boolean = false,
    val conversation: ConversationItem? = null,
    val items: List<TimelineItem> = emptyList(),
    val streamingText: String = "",
    val isLoading: Boolean = false,
    val isLoadingOlder: Boolean = false,
    val isSending: Boolean = false,
    val isWorking: Boolean = false,
    val stoppedMidTurn: Boolean = false,
    val derivedState: String = "idle",
    val statusLabel: String = "",
    val statusDetail: String = "",
    val latestFocus: String = "",
    val activeSinceMs: Long = 0L,
    val elapsedSec: Int = 0,
    val context: ContextInfo? = null,
    val activeSteps: List<StepItem> = emptyList(),
    val pendingPermissions: List<PendingPermission> = emptyList(),
    val subagents: List<SubagentItem> = emptyList(),
    val backgroundTasks: List<BgTaskItem> = emptyList(),
    val artifacts: List<ArtifactMeta> = emptyList(),
    val filesChanged: List<FileChangeItem> = emptyList(),
    val media: List<MediaItem> = emptyList(),
    val links: List<LinkItem> = emptyList(),
    val queue: QueueState = QueueState(),
    val olderCursor: String = "",
    val hasMoreOlder: Boolean = false,
    val draftText: String = "",
    val attachments: List<ComposerAttachment> = emptyList(),
    val uploadingAttachment: Boolean = false,
    val selectedProvider: String = "gemini",
    val selectedModel: String = "",
    val selectedEffort: String = "high",
    val selectedApproval: String = "ask",
    val selectedWorkspace: String = "",
    val showThinking: Boolean = true,
    val showTools: Boolean = true,
    val expandedActivityIds: Set<String> = emptySet(),
    val modelCatalogs: List<ProviderModelCatalog> = emptyList(),
    val workspaces: List<WorkspaceInfo> = emptyList(),
    val slashCommands: List<SlashCommandItem> = emptyList(),
    val revertPoints: List<RevertPoint> = emptyList(),
    val mentionSuggestions: List<FileEntry> = emptyList(),
    val recentConversations: List<ConversationItem> = emptyList(),
    val findVisible: Boolean = false,
    val findQuery: String = "",
    val btwResult: BtwResult? = null,
    val btwLoading: Boolean = false,
    val modal: ChatModal = ChatModal.None,
    val error: String? = null,
    val toast: String? = null,
) {
    val headerTitle: String
        get() = if (isNewDraft) "New Chat" else (conversation?.displayTitle() ?: "Conversation")

    val isWaitingPermission: Boolean
        get() = pendingPermissions.isNotEmpty() || (conversation?.isWaiting == true)

    val effectiveWorking: Boolean
        get() = isWorking || (conversation?.isRunning == true)

    val canonicalStatusText: String
        get() = when {
            isWaitingPermission -> "Needs input"
            effectiveWorking -> {
                val dur = if (elapsedSec > 0) " ${Formatters.formatDuration(elapsedSec)}" else ""
                "Working$dur"
            }
            stoppedMidTurn -> "Stopped"
            selectedModel.isNotBlank() -> Formatters.formatModelHuman(selectedModel)
            conversation?.activeModel?.isNotBlank() == true -> Formatters.formatModelHuman(conversation.activeModel)
            else -> Formatters.normalizeProviderKey(selectedProvider).replaceFirstChar { it.uppercase() }
        }
}

/** Pure, deterministic state reducer for Chat screen (100% JVM unit testable). */
object ChatReducer {

    fun appendOptimisticUserMessage(
        state: ChatUiState,
        prompt: String,
        attachments: List<ComposerAttachment>,
        optimisticId: String,
        nowIso: String = Instant.now().toString(),
    ): ChatUiState {
        val label = buildString {
            append(prompt.trim())
            if (attachments.isNotEmpty()) {
                if (isNotEmpty()) append("\n")
                append(attachments.joinToString(" ") { "[${it.name}]" })
            }
        }
        val optItem = TimelineItem(
            id = optimisticId,
            kind = "user",
            text = label,
            timestamp = nowIso,
            optimistic = true,
        )
        return state.copy(
            items = state.items + optItem,
            draftText = "",
            attachments = emptyList(),
            isSending = true,
            isWorking = true,
            stoppedMidTurn = false,
            error = null,
        )
    }

    fun rollbackOptimisticMessage(
        state: ChatUiState,
        optimisticId: String,
        restorePrompt: String,
        restoreAttachments: List<ComposerAttachment>,
        errorMessage: String,
    ): ChatUiState = state.copy(
        items = state.items.filterNot { it.id == optimisticId },
        draftText = if (state.draftText.isBlank()) restorePrompt else state.draftText,
        attachments = if (state.attachments.isEmpty()) restoreAttachments else state.attachments,
        isSending = false,
        error = errorMessage,
    )

    fun applyTextDelta(state: ChatUiState, delta: String): ChatUiState {
        if (delta.isEmpty()) return state
        return state.copy(
            streamingText = state.streamingText + delta,
            isWorking = true,
            stoppedMidTurn = false,
        )
    }

    fun applyTranscript(
        state: ChatUiState,
        payload: TranscriptPayload,
        prependOlder: Boolean = false,
        nowMs: Long = System.currentTimeMillis(),
    ): ChatUiState {
        val mergedItems = if (prependOlder) {
            val existingIds = state.items.mapTo(HashSet()) { it.id }
            val uniqueOlder = payload.items.filter { it.id.isEmpty() || it.id !in existingIds }
            uniqueOlder + state.items
        } else {
            val serverItems = payload.items
            val pendingOptimistic = state.items.filter { opt ->
                opt.optimistic && serverItems.none { srv ->
                    srv.kind == "user" && srv.text.trim() == opt.text.trim()
                }
            }
            // Keep unacknowledged optimistic user turn briefly while send is in flight
            if (state.isSending && pendingOptimistic.isNotEmpty()) {
                serverItems + pendingOptimistic
            } else {
                serverItems
            }
        }

        val conv = payload.conversation ?: state.conversation
        val provider = conv?.provider?.takeIf { it.isNotBlank() } ?: state.selectedProvider
        val model = payload.context?.activeModel?.takeIf { it.isNotBlank() }
            ?: conv?.activeModel?.takeIf { it.isNotBlank() }
            ?: state.selectedModel
        val activeSince = payload.activeSinceMs.takeIf { it > 0L } ?: conv?.activeSinceMs ?: 0L
        val elapsed = if (payload.isWorking && activeSince > 0L) {
            ((nowMs - activeSince) / 1000L).toInt().coerceAtLeast(0)
        } else 0

        // Clear transient streaming text once server transcript reflects the live assistant reply
        val lastIsLiveAssistant = mergedItems.lastOrNull()?.let { it.kind == "assistant" && it.text.isNotBlank() } == true
        val nextStream = if (!payload.isWorking || lastIsLiveAssistant) "" else state.streamingText

        return state.copy(
            isNewDraft = false,
            conversation = conv,
            items = mergedItems,
            streamingText = nextStream,
            isLoading = false,
            isLoadingOlder = false,
            isWorking = payload.isWorking,
            stoppedMidTurn = payload.stoppedMidTurn,
            derivedState = payload.derivedState,
            statusLabel = payload.statusLabel,
            statusDetail = payload.statusDetail,
            latestFocus = payload.latestFocus,
            activeSinceMs = activeSince,
            elapsedSec = elapsed,
            context = payload.context ?: state.context,
            activeSteps = payload.activeSteps,
            pendingPermissions = payload.pendingPermissions,
            subagents = payload.subagents,
            backgroundTasks = payload.backgroundTasks,
            artifacts = payload.artifacts,
            filesChanged = payload.filesChanged,
            media = payload.media,
            links = payload.links,
            queue = payload.queue,
            olderCursor = if (prependOlder || state.olderCursor.isEmpty()) payload.olderCursor else state.olderCursor,
            hasMoreOlder = if (prependOlder || state.items.isEmpty()) payload.hasMoreOlder else state.hasMoreOlder,
            selectedProvider = provider,
            selectedModel = model,
            error = null,
        )
    }

    fun toggleActivity(state: ChatUiState, itemId: String): ChatUiState {
        val next = if (itemId in state.expandedActivityIds) {
            state.expandedActivityIds - itemId
        } else {
            state.expandedActivityIds + itemId
        }
        return state.copy(expandedActivityIds = next)
    }

    fun tickElapsed(state: ChatUiState, nowMs: Long = System.currentTimeMillis()): ChatUiState {
        if (!state.effectiveWorking) return if (state.elapsedSec != 0) state.copy(elapsedSec = 0) else state
        val nextSec = if (state.activeSinceMs > 0L) {
            ((nowMs - state.activeSinceMs) / 1000L).toInt().coerceAtLeast(0)
        } else {
            state.elapsedSec + 1
        }
        return state.copy(elapsedSec = nextSec)
    }
}

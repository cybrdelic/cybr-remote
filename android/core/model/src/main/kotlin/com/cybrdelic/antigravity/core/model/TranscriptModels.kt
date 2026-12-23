package com.cybrdelic.antigravity.core.model

import kotlinx.serialization.Serializable

@Serializable
data class TranscriptPayload(
    val conversation: ConversationItem? = null,
    val items: List<TimelineItem> = emptyList(),
    val derivedState: String = "idle",
    val statusLabel: String = "",
    val statusDetail: String = "",
    val latestFocus: String = "",
    val isWorking: Boolean = false,
    val stoppedMidTurn: Boolean = false,
    val activeSinceMs: Long = 0L,
    val totalSteps: Int = 0,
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
)

@Serializable
data class TimelineItem(
    val id: String = "",
    val kind: String = "assistant",
    val text: String = "",
    val timestamp: String = "",
    val model: String = "",
    val isLive: Boolean = false,
    val wasStopped: Boolean = false,
    val optimistic: Boolean = false,
    val turnInputTokens: Long = 0L,
    val turnOutputTokens: Long = 0L,
    val turnCacheReadTokens: Long = 0L,
    val turnEstCostUsd: Double = 0.0,
    val activity: TurnActivity? = null,
    val artifacts: List<ArtifactMeta> = emptyList(),
    val filesChanged: List<FileChangeItem> = emptyList(),
    val media: List<MediaItem> = emptyList(),
)

@Serializable
data class TurnActivity(
    val durationSec: Int = 0,
    val exploredCount: Int = 0,
    val thoughts: List<String> = emptyList(),
    val steps: List<ToolCallItem> = emptyList(),
)

@Serializable
data class ToolCallItem(
    val stepId: String = "",
    val label: String = "",
    val summary: String = "",
    val kind: String = "",
    val status: String = "",
    val args: String = "",
    val output: String = "",
    val diffSnippet: String = "",
    val filePath: String = "",
    val fileName: String = "",
    val commandLine: String = "",
    val lastOutputLine: String = "",
    val taskId: String = "",
    val subagentConvId: String = "",
    val agentRole: String = "",
    val agentType: String = "",
    val agentModel: String = "",
    val agentPrompt: String = "",
    val exitCode: Int? = null,
    val isDaemon: Boolean = false,
    val addedLines: Int = 0,
    val removedLines: Int = 0,
    val durationSec: Int = 0,
    val startedMs: Long = 0L,
    val logMtimeMs: Long = 0L,
    val totalOutputLines: Int = 0,
    val argsTruncated: Boolean = false,
    val outputTruncated: Boolean = false,
    val media: List<MediaItem> = emptyList(),
    val questions: List<QuestionSpec> = emptyList(),
)

@Serializable
data class StepItem(
    val title: String = "",
    val status: String = "pending",
)

@Serializable
data class ArtifactMeta(
    val name: String = "",
    val fileName: String = "",
    val title: String = "",
    val kind: String = "doc",
    val path: String = "",
    val mimeType: String = "",
    val urlPath: String = "",
    val thumbUrlPath: String = "",
    val sizeBytes: Long = 0L,
)

@Serializable
data class MediaItem(
    val name: String = "",
    val path: String = "",
    val mimeType: String = "",
    val mediaKind: String = "image",
    val urlPath: String = "",
    val thumbUrlPath: String = "",
    val caption: String = "",
    val sizeBytes: Long = 0L,
) {
    val isVideo: Boolean get() = mediaKind.equals("video", true) || mimeType.startsWith("video/", true) || Formatters.looksLikeVideo(path.ifEmpty { urlPath })
    val isAudio: Boolean get() = !isVideo && (mediaKind.equals("audio", true) || mimeType.startsWith("audio/", true) || Formatters.looksLikeAudio(path.ifEmpty { urlPath }))
    val isImage: Boolean get() = !isVideo && !isAudio
}

@Serializable
data class LinkItem(
    val title: String = "",
    val url: String = "",
)

@Serializable
data class FileChangeItem(
    val name: String = "",
    val path: String = "",
    val added: Int = 0,
    val removed: Int = 0,
    val diff: String = "",
)

@Serializable
data class BgTaskItem(
    val taskId: String = "",
    val summary: String = "",
    val commandLine: String = "",
    val status: String = "",
    val output: String = "",
    val lastOutputLine: String = "",
    val exitCode: Int? = null,
    val isDaemon: Boolean = false,
    val logMtimeMs: Long = 0L,
)

@Serializable
data class ContextInfo(
    val activeModel: String = "",
    val contextUsedTokens: Long = 0L,
    val contextLimitTokens: Long = 0L,
    val contextPct: Double = 0.0,
    val inputTokens: Long = 0L,
    val outputTokens: Long = 0L,
    val cacheReadTokens: Long = 0L,
    val cumulativeInputTokens: Long = 0L,
    val cumulativeOutputTokens: Long = 0L,
    val turnCount: Int = 0,
    val totalDurationSec: Int = 0,
)

@Serializable
data class PendingPermission(
    val requestId: String = "",
    val kind: String = "approval",
    val title: String = "",
    val detail: String = "",
    val commandLine: String = "",
    val options: List<PermissionOption> = emptyList(),
    val questions: List<QuestionSpec> = emptyList(),
) {
    val isQuestion: Boolean get() = kind.equals("question", true) || questions.isNotEmpty()
}

@Serializable
data class PermissionOption(
    val optionId: String = "",
    val label: String = "",
    val kind: String = "",
)

@Serializable
data class QuestionSpec(
    val id: String = "",
    val header: String = "",
    val question: String = "",
    val isMultiSelect: Boolean = false,
    val options: List<String> = emptyList(),
)

@Serializable
data class FullStepDetail(
    val stepId: String = "",
    val args: String = "",
    val output: String = "",
    val diffSnippet: String = "",
)

@Serializable
data class SlashCommandItem(
    val name: String = "",
    val description: String = "",
    val source: String = "",
)

@Serializable
data class RevertPoint(
    val index: Int = 0,
    val turnId: String = "",
    val preview: String = "",
)

@Serializable
data class ProviderCommandsResult(
    val commands: List<SlashCommandItem> = emptyList(),
    val revertPoints: List<RevertPoint> = emptyList(),
)

@Serializable
data class BtwResult(
    val ok: Boolean = false,
    val response: String = "",
    val error: String = "",
    val needsAgyLogin: Boolean = false,
    val durationSeconds: Double = 0.0,
    val totalTokens: Long = 0L,
)

@Serializable
data class TaskLogChunk(
    val exists: Boolean = false,
    val running: Boolean = false,
    val content: String = "",
    val nextOffset: Long = 0L,
    val sizeBytes: Long = 0L,
    val mtimeMs: Long = 0L,
)

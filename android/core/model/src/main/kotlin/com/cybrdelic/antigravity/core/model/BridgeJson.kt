package com.cybrdelic.antigravity.core.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * Canonical kotlinx.serialization Json instance and wire parsers that adapt
 * the CybrRemote bridge's nested provider payloads into immutable domain models.
 */
object BridgeJson {
    val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        explicitNulls = false
    }

    fun parseObject(raw: String): JsonObject =
        runCatching { json.parseToJsonElement(raw).jsonObject }.getOrElse { JsonObject(emptyMap()) }

    fun parseConversationItem(obj: JsonObject): ConversationItem {
        val ann = obj.obj("annotations")
        val state = obj.obj("state")
        val meta = obj.obj("metadata")
        val tel = obj.obj("telemetry")
        val caps = obj.obj("capabilities")

        val id = obj.str("id")
        val provider = obj.str("provider").ifEmpty {
            when {
                id.startsWith("codex:") -> "codex"
                id.startsWith("claude:") -> "claude"
                else -> "gemini"
            }
        }
        val derivedState = tel.str("derivedState").ifEmpty { obj.str("derivedState") }.ifEmpty { "idle" }
        val runState = state.str("runState").ifEmpty { obj.str("runState") }
        val isWorking = tel.bool("isWorking") ?: obj.bool("isWorking") ?: (derivedState == "running")

        return ConversationItem(
            id = id,
            title = ann.str("title").ifEmpty { obj.str("title") },
            summary = state.str("summary").ifEmpty { obj.str("summary") },
            preview = tel.str("lastReplySnippet").ifEmpty { tel.str("preview") }.ifEmpty { obj.str("preview") },
            provider = provider,
            providerLabel = obj.str("providerLabel").ifEmpty {
                when (provider) {
                    "codex" -> "Codex"
                    "claude" -> "Claude"
                    else -> "Gemini"
                }
            },
            source = obj.str("source").ifEmpty { meta.str("source") },
            projectId = meta.str("projectId").ifEmpty { obj.str("projectId") },
            cwd = meta.str("cwd").ifEmpty { obj.str("cwd") },
            runState = runState,
            derivedState = derivedState,
            statusLabel = tel.str("statusLabel").ifEmpty { obj.str("statusLabel") },
            statusDetail = tel.str("statusDetail").ifEmpty { obj.str("statusDetail") },
            currentFocus = tel.str("currentFocus").ifEmpty { obj.str("currentFocus") },
            activeModel = tel.str("activeModel").ifEmpty { ann.str("model") }.ifEmpty { obj.str("activeModel") },
            effort = ann.str("effort").ifEmpty { obj.str("effort") },
            approvalMode = ann.str("approvalMode").ifEmpty { obj.str("approvalMode") },
            createTime = state.str("createTime").ifEmpty { obj.str("createTime") },
            updateTime = state.str("updateTime").ifEmpty { obj.str("updateTime") },
            activeSinceMs = tel.long("activeSinceMs") ?: obj.long("activeSinceMs") ?: 0L,
            contextPct = tel.double("contextPct") ?: obj.double("contextPct") ?: 0.0,
            isWorking = isWorking,
            stoppedMidTurn = tel.bool("stoppedMidTurn") ?: obj.bool("stoppedMidTurn") ?: false,
            pinned = ann.bool("pinned") ?: obj.bool("pinned") ?: false,
            starred = ann.bool("starred") ?: obj.bool("starred") ?: false,
            archived = ann.bool("archived") ?: obj.bool("archived") ?: false,
            readOnly = obj.bool("readOnly") ?: false,
            canRename = caps.bool("rename") ?: obj.bool("canRename") ?: true,
            canArchive = caps.bool("archive") ?: obj.bool("canArchive") ?: true,
            canFork = caps.bool("fork") ?: obj.bool("canFork") ?: false,
            canDelete = caps.bool("delete") ?: obj.bool("canDelete") ?: false,
            queuedCount = obj.int("queuedCount") ?: 0,
            pendingPermissionCount = tel.int("pendingPermissionCount") ?: obj.int("pendingPermissionCount") ?: 0,
            parentConversationId = meta.str("parentConversationId").ifEmpty { ann.str("parentConversationId") },
            spawnedBy = meta.str("spawnedBy").ifEmpty { ann.str("spawnedBy") },
            subagents = obj.arr("subagents").ifEmpty { tel.arr("subagents") }.mapNotNull { it.asObj()?.let(::parseSubagent) },
        )
    }

    fun parseFeedResponse(raw: String): ConversationFeedResponse {
        val root = parseObject(raw)
        val cursors = root.obj("providerHistoryNextCursors")
        return ConversationFeedResponse(
            conversations = root.arr("conversations").mapNotNull { it.asObj()?.let(::parseConversationItem) },
            feedStatus = root.str("feedStatus").ifEmpty { "ready" },
            providerHistoryErrors = root.arr("providerHistoryErrors").mapNotNull { it.asStr() },
            nextPageToken = root.str("nextPageToken"),
            codexCursor = cursors.str("codex"),
            claudeCursor = cursors.str("claude"),
        )
    }

    fun parseSubagent(obj: JsonObject): SubagentItem = SubagentItem(
        id = obj.str("id"),
        role = obj.str("role"),
        typeName = obj.str("typeName"),
        provider = obj.str("provider"),
        model = obj.str("model"),
        status = obj.str("status"),
        derivedState = obj.str("derivedState").ifEmpty { "idle" },
        activeTool = obj.str("activeTool"),
        focus = obj.str("focus"),
        promptPreview = obj.str("promptPreview"),
        replySnippet = obj.str("replySnippet"),
        updateTime = obj.str("updateTime"),
        startedMs = obj.long("startedMs") ?: 0L,
        durationSec = obj.int("durationSec") ?: 0,
        stepCount = obj.int("stepCount") ?: 0,
    )

    fun parseTranscriptPayload(raw: String): TranscriptPayload {
        val root = parseObject(raw)
        val conv = root["conversation"]?.asObj()?.let(::parseConversationItem)
        val ctxObj = root["context"]?.asObj()
        val ctx = ctxObj?.let {
            ContextInfo(
                activeModel = it.str("activeModel"),
                contextUsedTokens = it.long("contextUsedTokens") ?: 0L,
                contextLimitTokens = it.long("contextLimitTokens") ?: 0L,
                contextPct = it.double("contextPct") ?: 0.0,
                inputTokens = it.long("inputTokens") ?: 0L,
                outputTokens = it.long("outputTokens") ?: 0L,
                cacheReadTokens = it.long("cacheReadTokens") ?: 0L,
                cumulativeInputTokens = it.long("cumulativeInputTokens") ?: 0L,
                cumulativeOutputTokens = it.long("cumulativeOutputTokens") ?: 0L,
                turnCount = it.int("turnCount") ?: 0,
                totalDurationSec = it.int("totalDurationSec") ?: 0,
            )
        }
        val qObj = root.obj("queue")
        val queue = QueueState(
            paused = qObj.bool("paused") ?: false,
            items = qObj.arr("items").mapNotNull { it.asObj()?.let(::parseQueuedMessage) },
            version = qObj.int("version") ?: 0,
        )
        return TranscriptPayload(
            conversation = conv,
            items = root.arr("items").mapNotNull { it.asObj()?.let(::parseTimelineItem) },
            derivedState = root.str("derivedState").ifEmpty { conv?.derivedState ?: "idle" },
            statusLabel = root.str("statusLabel").ifEmpty { conv?.statusLabel ?: "" },
            statusDetail = root.str("statusDetail").ifEmpty { conv?.statusDetail ?: "" },
            latestFocus = root.str("latestFocus"),
            isWorking = root.bool("isWorking") ?: conv?.isWorking ?: false,
            stoppedMidTurn = root.bool("stoppedMidTurn") ?: false,
            activeSinceMs = root.long("activeSinceMs") ?: conv?.activeSinceMs ?: 0L,
            totalSteps = root.int("totalSteps") ?: 0,
            context = ctx,
            activeSteps = root.arr("activeSteps").mapNotNull {
                it.asObj()?.let { s -> StepItem(s.str("title"), s.str("status").ifEmpty { "pending" }) }
            },
            pendingPermissions = root.arr("pendingPermissions").mapNotNull { it.asObj()?.let(::parsePendingPermission) },
            subagents = root.arr("subagents").mapNotNull { it.asObj()?.let(::parseSubagent) },
            backgroundTasks = root.arr("backgroundTasks").mapNotNull { it.asObj()?.let(::parseBgTask) },
            artifacts = root.arr("artifacts").mapNotNull { it.asObj()?.let(::parseArtifact) },
            filesChanged = root.arr("filesChanged").mapNotNull { it.asObj()?.let(::parseFileChange) },
            media = root.arr("media").mapNotNull { it.asObj()?.let(::parseMediaItem) },
            links = root.arr("links").mapNotNull {
                it.asObj()?.let { l -> LinkItem(l.str("title"), l.str("url")) }
            },
            queue = queue,
            olderCursor = root.str("olderCursor").ifEmpty { root.str("nextCursor") },
            hasMoreOlder = root.bool("hasMoreOlder") ?: root.str("olderCursor").isNotEmpty(),
        )
    }

    private fun parseQueuedMessage(o: JsonObject) = QueuedMessage(
        id = o.str("id"),
        text = o.str("text").ifEmpty { o.str("prompt") },
        mode = o.str("mode").ifEmpty { "send" },
        model = o.str("model"),
        effort = o.str("effort"),
        approvalMode = o.str("approvalMode"),
        createdAt = o.str("createdAt"),
        attempts = o.int("attempts") ?: 0,
        lastError = o.str("lastError"),
    )

    private fun parseTimelineItem(o: JsonObject): TimelineItem {
        val actObj = o["activity"]?.asObj()
        val activity = actObj?.let { a ->
            TurnActivity(
                durationSec = a.int("durationSec") ?: 0,
                exploredCount = a.int("exploredCount") ?: 0,
                thoughts = a.arr("thoughts").mapNotNull { it.asStr() },
                steps = a.arr("steps").mapNotNull { it.asObj()?.let(::parseToolCall) },
            )
        }
        val tu = o["turnUsage"]?.asObj()
        return TimelineItem(
            id = o.str("id"),
            kind = o.str("kind").ifEmpty { "assistant" },
            text = o.str("text"),
            timestamp = o.str("timestamp"),
            model = o.str("model"),
            isLive = o.bool("isLive") ?: false,
            wasStopped = o.bool("wasStopped") ?: false,
            turnInputTokens = tu?.long("inputTokens") ?: 0L,
            turnOutputTokens = tu?.long("outputTokens") ?: 0L,
            turnCacheReadTokens = tu?.long("cacheReadTokens") ?: 0L,
            turnEstCostUsd = tu?.double("estCostUsd") ?: 0.0,
            activity = activity,
            artifacts = o.arr("artifacts").mapNotNull { it.asObj()?.let(::parseArtifact) },
            filesChanged = o.arr("filesChanged").mapNotNull { it.asObj()?.let(::parseFileChange) },
            media = o.arr("media").mapNotNull { it.asObj()?.let(::parseMediaItem) },
        )
    }

    private fun parseToolCall(o: JsonObject) = ToolCallItem(
        stepId = o.str("stepId"),
        label = o.str("label").ifEmpty { o.str("name") },
        summary = o.str("summary").ifEmpty { o.str("name") },
        kind = o.str("kind"),
        status = o.str("status"),
        args = o.str("args"),
        output = o.str("output"),
        diffSnippet = o.str("diffSnippet"),
        filePath = o.str("filePath"),
        fileName = o.str("fileName"),
        commandLine = o.str("commandLine"),
        lastOutputLine = o.str("lastOutputLine"),
        taskId = o.str("taskId"),
        subagentConvId = o.str("subagentConvId"),
        agentRole = o.str("agentRole"),
        agentType = o.str("agentType"),
        agentModel = o.str("agentModel"),
        agentPrompt = o.str("agentPrompt"),
        exitCode = o.int("exitCode"),
        isDaemon = o.bool("isDaemon") ?: false,
        addedLines = o.int("addedLines") ?: 0,
        removedLines = o.int("removedLines") ?: 0,
        durationSec = o.int("durationSec") ?: 0,
        startedMs = o.long("startedMs") ?: o.long("startedAtMs") ?: 0L,
        logMtimeMs = o.long("logMtimeMs") ?: 0L,
        totalOutputLines = o.int("totalOutputLines") ?: 0,
        argsTruncated = o.bool("argsTruncated") ?: false,
        outputTruncated = o.bool("outputTruncated") ?: false,
        media = o.arr("media").mapNotNull { it.asObj()?.let(::parseMediaItem) },
        questions = o.arr("questions").mapNotNull { it.asObj()?.let(::parseQuestion) },
    )

    private fun parsePendingPermission(o: JsonObject) = PendingPermission(
        requestId = o.str("requestId"),
        kind = o.str("kind").ifEmpty { "approval" },
        title = o.str("title"),
        detail = o.str("detail").ifEmpty { o.str("description") },
        commandLine = o.str("commandLine").ifEmpty { o.str("command") },
        options = o.arr("options").mapNotNull {
            it.asObj()?.let { opt ->
                PermissionOption(
                    optionId = opt.str("optionId").ifEmpty { opt.str("id") },
                    label = opt.str("name").ifEmpty { opt.str("label") },
                    kind = opt.str("kind"),
                )
            }
        },
        questions = o.arr("questions").mapNotNull { it.asObj()?.let(::parseQuestion) },
    )

    private fun parseQuestion(o: JsonObject): QuestionSpec {
        val opts = o.arr("options").mapNotNull { el ->
            el.asStr() ?: el.asObj()?.let { opt -> opt.str("label").ifEmpty { opt.str("name") } }
        }
        return QuestionSpec(
            id = o.str("id"),
            header = o.str("header"),
            question = o.str("question"),
            isMultiSelect = o.bool("isMultiSelect") ?: false,
            options = opts,
        )
    }

    private fun parseBgTask(o: JsonObject) = BgTaskItem(
        taskId = o.str("taskId"),
        summary = o.str("summary"),
        commandLine = o.str("commandLine"),
        status = o.str("status"),
        output = o.str("output"),
        lastOutputLine = o.str("lastOutputLine"),
        exitCode = o.int("exitCode"),
        isDaemon = o.bool("isDaemon") ?: false,
        logMtimeMs = o.long("logMtimeMs") ?: 0L,
    )

    private fun parseArtifact(o: JsonObject) = ArtifactMeta(
        name = o.str("name"),
        fileName = o.str("fileName"),
        title = o.str("title"),
        kind = o.str("kind").ifEmpty { "doc" },
        path = o.str("path"),
        mimeType = o.str("mimeType"),
        urlPath = o.str("urlPath"),
        thumbUrlPath = o.str("thumbUrlPath"),
        sizeBytes = o.long("sizeBytes") ?: 0L,
    )

    private fun parseFileChange(o: JsonObject) = FileChangeItem(
        name = o.str("name"),
        path = o.str("path"),
        added = o.int("added") ?: 0,
        removed = o.int("removed") ?: 0,
        diff = o.str("diff"),
    )

    private fun parseMediaItem(o: JsonObject) = MediaItem(
        name = o.str("name"),
        path = o.str("path"),
        mimeType = o.str("mimeType"),
        mediaKind = o.str("mediaKind").ifEmpty { "image" },
        urlPath = o.str("urlPath"),
        thumbUrlPath = o.str("thumbUrlPath"),
        caption = o.str("caption"),
        sizeBytes = o.long("sizeBytes") ?: 0L,
    )

    fun parseProviderQuotas(raw: String): List<ProviderAccountQuota> {
        val root = parseObject(raw)
        return root.arr("providers").mapNotNull { el ->
            val o = el.asObj() ?: return@mapNotNull null
            val creditsObj = o["credits"]?.asObj()
            val credits = creditsObj?.let { c ->
                ProviderCredits(
                    available = c.bool("available") ?: false,
                    unlimited = c.bool("unlimited") ?: false,
                    hasCredits = c.bool("hasCredits") ?: false,
                    overageAllowed = c.bool("overageAllowed") ?: false,
                    isUsingOverage = c.bool("isUsingOverage") ?: false,
                    primaryLabel = c.str("primaryLabel"),
                    primaryUnit = c.str("primaryUnit"),
                    primaryBalance = c.double("primaryBalance"),
                    usedCredits = c.double("usedCredits"),
                    monthlyLimit = c.double("monthlyLimit"),
                    promptCredits = c.double("promptCredits"),
                    monthlyPromptCredits = c.double("monthlyPromptCredits"),
                    flowCredits = c.double("flowCredits"),
                    monthlyFlowCredits = c.double("monthlyFlowCredits"),
                )
            }
            val windows = o.arr("windows").mapNotNull { wEl ->
                val w = wEl.asObj() ?: return@mapNotNull null
                QuotaWindow(
                    label = w.str("label").ifEmpty { w.str("bucket") },
                    usedPercent = w.double("usedPercent"),
                    remainingPercent = w.double("remainingPercent"),
                    resetAt = w.str("resetAt").ifEmpty { null },
                )
            }
            val banked = o.arr("bankedResets").mapNotNull { bEl ->
                val b = bEl.asObj() ?: return@mapNotNull null
                BankedReset(
                    resetId = b.str("resetId"),
                    displayLabel = b.str("displayLabel"),
                    claimable = b.bool("claimable") ?: false,
                    remainingCount = b.int("remainingCount") ?: 0,
                    ineligibleReason = b.str("ineligibleReason"),
                )
            }
            ProviderAccountQuota(
                id = o.str("id"),
                plan = o.str("plan"),
                status = o.str("status").ifEmpty { "unavailable" },
                note = o.str("note"),
                observedAt = o.str("observedAt").ifEmpty { null },
                windows = windows,
                credits = credits,
                bankedResets = banked,
            )
        }
    }

    fun parseProviderModels(raw: String): List<ProviderModelCatalog> {
        val root = parseObject(raw)
        return root.arr("providers").mapNotNull { el ->
            val o = el.asObj() ?: return@mapNotNull null
            ProviderModelCatalog(
                id = o.str("id"),
                status = o.str("status").ifEmpty { "unavailable" },
                reason = o.str("reason"),
                launchEnabled = o.bool("launchEnabled") ?: false,
                models = o.arr("models").mapNotNull { mEl ->
                    val m = mEl.asObj() ?: return@mapNotNull null
                    ProviderModelSpec(
                        id = m.str("id"),
                        label = m.str("label"),
                        description = m.str("description"),
                        isDefault = m.bool("isDefault") ?: false,
                        efforts = m.arr("efforts").mapNotNull { it.asStr() },
                        defaultEffort = m.str("defaultEffort"),
                    )
                },
            )
        }
    }

    fun parseSseEvent(eventType: String, dataJson: String): BridgeEvent? {
        val o = parseObject(dataJson)
        val convId = o.str("convId").ifEmpty { o.str("conversationId") }
        return when (eventType.ifEmpty { o.str("type") }) {
            "conversations_dirty" -> BridgeEvent.ConversationsDirty(convId = convId, scope = o.str("scope"))
            "transcript_dirty" -> if (convId.isNotEmpty()) BridgeEvent.TranscriptDirty(convId) else null
            "text_delta" -> if (convId.isNotEmpty()) BridgeEvent.TextDelta(convId, o.str("delta").ifEmpty { o.str("text") }) else null
            "turn_completed" -> if (convId.isNotEmpty()) BridgeEvent.TurnCompleted(convId, o.str("title")) else null
            "permission_request" -> if (convId.isNotEmpty()) BridgeEvent.PermissionRequest(convId, o.str("kind"), o.str("title")) else null
            "settings_dirty" -> BridgeEvent.SettingsDirty(o.str("scope"))
            "terminal_output" -> BridgeEvent.TerminalOutput(
                sessionId = o.str("sessionId"),
                chunk = o.str("chunk"),
                done = o.bool("done") ?: false,
                exitCode = o.int("exitCode"),
            )
            else -> null
        }
    }

    // Concise null-safe JsonObject accessors
    private fun JsonElement.asObj(): JsonObject? = this as? JsonObject
    private fun JsonElement.asStr(): String? = (this as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.obj(key: String): JsonObject = (this[key] as? JsonObject) ?: JsonObject(emptyMap())
    private fun JsonObject.arr(key: String): JsonArray = (this[key] as? JsonArray) ?: JsonArray(emptyList())
    private fun JsonObject.str(key: String): String = (this[key] as? JsonPrimitive)?.contentOrNull ?: ""
    private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull
    private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull
    private fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull
    private fun JsonObject.double(key: String): Double? = (this[key] as? JsonPrimitive)?.doubleOrNull
}

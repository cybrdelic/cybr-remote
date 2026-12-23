package com.cybrdelic.antigravity.core.network

import com.cybrdelic.antigravity.core.model.BridgeHealth
import com.cybrdelic.antigravity.core.model.BridgeJson
import com.cybrdelic.antigravity.core.model.BtwResult
import com.cybrdelic.antigravity.core.model.ConversationFeedResponse
import com.cybrdelic.antigravity.core.model.ConversationItem
import com.cybrdelic.antigravity.core.model.FilePreview
import com.cybrdelic.antigravity.core.model.FilesListing
import com.cybrdelic.antigravity.core.model.FullStepDetail
import com.cybrdelic.antigravity.core.model.GitRepoChanges
import com.cybrdelic.antigravity.core.model.PreviewPort
import com.cybrdelic.antigravity.core.model.PromptMacro
import com.cybrdelic.antigravity.core.model.ProviderAccountQuota
import com.cybrdelic.antigravity.core.model.ProviderCommandsResult
import com.cybrdelic.antigravity.core.model.ProviderModelCatalog
import com.cybrdelic.antigravity.core.model.ProviderSetting
import com.cybrdelic.antigravity.core.model.QueueState
import com.cybrdelic.antigravity.core.model.SearchHit
import com.cybrdelic.antigravity.core.model.TaskLogChunk
import com.cybrdelic.antigravity.core.model.TerminalSession
import com.cybrdelic.antigravity.core.model.TranscriptPayload
import com.cybrdelic.antigravity.core.model.UploadedFileResult
import com.cybrdelic.antigravity.core.model.UsageSummary
import com.cybrdelic.antigravity.core.model.WorkspaceListing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSink
import java.io.IOException
import java.io.InputStream
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Result of an ETag-conditional GET request. */
sealed interface ConditionalResult<out T> {
    data object NotModified : ConditionalResult<Nothing>
    data class Fresh<T>(val data: T, val etag: String?) : ConditionalResult<T>
}

/**
 * Pure Kotlin + OkHttp + Coroutines client for all 46 CybrRemote Bridge endpoints.
 * Handles dual-route LAN <-> Tailscale failover, bearer authentication, ETag 304,
 * and streaming uploads with zero Android framework dependency.
 */
class BridgeApiClient(
    val failover: EndpointFailoverPolicy = EndpointFailoverPolicy(),
    val httpClient: OkHttpClient = defaultOkHttpClient(),
) {
    @Volatile
    private var bearerToken: String = ""
    private val etagByPath = ConcurrentHashMap<String, String>()

    fun configure(lanUrl: String, tailscaleUrl: String, token: String) {
        bearerToken = token.trim()
        failover.configure(lanUrl, tailscaleUrl)
        etagByPath.clear()
    }

    fun token(): String = bearerToken

    fun resolveAbsoluteUrl(relOrAbsolute: String): String {
        if (relOrAbsolute.startsWith("http://") || relOrAbsolute.startsWith("https://")) return relOrAbsolute
        val base = failover.orderedCandidates().firstOrNull()?.baseUrl ?: return ""
        val clean = if (relOrAbsolute.startsWith("/")) relOrAbsolute else "/$relOrAbsolute"
        return base + clean
    }

    fun authHeaders(): Map<String, String> =
        if (bearerToken.isNotEmpty()) mapOf("Authorization" to "Bearer $bearerToken") else emptyMap()

    fun buildAuthorizedPreviewUrl(port: Int): String {
        val base = failover.orderedCandidates().firstOrNull()?.baseUrl ?: return ""
        val tok = enc(bearerToken)
        return "$base/api/preview/proxy/$port/?token=$tok"
    }

    // --------------------------------------------------- HEALTH & FEED ----

    suspend fun getHealth(): BridgeHealth {
        val body = executeJson("GET", "/api/health", retryable = true)
        return BridgeJson.json.decodeFromString(BridgeHealth.serializer(), body)
    }

    suspend fun listConversations(
        includeArchived: Boolean = false,
        pageSize: Int = 50,
        allowNotModified: Boolean = false,
    ): ConditionalResult<ConversationFeedResponse> {
        val path = "/api/conversations?includeArchived=$includeArchived&pageSize=$pageSize"
        return executeConditionalGet(path, allowNotModified) { BridgeJson.parseFeedResponse(it) }
    }

    suspend fun createConversation(
        prompt: String,
        provider: String,
        model: String = "",
        effort: String = "",
        approvalMode: String = "",
        cwd: String = "",
        mode: String = "",
        attachments: List<String> = emptyList(),
    ): ConversationItem? {
        val payload = buildJsonObject {
            put("prompt", prompt)
            if (provider.isNotEmpty()) put("provider", provider)
            if (model.isNotEmpty()) put("model", model)
            if (effort.isNotEmpty()) put("effort", effort)
            if (approvalMode.isNotEmpty()) put("approvalMode", approvalMode)
            if (cwd.isNotEmpty()) put("cwd", cwd)
            if (mode.isNotEmpty()) put("mode", mode)
            if (attachments.isNotEmpty()) {
                put("attachments", buildJsonArray { attachments.forEach { add(JsonPrimitive(it)) } })
            }
        }
        val raw = executeJson("POST", "/api/conversations", payload.toString(), retryable = false)
        val root = BridgeJson.parseObject(raw)
        val convObj = root["conversation"] as? JsonObject ?: return null
        return BridgeJson.parseConversationItem(convObj)
    }

    suspend fun searchConversations(query: String): List<SearchHit> {
        val raw = executeJson("GET", "/api/search?q=${enc(query)}", retryable = true)
        val root = BridgeJson.parseObject(raw)
        val arr = root["results"] as? JsonArray ?: return emptyList()
        return arr.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            SearchHit(
                conversation = BridgeJson.parseConversationItem(obj),
                matchSource = obj["matchSource"]?.jsonPrimitive?.contentOrNull ?: "",
                matchSnippet = obj["matchSnippet"]?.jsonPrimitive?.contentOrNull ?: "",
            )
        }
    }

    // --------------------------------------------------- TRANSCRIPT & CHAT ----

    suspend fun getTranscript(
        convId: String,
        compact: Boolean = true,
        cursor: String = "",
        limit: Int = 0,
        allowNotModified: Boolean = false,
    ): ConditionalResult<TranscriptPayload> {
        val qs = buildList {
            if (compact) add("compact=1")
            if (cursor.isNotEmpty()) add("cursor=${enc(cursor)}")
            if (limit > 0) add("limit=$limit")
        }.joinToString("&")
        val path = "/api/conversations/${enc(convId)}/transcript" + if (qs.isNotEmpty()) "?$qs" else ""
        return executeConditionalGet(path, allowNotModified) { BridgeJson.parseTranscriptPayload(it) }
    }

    suspend fun getFullStepDetail(convId: String, stepId: String): FullStepDetail {
        val raw = executeJson("GET", "/api/conversations/${enc(convId)}/steps/${enc(stepId)}/full", retryable = true)
        return BridgeJson.json.decodeFromString(FullStepDetail.serializer(), raw)
    }

    suspend fun sendMessage(
        convId: String,
        prompt: String,
        attachments: List<String> = emptyList(),
        model: String = "",
        effort: String = "",
        approvalMode: String = "",
        mode: String = "send",
    ): JsonObject {
        val payload = buildJsonObject {
            put("prompt", prompt)
            put("mode", mode)
            if (model.isNotEmpty()) put("model", model)
            if (effort.isNotEmpty()) put("effort", effort)
            if (approvalMode.isNotEmpty()) put("approvalMode", approvalMode)
            if (attachments.isNotEmpty()) {
                put("attachments", buildJsonArray { attachments.forEach { add(JsonPrimitive(it)) } })
            }
        }
        return BridgeJson.parseObject(
            executeJson("POST", "/api/conversations/${enc(convId)}/message", payload.toString(), retryable = false),
        )
    }

    suspend fun stopTurn(convId: String): JsonObject =
        BridgeJson.parseObject(executeJson("POST", "/api/conversations/${enc(convId)}/stop", "{}", retryable = false))

    suspend fun resolvePermission(
        convId: String,
        requestId: String,
        optionId: String? = null,
        cancelled: Boolean = false,
        answers: JsonObject? = null,
    ): JsonObject {
        val payload = buildJsonObject {
            if (requestId.isNotEmpty()) put("requestId", requestId)
            if (optionId != null) put("optionId", optionId)
            if (cancelled) put("cancelled", true)
            if (answers != null) put("answers", answers)
        }
        return BridgeJson.parseObject(
            executeJson("POST", "/api/conversations/${enc(convId)}/permission", payload.toString(), retryable = false),
        )
    }

    suspend fun patchConversation(
        convId: String,
        title: String? = null,
        pinned: Boolean? = null,
        starred: Boolean? = null,
        archived: Boolean? = null,
        model: String? = null,
        effort: String? = null,
        approvalMode: String? = null,
    ): JsonObject {
        val payload = buildJsonObject {
            title?.let { put("title", it) }
            pinned?.let { put("pinned", it) }
            starred?.let { put("starred", it) }
            archived?.let { put("archived", it) }
            model?.let { put("model", it) }
            effort?.let { put("effort", it) }
            approvalMode?.let { put("approvalMode", it) }
        }
        return BridgeJson.parseObject(
            executeJson("PATCH", "/api/conversations/${enc(convId)}", payload.toString(), retryable = false),
        )
    }

    suspend fun deleteConversation(convId: String): JsonObject =
        BridgeJson.parseObject(executeJson("DELETE", "/api/conversations/${enc(convId)}", retryable = false))

    suspend fun forkConversation(convId: String, prompt: String = ""): JsonObject {
        val payload = buildJsonObject { if (prompt.isNotEmpty()) put("prompt", prompt) }
        return BridgeJson.parseObject(
            executeJson("POST", "/api/conversations/${enc(convId)}/followup", payload.toString(), retryable = false),
        )
    }

    suspend fun handoffConversation(
        convId: String,
        targetProvider: String,
        targetModel: String = "",
        prompt: String = "",
    ): JsonObject {
        val payload = buildJsonObject {
            put("targetProvider", targetProvider)
            if (targetModel.isNotEmpty()) put("targetModel", targetModel)
            if (prompt.isNotEmpty()) put("prompt", prompt)
        }
        return BridgeJson.parseObject(
            executeJson("POST", "/api/conversations/${enc(convId)}/handoff", payload.toString(), retryable = false),
        )
    }

    suspend fun runSlashCommand(convId: String, command: String, args: String = ""): JsonObject {
        val payload = buildJsonObject {
            put("command", command)
            if (args.isNotEmpty()) put("args", args)
        }
        return BridgeJson.parseObject(
            executeJson("POST", "/api/conversations/${enc(convId)}/command", payload.toString(), retryable = false),
        )
    }

    suspend fun getConversationCommands(convId: String): ProviderCommandsResult {
        val raw = executeJson("GET", "/api/conversations/${enc(convId)}/commands", retryable = true)
        return BridgeJson.json.decodeFromString(ProviderCommandsResult.serializer(), raw)
    }

    suspend fun getSubagentTranscript(parentConvId: String, subId: String): TranscriptPayload {
        val raw = executeJson(
            "GET",
            "/api/conversations/${enc(parentConvId)}/subagents/${enc(subId)}/transcript",
            retryable = true,
        )
        return BridgeJson.parseTranscriptPayload(raw)
    }

    suspend fun sendBtw(convId: String?, question: String): BtwResult {
        val path = if (convId.isNullOrEmpty()) "/api/btw" else "/api/conversations/${enc(convId)}/btw"
        val payload = buildJsonObject { put("question", question) }
        val raw = executeJson("POST", path, payload.toString(), retryable = false)
        return BridgeJson.json.decodeFromString(BtwResult.serializer(), raw)
    }

    // --------------------------------------------------- QUEUE ----

    suspend fun enqueueMessage(convId: String, text: String, mode: String = "send"): QueueState {
        val payload = buildJsonObject {
            put("prompt", text)
            put("mode", mode)
        }
        val raw = executeJson("POST", "/api/conversations/${enc(convId)}/queue", payload.toString(), retryable = false)
        val qObj = BridgeJson.parseObject(raw)["queue"] ?: return QueueState()
        return BridgeJson.json.decodeFromJsonElement(QueueState.serializer(), qObj)
    }

    suspend fun setQueuePaused(convId: String, paused: Boolean): QueueState {
        val payload = buildJsonObject { put("paused", paused) }
        val raw = executeJson("PATCH", "/api/conversations/${enc(convId)}/queue", payload.toString(), retryable = false)
        val qObj = BridgeJson.parseObject(raw)["queue"] ?: return QueueState(paused = paused)
        return BridgeJson.json.decodeFromJsonElement(QueueState.serializer(), qObj)
    }

    suspend fun clearQueue(convId: String): QueueState {
        val raw = executeJson("DELETE", "/api/conversations/${enc(convId)}/queue", retryable = false)
        val qObj = BridgeJson.parseObject(raw)["queue"] ?: return QueueState()
        return BridgeJson.json.decodeFromJsonElement(QueueState.serializer(), qObj)
    }

    suspend fun updateQueueItem(
        convId: String,
        qid: String,
        text: String? = null,
        direction: String? = null,
        action: String? = null,
    ): JsonObject {
        val payload = buildJsonObject {
            text?.let { put("text", it) }
            direction?.let { put("direction", it) }
            action?.let { put("action", it) }
        }
        return BridgeJson.parseObject(
            executeJson("PATCH", "/api/conversations/${enc(convId)}/queue/${enc(qid)}", payload.toString(), retryable = false),
        )
    }

    suspend fun removeQueueItem(convId: String, qid: String): JsonObject =
        BridgeJson.parseObject(executeJson("DELETE", "/api/conversations/${enc(convId)}/queue/${enc(qid)}", retryable = false))

    // --------------------------------------------------- USAGE, MODELS & SETTINGS ----

    suspend fun getUsageSummary(): UsageSummary {
        val raw = executeJson("GET", "/api/usage", retryable = true)
        return BridgeJson.json.decodeFromString(UsageSummary.serializer(), raw)
    }

    suspend fun getProviderQuotas(): List<ProviderAccountQuota> =
        BridgeJson.parseProviderQuotas(executeJson("GET", "/api/usage/providers", retryable = true))

    suspend fun probeProviderQuotas(): List<ProviderAccountQuota> =
        BridgeJson.parseProviderQuotas(executeJson("POST", "/api/usage/providers/probe", "{}", retryable = false))

    suspend fun claimBankedReset(resetId: String): List<ProviderAccountQuota> {
        val payload = buildJsonObject { put("resetId", resetId) }
        return BridgeJson.parseProviderQuotas(
            executeJson("POST", "/api/usage/antigravity/claim-reset", payload.toString(), retryable = false),
        )
    }

    suspend fun getProviderModels(forceRefresh: Boolean = false): List<ProviderModelCatalog> {
        val path = if (forceRefresh) "/api/models/providers?refresh=1" else "/api/models/providers"
        return BridgeJson.parseProviderModels(executeJson("GET", path, retryable = true))
    }

    suspend fun getProviderSettings(): Map<String, ProviderSetting> {
        val raw = executeJson("GET", "/api/settings/providers", retryable = true)
        val root = BridgeJson.parseObject(raw)
        val provs = root["providers"] as? JsonObject ?: return emptyMap()
        return provs.mapValues { (k, v) ->
            val decoded = runCatching { BridgeJson.json.decodeFromJsonElement(ProviderSetting.serializer(), v) }
                .getOrElse { ProviderSetting(id = k) }
            decoded.copy(id = k)
        }
    }

    suspend fun updateProviderSettings(patch: JsonObject): JsonObject =
        BridgeJson.parseObject(executeJson("PATCH", "/api/settings/providers", patch.toString(), retryable = false))

    // --------------------------------------------------- FILES, GIT, TERMINAL & MACROS ----

    suspend fun listWorkspaces(): WorkspaceListing {
        val raw = executeJson("GET", "/api/workspaces", retryable = true)
        return BridgeJson.json.decodeFromString(WorkspaceListing.serializer(), raw)
    }

    suspend fun listFiles(
        convId: String,
        query: String = "",
        cwd: String = "",
        dir: String = "",
        scope: String = "all",
    ): FilesListing {
        val path = "/api/conversations/${enc(convId.ifEmpty { "_workspace" })}/files" +
            "?q=${enc(query)}&cwd=${enc(cwd)}&dir=${enc(dir)}&scope=${enc(scope)}"
        val raw = executeJson("GET", path, retryable = true)
        return BridgeJson.json.decodeFromString(FilesListing.serializer(), raw)
    }

    suspend fun getFilePreview(convId: String, filePath: String): FilePreview {
        val raw = executeJson(
            "GET",
            "/api/conversations/${enc(convId.ifEmpty { "_workspace" })}/file?path=${enc(filePath)}",
            retryable = true,
        )
        return BridgeJson.json.decodeFromString(FilePreview.serializer(), raw)
    }

    suspend fun saveFileContent(convId: String, filePath: String, content: String, expectedMtimeMs: Long): Long {
        val payload = buildJsonObject {
            put("path", filePath)
            put("content", content)
            if (expectedMtimeMs > 0L) put("expectedMtimeMs", expectedMtimeMs)
        }
        val raw = executeJson(
            "PUT",
            "/api/conversations/${enc(convId.ifEmpty { "_workspace" })}/file?path=${enc(filePath)}",
            payload.toString(),
            retryable = false,
        )
        return BridgeJson.parseObject(raw)["mtimeMs"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L
    }

    suspend fun deleteFile(convId: String, filePath: String) {
        executeJson(
            "DELETE",
            "/api/conversations/${enc(convId.ifEmpty { "_workspace" })}/file?path=${enc(filePath)}",
            retryable = false,
        )
    }

    suspend fun uploadFileStreaming(
        convId: String,
        fileName: String,
        mimeType: String,
        contentLength: Long,
        openStream: () -> InputStream,
        onProgress: (Long, Long) -> Unit = { _, _ -> },
    ): UploadedFileResult {
        val safeConv = convId.ifEmpty { "_workspace" }
        val path = "/api/conversations/${enc(safeConv)}/upload?name=${enc(fileName)}"
        val body = object : RequestBody() {
            override fun contentType() = (mimeType.ifBlank { "application/octet-stream" }).toMediaType()
            override fun contentLength(): Long = contentLength
            override fun writeTo(sink: BufferedSink) {
                openStream().use { input ->
                    val buf = ByteArray(16 * 1024)
                    var sent = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        sink.write(buf, 0, n)
                        sent += n
                        onProgress(sent, contentLength)
                    }
                }
            }
        }
        val raw = executeRaw("POST", path, body, retryable = false)
        return BridgeJson.json.decodeFromString(UploadedFileResult.serializer(), raw)
    }

    suspend fun getGitDiff(convId: String): List<GitRepoChanges> {
        val raw = executeJson("GET", "/api/conversations/${enc(convId)}/git", retryable = true)
        val arr = BridgeJson.parseObject(raw)["repos"] as? JsonArray ?: return emptyList()
        return arr.map { BridgeJson.json.decodeFromJsonElement(GitRepoChanges.serializer(), it) }
    }

    suspend fun runGitAction(
        convId: String,
        workspace: String,
        action: String,
        filePath: String = "",
        message: String = "",
        stageAll: Boolean = false,
        branch: String = "",
        hunkIndex: Int = -1,
        confirm: Boolean = false,
    ): List<GitRepoChanges> {
        val payload = buildJsonObject {
            put("workspace", workspace)
            put("action", action)
            if (filePath.isNotEmpty()) put("filePath", filePath)
            if (message.isNotEmpty()) put("message", message)
            if (stageAll) put("stageAll", true)
            if (branch.isNotEmpty()) put("branch", branch)
            if (hunkIndex >= 0) put("hunkIndex", hunkIndex)
            if (confirm) put("confirm", true)
        }
        val raw = executeJson("POST", "/api/conversations/${enc(convId)}/git/action", payload.toString(), retryable = false)
        val arr = BridgeJson.parseObject(raw)["repos"] as? JsonArray ?: return emptyList()
        return arr.map { BridgeJson.json.decodeFromJsonElement(GitRepoChanges.serializer(), it) }
    }

    suspend fun getTaskLog(convId: String, taskId: String, offset: Long = -1L): TaskLogChunk {
        val path = "/api/conversations/${enc(convId)}/tasks/${enc(taskId)}/log?offset=$offset"
        val raw = executeJson("GET", path, retryable = true)
        return BridgeJson.json.decodeFromString(TaskLogChunk.serializer(), raw)
    }

    suspend fun getArtifactContent(convId: String, artifactName: String): String {
        val raw = executeJson("GET", "/api/conversations/${enc(convId)}/artifacts/${enc(artifactName)}", retryable = true)
        return BridgeJson.parseObject(raw)["content"]?.jsonPrimitive?.contentOrNull ?: ""
    }

    suspend fun runTerminalCommand(cwd: String, command: String): TerminalSession {
        val payload = buildJsonObject {
            put("cwd", cwd)
            put("command", command)
        }
        val raw = executeJson("POST", "/api/terminal/run", payload.toString(), retryable = false)
        val sess = BridgeJson.parseObject(raw)["session"] ?: return TerminalSession(command = command)
        return BridgeJson.json.decodeFromJsonElement(TerminalSession.serializer(), sess)
    }

    suspend fun getTerminalSession(sessionId: String): TerminalSession {
        val raw = executeJson("GET", "/api/terminal/${enc(sessionId)}", retryable = true)
        val sess = BridgeJson.parseObject(raw)["session"] ?: return TerminalSession(id = sessionId)
        return BridgeJson.json.decodeFromJsonElement(TerminalSession.serializer(), sess)
    }

    suspend fun killTerminalSession(sessionId: String) {
        executeJson("POST", "/api/terminal/${enc(sessionId)}/kill", "{}", retryable = false)
    }

    suspend fun getTerminalHistory(): List<String> {
        val raw = executeJson("GET", "/api/terminal/history", retryable = true)
        val arr = BridgeJson.parseObject(raw)["history"] as? JsonArray ?: return emptyList()
        return arr.mapNotNull { it.jsonPrimitive.contentOrNull }
    }

    suspend fun listPreviewPorts(): List<PreviewPort> {
        val raw = executeJson("GET", "/api/preview/ports", retryable = true)
        val arr = BridgeJson.parseObject(raw)["ports"] as? JsonArray ?: return emptyList()
        return arr.map { BridgeJson.json.decodeFromJsonElement(PreviewPort.serializer(), it) }
    }

    suspend fun listMacros(): List<PromptMacro> {
        val raw = executeJson("GET", "/api/macros", retryable = true)
        val arr = BridgeJson.parseObject(raw)["macros"] as? JsonArray ?: return emptyList()
        return arr.map { BridgeJson.json.decodeFromJsonElement(PromptMacro.serializer(), it) }
    }

    suspend fun saveMacro(id: String, trigger: String, title: String, body: String): List<PromptMacro> {
        val payload = buildJsonObject {
            put("id", id)
            put("trigger", trigger)
            put("title", title)
            put("body", body)
        }
        val raw = executeJson("POST", "/api/macros", payload.toString(), retryable = false)
        val arr = BridgeJson.parseObject(raw)["macros"] as? JsonArray ?: return emptyList()
        return arr.map { BridgeJson.json.decodeFromJsonElement(PromptMacro.serializer(), it) }
    }

    suspend fun deleteMacro(id: String): List<PromptMacro> {
        val raw = executeJson("DELETE", "/api/macros/${enc(id)}", retryable = false)
        val arr = BridgeJson.parseObject(raw)["macros"] as? JsonArray ?: return emptyList()
        return arr.map { BridgeJson.json.decodeFromJsonElement(PromptMacro.serializer(), it) }
    }

    suspend fun fetchRawBytes(relOrAbsoluteUrl: String): ByteArray = withContext(Dispatchers.IO) {
        val candidates = if (relOrAbsoluteUrl.startsWith("http://") || relOrAbsoluteUrl.startsWith("https://")) {
            listOf(BridgeRoute(RouteKind.LAN, relOrAbsoluteUrl))
        } else {
            val clean = if (relOrAbsoluteUrl.startsWith("/")) relOrAbsoluteUrl else "/$relOrAbsoluteUrl"
            failover.orderedCandidates().map { it.copy(baseUrl = it.baseUrl + clean) }
        }
        if (candidates.isEmpty()) throw BridgeApiException.Unconfigured()
        var lastErr: IOException? = null
        val epoch = failover.currentEpoch()
        for (c in candidates) {
            val req = Request.Builder().url(c.baseUrl).applyAuth().get().build()
            try {
                httpClient.newCall(req).awaitResponse().use { resp ->
                    if (resp.code == 401) throw BridgeApiException.Unauthorized()
                    if (!resp.isSuccessful) throw BridgeApiException.HttpStatus(resp.code, "HTTP ${resp.code}")
                    return@withContext resp.body?.bytes() ?: ByteArray(0)
                }
            } catch (e: BridgeApiException) {
                throw e
            } catch (e: IOException) {
                failover.recordTransportFailure(c.kind, epoch)
                lastErr = e
            }
        }
        throw BridgeApiException.Transport(lastErr?.message ?: "Download failed", lastErr)
    }

    // --------------------------------------------------- CORE TRANSPORT ----

    private suspend fun <T> executeConditionalGet(
        path: String,
        allowNotModified: Boolean,
        parser: (String) -> T,
    ): ConditionalResult<T> = withContext(Dispatchers.IO) {
        val candidates = failover.orderedCandidates()
        if (candidates.isEmpty()) throw BridgeApiException.Unconfigured()
        val epoch = failover.currentEpoch()
        val prevEtag = if (allowNotModified) etagByPath[path] else null
        var lastErr: IOException? = null

        for (route in candidates) {
            val t0 = System.nanoTime()
            val req = Request.Builder()
                .url(route.baseUrl + path)
                .applyAuth()
                .apply { if (!prevEtag.isNullOrEmpty()) header("If-None-Match", prevEtag) }
                .get()
                .build()
            try {
                return@withContext httpClient.newCall(req).awaitResponse().use { resp ->
                    val elapsedMs = (System.nanoTime() - t0) / 1_000_000L
                    if (resp.code == 401) throw BridgeApiException.Unauthorized()
                    if (resp.code == 304) {
                        failover.recordSuccess(route.kind, epoch, elapsedMs)
                        return@use ConditionalResult.NotModified
                    }
                    val text = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        throw BridgeApiException.HttpStatus(resp.code, extractErrorMessage(text, resp.code))
                    }
                    failover.recordSuccess(route.kind, epoch, elapsedMs)
                    val newEtag = resp.header("ETag")
                    if (!newEtag.isNullOrEmpty()) etagByPath[path] = newEtag
                    ConditionalResult.Fresh(parser(text), newEtag)
                }
            } catch (e: BridgeApiException) {
                throw e
            } catch (e: IOException) {
                failover.recordTransportFailure(route.kind, epoch)
                lastErr = e
            }
        }
        throw BridgeApiException.Transport(lastErr?.message ?: "Bridge unreachable", lastErr)
    }

    private suspend fun executeJson(
        method: String,
        path: String,
        jsonBody: String? = null,
        retryable: Boolean,
    ): String {
        val reqBody = jsonBody?.toRequestBody(JSON_MEDIA_TYPE)
            ?: if (method == "POST" || method == "PUT" || method == "PATCH") "{}".toRequestBody(JSON_MEDIA_TYPE) else null
        return executeRaw(method, path, reqBody, retryable)
    }

    private suspend fun executeRaw(
        method: String,
        path: String,
        body: RequestBody?,
        retryable: Boolean,
    ): String = withContext(Dispatchers.IO) {
        val candidates = failover.orderedCandidates()
        if (candidates.isEmpty()) throw BridgeApiException.Unconfigured()
        val epoch = failover.currentEpoch()
        var lastErr: IOException? = null

        for ((idx, route) in candidates.withIndex()) {
            val t0 = System.nanoTime()
            val req = Request.Builder()
                .url(route.baseUrl + path)
                .applyAuth()
                .method(method, body)
                .build()
            try {
                return@withContext httpClient.newCall(req).awaitResponse().use { resp ->
                    val elapsedMs = (System.nanoTime() - t0) / 1_000_000L
                    if (resp.code == 401) throw BridgeApiException.Unauthorized()
                    val text = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        throw BridgeApiException.HttpStatus(resp.code, extractErrorMessage(text, resp.code))
                    }
                    failover.recordSuccess(route.kind, epoch, elapsedMs)
                    text
                }
            } catch (e: BridgeApiException) {
                throw e
            } catch (e: IOException) {
                failover.recordTransportFailure(route.kind, epoch)
                lastErr = e
                // Never replay non-idempotent writes across a second route after failure
                if (!retryable && idx == 0) break
            }
        }
        throw BridgeApiException.Transport(lastErr?.message ?: "Bridge unreachable", lastErr)
    }

    private fun Request.Builder.applyAuth(): Request.Builder {
        val tok = bearerToken
        if (tok.isNotEmpty()) header("Authorization", "Bearer $tok")
        return this
    }

    private fun extractErrorMessage(body: String, code: Int): String {
        val err = runCatching { BridgeJson.parseObject(body)["error"]?.jsonPrimitive?.contentOrNull }.getOrNull()
        return err?.takeIf { it.isNotBlank() } ?: "HTTP $code"
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

        fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(45, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }
}

private suspend fun Call.awaitResponse(): Response = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (cont.isActive) cont.resumeWithException(e)
        }
        override fun onResponse(call: Call, response: Response) {
            if (cont.isActive) cont.resume(response) else response.close()
        }
    })
}

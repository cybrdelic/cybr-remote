package com.cybrdelic.antigravity.feature.chat

import com.cybrdelic.antigravity.core.data.ConversationRepository
import com.cybrdelic.antigravity.core.data.SettingsRepository
import com.cybrdelic.antigravity.core.model.ArtifactMeta
import com.cybrdelic.antigravity.core.model.BridgeEvent
import com.cybrdelic.antigravity.core.model.Formatters
import com.cybrdelic.antigravity.core.model.SubagentItem
import com.cybrdelic.antigravity.core.model.ToolCallItem
import com.cybrdelic.antigravity.core.network.ConditionalResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import java.io.InputStream

/**
 * Unidirectional MVI controller for a single conversation or new-chat draft.
 * Manages instant cache hydration, live SSE streaming deltas, optimistic sends,
 * queue steering, permission resolution, and subagent / live log drawers.
 */
class ChatViewModel(
    private val repo: ConversationRepository,
    private val settings: SettingsRepository,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) {
    private val _state = MutableStateFlow(ChatUiState())
    val state: StateFlow<ChatUiState> = _state.asStateFlow()

    private var sseJob: Job? = null
    private var tickJob: Job? = null
    private var taskLogJob: Job? = null
    private var mentionJob: Job? = null

    init {
        scope.launch {
            settings.preferences.collect { prefs ->
                _state.update { s ->
                    s.copy(
                        showThinking = prefs.showThinking,
                        showTools = prefs.showTools,
                        selectedProvider = if (s.isNewDraft) prefs.selectedProvider else s.selectedProvider,
                        selectedModel = if (s.isNewDraft) prefs.modelFor(prefs.selectedProvider) else s.selectedModel,
                        selectedEffort = if (s.isNewDraft) prefs.effortFor(prefs.selectedProvider) else s.selectedEffort,
                        selectedApproval = if (s.isNewDraft) prefs.approvalFor(prefs.selectedProvider) else s.selectedApproval,
                        selectedWorkspace = if (s.isNewDraft && s.selectedWorkspace.isEmpty()) prefs.selectedWorkspace else s.selectedWorkspace,
                    )
                }
            }
        }
    }

    fun openConversation(convId: String, initialTitle: String = "") {
        stopActiveLoops()
        val cached = repo.transcriptCache.getMemory(convId)
        val feedItem = repo.feed.value.conversations.firstOrNull { it.id == convId }

        _state.update { s ->
            val base = ChatUiState(
                convId = convId,
                isNewDraft = false,
                conversation = feedItem,
                isLoading = cached == null,
                showThinking = s.showThinking,
                showTools = s.showTools,
                selectedProvider = feedItem?.provider ?: s.selectedProvider,
                selectedModel = feedItem?.activeModel ?: s.selectedModel,
                selectedWorkspace = feedItem?.cwd ?: s.selectedWorkspace,
                modelCatalogs = s.modelCatalogs,
                workspaces = s.workspaces,
            )
            if (cached != null) ChatReducer.applyTranscript(base, cached) else base
        }

        if (cached == null) {
            scope.launch {
                val disk = repo.transcriptCache.getOrLoadDisk(convId)
                if (disk != null && _state.value.convId == convId && _state.value.items.isEmpty()) {
                    _state.update { ChatReducer.applyTranscript(it, disk) }
                }
            }
        }

        startLiveLoops(convId)
        refreshTranscript(forceFresh = true)
        loadCatalogsAndCommands(convId)
    }

    fun openNewDraft(initialPrompt: String = "") {
        stopActiveLoops()
        scope.launch {
            val prefs = settings.preferences.first()
            _state.value = ChatUiState(
                convId = "",
                isNewDraft = true,
                draftText = initialPrompt,
                selectedProvider = prefs.selectedProvider,
                selectedModel = prefs.modelFor(prefs.selectedProvider),
                selectedEffort = prefs.effortFor(prefs.selectedProvider),
                selectedApproval = prefs.approvalFor(prefs.selectedProvider),
                selectedWorkspace = prefs.selectedWorkspace,
                showThinking = prefs.showThinking,
                showTools = prefs.showTools,
                modelCatalogs = _state.value.modelCatalogs,
                workspaces = _state.value.workspaces,
            )
            loadCatalogsAndWorkspaces()
        }
    }

    fun updateDraft(text: String) {
        _state.update { it.copy(draftText = text) }
        val atMatch = Regex("(?:^|\\s)@([^\\s@]*)$").find(text)
        if (atMatch != null) {
            val q = atMatch.groupValues[1]
            mentionJob?.cancel()
            mentionJob = scope.launch {
                delay(140L)
                val s = _state.value
                runCatching { repo.api.listFiles(s.convId, query = q, cwd = s.selectedWorkspace, scope = "all") }
                    .onSuccess { listing ->
                        _state.update { it.copy(mentionSuggestions = listing.files.take(6)) }
                    }
            }
        } else if (_state.value.mentionSuggestions.isNotEmpty()) {
            mentionJob?.cancel()
            _state.update { it.copy(mentionSuggestions = emptyList()) }
        }
    }

    fun applyMentionSelection(file: com.cybrdelic.antigravity.core.model.FileEntry) {
        val current = _state.value.draftText
        val token = "@${file.relPath.ifBlank { file.name }} "
        val replaced = Regex("(?:^|\\s)@[^\\s@]*$").replace(current) { m ->
            val prefix = if (m.value.startsWith(" ")) " " else ""
            prefix + token
        }
        _state.update {
            it.copy(
                draftText = replaced,
                mentionSuggestions = emptyList(),
            )
        }
        addAttachmentPath(file.path.ifBlank { file.relPath }, file.name)
    }

    fun toggleFind() = _state.update {
        if (it.findVisible) it.copy(findVisible = false, findQuery = "")
        else it.copy(findVisible = true)
    }

    fun updateFindQuery(q: String) = _state.update { it.copy(findQuery = q) }

    fun proceedWithPlan(artifact: ArtifactMeta) {
        _state.update { it.copy(draftText = "Proceed with ${artifact.title.ifBlank { artifact.name }}.") }
        sendCurrentDraft()
    }

    fun prefillRequestChanges(artifact: ArtifactMeta) {
        _state.update {
            it.copy(draftText = "Changes requested for ${artifact.title.ifBlank { artifact.name }}: ")
        }
    }

    fun removeAttachment(path: String) = _state.update {
        it.copy(attachments = it.attachments.filterNot { a -> a.path == path })
    }

    fun addAttachmentPath(path: String, name: String) = _state.update {
        if (it.attachments.any { a -> a.path == path }) it
        else it.copy(attachments = it.attachments + ComposerAttachment(path = path, name = name))
    }

    fun uploadAttachment(fileName: String, mimeType: String, contentLength: Long, openStream: () -> InputStream) {
        val cid = _state.value.convId
        _state.update { it.copy(uploadingAttachment = true, error = null) }
        scope.launch {
            runCatching {
                repo.api.uploadFileStreaming(
                    convId = cid,
                    fileName = fileName,
                    mimeType = mimeType,
                    contentLength = contentLength,
                    openStream = openStream,
                )
            }.onSuccess { uploaded ->
                _state.update {
                    it.copy(
                        uploadingAttachment = false,
                        attachments = it.attachments + ComposerAttachment(
                            path = uploaded.path,
                            name = uploaded.name.ifEmpty { fileName },
                            sizeBytes = uploaded.sizeBytes,
                        ),
                    )
                }
            }.onFailure { err ->
                _state.update { it.copy(uploadingAttachment = false, error = err.message ?: "Upload failed") }
            }
        }
    }

    fun sendCurrentDraft(mode: String = "send") {
        val snap = _state.value
        val prompt = snap.draftText.trim()
        val atts = snap.attachments
        if (prompt.isEmpty() && atts.isEmpty()) return

        // Handle `/btw <question>` shortcut inline
        if (prompt.startsWith("/btw ", ignoreCase = true)) {
            val q = prompt.removePrefix("/btw ").trim()
            if (q.isNotEmpty()) {
                _state.update { it.copy(draftText = "") }
                askBtw(q)
                return
            }
        }

        if (snap.isNewDraft || snap.convId.isEmpty()) {
            createAndSend(prompt, atts)
            return
        }

        // If user chose queue mode while agent is running
        if (mode == "queue") {
            _state.update { it.copy(draftText = "", attachments = emptyList()) }
            scope.launch {
                runCatching { repo.api.enqueueMessage(snap.convId, prompt, mode = "send") }
                    .onSuccess { q -> _state.update { it.copy(queue = q, toast = "Added to queue") } }
                    .onFailure { err -> _state.update { it.copy(draftText = prompt, error = err.message) } }
            }
            return
        }

        val optId = "opt_${System.currentTimeMillis()}"
        _state.update { ChatReducer.appendOptimisticUserMessage(it, prompt, atts, optId) }

        scope.launch {
            runCatching {
                repo.api.sendMessage(
                    convId = snap.convId,
                    prompt = prompt,
                    attachments = atts.map { it.path },
                    model = snap.selectedModel,
                    effort = snap.selectedEffort,
                    approvalMode = snap.selectedApproval,
                    mode = mode,
                )
            }.onSuccess {
                _state.update { it.copy(isSending = false) }
                refreshTranscript(forceFresh = true)
            }.onFailure { err ->
                _state.update {
                    ChatReducer.rollbackOptimisticMessage(
                        state = it,
                        optimisticId = optId,
                        restorePrompt = prompt,
                        restoreAttachments = atts,
                        errorMessage = err.message ?: "Failed to send message",
                    )
                }
            }
        }
    }

    private fun createAndSend(prompt: String, atts: List<ComposerAttachment>) {
        val snap = _state.value
        val optId = "opt_${System.currentTimeMillis()}"
        _state.update { ChatReducer.appendOptimisticUserMessage(it, prompt, atts, optId) }
        scope.launch {
            runCatching {
                repo.api.createConversation(
                    prompt = prompt,
                    provider = snap.selectedProvider,
                    model = snap.selectedModel,
                    effort = snap.selectedEffort,
                    approvalMode = snap.selectedApproval,
                    cwd = snap.selectedWorkspace,
                    attachments = atts.map { it.path },
                )
            }.onSuccess { created ->
                if (created != null && created.id.isNotBlank()) {
                    _state.update { it.copy(convId = created.id, isNewDraft = false, conversation = created, isSending = false) }
                    startLiveLoops(created.id)
                    refreshTranscript(forceFresh = true)
                    repo.refreshFeed(forceFresh = true)
                } else {
                    _state.update { it.copy(isSending = false, error = "Bridge did not return a conversation ID") }
                }
            }.onFailure { err ->
                _state.update {
                    ChatReducer.rollbackOptimisticMessage(
                        state = it,
                        optimisticId = optId,
                        restorePrompt = prompt,
                        restoreAttachments = atts,
                        errorMessage = err.message ?: "Failed to create conversation",
                    )
                }
            }
        }
    }

    fun continueStoppedTurn() {
        val cid = _state.value.convId
        if (cid.isEmpty()) return
        _state.update { it.copy(draftText = "Continue from where you stopped.") }
        sendCurrentDraft()
    }

    fun stopTurn() {
        val cid = _state.value.convId
        if (cid.isEmpty()) return
        scope.launch {
            runCatching { repo.api.stopTurn(cid) }
                .onSuccess {
                    _state.update { it.copy(toast = "Stopping turn\u2026") }
                    refreshTranscript(forceFresh = true)
                }
                .onFailure { err -> _state.update { it.copy(error = err.message) } }
        }
    }

    fun resolvePermission(requestId: String, optionId: String? = null, cancelled: Boolean = false, answers: JsonObject? = null) {
        val cid = _state.value.convId
        if (cid.isEmpty()) return
        scope.launch {
            runCatching {
                repo.api.resolvePermission(cid, requestId, optionId, cancelled, answers)
            }.onSuccess {
                refreshTranscript(forceFresh = true)
            }.onFailure { err ->
                _state.update { it.copy(error = err.message ?: "Failed to submit response") }
            }
        }
    }

    fun runSlashCommand(command: String, args: String = "") {
        val cid = _state.value.convId
        if (cid.isEmpty()) return
        scope.launch {
            runCatching { repo.api.runSlashCommand(cid, command, args) }
                .onSuccess {
                    _state.update { it.copy(toast = "Ran /$command") }
                    refreshTranscript(forceFresh = true)
                }
                .onFailure { err -> _state.update { it.copy(error = err.message) } }
        }
    }

    fun refreshTranscript(forceFresh: Boolean = false) {
        val cid = _state.value.convId
        if (cid.isEmpty()) return
        scope.launch {
            runCatching { repo.loadTranscript(cid, allowNotModified = !forceFresh && _state.value.items.isNotEmpty()) }
                .onSuccess { res ->
                    if (res is ConditionalResult.Fresh) {
                        _state.update { ChatReducer.applyTranscript(it, res.data) }
                    } else {
                        _state.update { it.copy(isLoading = false) }
                    }
                }
                .onFailure { err ->
                    _state.update { it.copy(isLoading = false, error = err.message ?: "Failed to load transcript") }
                }
        }
    }

    fun loadOlderTurns() {
        val s = _state.value
        if (s.convId.isEmpty() || s.olderCursor.isEmpty() || s.isLoadingOlder) return
        _state.update { it.copy(isLoadingOlder = true) }
        scope.launch {
            runCatching { repo.loadTranscript(s.convId, allowNotModified = false, cursor = s.olderCursor) }
                .onSuccess { res ->
                    if (res is ConditionalResult.Fresh) {
                        _state.update { ChatReducer.applyTranscript(it, res.data, prependOlder = true) }
                    } else {
                        _state.update { it.copy(isLoadingOlder = false) }
                    }
                }
                .onFailure { err ->
                    _state.update { it.copy(isLoadingOlder = false, error = err.message) }
                }
        }
    }

    fun toggleActivity(itemId: String) = _state.update { ChatReducer.toggleActivity(it, itemId) }

    fun setProvider(provider: String) {
        val norm = Formatters.normalizeProviderKey(provider)
        scope.launch {
            val prefs = settings.preferences.first()
            settings.setSelectedProvider(norm)
            _state.update {
                it.copy(
                    selectedProvider = norm,
                    selectedModel = prefs.modelFor(norm),
                    selectedEffort = prefs.effortFor(norm),
                    selectedApproval = prefs.approvalFor(norm),
                )
            }
        }
    }

    fun setWorkspace(path: String) {
        scope.launch { settings.setSelectedWorkspace(path) }
        _state.update { it.copy(selectedWorkspace = path) }
    }

    fun applyModelAndMode(model: String, effort: String, approval: String) {
        val s = _state.value
        _state.update {
            it.copy(
                selectedModel = model,
                selectedEffort = effort,
                selectedApproval = approval,
                modal = ChatModal.None,
            )
        }
        scope.launch {
            settings.setProviderDefaults(s.selectedProvider, model = model, effort = effort, approval = approval)
            if (!s.isNewDraft && s.convId.isNotEmpty()) {
                runCatching {
                    repo.api.patchConversation(s.convId, model = model, effort = effort, approvalMode = approval)
                }
            }
        }
    }

    fun renameConversation(newTitle: String) {
        val cid = _state.value.convId
        if (cid.isEmpty() || newTitle.isBlank()) return
        scope.launch {
            runCatching { repo.api.patchConversation(cid, title = newTitle.trim()) }
                .onSuccess {
                    _state.update {
                        it.copy(
                            conversation = it.conversation?.copy(title = newTitle.trim()),
                            toast = "Renamed",
                        )
                    }
                    repo.refreshFeed(forceFresh = true)
                }
                .onFailure { err -> _state.update { it.copy(error = err.message) } }
        }
    }

    fun togglePinned() {
        val conv = _state.value.conversation ?: return
        scope.launch {
            runCatching { repo.api.patchConversation(conv.id, pinned = !conv.pinned) }
                .onSuccess {
                    _state.update { it.copy(conversation = conv.copy(pinned = !conv.pinned)) }
                    repo.refreshFeed(forceFresh = true)
                }
        }
    }

    fun toggleStarred() {
        val conv = _state.value.conversation ?: return
        scope.launch {
            runCatching { repo.api.patchConversation(conv.id, starred = !conv.starred) }
                .onSuccess {
                    _state.update { it.copy(conversation = conv.copy(starred = !conv.starred)) }
                    repo.refreshFeed(forceFresh = true)
                }
        }
    }

    fun toggleArchived(onComplete: () -> Unit = {}) {
        val conv = _state.value.conversation ?: return
        scope.launch {
            runCatching { repo.api.patchConversation(conv.id, archived = !conv.archived) }
                .onSuccess {
                    repo.refreshFeed(forceFresh = true)
                    onComplete()
                }
        }
    }

    fun deleteConversation(onDeleted: () -> Unit) {
        val cid = _state.value.convId
        if (cid.isEmpty()) return
        scope.launch {
            runCatching { repo.api.deleteConversation(cid) }
                .onSuccess {
                    repo.refreshFeed(forceFresh = true)
                    onDeleted()
                }
                .onFailure { err -> _state.update { it.copy(error = err.message) } }
        }
    }

    fun forkConversation(prompt: String = "", onOpened: (String) -> Unit) {
        val cid = _state.value.convId
        if (cid.isEmpty()) return
        scope.launch {
            runCatching { repo.api.forkConversation(cid, prompt) }
                .onSuccess { obj ->
                    val newId = obj["conversation"]?.toString().orEmpty()
                    repo.refreshFeed(forceFresh = true)
                    if (newId.isNotEmpty()) {
                        val extracted = runCatching {
                            com.cybrdelic.antigravity.core.model.BridgeJson.parseConversationItem(
                                obj["conversation"] as kotlinx.serialization.json.JsonObject,
                            ).id
                        }.getOrDefault("")
                        if (extracted.isNotEmpty()) onOpened(extracted)
                    }
                }
                .onFailure { err -> _state.update { it.copy(error = err.message) } }
        }
    }

    fun handoffConversation(targetProvider: String, targetModel: String, prompt: String, onOpened: (String) -> Unit) {
        val cid = _state.value.convId
        if (cid.isEmpty()) return
        scope.launch {
            runCatching { repo.api.handoffConversation(cid, targetProvider, targetModel, prompt) }
                .onSuccess { obj ->
                    _state.update { it.copy(modal = ChatModal.None) }
                    repo.refreshFeed(forceFresh = true)
                    val newId = runCatching {
                        com.cybrdelic.antigravity.core.model.BridgeJson.parseConversationItem(
                            obj["conversation"] as kotlinx.serialization.json.JsonObject,
                        ).id
                    }.getOrDefault("")
                    if (newId.isNotEmpty()) onOpened(newId)
                }
                .onFailure { err -> _state.update { it.copy(error = err.message) } }
        }
    }

    // --------------------------------------------------- QUEUE ACTIONS ----

    fun setQueuePaused(paused: Boolean) {
        val cid = _state.value.convId
        if (cid.isEmpty()) return
        scope.launch {
            runCatching { repo.api.setQueuePaused(cid, paused) }
                .onSuccess { q -> _state.update { it.copy(queue = q) } }
        }
    }

    fun clearQueue() {
        val cid = _state.value.convId
        if (cid.isEmpty()) return
        scope.launch {
            runCatching { repo.api.clearQueue(cid) }
                .onSuccess { q -> _state.update { it.copy(queue = q) } }
        }
    }

    fun removeQueueItem(qid: String) {
        val cid = _state.value.convId
        if (cid.isEmpty()) return
        scope.launch {
            runCatching { repo.api.removeQueueItem(cid, qid) }
                .onSuccess { refreshTranscript(forceFresh = true) }
        }
    }

    fun steerQueueItem(qid: String) {
        val cid = _state.value.convId
        if (cid.isEmpty()) return
        scope.launch {
            runCatching { repo.api.updateQueueItem(cid, qid, action = "steer") }
                .onSuccess { refreshTranscript(forceFresh = true) }
        }
    }

    // --------------------------------------------------- MODALS & INSPECTORS ----

    fun openModal(modal: ChatModal) {
        taskLogJob?.cancel()
        val recent = if (modal == ChatModal.ThreadSwitcher) repo.feed.value.conversations.take(20) else _state.value.recentConversations
        _state.update { it.copy(modal = modal, recentConversations = recent) }
        when (modal) {
            is ChatModal.ModelPicker -> loadCatalogsAndWorkspaces()
            is ChatModal.ToolInspector -> if (modal.step.stepId.isNotEmpty() && (modal.step.argsTruncated || modal.step.outputTruncated)) {
                fetchFullStep(modal.step)
            }
            is ChatModal.LiveTaskLog -> startTailingTaskLog(modal.taskId, modal.title)
            is ChatModal.SubagentDetail -> fetchSubagentTranscript(modal.subagent)
            is ChatModal.ArtifactPreview -> fetchArtifact(modal.artifact)
            else -> Unit
        }
    }

    fun dismissModal() {
        taskLogJob?.cancel()
        _state.update { it.copy(modal = ChatModal.None) }
    }

    fun clearToast() = _state.update { it.copy(toast = null) }

    fun askBtw(question: String) {
        if (question.isBlank()) return
        _state.update { it.copy(modal = ChatModal.Btw, btwLoading = true, btwResult = null) }
        scope.launch {
            runCatching { repo.api.sendBtw(_state.value.convId.ifEmpty { null }, question) }
                .onSuccess { res -> _state.update { it.copy(btwLoading = false, btwResult = res) } }
                .onFailure { err ->
                    _state.update {
                        it.copy(
                            btwLoading = false,
                            btwResult = com.cybrdelic.antigravity.core.model.BtwResult(ok = false, error = err.message ?: "Failed"),
                        )
                    }
                }
        }
    }

    private fun fetchFullStep(step: ToolCallItem) {
        val cid = _state.value.convId
        if (cid.isEmpty()) return
        _state.update { it.copy(modal = ChatModal.ToolInspector(step, loading = true)) }
        scope.launch {
            runCatching { repo.api.getFullStepDetail(cid, step.stepId) }
                .onSuccess { full ->
                    _state.update {
                        if (it.modal is ChatModal.ToolInspector) it.copy(modal = ChatModal.ToolInspector(step, full, loading = false)) else it
                    }
                }
                .onFailure {
                    _state.update {
                        if (it.modal is ChatModal.ToolInspector) it.copy(modal = ChatModal.ToolInspector(step, loading = false)) else it
                    }
                }
        }
    }

    private fun fetchSubagentTranscript(subagent: SubagentItem) {
        val cid = _state.value.convId
        if (cid.isEmpty()) return
        scope.launch {
            runCatching { repo.api.getSubagentTranscript(cid, subagent.id) }
                .onSuccess { tr ->
                    _state.update {
                        if (it.modal is ChatModal.SubagentDetail) it.copy(modal = ChatModal.SubagentDetail(subagent, tr, loading = false)) else it
                    }
                }
                .onFailure {
                    _state.update {
                        if (it.modal is ChatModal.SubagentDetail) it.copy(modal = ChatModal.SubagentDetail(subagent, null, loading = false)) else it
                    }
                }
        }
    }

    private fun fetchArtifact(artifact: ArtifactMeta) {
        val cid = _state.value.convId
        if (cid.isEmpty()) return
        scope.launch {
            runCatching { repo.api.getArtifactContent(cid, artifact.name.ifEmpty { artifact.fileName }) }
                .onSuccess { text ->
                    _state.update {
                        if (it.modal is ChatModal.ArtifactPreview) it.copy(modal = ChatModal.ArtifactPreview(artifact, text, loading = false)) else it
                    }
                }
                .onFailure { err ->
                    _state.update {
                        if (it.modal is ChatModal.ArtifactPreview) it.copy(modal = ChatModal.ArtifactPreview(artifact, "Error: ${err.message}", loading = false)) else it
                    }
                }
        }
    }

    private fun startTailingTaskLog(taskId: String, title: String) {
        val cid = _state.value.convId
        if (cid.isEmpty()) return
        taskLogJob?.cancel()
        taskLogJob = scope.launch {
            var offset = -1L
            val buf = StringBuilder()
            while (isActive) {
                val chunk = runCatching { repo.api.getTaskLog(cid, taskId, offset) }.getOrNull()
                if (chunk != null) {
                    if (offset < 0L) buf.clear()
                    if (chunk.content.isNotEmpty()) buf.append(chunk.content)
                    offset = chunk.nextOffset
                    _state.update {
                        if (it.modal is ChatModal.LiveTaskLog) {
                            it.copy(modal = ChatModal.LiveTaskLog(taskId, title, buf.toString(), chunk.running))
                        } else it
                    }
                    if (!chunk.running) break
                }
                delay(1500L)
            }
        }
    }

    private fun loadCatalogsAndCommands(convId: String) {
        loadCatalogsAndWorkspaces()
        scope.launch {
            runCatching { repo.api.getConversationCommands(convId) }
                .onSuccess { res ->
                    _state.update { it.copy(slashCommands = res.commands, revertPoints = res.revertPoints) }
                }
        }
    }

    private fun loadCatalogsAndWorkspaces(force: Boolean = false) {
        if (!force && _state.value.modelCatalogs.isNotEmpty() && _state.value.workspaces.isNotEmpty()) return
        scope.launch {
            if (force || _state.value.modelCatalogs.isEmpty()) {
                runCatching { repo.api.getProviderModels() }
                    .onSuccess { list -> _state.update { it.copy(modelCatalogs = list) } }
            }
            if (force || _state.value.workspaces.isEmpty()) {
                runCatching { repo.api.listWorkspaces() }
                    .onSuccess { ws -> _state.update { it.copy(workspaces = ws.workspaces) } }
            }
        }
    }

    private fun startLiveLoops(convId: String) {
        sseJob = scope.launch {
            repo.observeEvents(convId).collect { ev ->
                when (ev) {
                    is BridgeEvent.TextDelta -> if (ev.convId == convId) {
                        _state.update { ChatReducer.applyTextDelta(it, ev.delta) }
                    }
                    is BridgeEvent.TranscriptDirty -> if (ev.convId == convId || ev.convId.isEmpty()) {
                        refreshTranscript(forceFresh = true)
                    }
                    is BridgeEvent.TurnCompleted -> if (ev.convId == convId) {
                        refreshTranscript(forceFresh = true)
                    }
                    is BridgeEvent.PermissionRequest -> if (ev.convId == convId) {
                        refreshTranscript(forceFresh = true)
                    }
                    else -> Unit
                }
            }
        }
        // Live elapsed timer runs inside ChatHeaderStatusLine to avoid recomposing the whole transcript every second.
    }

    private fun stopActiveLoops() {
        sseJob?.cancel()
        tickJob?.cancel()
        taskLogJob?.cancel()
        sseJob = null
        tickJob = null
        taskLogJob = null
    }

    fun close() {
        stopActiveLoops()
        scope.cancel()
    }
}

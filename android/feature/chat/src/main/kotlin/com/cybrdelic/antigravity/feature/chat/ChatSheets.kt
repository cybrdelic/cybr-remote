package com.cybrdelic.antigravity.feature.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cybrdelic.antigravity.core.design.CybrActionRow
import com.cybrdelic.antigravity.core.design.CybrChip
import com.cybrdelic.antigravity.core.design.CybrCodeWell
import com.cybrdelic.antigravity.core.design.CybrDestructiveButton
import com.cybrdelic.antigravity.core.design.CybrDiagRow
import com.cybrdelic.antigravity.core.design.CybrHairline
import com.cybrdelic.antigravity.core.design.CybrMarkdownText
import com.cybrdelic.antigravity.core.design.CybrPrimaryButton
import com.cybrdelic.antigravity.core.design.CybrSecondaryButton
import com.cybrdelic.antigravity.core.design.CybrSectionHeader
import com.cybrdelic.antigravity.core.design.CybrSheetScaffold
import com.cybrdelic.antigravity.core.design.CybrStatusDot
import com.cybrdelic.antigravity.core.design.CybrTextField
import com.cybrdelic.antigravity.core.design.LocalCybrPalette
import com.cybrdelic.antigravity.core.model.Formatters

@Composable
internal fun ChatModalHost(
    state: ChatUiState,
    resolveUrl: (String) -> String,
    onDismiss: () -> Unit,
    onOpenFiles: () -> Unit,
    onOpenDiffs: () -> Unit,
    onOpenTerminal: () -> Unit,
    onOpenMacros: () -> Unit,
    onOpenMedia: (List<com.cybrdelic.antigravity.core.model.MediaItem>, Int) -> Unit,
    onJumpToTurnIndex: (Int) -> Unit,
    onOpenConversationById: (String) -> Unit,
    onBackAfterDelete: () -> Unit,
    vm: ChatViewModel,
) {
    if (state.modal == ChatModal.None) return

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.48f))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(modifier = Modifier.clickable(enabled = false) {}) {
            when (val m = state.modal) {
                ChatModal.None -> Unit
                ChatModal.Overview -> OverviewSheet(state, onDismiss, onOpenFiles, onOpenDiffs, onOpenTerminal, onOpenMedia, vm)
                ChatModal.Manage -> ManageConversationSheet(state, onDismiss, onOpenMacros, onOpenConversationById, onBackAfterDelete, vm)
                ChatModal.ModelPicker -> ModelPickerSheet(state, onDismiss, vm)
                ChatModal.Queue -> QueueSheet(state, onDismiss, vm)
                ChatModal.Subagents -> SubagentsSheet(state, onDismiss, onOpenConversationById, vm)
                ChatModal.Btw -> BtwSheet(state, onDismiss, vm)
                ChatModal.Handoff -> HandoffSheet(state, onDismiss, onOpenConversationById, vm)
                ChatModal.TurnJumper -> TurnJumperSheet(state, onDismiss) { idx -> onDismiss(); onJumpToTurnIndex(idx) }
                ChatModal.ThreadSwitcher -> ThreadSwitcherSheet(state, onDismiss, onOpenConversationById)
                is ChatModal.ToolInspector -> ToolInspectorSheet(m, onDismiss)
                is ChatModal.LiveTaskLog -> LiveTaskLogSheet(m, onDismiss)
                is ChatModal.SubagentDetail -> SubagentDetailSheet(m, onDismiss)
                is ChatModal.ArtifactPreview -> ArtifactPreviewSheet(m, state.convId, resolveUrl, onOpenMedia, onDismiss)
            }
        }
    }
}

@Composable
private fun OverviewSheet(
    state: ChatUiState,
    onDismiss: () -> Unit,
    onOpenFiles: () -> Unit,
    onOpenDiffs: () -> Unit,
    onOpenTerminal: () -> Unit,
    onOpenMedia: (List<com.cybrdelic.antigravity.core.model.MediaItem>, Int) -> Unit,
    vm: ChatViewModel,
) {
    CybrSheetScaffold(title = "Conversation Overview", onDismiss = onDismiss) {
        Column(modifier = Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
            val ctx = state.context
            if (ctx != null) {
                CybrSectionHeader("Session")
                CybrDiagRow("Model", Formatters.formatModelHuman(ctx.activeModel.ifEmpty { state.selectedModel }))
                CybrDiagRow("Context", "${Formatters.formatTokensCompact(ctx.contextUsedTokens)} / ${Formatters.formatTokensCompact(ctx.contextLimitTokens)} (${ctx.contextPct.toInt()}%)")
                CybrDiagRow("Input / Output", "${Formatters.formatTokensCompact(ctx.cumulativeInputTokens)} / ${Formatters.formatTokensCompact(ctx.cumulativeOutputTokens)}")
                if (ctx.cacheReadTokens > 0) {
                    CybrDiagRow("Cache read", Formatters.formatTokensCompact(ctx.cacheReadTokens))
                }
            }

            CybrSectionHeader("Tools & Workspace")
            CybrActionRow(title = "Workspace Files", trailingText = "Browse", onClick = onOpenFiles)
            CybrActionRow(
                title = "Changes & Git Diff",
                trailingText = if (state.filesChanged.isNotEmpty()) "${state.filesChanged.size} files" else "Review",
                onClick = onOpenDiffs,
            )
            CybrActionRow(title = "PC Terminal", trailingText = "Shell", onClick = onOpenTerminal)
            CybrActionRow(
                title = "Find in Chat",
                trailingText = "Search",
                onClick = { onDismiss(); vm.toggleFind() },
            )
            CybrActionRow(
                title = "Jump to Turn",
                trailingText = "${state.items.size} turns",
                onClick = { vm.openModal(ChatModal.TurnJumper) },
            )
            CybrActionRow(
                title = "Switch Conversation",
                onClick = { vm.openModal(ChatModal.ThreadSwitcher) },
            )
            if (state.subagents.isNotEmpty()) {
                CybrActionRow(
                    title = "Subagents",
                    trailingText = "${state.subagents.size}",
                    onClick = { vm.openModal(ChatModal.Subagents) },
                )
            }
            if (state.queue.items.isNotEmpty()) {
                CybrActionRow(
                    title = "Message Queue",
                    trailingText = "${state.queue.items.size}",
                    onClick = { vm.openModal(ChatModal.Queue) },
                )
            }
            if (state.media.isNotEmpty()) {
                CybrActionRow(
                    title = "Media Gallery",
                    trailingText = "${state.media.size} items",
                    onClick = { onDismiss(); onOpenMedia(state.media, 0) },
                )
            }
            if (state.artifacts.isNotEmpty()) {
                CybrSectionHeader("Artifacts")
                state.artifacts.forEach { art ->
                    CybrActionRow(
                        title = art.title.ifEmpty { art.name.ifEmpty { art.fileName } },
                        trailingText = art.kind,
                        onClick = { vm.openModal(ChatModal.ArtifactPreview(art)) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ManageConversationSheet(
    state: ChatUiState,
    onDismiss: () -> Unit,
    onOpenMacros: () -> Unit,
    onOpenConversationById: (String) -> Unit,
    onBackAfterDelete: () -> Unit,
    vm: ChatViewModel,
) {
    val p = LocalCybrPalette.current
    val conv = state.conversation
    var renameText by remember(conv?.title) { mutableStateOf(conv?.displayTitle().orEmpty()) }
    var confirmDelete by remember { mutableStateOf(false) }

    CybrSheetScaffold(title = "Manage Conversation", onDismiss = onDismiss) {
        Column(modifier = Modifier.heightIn(max = 540.dp).verticalScroll(rememberScrollState())) {
            if (conv?.canRename == true) {
                CybrSectionHeader("Title")
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CybrTextField(
                        value = renameText,
                        onValueChange = { renameText = it },
                        placeholder = "Conversation title",
                        modifier = Modifier.weight(1f),
                    )
                    CybrSecondaryButton(text = "Save", onClick = { vm.renameConversation(renameText); onDismiss() })
                }
            }

            CybrSectionHeader("Actions")
            CybrActionRow(
                title = "Model & Permissions",
                trailingText = "${Formatters.formatModelHuman(state.selectedModel)} \u00b7 ${Formatters.approvalModeShortLabel(state.selectedApproval)}",
                onClick = { vm.openModal(ChatModal.ModelPicker) },
            )
            CybrActionRow(title = "Ask Side Question (/btw)", onClick = { vm.openModal(ChatModal.Btw) })
            CybrActionRow(title = "Prompt Macros", onClick = onOpenMacros)
            if (conv != null) {
                CybrActionRow(
                    title = if (conv.pinned) "Unpin Conversation" else "Pin to Top",
                    onClick = { vm.togglePinned(); onDismiss() },
                )
                CybrActionRow(
                    title = if (conv.starred) "Remove Star" else "Star Conversation",
                    onClick = { vm.toggleStarred(); onDismiss() },
                )
                if (conv.canFork) {
                    CybrActionRow(
                        title = "Fork Conversation",
                        onClick = { vm.forkConversation(onOpened = onOpenConversationById) },
                    )
                }
                CybrActionRow(
                    title = "Handoff to Another Provider",
                    onClick = { vm.openModal(ChatModal.Handoff) },
                )
                if (conv.canArchive) {
                    CybrActionRow(
                        title = if (conv.archived) "Unarchive" else "Archive Conversation",
                        onClick = { vm.toggleArchived(onComplete = onBackAfterDelete) },
                    )
                }
                if (conv.canDelete) {
                    Spacer(Modifier.height(6.dp))
                    if (!confirmDelete) {
                        CybrActionRow(
                            title = "Delete Conversation",
                            titleColor = p.red,
                            onClick = { confirmDelete = true },
                        )
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CybrDestructiveButton(
                                text = "Confirm Delete",
                                onClick = { vm.deleteConversation(onBackAfterDelete) },
                                modifier = Modifier.weight(1f),
                            )
                            CybrSecondaryButton(
                                text = "Cancel",
                                onClick = { confirmDelete = false },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModelPickerSheet(state: ChatUiState, onDismiss: () -> Unit, vm: ChatViewModel) {
    val provKey = Formatters.normalizeProviderKey(state.selectedProvider)
    val catalog = state.modelCatalogs.firstOrNull { Formatters.normalizeProviderKey(it.id) == provKey }
    var chosenModel by remember(state.selectedModel) { mutableStateOf(state.selectedModel) }
    var chosenEffort by remember(state.selectedEffort) { mutableStateOf(state.selectedEffort) }
    var chosenApproval by remember(state.selectedApproval) { mutableStateOf(state.selectedApproval) }

    CybrSheetScaffold(title = "Model & Permissions", onDismiss = onDismiss) {
        Column(modifier = Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
            CybrSectionHeader("Approval Mode")
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf("ask" to "Ask", "auto" to "Auto Edits", "plan" to "Plan Only", "yolo" to "YOLO").forEach { (id, lbl) ->
                    CybrChip(
                        label = lbl,
                        selected = Formatters.normalizeApprovalMode(chosenApproval) == id,
                        onClick = { chosenApproval = id },
                    )
                }
            }

            CybrSectionHeader("Reasoning Effort")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("low", "medium", "high", "xhigh").forEach { eff ->
                    CybrChip(
                        label = eff.replaceFirstChar { it.uppercase() },
                        selected = chosenEffort.equals(eff, true),
                        onClick = { chosenEffort = eff },
                    )
                }
            }

            CybrSectionHeader("Model")
            val models = catalog?.models.orEmpty()
            if (models.isEmpty()) {
                CybrTextField(value = chosenModel, onValueChange = { chosenModel = it }, placeholder = "Model ID")
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    models.forEach { m ->
                        CybrActionRow(
                            title = m.label.ifEmpty { Formatters.formatModelHuman(m.id) },
                            subtitle = m.description,
                            trailingText = if (chosenModel == m.id) "Selected" else null,
                            trailingColor = LocalCybrPalette.current.accentText,
                            onClick = { chosenModel = m.id },
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            CybrPrimaryButton(
                text = "Apply",
                onClick = { vm.applyModelAndMode(chosenModel, chosenEffort, chosenApproval) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun QueueSheet(state: ChatUiState, onDismiss: () -> Unit, vm: ChatViewModel) {
    val p = LocalCybrPalette.current
    CybrSheetScaffold(title = "Message Queue", onDismiss = onDismiss) {
        Column(modifier = Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CybrSecondaryButton(
                    text = if (state.queue.paused) "Resume Queue" else "Pause Queue",
                    onClick = { vm.setQueuePaused(!state.queue.paused) },
                    modifier = Modifier.weight(1f),
                )
                if (state.queue.items.isNotEmpty()) {
                    CybrDestructiveButton(text = "Clear", onClick = vm::clearQueue)
                }
            }
            Spacer(Modifier.height(10.dp))
            if (state.queue.items.isEmpty()) {
                Text("Queue is empty.", color = p.muted, fontSize = 13.sp)
            } else {
                state.queue.items.forEach { q ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(q.text, color = p.ink, fontSize = 13.sp, maxLines = 3)
                            if (q.lastError.isNotBlank()) {
                                Text(q.lastError, color = p.red, fontSize = 11.5.sp)
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        CybrChip(label = "Steer", selected = false, onClick = { vm.steerQueueItem(q.id) })
                        Spacer(Modifier.width(4.dp))
                        CybrChip(label = "\u00d7", selected = false, onClick = { vm.removeQueueItem(q.id) })
                    }
                    CybrHairline()
                }
            }
        }
    }
}

@Composable
private fun SubagentsSheet(
    state: ChatUiState,
    onDismiss: () -> Unit,
    onOpenConversationById: (String) -> Unit,
    vm: ChatViewModel,
) {
    val p = LocalCybrPalette.current
    CybrSheetScaffold(title = "Subagents (${state.subagents.size})", onDismiss = onDismiss) {
        Column(modifier = Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
            state.subagents.forEach { sa ->
                val live = sa.derivedState.equals("running", true)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (sa.id.isNotBlank()) vm.openModal(ChatModal.SubagentDetail(sa))
                        }
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CybrStatusDot(if (live) p.green else p.faint)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(sa.role.ifEmpty { sa.typeName.ifEmpty { "Subagent" } }, color = p.ink, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                        val detail = sa.focus.ifEmpty { sa.replySnippet.ifEmpty { sa.promptPreview } }
                        if (detail.isNotBlank()) Text(detail, color = p.muted, fontSize = 12.sp, maxLines = 2)
                    }
                    Text("${sa.stepCount} steps", color = p.faint, fontSize = 11.5.sp)
                }
                CybrHairline()
            }
        }
    }
}

@Composable
private fun SubagentDetailSheet(modal: ChatModal.SubagentDetail, onDismiss: () -> Unit) {
    val p = LocalCybrPalette.current
    CybrSheetScaffold(title = modal.subagent.role.ifEmpty { "Subagent Transcript" }, onDismiss = onDismiss) {
        Column(modifier = Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (modal.loading) {
                Text("Loading subagent transcript\u2026", color = p.muted, fontSize = 13.sp)
            } else {
                val items = modal.transcript?.items.orEmpty()
                if (items.isEmpty()) {
                    Text(modal.subagent.replySnippet.ifEmpty { "No transcript entries yet." }, color = p.muted, fontSize = 13.sp)
                } else {
                    items.forEach { it ->
                        Text(
                            text = if (it.kind == "user") "Prompt" else "Assistant",
                            color = p.faint,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        CybrMarkdownText(markdown = it.text)
                        CybrHairline()
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolInspectorSheet(modal: ChatModal.ToolInspector, onDismiss: () -> Unit) {
    val p = LocalCybrPalette.current
    val step = modal.step
    val args = modal.fullDetail?.args?.takeIf { it.isNotBlank() } ?: step.args
    val output = modal.fullDetail?.output?.takeIf { it.isNotBlank() } ?: step.output
    val diff = modal.fullDetail?.diffSnippet?.takeIf { it.isNotBlank() } ?: step.diffSnippet

    CybrSheetScaffold(title = step.label.ifEmpty { step.kind.ifEmpty { "Tool Step" } }, onDismiss = onDismiss) {
        SelectionContainer {
        Column(modifier = Modifier.heightIn(max = 540.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (step.commandLine.isNotBlank()) {
                CybrSectionHeader("Command")
                CybrCodeWell {
                    Text(step.commandLine, color = p.ink, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                }
            }
            if (args.isNotBlank()) {
                CybrSectionHeader("Arguments")
                CybrCodeWell {
                    Text(args, color = p.muted, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace)
                }
            }
            if (diff.isNotBlank()) {
                CybrSectionHeader("Diff")
                CybrCodeWell {
                    Text(diff, color = p.ink, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace)
                }
            }
            if (output.isNotBlank()) {
                CybrSectionHeader("Output")
                CybrCodeWell {
                    Text(output, color = p.ink, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace)
                }
            } else if (modal.loading) {
                Text("Loading full step output\u2026", color = p.muted, fontSize = 12.5.sp)
            }
        }
        }
    }
}

@Composable
private fun LiveTaskLogSheet(modal: ChatModal.LiveTaskLog, onDismiss: () -> Unit) {
    val p = LocalCybrPalette.current
    CybrSheetScaffold(
        title = modal.title.ifEmpty { "Live Log" },
        onDismiss = onDismiss,
        trailing = {
            CybrStatusDot(if (modal.running) p.green else p.faint)
        },
    ) {
        SelectionContainer {
            CybrCodeWell(modifier = Modifier.heightIn(min = 220.dp, max = 520.dp)) {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        text = modal.content.ifBlank { if (modal.running) "Waiting for output\u2026" else "No output." },
                        color = p.ink,
                        fontSize = 11.5.sp,
                        fontFamily = FontFamily.Monospace,
                        lineHeight = 17.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun TurnJumperSheet(
    state: ChatUiState,
    onDismiss: () -> Unit,
    onJump: (Int) -> Unit,
) {
    CybrSheetScaffold(title = "Jump to Turn", onDismiss = onDismiss) {
        Column(modifier = Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
            val userTurns = state.items.mapIndexedNotNull { idx, it ->
                if (it.kind == "user" && it.text.isNotBlank()) idx to it else null
            }
            if (userTurns.isEmpty()) {
                Text("No turns to jump to yet.", color = LocalCybrPalette.current.muted, fontSize = 13.sp)
            } else {
                userTurns.forEachIndexed { n, (itemIdx, item) ->
                    CybrActionRow(
                        title = "${n + 1}. ${item.text.replace('\n', ' ').take(72)}",
                        trailingText = Formatters.formatIsoRelativeShort(item.timestamp),
                        onClick = { onJump(itemIdx) },
                    )
                    CybrHairline()
                }
            }
        }
    }
}

@Composable
private fun ThreadSwitcherSheet(
    state: ChatUiState,
    onDismiss: () -> Unit,
    onOpenConversationById: (String) -> Unit,
) {
    val p = LocalCybrPalette.current
    CybrSheetScaffold(title = "Switch Conversation", onDismiss = onDismiss) {
        Column(modifier = Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
            state.recentConversations.forEach { c ->
                val isCurrent = c.id == state.convId
                CybrActionRow(
                    title = c.displayTitle(),
                    subtitle = c.displayPreview().takeIf { it.isNotBlank() },
                    trailingText = when {
                        isCurrent -> "Current"
                        c.isWaiting -> "Needs input"
                        c.isRunning -> "Live"
                        else -> Formatters.formatIsoRelativeShort(c.updateTime)
                    },
                    trailingColor = when {
                        isCurrent -> p.accentText
                        c.isWaiting -> p.amber
                        c.isRunning -> p.green
                        else -> p.faint
                    },
                    onClick = {
                        if (!isCurrent) onOpenConversationById(c.id) else onDismiss()
                    },
                )
                CybrHairline()
            }
        }
    }
}

@Composable
private fun BtwSheet(state: ChatUiState, onDismiss: () -> Unit, vm: ChatViewModel) {
    val p = LocalCybrPalette.current
    var question by remember { mutableStateOf("") }
    CybrSheetScaffold(title = "Side Question (/btw)", onDismiss = onDismiss) {
        Column(modifier = Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                CybrTextField(
                    value = question,
                    onValueChange = { question = it },
                    placeholder = "Ask without interrupting main turn\u2026",
                    modifier = Modifier.weight(1f),
                )
                CybrPrimaryButton(
                    text = "Ask",
                    enabled = !state.btwLoading && question.isNotBlank(),
                    onClick = { vm.askBtw(question) },
                )
            }
            if (state.btwLoading) {
                Text("Thinking\u2026", color = p.muted, fontSize = 13.sp)
            } else {
                val res = state.btwResult
                if (res != null) {
                    if (res.ok && res.response.isNotBlank()) {
                        CybrMarkdownText(markdown = res.response)
                    } else if (res.error.isNotBlank()) {
                        Text(res.error, color = p.red, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun HandoffSheet(
    state: ChatUiState,
    onDismiss: () -> Unit,
    onOpenConversationById: (String) -> Unit,
    vm: ChatViewModel,
) {
    var targetProvider by remember { mutableStateOf(if (state.selectedProvider == "codex") "claude" else "codex") }
    var prompt by remember { mutableStateOf("") }
    CybrSheetScaffold(title = "Handoff Conversation", onDismiss = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("gemini" to "Gemini", "codex" to "Codex", "claude" to "Claude").forEach { (id, lbl) ->
                    CybrChip(label = lbl, selected = targetProvider == id, onClick = { targetProvider = id })
                }
            }
            CybrTextField(
                value = prompt,
                onValueChange = { prompt = it },
                placeholder = "Optional instruction for the next provider\u2026",
                singleLine = false,
                minLines = 2,
            )
            CybrPrimaryButton(
                text = "Start Handoff",
                onClick = { vm.handoffConversation(targetProvider, "", prompt, onOpenConversationById) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun ArtifactPreviewSheet(
    modal: ChatModal.ArtifactPreview,
    convId: String,
    resolveUrl: (String) -> String,
    onOpenMedia: (List<com.cybrdelic.antigravity.core.model.MediaItem>, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val p = LocalCybrPalette.current
    CybrSheetScaffold(title = modal.artifact.title.ifEmpty { modal.artifact.name }, onDismiss = onDismiss) {
        Column(modifier = Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState())) {
            if (modal.loading) {
                Text("Loading artifact\u2026", color = p.muted, fontSize = 13.sp)
            } else {
                CybrMarkdownText(
                    markdown = modal.content.ifBlank { "Empty artifact." },
                    convId = convId,
                    resolveUrl = resolveUrl,
                    onMediaClick = { m -> onOpenMedia(listOf(m), 0) },
                )
            }
        }
    }
}

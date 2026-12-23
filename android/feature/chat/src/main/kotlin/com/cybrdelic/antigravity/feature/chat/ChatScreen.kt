package com.cybrdelic.antigravity.feature.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.cybrdelic.antigravity.core.design.CybrChip
import com.cybrdelic.antigravity.core.design.CybrContextMeterBar
import com.cybrdelic.antigravity.core.design.CybrErrorCard
import com.cybrdelic.antigravity.core.design.CybrGlassScene
import com.cybrdelic.antigravity.core.design.CybrHairline
import com.cybrdelic.antigravity.core.design.CybrIcon
import com.cybrdelic.antigravity.core.design.CybrIconButton
import com.cybrdelic.antigravity.core.design.CybrMarkdownText
import com.cybrdelic.antigravity.core.design.CybrPrimaryButton
import com.cybrdelic.antigravity.core.design.CybrRadius
import com.cybrdelic.antigravity.core.design.CybrSecondaryButton
import com.cybrdelic.antigravity.core.design.CybrShapes
import com.cybrdelic.antigravity.core.design.CybrStatusBarScrim
import com.cybrdelic.antigravity.core.design.CybrStatusDot
import com.cybrdelic.antigravity.core.design.CybrSurfaceCard
import com.cybrdelic.antigravity.core.design.CybrTextField
import com.cybrdelic.antigravity.core.design.LocalCybrPalette
import com.cybrdelic.antigravity.core.design.cybrLiquidGlass
import com.cybrdelic.antigravity.core.design.cybrSurface
import com.cybrdelic.antigravity.core.model.ArtifactMeta
import com.cybrdelic.antigravity.core.model.Formatters
import com.cybrdelic.antigravity.core.model.MediaItem
import com.cybrdelic.antigravity.core.model.PendingPermission
import com.cybrdelic.antigravity.core.model.TimelineItem
import com.cybrdelic.antigravity.core.model.ToolCallItem
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatScreen(
    state: ChatUiState,
    resolveUrl: (String) -> String,
    onBack: () -> Unit,
    onOpenFiles: () -> Unit,
    onOpenDiffs: () -> Unit,
    onOpenTerminal: () -> Unit,
    onOpenMacros: () -> Unit,
    onPickAttachment: () -> Unit,
    onVoiceInput: () -> Unit = {},
    onOpenMedia: (List<MediaItem>, Int) -> Unit,
    onOpenLink: (String) -> Unit,
    onOpenConversationById: (String) -> Unit,
    vm: ChatViewModel,
) {
    val p = LocalCybrPalette.current
    val density = LocalDensity.current
    val listState = rememberLazyListState()
    val timelineRows = remember(state.items) { timelineRows(state.items) }
    val permissionRows = remember(state.pendingPermissions) { permissionRows(state.pendingPermissions) }
    val coroutineScope = rememberCoroutineScope()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val imeBottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    val topChromeHeight = statusTop + 66.dp
    var composerHeightPx by remember { mutableIntStateOf(0) }
    val measuredComposerDp = with(density) { composerHeightPx.toDp() }
    val bottomChromeHeight = if (composerHeightPx > 0) measuredComposerDp + 6.dp else (maxOf(navBottom, imeBottom) + 122.dp)

    // Pixel-accurate, zero-recomposition check for whether the user has scrolled above the bottom
    val showJumpDown by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val total = info.totalItemsCount
            if (total == 0 || !listState.canScrollForward) {
                false
            } else {
                val lastVis = info.visibleItemsInfo.lastOrNull()
                if (lastVis == null) false
                else if (lastVis.index < total - 1) true
                else (lastVis.offset + lastVis.size) > (info.viewportEndOffset - info.afterContentPadding + 140)
            }
        }
    }

    // Snap immediately to the true bottom on first load of a conversation
    var anchoredConvId by remember { mutableStateOf("") }
    LaunchedEffect(state.convId, timelineRows.size) {
        if (state.convId.isNotEmpty() && timelineRows.isNotEmpty() && anchoredConvId != state.convId) {
            anchoredConvId = state.convId
            val lastIdx = (listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(timelineRows.lastIndex)
            listState.scrollToItem(index = lastIdx, scrollOffset = 1_000_000)
        }
    }

    // Smoothly follow new turns / live deltas when pinned to bottom or right after sending
    LaunchedEffect(timelineRows.size, state.streamingText.length, permissionRows.size, state.isSending) {
        val total = listState.layoutInfo.totalItemsCount
        if (total > 0 && (!showJumpDown || state.isSending)) {
            listState.animateScrollToItem(index = total - 1, scrollOffset = 1_000_000)
        }
    }

    CybrGlassScene(
        modifier = Modifier.fillMaxSize(),
        backdropBackground = p.canvasBg,
        scrollReadTrigger = {
            listState.firstVisibleItemIndex
            listState.firstVisibleItemScrollOffset
        },
        backdropContent = {
        if (state.isNewDraft && state.items.isEmpty()) {
            NewChatDraftCanvas(
                state = state,
                topPadding = topChromeHeight + 16.dp,
                bottomPadding = bottomChromeHeight + 16.dp,
                onSelectProvider = vm::setProvider,
                onSelectWorkspace = vm::setWorkspace,
                onOpenModelPicker = { vm.openModal(ChatModal.ModelPicker) },
            )
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    top = topChromeHeight + 8.dp,
                    bottom = bottomChromeHeight + 14.dp,
                    start = 16.dp,
                    end = 16.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (state.hasMoreOlder) {
                    item(key = "load_older") {
                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            CybrSecondaryButton(
                                text = if (state.isLoadingOlder) "Loading earlier\u2026" else "Load earlier turns",
                                onClick = vm::loadOlderTurns,
                                enabled = !state.isLoadingOlder,
                            )
                        }
                    }
                }

                if (!state.error.isNullOrBlank()) {
                    item(key = "chat_error") {
                        CybrErrorCard(
                            message = state.error,
                            onRetry = { vm.refreshTranscript(forceFresh = true) },
                        )
                    }
                }

                items(
                    items = timelineRows,
                    key = { it.first },
                    contentType = { it.second.kind },
                ) { (rowKey, item) ->
                    if (item.kind == "user") {
                        UserMessageBubble(item = item)
                    } else {
                        AssistantTurnBlock(
                            convId = state.convId,
                            item = item,
                            expanded = rowKey in state.expandedActivityIds,
                            showThinking = state.showThinking,
                            showTools = state.showTools,
                            resolveUrl = resolveUrl,
                            onToggleActivity = { vm.toggleActivity(rowKey) },
                            onInspectStep = { step -> vm.openModal(ChatModal.ToolInspector(step)) },
                            onOpenTaskLog = { tid, lbl -> vm.openModal(ChatModal.LiveTaskLog(tid, lbl)) },
                            onOpenSubagentConv = onOpenConversationById,
                            onOpenArtifact = { art -> vm.openModal(ChatModal.ArtifactPreview(art)) },
                            onProceedPlan = vm::proceedWithPlan,
                            onRequestChangesPlan = vm::prefillRequestChanges,
                            onOpenDiffs = onOpenDiffs,
                            onOpenMedia = onOpenMedia,
                            onOpenLink = onOpenLink,
                        )
                    }
                }

                // Transient SSE streaming reply (shown cleanly until committed to server timeline)
                if (state.streamingText.isNotBlank()) {
                    item(key = "live_stream_delta") {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            CybrMarkdownText(
                                markdown = state.streamingText,
                                convId = state.convId,
                                resolveUrl = resolveUrl,
                                onLinkClick = onOpenLink,
                                onMediaClick = { m -> onOpenMedia(listOf(m), 0) },
                            )
                        }
                    }
                }

                // Inline pending permission / question cards
                items(items = permissionRows, key = { it.first }) { (_, perm) ->
                    PendingPermissionCard(
                        perm = perm,
                        onResolve = { optId, cancelled, answers ->
                            vm.resolvePermission(perm.requestId, optId, cancelled, answers)
                        },
                    )
                }

                // Calm stopped-mid-turn continuation strip
                if (state.stoppedMidTurn && !state.effectiveWorking && state.pendingPermissions.isEmpty()) {
                    item(key = "stopped_banner") {
                        CybrSurfaceCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Turn stopped mid-response",
                                    color = p.muted,
                                    fontSize = 13.sp,
                                    modifier = Modifier.weight(1f),
                                )
                                CybrSecondaryButton(text = "Continue", onClick = vm::continueStoppedTurn)
                            }
                        }
                    }
                }
            }
        }
        },
        overlayContent = {
        // Scroll-to-bottom floating refractive glass orb — hovers cleanly above the live composer
        AnimatedVisibility(
            visible = showJumpDown && !(state.isNewDraft && state.items.isEmpty()),
            enter = fadeIn() + scaleIn(initialScale = 0.85f),
            exit = fadeOut() + scaleOut(targetScale = 0.85f),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = bottomChromeHeight + 8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .cybrLiquidGlass(CybrShapes.Capsule, CybrRadius.Capsule)
                    .combinedClickable(
                        onClick = {
                            coroutineScope.launch {
                                val total = listState.layoutInfo.totalItemsCount
                                if (total > 0) {
                                    listState.animateScrollToItem(index = total - 1, scrollOffset = 1_000_000)
                                }
                            }
                        },
                        onLongClick = { vm.openModal(ChatModal.TurnJumper) },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                CybrIcon("arrow_down", tint = p.ink, size = 16.dp, contentDescription = "Scroll to bottom")
            }
        }

        // Top status-bar scrim preventing text collision with system clock/icons
        CybrStatusBarScrim(
            height = statusTop + 12.dp,
            modifier = Modifier.align(Alignment.TopCenter),
        )

        // Floating Liquid Glass Chat Header (SINGLE canonical status indicator — zero duplicate live bars!)
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(top = statusTop + 8.dp, start = 14.dp, end = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .cybrLiquidGlass(CybrShapes.Capsule, CybrRadius.Capsule)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                CybrIcon("back", tint = p.ink, size = 18.dp, contentDescription = "Back")
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .cybrLiquidGlass(CybrShapes.Capsule, CybrRadius.Capsule)
                    .combinedClickable(
                        onClick = { vm.openModal(if (state.isNewDraft) ChatModal.ModelPicker else ChatModal.Manage) },
                        onLongClick = { vm.openModal(ChatModal.ThreadSwitcher) },
                    )
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(
                    text = state.headerTitle,
                    color = p.ink,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                ChatHeaderStatusLine(
                    isWaitingPermission = state.isWaitingPermission,
                    isWorking = state.effectiveWorking,
                    stoppedMidTurn = state.stoppedMidTurn,
                    activeSinceMs = state.activeSinceMs,
                    fallbackStatusText = state.canonicalStatusText,
                    ctxPct = state.context?.contextPct ?: state.conversation?.contextPct ?: 0.0,
                )
                val ctxPct = state.context?.contextPct ?: state.conversation?.contextPct ?: 0.0
                if (ctxPct > 1.0) {
                    Spacer(Modifier.height(4.dp))
                    CybrContextMeterBar(percent = ctxPct)
                }
            }

            val hasOverviewBadge = state.artifacts.isNotEmpty() || state.filesChanged.isNotEmpty() || state.media.isNotEmpty()
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .cybrLiquidGlass(CybrShapes.Capsule, CybrRadius.Capsule)
                    .clickable { vm.openModal(if (state.isNewDraft) ChatModal.ModelPicker else ChatModal.Overview) },
                contentAlignment = Alignment.Center,
            ) {
                CybrIcon("overview", tint = p.ink, size = 17.dp, contentDescription = "Overview")
                if (hasOverviewBadge) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 9.dp, end = 9.dp)
                            .size(6.dp)
                            .clip(CybrShapes.Capsule)
                            .background(p.accent),
                    )
                }
            }
        }

            if (state.findVisible) {
                val matchIndices = remember(state.items, state.findQuery) {
                    val q = state.findQuery.trim().lowercase()
                    if (q.isEmpty()) emptyList()
                    else state.items.mapIndexedNotNull { i, it ->
                        if (it.text.lowercase().contains(q)) i else null
                    }
                }
                var curMatchPos by remember(matchIndices) { mutableIntStateOf(0) }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CybrTextField(
                        value = state.findQuery,
                        onValueChange = vm::updateFindQuery,
                        placeholder = "Find in chat\u2026",
                        modifier = Modifier.weight(1f),
                        trailing = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (matchIndices.isNotEmpty()) {
                                    Text("${curMatchPos + 1}/${matchIndices.size}", color = p.faint, fontSize = 11.sp)
                                    CybrIconButton(
                                        "chevron_up",
                                        "Prev",
                                        {
                                            curMatchPos = (curMatchPos - 1 + matchIndices.size) % matchIndices.size
                                            coroutineScope.launch { listState.animateScrollToItem(matchIndices[curMatchPos]) }
                                        },
                                        iconSize = 14.dp,
                                        touchSize = 26.dp,
                                    )
                                    CybrIconButton(
                                        "chevron_down",
                                        "Next",
                                        {
                                            curMatchPos = (curMatchPos + 1) % matchIndices.size
                                            coroutineScope.launch { listState.animateScrollToItem(matchIndices[curMatchPos]) }
                                        },
                                        iconSize = 14.dp,
                                        touchSize = 26.dp,
                                    )
                                }
                                CybrIconButton("close", "Close find", vm::toggleFind, iconSize = 14.dp, touchSize = 26.dp)
                            }
                        },
                    )
                }
            }
        }

        // Floating Liquid Glass Bottom Composer Dock
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .imePadding()
                .onSizeChanged { composerHeightPx = it.height }
                .padding(start = 12.dp, end = 12.dp, bottom = navBottom + 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // Collapsible active task checklist strip (when agent exposes step progress)
            if (state.activeSteps.isNotEmpty()) {
                ActiveStepsChecklistStrip(steps = state.activeSteps)
            }

            // Compact contextual chips (ONLY when queue or live subagents actually exist)
            val liveSubagents = state.subagents.count { it.derivedState.equals("running", true) }
            if (state.queue.items.isNotEmpty() || liveSubagents > 0) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (state.queue.items.isNotEmpty()) {
                        CybrChip(
                            label = "${state.queue.items.size} queued" + if (state.queue.paused) " (paused)" else "",
                            selected = false,
                            onClick = { vm.openModal(ChatModal.Queue) },
                        )
                    }
                    if (liveSubagents > 0) {
                        CybrChip(
                            label = "$liveSubagents live ${if (liveSubagents == 1) "agent" else "agents"}",
                            selected = false,
                            leadingDotColor = p.green,
                            onClick = { vm.openModal(ChatModal.Subagents) },
                        )
                    }
                }
            }

            // Inline `@` file mention autocomplete suggestions
            if (state.mentionSuggestions.isNotEmpty()) {
                CybrSurfaceCard(contentPadding = PaddingValues(6.dp)) {
                    state.mentionSuggestions.forEach { file ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(CybrShapes.Micro)
                                .clickable { vm.applyMentionSelection(file) }
                                .padding(horizontal = 8.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CybrIcon("doc", tint = p.accentText, size = 14.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = file.relPath.ifBlank { file.name },
                                color = p.ink,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            // Inline `/` slash-command suggestions when typing `/`
            if (state.draftText.startsWith("/") && !state.draftText.contains(" ")) {
                val query = state.draftText.removePrefix("/").lowercase()
                val matches = remember(state.slashCommands, query) {
                    val builtins = listOf(
                        "btw" to "Quick side question without interrupting chat",
                        "macro" to "Insert a saved prompt macro",
                    )
                    val all = builtins + state.slashCommands.map { it.name to it.description }
                    all.filter { it.first.lowercase().contains(query) }.take(5)
                }
                if (matches.isNotEmpty()) {
                    CybrSurfaceCard(contentPadding = PaddingValues(6.dp)) {
                        matches.forEach { (cmd, desc) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(CybrShapes.Micro)
                                    .clickable {
                                        if (cmd == "macro") {
                                            vm.updateDraft("")
                                            onOpenMacros()
                                        } else if (cmd == "btw") {
                                            vm.updateDraft("/btw ")
                                        } else {
                                            vm.updateDraft("")
                                            vm.runSlashCommand(cmd)
                                        }
                                    }
                                    .padding(horizontal = 8.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("/$cmd", color = p.accentText, fontSize = 12.5.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
                                if (desc.isNotBlank()) {
                                    Spacer(Modifier.width(8.dp))
                                    Text(desc, color = p.muted, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }

            // Glass Composer Shell
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .cybrLiquidGlass(CybrShapes.Sheet, CybrRadius.Sheet)
                    .padding(horizontal = 12.dp, vertical = 9.dp),
            ) {
                if (state.attachments.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(bottom = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        state.attachments.forEach { att ->
                            CybrChip(
                                label = "${att.name} \u00d7",
                                selected = true,
                                onClick = { vm.removeAttachment(att.path) },
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.Bottom) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 4.dp, horizontal = 4.dp),
                    ) {
                        if (state.draftText.isEmpty()) {
                            Text(
                                text = if (state.effectiveWorking) "Send follow-up or queue\u2026" else "Reply in this chat (@ files, / actions)\u2026",
                                color = p.faint,
                                fontSize = 14.sp,
                            )
                        }
                        BasicTextField(
                            value = state.draftText,
                            onValueChange = vm::updateDraft,
                            maxLines = 6,
                            textStyle = TextStyle(color = p.ink, fontSize = 14.sp, lineHeight = 20.sp),
                            cursorBrush = SolidColor(p.accent),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    CybrIconButton(
                        iconName = "mic",
                        contentDescription = "Voice input",
                        onClick = onVoiceInput,
                        tint = p.muted,
                        iconSize = 17.dp,
                        touchSize = 36.dp,
                    )
                    Spacer(Modifier.width(4.dp))

                    val hasDraft = state.draftText.isNotBlank() || state.attachments.isNotEmpty()
                    val showStop = state.effectiveWorking && !hasDraft
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CybrShapes.Capsule)
                            .background(
                                when {
                                    showStop -> p.red
                                    hasDraft -> p.accent
                                    else -> p.surfaceAlt
                                },
                            )
                            .clickable(enabled = showStop || hasDraft) {
                                if (showStop) vm.stopTurn()
                                else vm.sendCurrentDraft(mode = if (state.effectiveWorking) "queue" else "send")
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        CybrIcon(
                            name = if (showStop) "stop" else "arrow_up",
                            tint = if (showStop || hasDraft) p.onAccent else p.faint,
                            size = 16.dp,
                            contentDescription = if (showStop) "Stop" else "Send",
                        )
                    }
                }

                Spacer(Modifier.height(6.dp))

                // Slim composer action bar (zero cluttered chrome)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    CybrIconButton("attach", "Attach file", onPickAttachment, iconSize = 16.dp, touchSize = 32.dp)
                    CybrIconButton("folder", "Workspace files", onOpenFiles, iconSize = 16.dp, touchSize = 32.dp)
                    CybrIconButton("diff", "Changes & Git", onOpenDiffs, iconSize = 16.dp, touchSize = 32.dp)
                    CybrIconButton("terminal", "PC Terminal", onOpenTerminal, iconSize = 16.dp, touchSize = 32.dp)
                    Spacer(Modifier.weight(1f))
                    val modeText = Formatters.approvalModeShortLabel(state.selectedApproval)
                    val modelShort = Formatters.formatModelHuman(state.selectedModel).take(22)
                    Row(
                        modifier = Modifier
                            .clip(CybrShapes.Capsule)
                            .clickable { vm.openModal(ChatModal.ModelPicker) }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "$modelShort \u00b7 $modeText",
                            color = p.muted,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.width(3.dp))
                        CybrIcon("chevron_down", tint = p.faint, size = 11.dp)
                    }
                }
            }
        }

        // In-chat Modal Sheets
        ChatModalHost(
            state = state,
            resolveUrl = resolveUrl,
            onDismiss = vm::dismissModal,
            onOpenFiles = { vm.dismissModal(); onOpenFiles() },
            onOpenDiffs = { vm.dismissModal(); onOpenDiffs() },
            onOpenTerminal = { vm.dismissModal(); onOpenTerminal() },
            onOpenMacros = { vm.dismissModal(); onOpenMacros() },
            onOpenMedia = { list, idx -> vm.dismissModal(); onOpenMedia(list, idx) },
            onJumpToTurnIndex = { itemIdx ->
                coroutineScope.launch {
                    val headerOffset = (if (state.hasMoreOlder) 1 else 0) + (if (!state.error.isNullOrBlank()) 1 else 0)
                    listState.animateScrollToItem((itemIdx + headerOffset).coerceAtLeast(0))
                }
            },
            onOpenConversationById = { id -> vm.dismissModal(); onOpenConversationById(id) },
            onBackAfterDelete = { vm.dismissModal(); onBack() },
            vm = vm,
        )
        },
    )
}

@Composable
private fun ChatHeaderStatusLine(
    isWaitingPermission: Boolean,
    isWorking: Boolean,
    stoppedMidTurn: Boolean,
    activeSinceMs: Long,
    fallbackStatusText: String,
    ctxPct: Double,
) {
    val p = LocalCybrPalette.current
    var liveElapsedSec by remember(isWorking, activeSinceMs) {
        mutableIntStateOf(
            if (isWorking && activeSinceMs > 0L) ((System.currentTimeMillis() - activeSinceMs) / 1000L).toInt().coerceAtLeast(0) else 0,
        )
    }
    LaunchedEffect(isWorking, activeSinceMs) {
        if (!isWorking) return@LaunchedEffect
        while (isActive) {
            delay(1000L)
            liveElapsedSec = if (activeSinceMs > 0L) {
                ((System.currentTimeMillis() - activeSinceMs) / 1000L).toInt().coerceAtLeast(0)
            } else {
                liveElapsedSec + 1
            }
        }
    }

    val statusDotColor = when {
        isWaitingPermission -> p.amber
        isWorking -> p.green
        stoppedMidTurn -> p.stopped
        else -> null
    }
    val statusText = when {
        isWaitingPermission -> "Needs input"
        isWorking -> {
            val dur = if (liveElapsedSec > 0) " ${Formatters.formatDuration(liveElapsedSec)}" else ""
            "Working$dur"
        }
        else -> fallbackStatusText
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        if (statusDotColor != null) {
            CybrStatusDot(statusDotColor, size = 5.5.dp)
            Spacer(Modifier.width(5.dp))
        }
        Text(
            text = statusText,
            color = statusDotColor ?: p.faint,
            fontSize = 11.sp,
            fontWeight = if (statusDotColor != null) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (ctxPct > 1.0) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = "${ctxPct.toInt()}%",
                color = if (ctxPct >= 85.0) p.amber else p.faint,
                fontSize = 10.5.sp,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}

@Composable
private fun NewChatDraftCanvas(
    state: ChatUiState,
    topPadding: androidx.compose.ui.unit.Dp,
    bottomPadding: androidx.compose.ui.unit.Dp,
    onSelectProvider: (String) -> Unit,
    onSelectWorkspace: (String) -> Unit,
    onOpenModelPicker: () -> Unit,
) {
    val p = LocalCybrPalette.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = topPadding, bottom = bottomPadding, start = 20.dp, end = 20.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text = "Start a conversation", color = p.ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Pick a provider and workspace, then type below.",
            color = p.muted,
            fontSize = 13.sp,
        )
        Spacer(Modifier.height(20.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("gemini" to "Gemini", "codex" to "Codex", "claude" to "Claude").forEach { (id, lbl) ->
                CybrChip(
                    label = lbl,
                    selected = Formatters.normalizeProviderKey(state.selectedProvider) == id,
                    onClick = { onSelectProvider(id) },
                )
            }
        }

        if (state.workspaces.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                state.workspaces.take(8).forEach { ws ->
                    CybrChip(
                        label = ws.name.ifEmpty { ws.path.substringAfterLast('\\').substringAfterLast('/') },
                        selected = state.selectedWorkspace == ws.path,
                        onClick = { onSelectWorkspace(ws.path) },
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        CybrSecondaryButton(
            text = "${Formatters.formatModelHuman(state.selectedModel)} \u00b7 ${Formatters.approvalModeShortLabel(state.selectedApproval)}",
            onClick = onOpenModelPicker,
        )
    }
}

@Composable
private fun UserMessageBubble(item: TimelineItem) {
    val p = LocalCybrPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
    ) {
        SelectionContainer {
            Column(
                modifier = Modifier
                    .widthIn(max = 310.dp)
                    .cybrSurface(p.surfaceAlt, p.hairline, CybrShapes.Surface)
                    .padding(horizontal = 13.dp, vertical = 10.dp),
            ) {
                Text(
                    text = item.text,
                    color = if (item.optimistic) p.muted else p.ink,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                )
            }
        }
    }
}

@Composable
private fun ActiveStepsChecklistStrip(steps: List<com.cybrdelic.antigravity.core.model.StepItem>) {
    val p = LocalCybrPalette.current
    var expanded by remember { mutableStateOf(false) }
    val done = steps.count { it.status.equals("done", true) || it.status.equals("completed", true) }
    val active = steps.firstOrNull { it.status.equals("running", true) || it.status.equals("in_progress", true) }
    val headline = active?.title ?: if (done == steps.size) "All steps complete" else steps.first().title

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cybrSurface(p.surface, p.hairline, CybrShapes.Surface)
            .clickable { expanded = !expanded }
            .padding(horizontal = 12.dp, vertical = 9.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CybrIcon(
                name = if (done == steps.size) "check_circle" else "clock",
                tint = if (done == steps.size) p.green else p.accentText,
                size = 14.dp,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = headline,
                color = p.ink,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "$done/${steps.size}",
                color = p.faint,
                fontSize = 11.5.sp,
                fontFamily = FontFamily.Monospace,
            )
            Spacer(Modifier.width(4.dp))
            CybrIcon(if (expanded) "chevron_down" else "chevron_up", tint = p.faint, size = 12.dp)
        }
        if (expanded) {
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                steps.forEach { st ->
                    val isDone = st.status.equals("done", true) || st.status.equals("completed", true)
                    val isRun = st.status.equals("running", true) || st.status.equals("in_progress", true)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CybrIcon(
                            name = if (isDone) "check_circle" else "circle_outline",
                            tint = when {
                                isDone -> p.green
                                isRun -> p.accentText
                                else -> p.faint
                            },
                            size = 13.dp,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = st.title,
                            color = if (isDone) p.muted else p.ink,
                            fontSize = 12.sp,
                            maxLines = 2,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AssistantTurnBlock(
    convId: String,
    item: TimelineItem,
    expanded: Boolean,
    showThinking: Boolean,
    showTools: Boolean,
    resolveUrl: (String) -> String,
    onToggleActivity: () -> Unit,
    onInspectStep: (ToolCallItem) -> Unit,
    onOpenTaskLog: (String, String) -> Unit,
    onOpenSubagentConv: (String) -> Unit,
    onOpenArtifact: (ArtifactMeta) -> Unit,
    onProceedPlan: (ArtifactMeta) -> Unit,
    onRequestChangesPlan: (ArtifactMeta) -> Unit,
    onOpenDiffs: () -> Unit,
    onOpenMedia: (List<MediaItem>, Int) -> Unit,
    onOpenLink: (String) -> Unit,
) {
    val p = LocalCybrPalette.current
    val clipboard = LocalClipboardManager.current
    var copiedTurn by remember(item.id) { mutableStateOf(false) }

    val thoughts = if (showThinking) item.activity?.thoughts.orEmpty() else emptyList()
    val steps = if (showTools) item.activity?.steps.orEmpty() else emptyList()
    val liveSteps = remember(steps) { steps.filter { it.status.equals("running", true) } }
    val hasActivity = thoughts.isNotEmpty() || steps.isNotEmpty()

    // Aggregate turn media + media generated inside tool steps, resolving raw paths cleanly
    val combinedMedia = remember(item.media, steps, convId) {
        val seen = LinkedHashSet<String>()
        val out = mutableListOf<MediaItem>()
        fun addNormalized(m: MediaItem) {
            val resolvedRel = m.urlPath.ifBlank { Formatters.resolveMediaUrl(convId, m.path) }
            val resolvedThumb = m.thumbUrlPath.ifBlank {
                if (m.isVideo) Formatters.resolveVideoThumbUrl(convId, m.path.ifBlank { resolvedRel }) else resolvedRel
            }
            val key = resolvedRel.ifBlank { m.path.ifBlank { m.name } }
            if (key.isNotEmpty() && seen.add(key)) {
                out += m.copy(urlPath = resolvedRel, thumbUrlPath = resolvedThumb)
            }
        }
        item.media.forEach(::addNormalized)
        steps.forEach { st -> st.media.forEach(::addNormalized) }
        out
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Live running command / subagent telemetry cards (visible while active)
        if (liveSteps.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                liveSteps.take(4).forEach { st ->
                    val isSub = st.agentRole.isNotBlank() || st.subagentConvId.isNotBlank()
                    CybrSurfaceCard(
                        borderColor = if (isSub) p.accent.copy(alpha = 0.45f) else p.green.copy(alpha = 0.45f),
                        contentPadding = PaddingValues(11.dp),
                        modifier = Modifier.clickable {
                            when {
                                st.subagentConvId.isNotBlank() -> onOpenSubagentConv(st.subagentConvId)
                                st.taskId.isNotBlank() -> onOpenTaskLog(st.taskId, st.summary.ifEmpty { st.label })
                                else -> onInspectStep(st)
                            }
                        },
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CybrIcon(
                                name = if (isSub) "subagent" else "terminal",
                                tint = if (isSub) p.accentText else p.green,
                                size = 14.dp,
                            )
                            Spacer(Modifier.width(7.dp))
                            Text(
                                text = st.agentRole.ifEmpty { st.summary.ifEmpty { st.label.ifEmpty { "Running" } } },
                                color = p.ink,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Box(
                                modifier = Modifier
                                    .clip(CybrShapes.Capsule)
                                    .background(p.greenBg)
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Text("Live", color = p.green, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        if (st.commandLine.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = st.commandLine,
                                color = p.muted,
                                fontSize = 11.5.sp,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (st.lastOutputLine.isNotBlank()) {
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = st.lastOutputLine,
                                color = p.faint,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        // Collapsible activity capsule pill (matches v5.0 "Worked 24s · 3 steps ›")
        if (hasActivity) {
            val durSec = item.activity?.durationSec ?: 0
            val summaryText = buildString {
                if (durSec > 0) append("Worked ${Formatters.formatDuration(durSec)}")
                if (steps.isNotEmpty()) {
                    if (isNotEmpty()) append(" \u00b7 ")
                    append("${steps.size} ${if (steps.size == 1) "step" else "steps"}")
                } else if (thoughts.isNotEmpty()) {
                    if (isNotEmpty()) append(" \u00b7 ")
                    append("Thinking")
                }
            }

            Row(
                modifier = Modifier
                    .cybrSurface(p.surfaceAlt, p.hairline, CybrShapes.Capsule)
                    .clickable(onClick = onToggleActivity)
                    .padding(horizontal = 11.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (liveSteps.isNotEmpty()) {
                    CybrStatusDot(p.green, size = 5.5.dp)
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    text = summaryText.ifBlank { "Activity" },
                    color = if (liveSteps.isNotEmpty()) p.ink else p.muted,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.width(4.dp))
                CybrIcon(if (expanded) "chevron_down" else "chevron_right", tint = p.faint, size = 11.dp)
            }

            if (expanded) {
                Row(modifier = Modifier.fillMaxWidth().padding(start = 6.dp)) {
                    Box(
                        modifier = Modifier
                            .width(1.5.dp)
                            .height(((thoughts.size + steps.size) * 28).dp.coerceIn(24.dp, 260.dp))
                            .background(p.hairline),
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        thoughts.forEach { t ->
                            Text(text = t, color = p.muted, fontSize = 12.5.sp, lineHeight = 18.sp)
                        }
                        steps.forEach { st ->
                            ToolStepRow(
                                step = st,
                                onInspect = { onInspectStep(st) },
                                onOpenTaskLog = { onOpenTaskLog(st.taskId, st.summary.ifEmpty { st.label }) },
                                onOpenSubagent = { if (st.subagentConvId.isNotBlank()) onOpenSubagentConv(st.subagentConvId) },
                            )
                        }
                    }
                }
            }
        }

        // Main Markdown prose with full inline image / video / audio / carousel / alert / syntax support
        if (item.text.isNotBlank()) {
            CybrMarkdownText(
                markdown = item.text,
                convId = convId,
                resolveUrl = resolveUrl,
                onLinkClick = onOpenLink,
                onMediaClick = { clicked ->
                    val gallery = if (combinedMedia.any { it.urlPath == clicked.urlPath }) combinedMedia else listOf(clicked) + combinedMedia
                    val idx = gallery.indexOfFirst { it.urlPath == clicked.urlPath }.coerceAtLeast(0)
                    onOpenMedia(gallery, idx)
                },
            )
        }

        // Aggregated Turn & Tool Media Strip (full crisp preview cards, tap opens lightbox gallery)
        if (combinedMedia.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                combinedMedia.forEachIndexed { idx, m ->
                    val thumbUrl = resolveUrl(m.thumbUrlPath.ifEmpty { m.urlPath })
                    Box(
                        modifier = Modifier
                            .size(
                                width = if (combinedMedia.size == 1) 260.dp else 184.dp,
                                height = if (combinedMedia.size == 1) 172.dp else 132.dp,
                            )
                            .cybrSurface(p.surfaceAlt, p.hairline, CybrShapes.Surface)
                            .clickable { onOpenMedia(combinedMedia, idx) },
                        contentAlignment = Alignment.Center,
                    ) {
                        if ((m.isImage || m.isVideo) && thumbUrl.isNotEmpty()) {
                            AsyncImage(
                                model = thumbUrl,
                                contentDescription = m.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize().clip(CybrShapes.Surface),
                            )
                            if (m.isVideo) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CybrShapes.Capsule)
                                        .background(Color.Black.copy(alpha = 0.62f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    CybrIcon("play", tint = Color.White, size = 16.dp)
                                }
                            }
                        } else {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(10.dp)) {
                                CybrIcon(
                                    name = if (m.isVideo) "video" else if (m.isAudio) "audio" else "image",
                                    tint = p.muted,
                                    size = 22.dp,
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = m.name.ifEmpty { m.mediaKind },
                                    color = p.muted,
                                    fontSize = 11.5.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Inline artifacts strip (with Proceed / Request Changes actions on plan artifacts!)
        if (item.artifacts.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                item.artifacts.forEach { art ->
                    val isPlan = art.kind.equals("plan", true) ||
                        art.name.contains("plan", true) ||
                        art.title.contains("plan", true)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .cybrSurface(p.surface, p.hairline, CybrShapes.Surface)
                            .clickable { onOpenArtifact(art) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CybrIcon("doc", tint = p.accentText, size = 16.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = art.title.ifEmpty { art.name.ifEmpty { art.fileName } },
                                color = p.ink,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (isPlan) {
                                Box(
                                    modifier = Modifier
                                        .clip(CybrShapes.Capsule)
                                        .background(p.accentSubtle)
                                        .padding(horizontal = 8.dp, vertical = 2.dp),
                                ) {
                                    Text("PLAN", color = p.accentText, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                                }
                                Spacer(Modifier.width(4.dp))
                            }
                            CybrIcon("chevron_right", tint = p.faint, size = 14.dp)
                        }
                        if (isPlan) {
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CybrPrimaryButton(text = "Proceed", onClick = { onProceedPlan(art) })
                                CybrSecondaryButton(text = "Request Changes", onClick = { onRequestChangesPlan(art) })
                            }
                        }
                    }
                }
            }
        }

        // Files changed summary bar ("7 files changed  +19  -32  Review ›")
        if (item.filesChanged.isNotEmpty()) {
            val totalAdd = item.filesChanged.sumOf { it.added }
            val totalRem = item.filesChanged.sumOf { it.removed }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .cybrSurface(p.surface, p.hairline, CybrShapes.Surface)
                    .clickable(onClick = onOpenDiffs)
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${item.filesChanged.size} ${if (item.filesChanged.size == 1) "file" else "files"} changed",
                    color = p.ink,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                )
                if (totalAdd > 0) {
                    Spacer(Modifier.width(8.dp))
                    Text("+$totalAdd", color = p.green, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace)
                }
                if (totalRem > 0) {
                    Spacer(Modifier.width(6.dp))
                    Text("-$totalRem", color = p.red, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace)
                }
                Spacer(Modifier.weight(1f))
                Text("Review", color = p.accentText, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.width(3.dp))
                CybrIcon("chevron_right", tint = p.faint, size = 12.dp)
            }
        }

        // Subtle turn footer (Copy + timestamp / token / cost metadata)
        if (!item.isLive && item.text.isNotBlank()) {
            val totalTok = item.turnInputTokens + item.turnOutputTokens
            val metaParts = buildList {
                val ago = Formatters.formatIsoAgo(item.timestamp)
                if (ago.isNotEmpty()) add(ago)
                if (totalTok > 0L) add("${Formatters.formatTokensCompact(totalTok)} tok")
                if (item.turnEstCostUsd >= 0.005) add(Formatters.formatUsdCompact(item.turnEstCostUsd))
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .clip(CybrShapes.Micro)
                        .clickable {
                            clipboard.setText(AnnotatedString(item.text))
                            copiedTurn = true
                        }
                        .padding(horizontal = 4.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CybrIcon(if (copiedTurn) "check" else "copy", tint = if (copiedTurn) p.green else p.faint, size = 13.dp)
                    if (copiedTurn) {
                        Spacer(Modifier.width(4.dp))
                        Text("Copied", color = p.green, fontSize = 11.sp)
                    }
                }
                Spacer(Modifier.weight(1f))
                if (metaParts.isNotEmpty()) {
                    Text(
                        text = metaParts.joinToString(" \u00b7 "),
                        color = p.faint,
                        fontSize = 11.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun ToolStepRow(
    step: ToolCallItem,
    onInspect: () -> Unit,
    onOpenTaskLog: () -> Unit,
    onOpenSubagent: () -> Unit,
) {
    val p = LocalCybrPalette.current
    val running = step.status.equals("running", true)
    val failed = step.status.equals("error", true) || (step.exitCode != null && step.exitCode != 0)
    val dotColor = when {
        running -> p.green
        failed -> p.red
        else -> p.faint
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CybrShapes.Micro)
            .clickable(
                onClick = {
                    when {
                        step.subagentConvId.isNotBlank() -> onOpenSubagent()
                        running && step.taskId.isNotBlank() -> onOpenTaskLog()
                        else -> onInspect()
                    }
                },
            )
            .padding(vertical = 4.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CybrStatusDot(dotColor, size = 5.dp)
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            val title = step.agentRole.ifEmpty { step.summary.ifEmpty { step.label.ifEmpty { step.kind } } }
            Text(
                text = title,
                color = p.ink,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val detail = step.lastOutputLine.ifEmpty { step.commandLine.ifEmpty { step.fileName } }
            if (detail.isNotBlank()) {
                Text(
                    text = detail,
                    color = p.faint,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (running && step.taskId.isNotBlank()) {
            Text(
                text = "Log",
                color = p.accentText,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(start = 6.dp),
            )
        }
        CybrIcon("chevron_right", tint = p.faint, size = 12.dp)
    }
}

@Composable
private fun PendingPermissionCard(
    perm: PendingPermission,
    onResolve: (optionId: String?, cancelled: Boolean, answers: kotlinx.serialization.json.JsonObject?) -> Unit,
) {
    val p = LocalCybrPalette.current
    CybrSurfaceCard(borderColor = p.amber.copy(alpha = 0.45f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CybrStatusDot(p.amber)
            Spacer(Modifier.width(8.dp))
            Text(
                text = perm.title.ifEmpty { if (perm.isQuestion) "Question from agent" else "Approval requested" },
                color = p.ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        if (perm.detail.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(text = perm.detail, color = p.muted, fontSize = 12.5.sp)
        }
        if (perm.commandLine.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = perm.commandLine,
                color = p.ink,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CybrShapes.Micro)
                    .background(p.surfaceAlt)
                    .padding(8.dp),
            )
        }
        Spacer(Modifier.height(10.dp))

        if (perm.isQuestion && perm.questions.isNotEmpty()) {
            val selectedMap = remember(perm.requestId) { mutableStateMapOf<String, List<String>>() }
            perm.questions.forEach { q ->
                val qKey = q.id.ifEmpty { q.question }
                Text(text = q.question, color = p.ink, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    q.options.forEach { opt ->
                        val cur = selectedMap[qKey].orEmpty()
                        val sel = opt in cur
                        CybrChip(
                            label = opt,
                            selected = sel,
                            onClick = {
                                selectedMap[qKey] = if (q.isMultiSelect) {
                                    if (sel) cur - opt else cur + opt
                                } else {
                                    listOf(opt)
                                }
                            },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CybrPrimaryButton(
                    text = "Submit",
                    onClick = {
                        val obj = buildJsonObject {
                            selectedMap.forEach { (k, vals) ->
                                put(k, JsonArray(vals.map { JsonPrimitive(it) }))
                            }
                        }
                        onResolve(null, false, obj)
                    },
                )
                CybrSecondaryButton(text = "Cancel", onClick = { onResolve(null, true, null) })
            }
        } else {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (perm.options.isNotEmpty()) {
                    perm.options.forEachIndexed { i, opt ->
                        if (i == 0) {
                            CybrPrimaryButton(text = opt.label.ifEmpty { opt.optionId }, onClick = { onResolve(opt.optionId, false, null) })
                        } else {
                            CybrSecondaryButton(text = opt.label.ifEmpty { opt.optionId }, onClick = { onResolve(opt.optionId, false, null) })
                        }
                    }
                } else {
                    CybrPrimaryButton(text = "Approve", onClick = { onResolve("allow", false, null) })
                    CybrSecondaryButton(text = "Deny", onClick = { onResolve(null, true, null) })
                }
            }
        }
    }
}

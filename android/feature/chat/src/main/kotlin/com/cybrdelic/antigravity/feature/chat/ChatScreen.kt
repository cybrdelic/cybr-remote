package com.cybrdelic.antigravity.feature.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
        modifier = Modifier
            .fillMaxSize()
            .background(p.canvasBg),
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
                            onOpenMedia = onOpenMedia,
                            onOpenLink = onOpenLink,
                        )
                    }
                }

                // Transient SSE streaming reply (shown cleanly until committed to server timeline)
                if (state.streamingText.isNotBlank()) {
                    item(key = "live_stream_delta") {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            CybrMarkdownText(markdown = state.streamingText, onLinkClick = onOpenLink)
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
                    .clickable {
                        coroutineScope.launch {
                            val total = listState.layoutInfo.totalItemsCount
                            if (total > 0) {
                                listState.animateScrollToItem(index = total - 1, scrollOffset = 1_000_000)
                            }
                        }
                    },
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
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(top = statusTop + 8.dp, start = 14.dp, end = 14.dp),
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
                CybrIcon("chevron_left", tint = p.ink, size = 18.dp, contentDescription = "Back")
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .cybrLiquidGlass(CybrShapes.Capsule, CybrRadius.Capsule)
                    .clickable { if (!state.isNewDraft) vm.openModal(ChatModal.Overview) }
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

            Box(
                modifier = Modifier
                    .size(42.dp)
                    .cybrLiquidGlass(CybrShapes.Capsule, CybrRadius.Capsule)
                    .clickable { vm.openModal(if (state.isNewDraft) ChatModal.ModelPicker else ChatModal.Manage) },
                contentAlignment = Alignment.Center,
            ) {
                CybrIcon("more", tint = p.ink, size = 18.dp, contentDescription = "Options")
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
                                text = if (state.effectiveWorking) "Send follow-up or queue\u2026" else "Message ${Formatters.normalizeProviderKey(state.selectedProvider).replaceFirstChar { it.uppercase() }}\u2026",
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
                    Spacer(Modifier.width(8.dp))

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
            onDismiss = vm::dismissModal,
            onOpenFiles = { vm.dismissModal(); onOpenFiles() },
            onOpenDiffs = { vm.dismissModal(); onOpenDiffs() },
            onOpenTerminal = { vm.dismissModal(); onOpenTerminal() },
            onOpenMacros = { vm.dismissModal(); onOpenMacros() },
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
    val clipboard = LocalClipboardManager.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 310.dp)
                .cybrSurface(p.surfaceAlt, p.hairline, CybrShapes.Surface)
                .clickable { clipboard.setText(AnnotatedString(item.text)) }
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

@Composable
private fun AssistantTurnBlock(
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
    onOpenMedia: (List<MediaItem>, Int) -> Unit,
    onOpenLink: (String) -> Unit,
) {
    val p = LocalCybrPalette.current
    val thoughts = if (showThinking) item.activity?.thoughts.orEmpty() else emptyList()
    val steps = if (showTools) item.activity?.steps.orEmpty() else emptyList()
    val hasActivity = thoughts.isNotEmpty() || steps.isNotEmpty()

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Collapsible single-line activity toggle (no nested boxes!)
        if (hasActivity) {
            val runningCount = steps.count { it.status.equals("running", true) }
            val summaryText = buildString {
                if (steps.isNotEmpty()) append("${steps.size} ${if (steps.size == 1) "step" else "steps"}")
                if (thoughts.isNotEmpty()) {
                    if (isNotEmpty()) append(" \u00b7 ")
                    append("Thinking")
                }
                if (runningCount > 0) append(" \u00b7 $runningCount active")
            }

            Row(
                modifier = Modifier
                    .clip(CybrShapes.Micro)
                    .clickable(onClick = onToggleActivity)
                    .padding(vertical = 3.dp, horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (runningCount > 0) {
                    CybrStatusDot(p.green, size = 5.5.dp)
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    text = summaryText,
                    color = if (runningCount > 0) p.ink else p.muted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.width(4.dp))
                CybrIcon(if (expanded) "chevron_down" else "chevron_right", tint = p.faint, size = 12.dp)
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

        // Main Markdown prose (clean, zero inline language tags)
        if (item.text.isNotBlank()) {
            CybrMarkdownText(markdown = item.text, onLinkClick = onOpenLink)
        }

        // Inline artifacts strip
        if (item.artifacts.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                item.artifacts.forEach { art ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .cybrSurface(p.surface, p.hairline, CybrShapes.Surface)
                            .clickable { onOpenArtifact(art) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CybrIcon("doc", tint = p.accentText, size = 16.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = art.title.ifEmpty { art.name.ifEmpty { art.fileName } },
                            color = p.ink,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        CybrIcon("chevron_right", tint = p.faint, size = 14.dp)
                    }
                }
            }
        }

        // Inline media thumbnail strip (uniform 14dp Surface radius)
        if (item.media.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item.media.forEachIndexed { idx, m ->
                    Box(
                        modifier = Modifier
                            .size(width = 124.dp, height = 92.dp)
                            .cybrSurface(p.surfaceAlt, p.hairline, CybrShapes.Surface)
                            .clickable { onOpenMedia(item.media, idx) },
                        contentAlignment = Alignment.Center,
                    ) {
                        val thumb = resolveUrl(m.thumbUrlPath.ifEmpty { m.urlPath })
                        if (m.isImage && thumb.isNotEmpty()) {
                            AsyncImage(
                                model = thumb,
                                contentDescription = m.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize().clip(CybrShapes.Surface),
                            )
                        } else {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CybrIcon(
                                    name = if (m.isVideo) "video" else if (m.isAudio) "audio" else "image",
                                    tint = p.muted,
                                    size = 20.dp,
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = m.name.ifEmpty { m.mediaKind },
                                    color = p.muted,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 8.dp),
                                )
                            }
                        }
                    }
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

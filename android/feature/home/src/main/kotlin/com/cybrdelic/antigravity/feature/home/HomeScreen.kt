package com.cybrdelic.antigravity.feature.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cybrdelic.antigravity.core.design.CybrChip
import com.cybrdelic.antigravity.core.design.CybrEmptyState
import com.cybrdelic.antigravity.core.design.CybrErrorCard
import com.cybrdelic.antigravity.core.design.CybrGlassScene
import com.cybrdelic.antigravity.core.design.CybrHairline
import com.cybrdelic.antigravity.core.design.CybrIcon
import com.cybrdelic.antigravity.core.design.CybrIconButton
import com.cybrdelic.antigravity.core.design.CybrRadius
import com.cybrdelic.antigravity.core.design.CybrShapes
import com.cybrdelic.antigravity.core.design.CybrStatusBarScrim
import com.cybrdelic.antigravity.core.design.CybrStatusDot
import com.cybrdelic.antigravity.core.design.CybrSurfaceCard
import com.cybrdelic.antigravity.core.design.CybrTextField
import com.cybrdelic.antigravity.core.design.LocalCybrPalette
import com.cybrdelic.antigravity.core.design.cybrLiquidGlass
import com.cybrdelic.antigravity.core.model.ConversationItem
import com.cybrdelic.antigravity.core.model.Formatters

@Composable
fun HomeScreen(
    state: HomeUiState,
    onOpenConversation: (ConversationItem) -> Unit,
    onNewChat: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenUsage: () -> Unit,
    onOpenFilters: () -> Unit,
    onOpenTerminal: () -> Unit,
    onRefresh: () -> Unit,
    onSetFilter: (HomeFilter) -> Unit,
    onToggleSearch: () -> Unit,
    onSearchChange: (String) -> Unit,
    onToggleAccordion: (String) -> Unit,
    onToggleSelect: (String) -> Unit,
    onClearSelection: () -> Unit,
    onArchiveSelected: () -> Unit,
    onDeleteSelected: () -> Unit,
    onLongPressConversation: (ConversationItem) -> Unit,
) {
    val p = LocalCybrPalette.current
    val listState = rememberLazyListState()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val topChromeHeight = statusTop + if (state.searchVisible) 118.dp else 64.dp
    val bottomChromeHeight = navBottom + 78.dp

    CybrGlassScene(
        modifier = Modifier
            .fillMaxSize()
            .background(p.canvasBg),
        scrollReadTrigger = {
            listState.firstVisibleItemIndex
            listState.firstVisibleItemScrollOffset
        },
        backdropContent = {
            // Virtualized edge-to-edge scrolling feed captured for real-time refractive Liquid Glass
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    top = topChromeHeight + 8.dp,
                    bottom = bottomChromeHeight + 12.dp,
                ),
            ) {
            // Quick filter chips
            item(key = "filter_strip") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val primaryFilters = listOf(
                        HomeFilter.ALL to "All",
                        HomeFilter.RUNNING to if (state.counts.running > 0) "Running ${state.counts.running}" else "Running",
                        HomeFilter.ATTENTION to if (state.counts.attention > 0) "Attention ${state.counts.attention}" else "Attention",
                        HomeFilter.PINNED to "Pinned",
                        HomeFilter.TODAY to "Today",
                    )
                    primaryFilters.forEach { (f, lbl) ->
                        CybrChip(
                            label = lbl,
                            selected = state.filter == f,
                            onClick = { onSetFilter(f) },
                            leadingDotColor = when {
                                f == HomeFilter.RUNNING && state.counts.running > 0 -> p.green
                                f == HomeFilter.ATTENTION && state.counts.attention > 0 -> p.amber
                                else -> null
                            },
                        )
                    }
                    CybrChip(
                        label = "More",
                        selected = state.filter in setOf(HomeFilter.STARRED, HomeFilter.STOPPED, HomeFilter.ARCHIVED),
                        onClick = onOpenFilters,
                    )
                }
            }

            // Attention banner (entire card clickable — zero redundant inner CTA pill)
            val attentionConv = state.rows.firstOrNull { it.conversation.isWaiting }?.conversation
            if (attentionConv != null && state.filter == HomeFilter.ALL) {
                item(key = "attention_banner") {
                    CybrSurfaceCard(
                        borderColor = p.amber.copy(alpha = 0.40f),
                        modifier = Modifier
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .clickable { onOpenConversation(attentionConv) },
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CybrStatusDot(color = p.amber)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = attentionConv.displayTitle(),
                                    color = p.ink,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = attentionConv.displayPreview().ifEmpty { "Waiting for input" },
                                    color = p.muted,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            CybrIcon(name = "chevron_right", tint = p.faint, size = 15.dp)
                        }
                    }
                }
            }

            // Connection error state
            if (!state.error.isNullOrBlank()) {
                item(key = "error_card") {
                    CybrErrorCard(
                        message = state.error,
                        onRetry = onRefresh,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }

            if (state.rows.isEmpty() && !state.isRefreshing && state.error == null) {
                item(key = "empty") {
                    CybrEmptyState(
                        iconName = "list",
                        title = if (state.searchQuery.isNotBlank()) "No matching chats" else "No conversations yet",
                        subtitle = if (state.searchQuery.isNotBlank()) "Try a different search term." else "Tap + below to start a session.",
                    )
                }
            }

            items(
                items = state.rows,
                key = { it.conversation.id },
                contentType = { "conv_row" },
            ) { row ->
                val isSelected = state.selectedIds.contains(row.conversation.id)
                val isExpanded = state.expandedParentIds.contains(row.conversation.id)
                HomeConversationRow(
                    row = row,
                    selected = isSelected,
                    expanded = isExpanded,
                    inSelectionMode = state.inSelectionMode,
                    onClick = {
                        if (state.inSelectionMode) onToggleSelect(row.conversation.id)
                        else onOpenConversation(row.conversation)
                    },
                    onLongClick = { onLongPressConversation(row.conversation) },
                    onToggleAccordion = { onToggleAccordion(row.conversation.id) },
                    onOpenChild = onOpenConversation,
                )
                CybrHairline(modifier = Modifier.padding(horizontal = 16.dp))
            }
        }
        },
        overlayContent = {
        // Top status-bar-only scrim preventing text collision with system clock/icons
        CybrStatusBarScrim(
            height = statusTop + 12.dp,
            modifier = Modifier.align(Alignment.TopCenter),
        )

        // Floating Liquid Glass Top Header
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(top = statusTop + 8.dp, start = 14.dp, end = 14.dp),
        ) {
            if (state.inSelectionMode) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .cybrLiquidGlass(CybrShapes.Capsule, CybrRadius.Capsule)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CybrIconButton("close", "Cancel selection", onClearSelection)
                    Text(
                        text = "${state.selectedIds.size} selected",
                        color = p.ink,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    CybrIconButton("archive", "Archive selected", onArchiveSelected, tint = p.ink)
                    CybrIconButton("trash", "Delete selected", onDeleteSelected, tint = p.red)
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Connection & Brand Glass Pill
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .cybrLiquidGlass(CybrShapes.Capsule, CybrRadius.Capsule)
                            .clickable(onClick = onOpenUsage)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val connected = state.latencyMs >= 0L && state.routeLabel != "Offline" && state.routeLabel != "Unconfigured"
                        CybrStatusDot(color = if (connected) p.green else p.red)
                        Spacer(Modifier.width(9.dp))
                        Text(
                            text = "CybrRemote",
                            color = p.ink,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                        Spacer(Modifier.width(8.dp))
                        val meta = if (connected) "${state.routeLabel} \u00b7 ${state.latencyMs}ms" else state.routeLabel
                        Text(
                            text = meta,
                            color = p.faint,
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    // Quick Action Glass Pill
                    Row(
                        modifier = Modifier
                            .cybrLiquidGlass(CybrShapes.Capsule, CybrRadius.Capsule)
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CybrIconButton("search", "Search", onToggleSearch, tint = if (state.searchVisible) p.accentText else p.ink)
                        CybrIconButton("terminal", "Terminal", onOpenTerminal, tint = p.ink)
                        CybrIconButton("settings", "Settings", onOpenSettings, tint = p.ink)
                    }
                }
            }

            if (state.searchVisible) {
                Spacer(Modifier.height(8.dp))
                CybrTextField(
                    value = state.searchQuery,
                    onValueChange = onSearchChange,
                    placeholder = "Search chats, projects, or providers\u2026",
                    trailing = if (state.searchQuery.isNotEmpty()) {
                        { CybrIconButton("close", "Clear", { onSearchChange("") }, iconSize = 14.dp, touchSize = 28.dp) }
                    } else null,
                )
            }
        }

        // Floating Liquid Glass Bottom Dock
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = navBottom + 14.dp, start = 16.dp, end = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .cybrLiquidGlass(CybrShapes.Capsule, CybrRadius.Capsule)
                    .clickable(onClick = onRefresh),
                contentAlignment = Alignment.Center,
            ) {
                CybrIcon("refresh", tint = if (state.isRefreshing) p.accentText else p.ink, size = 18.dp)
            }

            Row(
                modifier = Modifier
                    .cybrLiquidGlass(CybrShapes.Capsule, CybrRadius.Capsule, accentRim = p.accent)
                    .clickable(onClick = onNewChat)
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CybrIcon("plus", tint = p.ink, size = 17.dp)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "New Chat",
                    color = p.ink,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        },
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomeConversationRow(
    row: HomeFeedRow,
    selected: Boolean,
    expanded: Boolean,
    inSelectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggleAccordion: () -> Unit,
    onOpenChild: (ConversationItem) -> Unit,
) {
    val p = LocalCybrPalette.current
    val c = row.conversation
    val rowBg = if (selected) p.accentSubtle else Color.Transparent

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBg),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (inSelectionMode) {
                    CybrIcon(
                        name = if (selected) "check_circle" else "clock",
                        tint = if (selected) p.accentText else p.faint,
                        size = 16.dp,
                    )
                    Spacer(Modifier.width(10.dp))
                }
                Text(
                    text = c.displayTitle(),
                    color = p.ink,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                if (c.pinned) {
                    CybrIcon("pin_filled", tint = p.faint, size = 12.dp)
                    Spacer(Modifier.width(5.dp))
                }
                Text(
                    text = Formatters.formatIsoRelativeShort(c.updateTime),
                    color = p.faint,
                    fontSize = 11.5.sp,
                )
            }

            Spacer(Modifier.height(4.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                val provIcon = when {
                    c.isCodex -> "codex"
                    c.isClaude -> "claude"
                    else -> "gemini"
                }
                val provTint = when {
                    c.isCodex -> p.green
                    c.isClaude -> p.amber
                    else -> p.accentText
                }
                CybrIcon(provIcon, tint = provTint, size = 12.dp)
                Spacer(Modifier.width(6.dp))

                when {
                    c.isWaiting -> {
                        CybrStatusDot(p.amber)
                        Spacer(Modifier.width(5.dp))
                        Text("Needs input", color = p.amber, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.width(6.dp))
                    }
                    c.isRunning -> {
                        CybrStatusDot(p.green)
                        Spacer(Modifier.width(5.dp))
                        Text("Working", color = p.green, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.width(6.dp))
                    }
                    c.isStopped -> {
                        Text("Stopped", color = p.stopped, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.width(6.dp))
                    }
                }

                val preview = c.displayPreview()
                if (preview.isNotEmpty()) {
                    Text(
                        text = preview,
                        color = p.muted,
                        fontSize = 12.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            if (row.totalChildCount > 0) {
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .clip(CybrShapes.Micro)
                        .clickable(onClick = onToggleAccordion)
                        .padding(vertical = 2.dp, horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CybrIcon("subagent", tint = p.accentText, size = 12.dp)
                    Spacer(Modifier.width(5.dp))
                    val lbl = "${row.totalChildCount} ${if (row.totalChildCount == 1) "agent" else "agents"}" +
                        if (row.liveChildCount > 0) " \u00b7 ${row.liveChildCount} live" else ""
                    Text(
                        text = lbl,
                        color = if (row.liveChildCount > 0) p.green else p.muted,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(Modifier.width(4.dp))
                    CybrIcon(if (expanded) "chevron_down" else "chevron_right", tint = p.faint, size = 11.dp)
                }
            }
        }

        // Borderless indented child agent rows (zero nested cards inside cards)
        if (expanded && row.totalChildCount > 0) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 16.dp, bottom = 10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .height((row.totalChildCount * 34).dp.coerceAtMost(200.dp))
                        .clip(CybrShapes.Capsule)
                        .background(if (row.liveChildCount > 0) p.green.copy(alpha = 0.6f) else p.hairline),
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    row.childConversations.forEach { kid ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(CybrShapes.Micro)
                                .clickable { onOpenChild(kid) }
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CybrStatusDot(if (kid.isRunning) p.green else if (kid.isWaiting) p.amber else p.faint, size = 5.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = kid.displayTitle(),
                                color = p.ink,
                                fontSize = 12.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = Formatters.formatIsoRelativeShort(kid.updateTime),
                                color = p.faint,
                                fontSize = 11.sp,
                            )
                        }
                    }
                    row.extraSubagents.forEach { sa ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val live = sa.derivedState.equals("running", true)
                            CybrStatusDot(if (live) p.green else p.faint, size = 5.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = sa.role.ifEmpty { sa.typeName.ifEmpty { "Subagent" } },
                                color = p.muted,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (sa.stepCount > 0) {
                                Text("${sa.stepCount} steps", color = p.faint, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

package com.cybrdelic.antigravity.feature.files

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cybrdelic.antigravity.core.design.CybrActionRow
import com.cybrdelic.antigravity.core.design.CybrChip
import com.cybrdelic.antigravity.core.design.CybrCodeWell
import com.cybrdelic.antigravity.core.design.CybrDestructiveButton
import com.cybrdelic.antigravity.core.design.CybrEmptyState
import com.cybrdelic.antigravity.core.design.CybrErrorCard
import com.cybrdelic.antigravity.core.design.CybrHairline
import com.cybrdelic.antigravity.core.design.CybrIcon
import com.cybrdelic.antigravity.core.design.CybrIconButton
import com.cybrdelic.antigravity.core.design.CybrMarkdownText
import com.cybrdelic.antigravity.core.design.CybrPrimaryButton
import com.cybrdelic.antigravity.core.design.CybrSecondaryButton
import com.cybrdelic.antigravity.core.design.CybrSectionHeader
import com.cybrdelic.antigravity.core.design.CybrSegmentedControl
import com.cybrdelic.antigravity.core.design.CybrShapes
import com.cybrdelic.antigravity.core.design.CybrSheetScaffold
import com.cybrdelic.antigravity.core.design.CybrTextField
import com.cybrdelic.antigravity.core.design.LocalCybrPalette
import com.cybrdelic.antigravity.core.model.FilePreview
import com.cybrdelic.antigravity.core.model.Formatters
import com.cybrdelic.antigravity.core.model.MediaItem

/** Workspace & Uploads File Browser + Inline Code/Markdown Preview & Editor Sheet. */
@Composable
fun FilesBrowserSheet(
    state: FilesUiState,
    vm: FilesViewModel,
    onDismiss: () -> Unit,
    onUploadFile: () -> Unit,
    onAttachToChat: (path: String, name: String) -> Unit,
    onOpenMedia: (MediaItem) -> Unit,
) {
    val preview = state.preview
    if (preview != null) {
        FilePreviewSheet(
            preview = preview,
            editingContent = state.editingContent,
            saving = state.savingFile,
            error = state.error,
            onBack = vm::closePreview,
            onDismiss = onDismiss,
            onStartEdit = vm::startEditing,
            onUpdateEdit = vm::updateEditingContent,
            onCancelEdit = vm::cancelEditing,
            onSaveEdit = vm::saveEditing,
            onAttachToChat = {
                onAttachToChat(preview.path, preview.name)
                onDismiss()
            },
            onOpenMedia = {
                onOpenMedia(
                    MediaItem(
                        name = preview.name,
                        path = preview.path,
                        mimeType = preview.mimeType,
                        mediaKind = when {
                            preview.isVideo -> "video"
                            preview.isAudio -> "audio"
                            else -> "image"
                        },
                        urlPath = preview.urlPath,
                        thumbUrlPath = preview.thumbUrlPath,
                        sizeBytes = preview.sizeBytes,
                    ),
                )
            },
        )
        return
    }

    val p = LocalCybrPalette.current
    CybrSheetScaffold(
        title = "Files",
        onDismiss = onDismiss,
        trailing = {
            CybrIconButton("attach", "Upload file", onUploadFile, tint = p.accentText)
            CybrIconButton("refresh", "Refresh", vm::loadFiles, tint = p.muted)
        },
    ) {
        Column(modifier = Modifier.heightIn(max = 560.dp)) {
            CybrSegmentedControl(
                options = listOf("all" to "All", "uploads" to "Uploads", "workspace" to "Workspace"),
                selected = state.scope,
                onSelect = vm::setScope,
            )
            Spacer(Modifier.height(8.dp))
            CybrTextField(
                value = state.query,
                onValueChange = vm::setQuery,
                placeholder = "Filter files\u2026",
            )
            if (state.currentDir.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(CybrShapes.Micro)
                        .clickable(onClick = vm::navigateUp)
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CybrIcon("chevron_left", tint = p.accentText, size = 14.dp)
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = state.currentDir,
                        color = p.muted,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.height(6.dp))

            if (!state.error.isNullOrBlank()) {
                CybrErrorCard(message = state.error, onRetry = vm::loadFiles)
                Spacer(Modifier.height(8.dp))
            }

            Column(modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                if (state.isLoading) {
                    Text("Loading files\u2026", color = p.muted, fontSize = 13.sp, modifier = Modifier.padding(12.dp))
                } else if (state.directories.isEmpty() && state.files.isEmpty()) {
                    CybrEmptyState("folder", "No files found", "Try switching scope or clearing search.")
                } else {
                    state.directories.forEach { d ->
                        CybrActionRow(
                            title = d.name,
                            iconName = "folder",
                            trailingText = "Open",
                            onClick = { vm.navigateDir(d.relPath.ifEmpty { d.path }) },
                        )
                        CybrHairline()
                    }
                    state.files.forEach { f ->
                        CybrActionRow(
                            title = f.name,
                            subtitle = f.relPath.takeIf { it != f.name },
                            trailingText = Formatters.formatBytesCompact(f.sizeBytes),
                            onClick = { vm.openFilePreview(f.path.ifEmpty { f.relPath }) },
                        )
                        CybrHairline()
                    }
                }
            }
        }
    }
}

@Composable
private fun FilePreviewSheet(
    preview: FilePreview,
    editingContent: String?,
    saving: Boolean,
    error: String?,
    onBack: () -> Unit,
    onDismiss: () -> Unit,
    onStartEdit: () -> Unit,
    onUpdateEdit: (String) -> Unit,
    onCancelEdit: () -> Unit,
    onSaveEdit: () -> Unit,
    onAttachToChat: () -> Unit,
    onOpenMedia: () -> Unit,
) {
    val p = LocalCybrPalette.current
    val isMarkdown = preview.name.endsWith(".md", true) || preview.name.endsWith(".markdown", true)
    var renderedMd by remember(preview.path) { mutableStateOf(isMarkdown) }

    CybrSheetScaffold(
        title = preview.name,
        onBack = onBack,
        onDismiss = onDismiss,
        trailing = {
            if (editingContent == null && !preview.isBinary && !preview.truncated) {
                CybrIconButton("edit", "Edit file", onStartEdit, tint = p.ink)
            }
            CybrIconButton("attach", "Attach to chat", onAttachToChat, tint = p.accentText)
        },
    ) {
        Column(modifier = Modifier.heightIn(max = 580.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!error.isNullOrBlank()) {
                CybrErrorCard(message = error)
            }

            if (preview.isImage || preview.isVideo || preview.isAudio || preview.isPdf) {
                CybrPrimaryButton(
                    text = "Open in Media Viewer",
                    onClick = onOpenMedia,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else if (editingContent != null) {
                CybrTextField(
                    value = editingContent,
                    onValueChange = onUpdateEdit,
                    placeholder = "File contents",
                    singleLine = false,
                    minLines = 10,
                    maxLines = 22,
                    mono = true,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CybrPrimaryButton(
                        text = if (saving) "Saving\u2026" else "Save File",
                        enabled = !saving,
                        onClick = onSaveEdit,
                        modifier = Modifier.weight(1f),
                    )
                    CybrSecondaryButton(text = "Cancel", onClick = onCancelEdit)
                }
            } else {
                if (isMarkdown) {
                    CybrSegmentedControl(
                        options = listOf(true to "Rendered", false to "Raw Source"),
                        selected = renderedMd,
                        onSelect = { renderedMd = it },
                    )
                }
                Column(modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    if (renderedMd && isMarkdown) {
                        CybrMarkdownText(markdown = preview.content)
                    } else {
                        CybrCodeWell {
                            Box(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                Text(
                                    text = preview.content.ifEmpty { "(Empty file)" },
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
        }
    }
}

/** Unified Agent Edits & Git Uncommitted Diff Review Sheet (flat rows + single code well, zero triple-card soup). */
@Composable
fun ReviewChangesSheet(
    state: DiffUiState,
    vm: FilesViewModel,
    onDismiss: () -> Unit,
    onCommentOnLine: (filePath: String, lineText: String) -> Unit,
) {
    val p = LocalCybrPalette.current
    CybrSheetScaffold(
        title = "Changes & Git",
        onDismiss = onDismiss,
        trailing = {
            CybrIconButton("refresh", "Refresh git", vm::refreshGit, tint = p.muted)
        },
    ) {
        Column(modifier = Modifier.heightIn(max = 580.dp)) {
            CybrSegmentedControl(
                options = listOf(
                    "agent" to "Agent Edits (${state.agentChanges.size})",
                    "git" to "Git Uncommitted",
                ),
                selected = state.tab,
                onSelect = vm::setDiffTab,
            )
            Spacer(Modifier.height(8.dp))

            if (!state.error.isNullOrBlank()) {
                CybrErrorCard(message = state.error, onRetry = vm::refreshGit)
                Spacer(Modifier.height(8.dp))
            }

            Column(modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                if (state.tab == "agent") {
                    if (state.agentChanges.isEmpty()) {
                        CybrEmptyState("diff", "No agent file edits recorded yet")
                    } else {
                        state.agentChanges.forEach { fc ->
                            val key = "agent:${fc.path.ifEmpty { fc.name }}"
                            val expanded = key in state.expandedFiles
                            DiffFileRow(
                                name = fc.name.ifEmpty { fc.path },
                                added = fc.added,
                                removed = fc.removed,
                                expanded = expanded,
                                diff = fc.diff,
                                onToggle = { vm.toggleFileExpanded(key) },
                                onTapLine = { line ->
                                    onCommentOnLine(fc.path.ifEmpty { fc.name }, line)
                                    onDismiss()
                                },
                            )
                            CybrHairline()
                        }
                    }
                } else {
                    if (state.isLoading) {
                        Text("Inspecting git status\u2026", color = p.muted, fontSize = 13.sp, modifier = Modifier.padding(12.dp))
                    } else if (state.gitRepos.isEmpty()) {
                        CybrEmptyState("diff", "No git repositories detected")
                    } else {
                        state.gitRepos.forEach { repo ->
                            CybrSectionHeader(
                                title = "${repo.workspaceName.ifEmpty { "Repository" }} \u00b7 ${repo.branch}",
                                trailing = {
                                    Text(
                                        text = "${repo.stagedCount} staged \u00b7 ${repo.unstagedCount} modified",
                                        color = p.faint,
                                        fontSize = 11.sp,
                                    )
                                },
                            )

                            // Branch chips
                            if (repo.branches.size > 1) {
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    repo.branches.take(8).forEach { br ->
                                        CybrChip(
                                            label = br,
                                            selected = br == repo.branch,
                                            onClick = {
                                                if (br != repo.branch) vm.runGitAction(repo.workspace, "checkout", branch = br)
                                            },
                                        )
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                            }

                            if (repo.files.isEmpty()) {
                                Text("Working tree clean.", color = p.muted, fontSize = 12.5.sp, modifier = Modifier.padding(vertical = 6.dp))
                            } else {
                                repo.files.forEach { f ->
                                    val key = "git:${repo.workspace}:${f.relPath}"
                                    val expanded = key in state.expandedFiles
                                    DiffFileRow(
                                        name = f.relPath.ifEmpty { f.name },
                                        added = f.added,
                                        removed = f.removed,
                                        expanded = expanded,
                                        diff = f.diff,
                                        statusTag = if (f.staged) "Staged" else f.status,
                                        actionLabel = if (f.staged) "Unstage" else "Stage",
                                        onAction = {
                                            vm.runGitAction(
                                                workspace = repo.workspace,
                                                action = if (f.staged) "unstage" else "stage",
                                                filePath = f.relPath.ifEmpty { f.path },
                                            )
                                        },
                                        onStageHunk = { hunkIdx ->
                                            vm.runGitAction(
                                                workspace = repo.workspace,
                                                action = if (f.staged) "unstage_hunk" else "stage_hunk",
                                                filePath = f.relPath.ifEmpty { f.path },
                                                hunkIndex = hunkIdx,
                                            )
                                        },
                                        onToggle = { vm.toggleFileExpanded(key) },
                                        onTapLine = { line ->
                                            onCommentOnLine(f.relPath.ifEmpty { f.name }, line)
                                            onDismiss()
                                        },
                                    )
                                    CybrHairline()
                                }

                                Spacer(Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    CybrTextField(
                                        value = state.commitMessage,
                                        onValueChange = vm::updateCommitMessage,
                                        placeholder = "Commit message\u2026",
                                        modifier = Modifier.weight(1f),
                                    )
                                    CybrPrimaryButton(
                                        text = "Commit",
                                        enabled = !state.actionBusy && state.commitMessage.isNotBlank(),
                                        onClick = {
                                            vm.runGitAction(
                                                workspace = repo.workspace,
                                                action = "commit",
                                                message = state.commitMessage.trim(),
                                                stageAll = repo.stagedCount == 0,
                                            )
                                        },
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    CybrSecondaryButton(
                                        text = "Stash",
                                        enabled = !state.actionBusy,
                                        onClick = { vm.runGitAction(repo.workspace, "stash") },
                                    )
                                    if (repo.stashCount > 0) {
                                        CybrSecondaryButton(
                                            text = "Pop Stash (${repo.stashCount})",
                                            enabled = !state.actionBusy,
                                            onClick = { vm.runGitAction(repo.workspace, "stash_pop") },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiffFileRow(
    name: String,
    added: Int,
    removed: Int,
    expanded: Boolean,
    diff: String,
    statusTag: String = "",
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    onStageHunk: ((Int) -> Unit)? = null,
    onToggle: () -> Unit,
    onTapLine: (String) -> Unit,
) {
    val p = LocalCybrPalette.current
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(CybrShapes.Micro)
                .clickable(onClick = onToggle)
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = name,
                    color = p.ink,
                    fontSize = 13.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (statusTag.isNotEmpty()) Text(statusTag, color = p.faint, fontSize = 11.sp)
                    if (added > 0) Text("+$added", color = p.green, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                    if (removed > 0) Text("-$removed", color = p.red, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                }
            }
            if (actionLabel != null && onAction != null) {
                CybrChip(label = actionLabel, selected = false, onClick = onAction)
                Spacer(Modifier.width(6.dp))
            }
            CybrIcon(if (expanded) "chevron_down" else "chevron_right", tint = p.faint, size = 14.dp)
        }

        if (expanded && diff.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            val hunks = remember(diff) { Formatters.parseUnifiedDiffHunkHeaders(diff) }
            if (hunks.isNotEmpty() && onStageHunk != null) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    hunks.forEachIndexed { idx, _ ->
                        CybrChip(
                            label = "${actionLabel ?: "Stage"} Hunk ${idx + 1}",
                            selected = false,
                            onClick = { onStageHunk(idx) },
                        )
                    }
                }
            }
            CybrCodeWell(contentPadding = PaddingValues(8.dp)) {
                Column(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    diff.lines().take(260).forEach { line ->
                        val bg = when {
                            line.startsWith("+") && !line.startsWith("+++") -> p.greenBg
                            line.startsWith("-") && !line.startsWith("---") -> p.redBg
                            else -> Color.Transparent
                        }
                        val fg = when {
                            line.startsWith("+") && !line.startsWith("+++") -> p.green
                            line.startsWith("-") && !line.startsWith("---") -> p.red
                            line.startsWith("@@") -> p.accentText
                            else -> p.muted
                        }
                        Text(
                            text = line,
                            color = fg,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(bg)
                                .clickable { onTapLine(line) }
                                .padding(horizontal = 4.dp, vertical = 1.dp),
                        )
                    }
                }
            }
        }
    }
}

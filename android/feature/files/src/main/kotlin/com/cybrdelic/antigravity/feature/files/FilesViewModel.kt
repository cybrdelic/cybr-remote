package com.cybrdelic.antigravity.feature.files

import com.cybrdelic.antigravity.core.data.ConversationRepository
import com.cybrdelic.antigravity.core.model.FileChangeItem
import com.cybrdelic.antigravity.core.model.FileEntry
import com.cybrdelic.antigravity.core.model.FilePreview
import com.cybrdelic.antigravity.core.model.GitRepoChanges
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class FilesUiState(
    val convId: String = "",
    val cwd: String = "",
    val scope: String = "all",
    val query: String = "",
    val currentDir: String = "",
    val workspaces: List<String> = emptyList(),
    val directories: List<FileEntry> = emptyList(),
    val files: List<FileEntry> = emptyList(),
    val isLoading: Boolean = false,
    val preview: FilePreview? = null,
    val previewLoading: Boolean = false,
    val editingContent: String? = null,
    val savingFile: Boolean = false,
    val error: String? = null,
    val toast: String? = null,
)

data class DiffUiState(
    val convId: String = "",
    val tab: String = "git", // "agent" | "git"
    val agentChanges: List<FileChangeItem> = emptyList(),
    val gitRepos: List<GitRepoChanges> = emptyList(),
    val expandedFiles: Set<String> = emptySet(),
    val isLoading: Boolean = false,
    val actionBusy: Boolean = false,
    val commitMessage: String = "",
    val error: String? = null,
    val toast: String? = null,
)

/** Unidirectional MVI controller for Workspace File Browser, Inline Editor, and Git Diff Review. */
class FilesViewModel(
    private val repo: ConversationRepository,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) {
    private val _filesState = MutableStateFlow(FilesUiState())
    val filesState: StateFlow<FilesUiState> = _filesState.asStateFlow()

    private val _diffState = MutableStateFlow(DiffUiState())
    val diffState: StateFlow<DiffUiState> = _diffState.asStateFlow()

    // --------------------------------------------------- FILES & EDITOR ----

    fun openFiles(convId: String, cwd: String = "") {
        _filesState.value = FilesUiState(convId = convId, cwd = cwd, isLoading = true)
        loadFiles()
    }

    fun setScope(newScope: String) {
        _filesState.update { it.copy(scope = newScope, currentDir = "") }
        loadFiles()
    }

    fun setQuery(q: String) {
        _filesState.update { it.copy(query = q) }
        loadFiles()
    }

    fun navigateDir(dir: String) {
        _filesState.update { it.copy(currentDir = dir) }
        loadFiles()
    }

    fun navigateUp() {
        val cur = _filesState.value.currentDir.trimEnd('/', '\\')
        if (cur.isEmpty()) return
        val parent = cur.substringBeforeLast('/', "").substringBeforeLast('\\', "")
        navigateDir(if (parent == cur) "" else parent)
    }

    fun loadFiles() {
        val s = _filesState.value
        _filesState.update { it.copy(isLoading = true, error = null) }
        scope.launch {
            runCatching {
                repo.api.listFiles(
                    convId = s.convId,
                    query = s.query,
                    cwd = s.cwd,
                    dir = s.currentDir,
                    scope = s.scope,
                )
            }.onSuccess { res ->
                _filesState.update {
                    it.copy(
                        workspaces = res.workspaces,
                        directories = res.directories,
                        files = res.files,
                        isLoading = false,
                        error = null,
                    )
                }
            }.onFailure { err ->
                _filesState.update { it.copy(isLoading = false, error = err.message ?: "Failed to load files") }
            }
        }
    }

    fun openFilePreview(path: String) {
        val cid = _filesState.value.convId
        _filesState.update { it.copy(previewLoading = true, editingContent = null, error = null) }
        scope.launch {
            runCatching { repo.api.getFilePreview(cid, path) }
                .onSuccess { prev ->
                    _filesState.update { it.copy(preview = prev, previewLoading = false) }
                }
                .onFailure { err ->
                    _filesState.update { it.copy(previewLoading = false, error = err.message ?: "Unable to read file") }
                }
        }
    }

    fun closePreview() = _filesState.update { it.copy(preview = null, editingContent = null) }

    fun startEditing() {
        val prev = _filesState.value.preview ?: return
        if (prev.isBinary || prev.truncated) return
        _filesState.update { it.copy(editingContent = prev.content) }
    }

    fun updateEditingContent(text: String) = _filesState.update { it.copy(editingContent = text) }

    fun cancelEditing() = _filesState.update { it.copy(editingContent = null) }

    fun saveEditing() {
        val s = _filesState.value
        val prev = s.preview ?: return
        val content = s.editingContent ?: return
        _filesState.update { it.copy(savingFile = true, error = null) }
        scope.launch {
            runCatching { repo.api.saveFileContent(s.convId, prev.path, content, prev.mtimeMs) }
                .onSuccess { newMtime ->
                    _filesState.update {
                        it.copy(
                            savingFile = false,
                            preview = prev.copy(content = content, mtimeMs = if (newMtime > 0L) newMtime else prev.mtimeMs),
                            editingContent = null,
                            toast = "Saved ${prev.name}",
                        )
                    }
                }
                .onFailure { err ->
                    _filesState.update { it.copy(savingFile = false, error = err.message ?: "Save failed") }
                }
        }
    }

    fun deleteFile(path: String) {
        val cid = _filesState.value.convId
        scope.launch {
            runCatching { repo.api.deleteFile(cid, path) }
                .onSuccess {
                    _filesState.update { it.copy(preview = null, toast = "Deleted file") }
                    loadFiles()
                }
                .onFailure { err ->
                    _filesState.update { it.copy(error = err.message ?: "Delete failed") }
                }
        }
    }

    // --------------------------------------------------- CHANGES & GIT ----

    fun openDiffs(convId: String, agentChanges: List<FileChangeItem>) {
        _diffState.value = DiffUiState(
            convId = convId,
            tab = if (agentChanges.isNotEmpty()) "agent" else "git",
            agentChanges = agentChanges,
            isLoading = true,
        )
        refreshGit()
    }

    fun setDiffTab(tab: String) = _diffState.update { it.copy(tab = tab) }

    fun toggleFileExpanded(key: String) = _diffState.update { s ->
        val next = if (key in s.expandedFiles) s.expandedFiles - key else s.expandedFiles + key
        s.copy(expandedFiles = next)
    }

    fun updateCommitMessage(msg: String) = _diffState.update { it.copy(commitMessage = msg) }

    fun refreshGit() {
        val cid = _diffState.value.convId
        if (cid.isEmpty()) {
            _diffState.update { it.copy(isLoading = false) }
            return
        }
        _diffState.update { it.copy(isLoading = true, error = null) }
        scope.launch {
            runCatching { repo.api.getGitDiff(cid) }
                .onSuccess { repos ->
                    _diffState.update { it.copy(gitRepos = repos, isLoading = false, error = null) }
                }
                .onFailure { err ->
                    _diffState.update { it.copy(isLoading = false, error = err.message ?: "Failed to load git status") }
                }
        }
    }

    fun runGitAction(
        workspace: String,
        action: String,
        filePath: String = "",
        message: String = "",
        stageAll: Boolean = false,
        branch: String = "",
        hunkIndex: Int = -1,
    ) {
        val cid = _diffState.value.convId
        if (cid.isEmpty()) return
        _diffState.update { it.copy(actionBusy = true, error = null) }
        scope.launch {
            runCatching {
                repo.api.runGitAction(
                    convId = cid,
                    workspace = workspace,
                    action = action,
                    filePath = filePath,
                    message = message,
                    stageAll = stageAll,
                    branch = branch,
                    hunkIndex = hunkIndex,
                    confirm = true,
                )
            }.onSuccess { repos ->
                _diffState.update {
                    it.copy(
                        gitRepos = repos,
                        actionBusy = false,
                        commitMessage = if (action == "commit") "" else it.commitMessage,
                        toast = "Git $action succeeded",
                    )
                }
            }.onFailure { err ->
                _diffState.update { it.copy(actionBusy = false, error = err.message ?: "Git action failed") }
            }
        }
    }

    fun close() = scope.cancel()
}

package com.cybrdelic.antigravity.core.model

import kotlinx.serialization.Serializable

@Serializable
data class WorkspaceInfo(
    val name: String = "",
    val path: String = "",
    val branch: String = "",
    val providers: List<String> = emptyList(),
)

@Serializable
data class WorkspaceListing(
    val workspaces: List<WorkspaceInfo> = emptyList(),
)

@Serializable
data class FileEntry(
    val name: String = "",
    val relPath: String = "",
    val path: String = "",
    val root: String = "",
    val kind: String = "file",
    val mimeType: String = "",
    val urlPath: String = "",
    val thumbUrlPath: String = "",
    val sizeBytes: Long = 0L,
    val isUpload: Boolean = false,
    val isArtifact: Boolean = false,
    val canDelete: Boolean = false,
)

@Serializable
data class FilesListing(
    val workspaces: List<String> = emptyList(),
    val directories: List<FileEntry> = emptyList(),
    val files: List<FileEntry> = emptyList(),
)

@Serializable
data class FilePreview(
    val name: String = "",
    val path: String = "",
    val mimeType: String = "",
    val content: String = "",
    val urlPath: String = "",
    val thumbUrlPath: String = "",
    val sizeBytes: Long = 0L,
    val mtimeMs: Long = 0L,
    val truncated: Boolean = false,
    val isBinary: Boolean = false,
    val isImage: Boolean = false,
    val isVideo: Boolean = false,
    val isAudio: Boolean = false,
    val isPdf: Boolean = false,
)

@Serializable
data class GitFileChange(
    val name: String = "",
    val relPath: String = "",
    val path: String = "",
    val status: String = "M",
    val staged: Boolean = false,
    val unstaged: Boolean = false,
    val added: Int = 0,
    val removed: Int = 0,
    val diff: String = "",
)

@Serializable
data class GitCommitItem(
    val hash: String = "",
    val message: String = "",
    val author: String = "",
    val relativeTime: String = "",
)

@Serializable
data class GitRepoChanges(
    val workspace: String = "",
    val workspaceName: String = "",
    val branch: String = "",
    val ahead: Int = 0,
    val behind: Int = 0,
    val stagedCount: Int = 0,
    val unstagedCount: Int = 0,
    val stashCount: Int = 0,
    val branches: List<String> = emptyList(),
    val files: List<GitFileChange> = emptyList(),
    val recentCommits: List<GitCommitItem> = emptyList(),
)

@Serializable
data class TerminalSession(
    val id: String = "",
    val command: String = "",
    val cwd: String = "",
    val running: Boolean = false,
    val exitCode: Int? = null,
    val output: String = "",
)

@Serializable
data class PreviewPort(
    val port: Int = 0,
    val label: String = "",
    val localUrl: String = "",
    val proxyPath: String = "",
    val common: Boolean = false,
)

@Serializable
data class PromptMacro(
    val id: String = "",
    val trigger: String = "",
    val title: String = "",
    val body: String = "",
)

@Serializable
data class UploadedFileResult(
    val path: String = "",
    val name: String = "",
    val mimeType: String = "",
    val sizeBytes: Long = 0L,
    val urlPath: String = "",
)

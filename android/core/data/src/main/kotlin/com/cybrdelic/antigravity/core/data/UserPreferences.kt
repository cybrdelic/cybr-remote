package com.cybrdelic.antigravity.core.data

import com.cybrdelic.antigravity.core.model.Formatters

/** Immutable snapshot of all persisted user preferences and connection settings. */
data class UserPreferences(
    val lanUrl: String = "",
    val tailscaleUrl: String = "",
    val bridgeToken: String = "",
    val themeId: String = "obsidian",
    val accentId: String = "auto",
    val glassMode: String = "full",
    val transparentGlass: Boolean = false,
    val selectedProvider: String = "gemini",
    val chatEngine: String = "desktop",
    val composerTarget: String = "reply",
    val selectedWorkspace: String = "",
    val geminiModel: String = "gemini-4-neon-high",
    val geminiEffort: String = "high",
    val geminiApproval: String = "ask",
    val codexModel: String = "gpt-5.3-codex",
    val codexEffort: String = "high",
    val codexApproval: String = "ask",
    val claudeModel: String = "claude-sonnet-4-5",
    val claudeEffort: String = "high",
    val claudeApproval: String = "ask",
    val homeSortByRecent: Boolean = false,
    val groupByProject: Boolean = false,
    val fullProgressMode: Boolean = false,
    val showThinking: Boolean = true,
    val showTools: Boolean = true,
    val keepAwake: Boolean = true,
    val notifyOnComplete: Boolean = true,
    val backgroundMonitorEnabled: Boolean = false,
    val usageBudgetTokens: Long = 0L,
) {
    fun modelFor(provider: String): String = when (Formatters.normalizeProviderKey(provider)) {
        "codex" -> codexModel
        "claude" -> claudeModel
        else -> geminiModel
    }

    fun effortFor(provider: String): String = when (Formatters.normalizeProviderKey(provider)) {
        "codex" -> codexEffort
        "claude" -> claudeEffort
        else -> geminiEffort
    }

    fun approvalFor(provider: String): String = when (Formatters.normalizeProviderKey(provider)) {
        "codex" -> codexApproval
        "claude" -> claudeApproval
        else -> geminiApproval
    }

    val allYolo: Boolean
        get() = geminiApproval == "yolo" && codexApproval == "yolo" && claudeApproval == "yolo"
}

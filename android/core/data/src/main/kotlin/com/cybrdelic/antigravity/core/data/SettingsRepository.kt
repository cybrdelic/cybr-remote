package com.cybrdelic.antigravity.core.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.cybrdelic.antigravity.core.model.Formatters
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.cybrDataStore: DataStore<Preferences> by preferencesDataStore(name = "cybr_remote_v6_prefs")

/** Build-time fallback defaults injected from CYBR_CONFIG_DIR via BuildConfig. */
data class BuildDefaultBridgeConfig(
    val lanUrl: String = "",
    val tailscaleUrl: String = "",
    val token: String = "",
)

/**
 * Reactive DataStore + Android Keystore settings repository with automatic one-time
 * migration from CybrRemote v5.0 SharedPreferences (`ag_native` / `antigravity_prefs`).
 */
class SettingsRepository(
    private val context: Context,
    private val buildDefaults: BuildDefaultBridgeConfig = BuildDefaultBridgeConfig(),
    private val vault: SecretVault = AndroidKeystoreTokenVault(),
) {
    private val store: DataStore<Preferences> get() = context.cybrDataStore

    val preferences: Flow<UserPreferences> = store.data.map { p ->
        val rawTok = p[KEY_BRIDGE_TOKEN_ENC].orEmpty()
        val decryptedTok = if (rawTok.isNotEmpty()) vault.decrypt(rawTok) else buildDefaults.token
        UserPreferences(
            lanUrl = p[KEY_LAN_URL]?.takeIf { it.isNotBlank() } ?: buildDefaults.lanUrl,
            tailscaleUrl = p[KEY_TS_URL]?.takeIf { it.isNotBlank() } ?: buildDefaults.tailscaleUrl,
            bridgeToken = decryptedTok,
            themeId = p[KEY_THEME_ID] ?: "obsidian",
            accentId = p[KEY_ACCENT_ID] ?: "auto",
            glassMode = p[KEY_GLASS_MODE] ?: "full",
            transparentGlass = p[KEY_TRANSPARENT_GLASS] ?: false,
            selectedProvider = p[KEY_SELECTED_PROVIDER] ?: "gemini",
            chatEngine = p[KEY_CHAT_ENGINE] ?: "desktop",
            composerTarget = p[KEY_COMPOSER_TARGET] ?: "reply",
            selectedWorkspace = p[KEY_SELECTED_WORKSPACE] ?: "",
            geminiModel = p[KEY_GEMINI_MODEL] ?: "gemini-4-neon-high",
            geminiEffort = p[KEY_GEMINI_EFFORT] ?: "high",
            geminiApproval = p[KEY_GEMINI_APPROVAL] ?: "ask",
            codexModel = p[KEY_CODEX_MODEL] ?: "gpt-5.3-codex",
            codexEffort = p[KEY_CODEX_EFFORT] ?: "high",
            codexApproval = p[KEY_CODEX_APPROVAL] ?: "ask",
            claudeModel = p[KEY_CLAUDE_MODEL] ?: "claude-sonnet-4-5",
            claudeEffort = p[KEY_CLAUDE_EFFORT] ?: "high",
            claudeApproval = p[KEY_CLAUDE_APPROVAL] ?: "ask",
            homeSortByRecent = p[KEY_HOME_SORT_RECENT] ?: false,
            groupByProject = p[KEY_GROUP_BY_PROJECT] ?: false,
            fullProgressMode = p[KEY_FULL_PROGRESS] ?: false,
            showThinking = p[KEY_SHOW_THINKING] ?: true,
            showTools = p[KEY_SHOW_TOOLS] ?: true,
            keepAwake = p[KEY_KEEP_AWAKE] ?: true,
            notifyOnComplete = p[KEY_NOTIFY_COMPLETE] ?: true,
            backgroundMonitorEnabled = p[KEY_BG_MONITOR] ?: false,
            usageBudgetTokens = p[KEY_USAGE_BUDGET] ?: 0L,
        )
    }

    /** Seamlessly imports v5.0 SharedPreferences once and wipes the plaintext token. */
    suspend fun migrateFromV5IfNeeded() {
        val current = store.data.first()
        if (current[KEY_V5_MIGRATED] == true) return

        val legacyNames = listOf("ag_native_prefs", "antigravity_prefs", "cybr_remote_prefs")
        val legacy = legacyNames
            .map { context.getSharedPreferences(it, Context.MODE_PRIVATE) }
            .firstOrNull { it.all.isNotEmpty() }

        store.edit { prefs ->
            if (legacy != null) {
                legacy.getString("lanUrl", null)?.takeIf { it.isNotBlank() }?.let { prefs[KEY_LAN_URL] = it }
                legacy.getString("tailscaleUrl", null)?.takeIf { it.isNotBlank() }?.let { prefs[KEY_TS_URL] = it }
                legacy.getString("token", null)?.takeIf { it.isNotBlank() }?.let {
                    prefs[KEY_BRIDGE_TOKEN_ENC] = vault.encrypt(it)
                }
                legacy.getString("themeId", null)?.let { prefs[KEY_THEME_ID] = it }
                legacy.getString("accentId", null)?.let { prefs[KEY_ACCENT_ID] = it }
                legacy.getString("glassMode", null)?.let { prefs[KEY_GLASS_MODE] = it }
                if (legacy.contains("transparentGlass")) prefs[KEY_TRANSPARENT_GLASS] = legacy.getBoolean("transparentGlass", false)
                legacy.getString("selectedProvider", null)?.let { prefs[KEY_SELECTED_PROVIDER] = it }
                legacy.getString("chatEngine", null)?.let { prefs[KEY_CHAT_ENGINE] = it }
                legacy.getString("composerTarget", null)?.let { prefs[KEY_COMPOSER_TARGET] = it }
                legacy.getString("selectedWorkspace", null)?.let { prefs[KEY_SELECTED_WORKSPACE] = it }
                legacy.getString("preferredModel_gemini", null)?.let { prefs[KEY_GEMINI_MODEL] = it }
                legacy.getString("preferredModel_codex", null)?.let { prefs[KEY_CODEX_MODEL] = it }
                legacy.getString("preferredModel_claude", null)?.let { prefs[KEY_CLAUDE_MODEL] = it }
                legacy.getString("approvalMode_gemini", null)?.let { prefs[KEY_GEMINI_APPROVAL] = Formatters.normalizeApprovalMode(it) }
                legacy.getString("approvalMode_codex", null)?.let { prefs[KEY_CODEX_APPROVAL] = Formatters.normalizeApprovalMode(it) }
                legacy.getString("approvalMode_claude", null)?.let { prefs[KEY_CLAUDE_APPROVAL] = Formatters.normalizeApprovalMode(it) }
                // Wipe legacy plaintext token after encrypting into Keystore
                legacy.edit().remove("token").apply()
            }
            prefs[KEY_V5_MIGRATED] = true
        }
    }

    suspend fun updateBridgeConfig(lanUrl: String, tailscaleUrl: String, token: String) {
        store.edit {
            it[KEY_LAN_URL] = lanUrl.trim()
            it[KEY_TS_URL] = tailscaleUrl.trim()
            if (token.trim().isNotEmpty()) {
                it[KEY_BRIDGE_TOKEN_ENC] = vault.encrypt(token.trim())
            }
        }
    }

    suspend fun setTheme(themeId: String, accentId: String) {
        store.edit {
            it[KEY_THEME_ID] = themeId
            it[KEY_ACCENT_ID] = accentId
        }
    }

    suspend fun setGlassMode(mode: String) { store.edit { it[KEY_GLASS_MODE] = mode } }
    suspend fun setTransparentGlass(enabled: Boolean) { store.edit { it[KEY_TRANSPARENT_GLASS] = enabled } }
    suspend fun setSelectedProvider(provider: String) { store.edit { it[KEY_SELECTED_PROVIDER] = Formatters.normalizeProviderKey(provider) } }
    suspend fun setChatEngine(engine: String) { store.edit { it[KEY_CHAT_ENGINE] = engine } }
    suspend fun setComposerTarget(target: String) { store.edit { it[KEY_COMPOSER_TARGET] = target } }
    suspend fun setSelectedWorkspace(path: String) { store.edit { it[KEY_SELECTED_WORKSPACE] = path.trim() } }
    suspend fun setHomeSortByRecent(recent: Boolean) { store.edit { it[KEY_HOME_SORT_RECENT] = recent } }
    suspend fun setGroupByProject(group: Boolean) { store.edit { it[KEY_GROUP_BY_PROJECT] = group } }
    suspend fun setFullProgressMode(full: Boolean) { store.edit { it[KEY_FULL_PROGRESS] = full } }
    suspend fun setShowThinking(show: Boolean) { store.edit { it[KEY_SHOW_THINKING] = show } }
    suspend fun setShowTools(show: Boolean) { store.edit { it[KEY_SHOW_TOOLS] = show } }
    suspend fun setKeepAwake(keep: Boolean) { store.edit { it[KEY_KEEP_AWAKE] = keep } }
    suspend fun setNotifyOnComplete(notify: Boolean) { store.edit { it[KEY_NOTIFY_COMPLETE] = notify } }
    suspend fun setBackgroundMonitorEnabled(enabled: Boolean) { store.edit { it[KEY_BG_MONITOR] = enabled } }
    suspend fun setUsageBudgetTokens(tokens: Long) { store.edit { it[KEY_USAGE_BUDGET] = tokens.coerceAtLeast(0L) } }

    suspend fun setProviderDefaults(provider: String, model: String? = null, effort: String? = null, approval: String? = null) {
        store.edit { p ->
            when (Formatters.normalizeProviderKey(provider)) {
                "codex" -> {
                    model?.let { p[KEY_CODEX_MODEL] = it }
                    effort?.let { p[KEY_CODEX_EFFORT] = it }
                    approval?.let { p[KEY_CODEX_APPROVAL] = Formatters.normalizeApprovalMode(it) }
                }
                "claude" -> {
                    model?.let { p[KEY_CLAUDE_MODEL] = it }
                    effort?.let { p[KEY_CLAUDE_EFFORT] = it }
                    approval?.let { p[KEY_CLAUDE_APPROVAL] = Formatters.normalizeApprovalMode(it) }
                }
                else -> {
                    model?.let { p[KEY_GEMINI_MODEL] = it }
                    effort?.let { p[KEY_GEMINI_EFFORT] = it }
                    approval?.let { p[KEY_GEMINI_APPROVAL] = Formatters.normalizeApprovalMode(it) }
                }
            }
        }
    }

    suspend fun setYoloAllProviders(enabled: Boolean) {
        val mode = if (enabled) "yolo" else "ask"
        store.edit {
            it[KEY_GEMINI_APPROVAL] = mode
            it[KEY_CODEX_APPROVAL] = mode
            it[KEY_CLAUDE_APPROVAL] = mode
        }
    }

    private companion object {
        val KEY_V5_MIGRATED = booleanPreferencesKey("v5_migrated")
        val KEY_LAN_URL = stringPreferencesKey("lan_url")
        val KEY_TS_URL = stringPreferencesKey("tailscale_url")
        val KEY_BRIDGE_TOKEN_ENC = stringPreferencesKey("bridge_token_enc")
        val KEY_THEME_ID = stringPreferencesKey("theme_id")
        val KEY_ACCENT_ID = stringPreferencesKey("accent_id")
        val KEY_GLASS_MODE = stringPreferencesKey("glass_mode")
        val KEY_TRANSPARENT_GLASS = booleanPreferencesKey("transparent_glass")
        val KEY_SELECTED_PROVIDER = stringPreferencesKey("selected_provider")
        val KEY_CHAT_ENGINE = stringPreferencesKey("chat_engine")
        val KEY_COMPOSER_TARGET = stringPreferencesKey("composer_target")
        val KEY_SELECTED_WORKSPACE = stringPreferencesKey("selected_workspace")
        val KEY_GEMINI_MODEL = stringPreferencesKey("gemini_model")
        val KEY_GEMINI_EFFORT = stringPreferencesKey("gemini_effort")
        val KEY_GEMINI_APPROVAL = stringPreferencesKey("gemini_approval")
        val KEY_CODEX_MODEL = stringPreferencesKey("codex_model")
        val KEY_CODEX_EFFORT = stringPreferencesKey("codex_effort")
        val KEY_CODEX_APPROVAL = stringPreferencesKey("codex_approval")
        val KEY_CLAUDE_MODEL = stringPreferencesKey("claude_model")
        val KEY_CLAUDE_EFFORT = stringPreferencesKey("claude_effort")
        val KEY_CLAUDE_APPROVAL = stringPreferencesKey("claude_approval")
        val KEY_HOME_SORT_RECENT = booleanPreferencesKey("home_sort_recent")
        val KEY_GROUP_BY_PROJECT = booleanPreferencesKey("group_by_project")
        val KEY_FULL_PROGRESS = booleanPreferencesKey("full_progress")
        val KEY_SHOW_THINKING = booleanPreferencesKey("show_thinking")
        val KEY_SHOW_TOOLS = booleanPreferencesKey("show_tools")
        val KEY_KEEP_AWAKE = booleanPreferencesKey("keep_awake")
        val KEY_NOTIFY_COMPLETE = booleanPreferencesKey("notify_complete")
        val KEY_BG_MONITOR = booleanPreferencesKey("bg_monitor")
        val KEY_USAGE_BUDGET = longPreferencesKey("usage_budget_tokens")
    }
}

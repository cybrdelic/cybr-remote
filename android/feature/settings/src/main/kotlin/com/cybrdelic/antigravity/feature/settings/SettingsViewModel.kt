package com.cybrdelic.antigravity.feature.settings

import com.cybrdelic.antigravity.core.data.ConversationRepository
import com.cybrdelic.antigravity.core.data.SettingsRepository
import com.cybrdelic.antigravity.core.data.UserPreferences
import com.cybrdelic.antigravity.core.model.BridgeHealth
import com.cybrdelic.antigravity.core.model.ProviderAccountQuota
import com.cybrdelic.antigravity.core.model.ProviderModelCatalog
import com.cybrdelic.antigravity.core.model.ProviderSetting
import com.cybrdelic.antigravity.core.model.UsageSummary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

data class SettingsUiState(
    val prefs: UserPreferences = UserPreferences(),
    val lanInput: String = "",
    val tsInput: String = "",
    val tokenInput: String = "",
    val testingBridge: Boolean = false,
    val bridgeTestResult: String? = null,
    val health: BridgeHealth? = null,
    val routeLabel: String = "Offline",
    val latencyMs: Long = -1L,
    val providerSettings: Map<String, ProviderSetting> = emptyMap(),
    val modelCatalogs: List<ProviderModelCatalog> = emptyList(),
    val usageSummary: UsageSummary? = null,
    val providerQuotas: List<ProviderAccountQuota> = emptyList(),
    val loadingUsage: Boolean = false,
    val probingQuotas: Boolean = false,
    val claimingResetId: String? = null,
    val error: String? = null,
)

class SettingsViewModel(
    private val settingsRepo: SettingsRepository,
    private val convRepo: ConversationRepository,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) {
    private val _state = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    init {
        scope.launch {
            settingsRepo.preferences.collect { p ->
                _state.update { s ->
                    s.copy(
                        prefs = p,
                        lanInput = if (s.lanInput.isEmpty()) p.lanUrl else s.lanInput,
                        tsInput = if (s.tsInput.isEmpty()) p.tailscaleUrl else s.tsInput,
                        tokenInput = if (s.tokenInput.isEmpty()) p.bridgeToken else s.tokenInput,
                    )
                }
            }
        }
        scope.launch {
            convRepo.feed.collect { snap ->
                _state.update { it.copy(health = snap.health, routeLabel = snap.routeLabel, latencyMs = snap.latencyMs) }
            }
        }
    }

    fun updateLanInput(v: String) = _state.update { it.copy(lanInput = v) }
    fun updateTsInput(v: String) = _state.update { it.copy(tsInput = v) }
    fun updateTokenInput(v: String) = _state.update { it.copy(tokenInput = v) }

    fun saveAndTestBridge() {
        val s = _state.value
        _state.update { it.copy(testingBridge = true, bridgeTestResult = null) }
        scope.launch {
            settingsRepo.updateBridgeConfig(s.lanInput, s.tsInput, s.tokenInput)
            convRepo.api.configure(s.lanInput, s.tsInput, s.tokenInput)
            convRepo.refreshHealth()
                .onSuccess { h ->
                    _state.update {
                        it.copy(
                            testingBridge = false,
                            health = h,
                            bridgeTestResult = "Connected (${convRepo.api.failover.activeLabel()} \u00b7 ${convRepo.api.failover.lastLatencyMs()}ms)",
                        )
                    }
                    convRepo.refreshFeed(forceFresh = true)
                }
                .onFailure { err ->
                    _state.update { it.copy(testingBridge = false, bridgeTestResult = "Error: ${err.message}") }
                }
        }
    }

    fun setTheme(themeId: String, accentId: String = _state.value.prefs.accentId) {
        scope.launch { settingsRepo.setTheme(themeId, accentId) }
    }

    fun setAccent(accentId: String) {
        scope.launch { settingsRepo.setTheme(_state.value.prefs.themeId, accentId) }
    }

    fun setGlassMode(mode: String) { scope.launch { settingsRepo.setGlassMode(mode) } }
    fun setTransparentGlass(enabled: Boolean) { scope.launch { settingsRepo.setTransparentGlass(enabled) } }
    fun setChatEngine(engine: String) {
        scope.launch {
            settingsRepo.setChatEngine(engine)
            runCatching {
                convRepo.api.updateProviderSettings(
                    buildJsonObject { put("gemini", buildJsonObject { put("engine", engine) }) },
                )
            }
        }
    }

    fun setYoloAll(enabled: Boolean) {
        scope.launch {
            settingsRepo.setYoloAllProviders(enabled)
            val mode = if (enabled) "yolo" else "ask"
            runCatching {
                convRepo.api.updateProviderSettings(
                    buildJsonObject {
                        put("gemini", buildJsonObject { put("approvalMode", mode) })
                        put("codex", buildJsonObject { put("approvalMode", mode) })
                        put("claude", buildJsonObject { put("approvalMode", mode) })
                    },
                )
            }
        }
    }

    fun setProviderDefaults(provider: String, model: String? = null, effort: String? = null, approval: String? = null) {
        scope.launch {
            settingsRepo.setProviderDefaults(provider, model, effort, approval)
            runCatching {
                convRepo.api.updateProviderSettings(
                    buildJsonObject {
                        put(
                            provider,
                            buildJsonObject {
                                model?.let { put("model", it) }
                                effort?.let { put("effort", it) }
                                approval?.let { put("approvalMode", it) }
                            },
                        )
                    },
                )
            }
        }
    }

    fun setShowThinking(v: Boolean) { scope.launch { settingsRepo.setShowThinking(v) } }
    fun setShowTools(v: Boolean) { scope.launch { settingsRepo.setShowTools(v) } }
    fun setKeepAwake(v: Boolean) { scope.launch { settingsRepo.setKeepAwake(v) } }
    fun setNotifyOnComplete(v: Boolean) { scope.launch { settingsRepo.setNotifyOnComplete(v) } }
    fun setBackgroundMonitor(v: Boolean) { scope.launch { settingsRepo.setBackgroundMonitorEnabled(v) } }
    fun setUsageBudget(tokens: Long) { scope.launch { settingsRepo.setUsageBudgetTokens(tokens) } }

    fun loadProviderCatalogs() {
        scope.launch {
            runCatching { convRepo.api.getProviderModels() }
                .onSuccess { list -> _state.update { it.copy(modelCatalogs = list) } }
            runCatching { convRepo.api.getProviderSettings() }
                .onSuccess { map -> _state.update { it.copy(providerSettings = map) } }
        }
    }

    fun loadUsageAndQuotas() {
        _state.update { it.copy(loadingUsage = true, error = null) }
        scope.launch {
            val usage = runCatching { convRepo.api.getUsageSummary() }.getOrNull()
            val quotas = runCatching { convRepo.api.getProviderQuotas() }.getOrElse { emptyList() }
            _state.update {
                it.copy(
                    usageSummary = usage ?: it.usageSummary,
                    providerQuotas = quotas.ifEmpty { it.providerQuotas },
                    loadingUsage = false,
                )
            }
        }
    }

    fun probeQuotas() {
        _state.update { it.copy(probingQuotas = true) }
        scope.launch {
            runCatching { convRepo.api.probeProviderQuotas() }
                .onSuccess { quotas -> _state.update { it.copy(providerQuotas = quotas, probingQuotas = false) } }
                .onFailure { err -> _state.update { it.copy(probingQuotas = false, error = err.message) } }
        }
    }

    fun claimBankedReset(resetId: String) {
        _state.update { it.copy(claimingResetId = resetId) }
        scope.launch {
            runCatching { convRepo.api.claimBankedReset(resetId) }
                .onSuccess { quotas -> _state.update { it.copy(providerQuotas = quotas, claimingResetId = null) } }
                .onFailure { err -> _state.update { it.copy(claimingResetId = null, error = err.message) } }
        }
    }

    fun close() = scope.cancel()
}

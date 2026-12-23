package com.cybrdelic.antigravity

import android.content.Context
import com.cybrdelic.antigravity.core.data.BuildDefaultBridgeConfig
import com.cybrdelic.antigravity.core.data.ConversationRepository
import com.cybrdelic.antigravity.core.data.SettingsRepository
import com.cybrdelic.antigravity.core.data.TranscriptCache
import com.cybrdelic.antigravity.core.network.BridgeApiClient
import com.cybrdelic.antigravity.core.network.BridgeSseClient
import com.cybrdelic.antigravity.core.network.EndpointFailoverPolicy
import com.cybrdelic.antigravity.feature.chat.ChatViewModel
import com.cybrdelic.antigravity.feature.files.FilesViewModel
import com.cybrdelic.antigravity.feature.home.HomeViewModel
import com.cybrdelic.antigravity.feature.settings.SettingsViewModel
import com.cybrdelic.antigravity.feature.terminal.TerminalViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.File

/**
 * Explicit, zero-magic compile-time dependency graph for CybrRemote v6.0.
 * Single source of truth shared by MainActivity, BridgeMonitorService, and CybrWidgetProvider.
 */
class AppContainer(appContext: Context) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val failoverPolicy = EndpointFailoverPolicy()
    val apiClient = BridgeApiClient(failover = failoverPolicy)
    val sseClient = BridgeSseClient(apiClient = apiClient)

    val settingsRepository = SettingsRepository(
        context = appContext,
        buildDefaults = BuildDefaultBridgeConfig(
            lanUrl = BuildConfig.DEFAULT_LAN_URL,
            tailscaleUrl = BuildConfig.DEFAULT_TAILSCALE_URL,
            token = BuildConfig.DEFAULT_BRIDGE_TOKEN,
        ),
    )

    val transcriptCache = TranscriptCache(cacheDir = File(appContext.cacheDir, "transcripts_v6"))

    val conversationRepository = ConversationRepository(
        api = apiClient,
        sse = sseClient,
        transcriptCache = transcriptCache,
        feedCacheFile = File(appContext.cacheDir, "feed_cache_v6.json"),
    )

    /** Authenticated OkHttpClient used by Coil 3 for thumbnails & full images. */
    val imageHttpClient: OkHttpClient = apiClient.httpClient.newBuilder()
        .addInterceptor { chain ->
            val tok = apiClient.token()
            val req = if (tok.isNotEmpty() && chain.request().header("Authorization") == null) {
                chain.request().newBuilder().header("Authorization", "Bearer $tok").build()
            } else {
                chain.request()
            }
            chain.proceed(req)
        }
        .build()

    val homeViewModel = HomeViewModel(conversationRepository, settingsRepository)
    val chatViewModel = ChatViewModel(conversationRepository, settingsRepository, appScope)
    val filesViewModel = FilesViewModel(conversationRepository, appScope)
    val terminalViewModel = TerminalViewModel(conversationRepository, appScope)
    val settingsViewModel = SettingsViewModel(settingsRepository, conversationRepository, appScope)

    init {
        appScope.launch {
            conversationRepository.hydrateFeedFromCache()
            settingsRepository.migrateFromV5IfNeeded()
            var lastConfigKey = ""
            settingsRepository.preferences.collect { prefs ->
                apiClient.configure(prefs.lanUrl, prefs.tailscaleUrl, prefs.bridgeToken)
                val cfgKey = "${prefs.lanUrl}|${prefs.tailscaleUrl}|${prefs.bridgeToken.hashCode()}"
                if (cfgKey != lastConfigKey && (prefs.lanUrl.isNotBlank() || prefs.tailscaleUrl.isNotBlank())) {
                    lastConfigKey = cfgKey
                    homeViewModel.refresh(forceFresh = true)
                }
            }
        }
    }
}

package com.cybrdelic.antigravity

import android.content.Intent
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.speech.RecognizerIntent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowInsetsControllerCompat
import com.cybrdelic.antigravity.core.design.CybrActionRow
import com.cybrdelic.antigravity.core.design.CybrSectionHeader
import com.cybrdelic.antigravity.core.design.CybrSheetScaffold
import com.cybrdelic.antigravity.core.design.CybrSwitchRow
import com.cybrdelic.antigravity.core.design.CybrTheme
import com.cybrdelic.antigravity.core.design.CybrThemeCatalog
import com.cybrdelic.antigravity.core.model.MediaItem
import com.cybrdelic.antigravity.feature.chat.ChatScreen
import com.cybrdelic.antigravity.feature.files.FilesBrowserSheet
import com.cybrdelic.antigravity.feature.files.ReviewChangesSheet
import com.cybrdelic.antigravity.feature.home.HomeFilter
import com.cybrdelic.antigravity.feature.home.HomeScreen
import com.cybrdelic.antigravity.feature.media.MediaLightboxOverlay
import com.cybrdelic.antigravity.feature.settings.ProviderDefaultsSheet
import com.cybrdelic.antigravity.feature.settings.SettingsScreen
import com.cybrdelic.antigravity.feature.settings.ThemeStudioSheet
import com.cybrdelic.antigravity.feature.settings.UsageCreditsSheet
import com.cybrdelic.antigravity.feature.terminal.DevPreviewSheet
import com.cybrdelic.antigravity.feature.terminal.PromptMacrosSheet
import com.cybrdelic.antigravity.feature.terminal.TerminalSheet

private sealed interface AppRoute {
    data object Home : AppRoute
    data class Chat(val convId: String, val isNewDraft: Boolean = false) : AppRoute
    data object Settings : AppRoute
}

private sealed interface GlobalSheet {
    data object None : GlobalSheet
    data object HomeFilters : GlobalSheet
    data class HomeConversationMenu(val conversation: com.cybrdelic.antigravity.core.model.ConversationItem) : GlobalSheet
    data object Files : GlobalSheet
    data object Diffs : GlobalSheet
    data object Terminal : GlobalSheet
    data object DevPreview : GlobalSheet
    data object Macros : GlobalSheet
    data object ThemeStudio : GlobalSheet
    data object ProviderDefaults : GlobalSheet
    data object Usage : GlobalSheet
}

private data class LightboxRequest(
    val items: List<MediaItem>,
    val initialIndex: Int,
)

/**
 * Thin platform shell Activity (~200 lines vs legacy 9,896-line monolith).
 * Owns only Android window chrome (edge-to-edge, transparent launcher blur, keep-awake),
 * share-intent / deep-link intake, and ActivityResult launchers.
 */
class MainActivity : ComponentActivity() {
    private val container: AppContainer get() = (application as CybrApplication).container

    private var activeRoute by mutableStateOf<AppRoute>(AppRoute.Home)
    private var activeSheet by mutableStateOf<GlobalSheet>(GlobalSheet.None)
    private var lightbox by mutableStateOf<LightboxRequest?>(null)

    private val pickFileLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) uploadUriToActiveChat(uri)
    }

    private val voiceLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val spoken = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
        if (spoken.isNotBlank()) {
            val cur = container.chatViewModel.state.value.draftText
            container.chatViewModel.updateDraft(if (cur.isBlank()) spoken else "$cur $spoken")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        setContent {
            val prefs by container.settingsRepository.preferences.collectAsState(
                initial = com.cybrdelic.antigravity.core.data.UserPreferences(),
            )
            val palette = remember(prefs.themeId, prefs.accentId, prefs.glassMode, prefs.transparentGlass) {
                CybrThemeCatalog.buildPalette(
                    themeId = prefs.themeId,
                    accentId = prefs.accentId,
                    glassMode = prefs.glassMode,
                    transparentGlass = prefs.transparentGlass,
                )
            }

            // Apply Android window blur, transparent launcher glass, system bars & keep-awake
            LaunchedEffect(palette.lightMode, palette.transparentGlass, palette.bg, prefs.keepAwake) {
                applyWindowAppearance(palette.lightMode, palette.transparentGlass, palette.bg.toArgb(), prefs.keepAwake)
            }

            // Sync foreground monitor service with user setting
            LaunchedEffect(prefs.backgroundMonitorEnabled) {
                runCatching { BridgeMonitorService.syncRunningState(this@MainActivity, prefs.backgroundMonitorEnabled) }
            }

            // Keep home-screen widget in sync with conversation feed
            val feedSnap by container.conversationRepository.feed.collectAsState()
            LaunchedEffect(feedSnap.conversations) {
                runCatching { CybrWidgetProvider.refreshAll(this@MainActivity, feedSnap.conversations) }
            }

            CybrTheme(palette = palette) {
                CybrAppRoot()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    @Composable
    private fun CybrAppRoot() {
        val homeState by container.homeViewModel.uiState.collectAsState()
        val chatState by container.chatViewModel.state.collectAsState()
        val filesState by container.filesViewModel.filesState.collectAsState()
        val diffState by container.filesViewModel.diffState.collectAsState()
        val terminalState by container.terminalViewModel.terminal.collectAsState()
        val previewState by container.terminalViewModel.preview.collectAsState()
        val macrosState by container.terminalViewModel.macros.collectAsState()
        val settingsState by container.settingsViewModel.state.collectAsState()

        BackHandler(enabled = lightbox != null || activeSheet != GlobalSheet.None || activeRoute != AppRoute.Home) {
            when {
                lightbox != null -> lightbox = null
                activeSheet != GlobalSheet.None -> activeSheet = GlobalSheet.None
                activeRoute is AppRoute.Settings -> activeRoute = AppRoute.Home
                activeRoute is AppRoute.Chat -> {
                    activeRoute = AppRoute.Home
                    container.homeViewModel.refresh(forceFresh = true)
                }
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            when (val r = activeRoute) {
                AppRoute.Home -> HomeScreen(
                    state = homeState,
                    onOpenConversation = { conv ->
                        container.chatViewModel.openConversation(conv.id, conv.displayTitle())
                        activeRoute = AppRoute.Chat(conv.id)
                    },
                    onNewChat = {
                        container.chatViewModel.openNewDraft()
                        activeRoute = AppRoute.Chat("", isNewDraft = true)
                    },
                    onOpenSettings = {
                        container.settingsViewModel.loadProviderCatalogs()
                        activeRoute = AppRoute.Settings
                    },
                    onOpenUsage = {
                        container.settingsViewModel.loadUsageAndQuotas()
                        activeSheet = GlobalSheet.Usage
                    },
                    onOpenFilters = { activeSheet = GlobalSheet.HomeFilters },
                    onOpenTerminal = {
                        container.terminalViewModel.openTerminal(prefsWorkspace())
                        activeSheet = GlobalSheet.Terminal
                    },
                    onRefresh = { container.homeViewModel.refresh(forceFresh = true) },
                    onSetFilter = container.homeViewModel::setFilter,
                    onToggleSearch = container.homeViewModel::toggleSearch,
                    onSearchChange = container.homeViewModel::setSearchQuery,
                    onToggleAccordion = container.homeViewModel::toggleAccordion,
                    onToggleSelect = container.homeViewModel::toggleSelection,
                    onClearSelection = container.homeViewModel::clearSelection,
                    onArchiveSelected = container.homeViewModel::archiveSelected,
                    onDeleteSelected = container.homeViewModel::deleteSelected,
                    onLongPressConversation = { conv ->
                        if (homeState.inSelectionMode) container.homeViewModel.toggleSelection(conv.id)
                        else activeSheet = GlobalSheet.HomeConversationMenu(conv)
                    },
                )

                is AppRoute.Chat -> ChatScreen(
                    state = chatState,
                    resolveUrl = container.apiClient::resolveAbsoluteUrl,
                    onBack = {
                        activeRoute = AppRoute.Home
                        container.homeViewModel.refresh(forceFresh = true)
                    },
                    onOpenFiles = {
                        container.filesViewModel.openFiles(chatState.convId, chatState.selectedWorkspace)
                        activeSheet = GlobalSheet.Files
                    },
                    onOpenDiffs = {
                        container.filesViewModel.openDiffs(chatState.convId, chatState.filesChanged)
                        activeSheet = GlobalSheet.Diffs
                    },
                    onOpenTerminal = {
                        container.terminalViewModel.openTerminal(chatState.selectedWorkspace)
                        activeSheet = GlobalSheet.Terminal
                    },
                    onOpenMacros = {
                        container.terminalViewModel.loadMacros()
                        activeSheet = GlobalSheet.Macros
                    },
                    onPickAttachment = { pickFileLauncher.launch(arrayOf("*/*")) },
                    onVoiceInput = ::launchVoiceInput,
                    onOpenMedia = { items, idx -> lightbox = LightboxRequest(items, idx) },
                    onOpenLink = { url -> openExternalOrFileLink(url) },
                    onOpenConversationById = { cid ->
                        container.chatViewModel.openConversation(cid)
                        activeRoute = AppRoute.Chat(cid)
                    },
                    vm = container.chatViewModel,
                )

                AppRoute.Settings -> SettingsScreen(
                    state = settingsState,
                    vm = container.settingsViewModel,
                    onBack = { activeRoute = AppRoute.Home },
                    onOpenThemeStudio = { activeSheet = GlobalSheet.ThemeStudio },
                    onOpenProviderDefaults = {
                        container.settingsViewModel.loadProviderCatalogs()
                        activeSheet = GlobalSheet.ProviderDefaults
                    },
                    onOpenUsage = {
                        container.settingsViewModel.loadUsageAndQuotas()
                        activeSheet = GlobalSheet.Usage
                    },
                    onOpenDevPreview = {
                        container.terminalViewModel.loadPreviewPorts()
                        activeSheet = GlobalSheet.DevPreview
                    },
                )
            }

            // Global Modal Sheet Scrim & Host
            if (activeSheet != GlobalSheet.None) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.48f))
                        .clickable { activeSheet = GlobalSheet.None },
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Box(modifier = Modifier.clickable(enabled = false) {}) {
                        when (activeSheet) {
                            GlobalSheet.None -> Unit
                            GlobalSheet.HomeFilters -> HomeFiltersSheet(
                                homeState = homeState,
                                onSelectFilter = { f ->
                                    container.homeViewModel.setFilter(f)
                                    activeSheet = GlobalSheet.None
                                },
                                onToggleSort = container.homeViewModel::setSortByRecent,
                                onToggleGroup = container.homeViewModel::setGroupByProject,
                                onDismiss = { activeSheet = GlobalSheet.None },
                            )
                            is GlobalSheet.HomeConversationMenu -> {
                                val conv = (activeSheet as GlobalSheet.HomeConversationMenu).conversation
                                CybrSheetScaffold(title = conv.displayTitle(), onDismiss = { activeSheet = GlobalSheet.None }) {
                                    Column {
                                        CybrActionRow(
                                            title = if (conv.pinned) "Unpin Conversation" else "Pin to Top",
                                            onClick = { container.homeViewModel.togglePin(conv); activeSheet = GlobalSheet.None },
                                        )
                                        CybrActionRow(
                                            title = if (conv.starred) "Remove Star" else "Star Conversation",
                                            onClick = { container.homeViewModel.toggleStar(conv); activeSheet = GlobalSheet.None },
                                        )
                                        if (conv.canArchive) {
                                            CybrActionRow(
                                                title = if (conv.archived) "Unarchive" else "Archive Conversation",
                                                onClick = { container.homeViewModel.toggleArchive(conv); activeSheet = GlobalSheet.None },
                                            )
                                        }
                                        CybrActionRow(
                                            title = "Select Multiple",
                                            onClick = { container.homeViewModel.toggleSelection(conv.id); activeSheet = GlobalSheet.None },
                                        )
                                        if (conv.canDelete) {
                                            CybrActionRow(
                                                title = "Delete Conversation",
                                                titleColor = Color(0xFFF87171),
                                                onClick = { container.homeViewModel.deleteConversation(conv.id); activeSheet = GlobalSheet.None },
                                            )
                                        }
                                    }
                                }
                            }
                            GlobalSheet.Files -> FilesBrowserSheet(
                                state = filesState,
                                vm = container.filesViewModel,
                                onDismiss = { activeSheet = GlobalSheet.None },
                                onUploadFile = { pickFileLauncher.launch(arrayOf("*/*")) },
                                onAttachToChat = { path, name -> container.chatViewModel.addAttachmentPath(path, name) },
                                onOpenMedia = { m -> lightbox = LightboxRequest(listOf(m), 0) },
                            )
                            GlobalSheet.Diffs -> ReviewChangesSheet(
                                state = diffState,
                                vm = container.filesViewModel,
                                onDismiss = { activeSheet = GlobalSheet.None },
                                onCommentOnLine = { filePath, line ->
                                    val cur = container.chatViewModel.state.value.draftText
                                    val quote = "Regarding `$filePath`: `$line`\n"
                                    container.chatViewModel.updateDraft(if (cur.isBlank()) quote else "$cur\n$quote")
                                },
                            )
                            GlobalSheet.Terminal -> TerminalSheet(
                                state = terminalState,
                                vm = container.terminalViewModel,
                                onDismiss = { activeSheet = GlobalSheet.None },
                            )
                            GlobalSheet.DevPreview -> DevPreviewSheet(
                                state = previewState,
                                vm = container.terminalViewModel,
                                onDismiss = { activeSheet = GlobalSheet.None },
                            )
                            GlobalSheet.Macros -> PromptMacrosSheet(
                                state = macrosState,
                                workspace = chatState.selectedWorkspace,
                                vm = container.terminalViewModel,
                                onInsertMacro = { expanded ->
                                    val cur = container.chatViewModel.state.value.draftText
                                    container.chatViewModel.updateDraft(if (cur.isBlank()) expanded else "$cur\n$expanded")
                                },
                                onDismiss = { activeSheet = GlobalSheet.None },
                            )
                            GlobalSheet.ThemeStudio -> ThemeStudioSheet(
                                state = settingsState,
                                vm = container.settingsViewModel,
                                onDismiss = { activeSheet = GlobalSheet.None },
                            )
                            GlobalSheet.ProviderDefaults -> ProviderDefaultsSheet(
                                state = settingsState,
                                vm = container.settingsViewModel,
                                onDismiss = { activeSheet = GlobalSheet.None },
                            )
                            GlobalSheet.Usage -> UsageCreditsSheet(
                                state = settingsState,
                                vm = container.settingsViewModel,
                                onDismiss = { activeSheet = GlobalSheet.None },
                            )
                        }
                    }
                }
            }

            // Full-Screen Frameless Media Lightbox
            lightbox?.let { req ->
                MediaLightboxOverlay(
                    items = req.items,
                    initialIndex = req.initialIndex,
                    resolveUrl = container.apiClient::resolveAbsoluteUrl,
                    authHeaders = container.apiClient.authHeaders(),
                    fetchRawBytes = container.apiClient::fetchRawBytes,
                    onDismiss = { lightbox = null },
                )
            }
        }
    }

    private fun applyWindowAppearance(lightMode: Boolean, transparentGlass: Boolean, bgArgb: Int, keepAwake: Boolean) {
        if (keepAwake) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        if (transparentGlass) {
            window.setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                window.setBackgroundBlurRadius(56)
                window.attributes = window.attributes.apply { blurBehindRadius = 56 }
            }
        } else {
            window.setBackgroundDrawable(ColorDrawable(bgArgb))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                window.setBackgroundBlurRadius(0)
                window.attributes = window.attributes.apply { blurBehindRadius = 0 }
            }
        }

        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.isAppearanceLightStatusBars = lightMode
        controller.isAppearanceLightNavigationBars = lightMode
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val convId = intent.getStringExtra(EXTRA_CONV_ID).orEmpty()
        if (convId.isNotEmpty()) {
            container.chatViewModel.openConversation(convId)
            activeRoute = AppRoute.Chat(convId)
            return
        }
        if (intent.getBooleanExtra(EXTRA_NEW_CHAT, false)) {
            container.chatViewModel.openNewDraft()
            activeRoute = AppRoute.Chat("", isNewDraft = true)
            return
        }
        if (intent.getBooleanExtra(EXTRA_VOICE, false)) {
            container.chatViewModel.openNewDraft()
            activeRoute = AppRoute.Chat("", isNewDraft = true)
            launchVoiceInput()
            return
        }
        if (intent.action == Intent.ACTION_SEND) {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
            @Suppress("DEPRECATION")
            val sharedUri = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
            if (sharedText.isNotBlank() || sharedUri != null) {
                container.chatViewModel.openNewDraft(sharedText)
                activeRoute = AppRoute.Chat("", isNewDraft = true)
                if (sharedUri != null) uploadUriToActiveChat(sharedUri)
            }
        }
    }

    private fun launchVoiceInput() {
        runCatching {
            val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak your message")
            }
            voiceLauncher.launch(i)
        }
    }

    private fun uploadUriToActiveChat(uri: Uri) {
        val resolver = contentResolver
        var fileName = "attachment"
        var size = -1L
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                c.getString(0)?.takeIf { it.isNotBlank() }?.let { fileName = it }
                if (!c.isNull(1)) size = c.getLong(1)
            }
        }
        val mime = resolver.getType(uri) ?: "application/octet-stream"
        container.chatViewModel.uploadAttachment(
            fileName = fileName,
            mimeType = mime,
            contentLength = size,
            openStream = { resolver.openInputStream(uri) ?: error("Unable to open file") },
        )
    }

    private fun openExternalOrFileLink(target: String) {
        if (target.startsWith("http://") || target.startsWith("https://")) {
            runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target))) }
        } else if (target.startsWith("file://")) {
            val path = target.removePrefix("file:///").removePrefix("file://").substringBefore('#')
            container.filesViewModel.openFiles(container.chatViewModel.state.value.convId)
            container.filesViewModel.openFilePreview(path)
            activeSheet = GlobalSheet.Files
        }
    }

    private fun prefsWorkspace(): String = container.settingsViewModel.state.value.prefs.selectedWorkspace

    companion object {
        const val EXTRA_CONV_ID = "extra_conv_id"
        const val EXTRA_NEW_CHAT = "extra_new_chat"
        const val EXTRA_VOICE = "extra_voice"
    }
}

@Composable
private fun HomeFiltersSheet(
    homeState: com.cybrdelic.antigravity.feature.home.HomeUiState,
    onSelectFilter: (HomeFilter) -> Unit,
    onToggleSort: (Boolean) -> Unit,
    onToggleGroup: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    CybrSheetScaffold(title = "Filter & Sort", onDismiss = onDismiss) {
        Column {
            CybrSectionHeader("Filter Feed")
            listOf(
                HomeFilter.ALL to "All Active",
                HomeFilter.RUNNING to "Running (${homeState.counts.running})",
                HomeFilter.ATTENTION to "Needs Input (${homeState.counts.attention})",
                HomeFilter.PINNED to "Pinned (${homeState.counts.pinned})",
                HomeFilter.STARRED to "Starred (${homeState.counts.starred})",
                HomeFilter.STOPPED to "Stopped (${homeState.counts.stopped})",
                HomeFilter.TODAY to "Updated Today (${homeState.counts.today})",
                HomeFilter.ARCHIVED to "Archived (${homeState.counts.archived})",
            ).forEach { (f, lbl) ->
                CybrActionRow(
                    title = lbl,
                    trailingText = if (homeState.filter == f) "Active" else null,
                    onClick = { onSelectFilter(f) },
                )
            }
            Spacer(Modifier.height(6.dp))
            CybrSectionHeader("Feed Layout")
            CybrSwitchRow("Sort Strictly by Recent", homeState.sortByRecent, onToggleSort)
            CybrSwitchRow("Group by Project", homeState.groupByProject, onToggleGroup)
        }
    }
}

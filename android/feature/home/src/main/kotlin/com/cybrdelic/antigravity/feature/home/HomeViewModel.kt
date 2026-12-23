package com.cybrdelic.antigravity.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cybrdelic.antigravity.core.data.ConversationRepository
import com.cybrdelic.antigravity.core.data.SettingsRepository
import com.cybrdelic.antigravity.core.model.BridgeEvent
import com.cybrdelic.antigravity.core.model.ConversationItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private data class HomeLocalControls(
    val filter: HomeFilter = HomeFilter.ALL,
    val searchQuery: String = "",
    val searchVisible: Boolean = false,
    val expandedParentIds: Set<String> = emptySet(),
    val selectedIds: Set<String> = emptySet(),
)

/** Unidirectional MVI ViewModel for the Home Feed screen. */
class HomeViewModel(
    private val repo: ConversationRepository,
    private val settings: SettingsRepository,
) : ViewModel() {

    private val controls = MutableStateFlow(HomeLocalControls())

    val uiState: StateFlow<HomeUiState> = combine(
        repo.feed,
        settings.preferences,
        controls,
    ) { feed, prefs, ctrl ->
        val counts = HomeReducer.computeCounts(feed.conversations)
        val rows = HomeReducer.projectRows(
            conversations = feed.conversations,
            filter = ctrl.filter,
            query = ctrl.searchQuery,
            sortByRecent = prefs.homeSortByRecent,
        )
        HomeUiState(
            rows = rows,
            counts = counts,
            filter = ctrl.filter,
            searchQuery = ctrl.searchQuery,
            searchVisible = ctrl.searchVisible,
            expandedParentIds = ctrl.expandedParentIds,
            selectedIds = ctrl.selectedIds,
            isRefreshing = feed.isRefreshing,
            routeLabel = feed.routeLabel,
            latencyMs = feed.latencyMs,
            error = feed.error,
            warnings = feed.warnings,
            sortByRecent = prefs.homeSortByRecent,
            groupByProject = prefs.groupByProject,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), HomeUiState())

    init {
        refresh(forceFresh = true)
        viewModelScope.launch {
            repo.observeEvents().collect { ev ->
                when (ev) {
                    is BridgeEvent.ConversationsDirty,
                    is BridgeEvent.TurnCompleted,
                    is BridgeEvent.PermissionRequest,
                    -> repo.refreshFeed(includeArchived = controls.value.filter == HomeFilter.ARCHIVED)
                    BridgeEvent.Connected -> {
                        repo.refreshHealth()
                        repo.refreshFeed(includeArchived = controls.value.filter == HomeFilter.ARCHIVED)
                    }
                    else -> Unit
                }
            }
        }
    }

    fun refresh(forceFresh: Boolean = false) {
        viewModelScope.launch {
            repo.refreshHealth()
            repo.refreshFeed(
                includeArchived = controls.value.filter == HomeFilter.ARCHIVED,
                forceFresh = forceFresh,
            )
        }
    }

    fun setFilter(filter: HomeFilter) {
        val next = if (controls.value.filter == filter && filter != HomeFilter.ALL) HomeFilter.ALL else filter
        controls.update { it.copy(filter = next) }
        if (next == HomeFilter.ARCHIVED) refresh(forceFresh = true)
    }

    fun toggleSearch() {
        controls.update {
            if (it.searchVisible) it.copy(searchVisible = false, searchQuery = "")
            else it.copy(searchVisible = true)
        }
    }

    fun setSearchQuery(query: String) {
        controls.update { it.copy(searchQuery = query) }
    }

    fun toggleAccordion(parentId: String) {
        controls.update { cur ->
            val next = cur.expandedParentIds.toMutableSet()
            if (!next.add(parentId)) next.remove(parentId)
            cur.copy(expandedParentIds = next)
        }
    }

    fun toggleSelection(convId: String) {
        controls.update { cur ->
            val next = cur.selectedIds.toMutableSet()
            if (!next.add(convId)) next.remove(convId)
            cur.copy(selectedIds = next)
        }
    }

    fun clearSelection() {
        controls.update { it.copy(selectedIds = emptySet()) }
    }

    fun setSortByRecent(recent: Boolean) {
        viewModelScope.launch { settings.setHomeSortByRecent(recent) }
    }

    fun setGroupByProject(group: Boolean) {
        viewModelScope.launch { settings.setGroupByProject(group) }
    }

    fun togglePin(conv: ConversationItem) {
        viewModelScope.launch {
            runCatching { repo.api.patchConversation(conv.id, pinned = !conv.pinned) }
            repo.refreshFeed(forceFresh = true)
        }
    }

    fun toggleStar(conv: ConversationItem) {
        viewModelScope.launch {
            runCatching { repo.api.patchConversation(conv.id, starred = !conv.starred) }
            repo.refreshFeed(forceFresh = true)
        }
    }

    fun toggleArchive(conv: ConversationItem) {
        viewModelScope.launch {
            runCatching { repo.api.patchConversation(conv.id, archived = !conv.archived) }
            repo.refreshFeed(forceFresh = true)
        }
    }

    fun renameConversation(convId: String, newTitle: String) {
        viewModelScope.launch {
            runCatching { repo.api.patchConversation(convId, title = newTitle.trim()) }
            repo.refreshFeed(forceFresh = true)
        }
    }

    fun deleteConversation(convId: String) {
        viewModelScope.launch {
            runCatching { repo.api.deleteConversation(convId) }
            repo.refreshFeed(forceFresh = true)
        }
    }

    fun archiveSelected() {
        val ids = controls.value.selectedIds.toList()
        clearSelection()
        viewModelScope.launch {
            ids.forEach { runCatching { repo.api.patchConversation(it, archived = true) } }
            repo.refreshFeed(forceFresh = true)
        }
    }

    fun deleteSelected() {
        val ids = controls.value.selectedIds.toList()
        clearSelection()
        viewModelScope.launch {
            ids.forEach { runCatching { repo.api.deleteConversation(it) } }
            repo.refreshFeed(forceFresh = true)
        }
    }
}

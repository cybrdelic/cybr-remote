package com.cybrdelic.antigravity.core.data

import com.cybrdelic.antigravity.core.model.BridgeEvent
import com.cybrdelic.antigravity.core.model.BridgeHealth
import com.cybrdelic.antigravity.core.model.ConversationItem
import com.cybrdelic.antigravity.core.model.TranscriptPayload
import com.cybrdelic.antigravity.core.network.BridgeApiClient
import com.cybrdelic.antigravity.core.network.BridgeSseClient
import com.cybrdelic.antigravity.core.network.ConditionalResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class FeedSnapshot(
    val conversations: List<ConversationItem> = emptyList(),
    val feedStatus: String = "idle",
    val warnings: List<String> = emptyList(),
    val isRefreshing: Boolean = false,
    val error: String? = null,
    val health: BridgeHealth? = null,
    val routeLabel: String = "Offline",
    val latencyMs: Long = -1L,
)

/**
 * Single source of truth for conversation feed, transcript hydration, and live SSE event flow.
 * Pure repository — zero Android View / Activity dependencies.
 */
class ConversationRepository(
    val api: BridgeApiClient,
    private val sse: BridgeSseClient,
    val transcriptCache: TranscriptCache,
) {
    private val _feed = MutableStateFlow(FeedSnapshot())
    val feed: StateFlow<FeedSnapshot> = _feed.asStateFlow()

    fun observeEvents(convId: String = ""): Flow<BridgeEvent> = sse.observeEvents(convId)

    suspend fun refreshFeed(includeArchived: Boolean = false, forceFresh: Boolean = false): Result<Unit> {
        _feed.update { it.copy(isRefreshing = true, error = null) }
        return runCatching {
            val result = api.listConversations(
                includeArchived = includeArchived,
                pageSize = 60,
                allowNotModified = !forceFresh && _feed.value.conversations.isNotEmpty(),
            )
            when (result) {
                ConditionalResult.NotModified -> _feed.update {
                    it.copy(
                        isRefreshing = false,
                        routeLabel = api.failover.activeLabel(),
                        latencyMs = api.failover.lastLatencyMs(),
                    )
                }
                is ConditionalResult.Fresh -> _feed.update {
                    it.copy(
                        conversations = result.data.conversations,
                        feedStatus = result.data.feedStatus,
                        warnings = result.data.providerHistoryErrors,
                        isRefreshing = false,
                        error = null,
                        routeLabel = api.failover.activeLabel(),
                        latencyMs = api.failover.lastLatencyMs(),
                    )
                }
            }
        }.onFailure { err ->
            _feed.update {
                it.copy(
                    isRefreshing = false,
                    error = err.message ?: "Failed to reach bridge",
                    routeLabel = api.failover.activeLabel(),
                    latencyMs = api.failover.lastLatencyMs(),
                )
            }
        }
    }

    suspend fun refreshHealth(): Result<BridgeHealth> = runCatching {
        val h = api.getHealth()
        _feed.update {
            it.copy(
                health = h,
                routeLabel = api.failover.activeLabel(),
                latencyMs = api.failover.lastLatencyMs(),
            )
        }
        h
    }

    suspend fun loadTranscript(
        convId: String,
        allowNotModified: Boolean = false,
        cursor: String = "",
    ): ConditionalResult<TranscriptPayload> {
        val res = api.getTranscript(convId = convId, compact = true, cursor = cursor, allowNotModified = allowNotModified)
        if (res is ConditionalResult.Fresh && cursor.isEmpty()) {
            transcriptCache.put(convId, res.data)
        }
        return res
    }
}

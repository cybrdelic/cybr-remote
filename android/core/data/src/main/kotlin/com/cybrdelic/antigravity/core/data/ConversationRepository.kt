package com.cybrdelic.antigravity.core.data

import com.cybrdelic.antigravity.core.model.BridgeEvent
import com.cybrdelic.antigravity.core.model.BridgeHealth
import com.cybrdelic.antigravity.core.model.BridgeJson
import com.cybrdelic.antigravity.core.model.ConversationFeedResponse
import com.cybrdelic.antigravity.core.model.ConversationItem
import com.cybrdelic.antigravity.core.model.TranscriptPayload
import com.cybrdelic.antigravity.core.network.BridgeApiClient
import com.cybrdelic.antigravity.core.network.BridgeSseClient
import com.cybrdelic.antigravity.core.network.ConditionalResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File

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
 * Persists the latest feed snapshot atomically to disk for instant zero-spinner cold launch.
 */
class ConversationRepository(
    val api: BridgeApiClient,
    private val sse: BridgeSseClient,
    val transcriptCache: TranscriptCache,
    private val feedCacheFile: File? = null,
) {
    private val _feed = MutableStateFlow(FeedSnapshot())
    val feed: StateFlow<FeedSnapshot> = _feed.asStateFlow()

    fun observeEvents(convId: String = ""): Flow<BridgeEvent> = sse.observeEvents(convId)

    /** Hydrates the Home feed immediately from the last cached disk snapshot on cold start. */
    suspend fun hydrateFeedFromCache() {
        val file = feedCacheFile ?: return
        if (_feed.value.conversations.isNotEmpty() || !file.isFile) return
        val cached = withContext(Dispatchers.IO) {
            runCatching {
                BridgeJson.json.decodeFromString(ConversationFeedResponse.serializer(), file.readText())
            }.getOrNull()
        } ?: return
        if (cached.conversations.isNotEmpty()) {
            _feed.update {
                if (it.conversations.isEmpty()) it.copy(conversations = cached.conversations, feedStatus = "cached") else it
            }
        }
    }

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
                is ConditionalResult.Fresh -> {
                    _feed.update {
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
                    if (!includeArchived && feedCacheFile != null) {
                        persistFeedCache(feedCacheFile, result.data)
                    }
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

    private suspend fun persistFeedCache(file: File, data: ConversationFeedResponse) {
        withContext(Dispatchers.IO) {
            runCatching {
                file.parentFile?.mkdirs()
                val tmp = File(file.parentFile, "${file.name}.tmp")
                tmp.writeText(BridgeJson.json.encodeToString(ConversationFeedResponse.serializer(), data))
                tmp.renameTo(file)
            }
        }
    }
}

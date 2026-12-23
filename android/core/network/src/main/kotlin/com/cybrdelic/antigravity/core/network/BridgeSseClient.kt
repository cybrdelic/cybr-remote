package com.cybrdelic.antigravity.core.network

import com.cybrdelic.antigravity.core.model.BridgeEvent
import com.cybrdelic.antigravity.core.model.BridgeJson
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.math.min

/**
 * Cold Kotlin Flow over `/api/events` powered by OkHttp SSE.
 * Automatically reconnects with bounded exponential backoff and rotates routes via [EndpointFailoverPolicy].
 */
class BridgeSseClient(
    private val apiClient: BridgeApiClient,
) {
    private val sseHttpClient: OkHttpClient = apiClient.httpClient.newBuilder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .retryOnConnectionFailure(true)
        .build()

    fun observeEvents(convId: String = ""): Flow<BridgeEvent> = callbackFlow {
        val factory = EventSources.createFactory(sseHttpClient)
        var activeSource: EventSource? = null
        var backoffMs = 800L

        val runner = launch {
            while (isActive) {
                val routes = apiClient.failover.orderedCandidates()
                val route = routes.firstOrNull()
                if (route == null) {
                    trySend(BridgeEvent.Disconnected("unconfigured"))
                    delay(2000L)
                    continue
                }
                val epoch = apiClient.failover.currentEpoch()
                val qs = if (convId.isNotEmpty()) "?convId=${URLEncoder.encode(convId, "UTF-8")}" else ""
                val reqBuilder = Request.Builder()
                    .url("${route.baseUrl}/api/events$qs")
                    .header("Accept", "text/event-stream")
                val tok = apiClient.token()
                if (tok.isNotEmpty()) reqBuilder.header("Authorization", "Bearer $tok")

                val closedSignal = kotlinx.coroutines.CompletableDeferred<Boolean>()
                activeSource = factory.newEventSource(
                    reqBuilder.build(),
                    object : EventSourceListener() {
                        override fun onOpen(eventSource: EventSource, response: Response) {
                            backoffMs = 800L
                            apiClient.failover.recordSuccess(route.kind, epoch, 0L)
                            trySend(BridgeEvent.Connected)
                        }

                        override fun onEvent(eventSource: EventSource, id: String?, type: String?, data: String) {
                            val parsed = BridgeJson.parseSseEvent(type.orEmpty(), data)
                            if (parsed != null) trySend(parsed)
                        }

                        override fun onClosed(eventSource: EventSource) {
                            closedSignal.complete(false)
                        }

                        override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                            if (response?.code != 401) {
                                apiClient.failover.recordTransportFailure(route.kind, epoch)
                            }
                            trySend(BridgeEvent.Disconnected(t?.message ?: "HTTP ${response?.code ?: 0}"))
                            closedSignal.complete(true)
                        }
                    },
                )

                closedSignal.await()
                activeSource?.cancel()
                activeSource = null
                if (!isActive) break
                delay(backoffMs)
                backoffMs = min(10_000L, (backoffMs * 1.6).toLong())
            }
        }

        awaitClose {
            runner.cancel()
            activeSource?.cancel()
        }
    }
}

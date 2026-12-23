package com.cybrdelic.antigravity.core.network

import app.cash.turbine.test
import com.cybrdelic.antigravity.core.model.BridgeEvent
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class EndpointFailoverAndApiClientTest {

    @Test
    fun `failover policy cools down LAN after failure and resets on network change`() {
        var now = 1_000L
        val policy = EndpointFailoverPolicy(clockMs = { now }, lanCooldownMs = 10_000L)
        policy.configure("http://192.168.1.10:4420", "http://100.64.0.1:4420")

        assertEquals(listOf(RouteKind.LAN, RouteKind.TAILSCALE), policy.orderedCandidates().map { it.kind })
        val ep = policy.currentEpoch()
        policy.recordTransportFailure(RouteKind.LAN, ep)
        assertEquals(listOf(RouteKind.TAILSCALE, RouteKind.LAN), policy.orderedCandidates().map { it.kind })

        // Stale failure from old epoch after network change must be ignored
        policy.onNetworkChanged()
        assertEquals(listOf(RouteKind.LAN, RouteKind.TAILSCALE), policy.orderedCandidates().map { it.kind })
        policy.recordTransportFailure(RouteKind.LAN, ep)
        assertEquals(listOf(RouteKind.LAN, RouteKind.TAILSCALE), policy.orderedCandidates().map { it.kind })

        now += 15_000L
        policy.recordSuccess(RouteKind.LAN, policy.currentEpoch(), 12L)
        assertEquals("LAN", policy.activeLabel())
        assertEquals(12L, policy.lastLatencyMs())
    }

    @Test
    fun `api client fails over GET to Tailscale, honors ETag 304, and streams uploads`() = runTest {
        val tsServer = MockWebServer()
        tsServer.start()
        try {
            val client = BridgeApiClient()
            // Dead LAN port + live MockWebServer Tailscale route
            client.configure("http://127.0.0.1:1", tsServer.url("").toString().trimEnd('/'), "tok-xyz")

            tsServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .addHeader("ETag", "\"list-abc\"")
                    .setBody("""{"conversations":[{"id":"c1","annotations":{"title":"Hello"}}],"feedStatus":"ready"}"""),
            )
            val first = client.listConversations(allowNotModified = true)
            assertTrue(first is ConditionalResult.Fresh)
            assertEquals("Hello", (first as ConditionalResult.Fresh).data.conversations.first().title)
            assertEquals("Bearer tok-xyz", tsServer.takeRequest().getHeader("Authorization"))

            tsServer.enqueue(MockResponse().setResponseCode(304).addHeader("ETag", "\"list-abc\""))
            val second = client.listConversations(allowNotModified = true)
            assertEquals(ConditionalResult.NotModified, second)
            assertEquals("\"list-abc\"", tsServer.takeRequest().getHeader("If-None-Match"))

            tsServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"path":"/uploads/a.png","name":"a.png","mimeType":"image/png","sizeBytes":4,"urlPath":"/api/f"}"""),
            )
            var lastSent = 0L
            val uploaded = client.uploadFileStreaming(
                convId = "c1",
                fileName = "a.png",
                mimeType = "image/png",
                contentLength = 4L,
                openStream = { ByteArrayInputStream(byteArrayOf(1, 2, 3, 4)) },
                onProgress = { sent, _ -> lastSent = sent },
            )
            assertEquals("a.png", uploaded.name)
            assertEquals(4L, lastSent)
            assertEquals(4L, tsServer.takeRequest().bodySize)
        } finally {
            tsServer.shutdown()
        }
    }

    @Test
    fun `large feed and health response bodies never read on caller thread`() = kotlinx.coroutines.runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            val caller = Thread.currentThread().id
            val readers = java.util.concurrent.CopyOnWriteArrayList<Long>()
            val client = BridgeApiClient(httpClient = BridgeApiClient.defaultOkHttpClient().newBuilder()
                .eventListener(object : okhttp3.EventListener() {
                    override fun responseBodyEnd(call: okhttp3.Call, byteCount: Long) {
                        readers.add(Thread.currentThread().id)
                    }
                }).build())
            client.configure(server.url("").toString().trimEnd('/'), "", "test-token")
            val rows = (1..141).joinToString(",") { i ->
                """{"id":"chat-$i","annotations":{"title":"Chat $i"},"preview":"${"x".repeat(1800)}"}"""
            }
            server.enqueue(MockResponse().setBody("""{"conversations":[$rows],"feedStatus":"ready"}"""))
            val feed = client.listConversations() as ConditionalResult.Fresh
            assertEquals(141, feed.data.conversations.size)
            server.enqueue(MockResponse().setBody("""{"ok":true}"""))
            client.getHealth()
            assertEquals(2, readers.size)
            assertTrue("Response body read on caller thread", readers.none { it == caller })
        } finally { server.shutdown() }
    }

    @Test
    fun `sse client emits typed BridgeEvent stream`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val client = BridgeApiClient()
            client.configure(server.url("").toString().trimEnd('/'), "", "tok-sse")
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .addHeader("Content-Type", "text/event-stream")
                    .setBody(
                        "event: transcript_dirty\ndata: {\"convId\":\"c9\"}\n\n" +
                            "event: text_delta\ndata: {\"convId\":\"c9\",\"delta\":\"hi!\"}\n\n",
                    ),
            )
            val sse = BridgeSseClient(client)
            sse.observeEvents("c9").test {
                assertEquals(BridgeEvent.Connected, awaitItem())
                assertEquals(BridgeEvent.TranscriptDirty("c9"), awaitItem())
                assertEquals(BridgeEvent.TextDelta("c9", "hi!"), awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        } finally {
            server.shutdown()
        }
    }
}

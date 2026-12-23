package com.cybrdelic.antigravity.core.network

import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

enum class RouteKind(val label: String) {
    LAN("LAN"),
    TAILSCALE("Tailscale"),
}

data class BridgeRoute(
    val kind: RouteKind,
    val baseUrl: String,
)

/**
 * Deterministic dual-route LAN <-> Tailscale failover state machine.
 *
 * Guarantees:
 * - Prefers LAN when healthy; fails over to Tailscale after transport failure and places LAN in cooldown.
 * - Never replays ambiguous writes across routes once a request was transmitted.
 * - Stale completions from an older epoch (after network change / config edit / wake) are ignored.
 */
class EndpointFailoverPolicy(
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val lanCooldownMs: Long = 25_000L,
    private val tailscaleCooldownMs: Long = 12_000L,
) {
    private val lock = ReentrantLock()
    private var lanUrl: String = ""
    private var tailscaleUrl: String = ""
    private var epoch: Long = 0L
    private var activeKind: RouteKind? = null
    private var lanCooldownUntilMs: Long = 0L
    private var tailscaleCooldownUntilMs: Long = 0L
    private var lastLatencyMs: Long = -1L

    fun configure(lan: String, tailscale: String) = lock.withLock {
        val nextLan = normalizeBaseUrl(lan)
        val nextTs = normalizeBaseUrl(tailscale)
        if (nextLan != lanUrl || nextTs != tailscaleUrl) {
            lanUrl = nextLan
            tailscaleUrl = nextTs
            epoch++
            lanCooldownUntilMs = 0L
            tailscaleCooldownUntilMs = 0L
            activeKind = null
            lastLatencyMs = -1L
        }
    }

    fun onNetworkChanged() = lock.withLock {
        epoch++
        lanCooldownUntilMs = 0L
        tailscaleCooldownUntilMs = 0L
    }

    fun onWakeFromSleep() = lock.withLock {
        epoch++
        lanCooldownUntilMs = 0L
        tailscaleCooldownUntilMs = 0L
    }

    fun currentEpoch(): Long = lock.withLock { epoch }
    fun lastLatencyMs(): Long = lock.withLock { lastLatencyMs }
    fun lanUrl(): String = lock.withLock { lanUrl }
    fun tailscaleUrl(): String = lock.withLock { tailscaleUrl }

    fun activeLabel(): String = lock.withLock {
        when (activeKind) {
            RouteKind.LAN -> RouteKind.LAN.label
            RouteKind.TAILSCALE -> RouteKind.TAILSCALE.label
            null -> if (lanUrl.isEmpty() && tailscaleUrl.isEmpty()) "Unconfigured" else "Offline"
        }
    }

    fun orderedCandidates(): List<BridgeRoute> = lock.withLock {
        val now = clockMs()
        val hasLan = lanUrl.isNotEmpty()
        val hasTs = tailscaleUrl.isNotEmpty()
        if (!hasLan && !hasTs) return emptyList()

        val lanCooling = hasLan && now < lanCooldownUntilMs
        val tsCooling = hasTs && now < tailscaleCooldownUntilMs

        val out = ArrayList<BridgeRoute>(2)
        if (hasLan && hasTs) {
            if (lanCooling && !tsCooling) {
                out.add(BridgeRoute(RouteKind.TAILSCALE, tailscaleUrl))
                out.add(BridgeRoute(RouteKind.LAN, lanUrl))
            } else {
                out.add(BridgeRoute(RouteKind.LAN, lanUrl))
                out.add(BridgeRoute(RouteKind.TAILSCALE, tailscaleUrl))
            }
        } else if (hasLan) {
            out.add(BridgeRoute(RouteKind.LAN, lanUrl))
        } else {
            out.add(BridgeRoute(RouteKind.TAILSCALE, tailscaleUrl))
        }
        out
    }

    fun recordSuccess(kind: RouteKind, attemptEpoch: Long, latencyMs: Long) = lock.withLock {
        if (attemptEpoch != epoch) return@withLock
        activeKind = kind
        lastLatencyMs = latencyMs.coerceAtLeast(0L)
        if (kind == RouteKind.LAN) lanCooldownUntilMs = 0L else tailscaleCooldownUntilMs = 0L
    }

    fun recordTransportFailure(kind: RouteKind, attemptEpoch: Long) = lock.withLock {
        if (attemptEpoch != epoch) return@withLock
        val now = clockMs()
        if (kind == RouteKind.LAN) {
            lanCooldownUntilMs = now + lanCooldownMs
        } else {
            tailscaleCooldownUntilMs = now + tailscaleCooldownMs
        }
        if (activeKind == kind) {
            activeKind = null
            lastLatencyMs = -1L
        }
    }

    companion object {
        fun normalizeBaseUrl(raw: String?): String {
            val trimmed = raw?.trim().orEmpty().trimEnd('/')
            if (trimmed.isEmpty()) return ""
            return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) trimmed else "http://$trimmed"
        }
    }
}

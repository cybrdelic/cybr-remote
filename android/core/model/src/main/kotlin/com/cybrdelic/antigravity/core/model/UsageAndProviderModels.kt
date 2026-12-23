package com.cybrdelic.antigravity.core.model

import kotlinx.serialization.Serializable

@Serializable
data class QuotaWindow(
    val label: String = "",
    val usedPercent: Double? = null,
    val remainingPercent: Double? = null,
    val resetAt: String? = null,
) {
    fun usedForMeter(): Double? = when {
        usedPercent != null -> usedPercent.coerceIn(0.0, 100.0)
        remainingPercent != null -> (100.0 - remainingPercent).coerceIn(0.0, 100.0)
        else -> null
    }
}

@Serializable
data class ProviderCredits(
    val available: Boolean = false,
    val unlimited: Boolean = false,
    val hasCredits: Boolean = false,
    val overageAllowed: Boolean = false,
    val isUsingOverage: Boolean = false,
    val primaryLabel: String = "",
    val primaryUnit: String = "",
    val primaryBalance: Double? = null,
    val usedCredits: Double? = null,
    val monthlyLimit: Double? = null,
    val promptCredits: Double? = null,
    val monthlyPromptCredits: Double? = null,
    val flowCredits: Double? = null,
    val monthlyFlowCredits: Double? = null,
)

@Serializable
data class BankedReset(
    val resetId: String = "",
    val displayLabel: String = "",
    val claimable: Boolean = false,
    val remainingCount: Int = 0,
    val ineligibleReason: String = "",
)

@Serializable
data class ProviderAccountQuota(
    val id: String = "",
    val plan: String = "",
    val status: String = "unavailable",
    val note: String = "",
    val observedAt: String? = null,
    val windows: List<QuotaWindow> = emptyList(),
    val credits: ProviderCredits? = null,
    val bankedResets: List<BankedReset> = emptyList(),
)

@Serializable
data class CreditBurnEntry(
    val spent24h: Double = 0.0,
    val runwayHours: Double? = null,
)

@Serializable
data class ModelUsageRow(
    val model: String = "",
    val totalTokens: Long = 0L,
    val responses: Int = 0,
    val estCostUsd: Double = 0.0,
)

@Serializable
data class UsageWindow(
    val totalTokens: Long = 0L,
    val inputTokens: Long = 0L,
    val outputTokens: Long = 0L,
    val cacheReadTokens: Long = 0L,
    val responses: Int = 0,
    val turns: Int = 0,
    val estCostUsd: Double = 0.0,
    val cacheSavingsUsd: Double = 0.0,
    val cacheHitPct: Double = 0.0,
    val byModel: List<ModelUsageRow> = emptyList(),
)

@Serializable
data class ProviderUsageEntry(
    val id: String = "",
    val window5h: UsageWindow = UsageWindow(),
    val window24h: UsageWindow = UsageWindow(),
    val window7d: UsageWindow = UsageWindow(),
)

@Serializable
data class TopConversationSpend(
    val id: String = "",
    val label: String = "",
    val provider: String = "gemini",
    val tokens: Long = 0L,
    val estCostUsd: Double = 0.0,
)

@Serializable
data class UsageSummary(
    val conversationCount: Int = 0,
    val runningCount: Int = 0,
    val window5h: UsageWindow = UsageWindow(),
    val window24h: UsageWindow = UsageWindow(),
    val window7d: UsageWindow = UsageWindow(),
    val allTime: UsageWindow = UsageWindow(),
    val byProvider: List<ProviderUsageEntry> = emptyList(),
    val topConversations: List<TopConversationSpend> = emptyList(),
    val creditBurn: Map<String, CreditBurnEntry> = emptyMap(),
)

@Serializable
data class ProviderModelSpec(
    val id: String = "",
    val label: String = "",
    val description: String = "",
    val isDefault: Boolean = false,
    val efforts: List<String> = emptyList(),
    val defaultEffort: String = "",
)

@Serializable
data class ProviderModelCatalog(
    val id: String = "",
    val status: String = "unavailable",
    val reason: String = "",
    val launchEnabled: Boolean = false,
    val models: List<ProviderModelSpec> = emptyList(),
)

@Serializable
data class ProviderSetting(
    val id: String = "",
    val engine: String = "",
    val model: String = "",
    val effort: String = "",
    val approvalMode: String = "ask",
    val configured: Boolean = false,
    val authMode: String = "",
)

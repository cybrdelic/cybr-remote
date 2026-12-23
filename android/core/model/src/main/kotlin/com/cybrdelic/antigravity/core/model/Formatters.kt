package com.cybrdelic.antigravity.core.model

import java.time.Duration
import java.time.Instant
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

/** Pure Kotlin formatting, normalization, and quota percentage utilities. */
object Formatters {
    private val IMAGE_EXTS = setOf(".png", ".jpg", ".jpeg", ".webp", ".gif", ".bmp", ".svg")
    private val VIDEO_EXTS = setOf(".mp4", ".webm", ".mov", ".m4v", ".mkv", ".avi", ".3gp")
    private val AUDIO_EXTS = setOf(".mp3", ".wav", ".m4a", ".ogg", ".oga", ".aac", ".flac", ".opus")

    fun looksLikeImage(path: String?): Boolean = hasExt(path, IMAGE_EXTS)
    fun looksLikeVideo(path: String?): Boolean = hasExt(path, VIDEO_EXTS)
    fun looksLikeAudio(path: String?): Boolean = hasExt(path, AUDIO_EXTS)

    private fun hasExt(path: String?, exts: Set<String>): Boolean {
        if (path.isNullOrBlank()) return false
        val clean = path.substringBefore('?').substringBefore('#').lowercase(Locale.US)
        return exts.any { clean.endsWith(it) }
    }

    fun normalizeProviderKey(raw: String?): String = when (raw?.trim()?.lowercase(Locale.US)) {
        "codex" -> "codex"
        "claude", "claude-code", "anthropic" -> "claude"
        else -> "gemini"
    }

    fun normalizeApprovalMode(raw: String?): String = when (raw?.trim()?.lowercase(Locale.US)) {
        "yolo", "bypass", "bypasspermissions", "never", "danger-full-access", "full-auto" -> "yolo"
        "auto", "acceptedits", "auto-edits", "auto_edits", "workspace-write" -> "auto"
        "plan", "plan-only", "read-only" -> "plan"
        else -> "ask"
    }

    fun approvalModeShortLabel(mode: String?): String = when (normalizeApprovalMode(mode)) {
        "yolo" -> "YOLO"
        "auto" -> "Auto"
        "plan" -> "Plan"
        else -> "Ask"
    }

    fun approvalModeHumanLabel(mode: String?): String = when (normalizeApprovalMode(mode)) {
        "yolo" -> "YOLO (Auto-approve)"
        "auto" -> "Auto Edits"
        "plan" -> "Plan Only"
        else -> "Ask Before Tools"
    }

    fun isModelCompatibleWithProvider(modelId: String?, provider: String?): Boolean {
        val m = modelId?.trim()?.lowercase(Locale.US).orEmpty()
        if (m.isEmpty()) return false
        return when (normalizeProviderKey(provider)) {
            "codex" -> m.startsWith("gpt-") || m.startsWith("o1") || m.startsWith("o3") || m.startsWith("o4") || m.contains("codex")
            "claude" -> m.contains("claude") || m.contains("sonnet") || m.contains("opus") || m.contains("haiku")
            else -> !m.startsWith("gpt-") && !m.startsWith("o3") && !m.startsWith("o4") && !m.contains("codex")
        }
    }

    fun formatModelHuman(raw: String?): String {
        val s = raw?.trim().orEmpty()
        if (s.isEmpty()) return "Default"
        val low = s.lowercase(Locale.US)
        return when (low) {
            "gemini-4-neon-high" -> "Gemini 4 Neon (High)"
            "gemini-4-neon-xhigh" -> "Gemini 4 Neon (XHigh)"
            "gemini-4-neon-medium" -> "Gemini 4 Neon (Medium)"
            "gemini-4-neon-low" -> "Gemini 4 Neon (Low)"
            "gemini-4-carbon-high" -> "Gemini 4 Carbon (High)"
            "gemini-4-carbon-medium" -> "Gemini 4 Carbon (Medium)"
            "gemini-4-carbon-low" -> "Gemini 4 Carbon (Low)"
            "gemini-4-hydrogen-xhigh" -> "Gemini 4 Hydrogen (XHigh)"
            "gemini-4-hydrogen-high" -> "Gemini 4 Hydrogen (High)"
            "gemini-4-hydrogen-medium" -> "Gemini 4 Hydrogen (Medium)"
            "gemini-4-hydrogen-low" -> "Gemini 4 Hydrogen (Low)"
            "orchestrator" -> "Orchestrator"
            "gemini-pro-orchestrator-neon" -> "Orchestrator (Neon)"
            "gemini-pro-orchestrator" -> "Orchestrator (Carbon)"
            "gemini-pro-orchestrator-argon" -> "Orchestrator (Argon)"
            "pro" -> "Pro"
            "flash" -> "Flash"
            "flash_lite", "flash-lite" -> "Flash Lite"
            else -> s.removePrefix("models/")
                .replace("_", " ")
                .replace("-", " ")
                .split(" ")
                .filter { it.isNotBlank() }
                .joinToString(" ") { w ->
                    when (w.lowercase(Locale.US)) {
                        "gpt" -> "GPT"
                        "xhigh" -> "XHigh"
                        else -> w.replaceFirstChar { it.uppercase(Locale.US) }
                    }
                }
        }
    }

    fun formatTokensCompact(tokens: Long): String {
        val absVal = abs(tokens)
        return when {
            absVal >= 1_000_000_000L -> String.format(Locale.US, "%.2fB", tokens / 1_000_000_000.0)
            absVal >= 1_000_000L -> String.format(Locale.US, "%.1fM", tokens / 1_000_000.0)
            absVal >= 10_000L -> String.format(Locale.US, "%.0fk", tokens / 1_000.0)
            absVal >= 1_000L -> String.format(Locale.US, "%.1fk", tokens / 1_000.0)
            else -> tokens.toString()
        }
    }

    fun formatBytesCompact(bytes: Long): String {
        if (bytes < 0L) return "0 B"
        return when {
            bytes >= 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f GB", bytes / (1024.0 * 1024.0 * 1024.0))
            bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
            bytes >= 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
            else -> "$bytes B"
        }
    }

    fun formatDuration(totalSec: Int): String {
        val sec = max(0, totalSec)
        val h = sec / 3600
        val m = (sec % 3600) / 60
        val s = sec % 60
        return when {
            h > 0 -> "${h}h ${m}m"
            m > 0 -> "${m}m ${s}s"
            else -> "${s}s"
        }
    }

    fun formatMediaTimeMs(ms: Int): String {
        val totalSec = max(0, ms / 1000)
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%d:%02d", m, s)
    }

    fun formatUsdCompact(usd: Double): String {
        if (!usd.isFinite() || usd < 0.0) return "$0.00"
        return when {
            usd >= 100.0 -> String.format(Locale.US, "$%.0f", usd)
            usd >= 10.0 -> String.format(Locale.US, "$%.1f", usd)
            else -> String.format(Locale.US, "$%.2f", usd)
        }
    }

    fun formatCreditsNumber(value: Double): String {
        if (!value.isFinite()) return "0"
        return when {
            abs(value) >= 1_000_000.0 -> String.format(Locale.US, "%.1fM", value / 1_000_000.0)
            abs(value) >= 10_000.0 -> String.format(Locale.US, "%.1fk", value / 1_000.0)
            abs(value - round(value)) < 0.05 -> String.format(Locale.US, "%,.0f", value)
            else -> String.format(Locale.US, "%,.1f", value)
        }
    }

    fun formatIsoRelativeShort(iso: String?, now: Instant = Instant.now()): String {
        if (iso.isNullOrBlank()) return ""
        val inst = runCatching { Instant.parse(iso.trim()) }.getOrNull() ?: return ""
        val sec = max(0L, Duration.between(inst, now).seconds)
        return when {
            sec < 60 -> "now"
            sec < 3600 -> "${sec / 60}m"
            sec < 86400 -> "${sec / 3600}h"
            sec < 86400 * 7 -> "${sec / 86400}d"
            else -> "${sec / (86400 * 7)}w"
        }
    }

    fun formatIsoAgo(iso: String?, now: Instant = Instant.now()): String {
        val short = formatIsoRelativeShort(iso, now)
        return when {
            short.isEmpty() -> ""
            short == "now" -> "just now"
            else -> "$short ago"
        }
    }

    fun formatFreshnessAgo(mtimeMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        if (mtimeMs <= 0L) return ""
        val sec = max(0L, (nowMs - mtimeMs) / 1000L)
        return when {
            sec < 8 -> "active now"
            sec < 60 -> "quiet ${sec}s"
            sec < 3600 -> "quiet ${sec / 60}m"
            else -> "quiet ${sec / 3600}h"
        }
    }

    /**
     * Normalizes quota percentages cleanly without confusing 0.5% with 50% (preserving true zero).
     */
    fun normalizeQuotaPercent(value: Double?, isFractionScale: Boolean = false): Double? {
        if (value == null || !value.isFinite() || value < 0.0) return null
        val pct = if (isFractionScale && value <= 1.0) value * 100.0 else value
        return min(100.0, max(0.0, pct))
    }

    fun parseUnifiedDiffHunkHeaders(diff: String?): List<String> {
        if (diff.isNullOrEmpty()) return emptyList()
        return diff.lineSequence()
            .filter { it.startsWith("@@") }
            .map { it.trim() }
            .toList()
    }
}

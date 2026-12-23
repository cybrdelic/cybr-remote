package com.cybrdelic.antigravity.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cybrdelic.antigravity.core.design.CybrActionRow
import com.cybrdelic.antigravity.core.design.CybrChip
import com.cybrdelic.antigravity.core.design.CybrContextMeterBar
import com.cybrdelic.antigravity.core.design.CybrDiagRow
import com.cybrdelic.antigravity.core.design.CybrErrorCard
import com.cybrdelic.antigravity.core.design.CybrGlassScene
import com.cybrdelic.antigravity.core.design.CybrHairline
import com.cybrdelic.antigravity.core.design.CybrIcon
import com.cybrdelic.antigravity.core.design.CybrIconButton
import com.cybrdelic.antigravity.core.design.CybrPrimaryButton
import com.cybrdelic.antigravity.core.design.CybrRadius
import com.cybrdelic.antigravity.core.design.CybrSecondaryButton
import com.cybrdelic.antigravity.core.design.CybrSectionHeader
import com.cybrdelic.antigravity.core.design.CybrSegmentedControl
import com.cybrdelic.antigravity.core.design.CybrShapes
import com.cybrdelic.antigravity.core.design.CybrSheetScaffold
import com.cybrdelic.antigravity.core.design.CybrStatusBarScrim
import com.cybrdelic.antigravity.core.design.CybrStatusDot
import com.cybrdelic.antigravity.core.design.CybrSurfaceCard
import com.cybrdelic.antigravity.core.design.CybrSwitchRow
import com.cybrdelic.antigravity.core.design.CybrTextField
import com.cybrdelic.antigravity.core.design.CybrThemeCatalog
import com.cybrdelic.antigravity.core.design.LocalCybrPalette
import com.cybrdelic.antigravity.core.design.cybrLiquidGlass
import com.cybrdelic.antigravity.core.design.cybrSurface
import com.cybrdelic.antigravity.core.model.Formatters

/**
 * Clean, unboxed v5.0 Settings screen (flat sections + single Bridge Connection card —
 * zero 9-card stacking or 4-level nested boxes).
 */
@Composable
fun SettingsScreen(
    state: SettingsUiState,
    vm: SettingsViewModel,
    onBack: () -> Unit,
    onOpenThemeStudio: () -> Unit,
    onOpenProviderDefaults: () -> Unit,
    onOpenUsage: () -> Unit,
    onOpenDevPreview: () -> Unit,
) {
    val p = LocalCybrPalette.current
    val prefs = state.prefs
    val scrollState = rememberScrollState()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    var showToken by remember { mutableStateOf(false) }

    CybrGlassScene(
        modifier = Modifier.fillMaxSize(),
        backdropBackground = p.canvasBg,
        scrollReadTrigger = { scrollState.value },
        backdropContent = {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(top = statusTop + 68.dp, bottom = navBottom + 24.dp, start = 16.dp, end = 16.dp),
            ) {
            // 1. Appearance (unboxed clean section)
            CybrSectionHeader("Appearance")
            CybrActionRow(
                title = "Theme & Colors",
                trailingText = "${p.themeName} \u00b7 ${CybrThemeCatalog.findAccent(prefs.accentId).name}",
                trailingColor = p.accentText,
                onClick = onOpenThemeStudio,
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf("obsidian", "oled_black", "midnight", "nordic", "light", "warm_paper").forEach { id ->
                    val spec = CybrThemeCatalog.findPreset(id)
                    CybrChip(
                        label = spec.name,
                        selected = prefs.themeId == id,
                        leadingDotColor = spec.defaultAccent,
                        onClick = { vm.setTheme(id) },
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            CybrSegmentedControl(
                options = listOf("full" to "Full Glass", "subtle" to "Subtle"),
                selected = prefs.glassMode,
                onSelect = vm::setGlassMode,
            )
            Spacer(Modifier.height(6.dp))
            CybrSwitchRow(
                title = "Transparent Launcher Glass",
                checked = prefs.transparentGlass,
                onCheckedChange = vm::setTransparentGlass,
            )

            CybrHairline(modifier = Modifier.padding(vertical = 8.dp))

            // 2. Providers & Permissions
            CybrSectionHeader("Providers & Permissions")
            CybrSwitchRow(
                title = "Auto-Approve All Providers (YOLO)",
                checked = prefs.allYolo,
                onCheckedChange = vm::setYoloAll,
            )
            Spacer(Modifier.height(6.dp))
            CybrSegmentedControl(
                options = listOf("desktop" to "Desktop Live", "acp" to "CLI Agent"),
                selected = prefs.chatEngine,
                onSelect = vm::setChatEngine,
            )
            Spacer(Modifier.height(6.dp))
            CybrActionRow(
                title = "Per-Provider Models & Permissions",
                trailingText = "Configure",
                onClick = onOpenProviderDefaults,
            )
            CybrActionRow(
                title = "Usage, Quotas & Credits",
                trailingText = "View",
                onClick = onOpenUsage,
            )
            CybrActionRow(
                title = "Localhost Dev Preview",
                trailingText = "Ports",
                onClick = onOpenDevPreview,
            )

            CybrHairline(modifier = Modifier.padding(vertical = 8.dp))

            // 3. Chat & Notifications
            CybrSectionHeader("Chat & Alerts")
            CybrSwitchRow("Show Thinking Blocks", prefs.showThinking, vm::setShowThinking)
            CybrSwitchRow("Show Tool Call Steps", prefs.showTools, vm::setShowTools)
            CybrSwitchRow("Keep Screen Awake", prefs.keepAwake, vm::setKeepAwake)
            CybrSwitchRow("Notify When Turns Finish", prefs.notifyOnComplete, vm::setNotifyOnComplete)
            CybrSwitchRow("Background Monitor Service", prefs.backgroundMonitorEnabled, vm::setBackgroundMonitor)

            CybrHairline(modifier = Modifier.padding(vertical = 8.dp))

            // 4. Bridge Connection (only warranted architectural card)
            CybrSectionHeader("Bridge Connection")
            CybrSurfaceCard {
                Text("LAN URL", color = p.faint, fontSize = 11.5.sp)
                Spacer(Modifier.height(4.dp))
                CybrTextField(
                    value = state.lanInput,
                    onValueChange = vm::updateLanInput,
                    placeholder = "http://192.168.x.x:4242",
                    mono = true,
                )
                Spacer(Modifier.height(10.dp))
                Text("Tailscale / Backup URL", color = p.faint, fontSize = 11.5.sp)
                Spacer(Modifier.height(4.dp))
                CybrTextField(
                    value = state.tsInput,
                    onValueChange = vm::updateTsInput,
                    placeholder = "http://100.x.x.x:4242",
                    mono = true,
                )
                Spacer(Modifier.height(10.dp))
                Text("Bridge Token (Keystore Encrypted)", color = p.faint, fontSize = 11.5.sp)
                Spacer(Modifier.height(4.dp))
                CybrTextField(
                    value = state.tokenInput,
                    onValueChange = vm::updateTokenInput,
                    placeholder = "Bearer token",
                    mono = true,
                    visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                    trailing = {
                        CybrIconButton(
                            iconName = if (showToken) "eye_off" else "eye",
                            contentDescription = "Toggle token visibility",
                            onClick = { showToken = !showToken },
                            iconSize = 16.dp,
                            touchSize = 28.dp,
                        )
                    },
                )
                Spacer(Modifier.height(12.dp))
                CybrPrimaryButton(
                    text = if (state.testingBridge) "Testing\u2026" else "Save & Test Connection",
                    enabled = !state.testingBridge,
                    onClick = vm::saveAndTestBridge,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!state.bridgeTestResult.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = state.bridgeTestResult,
                        color = if (state.bridgeTestResult.startsWith("Error")) p.red else p.green,
                        fontSize = 12.sp,
                    )
                }
            }

            // 5. Diagnostics
            CybrSectionHeader("Diagnostics")
            CybrDiagRow("Active Route", if (state.latencyMs >= 0) "${state.routeLabel} (${state.latencyMs}ms)" else state.routeLabel)
            state.health?.let { h ->
                CybrDiagRow("Desktop LS", if (h.lsConnected) "Connected" else "Offline")
                CybrDiagRow("Codex", if (h.codexEnabled) "Enabled (${h.codexRunningCount} running)" else "Offline")
                CybrDiagRow("Claude", if (h.claudeEnabled) "Enabled (${h.claudeAuthMode.ifEmpty { "ok" }})" else "Offline")
            }
            CybrDiagRow("App Version", "CybrRemote v6.0")
        }
        },
        overlayContent = {
        CybrStatusBarScrim(height = statusTop + 12.dp, modifier = Modifier.align(Alignment.TopCenter))

        // Floating Liquid Glass Top Header
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(top = statusTop + 8.dp, start = 14.dp, end = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .cybrLiquidGlass(CybrShapes.Capsule, CybrRadius.Capsule)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                CybrIcon("chevron_left", tint = p.ink, size = 18.dp, contentDescription = "Back")
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .cybrLiquidGlass(CybrShapes.Capsule, CybrRadius.Capsule)
                    .padding(horizontal = 16.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Settings", color = p.ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
        }
        },
    )
}

@Composable
fun ThemeStudioSheet(
    state: SettingsUiState,
    vm: SettingsViewModel,
    onDismiss: () -> Unit,
) {
    val p = LocalCybrPalette.current
    var category by remember { mutableStateOf(CybrThemeCatalog.CAT_ALL) }
    val filtered = remember(category) {
        if (category == CybrThemeCatalog.CAT_ALL) CybrThemeCatalog.presets
        else CybrThemeCatalog.presets.filter { it.category == category }
    }

    CybrSheetScaffold(title = "Theme & Colors", onDismiss = onDismiss) {
        Column(modifier = Modifier.heightIn(max = 580.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CybrSegmentedControl(
                options = listOf(
                    CybrThemeCatalog.CAT_ALL to "All",
                    CybrThemeCatalog.CAT_BLACK to "Black",
                    CybrThemeCatalog.CAT_COLOR to "Color",
                    CybrThemeCatalog.CAT_LIGHT to "Light",
                ),
                selected = category,
                onSelect = { category = it },
            )

            CybrSectionHeader("Accent Color")
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                CybrThemeCatalog.accents.forEach { acc ->
                    val swatch = acc.darkColor ?: p.accent
                    CybrChip(
                        label = acc.name,
                        selected = state.prefs.accentId == acc.id,
                        leadingDotColor = if (acc.id == "auto") null else swatch,
                        onClick = { vm.setAccent(acc.id) },
                    )
                }
            }

            CybrSectionHeader("Themes (${filtered.size})")
            filtered.chunked(2).forEach { pair ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { spec ->
                        val active = state.prefs.themeId == spec.id
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(CybrShapes.Surface)
                                .background(spec.bg)
                                .border(
                                    width = if (active) 1.5.dp else 0.75.dp,
                                    color = if (active) spec.defaultAccent else spec.border,
                                    shape = CybrShapes.Surface,
                                )
                                .clickable { vm.setTheme(spec.id) }
                                .padding(10.dp),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Box(Modifier.size(16.dp, 8.dp).clip(CybrShapes.Capsule).background(spec.surfaceAlt))
                                Box(Modifier.size(10.dp, 8.dp).clip(CybrShapes.Capsule).background(spec.defaultAccent))
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(spec.name, color = spec.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text(spec.subtitle, color = spec.muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
fun ProviderDefaultsSheet(
    state: SettingsUiState,
    vm: SettingsViewModel,
    onDismiss: () -> Unit,
) {
    val p = LocalCybrPalette.current
    CybrSheetScaffold(title = "Provider Defaults", onDismiss = onDismiss) {
        Column(modifier = Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf("gemini" to "Gemini", "codex" to "Codex", "claude" to "Claude").forEach { (id, label) ->
                val curApproval = state.prefs.approvalFor(id)
                val curEffort = state.prefs.effortFor(id)
                val curModel = state.prefs.modelFor(id)
                val catalog = state.modelCatalogs.firstOrNull { Formatters.normalizeProviderKey(it.id) == id }

                CybrSectionHeader(label)
                Text(
                    text = "Model: ${Formatters.formatModelHuman(curModel)}",
                    color = p.muted,
                    fontSize = 12.sp,
                )
                if (catalog != null && catalog.models.isNotEmpty()) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        catalog.models.forEach { m ->
                            CybrChip(
                                label = m.label.ifEmpty { Formatters.formatModelHuman(m.id) },
                                selected = curModel == m.id,
                                onClick = { vm.setProviderDefaults(id, model = m.id) },
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf("ask" to "Ask", "auto" to "Auto", "plan" to "Plan", "yolo" to "YOLO").forEach { (mode, lbl) ->
                        // Neutral when unselected — NEVER colored amber when inactive
                        CybrChip(
                            label = lbl,
                            selected = Formatters.normalizeApprovalMode(curApproval) == mode,
                            selectedColor = if (mode == "yolo") p.amber else p.accentText,
                            selectedBg = if (mode == "yolo") p.amberBg else p.accentSubtle,
                            onClick = { vm.setProviderDefaults(id, approval = mode) },
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("low", "medium", "high", "xhigh").forEach { eff ->
                        CybrChip(
                            label = eff.replaceFirstChar { it.uppercase() },
                            selected = curEffort.equals(eff, true),
                            onClick = { vm.setProviderDefaults(id, effort = eff) },
                        )
                    }
                }
                CybrHairline()
            }
        }
    }
}

@Composable
fun UsageCreditsSheet(
    state: SettingsUiState,
    vm: SettingsViewModel,
    onDismiss: () -> Unit,
) {
    val p = LocalCybrPalette.current
    CybrSheetScaffold(
        title = "Usage & Quotas",
        onDismiss = onDismiss,
        trailing = {
            CybrIconButton("refresh", "Refresh", vm::loadUsageAndQuotas, tint = p.muted)
        },
    ) {
        Column(modifier = Modifier.heightIn(max = 580.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!state.error.isNullOrBlank()) {
                CybrErrorCard(message = state.error)
            }

            // Live Provider Quotas & Credits
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Live Provider Quotas", color = p.faint, fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                CybrSecondaryButton(
                    text = if (state.probingQuotas) "Probing\u2026" else "Probe Now",
                    enabled = !state.probingQuotas,
                    onClick = vm::probeQuotas,
                )
            }

            state.providerQuotas.forEach { q ->
                CybrSurfaceCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CybrStatusDot(if (q.status.equals("ok", true)) p.green else p.faint)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = Formatters.normalizeProviderKey(q.id).replaceFirstChar { it.uppercase() },
                            color = p.ink,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        if (q.plan.isNotBlank()) {
                            Text(q.plan, color = p.faint, fontSize = 11.5.sp)
                        }
                    }

                    q.windows.forEach { w ->
                        val used = w.usedForMeter()
                        if (used != null) {
                            Spacer(Modifier.height(8.dp))
                            Row(modifier = Modifier.fillMaxWidth()) {
                                Text(w.label.ifEmpty { "Window" }, color = p.muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
                                Text("${used.toInt()}% used", color = p.ink, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                            }
                            Spacer(Modifier.height(4.dp))
                            CybrContextMeterBar(percent = used)
                        }
                    }

                    q.credits?.takeIf { it.available }?.let { cr ->
                        Spacer(Modifier.height(8.dp))
                        val bal = cr.primaryBalance?.let { Formatters.formatCreditsNumber(it) } ?: "Available"
                        CybrDiagRow(cr.primaryLabel.ifEmpty { "Credits" }, "$bal ${cr.primaryUnit}".trim())
                    }

                    q.bankedResets.filter { it.claimable }.forEach { br ->
                        Spacer(Modifier.height(8.dp))
                        CybrPrimaryButton(
                            text = if (state.claimingResetId == br.resetId) "Claiming\u2026" else "Claim ${br.displayLabel.ifEmpty { "Reset" }} (${br.remainingCount})",
                            enabled = state.claimingResetId == null,
                            onClick = { vm.claimBankedReset(br.resetId) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            // Consolidated Usage KPIs (zero 3x repetition of 5h/7d!)
            val summary = state.usageSummary
            if (summary != null) {
                CybrSectionHeader("Token Spend")
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KpiBox("5h", Formatters.formatTokensCompact(summary.window5h.totalTokens), Formatters.formatUsdCompact(summary.window5h.estCostUsd), Modifier.weight(1f))
                    KpiBox("24h", Formatters.formatTokensCompact(summary.window24h.totalTokens), Formatters.formatUsdCompact(summary.window24h.estCostUsd), Modifier.weight(1f))
                    KpiBox("7d", Formatters.formatTokensCompact(summary.window7d.totalTokens), Formatters.formatUsdCompact(summary.window7d.estCostUsd), Modifier.weight(1f))
                }
                if (summary.window7d.cacheSavingsUsd > 0.01) {
                    CybrDiagRow("7d Cache Savings", "${Formatters.formatUsdCompact(summary.window7d.cacheSavingsUsd)} (${summary.window7d.cacheHitPct.toInt()}% hit)")
                }

                if (summary.topConversations.isNotEmpty()) {
                    CybrSectionHeader("Top Conversations")
                    summary.topConversations.take(6).forEach { tc ->
                        CybrDiagRow(
                            label = tc.label.ifEmpty { tc.id }.take(24),
                            value = "${Formatters.formatTokensCompact(tc.tokens)} \u00b7 ${Formatters.formatUsdCompact(tc.estCostUsd)}",
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun KpiBox(title: String, value: String, sub: String, modifier: Modifier = Modifier) {
    val p = LocalCybrPalette.current
    Column(
        modifier = modifier
            .cybrSurface(p.surface, p.hairline, CybrShapes.Surface)
            .padding(10.dp),
    ) {
        Text(title, color = p.faint, fontSize = 11.sp)
        Spacer(Modifier.height(2.dp))
        Text(value, color = p.ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
        Text(sub, color = p.muted, fontSize = 11.sp)
    }
}

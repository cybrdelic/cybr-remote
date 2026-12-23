package com.cybrdelic.antigravity.feature.terminal

import android.annotation.SuppressLint
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.cybrdelic.antigravity.core.design.CybrActionRow
import com.cybrdelic.antigravity.core.design.CybrChip
import com.cybrdelic.antigravity.core.design.CybrCodeWell
import com.cybrdelic.antigravity.core.design.CybrDestructiveButton
import com.cybrdelic.antigravity.core.design.CybrEmptyState
import com.cybrdelic.antigravity.core.design.CybrErrorCard
import com.cybrdelic.antigravity.core.design.CybrHairline
import com.cybrdelic.antigravity.core.design.CybrIconButton
import com.cybrdelic.antigravity.core.design.CybrPrimaryButton
import com.cybrdelic.antigravity.core.design.CybrSecondaryButton
import com.cybrdelic.antigravity.core.design.CybrSectionHeader
import com.cybrdelic.antigravity.core.design.CybrSheetScaffold
import com.cybrdelic.antigravity.core.design.CybrStatusDot
import com.cybrdelic.antigravity.core.design.CybrTextField
import com.cybrdelic.antigravity.core.design.LocalCybrPalette

@Composable
fun TerminalSheet(
    state: TerminalUiState,
    vm: TerminalViewModel,
    onDismiss: () -> Unit,
) {
    val p = LocalCybrPalette.current
    CybrSheetScaffold(
        title = "PC Terminal",
        onDismiss = onDismiss,
        trailing = {
            if (state.isRunning) CybrStatusDot(p.green)
        },
    ) {
        Column(modifier = Modifier.heightIn(max = 580.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.cwd.isNotBlank()) {
                Text(
                    text = state.cwd,
                    color = p.faint,
                    fontSize = 11.5.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                )
            }

            // Quick presets + recent commands
            val presets = listOf("git status", "git diff --stat", "npm test", "ls")
            val chips = (state.history.take(5) + presets).distinct().take(8)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                chips.forEach { cmd ->
                    CybrChip(label = cmd, selected = false, mono = true, onClick = { vm.runCommand(cmd) })
                }
            }

            // Streaming console output
            CybrCodeWell(modifier = Modifier.fillMaxWidth().heightIn(min = 210.dp, max = 330.dp)) {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        text = state.output.ifBlank { "Run a shell command on your PC\u2026" },
                        color = if (state.output.isBlank()) p.faint else p.ink,
                        fontSize = 11.5.sp,
                        fontFamily = FontFamily.Monospace,
                        lineHeight = 17.sp,
                    )
                }
            }

            if (!state.error.isNullOrBlank()) {
                CybrErrorCard(message = state.error)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                CybrTextField(
                    value = state.commandInput,
                    onValueChange = vm::updateCommand,
                    placeholder = "Command\u2026",
                    mono = true,
                    modifier = Modifier.weight(1f),
                )
                if (state.isRunning) {
                    CybrDestructiveButton(text = "Kill", onClick = vm::killRunning)
                } else {
                    CybrPrimaryButton(
                        text = "Run",
                        enabled = state.commandInput.isNotBlank(),
                        onClick = { vm.runCommand() },
                    )
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun DevPreviewSheet(
    state: DevPreviewUiState,
    vm: TerminalViewModel,
    onDismiss: () -> Unit,
) {
    val p = LocalCybrPalette.current
    val selected = state.selectedPort
    if (selected != null) {
        val url = vm.authorizedPreviewUrl(selected.port)
        CybrSheetScaffold(
            title = "Preview :${selected.port}",
            onBack = { vm.selectPort(null) },
            onDismiss = onDismiss,
        ) {
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = false
                        }
                        if (url.isNotBlank()) loadUrl(url)
                    }
                },
                modifier = Modifier.fillMaxWidth().height(500.dp),
            )
        }
        return
    }

    CybrSheetScaffold(
        title = "Localhost Preview",
        onDismiss = onDismiss,
        trailing = {
            CybrIconButton("refresh", "Scan ports", vm::loadPreviewPorts, tint = p.muted)
        },
    ) {
        Column(modifier = Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                CybrTextField(
                    value = state.customPortText,
                    onValueChange = vm::updateCustomPort,
                    placeholder = "Custom port (e.g. 3000)",
                    mono = true,
                    modifier = Modifier.weight(1f),
                )
                CybrPrimaryButton(
                    text = "Open",
                    enabled = state.customPortText.trim().toIntOrNull() != null,
                    onClick = vm::openCustomPort,
                )
            }

            if (!state.error.isNullOrBlank()) {
                CybrErrorCard(message = state.error, onRetry = vm::loadPreviewPorts)
            }

            CybrSectionHeader("Detected Listening Ports")
            if (state.isLoading) {
                Text("Scanning localhost ports\u2026", color = p.muted, fontSize = 13.sp)
            } else if (state.ports.isEmpty()) {
                CybrEmptyState("globe", "No local servers found", "Start a dev server on your PC or enter a port above.")
            } else {
                state.ports.forEach { port ->
                    CybrActionRow(
                        title = "localhost:${port.port}",
                        subtitle = port.label.takeIf { it.isNotBlank() && it != "localhost:${port.port}" },
                        trailingText = "Preview",
                        trailingColor = p.accentText,
                        onClick = { vm.selectPort(port) },
                    )
                    CybrHairline()
                }
            }
        }
    }
}

@Composable
fun PromptMacrosSheet(
    state: MacrosUiState,
    workspace: String,
    vm: TerminalViewModel,
    onInsertMacro: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val p = LocalCybrPalette.current
    val clipboard = LocalClipboardManager.current

    if (state.editingId != null) {
        CybrSheetScaffold(
            title = if (state.editingId.isEmpty()) "New Macro" else "Edit Macro",
            onBack = vm::cancelMacroEdit,
            onDismiss = onDismiss,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                CybrTextField(value = state.triggerInput, onValueChange = vm::updateMacroTrigger, placeholder = "Trigger (e.g. review)", mono = true)
                CybrTextField(value = state.titleInput, onValueChange = vm::updateMacroTitle, placeholder = "Title")
                CybrTextField(
                    value = state.bodyInput,
                    onValueChange = vm::updateMacroBody,
                    placeholder = "Prompt body (supports {{workspace}} and {{clipboard}})",
                    singleLine = false,
                    minLines = 4,
                    maxLines = 8,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CybrPrimaryButton(text = "Save Macro", onClick = vm::saveMacro, modifier = Modifier.weight(1f))
                    CybrSecondaryButton(text = "Cancel", onClick = vm::cancelMacroEdit)
                }
            }
        }
        return
    }

    CybrSheetScaffold(
        title = "Prompt Macros",
        onDismiss = onDismiss,
        trailing = {
            CybrIconButton("plus", "New macro", vm::startNewMacro, tint = p.accentText)
        },
    ) {
        Column(modifier = Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
            if (state.macros.isEmpty() && !state.isLoading) {
                CybrEmptyState("code", "No prompt macros yet", "Tap + to save reusable prompt templates.")
            } else {
                state.macros.forEach { m ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            CybrActionRow(
                                title = "/${m.trigger}  ${m.title}",
                                subtitle = m.body,
                                onClick = {
                                    val clip = clipboard.getText()?.text.orEmpty()
                                    onInsertMacro(vm.expandMacroBody(m.body, workspace, clip))
                                    onDismiss()
                                },
                            )
                        }
                        CybrIconButton("edit", "Edit", { vm.editMacro(m) }, iconSize = 15.dp, touchSize = 34.dp)
                        CybrIconButton("trash", "Delete", { vm.deleteMacro(m.id) }, tint = p.red, iconSize = 15.dp, touchSize = 34.dp)
                    }
                    CybrHairline()
                }
            }
        }
    }
}

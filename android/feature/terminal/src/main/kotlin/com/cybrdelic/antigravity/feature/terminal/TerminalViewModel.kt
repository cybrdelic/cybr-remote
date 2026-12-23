package com.cybrdelic.antigravity.feature.terminal

import com.cybrdelic.antigravity.core.data.ConversationRepository
import com.cybrdelic.antigravity.core.model.BridgeEvent
import com.cybrdelic.antigravity.core.model.PreviewPort
import com.cybrdelic.antigravity.core.model.PromptMacro
import com.cybrdelic.antigravity.core.model.TerminalSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TerminalUiState(
    val cwd: String = "",
    val commandInput: String = "",
    val session: TerminalSession? = null,
    val output: String = "",
    val history: List<String> = emptyList(),
    val isRunning: Boolean = false,
    val error: String? = null,
)

data class DevPreviewUiState(
    val ports: List<PreviewPort> = emptyList(),
    val selectedPort: PreviewPort? = null,
    val customPortText: String = "",
    val isLoading: Boolean = false,
    val error: String? = null,
)

data class MacrosUiState(
    val macros: List<PromptMacro> = emptyList(),
    val isLoading: Boolean = false,
    val editingId: String? = null,
    val triggerInput: String = "",
    val titleInput: String = "",
    val bodyInput: String = "",
    val error: String? = null,
)

class TerminalViewModel(
    private val repo: ConversationRepository,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) {
    private val _terminal = MutableStateFlow(TerminalUiState())
    val terminal: StateFlow<TerminalUiState> = _terminal.asStateFlow()

    private val _preview = MutableStateFlow(DevPreviewUiState())
    val preview: StateFlow<DevPreviewUiState> = _preview.asStateFlow()

    private val _macros = MutableStateFlow(MacrosUiState())
    val macros: StateFlow<MacrosUiState> = _macros.asStateFlow()

    private var sseJob: Job? = null

    fun openTerminal(cwd: String = "") {
        _terminal.update { it.copy(cwd = cwd.ifBlank { it.cwd }, error = null) }
        ensureTerminalSse()
        scope.launch {
            runCatching { repo.api.getTerminalHistory() }
                .onSuccess { hist -> _terminal.update { it.copy(history = hist) } }
        }
    }

    fun updateCommand(text: String) = _terminal.update { it.copy(commandInput = text) }

    fun runCommand(cmd: String = _terminal.value.commandInput) {
        val clean = cmd.trim()
        if (clean.isEmpty()) return
        ensureTerminalSse()
        _terminal.update {
            it.copy(
                commandInput = "",
                isRunning = true,
                output = "$ $clean\n",
                error = null,
            )
        }
        scope.launch {
            runCatching { repo.api.runTerminalCommand(_terminal.value.cwd, clean) }
                .onSuccess { sess ->
                    _terminal.update {
                        it.copy(
                            session = sess,
                            isRunning = sess.running,
                            output = if (sess.output.isNotEmpty()) "$ $clean\n${sess.output}" else it.output,
                            history = (listOf(clean) + it.history.filterNot { h -> h == clean }).take(25),
                        )
                    }
                }
                .onFailure { err ->
                    _terminal.update { it.copy(isRunning = false, error = err.message ?: "Command failed") }
                }
        }
    }

    fun killRunning() {
        val sid = _terminal.value.session?.id.orEmpty()
        if (sid.isEmpty()) return
        scope.launch {
            runCatching { repo.api.killTerminalSession(sid) }
                .onSuccess { _terminal.update { it.copy(isRunning = false) } }
        }
    }

    private fun ensureTerminalSse() {
        if (sseJob?.isActive == true) return
        sseJob = scope.launch {
            repo.observeEvents().collect { ev ->
                if (ev is BridgeEvent.TerminalOutput) {
                    val curId = _terminal.value.session?.id
                    if (curId != null && curId == ev.sessionId) {
                        _terminal.update { s ->
                            s.copy(
                                output = (s.output + ev.chunk).takeLast(64_000),
                                isRunning = !ev.done,
                                session = s.session?.copy(running = !ev.done, exitCode = ev.exitCode),
                            )
                        }
                    }
                }
            }
        }
    }

    // --------------------------------------------------- DEV PREVIEW ----

    fun loadPreviewPorts() {
        _preview.update { it.copy(isLoading = true, error = null) }
        scope.launch {
            runCatching { repo.api.listPreviewPorts() }
                .onSuccess { ports -> _preview.update { it.copy(ports = ports, isLoading = false) } }
                .onFailure { err -> _preview.update { it.copy(isLoading = false, error = err.message) } }
        }
    }

    fun selectPort(port: PreviewPort?) = _preview.update { it.copy(selectedPort = port) }
    fun updateCustomPort(text: String) = _preview.update { it.copy(customPortText = text) }

    fun openCustomPort() {
        val pNum = _preview.value.customPortText.trim().toIntOrNull() ?: return
        if (pNum !in 1..65535) return
        selectPort(PreviewPort(port = pNum, label = "localhost:$pNum", localUrl = "http://127.0.0.1:$pNum"))
    }

    fun authorizedPreviewUrl(port: Int): String = repo.api.buildAuthorizedPreviewUrl(port)

    // --------------------------------------------------- PROMPT MACROS ----

    fun loadMacros() {
        _macros.update { it.copy(isLoading = true, error = null) }
        scope.launch {
            runCatching { repo.api.listMacros() }
                .onSuccess { list -> _macros.update { it.copy(macros = list, isLoading = false) } }
                .onFailure { err -> _macros.update { it.copy(isLoading = false, error = err.message) } }
        }
    }

    fun startNewMacro() = _macros.update {
        it.copy(editingId = "", triggerInput = "", titleInput = "", bodyInput = "", error = null)
    }

    fun editMacro(m: PromptMacro) = _macros.update {
        it.copy(editingId = m.id, triggerInput = m.trigger, titleInput = m.title, bodyInput = m.body, error = null)
    }

    fun cancelMacroEdit() = _macros.update { it.copy(editingId = null) }
    fun updateMacroTrigger(v: String) = _macros.update { it.copy(triggerInput = v) }
    fun updateMacroTitle(v: String) = _macros.update { it.copy(titleInput = v) }
    fun updateMacroBody(v: String) = _macros.update { it.copy(bodyInput = v) }

    fun saveMacro() {
        val m = _macros.value
        val trig = m.triggerInput.trim().removePrefix("/")
        val body = m.bodyInput.trim()
        if (trig.isEmpty() || body.isEmpty()) return
        scope.launch {
            runCatching { repo.api.saveMacro(m.editingId.orEmpty(), trig, m.titleInput.trim().ifEmpty { trig }, body) }
                .onSuccess { list -> _macros.update { it.copy(macros = list, editingId = null) } }
                .onFailure { err -> _macros.update { it.copy(error = err.message) } }
        }
    }

    fun deleteMacro(id: String) {
        scope.launch {
            runCatching { repo.api.deleteMacro(id) }
                .onSuccess { list -> _macros.update { it.copy(macros = list) } }
                .onFailure { err -> _macros.update { it.copy(error = err.message) } }
        }
    }

    fun expandMacroBody(body: String, workspace: String, clipboard: String): String = body
        .replace("{{workspace}}", workspace)
        .replace("{{clipboard}}", clipboard)

    fun close() {
        sseJob?.cancel()
        scope.cancel()
    }
}

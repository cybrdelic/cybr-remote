/**
 * Cross-provider classification helpers for:
 * 1) Agents commanding other agents (CLI delegations like `codex exec`, `claude -p`, `agy -p`,
 *    plus structured multi-agent action verbs & target metadata).
 * 2) Concrete running process/command telemetry (clean command preview, exit code, latest output line).
 */

export function cleanCommandPreview(rawCmd, maxLen = 140) {
  const s = String(rawCmd || "")
    .replace(/\r\n/g, "\n")
    .replace(/^(?:["']?[^;\n]*?(?:powershell|pwsh)(?:\.exe)?["']?)\s+-(?:NoProfile\s+)?(?:-(?:Command|c)\s+)?['"]?/i, "")
    .replace(/^(?:try\s*\{\s*\$OutputEncoding[\s\S]*?catch\s*\{\};?\s*)/i, "")
    .replace(/\s+/g, " ")
    .trim();
  if (!s) return "";
  return s.length > maxLen ? `${s.slice(0, maxLen - 1)}…` : s;
}

export function extractExitCode(rawOutput) {
  if (!rawOutput) return null;
  const text = String(rawOutput);
  const m = text.match(/(?:Command|Process)\s+exited\s+with\s+code\s+(-?\d+)/i)
    || text.match(/\bexit(?:ed with)?[ _]code["']?\s*[:=]?\s*(-?\d+)/i);
  if (!m) return null;
  const n = Number(m[1]);
  return Number.isInteger(n) ? n : null;
}

export function extractLastMeaningfulLine(rawOutput, maxLen = 140) {
  if (!rawOutput) return "";
  const lines = String(rawOutput)
    .replace(/\r\n/g, "\n")
    .split("\n")
    .map((l) => l.trim())
    .filter((l) => {
      if (!l) return false;
      if (/^(?:Created At|Completed At|Command exited with code|Command output:|Log output:|Task logs are available at:|Tool is running as a background task|Output:|<truncated )/i.test(l)) {
        return false;
      }
      return true;
    });
  if (!lines.length) return "";
  const last = lines[lines.length - 1];
  return last.length > maxLen ? `${last.slice(0, maxLen - 1)}…` : last;
}

function extractCliFlagValue(cmd, flagPattern) {
  const rx = new RegExp(`(?:^|\\s)(?:${flagPattern})(?:=|\\s+)(?:"([^"]+)"|'([^']+)'|([^\\s"';|&]+))`, "i");
  const m = String(cmd || "").match(rx);
  return (m && (m[1] || m[2] || m[3]) || "").trim();
}

function extractCliPromptHint(cmd, toolSummary = "") {
  const s = String(cmd || "");
  // Look for quoted prompt after -p / --prompt / exec / -c
  const quoted = s.match(/(?:^|\s)(?:-p|--prompt|exec\b[^"']*)\s+(?:"([^"]{8,260})"|'([^']{8,260})')/i);
  if (quoted && (quoted[1] || quoted[2])) {
    return (quoted[1] || quoted[2]).replace(/\s+/g, " ").trim().slice(0, 220);
  }
  const promptFile = s.match(/(?:Get-Content|cat|type)\s+['"]?([^\s'"|;]+prompt[^\s'"|;]*)['"]?/i);
  if (promptFile && promptFile[1]) {
    return `Prompt from ${promptFile[1]}`;
  }
  return String(toolSummary || "").trim().slice(0, 220);
}

function cleanCliRoleSummary(toolSummary) {
  const raw = String(toolSummary || "").trim();
  if (!raw) return "";
  if (raw.startsWith("@'") || raw.startsWith('@"') || raw.includes("\n") || raw.length > 140) return "";
  return raw.replace(/\s+/g, " ").slice(0, 88);
}

/**
 * Detects when a shell command is actually an agent commanding another AI agent CLI
 * (e.g. Gemini invoking `codex exec --model gpt-6.3-astra`, `claude -p`, `agy -p`).
 */
export function detectCliAgentDelegation(commandLine, toolSummary = "") {
  const cmd = String(commandLine || "").trim();
  const sum = cleanCliRoleSummary(toolSummary);
  if (!cmd) return null;

  // Ignore simple version / help / status / path discovery / read-only search checks
  if (/(?:^|\s)(?:--help|--version|-h|-V)\b/i.test(cmd)) {
    return null;
  }
  if (/\b(?:Get-Command|where\.exe|which|Get-AppxPackage|Test-Path|Select-String|Get-ChildItem)\b/i.test(cmd)
      && !/(?:^|[|;&\n]\s*)(?:&\s*)?["']?(?:[^"'\s|;&]+[\\/])?(?:codex|claude|agy)(?:\.exe|\.cmd)?["']?\s+(?:exec|-p\b|--print\b|--prompt\b|acp\b)/i.test(cmd)
      && !/\bask_astra\.py\b/i.test(cmd)) {
    return null;
  }

  // Codex CLI invocation (`codex exec ...`, `codex.exe exec ...`, `codex -m ...`, or `ask_astra.py` wrapper)
  if (/(?:^|[\\/\s"'])codex(?:\.exe|\.cmd)?["']?\s+(?:[\s\S]{0,240}\bexec\b|[\s\S]{0,240}(?:-m|--model)\s)/i.test(cmd)
      || /(?:^|[\\/\s"'])ask_astra\.py["']?\s+(?:start|resume)/i.test(cmd)) {
    const model = extractCliFlagValue(cmd, "-m|--model") || (/\bastra\b/i.test(cmd + " " + sum) ? "gpt-6.3-astra" : "");
    const role = sum || (model ? `Codex (${model})` : "Codex CLI Agent");
    return {
      agentAction: "delegate_cli",
      agentType: "codex",
      agentRole: role.slice(0, 88),
      agentModel: model,
      agentPrompt: extractCliPromptHint(cmd, sum),
      labelRunning: model ? `Consulting Codex (${model})` : "Delegating to Codex",
      labelDone: model ? `Consulted Codex (${model})` : "Delegated to Codex",
    };
  }

  // Claude Code CLI invocation (`claude -p ...`, `claude.exe --print ...`, multi-line PowerShell pipes)
  if (/(?:^|[\\/\s"'])claude(?:\.exe|\.cmd)?["']?\s+[\s\S]{0,400}(?:-p\b|--print\b|--prompt\b|--output-format\b)/i.test(cmd)) {
    const model = extractCliFlagValue(cmd, "--model|-m");
    const role = sum || (model ? `Claude (${model})` : "Claude Code Agent");
    return {
      agentAction: "delegate_cli",
      agentType: "claude",
      agentRole: role.slice(0, 88),
      agentModel: model,
      agentPrompt: extractCliPromptHint(cmd, sum),
      labelRunning: model ? `Consulting Claude (${model})` : "Delegating to Claude",
      labelDone: model ? `Consulted Claude (${model})` : "Delegated to Claude",
    };
  }

  // Antigravity / Agy CLI invocation (`agy -p ...`, `agy acp ...`)
  if (/(?:^|[\\/\s"'])agy(?:\.exe|\.cmd)?["']?\s+[\s\S]{0,240}(?:-p\b|--prompt\b|\bacp\b)/i.test(cmd)) {
    const model = extractCliFlagValue(cmd, "--model|-m");
    const role = sum || (model ? `Gemini ACP (${model})` : "Gemini ACP Agent");
    return {
      agentAction: "delegate_cli",
      agentType: "acp",
      agentRole: role.slice(0, 88),
      agentModel: model,
      agentPrompt: extractCliPromptHint(cmd, sum),
      labelRunning: "Delegating to Gemini ACP",
      labelDone: "Delegated to Gemini ACP",
    };
  }

  return null;
}

const SPAWNED_SESSION_RX = /(?:(?:\\?["'])?(?:session_?id|sessionId|thread_?id|threadId)(?:\\?["'])?[\s:=]+(?:\\?["'])?|(?:exec\s+resume\s+|resume:\s*|--resume[=\s]+|--session-id[=\s]+)(?:\\?["'])?)([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})/gi;

/**
 * Extracts explicit Codex/Claude/ACP child session UUIDs from agent-delegation
 * command lines and their paired tool outputs (e.g. `session id: <uuid>`,
 * `"session_id":"<uuid>"`, `exec resume <uuid>`, `ask_astra.py resume:<uuid>`).
 */
export function extractSpawnedSessionIds(text) {
  if (!text) return [];
  const raw = String(text);
  const found = new Set();
  SPAWNED_SESSION_RX.lastIndex = 0;
  let m;
  while ((m = SPAWNED_SESSION_RX.exec(raw)) !== null) {
    if (m[1]) found.add(m[1].toLowerCase());
  }
  return Array.from(found);
}

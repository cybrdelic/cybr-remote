import fs from "node:fs";
import path from "node:path";
import os from "node:os";
import crypto from "node:crypto";
import { execFile } from "node:child_process";
import { promisify } from "node:util";
import { fileURLToPath } from "node:url";
import { Worker } from "node:worker_threads";
import { createBridgeHttpServer } from "./dist/runtime/app.js";
import { BoundedEtagCache, readJsonBody, sendEncodedJson, sendJson as sendJsonRaw, sendNotModified } from "./dist/http/codec.js";
import { antigravityRead, claimAntigravityBankedReset, codexRead, createUsageService, readClaudeAccountMeta, readUsageCapture, resolveCodexExecutable, resolveWorkingCodexExecutable } from "./provider-usage.mjs";
import { computeCreditBurnAnalytics, recordCreditSnapshot } from "./credit-ledger.mjs";
import { ProviderHistory } from "./provider-history.mjs";
import { NativeProviderHistory, codexStdio, loadClaudeDiscovery } from "./native-provider-history.mjs";
import { createProviderModelService, readCodexModels, managedCodexModels, readLocalClaudeModelCatalogue } from "./provider-models.mjs";
import { ProviderAnnotations } from "./provider-annotations.mjs";
import { ProviderSettingsStore, normalizeApprovalMode } from "./provider-settings.mjs";
import { CodexManager, codexConvId } from "./codex-manager.mjs";
import { ClaudeManager, claudeConvId } from "./claude-manager.mjs";
import { AcpManager } from "./acp-manager.mjs";
import { MessageQueueManager } from "./message-queue.mjs";
import { sendDesktopUserRelay, confirmDesktopUserTurn } from "./desktop-user-relay.mjs";
import { executeGitAction, inspectGitRepos } from "./git-workspace.mjs";
import { buildHandoffPrompt, buildSseHub, cleanTitle, parseTaskLogTail } from "./conversation-tools.mjs";
import { createTerminalRunner } from "./terminal-runner.mjs";
import { detectListeningDevPorts, extractPortsFromText, parseValidDevPort, proxyLocalDevRequest } from "./dev-preview.mjs";
import { createPromptMacrosStore } from "./prompt-macros.mjs";
import { createProviderRegistry } from "./provider-adapters.mjs";
import { warnOnError } from "./shared-utils.mjs";
import { createChatFeedCache } from "./chat-feed-cache.mjs";
import { createLocalGeminiFeed } from "./local-antigravity-feed.mjs";
import { createFeedCoordinator, enrichDesktopConversations, linkOrchestratedConversations } from "./feed-progress.mjs";
import {
  buildCascadeAskQuestionPayload,
  findActiveGeminiQuestion,
  buildGeminiModelCandidates,
  buildModelPlaceholderMap,
  discoverLiveLsEnvAsync,
  isLsConnectionError,
  isPidAlive,
  normalizeDesktopConversation,
  readLiveLsEnv,
  resolveAgentApiCommand,
} from "./gemini-helpers.mjs";
import {
  cleanMarkdownSnippet,
  createDesktopTranscriptTools,
  deriveStatusMetadata,
  extractUserRequest,
  lruSet,
  safeStatSig,
} from "./desktop-transcript.mjs";
import {
  MAX_JSON_BODY_BYTES,
  createWorkspaceFileTools,
  formatAttachmentsPrompt,
  isNativeClaudeId,
  isStaticSnapshotProviderId,
  safeConvDirName,
  splitAttachmentInputs,
} from "./workspace-files.mjs";

const execFileAsync = promisify(execFile);
let sseHub = null;
const readChatFeed = createChatFeedCache({
  freshMs: 25_000,
  budgetMs: 3500,
  staleWaitMs: 650,
  onRefresh: (key) => {
    const scope = String(key || "").split(":")[0] || "";
    sseHub?.emit?.("conversations_dirty", scope ? { scope } : {});
  },
});
const acpManager = new AcpManager({ onEvent: (ev) => handleBridgeEvent(ev) });
const __dirname = path.dirname(fileURLToPath(import.meta.url));
const HOME_DIR = os.homedir();
const BRIDGE_STARTED_AT = new Date().toISOString();
const HOST_BOOT_TIME = new Date(Date.now() - Math.round(os.uptime() * 1000)).toISOString();
const BRIDGE_SESSION_MODE = String(process.env.CYBR_BRIDGE_SESSION_MODE || "interactive").trim() || "interactive";
const configDir = process.env.CYBR_CONFIG_DIR || __dirname;
const CONFIG_PATH = path.join(configDir, "bridge-config.json");
const LS_ENV_PATH = path.join(configDir, "ls-env.json");
const BRAIN_ROOT = process.env.ANTIGRAVITY_BRAIN_ROOT || path.join(HOME_DIR, ".gemini", "antigravity", "brain");
const DAEMON_DIR = process.env.ANTIGRAVITY_DAEMON_DIR || path.join(path.dirname(BRAIN_ROOT), "daemon");
const localGeminiHistory = createLocalGeminiFeed({
  brainRoot: BRAIN_ROOT,
  annotationsRoot: path.join(path.dirname(BRAIN_ROOT), "annotations"),
  conversationsRoot: path.join(path.dirname(BRAIN_ROOT), "conversations"),
});
const SCRATCH_ROOT = process.env.ANTIGRAVITY_SCRATCH_ROOT || path.join(HOME_DIR, ".gemini", "antigravity", "scratch");
const AGENTAPI_BAT = process.env.ANTIGRAVITY_AGENTAPI_BAT || path.join(HOME_DIR, ".gemini", "antigravity", "bin", "agentapi.bat");

const artifactCache = new Map();
const quickCache = new Map();
const transcriptCache = new Map();
const logParseCache = new Map();
const desktopConvCache = new Map();
const etagPayloadCache = new BoundedEtagCache(48);
const idleGemHttpCache = new Map();
const desktopFeedPreviews = new Map();
const pendingDesktopSends = new Map();
let desktopFeedPreviewJob = null;
const DESKTOP_FEED_TAIL_BYTES = 64 * 1024;
let usageMemo = { ts: 0, sig: "", data: null, encoded: null, dirty: false };
let usageDirtyGen = 0;
let usageRefreshPending = false;
let lsModelPlaceholderBySlug = new Map();

const {
  listArtifactFiles,
  parseTranscriptQuick,
  parseTranscriptFull,
  readFullStepDetail,
} = createDesktopTranscriptTools({
  brainRoot: BRAIN_ROOT,
  artifactCache,
  quickCache,
  transcriptCache,
  logParseCache,
});

function loadOrCreateConfig() {
  let cfg = null;
  try {
    if (fs.existsSync(CONFIG_PATH)) {
      cfg = JSON.parse(fs.readFileSync(CONFIG_PATH, "utf8"));
    }
  } catch (e) {
    warnOnError("config:load", e);
  }
  if (!cfg || !cfg.token) {
    if (process.env.CYBR_CONFIG_DIR) throw new Error("External bridge configuration missing or invalid");
    cfg = {
      token: crypto.randomBytes(16).toString("hex"),
      port: 4420,
      lanHost: "192.168.1.100",
      tailscaleHost: "100.64.0.1",
    };
    fs.writeFileSync(CONFIG_PATH, JSON.stringify(cfg, null, 2), "utf8");
  }
  return cfg;
}

let lsReachable = false;
let lsDiscoveryInflight = null;
let lastFailedLsDiscoveryAt = 0;
const lsReloadHooks = [];

function resetLsCachesOnReload() {
  lsReachable = false;
  lsModelPlaceholderBySlug = new Map();
  desktopConvCache.clear();
  etagPayloadCache.clear();
  idleGemHttpCache.clear();
  usageMemo.dirty = true;
  if (typeof readChatFeed?.invalidate === "function") {
    readChatFeed.invalidate();
  }
  for (const hook of lsReloadHooks) {
    try { hook(); } catch {}
  }
}

function safeStatMtime(targetPath) {
  try {
    if (targetPath && fs.existsSync(targetPath)) {
      return Math.round(fs.statSync(targetPath).mtimeMs);
    }
  } catch {}
  return -1;
}

function applyLsEnvTransition(next, reason = "") {
  const prevAddr = lsEnv?.lsAddress || "";
  const prevTok = lsEnv?.csrfToken || "";
  const nextAddr = next?.lsAddress || "";
  const nextTok = next?.csrfToken || "";
  const changed = Boolean(nextAddr !== prevAddr || nextTok !== prevTok);
  lsEnv = {
    lsAddress: nextAddr,
    csrfToken: nextTok,
    mtimeMs: typeof next?.mtimeMs === "number" ? next.mtimeMs : (lsEnv?.mtimeMs ?? -1),
    daemonMtimeMs: typeof next?.daemonMtimeMs === "number" ? next.daemonMtimeMs : (lsEnv?.daemonMtimeMs ?? -1),
    pid: Number.isInteger(next?.pid) ? next.pid : 0,
  };
  if (changed) {
    resetLsCachesOnReload();
    if (nextAddr) {
      console.log(`[bridge] Switched Antigravity LS -> ${nextAddr}${reason ? ` (${reason})` : ""}`);
    }
    sseHub?.emit?.("conversations_dirty", { scope: "desktop" });
    sseHub?.emit?.("settings_dirty", { scope: "ls" });
  }
  return changed;
}

function getLiveLsEnv(force = false) {
  const next = readLiveLsEnv(LS_ENV_PATH, { prevState: lsEnv, force, daemonDir: DAEMON_DIR });
  applyLsEnvTransition(next, "ls-env/daemon");
  return lsEnv;
}

async function rediscoverLiveLsEnv({ reason = "", force = false } = {}) {
  if (lsDiscoveryInflight) return lsDiscoveryInflight;
  const now = Date.now();
  if (!force && lastFailedLsDiscoveryAt && now - lastFailedLsDiscoveryAt < 2000) {
    return { ...lsEnv, reachable: lsReachable, changed: false };
  }
  lsDiscoveryInflight = (async () => {
    try {
      const res = await discoverLiveLsEnvAsync(LS_ENV_PATH, {
        daemonDir: DAEMON_DIR,
        prevState: lsEnv,
      });
      if (res.found) {
        lastFailedLsDiscoveryAt = 0;
        const wasReachable = lsReachable;
        const changed = applyLsEnvTransition(res, reason || res.source);
        lsReachable = true;
        if (changed || !wasReachable) {
          sseHub?.emit?.("conversations_dirty", { scope: "desktop" });
          sseHub?.emit?.("settings_dirty", { scope: "ls" });
          setTimeout(() => {
            callConversationService("ListConversations", { pageSize: 25, includeArchived: false }, AbortSignal.timeout(15000)).catch(() => {});
            providerModels().catch(() => {});
            refreshUsageMemoAsync().catch(() => {});
          }, 25).unref?.();
        }
        return { ...lsEnv, reachable: true, changed };
      }
      lsReachable = false;
      lastFailedLsDiscoveryAt = Date.now();
      return { ...lsEnv, reachable: false, changed: false };
    } catch {
      lsReachable = false;
      lastFailedLsDiscoveryAt = Date.now();
      return { ...lsEnv, reachable: false, changed: false };
    } finally {
      lsDiscoveryInflight = null;
    }
  })();
  return lsDiscoveryInflight;
}

const config = loadOrCreateConfig();
let lsEnv = readLiveLsEnv(LS_ENV_PATH, { daemonDir: DAEMON_DIR });
const providerHistory = new ProviderHistory(config.providerHistory);
const providerAnnotations = new ProviderAnnotations();
const providerSettings = new ProviderSettingsStore();
const nativeHistoryConfig = config.providerHistory?.native || {};
const resolvedCodexExe = nativeHistoryConfig.codexExecutable
  ? resolveWorkingCodexExecutable(nativeHistoryConfig.codexExecutable)
  : "";
const nativeSetupErrors = [];
let nativeCodex, nativeClaude, catalogCodex;
if (resolvedCodexExe) {
  try {
    nativeCodex = codexStdio(resolvedCodexExe);
    catalogCodex = () => managedCodexModels(codexManager)
      .catch(() => readCodexModels({ exe: resolvedCodexExe, timeoutMs: 8000 }));
  } catch { nativeSetupErrors.push("Codex: native history executable configuration is invalid"); }
}
if (nativeHistoryConfig.claudeEnabled === true) {
  try { nativeClaude = await loadClaudeDiscovery(); }
  catch { nativeSetupErrors.push("Claude Code: compatible Agent SDK not installed for bridge"); }
}

const messageQueue = new MessageQueueManager();
const queueDrainCooldown = new Map();
const queueDrainTimers = new Map();
const dirWatchers = [];
sseHub = buildSseHub({ heartbeatMs: 12000, coalesceMs: 200 });
const feedCoordinator = createFeedCoordinator({
  readChatFeed,
  sseHub,
  desktopFeedPreviews,
  quickCache,
});

function invalidateIdleGemCache(convId = "") {
  if (!convId) {
    idleGemHttpCache.clear();
    return;
  }
  const prefix = `${convId}:`;
  for (const k of idleGemHttpCache.keys()) {
    if (k.startsWith(prefix)) idleGemHttpCache.delete(k);
  }
}

function handleBridgeEvent(ev) {
  if (ev?.convId) invalidateIdleGemCache(ev.convId);
  if (ev?.type === "turn_completed") {
    usageMemo.dirty = true;
    if (ev.convId) scheduleQueueDrain(ev.convId, 120);
  }
  feedCoordinator.handleBridgeEvent(ev);
}

const brainWatcher = feedCoordinator.watchDirectory({
  dir: BRAIN_ROOT,
  scopePrefix: "desktop:",
  emitTranscriptDirty: true,
  delayMs: 180,
  shouldInvalidateFeed: (convId, rel) => Boolean(convId) && !/(?:^|\/)scratch\//i.test(String(rel || "")),
  extractConvId: (rel) => {
    const convId = rel.split("/")[0] || "";
    return (!convId || convId.startsWith("_") || convId.startsWith(".")) ? "" : convId;
  },
});
if (brainWatcher) dirWatchers.push(brainWatcher);

const claudeWatcher = feedCoordinator.watchDirectory({
  dir: path.join(HOME_DIR, ".claude", "projects"),
  scopePrefix: "claude:",
  emitTranscriptDirty: true,
  delayMs: 320,
  extractConvId: (rel) => {
    const uuid = rel.match(/([a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12})\.jsonl$/i);
    return uuid ? claudeConvId(uuid[1]) : "";
  },
  onChange: (id) => {
    claudeManager?.listCache?.clear();
    const raw = id ? claudeManager?.rawByConvId?.get(id) : "";
    if (raw) claudeManager?.invalidateTranscript?.(raw);
    else claudeManager?.invalidateTranscript?.();
  },
});
if (claudeWatcher) dirWatchers.push(claudeWatcher);

const codexWatcher = feedCoordinator.watchDirectory({
  dir: path.join(HOME_DIR, ".codex", "sessions"),
  scopePrefix: "codex:",
  extractConvId: rel => {
    const uuid = rel.match(/([a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12})\.jsonl$/i);
    return uuid ? codexConvId(uuid[1]) : "";
  },
  emitTranscriptDirty: true,
  delayMs: 320,
  onChange: id => {
    const raw = codexManager.rawByConvId.get(id);
    if (raw) codexManager.invalidateTranscript(raw);
  },
});
if (codexWatcher) dirWatchers.push(codexWatcher);

const codexManager = new CodexManager({
  exe: resolvedCodexExe,
  annotations: providerAnnotations,
  providerSettings,
  onTurnCompleted: (convId) => scheduleQueueDrain(convId, 200),
  onEvent: handleBridgeEvent,
});
// Desktop sessions use another app-server, so their progress has no local RPC stream.
const codexExternalProgressTimer = setInterval(() => {
  if (sseHub.getClientCount()) void codexManager.refreshExternalProgress();
}, 1500);
codexExternalProgressTimer.unref();
const claudeManager = new ClaudeManager({
  executable: nativeHistoryConfig.claudeEnabled === true ? (nativeHistoryConfig.claudeExecutable || "") : "",
  annotations: providerAnnotations,
  providerSettings,
  onTurnCompleted: (convId) => scheduleQueueDrain(convId, 200),
  onEvent: handleBridgeEvent,
});

function ensureConfiguredManager(kind) {
  if (kind === "codex" && !codexManager.isConfigured()) {
    throw Object.assign(new Error("Codex runtime disabled."), { statusCode: 405 });
  }
  if (kind === "claude" && !claudeManager.isConfigured()) {
    throw Object.assign(new Error("Claude Code runtime disabled."), { statusCode: 405 });
  }
}

async function dispatchMessageToConversation(id, {
  prompt = "",
  attachments = [],
  model = "",
  effort = "",
  reasoningEffort = "",
  approvalMode = "",
  mode = "send",
} = {}) {
  const promptText = String(prompt || "").trim();
  const split = splitAttachmentInputs(attachments);
  if (!promptText && !split.allPaths.length) {
    throw Object.assign(new Error("prompt is required"), { statusCode: 400 });
  }
  return providerRegistry.forConversation(id).sendMessage(id, {
    prompt: promptText,
    attachments,
    model,
    effort,
    reasoningEffort,
    approvalMode,
    mode,
  });
}

async function resolveGeminiPermission(id, body = {}) {
  const { requestId = "", cancelled = false, answers = null } = body || {};
  const service = "exa.language_server_pb.LanguageServerService/";
  let trajRes, stepsRes;
  try {
    [trajRes, stepsRes] = await Promise.all([
      postLsRpc(service + "GetAllCascadeTrajectories", {}, { timeoutMs: 3500 }),
      postLsRpc(service + "GetCascadeTrajectorySteps", { cascadeId: id }, { timeoutMs: 3500 }),
    ]);
  } catch {
    throw Object.assign(new Error("Could not check the open Antigravity question. Your answer was not sent."), { statusCode: 502 });
  }

  const question = findActiveGeminiQuestion(trajRes?.trajectorySummaries?.[id], stepsRes?.steps, requestId);
  if (!question) {
    throw Object.assign(new Error("This question is no longer waiting in Antigravity. Your answer was not sent."), { statusCode: 409 });
  }
  const reqBody = buildCascadeAskQuestionPayload({ cascadeId: id, ...question, answers, cancelled });
  if (!cancelled && !reqBody.interaction.askQuestion.responses.some((response) => !response.skipped)) {
    throw Object.assign(new Error("The selected answer did not match this question. Your answer was not sent."), { statusCode: 422 });
  }
  try {
    const result = await postLsRpc(service + "HandleCascadeUserInteraction", reqBody, { timeoutMs: 5000, retryConnection: false });
    if (result?.ok === false || result?.success === false || result?.error) {
      throw Object.assign(new Error("Antigravity rejected the answer."), { status: 422 });
    }
  } catch (err) {
    const message = err?.status === 401 || err?.status === 403
      ? "Antigravity requires this question to be answered on the laptop. It was not sent as a chat message."
      : err?.status
        ? "Antigravity did not accept this answer."
        : "Could not confirm whether Antigravity received the answer. Check the chat before retrying.";
    throw Object.assign(new Error(message), { statusCode: err?.status || 502 });
  }
  transcriptCache.delete(id);
  quickCache.delete(id);
  desktopFeedPreviews.delete(id);
  return { ok: true, resolvedPopup: true };
}

async function isConversationReadyForQueue(id) {
  if (!id || isStaticSnapshotProviderId(id)) return false;
  if (Date.now() < (queueDrainCooldown.get(id) || 0)) return false;
  return providerRegistry.forConversation(id).isReadyForQueue(id);
}

async function drainConversationQueue(id) {
  if (!id || messageQueue.isDispatching(id)) return false;
  if (!messageQueue.canAttempt(id)) return false;
  messageQueue.markDispatching(id, true);
  try {
    if (!(await isConversationReadyForQueue(id))) return false;
    const item = messageQueue.popItem(id);
    if (!item) return false;
    try {
      queueDrainCooldown.set(id, Date.now() + 3500);
      await dispatchMessageToConversation(id, {
        prompt: item.text, attachments: item.attachments, model: item.model,
        effort: item.effort, approvalMode: item.approvalMode, mode: item.mode || "send",
      });
      feedCoordinator.notifyListChanged(id, { extraEvents: ["transcript_dirty"] });
      return true;
    } catch (err) {
      const code = Number(err?.statusCode || 0);
      const msg = String(err?.message || "Queue dispatch failed");
      if (code === 400) {
        // Invalid/empty prompt cannot succeed; pause and record so user can edit
        messageQueue.recordRetryOrPause(id, item, { error: msg, pauseImmediately: true });
      } else {
        const hardError = err?.noAutomaticRetry === true || [401, 403, 404, 405].includes(code) || /unauth|forbidden|quota|billing|disabled|not found/i.test(msg);
        messageQueue.recordRetryOrPause(id, item, {
          error: msg,
          maxAttempts: 3,
          baseDelayMs: 4000,
          pauseImmediately: hardError,
        });
      }
      feedCoordinator.notifyListChanged(id, { extraEvents: ["transcript_dirty"] });
      return false;
    }
  } finally {
    messageQueue.markDispatching(id, false);
  }
}

function scheduleQueueDrain(convId, delayMs = 200) {
  if (!convId) return;
  const prev = queueDrainTimers.get(convId);
  if (prev) clearTimeout(prev);
  const timer = setTimeout(() => {
    queueDrainTimers.delete(convId);
    drainConversationQueue(convId).catch(() => {});
  }, delayMs);
  queueDrainTimers.set(convId, timer);
  if (typeof timer.unref === "function") timer.unref();
}

const queueWatcherTimer = setInterval(() => {
  for (const id of messageQueue.getAllQueuedConvIds()) {
    drainConversationQueue(id).catch(() => {});
  }
}, 1500);
if (typeof queueWatcherTimer.unref === "function") queueWatcherTimer.unref();

const providerUsage = (codexManager.isConfigured() || claudeManager.isConfigured())
  ? createUsageService({
      loaders: {
        codex: async () => {
          if (codexManager.isConfigured()) {
            try { return await codexManager.readRateLimits(); }
            catch (e) { warnOnError("codex:readRateLimits", e); }
          }
          return await codexRead({ exe: resolvedCodexExe || resolveCodexExecutable() });
        },
        "claude-code": async () => {
          const mem = claudeManager.getUsageSnapshot();
          if (mem) return mem;
          try { return await readUsageCapture("claude-code"); } catch (e) {
            return {
              id: "claude-code",
              status: e?.code === "ENOENT" ? "unavailable" : "offline",
              observedAt: null, source: null, windows: [],
            };
          }
        },
        gemini: async () => {
          let liveLs = await antigravityRead({ resolveEnv: () => getLiveLsEnv() });
          if (liveLs?.windows?.length) return liveLs;
          if (["offline", "auth_required", "unsupported"].includes(liveLs?.status)) {
            const rediscovered = await rediscoverLiveLsEnv({ reason: "usage_retry", force: true });
            if (rediscovered?.reachable && rediscovered.lsAddress && rediscovered.csrfToken) {
              liveLs = await antigravityRead({ lsAddress: rediscovered.lsAddress, csrfToken: rediscovered.csrfToken });
              if (liveLs?.windows?.length) return liveLs;
            }
          }
          try { return await readUsageCapture("gemini"); } catch (e) {
            return {
              id: "gemini",
              status: e?.code === "ENOENT" ? "unsupported" : "offline",
              observedAt: null, source: null, windows: [],
            };
          }
        },
      },
    })
  : createUsageService();

const nativeProviderHistory = new NativeProviderHistory({ codex: nativeCodex, claude: nativeClaude });
const ANTIGRAVITY_CURATED_MODELS = [
  { id: "gemini-4-neon-high", label: "Gemini 4 Neon (High)", description: "Deep reasoning & complex editing", isDefault: true },
  { id: "gemini-4-neon-xhigh", label: "Gemini 4 Neon (XHigh)", description: "Maximum frontier reasoning & architecture" },
  { id: "gemini-4-neon-medium", label: "Gemini 4 Neon (Medium)", description: "Balanced frontier reasoning" },
  { id: "gemini-4-neon-low", label: "Gemini 4 Neon (Low)", description: "Fast frontier reasoning" },
  { id: "gemini-4-carbon-high", label: "Gemini 4 Carbon (High)", description: "High-precision synthesis & code audits" },
  { id: "gemini-4-carbon-medium", label: "Gemini 4 Carbon (Medium)", description: "Balanced synthesis" },
  { id: "gemini-4-carbon-low", label: "Gemini 4 Carbon (Low)", description: "Quick carbon synthesis" },
  { id: "gemini-4-hydrogen-xhigh", label: "Gemini 4 Hydrogen (XHigh)", description: "Extended fast iteration & coding" },
  { id: "gemini-4-hydrogen-high", label: "Gemini 4 Hydrogen (High)", description: "Fast everyday coding" },
  { id: "gemini-4-hydrogen-medium", label: "Gemini 4 Hydrogen (Medium)", description: "Speedy coding & exploration" },
  { id: "gemini-4-hydrogen-low", label: "Gemini 4 Hydrogen (Low)", description: "Low-latency hydrogen execution" },
  { id: "orchestrator", label: "Orchestrator (Auto)", description: "Automatic Desktop planner + fast executor handoff" },
  { id: "gemini-pro-orchestrator-neon", label: "Orchestrator (Neon)", description: "Orchestrator planning + Gemini 4 Neon execution" },
  { id: "gemini-pro-orchestrator", label: "Orchestrator (Carbon)", description: "Orchestrator planning + Gemini 4 Carbon execution" },
  { id: "gemini-pro-orchestrator-argon", label: "Orchestrator (Argon)", description: "Orchestrator planning + 3.1 Argon execution" },
  { id: "claude-opus-5-5-high", label: "Claude Opus 5.5 (High)", description: "Antigravity hosted Claude Opus 5.5" },
  { id: "claude-opus-5-5-medium", label: "Claude Opus 5.5 (Medium)", description: "Balanced Claude Opus 5.5" },
  { id: "claude-opus-5-5-low", label: "Claude Opus 5.5 (Low)", description: "Fast Claude Opus 5.5" },
  { id: "claude-sonnet-5-5-high", label: "Claude Sonnet 5.5 (High)", description: "Antigravity hosted Claude Sonnet 5.5" },
  { id: "claude-sonnet-5-5-medium", label: "Claude Sonnet 5.5 (Medium)", description: "Balanced Claude Sonnet 5.5" },
  { id: "claude-sonnet-5-5-low", label: "Claude Sonnet 5.5 (Low)", description: "Fast Claude Sonnet 5.5" },
  { id: "pro", label: "Pro (Desktop Tier)", description: "Desktop frontier model tier" },
  { id: "flash", label: "Flash (Desktop Tier)", description: "Low-latency desktop execution" },
  { id: "flash_lite", label: "Flash Lite", description: "Ultra-fast lightweight tasks" },
];

async function fetchLsUserStatus() {
  try {
    const resp = await postLsRpc("exa.language_server_pb.LanguageServerService/GetUserStatus", {}, { timeoutMs: 2500 });
    const configs = resp?.userStatus?.cascadeModelConfigData?.clientModelConfigs;
    if (Array.isArray(configs) && configs.length) {
      lsModelPlaceholderBySlug = buildModelPlaceholderMap(configs);
    }
    return resp;
  } catch {
    return null;
  }
}

async function buildGeminiModelCatalog() {
  const curLs = getLiveLsEnv();
  const canLaunch = Boolean(curLs.lsAddress || acpManager.isInstalled());
  const [acpRaw, userStatusResp] = await Promise.all([
    acpManager.isInstalled() ? acpManager.discoverAvailableModels().catch(() => []) : Promise.resolve([]),
    fetchLsUserStatus().catch(() => null),
  ]);
  const byId = new Map();

  const acpEfforts = acpRaw.length ? ["low", "medium", "high", "xhigh"] : [];
  const acpDefaultEffort = acpRaw.length ? "high" : null;
  for (const c of ANTIGRAVITY_CURATED_MODELS) {
    byId.set(c.id, {
      id: c.id, label: c.label, description: c.description || "", isDefault: Boolean(c.isDefault),
      efforts: acpEfforts, defaultEffort: acpDefaultEffort,
    });
  }
  for (const m of Array.isArray(acpRaw) ? acpRaw : []) {
    const id = String(m?.modelId || "").trim();
    if (!id) continue;
    const prev = byId.get(id);
    byId.set(id, {
      id, label: String(m?.name || prev?.label || id).trim(),
      description: prev?.description || "Available in Antigravity ACP",
      isDefault: Boolean(prev?.isDefault), efforts: acpEfforts, defaultEffort: acpDefaultEffort,
    });
  }
  const lsCfg = userStatusResp?.userStatus?.cascadeModelConfigData;
  const defPlaceholder = lsCfg?.defaultOverrideModelConfig?.modelOrAlias?.model || "";
  if (lsCfg && Array.isArray(lsCfg.clientModelConfigs)) {
    const defaultCfg = lsCfg.clientModelConfigs.find((x) => x?.modelOrAlias?.model === defPlaceholder);
    const defaultLabel = String(defaultCfg?.label || "").trim().toLowerCase();
    if (defaultLabel) {
      for (const entry of byId.values()) entry.isDefault = entry.label.toLowerCase() === defaultLabel;
    }
  }
  const models = Array.from(byId.values());
  const revision = crypto.createHash("sha256").update(JSON.stringify(models)).digest("hex").slice(0, 24);
  return {
    id: "gemini",
    status: canLaunch ? "ok" : "unavailable",
    source: acpRaw.length ? "antigravity-acp+desktop" : "antigravity-desktop",
    reason: canLaunch ? "ready" : "antigravity-offline",
    launchEnabled: canLaunch,
    selectionMode: canLaunch ? "live_launch" : "none",
    revision,
    models,
  };
}

const providerModels = createProviderModelService({
  codex: catalogCodex || readCodexModels,
  claude: async () => {
    if (claudeManager.isConfigured()) {
      const m = await claudeManager.readModelCatalog(SCRATCH_ROOT).catch(() => null);
      if (m) return m;
    }
    const exe = nativeHistoryConfig.claudeExecutable || "";
    if (!exe || nativeHistoryConfig.claudeEnabled !== true) return { id: "claude-code", status: "unavailable", models: [] };
    return readLocalClaudeModelCatalogue(exe, SCRATCH_ROOT);
  },
  gemini: buildGeminiModelCatalog,
  launchEnabled: {
    codex: codexManager.isConfigured(),
    "claude-code": claudeManager.isConfigured(),
    gemini: Boolean(getLiveLsEnv().lsAddress || acpManager.isInstalled()),
    antigravity: acpManager.isInstalled(),
  },
});

lsReloadHooks.push(() => {
  providerUsage?.invalidate?.();
  providerModels?.invalidate?.();
});

async function postLsRpc(servicePath, body = {}, { signal = null, timeoutMs = 12000, retryConnection = true } = {}) {
  let curLs = getLiveLsEnv();
  if (!curLs.lsAddress || !curLs.csrfToken) {
    const discovered = await rediscoverLiveLsEnv({ reason: "rpc_missing", force: true });
    if (discovered?.lsAddress && discovered?.csrfToken) {
      curLs = discovered;
    } else {
      throw new Error("ANTIGRAVITY_LS_ADDRESS or ANTIGRAVITY_CSRF_TOKEN is unavailable");
    }
  }
  const invoke = async (envObj) => {
    const addr = envObj.lsAddress.replace(/^localhost:/i, "127.0.0.1:");
    const res = await fetch(`http://${addr}/${servicePath}`, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "Connect-Protocol-Version": "1",
        "x-antigravity-csrf-token": envObj.csrfToken,
      },
      body: JSON.stringify(body),
      signal: signal || AbortSignal.timeout(timeoutMs),
    });
    const text = await res.text();
    if (!res.ok) {
      const err = new Error(`${servicePath} HTTP ${res.status}: ${text.slice(0, 300)}`);
      err.status = res.status;
      throw err;
    }
    return text ? JSON.parse(text) : {};
  };

  try {
    const out = await invoke(curLs);
    if (!lsReachable) {
      lsReachable = true;
      sseHub?.emit?.("conversations_dirty", { scope: "desktop" });
    }
    return out;
  } catch (err) {
    if (retryConnection && !signal?.aborted && isLsConnectionError(err)) {
      const prevAddr = curLs.lsAddress;
      const prevTok = curLs.csrfToken;
      const wasReachable = lsReachable;
      const refreshed = await rediscoverLiveLsEnv({ reason: "rpc_retry", force: true });
      if (
        refreshed?.reachable
        && refreshed.lsAddress
        && refreshed.csrfToken
        && (refreshed.lsAddress !== prevAddr || refreshed.csrfToken !== prevTok || !wasReachable)
      ) {
        const retried = await invoke(refreshed);
        lsReachable = true;
        return retried;
      }
      lsReachable = false;
    }
    throw err;
  }
}

async function callConversationService(method, body = {}, signal) {
  return postLsRpc(`product.v1.ConversationService/${method}`, body, { signal, timeoutMs: 12000 });
}

async function runAgentApi(args) {
  let curLs = getLiveLsEnv();
  if (!curLs.lsAddress || !curLs.csrfToken) {
    const discovered = await rediscoverLiveLsEnv({ reason: "agentapi_missing", force: true });
    if (discovered?.lsAddress && discovered?.csrfToken) {
      curLs = discovered;
    } else {
      throw new Error("ANTIGRAVITY_LS_ADDRESS or ANTIGRAVITY_CSRF_TOKEN is unavailable");
    }
  }
  const target = resolveAgentApiCommand(AGENTAPI_BAT);
  if (!target) throw new Error("agentapi executable / wrapper not found on host");

  const execWithEnv = async (envObj) => {
    const env = {
      ...process.env,
      ANTIGRAVITY_LS_ADDRESS: envObj.lsAddress,
      ANTIGRAVITY_CSRF_TOKEN: envObj.csrfToken,
    };
    delete env.ANTIGRAVITY_CONVERSATION_ID;
    return execFileAsync(target.command, [...target.prefixArgs, ...args], {
      env, shell: false, timeout: 45000, windowsHide: true, maxBuffer: 2 * 1024 * 1024,
    });
  };

  let stdout = "", stderr = "";
  try {
    ({ stdout, stderr } = await execWithEnv(curLs));
  } catch (err) {
    if (isLsConnectionError(err)) {
      const prevAddr = curLs.lsAddress;
      const prevTok = curLs.csrfToken;
      const wasReachable = lsReachable;
      const refreshed = await rediscoverLiveLsEnv({ reason: "agentapi_retry", force: true });
      if (
        refreshed?.reachable
        && refreshed.lsAddress
        && refreshed.csrfToken
        && (refreshed.lsAddress !== prevAddr || refreshed.csrfToken !== prevTok || !wasReachable)
      ) {
        ({ stdout, stderr } = await execWithEnv(refreshed));
      } else {
        throw err;
      }
    } else {
      throw err;
    }
  }
  const txt = String(stdout || "").trim();
  if (txt) {
    let parsed = null;
    try {
      parsed = JSON.parse(txt);
    } catch {
      parsed = null;
    }
    if (parsed !== null) {
      if (parsed?.error) throw new Error(typeof parsed.error === "string" ? parsed.error : JSON.stringify(parsed.error));
      return parsed;
    }
  }
  return (stderr && String(stderr).trim()) ? { ok: true, stderr: String(stderr).trim() } : { ok: true };
}

function resolveModelParam(rawModel) {
  const m = String(rawModel || "").trim().toLowerCase();
  if (!m) return "pro";
  if (m === "flash_lite" || m === "flash-lite") return "flash_lite";
  if (m === "flash" || m.includes("hydrogen")) return "flash";
  if (m === "pro" || m === "orchestrator" || m.includes("orchestrator") || m.includes("neon") || m.includes("carbon") || m.includes("argon") || m.includes("claude")) {
    return "pro";
  }
  return rawModel;
}

async function createConversationWithFallback(payload) {
  const candidates = buildGeminiModelCandidates(payload.model, resolveModelParam, lsModelPlaceholderBySlug);
  let lastErr = null;
  for (const modelCandidate of candidates) {
    try {
      return await callConversationService("CreateConversation", { ...payload, model: modelCandidate });
    } catch (err) {
      lastErr = err;
      if (isLsConnectionError(err)) throw err;
    }
  }
  throw lastErr;
}

async function createNormalizedGeminiConversation(createPayload, promptPreview) {
  const data = await createConversationWithFallback(createPayload);
  readChatFeed.invalidate("desktop:");
  const newConvId = data?.conversationId || data?.conversation?.id || "";
  const normConv = normalizeDesktopConversation(data?.conversation || (data?.id ? data : {}), {
    id: newConvId,
    title: createPayload.title || promptPreview.slice(0, 72),
    model: createPayload.model,
    projectId: createPayload.projectId || "",
    runState: "RUN_STATE_RUNNING",
    updateTime: new Date().toISOString(),
    telemetry: {
      activeModel: createPayload.model,
      derivedState: "running",
      statusLabel: "Working",
      isWorking: true,
      activeSinceMs: Date.now(),
    },
  });
  if (newConvId) {
    lruSet(desktopConvCache, newConvId, normConv, 250);
    sseHub.emit("conversations_dirty", { convId: newConvId });
  }
  return { data, newConvId, normConv };
}

async function refreshDesktopFeedPreview(item) {
  const id = String(item?.id || "");
  if (!/^[A-Za-z0-9_-]{8,128}$/.test(id)) return;
  const runState = String(item?.state?.runState || "");
  const directory = path.join(BRAIN_ROOT, id, ".system_generated", "logs");
  const signature = `${item?.state?.updateTime || ""}|${runState}|${safeStatSig(path.join(directory, "transcript.jsonl"))}`;
  const cached = desktopFeedPreviews.get(id);
  const ttlMs = runState === "RUN_STATE_RUNNING" ? 1200 : 60000;
  if (cached?.signature === signature && Date.now() - cached.checked < ttlMs) return;
  let preview = "";
  for (const filename of ["transcript.jsonl", "transcript_full.jsonl"]) {
    let file;
    try {
      file = await fs.promises.open(path.join(directory, filename), "r");
      const info = await file.stat();
      if (!info.isFile() || info.size === 0) continue;
      const bytes = Buffer.alloc(Math.min(DESKTOP_FEED_TAIL_BYTES, info.size));
      const start = info.size - bytes.length;
      const { bytesRead } = await file.read(bytes, 0, bytes.length, start);
      const lines = bytes.subarray(0, bytesRead).toString("utf8").split(/\r?\n/);
      for (let i = lines.length - 1; i >= (start > 0 ? 1 : 0); i--) {
        let row;
        try { row = JSON.parse(lines[i]); } catch { continue; }
        if (row?.type !== "PLANNER_RESPONSE" || typeof row.content !== "string") continue;
        preview = cleanMarkdownSnippet(row.content, 180);
        if (preview) break;
      }
    } catch {}
    finally { if (file) await file.close().catch(() => {}); }
    if (preview) break;
  }
  lruSet(desktopFeedPreviews, id, { signature, checked: Date.now(), preview: preview || cached?.preview || "" }, 160);
}

function scheduleDesktopFeedPreviews(rows) {
  if (desktopFeedPreviewJob || !rows.length) return;
  let next = 0;
  const bounded = rows.slice(0, 100);
  const refresh = async () => {
    while (next < bounded.length) await refreshDesktopFeedPreview(bounded[next++]);
  };
  desktopFeedPreviewJob = Promise.allSettled(Array.from({ length: Math.min(4, bounded.length) }, refresh))
    .finally(() => { desktopFeedPreviewJob = null; });
}

const USAGE_DISK_CACHE = path.join(os.tmpdir(), "cybrremote-usage-cache.v1.json");
let usageWorker = null;
let usageWorkerSeq = 1;
const usageWorkerWaiters = new Map();
let usageRefreshPromise = null;
let cachedClaudeMeta = { ts: 0, plan: "", tier: "" };
let lastAntigravityPlan = "";
let lastCodexPlan = "";
async function getClaudePlanCached({ force = false } = {}) {
  const now = Date.now();
  if (!force && now - cachedClaudeMeta.ts < 60_000) return cachedClaudeMeta;
  const meta = await readClaudeAccountMeta().catch(() => ({ plan: "", tier: "" }));
  cachedClaudeMeta = { ts: now, ...meta };
  return cachedClaudeMeta;
}

async function buildEnrichedProviderUsage({ force = false } = {}) {
  const [snap, claudeMeta] = await Promise.all([providerUsage({ force }), getClaudePlanCached({ force })]);
  const providers = [];
  for (const row of Array.isArray(snap?.providers) ? snap.providers : []) {
    let p = row;
    if (row.id === "claude-code") {
      const liveMem = claudeManager.getUsageSnapshot();
      const liveMs = liveMem?.observedAt ? Date.parse(liveMem.observedAt) : 0;
      const rowMs = row.observedAt ? Date.parse(row.observedAt) : 0;
      if (liveMem?.windows?.length && liveMs > rowMs) {
        p = liveMem;
      } else if (row.status === "unavailable" || !row.windows?.length) {
        const disk = liveMem || await readUsageCapture("claude-code").catch(() => null);
        if (disk?.windows?.length && disk.observedAt) {
          const validWindows = disk.windows.filter((w) => !w.resetAt || Date.parse(w.resetAt) > Date.now());
          if (validWindows.length) {
            const ageMs = Date.now() - Date.parse(disk.observedAt);
            const status = ageMs > 120_000 ? "stale" : (validWindows.length < disk.windows.length ? "partial" : disk.status);
            p = { ...disk, status, windows: validWindows };
          }
        }
      }
      const hasApiKey = Boolean(process.env.ANTHROPIC_API_KEY && String(process.env.ANTHROPIC_API_KEY).trim());
      const authMode = hasApiKey ? "api_key" : "cli_session";
      const authSuffix = hasApiKey ? " · API key auth" : " · Local CLI auth";
      p = {
        ...p,
        authMode,
        plan: claudeMeta.plan || "Claude Code",
        note: (p.windows?.length
          ? (p.status === "stale" ? "Last captured SDK quota windows (tap Refresh to probe live)." : "Live Claude Agent SDK quota windows.")
          : (claudeManager.isConfigured() ? "Tap Refresh or send a Claude message to capture live 5h & 7d limits." : "Claude CLI unavailable on bridge.")) + authSuffix,
      };
      if (p.credits?.available && (typeof p.credits.primaryBalance === "number" || typeof p.credits.usedCredits === "number")) {
        recordCreditSnapshot({
          provider: "claude",
          balance: typeof p.credits.primaryBalance === "number" ? p.credits.primaryBalance : null,
          unit: p.credits.primaryUnit || "USD",
          extraUsed: typeof p.credits.usedCredits === "number" ? p.credits.usedCredits : null,
          extraLimit: typeof p.credits.monthlyLimit === "number" ? p.credits.monthlyLimit : null,
        });
      }
    } else if (row.id === "codex") {
      const observedCodexPlan = typeof p.plan === "string" ? p.plan.trim() : "";
      if (observedCodexPlan && observedCodexPlan !== lastCodexPlan) {
        lastCodexPlan = observedCodexPlan;
        usageMemo.dirty = true;
      }
      p = {
        ...p,
        plan: observedCodexPlan || lastCodexPlan || "ChatGPT / Codex",
        note: p.windows?.length ? "Live Codex app-server rate limits." : "",
      };
      if (p.credits?.available && typeof p.credits.primaryBalance === "number") {
        recordCreditSnapshot({
          provider: "codex",
          balance: p.credits.primaryBalance,
          unit: p.credits.primaryUnit || "credits",
        });
      }
    } else if (row.id === "gemini") {
      const observedPlan = typeof p.plan === "string" ? p.plan.trim() : "";
      if (observedPlan && observedPlan !== lastAntigravityPlan) {
        lastAntigravityPlan = observedPlan;
        usageMemo.dirty = true;
      }
      p = {
        ...p,
        plan: observedPlan || lastAntigravityPlan || "Antigravity",
        note: p.note || (p.windows?.length ? "Live Antigravity model pools." : "Antigravity LS offline; 5h & 7d token load is tracked below."),
      };
      if (p.credits?.available) {
        recordCreditSnapshot({
          provider: "gemini",
          balance: typeof p.credits.primaryBalance === "number" ? p.credits.primaryBalance : null,
          unit: p.credits.primaryUnit || "credits",
          promptCredits: typeof p.credits.promptCredits === "number" ? p.credits.promptCredits : null,
          flowCredits: typeof p.credits.flowCredits === "number" ? p.credits.flowCredits : null,
        });
      }
    }
    providers.push(p);
  }
  return { version: 1, providers, ledger: computeCreditBurnAnalytics() };
}

function ensureUsageWorker() {
  if (usageWorker) return usageWorker;
  const w = new Worker(new URL("./usage-worker.mjs", import.meta.url));
  w.unref?.();
  w.on("message", (msg) => {
    const cb = usageWorkerWaiters.get(msg?.reqId);
    if (!cb) return;
    usageWorkerWaiters.delete(msg.reqId);
    if (msg.error) cb.reject(new Error(msg.error));
    else cb.resolve(msg);
  });
  const onStop = (err) => {
    if (usageWorker === w) usageWorker = null;
    for (const [, cb] of usageWorkerWaiters) cb.reject(err || new Error("Usage worker exited"));
    usageWorkerWaiters.clear();
  };
  w.on("error", onStop);
  w.on("exit", () => onStop(new Error("Usage worker exited")));
  usageWorker = w;
  return w;
}

function getNonBlockingDesktopConversations() {
  if (desktopConvCache.size > 0) return Array.from(desktopConvCache.values());
  const peeked = typeof readChatFeed.peek === "function" ? readChatFeed.peek("desktop:active:100") : null;
  if (peeked?.available && Array.isArray(peeked.data?.conversations)) return peeked.data.conversations;
  return [];
}

async function refreshUsageMemoAsync() {
  if (usageRefreshPromise) return usageRefreshPromise;
  usageRefreshPromise = (async () => {
    const startGen = usageDirtyGen;
    const claudeMeta = await getClaudePlanCached();
    if (!lastAntigravityPlan) {
      await buildEnrichedProviderUsage().catch(() => null);
    }
    const convs = getNonBlockingDesktopConversations();
    const now = Date.now();
    const cliEvents = acpManager.getCliUsageEvents();
    const codexRunning = Array.from(codexManager.liveByRawId.values()).filter((s) => s.running && (s.pendingPermissions?.size || 0) === 0).length;
    const claudeRunning = Array.from(claudeManager.liveByRawId.values()).filter((s) => s.running && (s.pendingPermissions?.size || 0) === 0).length;
    const geminiRunning = convs.filter((c) => {
      if (c?.annotations?.archived) return false;
      const ds = c?.telemetry?.derivedState || "";
      if (["waiting_input", "waiting_question", "waiting_permission", "stopped", "stopping", "completed", "idle"].includes(ds)) return false;
      return c?.telemetry?.isWorking === true || c?.state?.runState === "RUN_STATE_RUNNING";
    }).length + acpManager.getStatusSummary().acpActiveCount;
    const sig = `${cliEvents.length}:${geminiRunning}:${codexRunning}:${claudeRunning}:${claudeMeta.plan}:${lastAntigravityPlan}:${lastCodexPlan}`;
    if (usageMemo.data && usageMemo.sig === sig && !usageMemo.dirty && now - usageMemo.ts < 30_000) {
      return usageMemo.data;
    }
    const reqId = usageWorkerSeq++;
    const w = ensureUsageWorker();
    const res = await new Promise((resolve, reject) => {
      usageWorkerWaiters.set(reqId, { resolve, reject });
      w.postMessage({
        reqId,
        sig,
        cacheFile: USAGE_DISK_CACHE,
        brainRoot: BRAIN_ROOT,
        codexSessionsRoot: path.join(HOME_DIR, ".codex", "sessions"),
        claudeProjectsRoot: path.join(HOME_DIR, ".claude", "projects"),
        cliEvents,
        geminiRunning,
        codexRunning,
        claudeRunning,
        geminiPlan: lastAntigravityPlan,
        codexPlan: lastCodexPlan,
        claudePlan: claudeMeta.plan,
        now,
      });
    });
    const toBuf = (u) => (u ? Buffer.from(u.buffer, u.byteOffset, u.byteLength) : null);
    usageMemo = {
      ts: Date.now(),
      sig,
      data: res.data,
      encoded: { rawBuf: toBuf(res.rawBuf), gzBuf: toBuf(res.gzBuf) },
      dirty: usageDirtyGen !== startGen,
    };
    return res.data;
  })().finally(() => { usageRefreshPromise = null; });
  return usageRefreshPromise;
}

function scheduleUsageRefresh() {
  if (usageRefreshPending || usageRefreshPromise) return;
  usageRefreshPending = true;
  setImmediate(() => {
    refreshUsageMemoAsync()
      .catch(() => {})
      .finally(() => { usageRefreshPending = false; });
  });
}

function searchConversationsFullText(conversations, query) {
  const q = String(query || "").trim().toLowerCase();
  if (!q) return [];
  const hits = [];
  for (const c of conversations) {
    const title = c.annotations?.title || c.state?.summary || "";
    const proj = c.metadata?.projectId || "";
    let matchSource = "", snippet = "";

    if (title.toLowerCase().includes(q)) { matchSource = "title"; snippet = title; }
    else if (proj.toLowerCase().includes(q)) { matchSource = "project"; snippet = proj; }
    else {
      const safeId = safeConvDirName(c.id);
      const logPath = safeId ? path.join(BRAIN_ROOT, safeId, ".system_generated", "logs", "transcript.jsonl") : "";
      if (logPath && fs.existsSync(logPath)) {
        try {
          for (const line of fs.readFileSync(logPath, "utf8").split(/\r?\n/)) {
            if (!line) continue;
            let row;
            try { row = JSON.parse(line); } catch { continue; }
            const txt = row.type === "USER_INPUT"
              ? extractUserRequest(row.content || "")
              : (row.type === "PLANNER_RESPONSE" && row.content ? String(row.content) : "");
            const idx = txt ? txt.toLowerCase().indexOf(q) : -1;
            if (idx >= 0) {
              matchSource = row.type === "USER_INPUT" ? "prompt" : "reply";
              const start = Math.max(0, idx - 36);
              const end = Math.min(txt.length, idx + q.length + 84);
              snippet = (start > 0 ? "…" : "") + cleanMarkdownSnippet(txt.slice(start, end), 140) + (end < txt.length ? "…" : "");
              break;
            }
          }
        } catch {}
      }
    }
    if (matchSource) {
      hits.push({ ...c, matchSource, matchSnippet: snippet, telemetry: parseTranscriptQuick(c.id, c.state?.runState) });
    }
  }
  return hits;
}

function sendJson(res, status, data, req = null, extraHeaders = {}) {
  return sendJsonRaw(res, status, data, req, extraHeaders, etagPayloadCache);
}

const workspaceTools = createWorkspaceFileTools({
  homeDir: HOME_DIR,
  brainRoot: BRAIN_ROOT,
  scratchRoot: SCRATCH_ROOT,
  codexManager,
  claudeManager,
  acpManager,
  parseDesktopTranscriptFull: parseTranscriptFull,
  readJsonBody,
  sendJson,
});

const terminalRunner = createTerminalRunner({
  sseHub,
  resolveCwd: (rawCwd) => {
    const resolved = workspaceTools.resolveWorkspaceCwd({ cwd: rawCwd || "" });
    if (rawCwd && !workspaceTools.isPathAllowedForConv("_workspace", resolved, [], [])) {
      throw Object.assign(new Error("Workspace path not allowed for terminal"), { statusCode: 403 });
    }
    return resolved;
  },
});

const promptMacros = createPromptMacrosStore(path.join(configDir, "prompt-macros.json"));

function computeTranscriptEtag(id, payload, extraKey = "") {
  if (id.startsWith("provider:native:codex:") && (payload.isWorking || payload.activeSteps?.length)) {
    extraKey += JSON.stringify([payload.activeSteps, payload.items?.filter(t => t.isLive)]);
  }
  const conv = payload.conversation || {};
  const runState = conv?.state?.runState || payload.derivedState || "";
  const updateTime = conv?.state?.updateTime || "";
  const items = Array.isArray(payload.items) ? payload.items : [];
  const last = items.length ? items[items.length - 1] : null;
  const lastSteps = last?.activity?.steps || [];
  const lastThoughts = last?.activity?.thoughts || [];
  const lastThoughtTail = lastThoughts.length ? lastThoughts[lastThoughts.length - 1] : "";
  const stepsSig = lastSteps
    .map((s) => `${s.status || ""}:${s.output?.length || 0}:${s.logMtimeMs || 0}:${s.lastOutputLine?.length || 0}`)
    .join(",");
  const permSig = (payload.pendingPermissions || [])
    .map((p) => `${p.requestId || ""}:${p.kind || ""}`)
    .join(",");
  const activeStepSig = (payload.activeSteps || [])
    .map((s) => `${s.title || ""}:${s.status || ""}`)
    .join(",");
  const bgSig = (payload.backgroundTasks || [])
    .map((b) => `${b.taskId || ""}:${b.status || ""}:${b.logMtimeMs || 0}:${b.output?.length || 0}`)
    .join(",");
  const subSig = (payload.subagents || [])
    .map((s) => `${s.id}:${s.derivedState}:${s.stepCount}:${s.focus || ""}:${s.updateTime || ""}`)
    .join(",");
  const qVer = messageQueue.getVersion(id);
  const ann = conv?.annotations || {};
  const annSig = `${ann.title || ""}|${ann.pinned ? 1 : 0}|${ann.starred ? 1 : 0}|${ann.archived ? 1 : 0}|${ann.model || payload?.context?.activeModel || ""}|${ann.effort || ""}|${ann.approvalMode || ""}`;
  const tailKey = `${items.length}:${last?.kind || ""}:${last?.isLive ? 1 : 0}:${last?.wasStopped ? 1 : 0}:${last?.text?.length || 0}:${lastThoughts.length}:${lastThoughtTail.length}:${stepsSig}`;
  const raw = `${id}|${runState}|${updateTime}|${payload.totalSteps || 0}|${payload.derivedState || ""}|${payload.isWorking ? 1 : 0}|${payload.stoppedMidTurn ? 1 : 0}|${payload.statusLabel || ""}|${payload.statusDetail || ""}|${payload.latestFocus || ""}|${tailKey}|p:${permSig}|as:${activeStepSig}|bg:${bgSig}|fc:${payload.filesChanged?.length || 0}|m:${payload.media?.length || 0}|a:${payload.artifacts?.length || 0}|s:${subSig}|q:${qVer}|ann:${annSig}|${extraKey}`;
  return `"tr-${crypto.createHash("sha1").update(raw).digest("base64url")}"`;
}

function compactTranscriptTurns(payload) {
  if (!payload || typeof payload !== "object") return payload;
  const items = Array.isArray(payload.items) ? payload.items : [];
  const tailKeepStart = Math.max(0, items.length - 4);
  const clipStr = (v, n) => {
    if (!v) return "";
    const s = String(v);
    return s.length > n ? s.slice(0, n) + "\n…(truncated)" : s;
  };
  const compactItems = items.map((it, idx) => {
    const inTail = idx >= tailKeepStart;
    const fc = Array.isArray(it.filesChanged)
      ? it.filesChanged.slice(0, inTail ? 32 : 16).map((f) => ({ ...f, diff: clipStr(f.diff, inTail ? 12000 : 4000) }))
      : it.filesChanged;
    const act = it.activity
      ? {
          ...it.activity,
          thoughts: Array.isArray(it.activity.thoughts)
            ? it.activity.thoughts.slice(-24).map((t) => clipStr(t, inTail ? 16000 : 8000))
            : [],
          events: Array.isArray(it.activity.events)
            ? it.activity.events.map((ev) => (ev?.type === "thought" && ev.text
                ? { ...ev, text: clipStr(ev.text, inTail ? 16000 : 8000) }
                : ev))
            : [],
          steps: Array.isArray(it.activity.steps)
            ? it.activity.steps.map((s) => {
                const liveStep = inTail && (s.status === "RUNNING" || s.status === "DAEMON" || s.status === "WAITING");
                const argsLimit = liveStep ? 8192 : (inTail ? 6144 : 4096);
                const outLimit = liveStep ? 12288 : (inTail ? 8192 : 4096);
                const diffLimit = liveStep ? 16384 : (inTail ? 10000 : 4096);
                const rawArgs = s.args ? String(s.args) : "";
                const rawOut = s.output ? String(s.output) : "";
                const rawDiff = s.diffSnippet ? String(s.diffSnippet) : "";
                const { _fullArgs, _fullOutput, _startedMs, ...cleanStep } = s;
                return {
                  ...cleanStep,
                  args: clipStr(rawArgs, argsLimit),
                  output: clipStr(rawOut, outLimit),
                  diffSnippet: clipStr(rawDiff, diffLimit),
                  argsTruncated: Boolean(s.argsTruncated || rawArgs.length > argsLimit),
                  outputTruncated: Boolean(s.outputTruncated || rawOut.length > outLimit || rawDiff.length > diffLimit),
                };
              })
            : [],
        }
      : it.activity;
    const clippedText = typeof it.text === "string" && it.text.length > (inTail ? 65536 : 24000)
      ? it.text.slice(0, inTail ? 65536 : 24000) + "\n…(truncated)"
      : it.text;
    return { ...it, text: clippedText, filesChanged: fc, activity: act };
  });
  let bg = payload.backgroundTasks;
  if (Array.isArray(bg) && bg.length > 0) {
    const activeBg = bg.filter((b) => b && (b.status === "RUNNING" || b.status === "DAEMON"));
    const recentBg = bg.slice(-30);
    const mergedBg = [];
    const seenBg = new Set();
    for (const b of [...activeBg, ...recentBg]) {
      const k = b?.taskId || mergedBg.length;
      if (!seenBg.has(k)) {
        seenBg.add(k);
        mergedBg.push({ ...b, output: b?.output ? String(b.output).slice(0, 4096) : "" });
      }
      if (mergedBg.length >= 30) break;
    }
    bg = mergedBg;
  }
  const filesChanged = Array.isArray(payload.filesChanged)
    ? payload.filesChanged.slice(0, 48).map((f, idx) => ({
        ...f,
        diff: idx < 24 ? clipStr(f.diff, 8192) : "",
      }))
    : payload.filesChanged;
  const media = Array.isArray(payload.media) && payload.media.length > 48
    ? payload.media.slice(-48)
    : payload.media;
  const links = Array.isArray(payload.links) && payload.links.length > 40
    ? payload.links.slice(-40)
    : payload.links;
  const artifacts = Array.isArray(payload.artifacts) && payload.artifacts.length > 48
    ? payload.artifacts.slice(0, 48)
    : payload.artifacts;
  return { ...payload, items: compactItems, backgroundTasks: bg, filesChanged, media, links, artifacts };
}

function sendTranscriptResp(res, req, id, payload, { cacheKey = "", allowEtag = true, compact = false, onCache = null } = {}) {
  const etag = allowEtag ? computeTranscriptEtag(id, payload, cacheKey) : "";
  if (allowEtag && req.headers["if-none-match"] === etag) return sendNotModified(res, etag);
  if (etag && etagPayloadCache.has(etag)) {
    const cached = etagPayloadCache.get(etag);
    if (onCache) onCache(etag, cached);
    return sendEncodedJson(res, 200, cached, req, { ETag: etag });
  }
  const finalPayload = compact ? compactTranscriptTurns(payload) : payload;
  const encoded = { rawBuf: Buffer.from(JSON.stringify(finalPayload), "utf8"), gzBuf: null };
  if (etag) {
    etagPayloadCache.set(etag, encoded);
    if (onCache) onCache(etag, encoded);
  }
  return sendEncodedJson(res, 200, encoded, req, etag ? { ETag: etag } : {});
}

const providerRegistry = createProviderRegistry({
  codexManager,
  claudeManager,
  acpManager,
  nativeProviderHistory,
  providerAnnotations,
  providerSettings,
  messageQueue,
  ensureConfiguredManager,
  workspaceTools,
  desktopConvCache,
  desktopFeedPreviews,
  pendingDesktopSends,
  localGeminiHistory,
  idleGemHttpCache,
  quickCache,
  transcriptCache,
  logParseCache,
  readChatFeed,
  feedCoordinator,
  sseHub,
  brainRoot: BRAIN_ROOT,
  scratchRoot: SCRATCH_ROOT,
  homeDir: HOME_DIR,
  callConversationService,
  runAgentApi,
  sendDesktopUser: async ({ conversationId, prompt, sentAtMs }) => {
    const receipt = await sendDesktopUserRelay({ token: config.token, conversationId, prompt });
    await confirmDesktopUserTurn({ brainRoot: BRAIN_ROOT, conversationId, prompt, sentAtMs });
    return { ...receipt, delivered: true };
  },
  resolveGeminiPermission,
  parseTranscriptQuick,
  parseTranscriptFull,
  readFullStepDetail,
  normalizeDesktopConversation,
  createNormalizedGeminiConversation,
  invalidateIdleGemCache,
  sendTranscriptResp,
  sendNotModified,
  sendEncodedJson,
  sendJson,
  lruSet,
  safeStatSig,
});

// --- Route Handlers ---

async function handleListConversations(req, res, url) {
  const includeArchived = url.searchParams.get("includeArchived") === "true";
  const pageSize = Math.min(100, Math.max(1, Number(url.searchParams.get("pageSize") || 25)));
  const view = includeArchived ? "archive" : "active";
  const reads = [[
    "Antigravity", readChatFeed(`desktop:${view}:${pageSize}`, () =>
      callConversationService("ListConversations", { pageSize, includeArchived }, AbortSignal.timeout(30000))),
  ]];
  if (codexManager.isConfigured() || claudeManager.isConfigured()) {
    if (codexManager.isConfigured()) {
      reads.push(["Codex", readChatFeed(`codex:${view}`, async () => {
        const active = await codexManager.listThreads({ limit: 35, archived: false });
        const arch = includeArchived ? await codexManager.listThreads({ limit: 25, archived: true }).catch(() => ({ rows: [] })) : { rows: [] };
        return { rows: [...active.rows, ...arch.rows], nextCursors: { codex: active.nextCursor || "" } };
      })]);
    }
    if (claudeManager.isConfigured()) {
      reads.push(["Claude Code", readChatFeed(`claude:${view}`, async () => {
        const active = await claudeManager.listSessions({ limit: 45, archived: false });
        const arch = includeArchived ? await claudeManager.listSessions({ limit: 25, archived: true }).catch(() => ({ rows: [] })) : { rows: [] };
        return { rows: [...active.rows, ...arch.rows], nextCursors: { claude: active.nextCursor || "" } };
      })]);
    }
    if (Array.isArray(config.providerHistory?.transcripts) && config.providerHistory.transcripts.length > 0) {
      reads.push(["Local history", readChatFeed("legacy", () => providerHistory.list())]);
    }
  } else {
    reads.push(["Local history", readChatFeed(`native:${view}`, async () => {
      const merged = await nativeProviderHistory.mergedFirstPage(providerHistory);
      if (!includeArchived || !nativeCodex) return merged;
      const archived = await nativeProviderHistory.list("codex", { archived: true }).catch(() => null);
      if (!archived) return merged;
      return {
        rows: [...merged.rows, ...archived.rows],
        nextCursors: { ...merged.nextCursors, codex: archived.nextCursor || "" },
        errors: [...merged.errors, ...(archived.warning ? [archived.warning] : [])],
      };
    })]);
  }

  const [desktop, ...providers] = await Promise.all(reads.map(async ([label, read]) => ({ label, ...await read })));
  const errors = [...nativeSetupErrors];
  const nextCursors = { codex: "", claude: "" };
  const nativeRows = [];
  for (const result of [desktop, ...providers]) {
    if (result.delayed) errors.push(`${result.label} is still syncing`);
    else if (!result.available) errors.push(result.label + " history unavailable");
  }
  for (const result of providers) {
    if (!result.available) continue;
    nativeRows.push(...(result.data.rows || []));
    errors.push(...(result.data.errors || []));
    Object.assign(nextCursors, result.data.nextCursors);
  }
  const data = desktop.available ? desktop.data : {};
  const localDesktopRows = (!desktop.available || desktop.delayed) && !includeArchived ? localGeminiHistory.list().slice(0, pageSize) : [];
  if (localDesktopRows.length) errors.push("Gemini: showing locally stored history while live sync is unavailable");

  const convs = Array.isArray(data.conversations) ? data.conversations : [];
  scheduleDesktopFeedPreviews(convs);
  const enrichOpts = {
    parseQuick: parseTranscriptQuick,
    deriveStatusMetadata,
    quickCache,
    desktopFeedPreviews,
    providerAnnotations,
    extraConvIds: feedCoordinator.recentlyTouchedIds,
  };
  const enriched = enrichDesktopConversations(convs, enrichOpts).map((c) => {
    let norm = normalizeDesktopConversation(c);
    const pending = norm.id ? pendingDesktopSends.get(norm.id) : null;
    if (pending) {
      if (Date.now() - pending.sentAtMs > 45_000) {
        pendingDesktopSends.delete(norm.id);
      } else {
        norm = normalizeDesktopConversation(norm, {
          runState: "RUN_STATE_RUNNING",
          updateTime: new Date(pending.sentAtMs).toISOString(),
          telemetry: {
            derivedState: "running",
            statusLabel: "Working",
            currentFocus: "Sending to Antigravity…",
            isWorking: true,
            activeSinceMs: pending.sentAtMs,
          },
        });
      }
    }
    if (norm.id) lruSet(desktopConvCache, norm.id, norm, 250);
    return norm;
  });
  const acpItems = acpManager.listConversationsAsBridgeItems(includeArchived).map((item) => ({
    ...item, provider: "gemini", providerLabel: "Gemini ACP",
  }));
  const existingDesktopIds = new Set([...acpItems, ...enriched].map((c) => c.id));
  const localCandidates = localDesktopRows.filter((c) => !existingDesktopIds.has(c.id));
  scheduleDesktopFeedPreviews(localCandidates);
  const localWithPreview = enrichDesktopConversations(localCandidates, enrichOpts)
    .map((c) => {
      const norm = normalizeDesktopConversation(c, { providerLabel: c.providerLabel || "Gemini (local history)" });
      if (norm.id) lruSet(desktopConvCache, norm.id, norm, 250);
      return norm;
    });
  const liveRun = [...acpItems, ...enriched, ...localWithPreview, ...nativeRows]
    .filter((c) => !c?.annotations?.archived && (c?.telemetry?.derivedState === "running" || c?.telemetry?.isWorking === true)).length;
  if (!usageMemo.data || liveRun !== usageMemo.data.runningCount) {
    usageDirtyGen++;
    usageMemo.dirty = true;
  }

  const allConvs = linkOrchestratedConversations(
    [...acpItems, ...enriched, ...localWithPreview, ...nativeRows],
    providerAnnotations,
  ).map((c) => {
    const qCount = messageQueue.getQueue(c.id).items.length;
    return qCount > 0 ? { ...c, queuedCount: qCount } : c;
  });
  const payload = {
    conversations: allConvs,
    feedStatus: [desktop, ...providers].some((r) => r.delayed || !r.available) ? "partial" : "ready",
    providerHistoryErrors: errors,
    providerHistoryNextCursors: nextCursors,
    nextPageToken: data.nextPageToken || "",
  };
  const rawBuf = Buffer.from(JSON.stringify(payload), "utf8");
  const listEtag = `"list-${crypto.createHash("sha256").update(rawBuf).digest("base64url")}"`;
  if (req.headers["if-none-match"] === listEtag) return sendNotModified(res, listEtag);
  let cached = etagPayloadCache.get(listEtag);
  if (!cached) {
    cached = { rawBuf, gzBuf: null };
    etagPayloadCache.set(listEtag, cached);
  }
  return sendEncodedJson(res, 200, cached, req, { ETag: listEtag });
}

async function handleCreateConversation(req, res, parsedBody = null) {
  const body = parsedBody ?? await readJsonBody(req);
  const promptText = String(body.prompt || "").trim();
  const split = splitAttachmentInputs(body.attachments);
  if (!promptText && !split.allPaths.length) return sendJson(res, 400, { error: "prompt is required" });

  const resolvedCwd = workspaceTools.resolveWorkspaceCwd(body);
  const rawProv = String(body.provider || "").trim().toLowerCase();
  const gemDefaults = providerSettings.getProvider("gemini");
  const explicitMode = String(body.mode || "").trim().toLowerCase();
  const targetProvider = rawProv === "claude-code" || rawProv === "claude"
    ? "claude"
    : (rawProv === "codex"
      ? "codex"
      : (explicitMode === "acp" ? "acp"
        : (explicitMode === "desktop" ? "gemini"
          : (gemDefaults.engine === "acp" && acpManager.isInstalled() ? "acp" : "gemini"))));
  const settingsKey = targetProvider === "acp" ? "gemini" : targetProvider;
  const provDefaults = providerSettings.getProvider(settingsKey);
  const resolvedModel = String(body.model || provDefaults.model || "").trim();
  const resolvedEffort = String(body.effort || body.reasoningEffort || provDefaults.effort || "").trim();
  const resolvedApproval = normalizeApprovalMode(body.approvalMode, "") || provDefaults.approvalMode || "ask";
  const parentConversationId = String(body.parentConversationId || "").trim();
  const spawnedBy = String(body.spawnedBy || (parentConversationId ? "orchestrator" : "")).trim();

  if (targetProvider === "codex" || targetProvider === "claude") {
    ensureConfiguredManager(targetProvider);
    const mgr = targetProvider === "codex" ? codexManager : claudeManager;
    const isCodex = targetProvider === "codex";
    const fullText = promptText + formatAttachmentsPrompt(isCodex ? split.codexPromptFiles : split.claudePromptFiles);
    const opts = {
      cwd: resolvedCwd,
      title: body.title,
      model: resolvedModel,
      reasoningEffort: resolvedEffort,
      approvalMode: resolvedApproval,
      prompt: fullText,
      images: isCodex ? split.codexImages : split.claudeImages,
    };
    const created = await mgr.createSession(opts);
    const createdId = created?.conversationId || created?.conversation?.id || "";
    if (createdId && parentConversationId) {
      providerAnnotations.update(createdId, { parentConversationId, spawnedBy });
      if (created?.conversation) {
        created.conversation.metadata = { ...(created.conversation.metadata || {}), parentConversationId, spawnedBy };
      }
    }
    readChatFeed.invalidate();
    sseHub.emit("conversations_dirty", { convId: createdId });
    return sendJson(res, 200, created);
  }

  const fullPrompt = promptText + formatAttachmentsPrompt(body.attachments);
  if (targetProvider === "acp") {
    const acpRes = await acpManager.createSession({
      cwd: resolvedCwd,
      title: body.title,
      prompt: fullPrompt,
      model: resolvedModel || "orchestrator",
      effort: resolvedEffort,
      approvalMode: resolvedApproval,
      parentConversationId,
      spawnedBy,
    });
    readChatFeed.invalidate();
    sseHub.emit("conversations_dirty", { convId: acpRes?.conversationId || acpRes?.conversation?.id || "" });
    return sendJson(res, 200, acpRes);
  }

  const payload = { model: resolvedModel || "gemini-4-neon-high", prompt: [{ text: fullPrompt }] };
  if (body.title && String(body.title).trim()) payload.title = String(body.title).trim();
  if (body.projectId && String(body.projectId).trim()) payload.projectId = String(body.projectId).trim();
  else if (body.cwd && path.dirname(resolvedCwd).toLowerCase() === path.resolve(SCRATCH_ROOT).toLowerCase()) {
    payload.projectId = path.basename(resolvedCwd);
  }
  if (Array.isArray(body.tags) && body.tags.length) payload.tags = body.tags;
  const { data, newConvId, normConv } = await createNormalizedGeminiConversation(payload, promptText);
  if (newConvId && (resolvedEffort || resolvedApproval || parentConversationId)) {
    providerAnnotations.update(newConvId, {
      ...(resolvedModel ? { model: resolvedModel } : {}),
      ...(resolvedEffort ? { effort: resolvedEffort } : {}),
      ...(resolvedApproval ? { approvalMode: resolvedApproval } : {}),
      ...(parentConversationId ? { parentConversationId, spawnedBy } : {}),
    });
    if (parentConversationId && normConv) {
      normConv.metadata = { ...(normConv.metadata || {}), parentConversationId, spawnedBy };
    }
  }
  return sendJson(res, 200, { ...data, ...(newConvId ? { conversationId: newConvId, conversation: normConv } : {}) });
}

async function handleForkFollowup(req, res, id, parsedBody = null) {
  const body = parsedBody ?? await readJsonBody(req);
  return sendJson(res, 200, await providerRegistry.forConversation(id).forkFollowup(id, body));
}

async function handleHandoff(req, res, id, parsedBody = null) {
  const body = parsedBody ?? await readJsonBody(req);
  const targetProvider = String(body.targetProvider || "").trim().toLowerCase();
  const targetModel = String(body.targetModel || "").trim();
  const targetEngine = String(body.targetEngine || "desktop").trim().toLowerCase();
  const userPrompt = String(body.prompt || "").trim();
  if (!targetProvider) return sendJson(res, 400, { error: "targetProvider is required" });

  const sourceAdapter = providerRegistry.forConversation(id);
  const src = await sourceAdapter.getHandoffSource(id).catch((e) => {
    warnOnError("handoff:source", e);
    return null;
  });
  const sourceTitle = src?.title || id;
  const sourceModel = src?.model || "";
  const sourceTranscript = src?.transcript || null;
  const sourceProjectId = src?.projectId || "";
  const cwd = await providerRegistry.resolveHandoffCwd(id, body.cwd);

  const handoffText = buildHandoffPrompt({
    sourceTitle,
    sourceProvider: sourceAdapter.label,
    sourceModel,
    cwd,
    transcript: sourceTranscript,
    userPrompt,
  });
  const targetSuffix = targetProvider === "codex"
    ? "Codex"
    : (targetProvider === "claude" ? "Claude" : (targetProvider === "acp" || targetEngine === "acp" ? "ACP" : "Gemini"));
  const newTitle = `${cleanTitle(sourceTitle, "Session")} · ${targetSuffix}`.slice(0, 72);

  if (targetProvider === "codex" || targetProvider === "claude") {
    ensureConfiguredManager(targetProvider);
    const mgr = targetProvider === "codex" ? codexManager : claudeManager;
    const resolvedEff = String(body.effort || providerSettings.resolveEffort(targetProvider) || "").trim();
    const resolvedAppr = normalizeApprovalMode(body.approvalMode, "") || providerSettings.resolveApprovalMode(targetProvider) || "ask";
    const opts = { cwd, model: targetModel, reasoningEffort: resolvedEff, approvalMode: resolvedAppr, prompt: handoffText, title: newTitle };
    const created = await mgr.createSession(opts);
    if (created?.conversationId) {
      providerAnnotations.update(created.conversationId, { parentConversationId: id, spawnedBy: "handoff" });
      if (created?.conversation) {
        created.conversation.metadata = { ...(created.conversation.metadata || {}), parentConversationId: id, spawnedBy: "handoff" };
      }
    }
    readChatFeed.invalidate(targetProvider === "codex" ? "codex:" : "claude:");
    sseHub.emit("conversations_dirty", { convId: created.conversationId });
    return sendJson(res, 200, { ok: true, targetProvider, ...created });
  }
  if (targetProvider === "acp" || (targetProvider === "gemini" && targetEngine === "acp")) {
    if (!acpManager.isInstalled()) return sendJson(res, 405, { error: "Official agy CLI not installed." });
    const acpModel = targetModel || sourceModel || "gemini-4-neon-high";
    const resolvedEff = String(body.effort || providerSettings.resolveEffort("gemini") || "").trim();
    const resolvedAppr = normalizeApprovalMode(body.approvalMode, "") || providerSettings.resolveApprovalMode("gemini") || "ask";
    const created = await acpManager.createSession({
      cwd, model: acpModel, effort: resolvedEff, approvalMode: resolvedAppr, prompt: handoffText, title: newTitle,
      parentConversationId: id, spawnedBy: "handoff",
    });
    sseHub.emit("conversations_dirty", { convId: created.conversationId });
    return sendJson(res, 200, { ok: true, targetProvider: "acp", ...created });
  }

  const createPayload = { title: newTitle, model: targetModel || "gemini-4-neon-high", tags: ["mobile-handoff"], prompt: [{ text: handoffText }] };
  const proj = sourceProjectId || (cwd ? path.basename(cwd) : "");
  if (proj && proj !== "outside-of-project") createPayload.projectId = proj;
  const { data, newConvId, normConv } = await createNormalizedGeminiConversation(createPayload, handoffText);
  if (newConvId) {
    providerAnnotations.update(newConvId, { parentConversationId: id, spawnedBy: "handoff" });
    if (normConv) normConv.metadata = { ...(normConv.metadata || {}), parentConversationId: id, spawnedBy: "handoff" };
  }
  return sendJson(res, 200, {
    ...data, ok: true, targetProvider: "gemini", conversationId: newConvId,
    ...(newConvId ? { conversation: normConv } : {}),
  });
}

// --- Typed Modular HTTP Server (compiled from src/routes/* + src/http/* + src/protocol/*) ---

const { server } = createBridgeHttpServer({
  config,
  brainRoot: BRAIN_ROOT,
  scratchRoot: SCRATCH_ROOT,
  bridgeStartedAt: BRIDGE_STARTED_AT,
  hostBootTime: HOST_BOOT_TIME,
  bridgeSessionMode: BRIDGE_SESSION_MODE,
  getLiveLsEnv,
  isLsReachable: () => lsReachable,
  rediscoverLiveLsEnv,
  sseHub,
  providerRegistry,
  codexManager,
  claudeManager,
  acpManager,
  providerHistory,
  nativeProviderHistory,
  providerSettings,
  providerModels,
  messageQueue,
  workspaceTools,
  terminalRunner,
  promptMacros,
  feedCoordinator,
  quickCache,
  getUsageMemo: () => usageMemo,
  markUsageDirty: () => { usageMemo.dirty = true; },
  refreshUsageMemoAsync,
  scheduleUsageRefresh,
  buildEnrichedProviderUsage,
  claimAntigravityBankedReset,
  isLsConnectionError,
  executeGitAction,
  inspectGitRepos,
  parseTaskLogTail,
  safeConvDirName,
  isNativeClaudeId,
  isStaticSnapshotProviderId,
  detectListeningDevPorts,
  extractPortsFromText,
  parseValidDevPort,
  proxyLocalDevRequest,
  callConversationService,
  searchConversationsFullText,
  dispatchMessageToConversation,
  scheduleQueueDrain,
  invalidateIdleGemCache,
  handleListConversations,
  handleCreateConversation,
  handleForkFollowup,
  handleHandoff,
  warnOnError,
});
server.on("error", (err) => {
  console.error(`[${new Date().toISOString()}] [bridge server error] ${err?.code || ""} ${err?.message || err}`);
  process.exit(1);
});
let shuttingDown = false;
let lsEnvWatcher = null;
let daemonWatcher = null;
let lsDiscoveryInterval = null;
function gracefulShutdown(signal) {
  if (shuttingDown) return;
  shuttingDown = true;
  console.log(`[${new Date().toISOString()}] [bridge] Received ${signal}, shutting down...`);
  try { lsEnvWatcher?.close?.(); } catch {}
  try { daemonWatcher?.close?.(); } catch {}
  for (const w of dirWatchers) { try { w?.close?.(); } catch {} }
  try { if (lsDiscoveryInterval) clearInterval(lsDiscoveryInterval); } catch {}
  try { clearInterval(queueWatcherTimer); } catch {}
  try { clearInterval(codexExternalProgressTimer); } catch {}
  for (const t of queueDrainTimers.values()) clearTimeout(t);
  queueDrainTimers.clear();
  try { terminalRunner?.closeAll?.(); } catch {}
  try { sseHub?.close?.(); } catch {}
  try { codexManager?.stopClient?.(); } catch {}
  try { claudeManager?.closeAll?.(); } catch {}
  try { acpManager?.saveNow?.(); } catch {}
  try { server.close(() => process.exit(0)); } catch { process.exit(0); }
  setTimeout(() => process.exit(0), 3000).unref?.();
}
process.on("SIGTERM", () => gracefulShutdown("SIGTERM"));
process.on("SIGINT", () => gracefulShutdown("SIGINT"));
process.on("unhandledRejection", (reason) => {
  console.error(`[${new Date().toISOString()}] [bridge unhandledRejection]`, reason && reason.stack ? reason.stack : reason);
});
process.on("uncaughtException", (err) => {
  console.error(`[${new Date().toISOString()}] [bridge uncaughtException]`, err && err.stack ? err.stack : err);
});

server.listen(config.port, "0.0.0.0", () => {
  console.log(`[${new Date().toISOString()}] Antigravity Native Bridge listening on http://0.0.0.0:${config.port} (mode=${BRIDGE_SESSION_MODE}, pid=${process.pid})`);
  const tsDisplay = config.tailscaleUrl
    ? config.tailscaleUrl
    : (config.tailscaleHost ? `http://${config.tailscaleHost}:${config.port}` : "unconfigured");
  console.log(`LAN: http://${config.lanHost}:${config.port} | Tailscale: ${tsDisplay}`);
  console.log(`LS connected: ${Boolean(lsEnv.lsAddress && lsEnv.csrfToken)}`);
  try {
    let lsWatchTimer = null;
    lsEnvWatcher = fs.watch(configDir, (_ev, filename) => {
      if (filename && String(filename) !== "ls-env.json") return;
      clearTimeout(lsWatchTimer);
      lsWatchTimer = setTimeout(() => {
        const diskMtime = safeStatMtime(LS_ENV_PATH);
        if (diskMtime >= 0 && diskMtime === lsEnv.mtimeMs) return;
        const prevAddr = lsEnv.lsAddress;
        const prevTok = lsEnv.csrfToken;
        const next = getLiveLsEnv(true);
        if (next.lsAddress && next.csrfToken && (next.lsAddress !== prevAddr || next.csrfToken !== prevTok)) {
          console.log(`[bridge] Reloaded LS credentials from ls-env.json (${next.lsAddress})`);
          rediscoverLiveLsEnv({ reason: "ls_env_watch", force: true }).catch(() => {});
        }
      }, 100);
      lsWatchTimer.unref?.();
    });
    lsEnvWatcher.unref?.();
  } catch {}

  function attachDaemonWatcher() {
    if (daemonWatcher || !fs.existsSync(DAEMON_DIR)) return;
    try {
      let daemonWatchTimer = null;
      let daemonRetryTimer = null;
      daemonWatcher = fs.watch(DAEMON_DIR, (_ev, filename) => {
        if (filename && !String(filename).toLowerCase().endsWith(".json")) return;
        clearTimeout(daemonWatchTimer);
        clearTimeout(daemonRetryTimer);
        daemonWatchTimer = setTimeout(async () => {
          const res = await rediscoverLiveLsEnv({ reason: "daemon_watch", force: true }).catch(() => null);
          if (!res?.reachable && !shuttingDown) {
            daemonRetryTimer = setTimeout(() => {
              rediscoverLiveLsEnv({ reason: "daemon_watch_retry", force: true }).catch(() => {});
            }, 1500);
            daemonRetryTimer.unref?.();
          }
        }, 250);
        daemonWatchTimer.unref?.();
      });
      daemonWatcher.on?.("error", () => {
        try { daemonWatcher?.close?.(); } catch {}
        daemonWatcher = null;
      });
      daemonWatcher.unref?.();
    } catch {
      daemonWatcher = null;
    }
  }
  attachDaemonWatcher();

  lsDiscoveryInterval = setInterval(() => {
    if (!daemonWatcher && fs.existsSync(DAEMON_DIR)) {
      attachDaemonWatcher();
    }
    const dirMtime = safeStatMtime(DAEMON_DIR);
    const pidDead = Boolean(lsEnv.pid > 0 && !isPidAlive(lsEnv.pid));
    if (!lsReachable || pidDead || (dirMtime >= 0 && dirMtime !== lsEnv.daemonMtimeMs)) {
      rediscoverLiveLsEnv({ reason: pidDead ? "pid_exited" : "periodic" }).catch(() => {});
    }
  }, 15_000);
  lsDiscoveryInterval.unref?.();

  if (process.env.CYBR_BRIDGE_DISABLE_WARMUP !== "1") {
    setTimeout(async () => {
      await rediscoverLiveLsEnv({ reason: "startup", force: true }).catch(() => null);
      readChatFeed("desktop:active:100", () => callConversationService("ListConversations", { pageSize: 100, includeArchived: false }, AbortSignal.timeout(30000))).catch(() => {});
      if (codexManager.isConfigured()) {
        readChatFeed("codex:active", async () => {
          const active = await codexManager.listThreads({ limit: 35, archived: false });
          return { rows: active.rows, nextCursors: { codex: active.nextCursor || "" } };
        }).catch(() => {});
      }
      if (claudeManager.isConfigured()) {
        readChatFeed("claude:active", async () => {
          const active = await claudeManager.listSessions({ limit: 45, archived: false });
          return { rows: active.rows, nextCursors: { claude: active.nextCursor || "" } };
        }).catch(() => {});
      }
      setTimeout(() => {
        providerModels().catch(() => {});
        refreshUsageMemoAsync().catch(() => {});
      }, 300).unref?.();
    }, 150).unref?.();
  }
});

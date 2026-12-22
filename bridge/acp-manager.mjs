import { spawn, execFile } from "node:child_process";
import fs from "node:fs";
import fsp from "node:fs/promises";
import path from "node:path";
import os from "node:os";
import { StringDecoder } from "node:string_decoder";
import { normalizeApprovalMode } from "./provider-settings.mjs";
import { estimateTokenCostUsd, recordTurnCost } from "./credit-ledger.mjs";
import { buildTurnOutcomeEvent, countLines, stringifyCompact as sharedStringifyCompact } from "./shared-utils.mjs";
import { cleanCommandPreview, detectCliAgentDelegation, extractExitCode, extractLastMeaningfulLine, extractSpawnedSessionIds } from "./agent-command-classify.mjs";

function approvalToAcpMode(mode) {
  const m = normalizeApprovalMode(mode, "ask");
  if (m === "yolo" || m === "auto") return "auto";
  if (m === "plan") return "plan";
  return "default";
}

function normalizeAcpEffort(raw) {
  const e = String(raw || "").trim().toLowerCase();
  if (e === "max") return "xhigh";
  if (e === "low" || e === "medium" || e === "high" || e === "xhigh") return e;
  return "";
}

const HOME = os.homedir();
const DEFAULT_ACP_STORE_FILE = path.join(HOME, ".cybr-remote", "acp-sessions.json");

function resolveAgyBinary() {
  const candidates = [
    process.env.AGY_BIN || "",
    path.join(process.env.LOCALAPPDATA || path.join(HOME, "AppData", "Local"), "agy", "bin", "agy.exe"),
    path.join(HOME, ".local", "bin", "agy"),
  ].filter(Boolean);
  for (const c of candidates) {
    try {
      if (fs.existsSync(c)) return c;
    } catch {}
  }
  return process.platform === "win32" ? "agy.exe" : "agy";
}

function mapAcpKind(rawKind, title = "") {
  const k = String(rawKind || "").toLowerCase();
  const t = String(title || "").toLowerCase();
  if (t.includes("browser") || k === "fetch") return "browser";
  if (t.includes("subagent") || t.includes("swarm") || t.includes("send_message") || t.includes("invoke_subagent") || k === "agent" || k === "subagent") return "subagent";
  if (t.includes("workflow")) return "workflow";
  if (k === "read") return "read";
  if (k === "edit" || k === "delete" || k === "move") return "edit";
  if (k === "search") return "search";
  if (k === "execute") return "command";
  if (k === "think") return "tool";
  return "tool";
}

function mapAcpStepStatus(rawStatus) {
  const s = String(rawStatus || "").toLowerCase();
  if (s === "completed") return "DONE";
  if (s === "failed") return "ERROR";
  if (s === "cancelled" || s === "canceled") return "STOPPED";
  if (s === "waiting" || s === "pending") return "WAITING";
  return "RUNNING";
}

function formatAcpStepLabel(kind, status, title) {
  if (kind === "browser") return status === "DONE" ? "Used browser" : "Using browser";
  if (kind === "subagent") return status === "DONE" ? "Subagent" : (status === "RUNNING" ? "Running subagent" : "Subagent");
  if (kind === "workflow") return status === "DONE" ? "Workflow" : "Running workflow";
  if (kind === "read") return "Read";
  if (kind === "edit") return "Edited";
  if (kind === "search") return "Searched";
  if (kind === "command") return status === "RUNNING" ? "Running command" : (status === "ERROR" ? "Command failed" : "Ran");
  return title ? String(title).slice(0, 32) : "Step";
}

const stringifyCompact = (obj, maxLen = 3500) => sharedStringifyCompact(obj, maxLen, "\n…(truncated)");

export class AcpManager {
  #saveTimer = null;
  #saveSeq = 0;
  #asyncSaveChain = Promise.resolve();
  #loadingPromises = new Map();
  #discoverPromise = null;

  constructor({ onEvent = null, agyPath = "", storePath = DEFAULT_ACP_STORE_FILE } = {}) {
    this.onEvent = onEvent;
    this.agyPath = agyPath || resolveAgyBinary();
    this.storePath = storePath ? String(storePath) : "";
    this.child = null;
    this.buffer = "";
    this.nextRpcId = 1;
    this.pendingRpc = new Map();
    this.initialized = false;
    this.initPromise = null;
    this.lastError = "";
    this.sessions = new Map(); // convId ("acp:<sid>") -> SessionRecord
    this.byRawSid = new Map(); // rawSid -> convId
    this.lastListEmitMs = 0;
    this.cliUsageEvents = [];
    this.availableModels = [];
    this.modelsFetchedAt = 0;
    this.#loadStore();
  }

  #sanitizePersistedItems(items) {
    if (!Array.isArray(items)) return [];
    const clipField = (v, n) => {
      const s = typeof v === "string" ? v : "";
      return s.length > n ? `${s.slice(0, n)}\n…(truncated)` : s;
    };
    return items.slice(-120).filter((it) => {
      if (!it || typeof it !== "object") return false;
      // Drop empty ghost assistant bubbles created by older versions on unhandled updates.
      if (it.kind === "assistant" && !String(it.text || "").trim()
          && !(it.activity?.steps?.length) && !(it.activity?.thoughts?.length)
          && !(it.filesChanged?.length) && !(it.media?.length) && !(it.artifacts?.length)) {
        return false;
      }
      return true;
    }).map((it, idx) => ({
      stepIndex: typeof it.stepIndex === "number" ? it.stepIndex : idx,
      kind: it.kind === "user" ? "user" : "assistant",
      timestamp: it.timestamp || new Date().toISOString(),
      model: String(it.model || ""),
      text: clipField(it.text || "", 65536),
      isLive: false,
      wasStopped: Boolean(it.wasStopped),
      ...(it.turnUsage ? { turnUsage: it.turnUsage } : {}),
      activity: it.activity ? {
        durationSec: Number(it.activity.durationSec || 0),
        exploredCount: Number(it.activity.exploredCount || 0),
        thoughts: Array.isArray(it.activity.thoughts)
          ? it.activity.thoughts.slice(-24).map((t) => clipField(t, 4096))
          : [],
        steps: Array.isArray(it.activity.steps)
          ? it.activity.steps.slice(-120).map((s) => {
              const { _fullArgs, _fullOutput, _startedMs, ...rest } = s || {};
              return {
                ...rest,
                args: clipField(rest.args || "", 3072),
                output: clipField(rest.output || "", 4096),
                diffSnippet: clipField(rest.diffSnippet || "", 4096),
                status: rest.status === "RUNNING" || rest.status === "WAITING" ? "STOPPED" : rest.status,
              };
            })
          : [],
        events: Array.isArray(it.activity.events)
          ? it.activity.events.slice(-160).map((ev) => (ev?.type === "thought" && ev.text
              ? { ...ev, text: clipField(ev.text, 4096) }
              : ev))
          : [],
      } : null,
      filesChanged: Array.isArray(it.filesChanged) ? it.filesChanged.slice(0, 64) : [],
      artifacts: Array.isArray(it.artifacts) ? it.artifacts.slice(0, 48) : [],
      media: Array.isArray(it.media) ? it.media.slice(0, 48) : [],
    }));
  }

  #loadStore() {
    if (!this.storePath) return;
    try {
      if (!fs.existsSync(this.storePath)) return;
      const parsed = JSON.parse(fs.readFileSync(this.storePath, "utf8"));
      const list = Array.isArray(parsed?.sessions) ? parsed.sessions : [];
      for (const raw of list) {
        if (!raw || !raw.rawSid) continue;
        const rawSid = String(raw.rawSid);
        const id = String(raw.id || `acp:${rawSid}`);
        const wasRunning = raw.runState === "RUN_STATE_RUNNING" || raw.runState === "RUN_STATE_CANCELLING";
        const items = this.#sanitizePersistedItems(raw.items);
        const sess = {
          id,
          rawSid,
          source: "acp",
          cwd: String(raw.cwd || path.join(HOME, ".gemini", "antigravity", "scratch")),
          projectId: String(raw.projectId || "outside-of-project"),
          parentConversationId: String(raw.parentConversationId || ""),
          spawnedBy: String(raw.spawnedBy || ""),
          title: String(raw.title || "ACP Session"),
          summary: String(raw.summary || ""),
          createTime: String(raw.createTime || new Date().toISOString()),
          updateTime: String(raw.updateTime || raw.createTime || new Date().toISOString()),
          pinned: Boolean(raw.pinned),
          starred: Boolean(raw.starred),
          archived: Boolean(raw.archived),
          runState: "RUN_STATE_IDLE",
          activeModel: String(raw.activeModel || "agy-acp"),
          effort: normalizeAcpEffort(raw.effort),
          approvalMode: normalizeApprovalMode(raw.approvalMode, "ask"),
          currentFocus: "",
          lastReplySnippet: String(raw.lastReplySnippet || ""),
          stoppedMidTurn: Boolean(raw.stoppedMidTurn || wasRunning),
          stopReason: wasRunning ? "Bridge restarted mid-turn" : String(raw.stopReason || ""),
          hasCompletedTurn: Boolean(raw.hasCompletedTurn || items.some((i) => i.kind === "assistant" && !i.wasStopped)),
          activeSteps: [],
          pendingPermissions: new Map(),
          referencedPaths: Array.isArray(raw.referencedPaths) ? raw.referencedPaths.filter((p) => typeof p === "string").slice(0, 120) : [],
          filesChanged: Array.isArray(raw.filesChanged) ? raw.filesChanged.filter((f) => f && f.path).slice(0, 120) : [],
          items,
          loadedInChild: false,
          _suppressReplayUpdates: false,
          context: {
            activeModel: String(raw.context?.activeModel || raw.activeModel || "agy-acp"),
            contextUsedTokens: Number(raw.context?.contextUsedTokens || 0),
            contextLimitTokens: Number(raw.context?.contextLimitTokens || 1048576),
            contextPct: Number(raw.context?.contextPct || 0),
            inputTokens: Number(raw.context?.inputTokens || 0),
            cacheReadTokens: Number(raw.context?.cacheReadTokens || 0),
            outputTokens: Number(raw.context?.outputTokens || 0),
            cumulativeInputTokens: Number(raw.context?.cumulativeInputTokens || 0),
            cumulativeOutputTokens: Number(raw.context?.cumulativeOutputTokens || 0),
            cumulativeCacheTokens: Number(raw.context?.cumulativeCacheTokens || 0),
            userPromptTokens: Number(raw.context?.userPromptTokens || 0),
            toolPayloadTokens: Number(raw.context?.toolPayloadTokens || 0),
            turnCount: Number(raw.context?.turnCount || 0),
            totalDurationSec: Number(raw.context?.totalDurationSec || 0),
          },
        };
        this.sessions.set(id, sess);
        this.byRawSid.set(rawSid, id);
      }
      if (Array.isArray(parsed?.availableModels) && parsed.availableModels.length > 0) {
        this.availableModels = parsed.availableModels;
      }
    } catch {}
  }

  #buildStorePayloadJson() {
    const sessions = Array.from(this.sessions.values())
      .sort((a, b) => String(b.updateTime || "").localeCompare(String(a.updateTime || "")))
      .slice(0, 80)
      .map((s) => ({
        id: s.id,
        rawSid: s.rawSid,
        cwd: s.cwd,
        projectId: s.projectId,
        parentConversationId: s.parentConversationId || "",
        spawnedBy: s.spawnedBy || "",
        title: s.title,
        summary: s.summary,
        createTime: s.createTime,
        updateTime: s.updateTime,
        pinned: Boolean(s.pinned),
        starred: Boolean(s.starred),
        archived: Boolean(s.archived),
        runState: s.runState,
        activeModel: s.activeModel,
        effort: s.effort || "",
        approvalMode: s.approvalMode || "ask",
        lastReplySnippet: s.lastReplySnippet,
        stoppedMidTurn: Boolean(s.stoppedMidTurn),
        stopReason: s.stopReason,
        hasCompletedTurn: Boolean(s.hasCompletedTurn),
        referencedPaths: Array.isArray(s.referencedPaths) ? s.referencedPaths.slice(0, 120) : [],
        filesChanged: Array.isArray(s.filesChanged) ? s.filesChanged.slice(0, 120) : [],
        items: this.#sanitizePersistedItems(s.items),
        context: { ...s.context },
      }));
    return JSON.stringify({ version: 1, availableModels: this.availableModels, sessions });
  }

  saveNow() {
    if (!this.storePath) return;
    if (this.#saveTimer) {
      clearTimeout(this.#saveTimer);
      this.#saveTimer = null;
    }
    const tmp = `${this.storePath}.${process.pid}.${Date.now()}.${++this.#saveSeq}.tmp`;
    try {
      fs.mkdirSync(path.dirname(this.storePath), { recursive: true });
      const body = this.#buildStorePayloadJson();
      fs.writeFileSync(tmp, body, "utf8");
      try {
        fs.renameSync(tmp, this.storePath);
      } catch {
        // Windows AV/indexer fallback + guaranteed tmp cleanup
        fs.writeFileSync(this.storePath, body, "utf8");
        try { fs.unlinkSync(tmp); } catch {}
      }
    } catch {
      try { if (fs.existsSync(tmp)) fs.unlinkSync(tmp); } catch {}
    }
  }

  #saveAsync() {
    if (!this.storePath) return;
    const body = this.#buildStorePayloadJson();
    const storePath = this.storePath;
    const tmp = `${storePath}.${process.pid}.${Date.now()}.${++this.#saveSeq}.tmp`;
    this.#asyncSaveChain = this.#asyncSaveChain.then(async () => {
      try {
        await fsp.mkdir(path.dirname(storePath), { recursive: true });
        await fsp.writeFile(tmp, body, "utf8");
        try {
          await fsp.rename(tmp, storePath);
        } catch {
          await fsp.writeFile(storePath, body, "utf8");
          await fsp.unlink(tmp).catch(() => {});
        }
      } catch {
        await fsp.unlink(tmp).catch(() => {});
      }
    });
  }

  #scheduleSave(delayMs = 350) {
    if (!this.storePath) return;
    if (this.#saveTimer) return;
    this.#saveTimer = setTimeout(() => {
      this.#saveTimer = null;
      this.#saveAsync();
    }, delayMs);
    if (typeof this.#saveTimer.unref === "function") this.#saveTimer.unref();
  }

  async ensureSessionLoaded(sess) {
    if (!sess) return;
    await this.ensureInitialized();
    if (sess.loadedInChild) return;
    const existing = this.#loadingPromises.get(sess.id);
    if (existing) return existing;
    const loadPromise = (async () => {
      const hadItems = Array.isArray(sess.items) && sess.items.length > 0;
      sess._suppressReplayUpdates = hadItems;
      try {
        const loadRes = await this.sendRequest("session/load", {
          sessionId: sess.rawSid,
          cwd: sess.cwd && fs.existsSync(sess.cwd) ? sess.cwd : path.join(HOME, ".gemini", "antigravity", "scratch"),
          mcpServers: [],
        }, 15000);
        sess.loadedInChild = true;
        const avail = loadRes?.models && Array.isArray(loadRes.models.availableModels) ? loadRes.models.availableModels : [];
        if (avail.length > 0) {
          this.availableModels = avail;
          this.modelsFetchedAt = Date.now();
        }
        const wantModel = String(sess.activeModel || "").trim();
        const loadedModel = String(loadRes?.models?.currentModelId || "").trim();
        if (wantModel && wantModel !== "agy-acp" && wantModel.toLowerCase() !== loadedModel.toLowerCase()) {
          await this.sendRequest("session/set_model", { sessionId: sess.rawSid, modelId: wantModel }, 8000).catch(() => {});
        }
        await this.#applySessionRuntimeConfig(sess, {
          effort: sess.effort || "",
          approvalMode: sess.approvalMode && sess.approvalMode !== "ask" ? sess.approvalMode : "",
        });
      } finally {
        sess._suppressReplayUpdates = false;
        this.#loadingPromises.delete(sess.id);
      }
    })();
    this.#loadingPromises.set(sess.id, loadPromise);
    return loadPromise;
  }

  async #applySessionRuntimeConfig(sess, { effort = "", approvalMode = "" } = {}) {
    if (!sess || !sess.loadedInChild) return;
    const normAppr = normalizeApprovalMode(approvalMode);
    if (normAppr) {
      await this.sendRequest("session/set_mode", {
        sessionId: sess.rawSid,
        modeId: approvalToAcpMode(normAppr),
      }, 8000).catch(() => {});
    }
    const normEff = normalizeAcpEffort(effort);
    if (normEff) {
      await this.sendRequest("session/set_config_option", {
        sessionId: sess.rawSid,
        configId: "thought_level",
        value: normEff,
      }, 8000).catch(() => {});
    }
  }

  #trackReferencedPath(sess, rawPath) {
    const p = String(rawPath || "").trim();
    if (!p) return "";
    if (!Array.isArray(sess.referencedPaths)) sess.referencedPaths = [];
    if (!sess.referencedPaths.includes(p)) {
      if (sess.referencedPaths.length >= 120) sess.referencedPaths.shift();
      sess.referencedPaths.push(p);
    }
    return p;
  }

  #recordStepFilesAndDiffs(sess, turn, st, upd) {
    const candPaths = [];
    if (Array.isArray(upd.locations)) {
      for (const loc of upd.locations) {
        if (loc?.path) candPaths.push(String(loc.path));
      }
    }
    if (upd.rawInput && typeof upd.rawInput === "object") {
      for (const k of ["path", "file_path", "target_file", "TargetFile", "AbsolutePath", "TargetDir", "SearchPath"]) {
        if (typeof upd.rawInput[k] === "string" && upd.rawInput[k].trim()) {
          candPaths.push(upd.rawInput[k].trim());
        }
      }
    }
    for (const cp of candPaths) {
      this.#trackReferencedPath(sess, cp);
      if (!st.filePath) {
        st.filePath = cp;
        st.fileName = path.basename(cp);
      }
    }

    if (Array.isArray(upd.content)) {
      const textParts = [];
      for (const c of upd.content) {
        if (c && c.type === "content" && c.content && typeof c.content.text === "string") {
          textParts.push(c.content.text);
        } else if (c && c.type === "diff" && c.path) {
          const dp = this.#trackReferencedPath(sess, String(c.path));
          st.filePath = dp;
          st.fileName = path.basename(dp);
          st.kind = "edit";
          const oldLines = typeof c.oldText === "string" && c.oldText.length ? c.oldText.split(/\r?\n/) : [];
          const newLines = typeof c.newText === "string" && c.newText.length ? c.newText.split(/\r?\n/) : [];
          const added = newLines.length;
          const removed = oldLines.length;
          st.addedLines = added;
          st.removedLines = removed;
          if (typeof c.newText === "string" || typeof c.oldText === "string") {
            const snippetLines = [];
            for (const l of oldLines.slice(0, 6)) snippetLines.push(`- ${l}`);
            for (const l of newLines.slice(0, 12)) snippetLines.push(`+ ${l}`);
            st.diffSnippet = snippetLines.join("\n").slice(0, 1600);
          }
          if (!Array.isArray(sess.filesChanged)) sess.filesChanged = [];
          const existing = sess.filesChanged.find((f) => f.path === dp);
          if (existing) {
            existing.addedLines = Math.max(Number(existing.addedLines || 0), added);
            existing.removedLines = Math.max(Number(existing.removedLines || 0), removed);
          } else {
            sess.filesChanged.push({ path: dp, name: path.basename(dp), addedLines: added, removedLines: removed });
          }
          if (!Array.isArray(turn.filesChanged)) turn.filesChanged = [];
          if (!turn.filesChanged.some((f) => f.path === dp)) {
            turn.filesChanged.push({ path: dp, name: path.basename(dp), addedLines: added, removedLines: removed });
          }
        }
      }
      if (textParts.length) {
        st.output = textParts.join("\n").slice(0, 3500);
      }
    }
  }

  #buildTurnOutcome(sess, status) {
    const files = Array.isArray(sess.filesChanged) ? sess.filesChanged : [];
    let addedLines = 0, removedLines = 0;
    for (const f of files) {
      addedLines += Number(f.addedLines || 0);
      removedLines += Number(f.removedLines || 0);
    }
    const summary = status === "stopped"
      ? (sess.stopReason || sess.lastReplySnippet || "Stopped before finishing")
      : (sess.lastReplySnippet || "");
    return buildTurnOutcomeEvent({
      convId: sess.id,
      status,
      title: sess.title || "ACP Session",
      filesCount: files.length,
      addedLines,
      removedLines,
      summary,
    });
  }

  #emitProgress(sess, immediateList = false, throttleMs = 850) {
    if (!sess) return;
    this.onEvent?.({ type: "transcript_dirty", convId: sess.id });
    const now = Date.now();
    if (immediateList || now - (this.lastListEmitMs || 0) >= throttleMs) {
      this.lastListEmitMs = now;
      this.onEvent?.({ type: "conversations_dirty", convId: sess.id });
    }
  }

  async discoverAvailableModels({ forceRefresh = false } = {}) {
    if (!this.isInstalled()) return [];
    if (!forceRefresh && this.availableModels.length > 0 && (Date.now() - this.modelsFetchedAt) < 300_000) {
      return this.availableModels;
    }
    if (this.#discoverPromise) return this.#discoverPromise;
    this.#discoverPromise = (async () => {
      try {
        await this.ensureInitialized();
        const scratchDir = path.join(HOME, ".gemini", "antigravity", "scratch");
        const cwd = fs.existsSync(scratchDir) ? scratchDir : HOME;
        const res = await this.sendRequest("session/new", { cwd, mcpServers: [] }, 10000);
        const list = Array.isArray(res?.models?.availableModels) ? res.models.availableModels : [];
        if (list.length > 0) {
          this.availableModels = list;
          this.modelsFetchedAt = Date.now();
          this.#scheduleSave(500);
        }
      } catch {}
      return this.availableModels;
    })().finally(() => { this.#discoverPromise = null; });
    return this.#discoverPromise;
  }

  isInstalled() {
    if (path.isAbsolute(this.agyPath)) return fs.existsSync(this.agyPath);
    return true;
  }

  getStatusSummary() {
    return {
      agyInstalled: this.isInstalled(),
      agyReady: this.isInstalled() && !this.lastError,
      agyPath: this.agyPath,
      acpActiveCount: Array.from(this.sessions.values()).filter((s) => s.runState === "RUN_STATE_RUNNING").length,
      acpSessionCount: this.sessions.size,
      lastError: this.lastError,
    };
  }

  async ensureInitialized() {
    if (!this.isInstalled()) {
      throw new Error("Official agy CLI not installed");
    }
    if (this.initialized && this.child && !this.child.killed) {
      return;
    }
    if (this.initPromise) {
      return this.initPromise;
    }
    this.initPromise = (async () => {
      try {
        await this.spawnChild();
        await this.sendRequest("initialize", {
          protocolVersion: 1,
          clientInfo: { name: "antigravity-remote-android", version: "3.2.0" },
          clientCapabilities: {},
        }, 20000);
        this.initialized = true;
        this.lastError = "";
      } catch (err) {
        this.lastError = err && err.message ? err.message : String(err);
        throw err;
      } finally {
        this.initPromise = null;
      }
    })();
    return this.initPromise;
  }

  spawnChild() {
    if (this.child && !this.child.killed) return Promise.resolve();
    return new Promise((resolve, reject) => {
      let settled = false;
      this.buffer = "";
      const decoder = new StringDecoder("utf8");
      const p = spawn(this.agyPath, ["acp", "--stdio"], {
        stdio: ["pipe", "pipe", "pipe"],
        windowsHide: true,
      });
      this.child = p;

      p.stdout.on("data", (chunk) => {
        const piece = typeof chunk === "string" ? chunk : decoder.write(chunk);
        if (this.buffer.length + piece.length > 32 * 1024 * 1024) {
          this.buffer = "";
          return;
        }
        this.buffer += piece;
        let nl;
        while ((nl = this.buffer.indexOf("\n")) !== -1) {
          const line = this.buffer.slice(0, nl).trim();
          this.buffer = this.buffer.slice(nl + 1);
          if (!line) continue;
          try {
            const msg = JSON.parse(line);
            this.handleIncomingMessage(msg);
          } catch {}
        }
      });

      p.stderr.on("data", (chunk) => {
        const t = chunk.toString("utf8").trim();
        if (t && /sign\s*in|login|auth|unauthorized/i.test(t)) {
          this.lastError = "Run 'agy' once on PC to sign in.";
        }
      });

      const resetOnDeadChild = (reason) => {
        let anyStopped = false;
        for (const sess of this.sessions.values()) {
          sess.loadedInChild = false;
          const hadPerms = sess.pendingPermissions.size > 0;
          if (hadPerms) sess.pendingPermissions.clear();
          if (sess.runState === "RUN_STATE_RUNNING" || sess.runState === "RUN_STATE_CANCELLING" || hadPerms) {
            sess.runState = "RUN_STATE_IDLE";
            sess.currentFocus = "";
            sess.stoppedMidTurn = true;
            sess.stopReason = reason;
            anyStopped = true;
            const last = sess.items[sess.items.length - 1];
            if (last && last.kind === "assistant" && last.isLive) {
              last.isLive = false;
              last.wasStopped = true;
              for (const st of last.activity?.steps || []) {
                if (st.status === "RUNNING" || st.status === "WAITING") st.status = "STOPPED";
              }
            }
            this.#emitProgress(sess, true);
          }
        }
        if (anyStopped) this.#scheduleSave(50);
      };

      p.on("error", (err) => {
        this.initialized = false;
        this.child = null;
        this.lastError = err.message || String(err);
        for (const [, pnd] of this.pendingRpc) {
          clearTimeout(pnd.timer);
          pnd.reject(err);
        }
        this.pendingRpc.clear();
        resetOnDeadChild(`ACP spawn failed: ${err.message || err}`);
        if (!settled) { settled = true; reject(err); }
      });

      p.on("exit", (code) => {
        this.initialized = false;
        this.child = null;
        const exitErr = new Error(`agy acp exited with code ${code}`);
        for (const [, pnd] of this.pendingRpc) {
          clearTimeout(pnd.timer);
          pnd.reject(exitErr);
        }
        this.pendingRpc.clear();
        resetOnDeadChild(`ACP process exited (${code})`);
        if (!settled) { settled = true; reject(exitErr); }
      });

      p.once("spawn", () => {
        if (!settled) { settled = true; resolve(); }
      });
    });
  }

  sendRaw(obj) {
    if (!this.child || !this.child.stdin || this.child.stdin.destroyed) {
      throw new Error("ACP process is not running");
    }
    this.child.stdin.write(JSON.stringify(obj) + "\n");
  }

  sendRequest(method, params, timeoutMs = 120000) {
    const id = this.nextRpcId++;
    return new Promise((resolve, reject) => {
      const timer = timeoutMs > 0
        ? setTimeout(() => {
            this.pendingRpc.delete(id);
            reject(new Error(`ACP ${method} timed out`));
          }, timeoutMs)
        : null;
      this.pendingRpc.set(id, { resolve, reject, timer });
      try {
        this.sendRaw({ jsonrpc: "2.0", id, method, params });
      } catch (err) {
        if (timer) clearTimeout(timer);
        this.pendingRpc.delete(id);
        reject(err);
      }
    });
  }

  handleIncomingMessage(msg) {
    if (!msg || typeof msg !== "object") return;

    // Response to our outbound request
    if (msg.id !== undefined && msg.method === undefined) {
      const pnd = this.pendingRpc.get(msg.id);
      if (pnd) {
        if (pnd.timer) clearTimeout(pnd.timer);
        this.pendingRpc.delete(msg.id);
        if (msg.error) {
          pnd.reject(new Error(msg.error.message || JSON.stringify(msg.error)));
        } else {
          pnd.resolve(msg.result || {});
        }
      }
      return;
    }

    // Incoming notification from agy acp
    if (msg.method === "session/update" && msg.params) {
      this.handleSessionUpdate(msg.params);
      return;
    }

    // Incoming bidirectional request from agy acp (e.g., session/request_permission)
    if (msg.id !== undefined && msg.method) {
      this.handleServerRequest(msg);
    }
  }

  handleServerRequest(msg) {
    const method = String(msg.method || "");
    const params = msg.params || {};
    const sid = params.sessionId || "";
    const convId = this.byRawSid.get(sid);
    const sess = convId ? this.sessions.get(convId) : null;

    if ((method === "session/request_permission" || method.includes("permission") || method.includes("request_user_input")) && sess) {
      const tc = params.toolCall || {};
      const requestId = String(msg.id);
      const rawQuestions = Array.isArray(params.questions) ? params.questions : [];
      const questions = rawQuestions.map((q) => ({
        id: String(q?.id || q?.question || ""),
        header: String(q?.header || ""),
        question: String(q?.question || ""),
        isMultiSelect: Boolean(q?.isMultiSelect ?? q?.multiSelect),
        isOther: q?.isOther !== undefined ? Boolean(q.isOther) : true,
        isSecret: Boolean(q?.isSecret),
        options: Array.isArray(q?.options)
          ? q.options.map((o) => (typeof o === "string"
              ? { label: o, description: "" }
              : { label: String(o?.label || o?.text || o?.name || ""), description: String(o?.description || "") })).filter((o) => o.label)
          : [],
      })).filter((q) => q.question);
      const rawOptions = Array.isArray(params.options) ? params.options : [];
      const options = rawOptions.map((o) => ({
        optionId: String(o.optionId || o.id || ""),
        name: String(o.name || o.label || o.optionId || "Allow"),
        kind: String(o.kind || ""),
      })).filter((o) => o.optionId);
      if (!questions.length && !options.length) {
        options.push(
          { optionId: "allow_once", name: "Allow once", kind: "allow_once" },
          { optionId: "reject_once", name: "Deny", kind: "reject_once" }
        );
      }
      const isQuestion = questions.length > 0;
      const title = String(tc.title || params.title || (isQuestion ? (questions[0]?.header || "Input requested") : "Tool Permission Requested"));
      const toolName = String(tc.kind || params.toolName || (isQuestion ? "ask_question" : "tool"));
      const description = String(
        params.description
        || (isQuestion ? questions[0]?.question : "")
        || (tc.rawInput ? stringifyCompact(tc.rawInput, 500) : "")
        || ""
      );
      if (!isQuestion && normalizeApprovalMode(sess.approvalMode) === "yolo") {
        const allowOpt = options.find((o) => o.kind === "allow_always" || o.optionId === "allow_always")
          || options.find((o) => o.kind === "allow_once" || o.optionId === "allow_once")
          || options.find((o) => !String(o.kind || "").startsWith("reject"))
          || options[0];
        if (allowOpt) {
          try {
            this.sendRaw({
              jsonrpc: "2.0",
              id: msg.id,
              result: { outcome: { outcome: "selected", optionId: allowOpt.optionId } },
            });
            sess.currentFocus = `YOLO auto-approved: ${title}`;
            sess.updateTime = new Date().toISOString();
            this.#emitProgress(sess, false);
            return;
          } catch {}
        }
      }
      sess.pendingPermissions.set(requestId, {
        requestId,
        rawId: msg.id,
        kind: isQuestion ? "question" : "approval",
        title,
        toolName,
        description,
        questions,
        options,
      });
      sess.currentFocus = `${isQuestion ? "Question" : "Approval needed"}: ${title}`;
      sess.updateTime = new Date().toISOString();
      this.onEvent?.({ type: "permission_request", convId: sess.id, kind: isQuestion ? "question" : "approval", title });
      this.#emitProgress(sess, true);
      return;
    }

    // Unknown server request: return JSON-RPC method not found cleanly so server doesn't hang
    try {
      this.sendRaw({
        jsonrpc: "2.0",
        id: msg.id,
        error: { code: -32601, message: `Unsupported client method: ${method}` },
      });
    } catch {}
  }

  resolvePermission(convId, requestId, { optionId, cancelled, answers = null } = {}) {
    const sess = this.sessions.get(convId);
    if (!sess) throw Object.assign(new Error("ACP session not found"), { statusCode: 404 });
    const rec = sess.pendingPermissions.get(String(requestId));
    if (!rec) throw Object.assign(new Error("Permission request already resolved or expired"), { statusCode: 409 });
    sess.pendingPermissions.delete(String(requestId));

    let result;
    if (rec.kind === "question") {
      const formatted = {};
      if (!cancelled && answers && typeof answers === "object") {
        for (const [k, v] of Object.entries(answers)) {
          formatted[k] = Array.isArray(v) ? v.map((x) => String(x ?? "").trim()).filter(Boolean) : [String(v ?? "").trim()].filter(Boolean);
        }
      }
      result = cancelled
        ? { outcome: "cancelled", answers: {} }
        : { outcome: "selected", ...(optionId ? { optionId: String(optionId) } : {}), answers: formatted };
    } else {
      const outcome = cancelled || !optionId
        ? { outcome: "cancelled" }
        : { outcome: "selected", optionId: String(optionId) };
      result = { outcome };
    }

    this.sendRaw({
      jsonrpc: "2.0",
      id: rec.rawId,
      result,
    });
    sess.currentFocus = cancelled ? "Request cancelled" : "Resuming after response…";
    sess.updateTime = new Date().toISOString();
    this.#emitProgress(sess, true);
    return { ok: true, resolvedPopup: true };
  }

  ensureLiveAssistantTurn(sess) {
    const last = sess.items[sess.items.length - 1];
    if (last && last.kind === "assistant" && last.isLive) return last;
    const item = {
      stepIndex: sess.items.length,
      kind: "assistant",
      timestamp: new Date().toISOString(),
      model: sess.activeModel || "acp",
      text: "",
      isLive: true,
      wasStopped: false,
      activity: {
        durationSec: 0,
        exploredCount: 0,
        thoughts: [],
        steps: [],
        events: [],
      },
      _startMs: Date.now(),
      _stepsById: new Map(),
      filesChanged: [],
      artifacts: [],
      media: [],
    };
    sess.items.push(item);
    return item;
  }

  handleSessionUpdate(params) {
    const sid = params.sessionId;
    const convId = this.byRawSid.get(sid);
    const sess = convId ? this.sessions.get(convId) : null;
    const upd = params.update;
    if (!sess || !upd || sess._suppressReplayUpdates) return;

    const kind = upd.sessionUpdate;
    sess.updateTime = new Date().toISOString();

    if (kind === "session_info_update" && upd.title) {
      sess.title = String(upd.title);
      this.#emitProgress(sess, true);
      this.#scheduleSave();
      return;
    }
    if (kind === "usage_update") {
      if (typeof upd.used === "number") sess.context.contextUsedTokens = upd.used;
      if (typeof upd.size === "number" && upd.size > 0) sess.context.contextLimitTokens = upd.size;
      if (sess.context.contextLimitTokens > 0) {
        sess.context.contextPct = Math.min(
          100,
          Math.round((sess.context.contextUsedTokens / sess.context.contextLimitTokens) * 1000) / 10
        );
      }
      this.#emitProgress(sess, false);
      return;
    }
    if (kind === "plan" && Array.isArray(upd.entries)) {
      sess.activeSteps = upd.entries.map((e) => ({
        title: String(e.content || e.title || ""),
        status: String(e.status || "pending"),
      }));
      this.#emitProgress(sess, false);
      return;
    }

    // Only create/touch a live assistant turn for actual assistant content/tool updates (no ghost bubbles).
    if (kind !== "agent_message_chunk" && kind !== "agent_thought_chunk" && kind !== "tool_call" && kind !== "tool_call_update") {
      return;
    }

    const turn = this.ensureLiveAssistantTurn(sess);
    turn.activity.durationSec = Math.max(1, Math.round((Date.now() - turn._startMs) / 1000));

    if (kind === "agent_message_chunk") {
      const text = upd.content && typeof upd.content.text === "string"
        ? upd.content.text
        : (typeof upd.text === "string" ? upd.text : "");
      if (text) {
        turn.text += text;
        sess.lastReplySnippet = turn.text.replace(/\s+/g, " ").trim().slice(0, 180);
        this.onEvent?.({
          type: "transcript_delta",
          convId: sess.id,
          stepIndex: turn.stepIndex,
          kind: "text",
          delta: text,
          totalLen: turn.text.length,
        });
        this.#emitProgress(sess, false);
        this.#scheduleSave(2500);
      }
      return;
    }

    if (kind === "agent_thought_chunk") {
      const text = upd.content && typeof upd.content.text === "string"
        ? upd.content.text
        : (typeof upd.text === "string" ? upd.text : "");
      if (text) {
        if (!Array.isArray(turn.activity.events)) turn.activity.events = [];
        const lastEv = turn.activity.events[turn.activity.events.length - 1];
        if (!turn.activity.thoughts.length || (lastEv && lastEv.type !== "thought")) {
          turn.activity.thoughts.push(text);
          turn.activity.events.push({ type: "thought", text, ts: sess.updateTime });
        } else {
          turn.activity.thoughts[turn.activity.thoughts.length - 1] += text;
          if (lastEv && lastEv.type === "thought") lastEv.text += text;
          else turn.activity.events.push({ type: "thought", text: turn.activity.thoughts[turn.activity.thoughts.length - 1], ts: sess.updateTime });
        }
        this.onEvent?.({
          type: "transcript_delta",
          convId: sess.id,
          stepIndex: turn.stepIndex,
          kind: "thought",
          delta: text,
        });
        this.#emitProgress(sess, false);
      }
      return;
    }

    if (kind === "tool_call" || kind === "tool_call_update") {
      const tcId = String(upd.toolCallId || `tc_${turn.activity.steps.length}`);
      let st = turn._stepsById.get(tcId);
      let mappedKind = upd.kind ? mapAcpKind(upd.kind, upd.title) : (st ? st.kind : "tool");
      const mappedStatus = upd.status ? mapAcpStepStatus(upd.status) : (st ? st.status : "RUNNING");
      const title = upd.title ? String(upd.title) : (st ? st.summary : "Step");
      const rawCmd = upd.rawInput && typeof upd.rawInput === "object"
        ? String(upd.rawInput.command || upd.rawInput.CommandLine || upd.rawInput.cmd || "")
        : "";
      const cliAgent = mappedKind === "command" ? detectCliAgentDelegation(rawCmd, title) : null;
      if (cliAgent) mappedKind = "subagent";
      const label = cliAgent
        ? (mappedStatus === "RUNNING" ? cliAgent.labelRunning : cliAgent.labelDone)
        : formatAcpStepLabel(mappedKind, mappedStatus, title);

      if (!st) {
        const rawIn = upd.rawInput !== undefined ? sharedStringifyCompact(upd.rawInput, 200_000) : "";
        const rawOut = upd.rawOutput !== undefined ? sharedStringifyCompact(upd.rawOutput, 200_000) : "";
        const exitCode = extractExitCode(rawOut);
        st = {
          name: tcId,
          stepId: tcId,
          kind: mappedKind,
          label,
          summary: cliAgent ? cliAgent.agentRole : title,
          filePath: "",
          fileName: "",
          isReadOnly: mappedKind === "read" || mappedKind === "search",
          isDaemon: false,
          addedLines: 0,
          removedLines: 0,
          diffSnippet: "",
          args: stringifyCompact(upd.rawInput, 8192),
          output: stringifyCompact(upd.rawOutput, 12288),
          argsTruncated: rawIn.length > 8192,
          outputTruncated: rawOut.length > 12288,
          totalOutputLines: countLines(rawOut),
          durationSec: 0,
          startedMs: Date.now(),
          _startedMs: Date.now(),
          _fullArgs: rawIn,
          _fullOutput: rawOut,
          status: mappedStatus,
          commandLine: rawCmd ? cleanCommandPreview(rawCmd, 160) : "",
          ...(exitCode !== null ? { exitCode } : {}),
          lastOutputLine: extractLastMeaningfulLine(rawOut, 140),
          ...(cliAgent ? {
            agentAction: cliAgent.agentAction,
            agentRole: cliAgent.agentRole,
            agentType: cliAgent.agentType,
            agentModel: cliAgent.agentModel,
            agentPrompt: cliAgent.agentPrompt,
          } : (mappedKind === "subagent" ? {
            agentAction: "spawn",
            agentRole: title.slice(0, 88),
            agentType: "acp",
          } : {})),
          subagentConvId: "",
          questions: [],
          media: [],
        };
        turn._stepsById.set(tcId, st);
        const stepIndexInTurn = turn.activity.steps.length;
        turn.activity.steps.push(st);
        if (!Array.isArray(turn.activity.events)) turn.activity.events = [];
        turn.activity.events.push({ type: "step", stepIndex: stepIndexInTurn, ts: sess.updateTime });
        if (st.isReadOnly) turn.activity.exploredCount++;
      } else {
        if (upd.kind || cliAgent) st.kind = mappedKind;
        if (upd.status) st.status = mappedStatus;
        if (upd.title) st.summary = cliAgent ? cliAgent.agentRole : title;
        st.label = cliAgent
          ? (st.status === "RUNNING" ? cliAgent.labelRunning : cliAgent.labelDone)
          : formatAcpStepLabel(st.kind, st.status, st.summary);
        if (rawCmd && !st.commandLine) st.commandLine = cleanCommandPreview(rawCmd, 160);
        if (upd.rawInput !== undefined) {
          const rawIn = sharedStringifyCompact(upd.rawInput, 200_000);
          st._fullArgs = rawIn;
          st.args = stringifyCompact(upd.rawInput, 8192);
          st.argsTruncated = rawIn.length > 8192;
        }
        if (upd.rawOutput !== undefined) {
          const rawOut = sharedStringifyCompact(upd.rawOutput, 200_000);
          st._fullOutput = rawOut;
          st.output = stringifyCompact(upd.rawOutput, 12288);
          st.outputTruncated = rawOut.length > 12288;
          st.totalOutputLines = countLines(rawOut);
          const ec = extractExitCode(rawOut);
          if (ec !== null) st.exitCode = ec;
          const lastLn = extractLastMeaningfulLine(rawOut, 140);
          if (lastLn) st.lastOutputLine = lastLn;
        }
        if (st._startedMs && (mappedStatus === "DONE" || mappedStatus === "STOPPED" || mappedStatus === "ERROR")) {
          st.durationSec = Math.max(1, Math.round((Date.now() - st._startedMs) / 1000));
        }
      }

      this.#recordStepFilesAndDiffs(sess, turn, st, upd);
      sess.currentFocus = `${st.label}${st.summary && st.summary !== st.label ? " · " + st.summary : ""}`;
      this.#emitProgress(sess, kind === "tool_call");
      this.#scheduleSave(2500);
      return;
    }
  }

  async createSession({ cwd, title, prompt, model, effort = "", approvalMode = "", parentConversationId = "", spawnedBy = "" }) {
    await this.ensureInitialized();
    const resolvedCwd = cwd && fs.existsSync(cwd) ? cwd : path.join(HOME, ".gemini", "antigravity", "scratch");
    const created = await this.sendRequest("session/new", {
      cwd: resolvedCwd,
      mcpServers: [],
    }, 30000);

    const rawSid = created.sessionId;
    if (!rawSid) throw new Error("ACP session/new did not return sessionId");

    const available = created.models && Array.isArray(created.models.availableModels)
      ? created.models.availableModels
      : [];
    if (available.length > 0) {
      this.availableModels = available;
      this.modelsFetchedAt = Date.now();
    }
    const chosenModel = this.pickModelId(model, available);
    if (chosenModel) {
      try {
        await this.sendRequest("session/set_model", { sessionId: rawSid, modelId: chosenModel }, 8000);
      } catch {}
    }
    const normAppr = normalizeApprovalMode(approvalMode, "ask");
    const normEff = normalizeAcpEffort(effort);

    const now = new Date().toISOString();
    const convId = `acp:${rawSid}`;
    const sess = {
      id: convId,
      rawSid,
      source: "acp",
      cwd: resolvedCwd,
      projectId: path.basename(resolvedCwd) || "outside-of-project",
      parentConversationId: String(parentConversationId || "").trim(),
      spawnedBy: String(spawnedBy || "").trim(),
      title: (title && String(title).trim()) || String(prompt || "ACP Session").replace(/\s+/g, " ").slice(0, 56),
      summary: String(prompt || "").slice(0, 140),
      createTime: now,
      updateTime: now,
      pinned: false,
      starred: false,
      archived: false,
      runState: "RUN_STATE_IDLE",
      activeModel: chosenModel || (available[0] && available[0].modelId) || "agy-acp",
      effort: normEff,
      approvalMode: normAppr,
      currentFocus: "",
      lastReplySnippet: "",
      stoppedMidTurn: false,
      stopReason: "",
      hasCompletedTurn: false,
      activeSteps: [],
      pendingPermissions: new Map(),
      referencedPaths: [],
      filesChanged: [],
      items: [],
      loadedInChild: true,
      _suppressReplayUpdates: false,
      context: {
        activeModel: chosenModel || (available[0] && available[0].modelId) || "agy-acp",
        contextUsedTokens: 0,
        contextLimitTokens: 1048576,
        contextPct: 0,
        inputTokens: 0,
        cacheReadTokens: 0,
        outputTokens: 0,
        cumulativeInputTokens: 0,
        cumulativeOutputTokens: 0,
        cumulativeCacheTokens: 0,
        userPromptTokens: 0,
        toolPayloadTokens: 0,
        turnCount: 0,
        totalDurationSec: 0,
      },
    };
    this.sessions.set(convId, sess);
    this.byRawSid.set(rawSid, convId);
    await this.#applySessionRuntimeConfig(sess, {
      effort: normEff,
      approvalMode: normAppr !== "ask" ? normAppr : "",
    });
    if (prompt && String(prompt).trim()) {
      this.startPromptTurn(sess, String(prompt).trim());
    }
    this.#scheduleSave(200);

    return {
      conversation: this.serializeConversationItem(sess),
      conversationId: convId,
    };
  }

  pickModelId(reqModel, available) {
    const m = String(reqModel || "").trim().toLowerCase();
    if (!available.length) return "";
    const exact = available.find((x) => String(x.modelId || "").toLowerCase() === m);
    if (exact) return exact.modelId;
    if (!m || m === "orchestrator" || m === "default") {
      const orch = available.find((x) => String(x.modelId || "").toLowerCase().includes("orchestrator"));
      return orch ? orch.modelId : available[0].modelId;
    }
    if (m.includes("argon")) {
      const hit = available.find((x) => String(x.modelId || "").toLowerCase().includes("argon"));
      if (hit) return hit.modelId;
    }
    if (m.includes("pro") || m.includes("neon")) {
      const hit = available.find((x) => String(x.modelId || "").toLowerCase() === "gemini-4-neon-high")
        || available.find((x) => String(x.modelId || "").toLowerCase().includes("neon"));
      if (hit) return hit.modelId;
    }
    if (m.includes("carbon")) {
      const hit = available.find((x) => String(x.modelId || "").toLowerCase().includes("carbon"));
      if (hit) return hit.modelId;
    }
    if (m.includes("claude")) {
      const hit = available.find((x) => String(x.modelId || "").toLowerCase().includes("claude"));
      if (hit) return hit.modelId;
    }
    if (m.includes("flash") || m.includes("hydrogen") || m.includes("low")) {
      const hit = available.find((x) => String(x.modelId || "").toLowerCase().includes("hydrogen"))
        || available.find((x) => String(x.modelId || "").toLowerCase().includes("low"));
      if (hit) return hit.modelId;
    }
    return available[0].modelId;
  }

  startPromptTurn(sess, promptText, existingOptimistic = null) {
    if (!existingOptimistic) {
      const userItem = {
        stepIndex: sess.items.length,
        kind: "user",
        timestamp: new Date().toISOString(),
        model: "",
        text: promptText,
        isLive: false,
        wasStopped: false,
        activity: null,
        filesChanged: [],
        artifacts: [],
        media: [],
      };
      sess.items.push(userItem);
      sess.runState = "RUN_STATE_RUNNING";
      sess.stoppedMidTurn = false;
      sess.stopReason = "";
      sess.currentFocus = "Thinking…";
      sess.updateTime = new Date().toISOString();
      sess.context.turnCount++;
    }

    const turnToken = ++this.#saveSeq;
    sess._activeTurnToken = turnToken;
    const assistantTurn = this.ensureLiveAssistantTurn(sess);
    this.#emitProgress(sess, true);
    this.#scheduleSave(400);

    const finalizeSteps = (endStatus) => {
      for (const st of assistantTurn.activity?.steps || []) {
        if (st.status === "RUNNING" || st.status === "WAITING") {
          st.status = endStatus;
          if (st._startedMs && !st.durationSec) {
            st.durationSec = Math.max(1, Math.round((Date.now() - st._startedMs) / 1000));
          }
        }
      }
    };

    this.sendRequest("session/prompt", {
      sessionId: sess.rawSid,
      prompt: [{ type: "text", text: promptText }],
    }, 0)
      .then((res) => {
        const stopReason = String((res && res.stopReason) || "end_turn");
        assistantTurn.isLive = false;
        assistantTurn.activity.durationSec = Math.max(1, Math.round((Date.now() - assistantTurn._startMs) / 1000));
        sess.context.totalDurationSec += assistantTurn.activity.durationSec;
        finalizeSteps(stopReason === "cancelled" ? "STOPPED" : "DONE");

        if (res && res.usage) {
          const inTok = Number(res.usage.inputTokens || 0);
          const outTok = Number(res.usage.outputTokens || 0);
          const cacheTok = Number(res.usage.cachedReadTokens || 0);
          const totTok = Number(res.usage.totalTokens || (inTok + outTok));
          sess.context.inputTokens = inTok;
          sess.context.outputTokens = outTok;
          sess.context.cacheReadTokens = cacheTok;
          sess.context.cumulativeInputTokens += inTok;
          sess.context.cumulativeOutputTokens += outTok;
          sess.context.cumulativeCacheTokens += cacheTok;
          if (totTok > 0) sess.context.contextUsedTokens = totTok;
          if (sess.context.contextLimitTokens > 0) {
            sess.context.contextPct = Math.min(
              100,
              Math.round((sess.context.contextUsedTokens / sess.context.contextLimitTokens) * 1000) / 10
            );
          }
          this.cliUsageEvents.push({
            ts: Date.now(),
            model: sess.activeModel || "agy-acp",
            inputTokens: inTok,
            outputTokens: outTok,
            cacheReadTokens: cacheTok,
            totalTokens: totTok,
          });
          const costInfo = estimateTokenCostUsd({
            model: sess.activeModel || "agy-acp",
            inputTokens: inTok,
            outputTokens: outTok,
            cacheReadTokens: cacheTok,
          });
          assistantTurn.turnUsage = {
            inputTokens: inTok,
            outputTokens: outTok,
            cacheReadTokens: cacheTok,
            estCostUsd: costInfo.estCostUsd,
          };
          recordTurnCost({
            provider: "gemini",
            convId: sess.id,
            title: sess.title || "ACP Session",
            model: sess.activeModel || "agy-acp",
            inputTokens: inTok,
            outputTokens: outTok,
            cacheReadTokens: cacheTok,
            costUsd: costInfo.estCostUsd,
            exact: false,
          });
        }

        if (sess._activeTurnToken === turnToken) {
          sess.pendingPermissions.clear();
          sess.runState = "RUN_STATE_IDLE";
          sess.updateTime = new Date().toISOString();
          sess.currentFocus = "";
        }
        if (stopReason === "cancelled") {
          assistantTurn.wasStopped = true;
          sess.stoppedMidTurn = true;
          sess.stopReason = "Stopped by user";
        } else {
          sess.hasCompletedTurn = true;
        }
        this.onEvent?.(this.#buildTurnOutcome(sess, stopReason === "cancelled" ? "stopped" : "completed"));
        this.#emitProgress(sess, true);
        this.#scheduleSave(200);
      })
      .catch((err) => {
        assistantTurn.isLive = false;
        assistantTurn.wasStopped = true;
        finalizeSteps("STOPPED");
        if (sess._activeTurnToken === turnToken) {
          sess.pendingPermissions.clear();
          sess.runState = "RUN_STATE_IDLE";
          sess.currentFocus = "";
        }
        sess.stoppedMidTurn = true;
        sess.stopReason = err && err.message ? err.message : "ACP turn failed";
        sess.updateTime = new Date().toISOString();
        this.onEvent?.(this.#buildTurnOutcome(sess, "stopped"));
        this.#emitProgress(sess, true);
        this.#scheduleSave(200);
      });
  }

  async sendPrompt(convId, promptText, { model = "", effort = "", reasoningEffort = "", approvalMode = "" } = {}) {
    const sess = this.sessions.get(convId);
    if (!sess) throw new Error("ACP session not found");
    if (sess.runState === "RUN_STATE_RUNNING" || sess.runState === "RUN_STATE_CANCELLING") {
      throw Object.assign(new Error("ACP session is currently busy"), { statusCode: 409 });
    }
    // Insert optimistic user message and transition to RUNNING immediately so UI reacts on frame 0.
    const prevRunState = sess.runState;
    const prevFocus = sess.currentFocus;
    const prevStopped = sess.stoppedMidTurn;
    const prevStopReason = sess.stopReason;
    const prevUpdateTime = sess.updateTime;
    const userItem = {
      stepIndex: sess.items.length,
      kind: "user",
      timestamp: new Date().toISOString(),
      model: "",
      text: promptText,
      isLive: false,
      wasStopped: false,
      activity: null,
      filesChanged: [],
      artifacts: [],
      media: [],
    };
    sess.items.push(userItem);
    sess.runState = "RUN_STATE_RUNNING";
    sess.stoppedMidTurn = false;
    sess.stopReason = "";
    sess.currentFocus = sess.loadedInChild ? "Thinking…" : "Resuming ACP session…";
    sess.updateTime = userItem.timestamp;
    sess.context.turnCount++;
    this.#emitProgress(sess, true);

    try {
      await this.ensureSessionLoaded(sess);
      const wantModel = String(model || "").trim();
      if (wantModel && wantModel.toLowerCase() !== String(sess.activeModel || "").toLowerCase()) {
        const chosen = this.availableModels.length ? this.pickModelId(wantModel, this.availableModels) : wantModel;
        if (chosen) {
          try {
            await this.sendRequest("session/set_model", { sessionId: sess.rawSid, modelId: chosen }, 8000);
            sess.activeModel = chosen;
            if (sess.context) sess.context.activeModel = chosen;
          } catch {}
        }
      }
      const wantEff = normalizeAcpEffort(effort || reasoningEffort);
      const wantAppr = normalizeApprovalMode(approvalMode);
      const cfgChanged = (wantEff && wantEff !== sess.effort) || (wantAppr && wantAppr !== sess.approvalMode);
      if (wantEff) sess.effort = wantEff;
      if (wantAppr) sess.approvalMode = wantAppr;
      if (cfgChanged) {
        await this.#applySessionRuntimeConfig(sess, { effort: wantEff, approvalMode: wantAppr });
      }
      sess.currentFocus = "Thinking…";
      this.startPromptTurn(sess, promptText, userItem);
      return { ok: true, conversationId: convId };
    } catch (err) {
      const idx = sess.items.lastIndexOf(userItem);
      if (idx >= 0) sess.items.splice(idx, 1);
      sess.context.turnCount = Math.max(0, sess.context.turnCount - 1);
      sess.runState = prevRunState;
      sess.currentFocus = prevFocus;
      sess.stoppedMidTurn = prevStopped;
      sess.stopReason = prevStopReason;
      sess.updateTime = prevUpdateTime;
      this.#emitProgress(sess, true);
      throw err;
    }
  }

  async cancelSession(convId) {
    const sess = this.sessions.get(convId);
    if (!sess) throw new Error("ACP session not found");
    // Deny any pending permission requests so a blocked session/prompt can unwind cleanly.
    for (const [reqId] of Array.from(sess.pendingPermissions.entries())) {
      try { this.resolvePermission(convId, reqId, { cancelled: true }); } catch {}
    }
    sess.pendingPermissions.clear();
    if (sess.runState === "RUN_STATE_IDLE" || !sess.loadedInChild) {
      sess.runState = "RUN_STATE_IDLE";
      sess.currentFocus = "";
      sess.updateTime = new Date().toISOString();
      this.#emitProgress(sess, true);
      this.#scheduleSave(200);
      return { ok: true, conversationId: convId, mode: "acp_cancel" };
    }
    sess.runState = "RUN_STATE_CANCELLING";
    sess.updateTime = new Date().toISOString();
    this.#emitProgress(sess, true);
    try {
      await this.sendRequest("session/cancel", { sessionId: sess.rawSid }, 5000);
    } catch {
      // session/cancel can return no result or close quickly; resolve cleanly
    }
    // Safety fallback: if the session is still stuck in CANCELLING after 2.5s, force IDLE so it never hangs.
    const cancelToken = sess._activeTurnToken;
    const t = setTimeout(() => {
      if (sess.runState === "RUN_STATE_CANCELLING" && sess._activeTurnToken === cancelToken) {
        sess.runState = "RUN_STATE_IDLE";
        sess.currentFocus = "";
        sess.stoppedMidTurn = true;
        sess.stopReason = "Stopped by user";
        const last = sess.items[sess.items.length - 1];
        if (last && last.kind === "assistant" && last.isLive) {
          last.isLive = false;
          last.wasStopped = true;
        }
        this.#emitProgress(sess, true);
        this.#scheduleSave(200);
      }
    }, 2500);
    if (typeof t.unref === "function") t.unref();
    return { ok: true, conversationId: convId, mode: "acp_cancel" };
  }

  async updateAnnotations(convId, annotations) {
    const sess = this.sessions.get(convId);
    if (!sess) throw new Error("ACP session not found");
    if (typeof annotations.title === "string") sess.title = annotations.title;
    if (typeof annotations.pinned === "boolean") sess.pinned = annotations.pinned;
    if (typeof annotations.starred === "boolean") sess.starred = annotations.starred;
    if (typeof annotations.archived === "boolean") sess.archived = annotations.archived;
    const nextEff = typeof annotations.effort === "string" ? normalizeAcpEffort(annotations.effort) : "";
    const nextAppr = typeof annotations.approvalMode === "string" ? normalizeApprovalMode(annotations.approvalMode) : "";
    if (typeof annotations.effort === "string") sess.effort = nextEff;
    if (nextAppr) sess.approvalMode = nextAppr;
    const hasModelChange = typeof annotations.model === "string" && annotations.model.trim();
    if (hasModelChange) {
      const chosen = this.availableModels.length
        ? this.pickModelId(annotations.model.trim(), this.availableModels)
        : annotations.model.trim();
      if (chosen) {
        sess.activeModel = chosen;
        if (sess.context) sess.context.activeModel = chosen;
      }
    }
    if (hasModelChange || nextEff || nextAppr) {
      sess.updateTime = new Date().toISOString();
      this.#emitProgress(sess, true);
      this.#scheduleSave(200);
      await this.ensureSessionLoaded(sess).catch(() => {});
      if (hasModelChange && sess.activeModel) {
        await this.sendRequest("session/set_model", { sessionId: sess.rawSid, modelId: sess.activeModel }, 8000).catch(() => {});
      }
      await this.#applySessionRuntimeConfig(sess, { effort: nextEff, approvalMode: nextAppr });
    } else {
      this.#emitProgress(sess, true);
      this.#scheduleSave(200);
    }
    return { conversation: this.serializeConversationItem(sess) };
  }

  deleteSession(convId) {
    const sess = this.sessions.get(convId);
    if (!sess) return { ok: true };
    if (sess.runState === "RUN_STATE_RUNNING" && sess.loadedInChild) {
      this.sendRequest("session/cancel", { sessionId: sess.rawSid }, 2000).catch(() => {});
    }
    this.byRawSid.delete(sess.rawSid);
    this.sessions.delete(convId);
    this.#scheduleSave(150);
    return { ok: true };
  }

  deriveSessionStatus(sess) {
    if (sess.pendingPermissions.size > 0) {
      const first = sess.pendingPermissions.values().next().value;
      return {
        derivedState: "waiting_input",
        statusLabel: "Approval Needed",
        statusDetail: first ? first.title : "Approve action to continue",
        isWorking: false,
      };
    }
    if (sess.runState === "RUN_STATE_CANCELLING") {
      return {
        derivedState: "stopping",
        statusLabel: "Stopping",
        statusDetail: "Cancelling current turn…",
        isWorking: false,
      };
    }
    if (sess.runState === "RUN_STATE_RUNNING") {
      return {
        derivedState: "running",
        statusLabel: "Running",
        statusDetail: sess.currentFocus || "ACP agent active",
        isWorking: true,
      };
    }
    if (sess.stoppedMidTurn) {
      return {
        derivedState: "stopped",
        statusLabel: "Stopped",
        statusDetail: sess.stopReason || "Stopped before completing",
        isWorking: false,
      };
    }
    if (sess.hasCompletedTurn) {
      return {
        derivedState: "completed",
        statusLabel: "Completed",
        statusDetail: sess.context.totalDurationSec ? `Completed in ${sess.context.totalDurationSec}s` : "Turn completed",
        isWorking: false,
      };
    }
    return { derivedState: "idle", statusLabel: "Idle", statusDetail: "", isWorking: false };
  }

  serializeConversationItem(sess) {
    const st = this.deriveSessionStatus(sess);
    const effectiveRunState = st.derivedState === "waiting_input" ? "RUN_STATE_IDLE" : sess.runState;
    const subMap = new Map();
    const spawnedSet = new Set();
    let handoffSourceTitle = "";
    const firstUserText = String(sess.items?.find?.((it) => it?.kind === "user")?.text || "");
    if (/^Continuing work handed off from /i.test(firstUserText)) {
      const hm = firstUserText.match(/^Continuing work handed off from [^:]+:\s*"([^"]{3,160})"/i);
      if (hm && hm[1]) handoffSourceTitle = hm[1].trim();
    }
    for (const item of Array.isArray(sess.items) ? sess.items : []) {
      for (const step of Array.isArray(item?.activity?.steps) ? item.activity.steps : []) {
        if (!step) continue;
        const isAg = step.kind === "subagent" || step.kind === "browser" || step.kind === "workflow" || Boolean(step.agentAction);
        const stepCmd = String(step.commandLine || step.args || "");
        const stepOut = String(step.output || "");
        if (isAg || detectCliAgentDelegation(stepCmd, step.summary || "")) {
          const sids = extractSpawnedSessionIds(`${stepCmd}\n${step.summary || ""}\n${stepOut}`);
          for (const sid of sids) spawnedSet.add(sid);
        }
        if (!isAg) continue;
        const subId = step.subagentConvId || step.stepId || `acp-step:${subMap.size}`;
        const isRun = step.status === "RUNNING";
        const rawRole = String(step.agentRole || step.summary || "").trim();
        const isNoisyRaw = !rawRole || rawRole.startsWith("@'") || rawRole.startsWith('@"') || rawRole.includes("\n") || rawRole.length > 140;
        const cleanRole = isNoisyRaw
          ? (step.agentModel ? `${step.agentType || "Agent"} (${step.agentModel})` : (step.label || "Delegated Agent")).slice(0, 80)
          : rawRole.replace(/\s+/g, " ").slice(0, 80);
        const cleanFocus = String(step.lastOutputLine || (isNoisyRaw ? step.label : step.summary) || "").replace(/\s+/g, " ").trim().slice(0, 140);
        subMap.set(subId, {
          id: subId,
          role: cleanRole,
          typeName: step.agentType || step.kind || "agent",
          model: step.agentModel || "",
          provider: step.agentType && ["codex", "claude", "acp", "gemini"].includes(step.agentType) ? step.agentType : "gemini",
          promptPreview: String(step.agentPrompt || "").replace(/\s+/g, " ").trim().slice(0, 140),
          replySnippet: String(step.lastOutputLine || "").replace(/\s+/g, " ").trim().slice(0, 140),
          activeTool: isRun ? cleanFocus : "",
          startedMs: Number(step.startedMs || 0),
          durationSec: Number(step.durationSec || 0),
          status: isRun ? "Working" : (step.status === "ERROR" ? "Error" : "Completed"),
          derivedState: isRun ? "running" : (step.status === "ERROR" ? "error" : "idle"),
          focus: cleanFocus,
          stepCount: 0,
          updateTime: sess.updateTime || "",
        });
      }
    }
    const subagents = Array.from(subMap.values()).slice(-12);
    const liveSubagentCount = subagents.filter((x) => x.derivedState === "running").length;
    const spawnedSessionIds = Array.from(spawnedSet).slice(-16);
    return {
      id: sess.id,
      source: "acp",
      metadata: {
        createTime: sess.createTime,
        projectId: sess.projectId,
        rootConversationId: sess.parentConversationId || sess.id,
        ...(sess.parentConversationId ? { parentConversationId: sess.parentConversationId } : {}),
        ...(sess.spawnedBy ? { spawnedBy: sess.spawnedBy } : {}),
        ...(handoffSourceTitle ? { handoffSourceTitle } : {}),
      },
      annotations: {
        title: sess.title,
        pinned: Boolean(sess.pinned),
        starred: Boolean(sess.starred),
        archived: Boolean(sess.archived),
        ...(sess.activeModel ? { model: sess.activeModel } : {}),
        ...(sess.effort ? { effort: sess.effort } : {}),
        approvalMode: sess.approvalMode || "ask",
      },
      state: {
        summary: sess.summary,
        runState: effectiveRunState,
        updateTime: sess.updateTime,
      },
      telemetry: {
        currentFocus: sess.currentFocus,
        lastTool: "",
        stepCount: sess.items.length,
        activeSteps: sess.activeSteps,
        artifactCount: 0,
        mediaCount: 0,
        lastReplySnippet: sess.lastReplySnippet,
        totalTokens: sess.context.cumulativeInputTokens + sess.context.cumulativeOutputTokens,
        contextUsedTokens: sess.context.contextUsedTokens,
        contextLimitTokens: sess.context.contextLimitTokens,
        contextPct: sess.context.contextPct,
        activeModel: sess.activeModel,
        ...(subagents.length ? { subagents, subagentCount: subagents.length, liveSubagentCount } : {}),
        ...(spawnedSessionIds.length ? { spawnedSessionIds } : {}),
        ...st,
      },
    };
  }

  listConversationsAsBridgeItems(includeArchived = false) {
    const out = [];
    for (const sess of this.sessions.values()) {
      if (!includeArchived && sess.archived) continue;
      out.push(this.serializeConversationItem(sess));
    }
    return out;
  }

  search(query = "", limit = 20) {
    const term = String(query || "").toLowerCase().trim();
    if (!term) return [];
    const hits = [];
    const sorted = Array.from(this.sessions.values())
      .sort((a, b) => String(b.updateTime || "").localeCompare(String(a.updateTime || "")));
    for (const sess of sorted) {
      const textHit = [
        sess.title,
        sess.summary,
        sess.lastReplySnippet,
        sess.activeModel,
        ...(Array.isArray(sess.items) ? sess.items.map((it) => it.text || "") : []),
      ].some((s) => String(s || "").toLowerCase().includes(term));
      if (!textHit) continue;
      hits.push({
        ...this.serializeConversationItem(sess),
        provider: "gemini",
        providerLabel: "Gemini (ACP)",
      });
      if (hits.length >= limit) break;
    }
    return hits;
  }

  getTranscriptPayload(convId, { limit = 0, cursor = "" } = {}) {
    const sess = this.sessions.get(convId);
    if (!sess) throw new Error("ACP session not found");
    const st = this.deriveSessionStatus(sess);
    let slicedRaw = sess.items;
    let nextCursor = "";
    let hasMoreOlder = false;
    if (limit || cursor) {
      const pageLimit = Math.max(8, Math.min(Number(limit) || 24, 150));
      const endIdx = cursor && /^\d+$/.test(cursor) ? Math.min(sess.items.length, Number(cursor)) : sess.items.length;
      const startIdx = Math.max(0, endIdx - pageLimit);
      slicedRaw = sess.items.slice(startIdx, endIdx);
      nextCursor = startIdx > 0 ? String(startIdx) : "";
      hasMoreOlder = startIdx > 0;
    }
    const cleanItems = slicedRaw.map((it) => ({
      stepIndex: it.stepIndex,
      kind: it.kind,
      timestamp: it.timestamp,
      model: it.model,
      text: it.text,
      isLive: it.isLive,
      wasStopped: it.wasStopped,
      activity: it.activity ? {
        durationSec: it.activity.durationSec,
        exploredCount: it.activity.exploredCount,
        thoughts: [...it.activity.thoughts],
        steps: it.activity.steps.map(({ _startedMs, _fullArgs, _fullOutput, ...rest }) => ({
          ...rest,
          ...(_startedMs && !rest.startedMs ? { startedMs: _startedMs } : {}),
        })),
        events: Array.isArray(it.activity.events) ? [...it.activity.events] : [],
      } : null,
      ...(it.turnUsage ? { turnUsage: it.turnUsage } : {}),
      filesChanged: it.filesChanged,
      artifacts: it.artifacts,
      media: it.media,
    }));
    const pendingPermissions = Array.from(sess.pendingPermissions.values()).map((p) => ({
      requestId: p.requestId,
      kind: p.kind || "approval",
      title: p.title,
      toolName: p.toolName,
      description: p.description,
      questions: Array.isArray(p.questions) ? p.questions : [],
      options: p.options,
    }));
    return {
      conversation: this.serializeConversationItem(sess),
      items: cleanItems,
      nextCursor,
      hasMoreOlder,
      latestFocus: sess.currentFocus,
      activeSteps: sess.activeSteps,
      artifacts: [],
      media: [],
      links: [],
      filesChanged: Array.isArray(sess.filesChanged) ? sess.filesChanged.map((f) => ({ ...f })) : [],
      referencedPaths: Array.isArray(sess.referencedPaths) ? [...sess.referencedPaths] : [],
      backgroundTasks: [],
      subagents: [],
      pendingPermissions,
      context: { ...sess.context },
      ...st,
      totalSteps: sess.items.length,
    };
  }

  async runHeadlessBtw({ question, contextSummary = "", cwd = "" }) {
    if (!this.isInstalled()) {
      return {
        ok: false,
        needsAgyLogin: true,
        error: "Official Antigravity CLI (agy) is not installed on the host PC.",
      };
    }
    const q = String(question || "").trim();
    if (!q) {
      return { ok: false, error: "Side question is empty." };
    }
    const promptLines = [
      "Answer this isolated /btw side question directly and concisely. Do NOT modify files or run destructive commands.",
    ];
    if (contextSummary) {
      promptLines.push("", "Context of the active conversation (read-only background):", contextSummary);
    }
    promptLines.push("", `Side question: ${q}`);

    const workDir = cwd && fs.existsSync(cwd) ? cwd : path.join(HOME, ".gemini", "antigravity", "scratch");
    return new Promise((resolve) => {
      execFile(
        this.agyPath,
        ["-p", promptLines.join("\n"), "--output-format", "json", "--disable-slash-commands"],
        { cwd: workDir, timeout: 90000, windowsHide: true, maxBuffer: 2 * 1024 * 1024 },
        (err, stdout, stderr) => {
          const out = String(stdout || "").trim();
          const errStr = String(stderr || "").trim();
          if (out) {
            try {
              const parsed = JSON.parse(out);
              const u = parsed.usage || {};
              const inTok = Number(u.input_tokens || 0);
              const outTok = Number(u.output_tokens || 0);
              const cacheTok = Number(u.cache_read_tokens || 0);
              const totTok = Number(u.total_tokens || (inTok + outTok));
              if (totTok > 0) {
                this.cliUsageEvents.push({
                  ts: Date.now(),
                  model: "agy-cli-btw",
                  inputTokens: inTok,
                  outputTokens: outTok,
                  cacheReadTokens: cacheTok,
                  totalTokens: totTok,
                });
              }
              return resolve({
                ok: true,
                response: String(parsed.response || "").trim(),
                durationSeconds: Number(parsed.duration_seconds || 0),
                totalTokens: totTok,
                usage: u,
              });
            } catch {}
          }
          const combined = (errStr || (err && err.message) || out || "Failed to run agy -p").slice(0, 400);
          const needsLogin = /login|sign\s*in|auth|oauth|credentials/i.test(combined);
          resolve({ ok: false, needsAgyLogin: needsLogin, error: combined });
        }
      );
    });
  }

  getFullStepDetail(convId, stepId) {
    const sess = this.sessions.get(convId);
    if (!sess) return null;
    const target = String(stepId || "").trim();
    for (const it of sess.items || []) {
      for (const st of it.activity?.steps || []) {
        if (st.stepId === target || st.name === target) {
          return {
            stepId: target,
            name: st.name || "",
            args: st._fullArgs || st.args || "",
            output: st._fullOutput || st.output || "",
            diffSnippet: st.diffSnippet || "",
            thoughts: Array.isArray(it.activity?.thoughts) ? it.activity.thoughts.join("\n\n") : "",
          };
        }
      }
    }
    return null;
  }

  getCliUsageEvents() {
    return this.cliUsageEvents;
  }
}

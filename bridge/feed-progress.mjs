import fs from "node:fs";
import path from "node:path";

/**
 * Returns mtimeMs (> 0) if a background task log file exists under convDir/.system_generated/tasks
 * and was modified within maxAgeMs; returns 0 otherwise.
 */
export function getActiveTaskLogMtimeMs(convDir, taskId, { maxAgeMs = 900_000, nowMs = Date.now() } = {}) {
  if (!convDir || !taskId) return 0;
  try {
    const shortId = path.basename(String(taskId).trim());
    for (const p of [
      path.join(convDir, ".system_generated", "tasks", `${shortId}.log`),
      path.join(convDir, ".system_generated", "tasks", shortId),
    ]) {
      if (!fs.existsSync(p)) continue;
      const st = fs.statSync(p);
      if (st.isFile() && (nowMs - st.mtimeMs) < maxAgeMs) {
        return Math.round(st.mtimeMs);
      }
    }
  } catch {}
  return 0;
}

/**
 * Inspects parsed transcript tail rows for unfinished non-daemon background tasks
 * whose task logs are still active on disk (even after an intermediate status reply).
 */
export function detectRunningDesktopBackgroundTasks(
  parsedRows,
  {
    convDir = "",
    formatToolPresentGerund = null,
    maxAgeMs = 900_000,
    nowMs = Date.now(),
  } = {},
) {
  const rows = Array.isArray(parsedRows) ? parsedRows : [];
  if (!rows.length) return { runningTasks: [], latestTaskMtimeMs: 0 };

  const taskDoneSet = new Set();
  const candidates = [];
  let pendingToolCalls = [];
  let lastCancelIdx = -1;

  for (let i = 0; i < rows.length; i++) {
    const row = rows[i];
    if (!row || typeof row !== "object") continue;

    if (row.type === "SYSTEM_MESSAGE" && typeof row.content === "string") {
      let matchedDone = false;
      for (const doneMatch of row.content.matchAll(/Task id "([^"]+)" (?:finished|was cancell?ed) with result:/g)) {
        if (doneMatch[1]) {
          taskDoneSet.add(doneMatch[1].trim());
          matchedDone = true;
        }
      }
      if (matchedDone) continue;
      if (
        /\b(turn|run|execution|request)\s+(was\s+)?(interrupted|cancelled|canceled|aborted|stopped)\b/i.test(row.content)
      ) {
        lastCancelIdx = i;
        pendingToolCalls = [];
      }
      continue;
    }

    if (row.type === "PLANNER_RESPONSE") {
      pendingToolCalls = Array.isArray(row.tool_calls) ? row.tool_calls.slice() : [];
      continue;
    }

    if (row.type === "GENERIC") {
      if (row.status === "DONE" && typeof row.content === "string") {
        const cancelMatch = row.content.match(/Task "([^"]+)" cancell?ed\./i);
        if (cancelMatch && cancelMatch[1]) {
          taskDoneSet.add(cancelMatch[1].trim());
        }
      }
      const paired = pendingToolCalls.shift();
      if (!paired || !paired.name || paired.name === "update_focus" || paired.name === "update_steps") {
        continue;
      }
      if (row.status === "RUNNING" && typeof row.content === "string") {
        const tm = row.content.match(/task id:\s*([^\s\n]+)/i);
        if (tm && tm[1]) {
          const args = paired?.args || {};
          const rawDaemon = typeof args.IsDaemon === "string"
            ? args.IsDaemon.trim().replace(/^["']|["']$/g, "").toLowerCase()
            : args.IsDaemon;
          const isDaemon = Boolean(rawDaemon === true || rawDaemon === "true");
          if (!isDaemon) {
            const detail = paired && typeof formatToolPresentGerund === "function"
              ? formatToolPresentGerund(paired.name, args)
              : "";
            candidates.push({
              taskId: tm[1].trim(),
              rowIndex: i,
              focus: detail || "Running background task",
            });
          }
        }
      }
    }
  }

  const runningTasks = [];
  let latestTaskMtimeMs = 0;
  for (const cand of candidates) {
    if (cand.rowIndex <= lastCancelIdx || taskDoneSet.has(cand.taskId)) continue;
    const mtimeMs = getActiveTaskLogMtimeMs(convDir, cand.taskId, { maxAgeMs, nowMs });
    if (mtimeMs > 0) {
      runningTasks.push({ taskId: cand.taskId, focus: cand.focus, mtimeMs });
      if (mtimeMs > latestTaskMtimeMs) latestTaskMtimeMs = mtimeMs;
    }
  }

  return { runningTasks, latestTaskMtimeMs };
}

/**
 * Coordinates cache invalidation, debounced filesystem watchers, and live
 * telemetry enrichment so the Home conversation list reflects progress in
 * real time across Gemini, Codex, and Claude Code.
 */
export function createFeedCoordinator({
  readChatFeed,
  sseHub,
  desktopFeedPreviews = null,
  quickCache = null,
} = {}) {
  const pendingTimers = new Map();
  const recentlyTouchedIds = new Map();

  function markRecentlyTouched(convId) {
    if (!convId) return;
    const now = Date.now();
    recentlyTouchedIds.set(convId, now);
    if (recentlyTouchedIds.size > 64) {
      for (const [k, ts] of recentlyTouchedIds) {
        if (now - ts > 600_000) recentlyTouchedIds.delete(k);
      }
    }
  }

  function isRecentlyTouched(convId, maxAgeMs = 120_000) {
    if (!convId) return false;
    const ts = recentlyTouchedIds.get(convId);
    if (!ts) return false;
    if ((Date.now() - ts) > maxAgeMs) {
      recentlyTouchedIds.delete(convId);
      return false;
    }
    return true;
  }

  function invalidateScope(convId = "", scopePrefix = "") {
    if (!readChatFeed) return;
    if (scopePrefix) {
      readChatFeed.invalidate(scopePrefix);
      return;
    }
    if (convId && typeof convId === "string") {
      if (convId.startsWith("provider:native:codex:") || convId.startsWith("provider:codex:")) {
        readChatFeed.invalidate("codex:");
        return;
      }
      if (convId.startsWith("provider:native:claude:") || convId.startsWith("provider:claude:")) {
        readChatFeed.invalidate("claude:");
        return;
      }
      if (convId.startsWith("acp:")) {
        return;
      }
      readChatFeed.invalidate("desktop:");
      return;
    }
    readChatFeed.invalidate();
  }

  function handleBridgeEvent(ev) {
    if (!ev || !ev.type) return;
    if (
      ev.type === "conversations_dirty"
      || ev.type === "turn_completed"
      || ev.type === "permission_request"
      || ev.type === "commands_changed"
    ) {
      invalidateScope(ev.convId || "");
    }
    sseHub?.emit(ev.type, ev);
  }

  function notifyListChanged(convId = "", { scopePrefix = "", extraEvents = [] } = {}) {
    invalidateScope(convId, scopePrefix);
    for (const evt of extraEvents) {
      sseHub?.emit(evt, { convId });
    }
    sseHub?.emit("conversations_dirty", { convId });
  }

  function scheduleDebouncedWatchFire(key, delayMs, fn) {
    if (pendingTimers.has(key)) return;
    const timer = setTimeout(() => {
      pendingTimers.delete(key);
      try { fn(); } catch {}
    }, delayMs);
    if (typeof timer.unref === "function") timer.unref();
    pendingTimers.set(key, timer);
  }

  function watchDirectory({
    dir,
    scopePrefix,
    extractConvId = null,
    emitTranscriptDirty = false,
    delayMs = 220,
    shouldInvalidateFeed = null,
    onChange = null,
  }) {
    if (!dir || !fs.existsSync(dir)) return null;
    try {
      const watcher = fs.watch(dir, { recursive: true }, (_eventType, filename) => {
        const rel = String(filename || "").replace(/\\/g, "/");
        if (!rel) return;
        const convId = extractConvId ? extractConvId(rel) : "";
        if (extractConvId && !convId) return;
        const debounceKey = `${scopePrefix}:${convId || "_all"}`;
        scheduleDebouncedWatchFire(debounceKey, delayMs, () => {
          const allowInvalidate = typeof shouldInvalidateFeed === "function"
            ? Boolean(shouldInvalidateFeed(convId, rel))
            : true;
          if (convId) {
            desktopFeedPreviews?.delete(convId);
            quickCache?.delete(convId);
            markRecentlyTouched(convId);
          }
          if (onChange) onChange(convId, rel);
          if (allowInvalidate) {
            readChatFeed?.invalidate(scopePrefix);
          }
          if (emitTranscriptDirty && convId) {
            sseHub?.emit("transcript_dirty", { convId });
          }
          if (allowInvalidate) {
            sseHub?.emit("conversations_dirty", { convId, scope: scopePrefix.replace(/:$/, "") });
          }
        });
      });
      watcher.on("error", () => {});
      if (typeof watcher.unref === "function") watcher.unref();
      return watcher;
    } catch {
      return null;
    }
  }

  return {
    invalidateScope,
    handleBridgeEvent,
    notifyListChanged,
    watchDirectory,
    markRecentlyTouched,
    isRecentlyTouched,
    recentlyTouchedIds,
  };
}

/**
 * Enriches Antigravity desktop conversations with live quick telemetry.
 * Runs `parseQuick` (stat-signature cached) for running sessions, already cached
 * rows, and the top `maxQuickParse` rows so status badges, step counts, and focus
 * text are never overwritten by generic fallback metadata.
 */
export function enrichDesktopConversations(
  convs,
  {
    parseQuick,
    deriveStatusMetadata,
    quickCache,
    desktopFeedPreviews,
    providerAnnotations,
    extraConvIds = null,
    maxQuickParse = 24,
    nowMs = Date.now(),
  },
) {
  const list = Array.isArray(convs) ? convs : [];
  return list.map((c, idx) => {
    const runState = c?.state?.runState || "RUN_STATE_IDLE";
    const isLive = runState === "RUN_STATE_RUNNING" || runState === "RUN_STATE_CANCELLING";
    const extraTs = extraConvIds?.get ? extraConvIds.get(c.id) : 0;
    const isRecentlyTouched = Boolean(extraTs && (nowMs - extraTs) < 600_000);
    const shouldParseQuick = typeof parseQuick === "function"
      && (isLive || isRecentlyTouched || idx < maxQuickParse || Boolean(quickCache?.has(c.id)));
    let parsedQuick = shouldParseQuick ? parseQuick(c.id, runState) : quickCache?.get(c.id)?.result;
    let effectiveRunState = runState;
    let effectiveUpdateTime = c?.state?.updateTime || "";
    const lsUpdateMs = effectiveUpdateTime ? Date.parse(effectiveUpdateTime) : 0;

    // Overlay fresher local transcript/task mtime & activity when slow desktop LS snapshot lags behind disk.
    if (parsedQuick?.logMtimeMs && (!lsUpdateMs || parsedQuick.logMtimeMs > lsUpdateMs + 1500)) {
      effectiveUpdateTime = new Date(parsedQuick.logMtimeMs).toISOString();
      if (
        effectiveRunState === "RUN_STATE_IDLE"
        && parsedQuick.isPendingTurnActivity
        && (nowMs - parsedQuick.logMtimeMs) < 90_000
      ) {
        effectiveRunState = "RUN_STATE_RUNNING";
        parsedQuick = parseQuick(c.id, effectiveRunState);
      }
    }
    if (effectiveRunState === "RUN_STATE_IDLE" && (parsedQuick?.derivedState === "running" || parsedQuick?.isWorking)) {
      effectiveRunState = "RUN_STATE_RUNNING";
    }
    if (parsedQuick?.derivedState === "waiting_input" || parsedQuick?.derivedState === "waiting_question" || parsedQuick?.derivedState === "waiting_permission") {
      effectiveRunState = "RUN_STATE_IDLE";
    }

    const baseQuick = parsedQuick
      ? { ...parsedQuick }
      : { ...deriveStatusMetadata(effectiveRunState, {}) };
    delete baseQuick.logMtimeMs;
    delete baseQuick.isPendingTurnActivity;

    const cachedPreview = desktopFeedPreviews?.get(c.id)?.preview || "";
    if (!baseQuick.lastReplySnippet && cachedPreview) {
      baseQuick.lastReplySnippet = cachedPreview;
    }

    const desktopAnn = providerAnnotations?.get(c.id) || {};
    if (desktopAnn.model) {
      baseQuick.activeModel = desktopAnn.model;
    }

    const hasAnnOverrides = Boolean(desktopAnn.model || desktopAnn.effort || desktopAnn.approvalMode);
    const nextState = (c?.state && (effectiveUpdateTime !== (c.state.updateTime || "") || effectiveRunState !== runState))
      ? { ...c.state, runState: effectiveRunState, updateTime: effectiveUpdateTime }
      : c?.state;
    return {
      ...c,
      ...(nextState ? { state: nextState } : {}),
      provider: c.provider || "gemini",
      providerLabel: c.providerLabel || "Gemini",
      source: "desktop",
      ...(hasAnnOverrides
        ? {
            annotations: {
              ...(c.annotations || {}),
              ...(desktopAnn.model ? { model: desktopAnn.model } : {}),
              ...(desktopAnn.effort ? { effort: desktopAnn.effort } : {}),
              ...(desktopAnn.approvalMode ? { approvalMode: desktopAnn.approvalMode } : {}),
            },
          }
        : {}),
      telemetry: baseQuick,
    };
  });
}

function normalizeOrchestratorTitle(raw) {
  return String(raw || "")
    .replace(/\s*\u00b7\s*(ACP|Codex|Claude|Gemini|Follow-up)\s*$/i, "")
    .replace(/\s*-\s*(ACP|Codex|Claude|Gemini|Follow-up)\s*$/i, "")
    .replace(/\s+/g, " ")
    .trim()
    .toLowerCase();
}

/**
 * Links orchestrated child conversations (handoffs, forks, ACP chats, subagent threads)
 * to their parentConversationId so the client can render clean collapsible accordions.
 * Also auto-links legacy handed-off / follow-up chats whose summary names their parent.
 */
export function linkOrchestratedConversations(convs, providerAnnotations = null) {
  const list = Array.isArray(convs) ? convs : [];
  const byId = new Map();
  const byRawId = new Map();
  const out = list.map((c) => {
    if (!c || typeof c !== "object") return c;
    const ann = providerAnnotations?.get?.(c.id) || {};
    const existingParent = String(
      c.metadata?.parentConversationId
      || ann.parentConversationId
      || (c.metadata?.rootConversationId && c.metadata.rootConversationId !== c.id ? c.metadata.rootConversationId : "")
      || "",
    ).trim();
    const existingSpawn = String(c.metadata?.spawnedBy || ann.spawnedBy || "").trim();
    const copy = {
      ...c,
      metadata: {
        ...(c.metadata || {}),
        ...(existingParent && existingParent !== c.id ? { parentConversationId: existingParent } : {}),
        ...(existingSpawn ? { spawnedBy: existingSpawn } : {}),
      },
      ...(c.telemetry ? { telemetry: { ...c.telemetry } } : {}),
    };
    if (copy.id) {
      byId.set(copy.id, copy);
      byRawId.set(String(copy.id).toLowerCase(), copy);
      if (copy.id.startsWith("acp:")) byRawId.set(copy.id.slice(4).toLowerCase(), copy);
    }
    if (copy.rawId) byRawId.set(String(copy.rawId).toLowerCase(), copy);
    return copy;
  });

  // 1) Cross-provider orchestration linking via spawnedSessionIds (Desktop/ACP launching Codex/Claude CLI threads)
  const claimsByChildId = new Map(); // child.id -> [{ parent, parentCreateMs, parentUpdMs }]
  for (const p of out) {
    const sids = Array.isArray(p?.telemetry?.spawnedSessionIds) ? p.telemetry.spawnedSessionIds : [];
    if (!p?.id || !sids.length) continue;
    const pCreateMs = Date.parse(p.metadata?.createTime || p.state?.updateTime || "") || 0;
    const pUpdMs = Date.parse(p.state?.updateTime || p.metadata?.createTime || "") || 0;
    for (const rawSid of sids) {
      const child = byRawId.get(String(rawSid || "").toLowerCase());
      if (!child || child.id === p.id || child.metadata?.parentConversationId) continue;
      let bucket = claimsByChildId.get(child.id);
      if (!bucket) {
        bucket = [];
        claimsByChildId.set(child.id, bucket);
      }
      if (!bucket.some((b) => b.parent.id === p.id)) {
        bucket.push({ parent: p, parentCreateMs: pCreateMs, parentUpdMs: pUpdMs });
      }
    }
  }

  const promotedSessionsByParent = new Map(); // parent.id -> Set(lowercase child rawId)
  for (const [childId, claims] of claimsByChildId.entries()) {
    const child = byId.get(childId);
    if (!child || child.metadata?.parentConversationId || !claims.length) continue;
    const childCreateMs = Date.parse(child.metadata?.createTime || child.state?.updateTime || "") || 0;
    claims.sort((a, b) => {
      // Prefer the original orchestrator created before the child chat was created
      const aBefore = (childCreateMs && a.parentCreateMs && a.parentCreateMs <= childCreateMs + 120_000) ? 0 : 1;
      const bBefore = (childCreateMs && b.parentCreateMs && b.parentCreateMs <= childCreateMs + 120_000) ? 0 : 1;
      if (aBefore !== bBefore) return aBefore - bBefore;
      if (aBefore === 0) return b.parentCreateMs - a.parentCreateMs; // closest creator before child
      return b.parentUpdMs - a.parentUpdMs;
    });
    const best = claims[0]?.parent;
    if (best && best.id !== child.id) {
      child.metadata.parentConversationId = best.id;
      if (!child.metadata.spawnedBy) child.metadata.spawnedBy = "orchestrator";
      if (child.rawId) {
        let pSet = promotedSessionsByParent.get(best.id);
        if (!pSet) {
          pSet = new Set();
          promotedSessionsByParent.set(best.id, pSet);
        }
        pSet.add(String(child.rawId).toLowerCase());
      }
    }
  }

  // Deduplicate synthetic cli: subagents that were promoted to real linked child conversations
  for (const p of out) {
    const promoted = p?.id ? promotedSessionsByParent.get(p.id) : null;
    if (promoted && promoted.size && Array.isArray(p.telemetry?.subagents)) {
      const kept = p.telemetry.subagents.filter((sa) => {
        if (sa?.sessionId && promoted.has(String(sa.sessionId).toLowerCase())) return false;
        return true;
      });
      p.telemetry.subagents = kept;
      p.telemetry.subagentCount = kept.length;
      p.telemetry.liveSubagentCount = kept.filter((s) => s.derivedState === "running").length;
    }
  }

  // 2) Index normalized titles -> candidate parent conversations (for handoffs & follow-ups)
  const byNormTitle = new Map();
  for (const c of out) {
    if (!c?.id) continue;
    const normTitle = normalizeOrchestratorTitle(c.annotations?.title || "");
    if (!normTitle || normTitle.length < 3) continue;
    let bucket = byNormTitle.get(normTitle);
    if (!bucket) {
      bucket = [];
      byNormTitle.set(normTitle, bucket);
    }
    bucket.push(c);
  }

  for (const c of out) {
    if (!c?.id || c.metadata?.parentConversationId) continue;
    const summary = String(c.state?.summary || "").trim();
    const isHandoffSummary = /^Continuing work handed off from /i.test(summary);
    const isFollowupSummary = /^Continuing from (?:ACP )?conversation "/i.test(summary);
    if (!isHandoffSummary && !isFollowupSummary) continue;

    let matchedParentId = "";
    const idMatch = summary.match(/\(((?:acp:|provider:native:(?:codex|claude):|[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})[^)]*)\)/i);
    if (idMatch && idMatch[1] && idMatch[1] !== c.id && byId.has(idMatch[1])) {
      matchedParentId = idMatch[1];
    }

    if (!matchedParentId) {
      const quoted = summary.match(/"([^"]{3,160})(?:"|$)/);
      const candTitles = [
        c.metadata?.handoffSourceTitle ? normalizeOrchestratorTitle(c.metadata.handoffSourceTitle) : "",
        quoted ? normalizeOrchestratorTitle(quoted[1]) : "",
        normalizeOrchestratorTitle(c.annotations?.title || ""),
      ].filter((t) => t && t.length >= 3);

      const childCreateMs = Date.parse(c.metadata?.createTime || c.state?.updateTime || "") || 0;
      for (const nt of candTitles) {
        let candidates = (byNormTitle.get(nt) || []).filter((p) => p.id !== c.id);
        if (!candidates.length && nt.length >= 16) {
          // Handle 140-char truncated handoff titles by prefix match
          candidates = out.filter((p) => {
            if (!p?.id || p.id === c.id) return false;
            const pNorm = normalizeOrchestratorTitle(p.annotations?.title || "");
            return pNorm.length >= nt.length && pNorm.startsWith(nt);
          });
        }
        if (!candidates.length) continue;
        candidates.sort((a, b) => {
          const aIsHandoff = /^Continuing work handed off from /i.test(String(a.state?.summary || "")) ? 1 : 0;
          const bIsHandoff = /^Continuing work handed off from /i.test(String(b.state?.summary || "")) ? 1 : 0;
          if (aIsHandoff !== bIsHandoff) return aIsHandoff - bIsHandoff;
          const aSameSrc = (a.source === c.source) ? 1 : 0;
          const bSameSrc = (b.source === c.source) ? 1 : 0;
          if (aSameSrc !== bSameSrc) return aSameSrc - bSameSrc;
          const aMs = Date.parse(a.metadata?.createTime || a.state?.updateTime || "") || 0;
          const bMs = Date.parse(b.metadata?.createTime || b.state?.updateTime || "") || 0;
          const aEarlier = (childCreateMs && aMs && aMs <= childCreateMs) ? 0 : 1;
          const bEarlier = (childCreateMs && bMs && bMs <= childCreateMs) ? 0 : 1;
          if (aEarlier !== bEarlier) return aEarlier - bEarlier;
          return bMs - aMs;
        });
        if (candidates[0]?.id) {
          matchedParentId = candidates[0].id;
          break;
        }
      }
    }

    if (matchedParentId && matchedParentId !== c.id) {
      c.metadata.parentConversationId = matchedParentId;
      if (!c.metadata.spawnedBy) {
        c.metadata.spawnedBy = isHandoffSummary ? "handoff" : "fork";
      }
    }
  }

  // 3) Break any accidental cycles & strip internal linkage scratch fields
  for (const c of out) {
    if (!c?.id) continue;
    if (c.metadata?.handoffSourceTitle) delete c.metadata.handoffSourceTitle;
    if (c.telemetry?.spawnedSessionIds) delete c.telemetry.spawnedSessionIds;
    if (Array.isArray(c.telemetry?.subagents)) {
      for (const sa of c.telemetry.subagents) {
        if (sa && Object.hasOwn(sa, "sessionId")) delete sa.sessionId;
      }
    }
    if (!c.metadata?.parentConversationId) continue;
    const seen = new Set([c.id]);
    let cur = c.metadata.parentConversationId;
    while (cur) {
      if (seen.has(cur)) {
        delete c.metadata.parentConversationId;
        break;
      }
      seen.add(cur);
      const next = byId.get(cur);
      cur = next?.metadata?.parentConversationId || "";
    }
  }

  return out;
}

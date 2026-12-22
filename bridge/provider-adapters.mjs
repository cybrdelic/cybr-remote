import fs from "node:fs";
import path from "node:path";
import { cleanTitle, listProviderCommands } from "./conversation-tools.mjs";
import { formatAttachmentsPrompt, getProviderKind, isNativeCodexId, safeConvDirName, splitAttachmentInputs } from "./workspace-files.mjs";
import { formatQuestionReplyText, warnOnError } from "./shared-utils.mjs";

async function resolvePermissionWithFallback(adapter, id, body, resolveLive) {
  try {
    return await resolveLive();
  } catch (err) {
    const status = err?.statusCode || 0;
    const canFallback = !body?.cancelled && Boolean(body?.fallbackToMessage);
    const replyText = canFallback ? formatQuestionReplyText(body?.answers, body?.formattedAnswer) : "";
    if ((status === 404 || status === 409) && replyText) {
      await adapter.sendMessage(id, { prompt: replyText });
      return {
        ok: true,
        resolvedPopup: false,
        queuedMessage: true,
        notice: "Sent answer in conversation.",
      };
    }
    throw err;
  }
}

/**
 * Unified provider adapter registry removing scattered codex/claude/acp/desktop switches
 * from HTTP route handlers and background queue orchestration.
 */
export function createProviderRegistry({
  codexManager,
  claudeManager,
  acpManager,
  nativeProviderHistory,
  providerAnnotations,
  providerSettings = null,
  messageQueue,
  ensureConfiguredManager,
  workspaceTools,
  desktopConvCache,
  desktopFeedPreviews,
  pendingDesktopSends = null,
  localGeminiHistory,
  idleGemHttpCache,
  quickCache,
  transcriptCache,
  logParseCache,
  readChatFeed,
  feedCoordinator,
  sseHub,
  brainRoot,
  scratchRoot,
  homeDir,
  callConversationService,
  runAgentApi,
  sendDesktopUser,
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
}) {
  function ensureNative(kind) {
    ensureConfiguredManager(kind);
    return kind === "codex" ? codexManager : claudeManager;
  }

  const codexAdapter = {
    kind: "codex",
    label: "Codex",
    async isReadyForQueue(id) {
      if (!codexManager.isConfigured()) return false;
      const rawId = codexManager.rawByConvId.get(id);
      const live = rawId ? codexManager.liveByRawId.get(rawId) : null;
      if (live?.running || (live?.pendingPermissions?.size || 0) > 0) return false;
      const tr = await codexManager.getTranscriptPayload(id, { limit: 6 }).catch((e) => { warnOnError("codex:queue", e); return null; });
      if (!tr) return false;
      return !tr.isWorking && !(tr.pendingPermissions?.length)
        && !["running", "waiting_permission", "waiting_question"].includes(tr.derivedState);
    },
    sendMessage(id, { prompt, attachments, model, effort, reasoningEffort, approvalMode, mode }) {
      ensureNative("codex");
      const split = splitAttachmentInputs(attachments);
      return codexManager.sendMessage(id, {
        text: prompt + formatAttachmentsPrompt(split.codexPromptFiles),
        model,
        reasoningEffort: effort || reasoningEffort || "",
        approvalMode,
        images: split.codexImages,
        mode: mode || "send",
      });
    },
    async stopTurn(id) {
      ensureNative("codex");
      return codexManager.stopTurn(id);
    },
    resolvePermission(id, body) {
      ensureNative("codex");
      return resolvePermissionWithFallback(this, id, body, () => codexManager.resolvePermission(id, body.requestId, body));
    },
    async sendTranscript(req, res, id, { cursor, limit, compact }) {
      if (codexManager.isConfigured()) {
        const payload = await codexManager.getTranscriptPayload(id, { cursor, limit });
        delete payload.referencedPaths;
        payload.queue = messageQueue.getQueue(id);
        return sendTranscriptResp(res, req, id, payload, {
          allowEtag: !cursor,
          cacheKey: `codex:${limit || 10}:${compact ? 1 : 0}`,
          compact,
        });
      }
      res.setHeader("Cache-Control", "no-store");
      const ro = await nativeProviderHistory.read(id, { cursor });
      return ro
        ? sendJson(res, 200, { ...ro, queue: messageQueue.getQueue(id) })
        : sendJson(res, 404, { error: "Codex transcript unavailable." });
    },
    async getCommands(id, { includeRevertPoints = true } = {}) {
      const revertPoints = includeRevertPoints && codexManager.isConfigured()
        ? await codexManager.getRevertPoints(id).catch(() => [])
        : [];
      return listProviderCommands({ provider: "codex", revertPoints });
    },
    async runCommand(id, cmd, body) {
      ensureNative("codex");
      if (cmd === "compact") return codexManager.compactThread(id);
      if (cmd === "revert") return codexManager.revertThread(id, { beforeTurnId: body.beforeTurnId || body.turnId || "" });
      if (cmd === "review") {
        return codexManager.reviewThread(id, {
          delivery: body.delivery || "inline",
          scope: body.scope || "uncommitted",
          branch: body.branch || "",
          commitSha: body.commitSha || "",
          instructions: body.instructions || body.args || "",
        });
      }
      throw Object.assign(new Error(`Unknown command: /${cmd}`), { statusCode: 400 });
    },
    async getSubagents(id) {
      if (!codexManager.isConfigured()) return [];
      const tr = await codexManager.getTranscriptPayload(id, { limit: 25 }).catch(() => ({ subagents: [] }));
      return tr.subagents || [];
    },
    async getSubagentTranscript(id, subId) {
      const payload = await codexManager.getTranscriptPayload(isNativeCodexId(subId) ? subId : `provider:native:codex:${subId}`, { limit: 60 });
      delete payload.referencedPaths;
      return payload;
    },
    async getFullStepDetail(id, stepId) {
      if (!codexManager.isConfigured()) return null;
      return codexManager.getFullStepDetail(id, stepId);
    },
    async updateAnnotations(id, annotations, rawBody) {
      ensureNative("codex");
      if (typeof rawBody.title === "string") await codexManager.renameThread(id, rawBody.title);
      if (typeof rawBody.archived === "boolean") await codexManager.setArchived(id, rawBody.archived);
      const cfg = await codexManager.setSessionConfig(id, annotations);
      const saved = providerAnnotations.update(id, annotations);
      readChatFeed.invalidate("codex:");
      sseHub.emit("transcript_dirty", { convId: id });
      sseHub.emit("conversations_dirty", { convId: id });
      return { ok: true, annotations: { ...(cfg?.annotations || {}), ...saved } };
    },
    async deleteConversation(id) {
      ensureNative("codex");
      const out = await codexManager.deleteThread(id);
      messageQueue.clearQueue(id);
      readChatFeed.invalidate("codex:");
      sseHub.emit("conversations_dirty", { convId: id });
      return out;
    },
    async forkFollowup(id, body) {
      ensureNative("codex");
      const promptText = String(body.prompt || "").trim();
      const split = splitAttachmentInputs(body.attachments);
      const forked = await codexManager.forkThread(id, { model: body.model || "" });
      if (forked?.conversationId) {
        providerAnnotations.update(forked.conversationId, { parentConversationId: id, spawnedBy: "fork" });
      }
      if (promptText || split.allPaths.length) {
        await codexManager.sendMessage(forked.conversationId, {
          text: promptText + formatAttachmentsPrompt(split.codexPromptFiles),
          model: body.model || "",
          reasoningEffort: body.effort || body.reasoningEffort || providerSettings?.resolveEffort?.("codex") || "",
          approvalMode: body.approvalMode || providerSettings?.resolveApprovalMode?.("codex") || "",
          images: split.codexImages,
        });
      }
      readChatFeed.invalidate();
      sseHub.emit("conversations_dirty", { convId: forked.conversationId });
      return forked;
    },
    async buildBtwContext(id) {
      if (!codexManager.isConfigured()) return { contextSummary: "", cwd: scratchRoot };
      const ws = await codexManager.getWorkspaceRoot(id).catch(() => "");
      const cwd = ws && fs.existsSync(ws) ? ws : scratchRoot;
      const tr = await codexManager.getTranscriptPayload(id, { limit: 8 }).catch(() => null);
      const contextSummary = tr?.conversation
        ? `Title: ${tr.conversation.annotations.title}${tr.conversation.telemetry.lastReplySnippet ? "\nLatest reply: " + tr.conversation.telemetry.lastReplySnippet : ""}`
        : "";
      return { contextSummary, cwd };
    },
    async getHandoffSource(id) {
      if (!codexManager.isConfigured()) return null;
      const tr = await codexManager.getTranscriptPayload(id);
      return {
        title: tr?.conversation?.annotations?.title || id,
        model: tr?.conversation?.metadata?.model || "",
        projectId: "",
        transcript: tr,
      };
    },
  };

  const claudeAdapter = {
    kind: "claude",
    label: "Claude Code",
    async isReadyForQueue(id) {
      if (!claudeManager.isConfigured()) return false;
      const rawId = claudeManager.rawByConvId.get(id);
      const live = rawId ? claudeManager.liveByRawId.get(rawId) : null;
      if (live?.running || (live?.pendingPermissions?.size || 0) > 0) return false;
      const tr = await claudeManager.getTranscriptPayload(id, { limit: 12 }).catch((e) => { warnOnError("claude:queue", e); return null; });
      if (!tr) return false;
      return !tr.isWorking && !(tr.pendingPermissions?.length)
        && !["running", "waiting_permission", "waiting_question"].includes(tr.derivedState);
    },
    sendMessage(id, { prompt, attachments, model, effort, reasoningEffort, approvalMode }) {
      ensureNative("claude");
      const split = splitAttachmentInputs(attachments);
      return claudeManager.sendMessage(id, {
        text: prompt + formatAttachmentsPrompt(split.claudePromptFiles),
        model,
        reasoningEffort: effort || reasoningEffort || "",
        approvalMode,
        images: split.claudeImages,
      });
    },
    async stopTurn(id) {
      ensureNative("claude");
      return claudeManager.stopTurn(id);
    },
    resolvePermission(id, body) {
      ensureNative("claude");
      return resolvePermissionWithFallback(this, id, body, () => claudeManager.resolvePermission(id, body.requestId, body));
    },
    async sendTranscript(req, res, id, { cursor, limit, compact }) {
      if (claudeManager.isConfigured()) {
        const payload = await claudeManager.getTranscriptPayload(id, { cursor, limit });
        delete payload.referencedPaths;
        payload.queue = messageQueue.getQueue(id);
        return sendTranscriptResp(res, req, id, payload, {
          allowEtag: !cursor,
          cacheKey: `claude:${limit || 80}:${compact ? 1 : 0}`,
          compact,
        });
      }
      res.setHeader("Cache-Control", "no-store");
      const ro = await nativeProviderHistory.read(id, { cursor });
      return ro
        ? sendJson(res, 200, { ...ro, queue: messageQueue.getQueue(id) })
        : sendJson(res, 404, { error: "Claude transcript unavailable." });
    },
    async getCommands(id) {
      const claudeCommands = claudeManager.isConfigured() ? await claudeManager.getSupportedCommands(id).catch(() => []) : [];
      return listProviderCommands({ provider: "claude", claudeCommands });
    },
    async runCommand(id, cmd, body) {
      ensureNative("claude");
      if (cmd === "compact") return claudeManager.compactSession(id);
      if (cmd === "revert") throw Object.assign(new Error("/revert is supported on Codex threads."), { statusCode: 400 });
      if (cmd === "review") {
        const prompt = body.args
          ? `Review these changes carefully and summarize bugs, edge cases, and fixes:\n${body.args}`
          : "Review all uncommitted git changes in this repository and summarize issues, bugs, and suggested fixes.";
        return { ok: true, command: "review", dispatched: await this.sendMessage(id, { prompt }) };
      }
      const dispatched = await this.sendMessage(id, {
        prompt: `/${cmd}${String(body.args || "").trim() ? ` ${String(body.args).trim()}` : ""}`,
      });
      return { ok: true, command: cmd, dispatched };
    },
    async getSubagents(id) {
      return claudeManager.isConfigured() ? claudeManager.getSubagents(id) : [];
    },
    async getSubagentTranscript(id, subId) {
      return claudeManager.getSubagentTranscript(id, subId);
    },
    async getFullStepDetail(id, stepId) {
      if (!claudeManager.isConfigured()) return null;
      return claudeManager.getFullStepDetail(id, stepId);
    },
    async updateAnnotations(id, annotations, rawBody) {
      ensureNative("claude");
      if (typeof rawBody.title === "string") await claudeManager.renameSession(id, rawBody.title);
      if (typeof rawBody.archived === "boolean") await claudeManager.setArchived(id, rawBody.archived);
      const cfg = await claudeManager.setSessionConfig(id, annotations);
      const saved = providerAnnotations.update(id, annotations);
      readChatFeed.invalidate("claude:");
      sseHub.emit("transcript_dirty", { convId: id });
      sseHub.emit("conversations_dirty", { convId: id });
      return { ok: true, annotations: { ...(cfg?.annotations || {}), ...saved } };
    },
    async deleteConversation(id) {
      ensureNative("claude");
      const out = await claudeManager.deleteSession(id);
      messageQueue.clearQueue(id);
      readChatFeed.invalidate("claude:");
      sseHub.emit("conversations_dirty", { convId: id });
      return out;
    },
    async forkFollowup(id, body) {
      ensureNative("claude");
      const promptText = String(body.prompt || "").trim();
      const split = splitAttachmentInputs(body.attachments);
      const forked = await claudeManager.forkSession(id, { title: body.title || "" });
      if (forked?.conversationId) {
        providerAnnotations.update(forked.conversationId, { parentConversationId: id, spawnedBy: "fork" });
      }
      if (promptText || split.allPaths.length) {
        await claudeManager.sendMessage(forked.conversationId, {
          text: promptText + formatAttachmentsPrompt(split.claudePromptFiles),
          model: body.model || "",
          reasoningEffort: body.effort || body.reasoningEffort || providerSettings?.resolveEffort?.("claude") || "",
          approvalMode: body.approvalMode || providerSettings?.resolveApprovalMode?.("claude") || "",
          images: split.claudeImages,
        });
      }
      readChatFeed.invalidate();
      sseHub.emit("conversations_dirty", { convId: forked.conversationId });
      return forked;
    },
    async buildBtwContext(id) {
      if (!claudeManager.isConfigured()) return { contextSummary: "", cwd: scratchRoot };
      const ws = await claudeManager.getWorkspaceRoot(id).catch(() => "");
      const cwd = ws && fs.existsSync(ws) ? ws : scratchRoot;
      const tr = await claudeManager.getTranscriptPayload(id, { limit: 16 }).catch(() => null);
      const contextSummary = tr?.conversation
        ? `Title: ${tr.conversation.annotations.title}${tr.conversation.telemetry.lastReplySnippet ? "\nLatest reply: " + tr.conversation.telemetry.lastReplySnippet : ""}`
        : "";
      return { contextSummary, cwd };
    },
    async getHandoffSource(id) {
      if (!claudeManager.isConfigured()) return null;
      const tr = await claudeManager.getTranscriptPayload(id);
      return {
        title: tr?.conversation?.annotations?.title || id,
        model: tr?.conversation?.metadata?.model || "",
        projectId: "",
        transcript: tr,
      };
    },
  };

  const acpAdapter = {
    kind: "acp",
    label: "Antigravity ACP",
    async isReadyForQueue(id) {
      const s = acpManager.sessions.get(id);
      return Boolean(
        s
        && s.runState !== "RUN_STATE_RUNNING"
        && s.runState !== "RUN_STATE_CANCELLING"
        && (s.pendingPermissions?.size || 0) === 0
      );
    },
    sendMessage(id, { prompt, attachments, model, effort, reasoningEffort, approvalMode }) {
      return acpManager.sendPrompt(id, prompt + formatAttachmentsPrompt(attachments), { model, effort, reasoningEffort, approvalMode });
    },
    async stopTurn(id) {
      return acpManager.cancelSession(id);
    },
    resolvePermission(id, body) {
      return resolvePermissionWithFallback(this, id, body, () => acpManager.resolvePermission(id, body.requestId, body));
    },
    async sendTranscript(req, res, id, { cursor, limit, compact }) {
      const payload = acpManager.getTranscriptPayload(id, { limit, cursor });
      delete payload.referencedPaths;
      return sendTranscriptResp(res, req, id, { ...payload, queue: messageQueue.getQueue(id) }, {
        allowEtag: !cursor,
        cacheKey: `acp:${limit || "all"}:${compact ? 1 : 0}`,
        compact,
      });
    },
    async getCommands() {
      return listProviderCommands({ provider: "gemini" });
    },
    async runCommand(id, cmd, body) {
      if (cmd === "compact") throw Object.assign(new Error("/compact is supported on Codex and Claude Code sessions."), { statusCode: 400 });
      if (cmd === "revert") throw Object.assign(new Error("/revert is supported on Codex threads."), { statusCode: 400 });
      if (cmd === "review") {
        const prompt = body.args
          ? `Review these changes carefully and summarize bugs, edge cases, and fixes:\n${body.args}`
          : "Review all uncommitted git changes in this repository and summarize issues, bugs, and suggested fixes.";
        return { ok: true, command: "review", dispatched: await this.sendMessage(id, { prompt }) };
      }
      throw Object.assign(new Error(`Unknown command: /${cmd}`), { statusCode: 400 });
    },
    async getSubagents() { return []; },
    async getSubagentTranscript(_id, subId) {
      const subParsed = parseTranscriptFull(subId, -1, "RUN_STATE_IDLE");
      delete subParsed.referencedPaths;
      return { id: subId, ...subParsed };
    },
    async getFullStepDetail(id, stepId) {
      return acpManager.getFullStepDetail(id, stepId);
    },
    async updateAnnotations(id, annotations) {
      const out = acpManager.updateAnnotations(id, annotations);
      sseHub.emit("transcript_dirty", { convId: id });
      sseHub.emit("conversations_dirty", { convId: id });
      return out;
    },
    async deleteConversation(id) {
      const out = acpManager.deleteSession(id);
      messageQueue.clearQueue(id);
      sseHub.emit("conversations_dirty", { convId: id });
      return out;
    },
    async forkFollowup(id, body) {
      const promptText = String(body.prompt || "").trim();
      if (!promptText) throw Object.assign(new Error("prompt is required"), { statusCode: 400 });
      const srcTr = acpManager.getTranscriptPayload(id);
      const srcConv = srcTr?.conversation || {};
      const title = srcConv.annotations?.title || srcConv.state?.summary || id;
      const snippet = srcConv.telemetry?.lastReplySnippet || "";
      const handoff = [
        `Continuing from ACP conversation "${title}" (${id}).`,
        snippet ? `Previous context: ${snippet}` : "",
        "",
        `User follow-up: ${promptText}${formatAttachmentsPrompt(body.attachments)}`,
      ].filter(Boolean).join("\n");
      const cwd = body.cwd || acpManager.sessions.get(id)?.cwd || scratchRoot;
      const acpRes = await acpManager.createSession({
        cwd,
        title: `${cleanTitle(title, "ACP")} · Follow-up`.slice(0, 72),
        prompt: handoff,
        model: body.model || srcConv.telemetry?.activeModel || "orchestrator",
        effort: body.effort || body.reasoningEffort || srcConv.annotations?.effort || providerSettings?.resolveEffort?.("gemini") || "",
        approvalMode: body.approvalMode || srcConv.annotations?.approvalMode || providerSettings?.resolveApprovalMode?.("gemini") || "ask",
        parentConversationId: id,
        spawnedBy: "fork",
      });
      readChatFeed.invalidate();
      sseHub.emit("conversations_dirty", { convId: acpRes?.conversationId || "" });
      return acpRes;
    },
    async buildBtwContext(id) {
      try {
        const sess = acpManager.sessions.get(id);
        const c = acpManager.getTranscriptPayload(id).conversation;
        return {
          cwd: sess?.cwd && fs.existsSync(sess.cwd) ? sess.cwd : scratchRoot,
          contextSummary: `Title: ${c?.annotations?.title || id}${c?.telemetry?.lastReplySnippet ? "\nLatest reply: " + c.telemetry.lastReplySnippet : ""}`,
        };
      } catch (e) {
        warnOnError("acp:btw", e);
        return { contextSummary: "", cwd: scratchRoot };
      }
    },
    async getHandoffSource(id) {
      const tr = acpManager.getTranscriptPayload(id);
      return {
        title: tr?.conversation?.annotations?.title || id,
        model: tr?.conversation?.metadata?.model || "",
        projectId: "",
        transcript: tr,
      };
    },
  };

  const desktopAdapter = {
    kind: "gemini",
    label: "Antigravity Gemini",
    async isReadyForQueue(id) {
      const convData = await callConversationService("GetConversation", { conversationId: id }).catch(() => null);
      const runState = (convData?.conversation || convData)?.state?.runState || "";
      if (runState !== "RUN_STATE_IDLE") return false;
      const quick = parseTranscriptQuick(id, runState);
      if (quick.isWorking || ["running", "stopping", "waiting_question", "waiting_permission"].includes(quick.derivedState)) {
        return false;
      }
      // Block auto-drain on interactive ask_question popups, but allow draining on Plan Ready / notify_user idle turns
      if (quick.derivedState === "waiting_input" && quick.lastTool === "ask_question") {
        return false;
      }
      return true;
    },
    async sendMessage(id, { prompt, attachments }) {
      const fullPrompt = prompt + formatAttachmentsPrompt(attachments);
      const sentAtMs = Date.now();
      if (pendingDesktopSends) {
        pendingDesktopSends.set(id, { prompt: String(prompt || ""), sentAtMs });
      }
      feedCoordinator.markRecentlyTouched?.(id);
      invalidateIdleGemCache(id);
      transcriptCache.delete(id);
      quickCache.delete(id);
      desktopFeedPreviews?.delete(id);
      sseHub.emit("transcript_dirty", { convId: id });
      sseHub.emit("conversations_dirty", { convId: id });
      try {
        const result = await sendDesktopUser({ conversationId: id, prompt: fullPrompt, sentAtMs });
        invalidateIdleGemCache(id);
        transcriptCache.delete(id);
        quickCache.delete(id);
        desktopFeedPreviews?.delete(id);
        return { ok: true, conversationId: id, result };
      } catch (err) {
        if (pendingDesktopSends?.get(id)?.sentAtMs === sentAtMs) {
          pendingDesktopSends.delete(id);
        }
        invalidateIdleGemCache(id);
        sseHub.emit("transcript_dirty", { convId: id });
        sseHub.emit("conversations_dirty", { convId: id });
        throw err;
      }
    },
    async stopTurn(id) {
      pendingDesktopSends?.delete(id);
      const result = await runAgentApi([
        "send-message", "--title=Stop request", id,
        "[MOBILE_STOP] STOP IMMEDIATELY: Cancel your current task, cancel any active goal, and yield back to the user now without taking further actions.",
      ]);
      invalidateIdleGemCache(id);
      transcriptCache.delete(id);
      quickCache.delete(id);
      desktopFeedPreviews?.delete(id);
      return { ok: true, conversationId: id, mode: "stop_signal_sent", result };
    },
    resolvePermission(id, body) {
      return resolveGeminiPermission(id, body);
    },
    async sendTranscript(req, res, id, { afterStep, cursor, limit, compact }) {
      const gemCacheKey = `${id}:${limit || "all"}:${compact ? 1 : 0}`;
      const qVer = messageQueue.getVersion(id);
      const desktopAnn = providerAnnotations.get(id) || {};
      const annSig = `${desktopAnn.title || ""}|${desktopAnn.model || ""}|${desktopAnn.effort || ""}|${desktopAnn.approvalMode || ""}|${desktopAnn.archived ? 1 : 0}`;
      const logStatSig = afterStep === -1 && !cursor
        ? safeStatSig(path.join(brainRoot, safeConvDirName(id), ".system_generated", "logs", "transcript.jsonl"))
        : "";
      const hasPendingSend = Boolean(pendingDesktopSends?.has(id));
      const recentlyTouched = typeof feedCoordinator.isRecentlyTouched === "function"
        ? feedCoordinator.isRecentlyTouched(id, 8_000)
        : Boolean(feedCoordinator.recentlyTouchedIds?.has?.(id));
      if (afterStep === -1 && !cursor && !hasPendingSend) {
        const hit = idleGemHttpCache.get(gemCacheKey);
        if (hit && hit.runState !== "RUN_STATE_RUNNING" && !recentlyTouched
            && hit.qVer === qVer && hit.annSig === annSig && hit.statSig === logStatSig
            && Date.now() - hit.at < 90_000) {
          if (req.headers["if-none-match"] === hit.etag) return sendNotModified(res, hit.etag);
          return sendEncodedJson(res, 200, hit.encoded, req, { ETag: hit.etag });
        }
      }

      let lsOk = false;
      const cachedConv = desktopConvCache.get(id)
        || (typeof localGeminiHistory.findOne === "function" ? localGeminiHistory.findOne(id) : localGeminiHistory.find(id))
        || null;
      const lsPromise = callConversationService("GetConversation", { conversationId: id }, AbortSignal.timeout(cachedConv ? 2200 : 4500))
        .then((resp) => ({ ok: true, resp }))
        .catch(() => ({ ok: false, resp: {} }));
      let convData = {};
      if (cachedConv) {
        const raced = await Promise.race([
          lsPromise,
          new Promise((resolve) => setTimeout(() => resolve(null), 450)),
        ]);
        if (raced) {
          lsOk = raced.ok;
          convData = raced.resp || {};
        } else {
          // Serve immediately from cached metadata + disk transcript; refresh cache asynchronously if LS returns changes
          lsPromise.then((late) => {
            if (!late?.ok) return;
            const lateRaw = late.resp?.conversation || (late.resp?.id ? late.resp : null);
            if (!lateRaw) return;
            const lateNorm = normalizeDesktopConversation(lateRaw, { id });
            const prevState = cachedConv?.state?.runState || "";
            const nextState = lateNorm?.state?.runState || "";
            const prevTitle = cachedConv?.annotations?.title || "";
            const nextTitle = lateNorm?.annotations?.title || "";
            lruSet(desktopConvCache, id, lateNorm, 250);
            if (prevState !== nextState || prevTitle !== nextTitle) {
              invalidateIdleGemCache(id);
              sseHub.emit("transcript_dirty", { convId: id });
            }
          }).catch(() => {});
        }
      } else {
        const resLs = await lsPromise;
        lsOk = resLs.ok;
        convData = resLs.resp || {};
      }
      const rawLsConv = convData.conversation || (convData.id ? convData : null);
      let conv = normalizeDesktopConversation(rawLsConv || cachedConv || {}, { id });
      if (lsOk && rawLsConv) lruSet(desktopConvCache, id, conv, 250);

      let runState = conv?.state?.runState || "RUN_STATE_IDLE";
      if (!lsOk && runState !== "RUN_STATE_RUNNING") {
        const quick = parseTranscriptQuick(id, cachedConv?.state?.runState || "RUN_STATE_IDLE", { skipOrchestration: true });
        const freshMs = quick.logMtimeMs ? (Date.now() - quick.logMtimeMs) : Infinity;
        if (quick.isPendingTurnActivity && freshMs < 30_000) {
          runState = "RUN_STATE_RUNNING";
          conv = normalizeDesktopConversation(conv, { runState });
        }
      }
      const afterStepVal = Number.isFinite(afterStep) ? afterStep : -1;
      const parsed = parseTranscriptFull(id, afterStepVal, runState, {
        recentFullOnly: afterStepVal === -1 && Boolean(limit) && !cursor,
        minRichTurns: Math.max(24, (Number(limit) || 24) + 4),
      });

      if (parsed.subagents?.length) {
        const subById = new Map();
        parsed.subagents = parsed.subagents.map((s) => {
          if (!s?.id) return s;
          const quick = parseTranscriptQuick(
            s.id,
            s.derivedState === "running" ? "RUN_STATE_RUNNING" : "RUN_STATE_IDLE",
            { skipOrchestration: true },
          );
          const freshLog = quick.logMtimeMs && (Date.now() - quick.logMtimeMs) < 35_000;
          const subRunning = Boolean(quick.isWorking || (quick.isPendingTurnActivity && freshLog));
          const enrichedSub = {
            ...s,
            provider: s.provider || "gemini",
            status: subRunning ? "Working" : (quick.stepCount ? quick.statusLabel : s.status),
            derivedState: subRunning ? "running" : (quick.stepCount ? quick.derivedState : s.derivedState),
            focus: quick.currentFocus || quick.lastReplySnippet || s.focus,
            replySnippet: quick.lastReplySnippet || s.replySnippet || "",
            activeTool: subRunning ? (quick.currentFocus || quick.lastTool || "") : "",
            durationSec: quick.lastDurationSec || s.durationSec || 0,
            recentSteps: Array.isArray(quick.recentSteps) ? quick.recentSteps : [],
            stepCount: quick.stepCount || s.stepCount || 0,
          };
          subById.set(enrichedSub.id, enrichedSub);
          return enrichedSub;
        });
        // Sync live subagent state back onto inline invoke_subagent step cards so running children don't prematurely read "DONE"
        for (const it of Array.isArray(parsed.items) ? parsed.items : []) {
          for (const st of it?.activity?.steps || []) {
            if (st.subagentConvId && subById.has(st.subagentConvId)) {
              const liveSub = subById.get(st.subagentConvId);
              if (liveSub.derivedState === "running") {
                st.status = "RUNNING";
                if (liveSub.activeTool || liveSub.focus) st.lastOutputLine = liveSub.activeTool || liveSub.focus;
              } else if (liveSub.replySnippet && !st.lastOutputLine) {
                st.lastOutputLine = liveSub.replySnippet;
              }
              if (liveSub.durationSec && !st.durationSec) st.durationSec = liveSub.durationSec;
            }
          }
        }
      }

      // Overlay optimistic desktop send until transcript.jsonl reflects the new user prompt
      let allParsedItems = Array.isArray(parsed.items) ? parsed.items : [];
      const pendingSend = pendingDesktopSends?.get(id);
      if (pendingSend) {
        const ageMs = Date.now() - pendingSend.sentAtMs;
        const lastUser = [...allParsedItems].reverse().find((x) => x.kind === "user");
        const lastUserText = String(lastUser?.text || "").trim();
        const lastUserMs = lastUser?.timestamp ? (Date.parse(lastUser.timestamp) || 0) : 0;
        const alreadyOnDisk = Boolean(
          lastUser
          && (
            (lastUserMs >= pendingSend.sentAtMs - 3000)
            || (pendingSend.prompt && lastUserText === pendingSend.prompt.trim() && allParsedItems.at(-1) === lastUser)
          ),
        );
        if (alreadyOnDisk || ageMs > 45_000) {
          pendingDesktopSends.delete(id);
        } else if (afterStepVal === -1 && !cursor) {
          allParsedItems = [
            ...allParsedItems,
            {
              kind: "user",
              stepIndex: allParsedItems.length,
              timestamp: new Date(pendingSend.sentAtMs).toISOString(),
              model: "",
              text: pendingSend.prompt || "[Sent message]",
              isLive: false,
              wasStopped: false,
              activity: null,
              filesChanged: [],
              artifacts: [],
              media: [],
            },
          ];
          runState = "RUN_STATE_RUNNING";
          parsed.derivedState = "running";
          parsed.statusLabel = "Working";
          parsed.latestFocus = "Sending to Antigravity…";
          parsed.activeSinceMs = pendingSend.sentAtMs;
        }
      }

      if (desktopAnn.model && parsed.context && !parsed.context.activeModel) parsed.context.activeModel = desktopAnn.model;
      const isWaiting = ["waiting_input", "waiting_question", "waiting_permission"].includes(parsed.derivedState);
      const effectiveRunState = isWaiting ? "RUN_STATE_IDLE" : (parsed.derivedState === "running" ? "RUN_STATE_RUNNING" : runState);
      conv = normalizeDesktopConversation(conv, {
        id,
        runState: effectiveRunState,
        telemetry: {
          activeModel: parsed.context?.activeModel || conv?.annotations?.model || "",
          currentFocus: parsed.latestFocus || "",
          derivedState: parsed.derivedState || "idle",
          statusLabel: parsed.statusLabel || "Idle",
          statusDetail: parsed.statusDetail || "",
          isWorking: parsed.derivedState === "running",
          activeSinceMs: parsed.derivedState === "running" ? (parsed.activeSinceMs || 0) : 0,
          stepCount: parsed.totalSteps || 0,
        },
      });

      let pagedItems = allParsedItems, nextCursor = "", hasMoreOlder = false;
      if (afterStep === -1 && (limit || cursor)) {
        const pageLimit = Math.max(8, Math.min(Number(limit) || 24, 150));
        const endIdx = cursor && /^\d+$/.test(cursor) ? Math.min(allParsedItems.length, Number(cursor)) : allParsedItems.length;
        const startIdx = Math.max(0, endIdx - pageLimit);
        pagedItems = allParsedItems.slice(startIdx, endIdx);
        nextCursor = startIdx > 0 ? String(startIdx) : "";
        hasMoreOlder = startIdx > 0;
      }

      const payloadOut = {
        conversation: conv,
        pendingPermissions: [],
        queue: messageQueue.getQueue(id),
        ...parsed,
        isWorking: parsed.derivedState === "running",
        items: pagedItems,
        nextCursor,
        hasMoreOlder,
      };
      delete payloadOut.referencedPaths;
      return sendTranscriptResp(res, req, id, payloadOut, {
        allowEtag: afterStep === -1 && !cursor,
        cacheKey: `gem:${limit || "all"}:${compact ? 1 : 0}`,
        compact,
        onCache: (afterStep === -1 && !cursor && !payloadOut.isWorking && effectiveRunState !== "RUN_STATE_RUNNING" && !pendingDesktopSends?.has(id))
          ? (etag, encoded) => {
              lruSet(idleGemHttpCache, gemCacheKey, {
                at: Date.now(), statSig: logStatSig, qVer, annSig, runState: effectiveRunState, etag, encoded,
              }, 32);
            }
          : null,
      });
    },
    async getCommands() {
      return listProviderCommands({ provider: "gemini" });
    },
    async runCommand(id, cmd, body) {
      if (cmd === "compact") throw Object.assign(new Error("/compact is supported on Codex and Claude Code sessions."), { statusCode: 400 });
      if (cmd === "revert") throw Object.assign(new Error("/revert is supported on Codex threads."), { statusCode: 400 });
      if (cmd === "review") {
        const prompt = body.args
          ? `Review these changes carefully and summarize bugs, edge cases, and fixes:\n${body.args}`
          : "Review all uncommitted git changes in this repository and summarize issues, bugs, and suggested fixes.";
        return { ok: true, command: "review", dispatched: await this.sendMessage(id, { prompt }) };
      }
      throw Object.assign(new Error(`Unknown command: /${cmd}`), { statusCode: 400 });
    },
    async getSubagents(id) {
      const subResp = await callConversationService("ListConversations", { parentConversationId: id, pageSize: 40, includeArchived: true });
      return (Array.isArray(subResp.conversations) ? subResp.conversations : []).map((c) => ({
        ...c, telemetry: parseTranscriptQuick(c.id, c.state?.runState, { skipOrchestration: true }),
      }));
    },
    async getSubagentTranscript(_id, subId) {
      const subParsed = parseTranscriptFull(subId, -1, "RUN_STATE_IDLE");
      delete subParsed.referencedPaths;
      return { id: subId, ...subParsed };
    },
    async getFullStepDetail(id, stepId) {
      return typeof readFullStepDetail === "function" ? readFullStepDetail(id, stepId) : null;
    },
    async updateAnnotations(id, annotations) {
      const desktopOnlyAnn = {};
      for (const k of ["title", "pinned", "starred", "archived", "tags"]) {
        if (annotations[k] !== undefined) desktopOnlyAnn[k] = annotations[k];
      }
      if (typeof annotations.model === "string" || typeof annotations.effort === "string" || typeof annotations.approvalMode === "string") {
        providerAnnotations.update(id, {
          ...(typeof annotations.model === "string" ? { model: annotations.model } : {}),
          ...(typeof annotations.effort === "string" ? { effort: annotations.effort } : {}),
          ...(typeof annotations.approvalMode === "string" ? { approvalMode: annotations.approvalMode } : {}),
        });
      }
      const updated = Object.keys(desktopOnlyAnn).length
        ? await callConversationService("UpdateConversation", { conversationId: id, annotations: desktopOnlyAnn })
        : { ok: true, annotations };
      invalidateIdleGemCache(id);
      desktopConvCache.delete(id);
      quickCache.delete(id);
      transcriptCache.delete(id);
      readChatFeed.invalidate("desktop:");
      sseHub.emit("transcript_dirty", { convId: id });
      sseHub.emit("conversations_dirty", { convId: id });
      return updated;
    },
    async deleteConversation(id) {
      const deleted = await callConversationService("DeleteConversation", { conversationId: id });
      pendingDesktopSends?.delete(id);
      messageQueue.clearQueue(id);
      desktopConvCache.delete(id);
      invalidateIdleGemCache(id);
      quickCache.delete(id);
      transcriptCache.delete(id);
      logParseCache.delete(id);
      readChatFeed.invalidate("desktop:");
      sseHub.emit("conversations_dirty", { convId: id });
      return deleted;
    },
    async forkFollowup(id, body) {
      const promptText = String(body.prompt || "").trim();
      if (!promptText) throw Object.assign(new Error("prompt is required"), { statusCode: 400 });
      const convResp = await callConversationService("GetConversation", { conversationId: id });
      const conv = convResp.conversation || convResp;
      const quick = parseTranscriptQuick(id, conv.state?.runState);
      const title = conv.annotations?.title || conv.state?.summary || id;
      const projectId = conv.metadata?.projectId || "";
      const handoff = [
        `Continuing from conversation "${title}" (${id}).`,
        quick.lastReplySnippet ? `Previous context: ${quick.lastReplySnippet}` : "",
        `Transcript path: ${path.join(brainRoot, id, ".system_generated", "logs", "transcript.jsonl")}`,
        "",
        `User follow-up: ${promptText}${formatAttachmentsPrompt(body.attachments)}`,
      ].filter(Boolean).join("\n");

      const createPayload = {
        title: `${title} · Follow-up`.slice(0, 72),
        model: body.model || "gemini-4-neon-high",
        tags: ["mobile-followup"],
        prompt: [{ text: handoff }],
      };
      if (projectId && projectId !== "outside-of-project") createPayload.projectId = projectId;
      const { data, newConvId, normConv } = await createNormalizedGeminiConversation(createPayload, promptText);
      if (newConvId) {
        providerAnnotations.update(newConvId, { parentConversationId: id, spawnedBy: "fork" });
      }
      return { ...data, ...(newConvId ? { conversationId: newConvId, conversation: normConv } : {}) };
    },
    async buildBtwContext(id) {
      try {
        const convResp = await callConversationService("GetConversation", { conversationId: id });
        const conv = convResp.conversation || convResp;
        const quick = parseTranscriptQuick(id, conv?.state?.runState);
        const proj = conv?.metadata?.projectId || "";
        let cwd = scratchRoot;
        if (proj && proj !== "outside-of-project") {
          const cand = path.join(scratchRoot, proj);
          if (fs.existsSync(cand) && fs.statSync(cand).isDirectory()) cwd = cand;
        }
        return {
          cwd,
          contextSummary: `Title: ${conv?.annotations?.title || conv?.state?.summary || id}${quick.lastReplySnippet ? "\nLatest reply: " + quick.lastReplySnippet : ""}`,
        };
      } catch (e) {
        warnOnError("desktop:btw", e);
        return { contextSummary: "", cwd: scratchRoot };
      }
    },
    async getHandoffSource(id) {
      const convResp = await callConversationService("GetConversation", { conversationId: id }).catch(() => null);
      const conv = convResp?.conversation || convResp;
      const full = parseTranscriptFull(id, -1, conv?.state?.runState || "RUN_STATE_IDLE");
      return {
        title: conv?.annotations?.title || conv?.state?.summary || id,
        model: full?.context?.activeModel || full?.telemetry?.lastModel || "",
        projectId: conv?.metadata?.projectId || "",
        transcript: { items: full?.items || [], timeline: full?.timeline || full?.items || [], conversation: conv },
      };
    },
  };

  const adapters = { codex: codexAdapter, claude: claudeAdapter, acp: acpAdapter, gemini: desktopAdapter };
  return {
    adapters,
    forConversation(id) {
      return adapters[getProviderKind(id)] || desktopAdapter;
    },
    async resolveHandoffCwd(id, explicitCwd = "") {
      const clean = String(explicitCwd || "").trim();
      if (clean) return clean;
      const wsInfo = await workspaceTools.getConvWorkspaceInfo(id).catch(() => ({ roots: [] }));
      return wsInfo.roots?.[0] || homeDir;
    },
  };
}

import type { HttpRouter } from "../http/router.js";
import { parseJsonBody, sendJson } from "../http/codec.js";
import { MethodNotAllowedError, NotFoundError } from "../protocol/errors.js";
import {
  BtwRequestSchema,
  CreateConversationSchema,
  ForkFollowupSchema,
  HandoffSchema,
  PatchConversationSchema,
  ResolvePermissionSchema,
  RunCommandSchema,
  SendMessageSchema,
} from "../protocol/schemas.js";
import type { BridgeRouteDeps } from "../protocol/types.js";

/**
 * Registers all conversation endpoints plus the static-snapshot read-only boundary guard.
 */
export function registerActiveConversationRoutes(router: HttpRouter, deps: BridgeRouteDeps): void {
  // Enforce read-only boundary on static snapshot provider IDs across ALL /api/conversations/:id/* subpaths
  router.use(async ({ req, res, pathname }) => {
    const m = pathname.match(/^\/api\/conversations\/([^/]+)(?:\/(.*))?$/);
    if (!m?.[1]) return false;
    let id: string;
    try { id = decodeURIComponent(m[1]); } catch { id = m[1]; }
    if (!deps.isStaticSnapshotProviderId(id)) return false;

    const suffix = m[2] || "";
    if ((req.method || "GET").toUpperCase() !== "GET" || suffix !== "transcript") {
      throw new MethodNotAllowedError("Provider history is read-only.");
    }
    res.setHeader("Cache-Control", "no-store");
    try {
      const transcript = await deps.providerHistory["read"](id);
      if (!transcript) throw new NotFoundError("Selected provider transcript is unavailable.");
      sendJson(res, 200, transcript);
    } catch (err: any) {
      if (err instanceof NotFoundError) throw err;
      sendJson(res, err?.statusCode || 503, { error: err?.statusCode ? err.message : "Provider transcript unavailable." });
    }
    return true;
  });

  const assertMutableProvider = (id: string) => {
    if (deps.isStaticSnapshotProviderId(id)) {
      throw new MethodNotAllowedError("Provider history is read-only.");
    }
  };

  router.get("/api/conversations", async ({ req, res, url }) => {
    await deps.handleListConversations(req, res, url);
  });

  router.post("/api/conversations", async ({ req, res }) => {
    const body = await parseJsonBody(req, CreateConversationSchema);
    await deps.handleCreateConversation(req, res, body);
  });

  router.get("/api/conversations/:id/transcript", async ({ req, res, url, params }) => {
    const id = params["id"]!;
    if (deps.isStaticSnapshotProviderId(id)) {
      res.setHeader("Cache-Control", "no-store");
      try {
        const transcript = await deps.providerHistory["read"](id);
        if (!transcript) throw new NotFoundError("Selected provider transcript is unavailable.");
        sendJson(res, 200, transcript);
      } catch (err: any) {
        if (err instanceof NotFoundError) throw err;
        sendJson(res, err?.statusCode || 503, { error: err?.statusCode ? err.message : "Provider transcript unavailable." });
      }
      return;
    }
    const afterStep = Number(url.searchParams.get("afterStep") ?? -1);
    const cursor = url.searchParams.get("cursor") || "";
    const limit = Number(url.searchParams.get("limit") || 0) || undefined;
    const compact = url.searchParams.get("compact") === "1";
    await deps.providerRegistry.forConversation(id).sendTranscript(req, res, id, { afterStep, cursor, limit, compact });
  });

  router.get("/api/conversations/:id/steps/:stepId/full", async ({ req, res, params }) => {
    const id = params["id"]!;
    assertMutableProvider(id);
    const detail = await deps.providerRegistry.forConversation(id).getFullStepDetail(id, params["stepId"]!);
    if (!detail) throw new NotFoundError("Step detail not found");
    sendJson(res, 200, detail, req);
  });

  router.get("/api/conversations/:id/commands", async ({ req, res, url, params }) => {
    const id = params["id"]!;
    assertMutableProvider(id);
    const rawRev = String(url.searchParams.get("includeRevertPoints") || "").toLowerCase();
    const includeRevertPoints = rawRev !== "0" && rawRev !== "false";
    sendJson(res, 200, await deps.providerRegistry.forConversation(id).getCommands(id, { includeRevertPoints }), req);
  });

  router.get("/api/conversations/:id/subagents/:subId/transcript", async ({ req, res, params }) => {
    const id = params["id"]!;
    assertMutableProvider(id);
    sendJson(res, 200, await deps.providerRegistry.forConversation(id).getSubagentTranscript(id, params["subId"]!), req);
  });

  router.get("/api/conversations/:id/subagents", async ({ req, res, params }) => {
    const id = params["id"]!;
    assertMutableProvider(id);
    sendJson(res, 200, { subagents: await deps.providerRegistry.forConversation(id).getSubagents(id) }, req);
  });

  const handlePermission = async ({ req, res, params }: { req: any; res: any; params: Record<string, string> }) => {
    const id = params["id"]!;
    assertMutableProvider(id);
    const body = await parseJsonBody(req, ResolvePermissionSchema);
    const out = await deps.providerRegistry.forConversation(id).resolvePermission(id, body);
    deps.invalidateIdleGemCache(id);
    deps.feedCoordinator["notifyListChanged"](id, { extraEvents: ["transcript_dirty"] });
    sendJson(res, 200, out);
  };
  router.post("/api/conversations/:id/permission", handlePermission);
  router.post("/api/acp/sessions/:id/permission", handlePermission);

  router.post("/api/conversations/:id/btw", async ({ req, res, params }) => {
    const id = params["id"]!;
    assertMutableProvider(id);
    const body = await parseJsonBody(req, BtwRequestSchema);
    const { contextSummary, cwd } = await deps.providerRegistry.forConversation(id).buildBtwContext(id);
    sendJson(res, 200, await deps.acpManager["runHeadlessBtw"]({
      question: body.question || body.prompt || "",
      contextSummary,
      cwd,
    }));
  });

  router.post("/api/conversations/:id/command", async ({ req, res, params }) => {
    const id = params["id"]!;
    assertMutableProvider(id);
    const body = await parseJsonBody(req, RunCommandSchema);
    const cmd = body.command.toLowerCase().replace(/^\/+/, "");
    const out = await deps.providerRegistry.forConversation(id).runCommand(id, cmd, body);
    deps.feedCoordinator["notifyListChanged"](id, { extraEvents: ["transcript_dirty"] });
    sendJson(res, 200, out);
  });

  router.post("/api/conversations/:id/message", async ({ req, res, params }) => {
    const id = params["id"]!;
    assertMutableProvider(id);
    const body = await parseJsonBody(req, SendMessageSchema);
    const result = await deps.dispatchMessageToConversation(id, body);
    deps.quickCache.delete(id);
    deps.invalidateIdleGemCache(id);
    deps.feedCoordinator["markRecentlyTouched"]?.(id);
    deps.feedCoordinator["notifyListChanged"](id, { extraEvents: ["transcript_dirty"] });
    sendJson(res, 200, result);
  });

  router.post("/api/conversations/:id/stop", async ({ res, params }) => {
    const id = params["id"]!;
    assertMutableProvider(id);
    if (deps.messageQueue["getQueue"](id).items.length > 0) {
      deps.messageQueue["setPaused"](id, true);
    }
    const qState = deps.messageQueue["getQueue"](id);
    const result = await deps.providerRegistry.forConversation(id).stopTurn(id);
    deps.feedCoordinator["notifyListChanged"](id, { extraEvents: ["transcript_dirty"] });
    sendJson(res, 200, { ...result, queue: qState });
  });

  router.post("/api/conversations/:id/followup", async ({ req, res, params }) => {
    const id = params["id"]!;
    assertMutableProvider(id);
    const body = await parseJsonBody(req, ForkFollowupSchema);
    await deps.handleForkFollowup(req, res, id, body);
  });

  router.post("/api/conversations/:id/handoff", async ({ req, res, params }) => {
    const id = params["id"]!;
    assertMutableProvider(id);
    const body = await parseJsonBody(req, HandoffSchema);
    await deps.handleHandoff(req, res, id, body);
  });

  router.patch("/api/conversations/:id", async ({ req, res, params }) => {
    const id = params["id"]!;
    assertMutableProvider(id);
    const body = await parseJsonBody(req, PatchConversationSchema);
    const annotations: Record<string, unknown> = {};
    for (const k of ["title", "model", "effort", "approvalMode"] as const) {
      if (typeof body[k] === "string") annotations[k] = body[k];
    }
    for (const k of ["pinned", "starred", "archived"] as const) {
      if (typeof body[k] === "boolean") annotations[k] = body[k];
    }
    if (Array.isArray(body.tags)) annotations["tags"] = body.tags;
    sendJson(res, 200, await deps.providerRegistry.forConversation(id).updateAnnotations(id, annotations, body));
  });

  router.delete("/api/conversations/:id", async ({ res, params }) => {
    const id = params["id"]!;
    assertMutableProvider(id);
    sendJson(res, 200, await deps.providerRegistry.forConversation(id).deleteConversation(id));
  });
}

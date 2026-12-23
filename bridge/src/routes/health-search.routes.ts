import type { HttpRouter } from "../http/router.js";
import { isAuthorized } from "../http/auth.js";
import { parseJsonBody, sendJson } from "../http/codec.js";
import { BtwRequestSchema } from "../protocol/schemas.js";
import { MethodNotAllowedError, ServiceUnavailableError } from "../protocol/errors.js";
import type { BridgeRouteDeps } from "../protocol/types.js";

export function registerHealthAndSearchRoutes(router: HttpRouter, deps: BridgeRouteDeps): void {
  const sendHealth = (req: Parameters<typeof isAuthorized>[0], res: Parameters<typeof sendJson>[0]) => {
    const curLs = deps.getLiveLsEnv();
    const codexLive = Array.from(deps.codexManager["liveByRawId"].values()) as Array<{ running?: boolean; pendingPermissions?: Map<string, unknown> }>;
    const claudeLive = Array.from(deps.claudeManager["liveByRawId"].values()) as Array<{ running?: boolean; pendingPermissions?: Map<string, unknown> }>;
    const codexRunning = codexLive.filter((s) => s.running && (s.pendingPermissions?.size || 0) === 0).length;
    const claudeRunning = claudeLive.filter((s) => s.running && (s.pendingPermissions?.size || 0) === 0).length;
    sendJson(res, 200, {
      ok: true,
      bridge: "antigravity-native",
      authenticated: isAuthorized(req, deps.config.token),
      lsConnected: Boolean(curLs.lsAddress && curLs.csrfToken),
      lsReachable: deps.isLsReachable(),
      pid: process.pid,
      startedAt: deps.bridgeStartedAt,
      uptimeSec: Math.floor(process.uptime()),
      hostBootTime: deps.hostBootTime,
      sessionMode: deps.bridgeSessionMode,
      codexEnabled: Boolean(deps.codexManager["isConfigured"]()),
      claudeEnabled: Boolean(deps.claudeManager["isConfigured"]()),
      claudeAuthMode: (process.env["ANTHROPIC_API_KEY"] && String(process.env["ANTHROPIC_API_KEY"]).trim())
        ? "api_key"
        : "cli_session",
      codexRunningCount: codexRunning,
      claudeRunningCount: claudeRunning,
      ...(deps.acpManager["getStatusSummary"]() as Record<string, unknown>),
      ts: new Date().toISOString(),
    });
  };

  router.get("/health", ({ req, res }) => sendHealth(req, res), { auth: "public" });
  router.get("/api/health", ({ req, res }) => sendHealth(req, res));

  router.get("/api/events", ({ req, res, url }) => {
    deps.sseHub.addClient(req, res, url.searchParams.get("convId") || "");
  });

  router.post("/api/btw", async ({ req, res }) => {
    const body = await parseJsonBody(req, BtwRequestSchema);
    const out = await deps.acpManager["runHeadlessBtw"]({
      question: body.question || body.prompt || "",
      contextSummary: "",
      cwd: deps.scratchRoot,
    });
    sendJson(res, 200, out);
  });

  router.get("/api/search", async ({ res, url }) => {
    const q = url.searchParams.get("q") || "";
    const { rows, errors } = (await deps.providerHistory["list"]()) as { rows: Array<Record<string, any>>; errors: unknown[] };
    const [desktopRes, codexHits, claudeHits] = await Promise.all([
      deps.callConversationService("ListConversations", { pageSize: 80, includeArchived: true }).catch(() => null),
      deps.codexManager["isConfigured"]() ? deps.codexManager["search"](q, 20).catch(() => []) : Promise.resolve([]),
      deps.claudeManager["isConfigured"]() ? deps.claudeManager["search"](q, 20).catch(() => []) : Promise.resolve([]),
    ]);
    if (!desktopRes && !rows.length && !errors.length && !codexHits.length && !claudeHits.length) {
      throw new ServiceUnavailableError("Search backends unavailable");
    }
    const rawDesktop = Array.isArray(desktopRes?.["conversations"]) ? (desktopRes["conversations"] as unknown[]) : [];
    const results = deps.searchConversationsFullText(rawDesktop, q)
      .map((r) => ({ ...r, provider: "gemini", providerLabel: "Gemini" }));
    const acpHits = deps.acpManager["search"](q, 20) as unknown[];
    const term = q.toLowerCase().trim();
    const staticHits = term
      ? rows.filter((c) => [c["providerLabel"], c["annotations"]?.title, c["state"]?.summary]
        .some((x) => typeof x === "string" && x.toLowerCase().includes(term)))
      : [];
    sendJson(res, 200, { results: [...results, ...acpHits, ...codexHits, ...claudeHits, ...staticHits] });
  });

  router.on("*", "/api/provider-history/page", async ({ req, res, url }) => {
    res.setHeader("Cache-Control", "no-store");
    if (req.method !== "GET") {
      throw new MethodNotAllowedError("Provider history is read-only.");
    }
    const provider = url.searchParams.get("provider") || "";
    const archived = url.searchParams.get("archived") === "true";
    const cursor = url.searchParams.get("cursor") || "";
    try {
      if (provider === "codex" && deps.codexManager["isConfigured"]()) {
        const page = await deps.codexManager["listThreads"]({ cursor, limit: 30, archived });
        sendJson(res, 200, { conversations: page.rows, nextCursor: page.nextCursor, warning: "", truncated: false });
        return;
      }
      if (provider === "claude" && deps.claudeManager["isConfigured"]()) {
        const page = await deps.claudeManager["listSessions"]({
          limit: 50,
          offset: /^\d+$/.test(cursor) ? Number(cursor) : 0,
          archived,
        });
        sendJson(res, 200, { conversations: page.rows, nextCursor: page.nextCursor, warning: "", truncated: false });
        return;
      }
      const page = await deps.nativeProviderHistory["list"](provider, { archived, cursor });
      sendJson(res, 200, {
        conversations: page.rows,
        nextCursor: page.nextCursor,
        warning: page.warning,
        truncated: page.truncated,
      });
    } catch (err: any) {
      sendJson(res, err?.statusCode || 503, { error: err?.statusCode ? err.message : "Provider history unavailable." });
    }
  });
}

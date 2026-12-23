import type { HttpRouter } from "../http/router.js";
import { isPreviewRequestAuthorized } from "../http/auth.js";
import { parseJsonBody, sendJson } from "../http/codec.js";
import { BadRequestError, NotFoundError, UnauthorizedError } from "../protocol/errors.js";
import { TerminalRunSchema, UpsertMacroSchema } from "../protocol/schemas.js";
import type { BridgeRouteDeps } from "../protocol/types.js";

export function registerTerminalAndPreviewRoutes(router: HttpRouter, deps: BridgeRouteDeps): void {
  // Localhost dev-server reverse proxy (supports Bearer, ?token= bootstrap, or HttpOnly preview cookie)
  router.on("*", /^\/api\/preview\/proxy\/(\d{4,5})(\/.*)?$/, ({ req, res, url, match }) => {
    const authRes = isPreviewRequestAuthorized(req, url, deps.config.token);
    if (!authRes.ok) {
      throw new UnauthorizedError("Unauthorized");
    }
    const excluded = new Set<number>([Number(deps.config.port)]);
    const lsMatch = String(deps.getLiveLsEnv().lsAddress || "").match(/:(\d+)$/);
    if (lsMatch?.[1]) excluded.add(Number(lsMatch[1]));

    const targetPort = deps.parseValidDevPort(match?.[1] || "", excluded);
    if (!targetPort) {
      throw new BadRequestError("Port is unavailable for preview");
    }
    if (authRes.fromQuery) {
      res.setHeader(
        "Set-Cookie",
        `cybr_preview_token=${encodeURIComponent(deps.config.token)}; Path=/api/preview/proxy/; HttpOnly; SameSite=Lax`,
      );
    }
    const cleanParams = new URLSearchParams(url.searchParams);
    cleanParams.delete("token");
    const qs = cleanParams.toString();
    const subPath = (match?.[2] || "/") + (qs ? `?${qs}` : "");
    deps.proxyLocalDevRequest(req, res, targetPort, subPath, { proxyPrefix: `/api/preview/proxy/${targetPort}` });
  }, { auth: "public" });

  // Direct Remote Terminal
  router.get("/api/terminal/sessions", ({ res }) => {
    sendJson(res, 200, {
      sessions: deps.terminalRunner["listSessions"](),
      history: deps.terminalRunner["getHistory"](),
    });
  });

  router.get("/api/terminal/history", ({ res }) => {
    sendJson(res, 200, { history: deps.terminalRunner["getHistory"]() });
  });

  router.post("/api/terminal/run", async ({ req, res }) => {
    const body = await parseJsonBody(req, TerminalRunSchema);
    const sess = deps.terminalRunner["run"]({
      command: body.command,
      cwd: body.cwd,
      timeoutMs: body.timeoutMs,
    });
    sendJson(res, 200, { ok: true, session: sess });
  });

  router.post("/api/terminal/:sid/kill", ({ res, params }) => {
    sendJson(res, 200, deps.terminalRunner["killSession"](params["sid"]!));
  });

  router.get("/api/terminal/:sid", ({ res, params }) => {
    const sess = deps.terminalRunner["getSession"](params["sid"]!);
    if (!sess) throw new NotFoundError("Terminal session not found");
    sendJson(res, 200, { session: sess });
  });

  // Auto-detected PC dev-server ports
  router.get("/api/preview/ports", async ({ res }) => {
    const excluded: number[] = [Number(deps.config.port)];
    const lsMatch = String(deps.getLiveLsEnv().lsAddress || "").match(/:(\d+)$/);
    if (lsMatch?.[1]) excluded.push(Number(lsMatch[1]));

    const detected = await deps.detectListeningDevPorts({ excludePorts: excluded });
    const seen = new Set<number>(detected.map((p) => Number(p["port"])));
    const exSet = new Set<number>(excluded);
    const sessions = (deps.terminalRunner["listSessions"]() as Array<{ id: string }>).slice(0, 6);
    for (const s of sessions) {
      const full = deps.terminalRunner["getSession"](s.id) as { output?: string } | null;
      for (const p of deps.extractPortsFromText(full?.output || "", exSet)) {
        if (!seen.has(p)) {
          seen.add(p);
          detected.unshift({
            port: p,
            label: `Terminal (${p})`,
            localUrl: `http://127.0.0.1:${p}/`,
            proxyPath: `/api/preview/proxy/${p}/`,
            common: true,
          });
        }
      }
    }
    sendJson(res, 200, { ports: detected });
  });

  // Reusable Custom Prompt Macros
  router.get("/api/macros", ({ res }) => {
    sendJson(res, 200, { macros: deps.promptMacros["list"]() });
  });

  router.post("/api/macros", async ({ req, res }) => {
    const body = await parseJsonBody(req, UpsertMacroSchema);
    const saved = deps.promptMacros["upsert"]({
      id: body.id,
      trigger: body.trigger,
      title: body.title,
      body: body.body,
    });
    sendJson(res, 200, { ok: true, macro: saved, macros: deps.promptMacros["list"]() });
  });

  router.delete("/api/macros/:id", ({ res, params }) => {
    const resDel = deps.promptMacros["remove"](params["id"]!);
    sendJson(res, 200, { ...resDel, macros: deps.promptMacros["list"]() });
  });
}

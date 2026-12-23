import type { IncomingMessage, ServerResponse } from "node:http";
import { MethodNotAllowedError, NotFoundError, UnauthorizedError, normalizeHttpError } from "../protocol/errors.js";
import { isAuthorized } from "./auth.js";
import { sendJson } from "./codec.js";

export type HttpMethod = "GET" | "POST" | "PUT" | "PATCH" | "DELETE" | "HEAD" | "*";
export type AuthMode = "public" | "bearer";

export interface RouteContext {
  req: IncomingMessage;
  res: ServerResponse;
  url: URL;
  pathname: string;
  params: Record<string, string>;
  match?: RegExpMatchArray;
}

export type RouteHandler = (ctx: RouteContext) => Promise<void> | void;
/** Return true if the guard handled/ended the response; throw HttpError to reject; return false to continue routing. */
export type RouteGuard = (ctx: RouteContext) => Promise<boolean> | boolean;

interface CompiledRoute {
  methods: Set<HttpMethod>;
  auth: AuthMode;
  matcher: (pathname: string) => { params: Record<string, string>; match?: RegExpMatchArray } | null;
  handler: RouteHandler;
  methodNotAllowedMessage?: string;
}

function compilePattern(pattern: string | RegExp): CompiledRoute["matcher"] {
  if (pattern instanceof RegExp) {
    return (pathname: string) => {
      const m = pathname.match(pattern);
      return m ? { params: {}, match: m } : null;
    };
  }
  const paramNames: string[] = [];
  const escaped = pattern
    .split("/")
    .map((seg) => {
      if (seg.startsWith(":")) {
        paramNames.push(seg.slice(1));
        return "([^/]+)";
      }
      return seg.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
    })
    .join("/");
  const regex = new RegExp(`^${escaped}$`);
  return (pathname: string) => {
    const m = pathname.match(regex);
    if (!m) return null;
    const params: Record<string, string> = {};
    for (let i = 0; i < paramNames.length; i++) {
      const key = paramNames[i]!;
      const raw = m[i + 1] ?? "";
      try {
        params[key] = decodeURIComponent(raw);
      } catch {
        params[key] = raw;
      }
    }
    return { params, match: m };
  };
}

/**
 * Lightweight, zero-dependency declarative HTTP router with typed param extraction,
 * uniform auth gating, 405 Method Not Allowed support, and structured error mapping.
 */
export class HttpRouter {
  private readonly guards: Array<{ auth: AuthMode; guard: RouteGuard }> = [];
  private readonly routes: CompiledRoute[] = [];
  private readonly tokenProvider: () => string;
  private readonly defaultPort: number;

  constructor(tokenProvider: () => string, defaultPort = 4420) {
    this.tokenProvider = tokenProvider;
    this.defaultPort = defaultPort;
  }

  use(guard: RouteGuard, opts: { auth?: AuthMode } = {}): this {
    this.guards.push({ auth: opts.auth ?? "bearer", guard });
    return this;
  }

  on(
    methods: HttpMethod | HttpMethod[],
    pattern: string | RegExp,
    handler: RouteHandler,
    opts: { auth?: AuthMode; methodNotAllowedMessage?: string } = {},
  ): this {
    const list = Array.isArray(methods) ? methods : [methods];
    this.routes.push({
      methods: new Set(list),
      auth: opts.auth ?? "bearer",
      matcher: compilePattern(pattern),
      handler,
      methodNotAllowedMessage: opts.methodNotAllowedMessage,
    });
    return this;
  }

  get(pattern: string | RegExp, handler: RouteHandler, opts?: { auth?: AuthMode }): this {
    return this.on("GET", pattern, handler, opts);
  }

  post(pattern: string | RegExp, handler: RouteHandler, opts?: { auth?: AuthMode }): this {
    return this.on("POST", pattern, handler, opts);
  }

  patch(pattern: string | RegExp, handler: RouteHandler, opts?: { auth?: AuthMode }): this {
    return this.on("PATCH", pattern, handler, opts);
  }

  delete(pattern: string | RegExp, handler: RouteHandler, opts?: { auth?: AuthMode }): this {
    return this.on("DELETE", pattern, handler, opts);
  }

  async handle(req: IncomingMessage, res: ServerResponse): Promise<void> {
    try {
      const url = new URL(req.url || "/", `http://127.0.0.1:${this.defaultPort}`);
      const pathname = url.pathname;
      const method = (req.method || "GET").toUpperCase() as HttpMethod;

      for (const entry of this.guards) {
        if (entry.auth === "bearer" && pathname.startsWith("/api/") && !isAuthorized(req, this.tokenProvider())) {
          // Defer 401 until route check so public /api/preview/proxy/* still works
          continue;
        }
        const handled = await entry.guard({ req, res, url, pathname, params: {} });
        if (handled) return;
      }

      let matchedPathOnly: CompiledRoute | null = null;

      for (const route of this.routes) {
        const hit = route.matcher(pathname);
        if (!hit) continue;

        if (!route.methods.has("*") && !route.methods.has(method)) {
          if (!matchedPathOnly) matchedPathOnly = route;
          continue;
        }

        if (route.auth === "bearer" && !isAuthorized(req, this.tokenProvider())) {
          throw new UnauthorizedError("Unauthorized");
        }

        await route.handler({ req, res, url, pathname, params: hit.params, match: hit.match });
        return;
      }

      if (pathname.startsWith("/api/") && !isAuthorized(req, this.tokenProvider())) {
        throw new UnauthorizedError("Unauthorized");
      }
      if (matchedPathOnly) {
        throw new MethodNotAllowedError(matchedPathOnly.methodNotAllowedMessage || "Method not allowed");
      }
      throw new NotFoundError("Not found");
    } catch (err) {
      if (res.headersSent) {
        try { res.end(); } catch {}
        return;
      }
      const norm = normalizeHttpError(err);
      const body: Record<string, unknown> = { error: norm.message };
      if (norm.details !== undefined) body["details"] = norm.details;
      sendJson(res, norm.statusCode, body);
    }
  }
}

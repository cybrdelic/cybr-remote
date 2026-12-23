import http from "node:http";
import type { Server } from "node:http";
import { HttpRouter } from "../http/router.js";
import type { BridgeRouteDeps } from "../protocol/types.js";
import { registerActiveConversationRoutes } from "../routes/conversations.routes.js";
import { registerFilesAndGitRoutes } from "../routes/files-git.routes.js";
import { registerHealthAndSearchRoutes } from "../routes/health-search.routes.js";
import { registerProviderRoutes } from "../routes/providers.routes.js";
import { registerQueueRoutes } from "../routes/queue.routes.js";
import { registerTerminalAndPreviewRoutes } from "../routes/terminal-preview.routes.js";

/**
 * Builds the typed HTTP router wiring all 6 modular route groups in deterministic order.
 */
export function createBridgeRouter(deps: BridgeRouteDeps): HttpRouter {
  const router = new HttpRouter(() => deps.config.token, deps.config.port);

  // Order matters only where prefix patterns overlap (e.g. proxy & attachments before generic conversation paths)
  registerHealthAndSearchRoutes(router, deps);
  registerTerminalAndPreviewRoutes(router, deps);
  registerProviderRoutes(router, deps);
  registerFilesAndGitRoutes(router, deps);
  registerQueueRoutes(router, deps);
  registerActiveConversationRoutes(router, deps);

  return router;
}

/**
 * Creates a configured Node HTTP server backed by the typed Bridge router.
 * Pure factory — usable both by production bootstrap and loopback integration tests.
 */
export function createBridgeHttpServer(deps: BridgeRouteDeps): { server: Server; router: HttpRouter } {
  const router = createBridgeRouter(deps);
  const server = http.createServer((req, res) => {
    void router.handle(req, res);
  });
  server.keepAliveTimeout = 65_000;
  server.headersTimeout = 70_000;
  server.requestTimeout = 300_000;
  server.on("clientError", (err: NodeJS.ErrnoException, socket) => {
    if (err?.code === "ECONNRESET" || !socket.writable) return;
    try {
      socket.end("HTTP/1.1 400 Bad Request\r\nConnection: close\r\n\r\n");
    } catch {}
  });
  return { server, router };
}

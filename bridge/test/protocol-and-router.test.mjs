import test from "node:test";
import assert from "node:assert/strict";
import { createBridgeHttpServer } from "../dist/runtime/app.js";
import {
  GitActionSchema,
  HandoffSchema,
  HealthResponseSchema,
  QueueEnqueueSchema,
  RunCommandSchema,
  TerminalRunSchema,
  UpsertMacroSchema,
} from "../dist/protocol/schemas.js";
import { isPreviewRequestAuthorized, tokenMatches } from "../dist/http/auth.js";

function makeStubDeps(overrides = {}) {
  const emitted = [];
  const macros = [];
  return {
    emitted,
    deps: {
      config: { token: "test-secret-token-1234", port: 0 },
      brainRoot: process.cwd(),
      scratchRoot: process.cwd(),
      bridgeStartedAt: new Date().toISOString(),
      hostBootTime: new Date().toISOString(),
      bridgeSessionMode: "test",
      getLiveLsEnv: () => ({ lsAddress: "127.0.0.1:9999", csrfToken: "csrf", mtimeMs: 0, daemonMtimeMs: 0, pid: 1 }),
      isLsReachable: () => true,
      rediscoverLiveLsEnv: async () => ({ lsAddress: "", csrfToken: "", mtimeMs: 0, daemonMtimeMs: 0, pid: 0, reachable: false }),
      sseHub: {
        addClient: (_req, res) => { res.writeHead(200, { "Content-Type": "text/event-stream" }); res.end(": ok\n\n"); },
        emit: (type, payload) => emitted.push({ type, payload }),
        getClientCount: () => 0,
        close: () => {},
      },
      providerRegistry: {
        forConversation: () => ({
          kind: "gemini",
          label: "Gemini",
          sendTranscript: async (_req, res, id) => { res.writeHead(200, { "Content-Type": "application/json" }); res.end(JSON.stringify({ id, items: [] })); },
          getFullStepDetail: async () => ({ stepId: "s1", output: "full" }),
          getCommands: async () => ({ commands: [] }),
          getSubagentTranscript: async () => ({ items: [] }),
          getSubagents: async () => [],
          resolvePermission: async () => ({ ok: true }),
          buildBtwContext: async () => ({ contextSummary: "", cwd: process.cwd() }),
          runCommand: async (_id, cmd) => ({ ok: true, cmd }),
          sendMessage: async () => ({ ok: true }),
          stopTurn: async () => ({ ok: true }),
          forkFollowup: async () => ({ ok: true }),
          updateAnnotations: async (_id, ann) => ({ ok: true, annotations: ann }),
          deleteConversation: async () => ({ ok: true }),
        }),
      },
      codexManager: { isConfigured: () => false, liveByRawId: new Map(), metaByRawId: new Map() },
      claudeManager: { isConfigured: () => false, liveByRawId: new Map(), metaByRawId: new Map() },
      acpManager: {
        isInstalled: () => false,
        getStatusSummary: () => ({ agyInstalled: false, agyReady: false, acpActiveCount: 0 }),
        search: () => [],
        runHeadlessBtw: async ({ question }) => ({ ok: true, response: `ans:${question}` }),
      },
      providerHistory: { list: async () => ({ rows: [], errors: [] }), read: async () => null },
      nativeProviderHistory: { list: async () => ({ rows: [], nextCursor: "", warning: "", truncated: false }) },
      providerSettings: { getSnapshot: () => ({ providers: {} }), update: () => {} },
      providerModels: Object.assign(async () => ({ providers: [] }), { invalidate: () => {} }),
      messageQueue: {
        getQueue: () => ({ paused: false, items: [] }),
        enqueue: (_id, item) => ({ item: { id: "q1", ...item }, queue: { paused: false, items: [item] } }),
        setPaused: (_id, paused) => ({ paused, items: [] }),
        clearQueue: () => ({ paused: false, items: [] }),
        isDispatching: () => false,
        markDispatching: () => {},
        removeItem: () => ({ removed: null, queue: { paused: false, items: [] } }),
        updateItem: () => ({ queue: { paused: false, items: [] } }),
      },
      workspaceTools: {
        buildWorkspacesDirectory: () => ({ workspaces: [] }),
        listWorkspaceFiles: async () => ({ files: [], directories: [], workspaces: [] }),
        inspectGitWorkspace: async () => [],
        getConvWorkspaceInfo: async () => ({ roots: [] }),
      },
      terminalRunner: {
        listSessions: () => [],
        getHistory: () => [],
        run: ({ command }) => ({ id: "term_1", command, running: false, exitCode: 0, output: "ok" }),
        killSession: () => ({ ok: true }),
        getSession: () => null,
      },
      promptMacros: {
        list: () => macros,
        upsert: (m) => {
          const item = { id: m.id || `m_${macros.length + 1}`, ...m };
          macros.push(item);
          return item;
        },
        remove: (id) => ({ ok: true, id }),
      },
      feedCoordinator: { notifyListChanged: () => {}, markRecentlyTouched: () => {} },
      quickCache: new Map(),
      getUsageMemo: () => ({ ts: Date.now(), encoded: { rawBuf: Buffer.from('{"ok":true}'), gzBuf: null }, dirty: false }),
      markUsageDirty: () => {},
      refreshUsageMemoAsync: async () => ({}),
      scheduleUsageRefresh: () => {},
      buildEnrichedProviderUsage: async () => ({ version: 1, providers: [] }),
      claimAntigravityBankedReset: async () => ({}),
      isLsConnectionError: () => false,
      executeGitAction: async () => ({ ok: true }),
      inspectGitRepos: async () => [],
      parseTaskLogTail: () => ({ exists: false, running: false, content: "", nextOffset: 0 }),
      safeConvDirName: (id) => id,
      isNativeClaudeId: () => false,
      isStaticSnapshotProviderId: (id) => id.startsWith("provider:snapshot:"),
      detectListeningDevPorts: async () => [],
      extractPortsFromText: () => [],
      parseValidDevPort: (raw) => Number(raw) || null,
      proxyLocalDevRequest: (_req, res) => { res.writeHead(200); res.end("proxied"); },
      callConversationService: async () => ({ conversations: [] }),
      searchConversationsFullText: () => [],
      dispatchMessageToConversation: async (_id, body) => ({ ok: true, echoed: body.prompt }),
      scheduleQueueDrain: () => {},
      invalidateIdleGemCache: () => {},
      handleListConversations: async (_req, res) => { res.writeHead(200, { "Content-Type": "application/json" }); res.end(JSON.stringify({ conversations: [] })); },
      handleCreateConversation: async (_req, res, body) => { res.writeHead(200, { "Content-Type": "application/json" }); res.end(JSON.stringify({ ok: true, prompt: body.prompt })); },
      handleForkFollowup: async (_req, res) => { res.writeHead(200, { "Content-Type": "application/json" }); res.end(JSON.stringify({ ok: true })); },
      handleHandoff: async (_req, res, _id, body) => { res.writeHead(200, { "Content-Type": "application/json" }); res.end(JSON.stringify({ ok: true, targetProvider: body.targetProvider })); },
      warnOnError: () => {},
      ...overrides,
    },
  };
}

test("protocol schemas validate required fields and reject malformed payloads", () => {
  assert.equal(TerminalRunSchema.parse({ command: "git status" }).command, "git status");
  assert.throws(() => TerminalRunSchema.parse({ command: "   " }));
  assert.throws(() => UpsertMacroSchema.parse({ trigger: "ship", body: "" }));
  assert.throws(() => RunCommandSchema.parse({ command: "" }));
  assert.throws(() => HandoffSchema.parse({ targetProvider: "" }));
  assert.throws(() => GitActionSchema.parse({ action: "" }));
  assert.equal(QueueEnqueueSchema.parse({ prompt: "hi" }).mode, "send");
});

test("auth performs constant-time bearer & preview cookie verification", () => {
  assert.equal(tokenMatches("abc123", "abc123"), true);
  assert.equal(tokenMatches("abc124", "abc123"), false);
  assert.equal(tokenMatches("", "abc123"), false);

  const req = { headers: { cookie: "other=1; cybr_preview_token=secret%20tok" } };
  const url = new URL("http://127.0.0.1:4420/api/preview/proxy/3000/");
  assert.deepEqual(isPreviewRequestAuthorized(req, url, "secret tok"), { ok: true, fromQuery: false });

  const qUrl = new URL("http://127.0.0.1:4420/api/preview/proxy/3000/?token=secret%20tok");
  assert.deepEqual(isPreviewRequestAuthorized({ headers: {} }, qUrl, "secret tok"), { ok: true, fromQuery: true });
});

test("typed modular HTTP router enforces auth, Zod 400 validation, 405 read-only guards, and 200 routes", async () => {
  const { deps } = makeStubDeps();
  const { server } = createBridgeHttpServer(deps);
  await new Promise((resolve) => server.listen(0, "127.0.0.1", resolve));
  const { port } = server.address();
  const base = `http://127.0.0.1:${port}`;
  const auth = { Authorization: "Bearer test-secret-token-1234", "Content-Type": "application/json" };

  try {
    // 1. Public /health matches HealthResponseSchema
    const hRes = await fetch(`${base}/health`);
    assert.equal(hRes.status, 200);
    const hJson = HealthResponseSchema.parse(await hRes.json());
    assert.equal(hJson.ok, true);
    assert.equal(hJson.authenticated, false);

    // 2. Unauthenticated /api/* returns 401
    const unauth = await fetch(`${base}/api/conversations`);
    assert.equal(unauth.status, 401);

    // 3. Invalid Zod body returns structured 400 with field details
    const badTerm = await fetch(`${base}/api/terminal/run`, {
      method: "POST",
      headers: auth,
      body: JSON.stringify({ command: "" }),
    });
    assert.equal(badTerm.status, 400);
    const badJson = await badTerm.json();
    assert.ok(Array.isArray(badJson.details) && badJson.details.length > 0);

    // 4. Valid macro CRUD roundtrip
    const createMacro = await fetch(`${base}/api/macros`, {
      method: "POST",
      headers: auth,
      body: JSON.stringify({ trigger: "ship", title: "Ship Check", body: "Run tests in {{workspace}}" }),
    });
    assert.equal(createMacro.status, 200);
    const mJson = await createMacro.json();
    assert.equal(mJson.ok, true);
    assert.equal(mJson.macros.length, 1);

    // 5. Read-only model catalogue rejects POST with 405
    const roModels = await fetch(`${base}/api/models/providers`, { method: "POST", headers: auth, body: "{}" });
    assert.equal(roModels.status, 405);

    // 6. Static snapshot provider rejects mutations with 405
    const roSnap = await fetch(`${base}/api/conversations/provider%3Asnapshot%3A1/message`, {
      method: "POST",
      headers: auth,
      body: JSON.stringify({ prompt: "hello" }),
    });
    assert.equal(roSnap.status, 405);

    // 7. Unknown /api route returns 404 when authorized
    const nf = await fetch(`${base}/api/does-not-exist`, { headers: auth });
    assert.equal(nf.status, 404);
  } finally {
    await new Promise((resolve) => server.close(resolve));
  }
});

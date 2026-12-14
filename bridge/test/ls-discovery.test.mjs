import test from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";
import fsp from "node:fs/promises";
import http from "node:http";
import os from "node:os";
import path from "node:path";
import {
  discoverLiveLsEnvAsync,
  listDaemonLsCandidates,
  probeLsCandidate,
  readLiveLsEnv,
} from "../gemini-helpers.mjs";

function startMockLsServer(expectedToken) {
  return new Promise((resolve, reject) => {
    const server = http.createServer((req, res) => {
      if (req.method === "POST" && req.url === "/exa.language_server_pb.LanguageServerService/GetUserStatus") {
        const tok = req.headers["x-antigravity-csrf-token"];
        if (tok !== expectedToken) {
          res.writeHead(401, { "Content-Type": "application/json" });
          res.end(JSON.stringify({ error: "Unauthorized" }));
          return;
        }
        res.writeHead(200, { "Content-Type": "application/json" });
        res.end(JSON.stringify({ userStatus: { ok: true } }));
        return;
      }
      res.writeHead(404);
      res.end();
    });
    server.on("error", reject);
    server.listen(0, "127.0.0.1", () => {
      const addr = server.address();
      resolve({
        server,
        port: addr.port,
        close: () => new Promise((r) => server.close(() => r())),
      });
    });
  });
}

async function getUnusedLocalPort() {
  return await new Promise((resolve, reject) => {
    const srv = http.createServer();
    srv.on("error", reject);
    srv.listen(0, "127.0.0.1", () => {
      const { port } = srv.address();
      srv.close(() => resolve(port));
    });
  });
}

test("listDaemonLsCandidates filters invalid files and ranks live hub files newest-first", async (t) => {
  const dir = await fsp.mkdtemp(path.join(os.tmpdir(), "cybr-daemon-list-"));
  t.after(() => fsp.rm(dir, { recursive: true, force: true }));

  await fsp.writeFile(path.join(dir, "broken.json"), "{bad json", "utf8");
  await fsp.writeFile(path.join(dir, "missing_token.json"), JSON.stringify({ pid: 100, httpPort: 50001 }), "utf8");
  await fsp.writeFile(path.join(dir, "bad_port.json"), JSON.stringify({ pid: 100, httpPort: 99999, csrfToken: "x" }), "utf8");

  const deadHub = path.join(dir, "hub_51001.json");
  const liveOther = path.join(dir, "other_51002.json");
  const liveOlderHub = path.join(dir, "hub_51003.json");
  const liveNewerHub = path.join(dir, "hub_51004.json");

  await fsp.writeFile(deadHub, JSON.stringify({ pid: 22222, httpPort: 51001, csrfToken: "tok-dead" }), "utf8");
  await fsp.writeFile(liveOther, JSON.stringify({ pid: 11111, httpPort: 51002, csrfToken: "tok-other" }), "utf8");
  await fsp.writeFile(liveOlderHub, "\uFEFF" + JSON.stringify({ pid: 11111, httpPort: 51003, csrfToken: "tok-old" }), "utf8");
  await fsp.writeFile(liveNewerHub, JSON.stringify({ pid: 11111, httpPort: 51004, csrfToken: "tok-new" }), "utf8");

  const now = Date.now();
  await fsp.utimes(deadHub, new Date(now), new Date(now));
  await fsp.utimes(liveOther, new Date(now + 1000), new Date(now + 1000));
  await fsp.utimes(liveOlderHub, new Date(now - 5000), new Date(now - 5000));
  await fsp.utimes(liveNewerHub, new Date(now + 2000), new Date(now + 2000));

  const cands = listDaemonLsCandidates(dir, {
    isPidAliveFn: (pid) => pid === 11111,
  });

  assert.equal(cands.length, 4);
  assert.deepEqual(
    cands.map((c) => c.fileName),
    ["hub_51004.json", "hub_51003.json", "other_51002.json", "hub_51001.json"],
  );
  assert.equal(cands[0].pidAlive, true);
  assert.equal(cands[0].lsAddress, "localhost:51004");
  assert.equal(cands[3].pidAlive, false);
});

test("readLiveLsEnv with daemonDir auto-discovers live daemon, resists stale env, avoids token thrash, and hot-switches", async (t) => {
  const dir = await fsp.mkdtemp(path.join(os.tmpdir(), "cybr-read-daemon-"));
  t.after(() => fsp.rm(dir, { recursive: true, force: true }));

  const daemonDir = path.join(dir, "daemon");
  await fsp.mkdir(daemonDir, { recursive: true });
  const lsEnvPath = path.join(dir, "ls-env.json");

  let alivePids = new Set([3001]);
  await fsp.writeFile(
    path.join(daemonDir, "hub_60101.json"),
    JSON.stringify({ pid: 3001, httpPort: 60101, csrfToken: "tok-60101" }),
    "utf8",
  );
  // Stale ls-env.json from dead session
  await fsp.writeFile(
    lsEnvPath,
    JSON.stringify({ lsAddress: "localhost:64705", csrfToken: "tok-dead" }),
    "utf8",
  );

  // Stale process env pointing to dead port must NOT override live daemon
  const initial = readLiveLsEnv(lsEnvPath, {
    daemonDir,
    env: { ANTIGRAVITY_LS_ADDRESS: "localhost:64705", ANTIGRAVITY_CSRF_TOKEN: "tok-stale-env" },
    isPidAliveFn: (pid) => alivePids.has(pid),
  });
  assert.equal(initial.lsAddress, "localhost:60101");
  assert.equal(initial.csrfToken, "tok-60101");
  assert.equal(initial.pid, 3001);

  // Persisted ls-env.json must be BOM-free
  const rawSaved = fs.readFileSync(lsEnvPath, "utf8");
  assert.equal(rawSaved.charCodeAt(0) === 0xfeff, false);
  assert.equal(JSON.parse(rawSaved).lsAddress, "localhost:60101");

  // If ls-env.json has an alternate valid token for the SAME live port, do not flip-flop
  const future1 = new Date(Date.now() + 2000);
  await fsp.writeFile(
    lsEnvPath,
    JSON.stringify({ lsAddress: "127.0.0.1:60101", csrfToken: "tok-env-same-port" }),
    "utf8",
  );
  await fsp.utimes(lsEnvPath, future1, future1);
  const samePort = readLiveLsEnv(lsEnvPath, {
    daemonDir,
    env: {},
    prevState: initial,
    isPidAliveFn: (pid) => alivePids.has(pid),
  });
  assert.equal(samePort.lsAddress, "127.0.0.1:60101");
  assert.equal(samePort.csrfToken, "tok-env-same-port");
  assert.equal(samePort.reloaded, true);

  const stableSamePort = readLiveLsEnv(lsEnvPath, {
    daemonDir,
    env: {},
    prevState: samePort,
    isPidAliveFn: (pid) => alivePids.has(pid),
  });
  assert.equal(stableSamePort.reloaded, false);
  assert.equal(stableSamePort.csrfToken, "tok-env-same-port");

  // Previous PID dies and new live daemon starts on a fresh port -> hot-switch
  alivePids = new Set([3002]);
  const future2 = new Date(Date.now() + 4000);
  await fsp.writeFile(
    path.join(daemonDir, "hub_60102.json"),
    JSON.stringify({ pid: 3002, httpPort: 60102, csrfToken: "tok-60102" }),
    "utf8",
  );
  await fsp.utimes(daemonDir, future2, future2);

  const switched = readLiveLsEnv(lsEnvPath, {
    daemonDir,
    env: {},
    prevState: stableSamePort,
    isPidAliveFn: (pid) => alivePids.has(pid),
  });
  assert.equal(switched.lsAddress, "localhost:60102");
  assert.equal(switched.csrfToken, "tok-60102");
  assert.equal(switched.pid, 3002);
  assert.equal(switched.reloaded, true);
});

test("discoverLiveLsEnvAsync skips reused-PID dead ports, handles port rollover, and detects offline state", async (t) => {
  const dir = await fsp.mkdtemp(path.join(os.tmpdir(), "cybr-discover-async-"));
  t.after(() => fsp.rm(dir, { recursive: true, force: true }));

  const daemonDir = path.join(dir, "daemon");
  await fsp.mkdir(daemonDir, { recursive: true });
  const lsEnvPath = path.join(dir, "ls-env.json");

  const deadPort = await getUnusedLocalPort();
  const srv1 = await startMockLsServer("tok-srv-1");
  t.after(() => srv1.close());

  // Newer hub file with a reused live PID (process.pid) on a dead port, plus valid srv1
  const deadHubPath = path.join(daemonDir, `hub_${deadPort}.json`);
  const liveHub1Path = path.join(daemonDir, `hub_${srv1.port}.json`);
  await fsp.writeFile(
    liveHub1Path,
    JSON.stringify({ pid: process.pid, httpPort: srv1.port, csrfToken: "tok-srv-1" }),
    "utf8",
  );
  await fsp.writeFile(
    deadHubPath,
    JSON.stringify({ pid: process.pid, httpPort: deadPort, csrfToken: "tok-dead" }),
    "utf8",
  );
  const now = Date.now();
  await fsp.utimes(liveHub1Path, new Date(now - 2000), new Date(now - 2000));
  await fsp.utimes(deadHubPath, new Date(now + 2000), new Date(now + 2000));

  assert.equal(await probeLsCandidate({ lsAddress: `localhost:${srv1.port}`, csrfToken: "wrong-tok" }), false);
  assert.equal(await probeLsCandidate({ lsAddress: `localhost:${srv1.port}`, csrfToken: "tok-srv-1" }), true);

  const found1 = await discoverLiveLsEnvAsync(lsEnvPath, {
    daemonDir,
    env: {},
    probeTimeoutMs: 1000,
  });
  assert.equal(found1.found, true);
  assert.equal(found1.reachable, true);
  assert.equal(found1.lsAddress, `localhost:${srv1.port}`);
  assert.equal(found1.csrfToken, "tok-srv-1");
  assert.equal(JSON.parse(fs.readFileSync(lsEnvPath, "utf8")).lsAddress, `localhost:${srv1.port}`);

  // Simulate Antigravity restarting on a new port
  await srv1.close();
  const srv2 = await startMockLsServer("tok-srv-2");
  t.after(() => srv2.close());
  const liveHub2Path = path.join(daemonDir, `hub_${srv2.port}.json`);
  await fsp.writeFile(
    liveHub2Path,
    JSON.stringify({ pid: process.pid, httpPort: srv2.port, csrfToken: "tok-srv-2" }),
    "utf8",
  );
  await fsp.utimes(liveHub2Path, new Date(now + 5000), new Date(now + 5000));

  const found2 = await discoverLiveLsEnvAsync(lsEnvPath, {
    daemonDir,
    env: {},
    prevState: found1,
    probeTimeoutMs: 1000,
  });
  assert.equal(found2.found, true);
  assert.equal(found2.reachable, true);
  assert.equal(found2.reloaded, true);
  assert.equal(found2.lsAddress, `localhost:${srv2.port}`);
  assert.equal(found2.csrfToken, "tok-srv-2");
  assert.equal(JSON.parse(fs.readFileSync(lsEnvPath, "utf8")).lsAddress, `localhost:${srv2.port}`);

  // All servers offline -> returns found: false, reachable: false
  await srv2.close();
  const offline = await discoverLiveLsEnvAsync(lsEnvPath, {
    daemonDir,
    env: {},
    prevState: found2,
    probeTimeoutMs: 500,
  });
  assert.equal(offline.found, false);
  assert.equal(offline.reachable, false);
});

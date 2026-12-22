import assert from "node:assert/strict";
import { execFileSync } from "node:child_process";
import fs from "node:fs";
import http from "node:http";
import os from "node:os";
import path from "node:path";
import test from "node:test";
import { buildSseHub } from "../conversation-tools.mjs";
import { extractPortsFromText, parseNetstatListeningPorts, parseValidDevPort, proxyLocalDevRequest } from "../dev-preview.mjs";
import { buildSingleHunkPatch, executeGitAction, parseUnifiedDiffHunks } from "../git-workspace.mjs";
import { createPromptMacrosStore } from "../prompt-macros.mjs";
import { createTerminalRunner } from "../terminal-runner.mjs";

test("buildSseHub concatenates rapid transcript_delta and terminal_output chunks without dropping tokens", async () => {
  const hub = buildSseHub({ heartbeatMs: 60_000, coalesceMs: 120 });
  const frames = [];
  const fakeReq = { on() {} };
  const fakeRes = {
    writableEnded: false,
    destroyed: false,
    writableLength: 0,
    writeHead() {},
    write(chunk) { frames.push(String(chunk)); },
    end() { this.writableEnded = true; },
    on() {},
  };
  hub.addClient(fakeReq, fakeRes, "conv-1");

  hub.emit("transcript_delta", { convId: "conv-1", stepIndex: 3, kind: "text", delta: "Hel" });
  hub.emit("transcript_delta", { convId: "conv-1", stepIndex: 3, kind: "text", delta: "lo " });
  hub.emit("transcript_delta", { convId: "conv-1", stepIndex: 3, kind: "text", delta: "world!" });
  hub.emit("terminal_output", { sessionId: "t1", chunk: "line1\n", done: false });
  hub.emit("terminal_output", { sessionId: "t1", chunk: "line2\n", done: false });

  await new Promise((r) => setTimeout(r, 95));
  hub.close();

  const textDeltas = frames
    .filter((f) => f.includes("event: transcript_delta"))
    .map((f) => JSON.parse(f.split("data: ")[1].trim()).delta)
    .join("");
  assert.equal(textDeltas, "Hello world!");

  const termChunks = frames
    .filter((f) => f.includes("event: terminal_output"))
    .map((f) => JSON.parse(f.split("data: ")[1].trim()).chunk)
    .join("");
  assert.equal(termChunks, "line1\nline2\n");
});

test("createTerminalRunner executes commands, captures output, tracks history, and cleans up", async () => {
  const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), "cybr-term-"));
  try {
    const events = [];
    const runner = createTerminalRunner({
      sseHub: {
        emit: (type, payload) => events.push({ type, payload }),
        sendNow: (type, payload) => events.push({ type, payload }),
      },
      resolveCwd: () => tmpDir,
    });
    const sess = runner.run({ command: "echo CYBR_TERM_OK", cwd: tmpDir, timeoutMs: 8000 });
    assert.ok(sess.id.startsWith("term_"));

    const deadline = Date.now() + 6000;
    let cur = runner.getSession(sess.id);
    while (cur && cur.running && Date.now() < deadline) {
      await new Promise((r) => setTimeout(r, 40));
      cur = runner.getSession(sess.id);
    }
    assert.equal(cur.running, false);
    assert.equal(cur.exitCode, 0);
    assert.match(cur.output, /CYBR_TERM_OK/);
    assert.equal(runner.getHistory()[0].command, "echo CYBR_TERM_OK");
    assert.ok(events.some((e) => e.type === "terminal_output" && e.payload.done === true));
    runner.closeAll();
  } finally {
    fs.rmSync(tmpDir, { recursive: true, force: true });
  }
});

test("dev-preview parses netstat/text ports and proxies 127.0.0.1 HTTP cleanly", async () => {
  const sampleNetstat = [
    "  TCP    127.0.0.1:5173         0.0.0.0:0              LISTENING       1234",
    "  TCP    0.0.0.0:4420           0.0.0.0:0              LISTENING       9999",
    "  TCP    [::1]:3000             [::]:0                 LISTENING       5678",
    "  TCP    127.0.0.1:55123        0.0.0.0:0              LISTENING       7777",
  ].join("\n");
  const ports = parseNetstatListeningPorts(sampleNetstat, new Set([4420]));
  assert.deepEqual(ports, [3000, 5173]);
  assert.deepEqual(extractPortsFromText("Ready at http://localhost:8080 and http://127.0.0.1:4420", new Set([4420])), [8080]);
  assert.equal(parseValidDevPort("80"), 0);
  assert.equal(parseValidDevPort("5173", new Set([4420])), 5173);

  // Live loopback proxy smoke test
  const upstream = http.createServer((req, res) => {
    if (req.url === "/redirect") {
      res.writeHead(302, { Location: "/app" });
      return res.end();
    }
    res.writeHead(200, { "Content-Type": "text/plain" });
    res.end(`UPSTREAM:${req.url}`);
  });
  await new Promise((r) => upstream.listen(0, "127.0.0.1", r));
  const upPort = upstream.address().port;

  const proxySrv = http.createServer((req, res) => {
    proxyLocalDevRequest(req, res, upPort, req.url || "/", { proxyPrefix: `/api/preview/proxy/${upPort}` });
  });
  await new Promise((r) => proxySrv.listen(0, "127.0.0.1", r));
  const proxyPort = proxySrv.address().port;

  try {
    const r1 = await fetch(`http://127.0.0.1:${proxyPort}/hello?x=1`);
    assert.equal(r1.status, 200);
    assert.equal(await r1.text(), "UPSTREAM:/hello?x=1");

    const r2 = await fetch(`http://127.0.0.1:${proxyPort}/redirect`, { redirect: "manual" });
    assert.equal(r2.status, 302);
    assert.equal(r2.headers.get("location"), `/api/preview/proxy/${upPort}/app`);
  } finally {
    proxySrv.close();
    upstream.close();
  }
});

test("git-workspace supports hunk parsing, stage_hunk, and discard_hunk cleanly", async () => {
  const repoDir = fs.mkdtempSync(path.join(os.tmpdir(), "cybr-hunk-"));
  try {
    execFileSync("git", ["init"], { cwd: repoDir, stdio: "ignore" });
    execFileSync("git", ["config", "user.email", "test@example.com"], { cwd: repoDir, stdio: "ignore" });
    execFileSync("git", ["config", "user.name", "Test"], { cwd: repoDir, stdio: "ignore" });
    const filePath = path.join(repoDir, "sample.txt");
    const baseLines = Array.from({ length: 24 }, (_, i) => `line ${i + 1}`);
    fs.writeFileSync(filePath, baseLines.join("\n") + "\n", "utf8");
    execFileSync("git", ["add", "sample.txt"], { cwd: repoDir, stdio: "ignore" });
    execFileSync("git", ["commit", "-m", "init"], { cwd: repoDir, stdio: "ignore" });

    // Edit top hunk and bottom hunk so git produces 2 distinct hunks
    const modLines = baseLines.slice();
    modLines[1] = "line 2 EDITED_TOP";
    modLines[21] = "line 22 EDITED_BOTTOM";
    fs.writeFileSync(filePath, modLines.join("\n") + "\n", "utf8");

    const rawDiff = execFileSync("git", ["-C", repoDir, "diff", "--", "sample.txt"], { encoding: "utf8" });
    const parsed = parseUnifiedDiffHunks(rawDiff);
    assert.equal(parsed.hunks.length, 2);
    assert.ok(buildSingleHunkPatch(rawDiff, 0).includes("EDITED_TOP"));
    assert.ok(!buildSingleHunkPatch(rawDiff, 0).includes("EDITED_BOTTOM"));

    // Stage only hunk 0
    const stRes = await executeGitAction({
      roots: [repoDir],
      workspace: repoDir,
      action: "stage_hunk",
      filePath: "sample.txt",
      hunkIndex: 0,
    });
    assert.equal(stRes.ok, true);
    const stagedDiff = execFileSync("git", ["-C", repoDir, "diff", "--cached", "--", "sample.txt"], { encoding: "utf8" });
    assert.match(stagedDiff, /EDITED_TOP/);
    assert.doesNotMatch(stagedDiff, /EDITED_BOTTOM/);

    // Discard remaining unstaged hunk (now hunk 0 in unstaged diff)
    const discRes = await executeGitAction({
      roots: [repoDir],
      workspace: repoDir,
      action: "discard_hunk",
      filePath: "sample.txt",
      hunkIndex: 0,
      confirm: true,
    });
    assert.equal(discRes.ok, true);
    const finalContent = fs.readFileSync(filePath, "utf8");
    assert.match(finalContent, /EDITED_TOP/);
    assert.doesNotMatch(finalContent, /EDITED_BOTTOM/);
  } finally {
    fs.rmSync(repoDir, { recursive: true, force: true });
  }
});

test("createPromptMacrosStore persists upsert and delete cleanly", () => {
  const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), "cybr-macros-"));
  const file = path.join(tmpDir, "prompt-macros.json");
  try {
    const store = createPromptMacrosStore(file);
    assert.ok(store.list().length >= 3);
    const added = store.upsert({ trigger: "/My Macro!", title: "My Macro", body: "Check {{workspace}}" });
    assert.equal(added.trigger, "my-macro");

    const store2 = createPromptMacrosStore(file);
    assert.ok(store2.list().some((m) => m.trigger === "my-macro" && m.body === "Check {{workspace}}"));

    const del = store2.remove(added.id);
    assert.equal(del.removed, true);
    assert.ok(!store2.list().some((m) => m.trigger === "my-macro"));
  } finally {
    fs.rmSync(tmpDir, { recursive: true, force: true });
  }
});

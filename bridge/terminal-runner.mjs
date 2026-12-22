import { spawn } from "node:child_process";
import crypto from "node:crypto";
import fs from "node:fs";
import path from "node:path";
import { stripAnsi } from "./conversation-tools.mjs";

const MAX_OUTPUT_CHARS = 256 * 1024;
const MAX_SESSIONS = 24;
const MAX_HISTORY = 40;
const DEFAULT_TIMEOUT_MS = 120_000;
const MAX_TIMEOUT_MS = 600_000;

/**
 * Managed direct remote shell runner for CybrRemote's Terminal sheet.
 * Executes commands inside verified workspace directories, streams stripped ANSI chunks via SSE,
 * supports instant kill, bounded ring-buffer output, and recent command history.
 */
export function createTerminalRunner({ sseHub = null, resolveCwd = null } = {}) {
  const sessions = new Map(); // id -> session state
  const history = [];

  function pushHistory(command, cwd) {
    const clean = String(command || "").trim();
    if (!clean) return;
    const idx = history.findIndex((h) => h.command === clean);
    if (idx >= 0) history.splice(idx, 1);
    history.unshift({ command: clean, cwd: String(cwd || ""), ts: Date.now() });
    if (history.length > MAX_HISTORY) history.length = MAX_HISTORY;
  }

  function trimOldSessions() {
    if (sessions.size <= MAX_SESSIONS) return;
    const sorted = Array.from(sessions.values())
      .filter((s) => !s.running)
      .sort((a, b) => (a.finishedAtMs || a.startedAtMs) - (b.finishedAtMs || b.startedAtMs));
    while (sessions.size > MAX_SESSIONS && sorted.length) {
      const drop = sorted.shift();
      sessions.delete(drop.id);
    }
  }

  function snapshot(s, includeOutput = true) {
    return {
      id: s.id,
      command: s.command,
      cwd: s.cwd,
      running: s.running,
      exitCode: s.exitCode,
      timedOut: s.timedOut,
      killed: s.killed,
      startedAtMs: s.startedAtMs,
      finishedAtMs: s.finishedAtMs,
      outputBytes: s.output.length,
      ...(includeOutput ? { output: s.output } : {}),
    };
  }

  function appendChunk(s, rawBuf) {
    const clean = stripAnsi(Buffer.isBuffer(rawBuf) ? rawBuf.toString("utf8") : String(rawBuf || ""));
    if (!clean) return;
    s.output += clean;
    if (s.output.length > MAX_OUTPUT_CHARS) {
      s.output = s.output.slice(s.output.length - MAX_OUTPUT_CHARS);
    }
    sseHub?.emit?.("terminal_output", {
      sessionId: s.id,
      chunk: clean,
      done: false,
      running: true,
    });
  }

  function run({ command = "", cwd = "", timeoutMs = DEFAULT_TIMEOUT_MS } = {}) {
    const cmdStr = String(command || "").trim();
    if (!cmdStr) {
      throw Object.assign(new Error("Command is required"), { statusCode: 400 });
    }
    const targetCwd = typeof resolveCwd === "function"
      ? resolveCwd(cwd)
      : path.resolve(String(cwd || process.cwd()));
    if (!targetCwd || !fs.existsSync(targetCwd) || !fs.statSync(targetCwd).isDirectory()) {
      throw Object.assign(new Error("Workspace directory does not exist"), { statusCode: 400 });
    }

    const clampedTimeout = Math.max(2000, Math.min(MAX_TIMEOUT_MS, Number(timeoutMs) || DEFAULT_TIMEOUT_MS));
    const id = `term_${Date.now().toString(36)}_${crypto.randomBytes(3).toString("hex")}`;
    const isWin = process.platform === "win32";
    const shellExe = isWin ? "powershell.exe" : (process.env.SHELL || "/bin/sh");
    const shellArgs = isWin
      ? ["-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-Command", cmdStr]
      : ["-c", cmdStr];

    const child = spawn(shellExe, shellArgs, {
      cwd: targetCwd,
      windowsHide: true,
      stdio: ["ignore", "pipe", "pipe"],
      env: { ...process.env, TERM: "dumb", NO_COLOR: "1", FORCE_COLOR: "0" },
    });

    const sess = {
      id,
      command: cmdStr,
      cwd: targetCwd,
      child,
      running: true,
      exitCode: null,
      timedOut: false,
      killed: false,
      startedAtMs: Date.now(),
      finishedAtMs: 0,
      output: "",
      timer: null,
    };
    sessions.set(id, sess);
    pushHistory(cmdStr, targetCwd);
    trimOldSessions();

    const finish = (code) => {
      if (!sess.running) return;
      sess.running = false;
      sess.exitCode = typeof code === "number" ? code : (sess.killed ? 137 : 1);
      sess.finishedAtMs = Date.now();
      if (sess.timer) {
        clearTimeout(sess.timer);
        sess.timer = null;
      }
      sess.child = null;
      sseHub?.sendNow?.("terminal_output", {
        sessionId: sess.id,
        chunk: "",
        done: true,
        running: false,
        exitCode: sess.exitCode,
        timedOut: sess.timedOut,
        killed: sess.killed,
      });
    };

    child.stdout?.on("data", (buf) => appendChunk(sess, buf));
    child.stderr?.on("data", (buf) => appendChunk(sess, buf));
    child.on("error", (err) => {
      appendChunk(sess, `\n[spawn error] ${err?.message || err}\n`);
      finish(1);
    });
    child.on("close", (code) => finish(code));

    sess.timer = setTimeout(() => {
      if (!sess.running) return;
      sess.timedOut = true;
      appendChunk(sess, `\n[timed out after ${Math.round(clampedTimeout / 1000)}s]\n`);
      killSession(id);
    }, clampedTimeout);
    sess.timer.unref?.();

    return snapshot(sess, true);
  }

  function killSession(id) {
    const sess = sessions.get(String(id || ""));
    if (!sess) return { ok: false, error: "Session not found" };
    if (!sess.running || !sess.child) return { ok: true, session: snapshot(sess, false) };
    sess.killed = true;
    const pid = sess.child.pid;
    try {
      if (process.platform === "win32" && pid) {
        spawn("taskkill", ["/PID", String(pid), "/T", "/F"], { windowsHide: true, stdio: "ignore" }).unref?.();
      } else {
        sess.child.kill("SIGKILL");
      }
    } catch {}
    return { ok: true, session: snapshot(sess, false) };
  }

  function getSession(id) {
    const sess = sessions.get(String(id || ""));
    return sess ? snapshot(sess, true) : null;
  }

  function listSessions() {
    return Array.from(sessions.values())
      .sort((a, b) => b.startedAtMs - a.startedAtMs)
      .map((s) => snapshot(s, false));
  }

  function getHistory() {
    return history.slice();
  }

  function closeAll() {
    for (const s of sessions.values()) {
      if (s.running) killSession(s.id);
      if (s.timer) clearTimeout(s.timer);
    }
  }

  return {
    run,
    killSession,
    getSession,
    listSessions,
    getHistory,
    closeAll,
  };
}

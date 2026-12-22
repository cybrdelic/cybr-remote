import fs from "node:fs";
import path from "node:path";

const MODEL_SLUG_ALIASES = new Map([
  ["gemini-4-neon-high", ["gemini 4 neon (high)"]],
  ["gemini-4-neon-xhigh", ["gemini 4 neon (xhigh)"]],
  ["gemini-4-neon-medium", ["gemini 4 neon (medium)"]],
  ["gemini-4-neon-low", ["gemini 4 neon (low)"]],
  ["gemini-4-carbon-high", ["gemini 4 carbon (high)"]],
  ["gemini-4-carbon-medium", ["gemini 4 carbon (medium)"]],
  ["gemini-4-carbon-low", ["gemini 4 carbon (low)"]],
  ["gemini-4-hydrogen-xhigh", ["gemini 4 hydrogen (xhigh)"]],
  ["gemini-4-hydrogen-high", ["gemini 4 hydrogen (high)"]],
  ["gemini-4-hydrogen-medium", ["gemini 4 hydrogen (medium)"]],
  ["gemini-4-hydrogen-low", ["gemini 4 hydrogen (low)"]],
  ["orchestrator", ["orchestrator (neon)", "orchestrator (auto)"]],
  ["gemini-pro-orchestrator-neon", ["orchestrator (neon)"]],
  ["gemini-pro-orchestrator", ["orchestrator (carbon)"]],
  ["gemini-pro-orchestrator-argon", ["orchestrator (argon)"]],
  ["claude-opus-5-6-high", ["claude opus 5.6 (high)"]],
  ["claude-opus-5-6-medium", ["claude opus 5.6 (medium)"]],
  ["claude-opus-5-6-low", ["claude opus 5.6 (low)"]],
  ["claude-sonnet-5-6-high", ["claude sonnet 5.6 (high)"]],
  ["claude-sonnet-5-6-medium", ["claude sonnet 5.6 (medium)"]],
  ["claude-sonnet-5-6-low", ["claude sonnet 5.6 (low)"]],
  ["claude-opus-5-5-high", ["claude opus 5.5 (high)"]],
  ["claude-opus-5-5-medium", ["claude opus 5.5 (medium)"]],
  ["claude-opus-5-5-low", ["claude opus 5.5 (low)"]],
  ["claude-sonnet-5-5-high", ["claude sonnet 5.5 (high)"]],
  ["claude-sonnet-5-5-medium", ["claude sonnet 5.5 (medium)"]],
  ["claude-sonnet-5-5-low", ["claude sonnet 5.5 (low)"]],
]);

/**
 * Resolves direct language_server.exe invocation from agentapi.bat so prompts with newlines,
 * quotes, %, &, |, or ^ bypass cmd.exe batch parsing completely.
 */
export function resolveAgentApiCommand(
  targetPath,
  { existsSync = fs.existsSync, readFileSync = fs.readFileSync } = {},
) {
  if (!targetPath) return null;
  if (!/\.(?:bat|cmd)$/i.test(targetPath)) {
    return existsSync(targetPath) ? { command: targetPath, prefixArgs: [], direct: true } : null;
  }
  if (!existsSync(targetPath)) return null;
  try {
    const content = readFileSync(targetPath, "utf8");
    const quoted = content.match(/"([^"\r\n]*?language_server[^"\r\n]*\.exe)"\s+agentapi\b/i);
    const bare = content.match(/(?:^|\s)([^\s"\r\n]*?language_server[^\s"\r\n]*\.exe)\s+agentapi\b/im);
    const exePath = (quoted?.[1] || bare?.[1] || "").trim();
    if (exePath && existsSync(exePath)) {
      return { command: exePath, prefixArgs: ["agentapi"], direct: true };
    }
  } catch {}
  return { command: "cmd.exe", prefixArgs: ["/c", targetPath], direct: false };
}

function stripBom(text) {
  return String(text || "").replace(/^\uFEFF/, "");
}

function extractPortKey(lsAddress) {
  const raw = String(lsAddress || "").trim();
  if (!raw) return "";
  const m = raw.match(/(?:^|:)(\d{1,5})$/);
  if (!m) return "";
  const port = Number(m[1]);
  return Number.isInteger(port) && port >= 1 && port <= 65535 ? String(port) : "";
}

function safeStatMtimeMs(targetPath, { existsSync = fs.existsSync, statSync = fs.statSync } = {}) {
  try {
    if (targetPath && existsSync(targetPath)) {
      return Math.round(statSync(targetPath).mtimeMs);
    }
  } catch {}
  return -1;
}

export function isPidAlive(pid) {
  if (!Number.isInteger(pid) || pid <= 0) return false;
  try {
    process.kill(pid, 0);
    return true;
  } catch (err) {
    return err?.code === "EPERM";
  }
}

export function listDaemonLsCandidates(
  daemonDir,
  {
    existsSync = fs.existsSync,
    readdirSync = fs.readdirSync,
    statSync = fs.statSync,
    readFileSync = fs.readFileSync,
    isPidAliveFn = isPidAlive,
  } = {},
) {
  if (!daemonDir) return [];
  let entries;
  try {
    if (!existsSync(daemonDir)) return [];
    entries = readdirSync(daemonDir);
  } catch {
    return [];
  }

  const candidates = [];
  for (const entry of entries) {
    const fileName = String(entry || "");
    if (!fileName.toLowerCase().endsWith(".json")) continue;
    const filePath = path.join(daemonDir, fileName);
    try {
      const parsed = JSON.parse(stripBom(readFileSync(filePath, "utf8")));
      const httpPort = Number(parsed?.httpPort);
      const csrfToken = String(parsed?.csrfToken || "").trim();
      if (!Number.isInteger(httpPort) || httpPort < 1 || httpPort > 65535 || !csrfToken) continue;
      const rawPid = Number(parsed?.pid);
      const pid = Number.isInteger(rawPid) && rawPid > 0 ? rawPid : 0;
      const rawHttpsPort = Number(parsed?.httpsPort);
      const httpsPort = Number.isInteger(rawHttpsPort) && rawHttpsPort >= 1 && rawHttpsPort <= 65535 ? rawHttpsPort : 0;
      const lsVersion = typeof parsed?.lsVersion === "string" ? parsed.lsVersion.trim() : "";
      const isHub = /^hub_\d+\.json$/i.test(fileName);
      const pidAlive = pid > 0 ? Boolean(isPidAliveFn(pid)) : false;
      const mtimeMs = Math.round(statSync(filePath).mtimeMs);
      candidates.push({
        fileName,
        filePath,
        lsAddress: `localhost:${httpPort}`,
        httpPort,
        httpsPort,
        pid,
        lsVersion,
        csrfToken,
        isHub,
        pidAlive,
        mtimeMs,
      });
    } catch {}
  }

  candidates.sort((a, b) => {
    if (a.pidAlive !== b.pidAlive) return a.pidAlive ? -1 : 1;
    if (a.isHub !== b.isHub) return a.isHub ? -1 : 1;
    if (a.mtimeMs !== b.mtimeMs) return b.mtimeMs - a.mtimeMs;
    return a.fileName.localeCompare(b.fileName);
  });

  return candidates;
}

export function persistLsEnvFile(
  lsEnvPath,
  { lsAddress = "", csrfToken = "", pid = 0, source = "" } = {},
  {
    existsSync = fs.existsSync,
    readFileSync = fs.readFileSync,
    writeFileSync = fs.writeFileSync,
    renameSync = fs.renameSync,
    statSync = fs.statSync,
  } = {},
) {
  const cleanAddr = String(lsAddress || "").trim();
  const cleanToken = String(csrfToken || "").trim();
  if (!lsEnvPath || !cleanAddr || !cleanToken) {
    return { written: false, mtimeMs: -1 };
  }

  let currentMtimeMs = safeStatMtimeMs(lsEnvPath, { existsSync, statSync });
  try {
    if (existsSync(lsEnvPath)) {
      const existing = JSON.parse(stripBom(readFileSync(lsEnvPath, "utf8")));
      if (existing?.lsAddress === cleanAddr && existing?.csrfToken === cleanToken) {
        return { written: false, mtimeMs: currentMtimeMs };
      }
    }
  } catch {}

  const payload = {
    lsAddress: cleanAddr,
    csrfToken: cleanToken,
    ...(Number.isInteger(pid) && pid > 0 ? { pid } : {}),
    ...(source ? { source: String(source) } : {}),
    updatedAt: new Date().toISOString(),
  };
  const body = JSON.stringify(payload, null, 2);
  const tmpPath = `${lsEnvPath}.${process.pid}.${Date.now()}.tmp`;

  try {
    writeFileSync(tmpPath, body, "utf8");
    try {
      renameSync(tmpPath, lsEnvPath);
    } catch {
      writeFileSync(lsEnvPath, body, "utf8");
      try { fs.unlinkSync(tmpPath); } catch {}
    }
    currentMtimeMs = safeStatMtimeMs(lsEnvPath, { existsSync, statSync });
    return { written: true, mtimeMs: currentMtimeMs };
  } catch {
    try { fs.unlinkSync(tmpPath); } catch {}
    try {
      writeFileSync(lsEnvPath, body, "utf8");
      currentMtimeMs = safeStatMtimeMs(lsEnvPath, { existsSync, statSync });
      return { written: true, mtimeMs: currentMtimeMs };
    } catch {
      return { written: false, mtimeMs: currentMtimeMs };
    }
  }
}

export async function probeLsCandidate(candidate, { fetchFn = fetch, timeoutMs = 1500 } = {}) {
  const lsAddress = String(candidate?.lsAddress || "").trim();
  const csrfToken = String(candidate?.csrfToken || "").trim();
  if (!lsAddress || !csrfToken) return false;
  const addr = lsAddress.replace(/^localhost:/i, "127.0.0.1:");
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), Math.max(200, timeoutMs));
  timer.unref?.();
  try {
    const res = await fetchFn(`http://${addr}/exa.language_server_pb.LanguageServerService/GetUserStatus`, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "Connect-Protocol-Version": "1",
        "x-antigravity-csrf-token": csrfToken,
        "x-codeium-csrf-token": csrfToken,
      },
      body: "{}",
      signal: controller.signal,
    });
    return Boolean(res && res.ok);
  } catch {
    return false;
  } finally {
    clearTimeout(timer);
  }
}

/**
 * Reads LS address/CSRF from process env, live daemon discovery, or disk,
 * reloading whenever ls-env.json or daemonDir updates.
 */
export function readLiveLsEnv(
  lsEnvPath,
  {
    daemonDir = "",
    env = process.env,
    prevState = null,
    force = false,
    existsSync = fs.existsSync,
    readdirSync = fs.readdirSync,
    statSync = fs.statSync,
    readFileSync = fs.readFileSync,
    writeFileSync = fs.writeFileSync,
    renameSync = fs.renameSync,
    isPidAliveFn = isPidAlive,
  } = {},
) {
  const envAddr = String(env?.ANTIGRAVITY_LS_ADDRESS || "").trim();
  const envToken = String(env?.ANTIGRAVITY_CSRF_TOKEN || "").trim();

  let mtimeMs = safeStatMtimeMs(lsEnvPath, { existsSync, statSync });
  const daemonMtimeMs = daemonDir ? safeStatMtimeMs(daemonDir, { existsSync, statSync }) : -1;

  const prevPidDead = Boolean(daemonDir && prevState?.pid > 0 && !isPidAliveFn(prevState.pid));
  const daemonDirChanged = Boolean(daemonDir && prevState && prevState.daemonMtimeMs !== daemonMtimeMs);

  if (
    !force
    && prevState
    && prevState.lsAddress
    && prevState.csrfToken
    && prevState.mtimeMs === mtimeMs
    && !daemonDirChanged
    && !prevPidDead
  ) {
    return { ...prevState, reloaded: false };
  }

  const liveCandidates = daemonDir
    ? listDaemonLsCandidates(daemonDir, { existsSync, readdirSync, statSync, readFileSync, isPidAliveFn }).filter((c) => c.pidAlive)
    : [];

  // Initial load: seed ls-env.json from startup process env if provided and not stale vs live daemon
  if (!prevState && envAddr && envToken) {
    const matchedLive = liveCandidates.find((c) => extractPortKey(c.lsAddress) === extractPortKey(envAddr));
    if (liveCandidates.length === 0 || matchedLive) {
      const persisted = persistLsEnvFile(
        lsEnvPath,
        { lsAddress: envAddr, csrfToken: envToken, pid: matchedLive?.pid || 0, source: matchedLive ? "env+daemon" : "env" },
        { existsSync, readFileSync, writeFileSync, renameSync, statSync },
      );
      if (persisted.mtimeMs >= 0) mtimeMs = persisted.mtimeMs;
      return {
        lsAddress: envAddr,
        csrfToken: envToken,
        pid: matchedLive?.pid || 0,
        mtimeMs,
        daemonMtimeMs,
        reloaded: false,
      };
    }

    const top = liveCandidates[0];
    const persisted = persistLsEnvFile(
      lsEnvPath,
      { lsAddress: top.lsAddress, csrfToken: top.csrfToken, pid: top.pid, source: `daemon:${top.fileName}` },
      { existsSync, readFileSync, writeFileSync, renameSync, statSync },
    );
    if (persisted.mtimeMs >= 0) mtimeMs = persisted.mtimeMs;
    return {
      lsAddress: top.lsAddress,
      csrfToken: top.csrfToken,
      pid: top.pid,
      mtimeMs,
      daemonMtimeMs,
      reloaded: false,
    };
  }

  let lsAddress = "";
  let csrfToken = "";
  try {
    if (existsSync(lsEnvPath)) {
      const saved = JSON.parse(stripBom(readFileSync(lsEnvPath, "utf8")));
      lsAddress = String(saved?.lsAddress || "").trim();
      csrfToken = String(saved?.csrfToken || "").trim();
    }
  } catch {}

  if (liveCandidates.length > 0) {
    const matchedSaved = lsAddress
      ? liveCandidates.find((c) => extractPortKey(c.lsAddress) === extractPortKey(lsAddress))
      : null;
    if (matchedSaved && csrfToken) {
      return {
        lsAddress,
        csrfToken,
        pid: matchedSaved.pid,
        mtimeMs,
        daemonMtimeMs,
        reloaded: Boolean(prevState && (prevState.lsAddress !== lsAddress || prevState.csrfToken !== csrfToken)),
      };
    }

    const top = liveCandidates[0];
    const persisted = persistLsEnvFile(
      lsEnvPath,
      { lsAddress: top.lsAddress, csrfToken: top.csrfToken, pid: top.pid, source: `daemon:${top.fileName}` },
      { existsSync, readFileSync, writeFileSync, renameSync, statSync },
    );
    if (persisted.mtimeMs >= 0) mtimeMs = persisted.mtimeMs;
    return {
      lsAddress: top.lsAddress,
      csrfToken: top.csrfToken,
      pid: top.pid,
      mtimeMs,
      daemonMtimeMs,
      reloaded: Boolean(prevState && (prevState.lsAddress !== top.lsAddress || prevState.csrfToken !== top.csrfToken)),
    };
  }

  if (!lsAddress || !csrfToken) {
    lsAddress = lsAddress || envAddr;
    csrfToken = csrfToken || envToken;
  }

  return {
    lsAddress,
    csrfToken,
    pid: 0,
    mtimeMs,
    daemonMtimeMs,
    reloaded: Boolean(prevState && (prevState.lsAddress !== lsAddress || prevState.csrfToken !== csrfToken)),
  };
}

export async function discoverLiveLsEnvAsync(
  lsEnvPath,
  {
    daemonDir = "",
    env = process.env,
    prevState = null,
    fetchFn = fetch,
    probeTimeoutMs = 1500,
    isPidAliveFn = isPidAlive,
    existsSync = fs.existsSync,
    readdirSync = fs.readdirSync,
    statSync = fs.statSync,
    readFileSync = fs.readFileSync,
    writeFileSync = fs.writeFileSync,
    renameSync = fs.renameSync,
    nowMs = Date.now(),
  } = {},
) {
  const candidates = [];
  const seen = new Set();
  const pushCandidate = (cand) => {
    const lsAddress = String(cand?.lsAddress || "").trim();
    const csrfToken = String(cand?.csrfToken || "").trim();
    if (!lsAddress || !csrfToken) return;
    const portKey = extractPortKey(lsAddress) || lsAddress.toLowerCase();
    const key = `${portKey}|${csrfToken}`;
    if (seen.has(key)) return;
    seen.add(key);
    candidates.push({
      lsAddress,
      csrfToken,
      pid: Number.isInteger(cand?.pid) && cand.pid > 0 ? cand.pid : 0,
      source: String(cand?.source || ""),
    });
  };

  const allDaemon = daemonDir
    ? listDaemonLsCandidates(daemonDir, { existsSync, readdirSync, statSync, readFileSync, isPidAliveFn })
    : [];

  for (const c of allDaemon) {
    if (c.pidAlive) {
      pushCandidate({ lsAddress: c.lsAddress, csrfToken: c.csrfToken, pid: c.pid, source: `daemon:${c.fileName}` });
    }
  }

  let savedAddr = "";
  let savedToken = "";
  try {
    if (lsEnvPath && existsSync(lsEnvPath)) {
      const saved = JSON.parse(stripBom(readFileSync(lsEnvPath, "utf8")));
      savedAddr = String(saved?.lsAddress || "").trim();
      savedToken = String(saved?.csrfToken || "").trim();
    }
  } catch {}
  if (savedAddr && savedToken) {
    const matchedPid = allDaemon.find((c) => c.pidAlive && extractPortKey(c.lsAddress) === extractPortKey(savedAddr))?.pid || 0;
    pushCandidate({ lsAddress: savedAddr, csrfToken: savedToken, pid: matchedPid, source: "ls-env" });
  }

  const envAddr = String(env?.ANTIGRAVITY_LS_ADDRESS || "").trim();
  const envToken = String(env?.ANTIGRAVITY_CSRF_TOKEN || "").trim();
  if (envAddr && envToken) {
    const matchedPid = allDaemon.find((c) => c.pidAlive && extractPortKey(c.lsAddress) === extractPortKey(envAddr))?.pid || 0;
    pushCandidate({ lsAddress: envAddr, csrfToken: envToken, pid: matchedPid, source: "env" });
  }

  const recentCutoffMs = nowMs - 10 * 60 * 1000;
  let recentFallbackCount = 0;
  for (const c of allDaemon) {
    if (c.pidAlive) continue;
    if (c.mtimeMs < recentCutoffMs) continue;
    pushCandidate({ lsAddress: c.lsAddress, csrfToken: c.csrfToken, pid: c.pid, source: `daemon-recent:${c.fileName}` });
    recentFallbackCount++;
    if (recentFallbackCount >= 4) break;
  }

  const daemonMtimeMs = daemonDir ? safeStatMtimeMs(daemonDir, { existsSync, statSync }) : -1;

  for (const cand of candidates) {
    const ok = await probeLsCandidate(cand, { fetchFn, timeoutMs: probeTimeoutMs });
    if (!ok) continue;

    const persisted = persistLsEnvFile(
      lsEnvPath,
      { lsAddress: cand.lsAddress, csrfToken: cand.csrfToken, pid: cand.pid, source: cand.source },
      { existsSync, readFileSync, writeFileSync, renameSync, statSync },
    );
    const mtimeMs = persisted.mtimeMs >= 0
      ? persisted.mtimeMs
      : safeStatMtimeMs(lsEnvPath, { existsSync, statSync });

    return {
      found: true,
      reachable: true,
      lsAddress: cand.lsAddress,
      csrfToken: cand.csrfToken,
      pid: cand.pid,
      source: cand.source,
      mtimeMs,
      daemonMtimeMs,
      reloaded: Boolean(prevState && (prevState.lsAddress !== cand.lsAddress || prevState.csrfToken !== cand.csrfToken)),
    };
  }

  return {
    found: false,
    reachable: false,
    lsAddress: prevState?.lsAddress || "",
    csrfToken: prevState?.csrfToken || "",
    pid: 0,
    source: "",
    mtimeMs: prevState?.mtimeMs ?? safeStatMtimeMs(lsEnvPath, { existsSync, statSync }),
    daemonMtimeMs,
    reloaded: false,
  };
}

export function buildModelPlaceholderMap(clientModelConfigs) {
  const map = new Map();
  if (!Array.isArray(clientModelConfigs)) return map;
  const byLabel = new Map();
  for (const cfg of clientModelConfigs) {
    const label = String(cfg?.label || "").trim().toLowerCase();
    const model = String(cfg?.modelOrAlias?.model || "").trim();
    if (label && model) byLabel.set(label, model);
  }
  for (const [slug, labels] of MODEL_SLUG_ALIASES.entries()) {
    for (const lbl of labels) {
      const found = byLabel.get(lbl);
      if (found) {
        map.set(slug, found);
        break;
      }
    }
  }
  return map;
}

export function buildGeminiModelCandidates(rawModel, resolveTierParam, placeholderBySlug) {
  const raw = String(rawModel || "").trim();
  const candidates = [];
  const push = (val) => {
    if (val && !candidates.includes(val)) candidates.push(val);
  };
  if (raw) push(raw);
  const mapped = placeholderBySlug instanceof Map ? placeholderBySlug.get(raw.toLowerCase()) : "";
  if (mapped) push(mapped);
  if (typeof resolveTierParam === "function") {
    push(resolveTierParam(raw || "pro"));
  }
  return candidates.length ? candidates : ["pro"];
}

export function normalizeDesktopConversation(rawConv, defaults = {}) {
  const base = (rawConv && typeof rawConv === "object") ? { ...rawConv } : {};
  const id = String(base.id || defaults.id || "");
  if (id) base.id = id;
  base.provider = "gemini";
  base.providerLabel = defaults.providerLabel || "Gemini";
  base.source = "desktop";

  const state = (base.state && typeof base.state === "object") ? { ...base.state } : {};
  if (defaults.runState) state.runState = defaults.runState;
  if (!state.updateTime && defaults.updateTime) state.updateTime = defaults.updateTime;
  base.state = state;

  const annotations = (base.annotations && typeof base.annotations === "object") ? { ...base.annotations } : {};
  if (!annotations.title && defaults.title) annotations.title = defaults.title;
  if (!annotations.model && defaults.model) annotations.model = defaults.model;
  base.annotations = annotations;

  const metadata = (base.metadata && typeof base.metadata === "object") ? { ...base.metadata } : {};
  if (!metadata.projectId && defaults.projectId) metadata.projectId = defaults.projectId;
  base.metadata = metadata;

  if (defaults.telemetry && typeof defaults.telemetry === "object") {
    base.telemetry = { ...(base.telemetry || {}), ...defaults.telemetry };
  }
  return base;
}

export function isLsConnectionError(err) {
  const msg = String(err?.message || err || "").toLowerCase();
  const code = String(err?.code || err?.cause?.code || "").toUpperCase();
  return (
    code === "ECONNREFUSED"
    || code === "ECONNRESET"
    || code === "ETIMEDOUT"
    || code === "EPIPE"
    || msg.includes("fetch failed")
    || msg.includes("econnrefused")
    || msg.includes("econnreset")
    || msg.includes("http 401")
    || msg.includes("http 403")
    || msg.includes("csrf")
  );
}

function lruPut(map, key, value, maxEntries = 32) {
  if (map.has(key)) map.delete(key);
  map.set(key, value);
  if (map.size > maxEntries) {
    const oldest = map.keys().next().value;
    map.delete(oldest);
  }
}

function parseJsonlChunkInto(text, entry, startRowPos) {
  const lines = text.split(/\r?\n/);
  let rowPos = startRowPos;
  for (const line of lines) {
    if (!line) continue;
    try {
      const obj = JSON.parse(line);
      entry.rows.push(obj);
      const stepIdx = typeof obj.step_index === "number" ? obj.step_index : rowPos;
      if (
        (Array.isArray(obj.truncated_fields)
          && (obj.truncated_fields.includes("content")
            || obj.truncated_fields.includes("thinking")
            || obj.truncated_fields.includes("tool_calls")))
        || (obj.type === "ERROR_MESSAGE" && !obj.error && !obj.content)
      ) {
        entry.neededFullList.push({ stepIdx, rowPos });
      }
      if (obj.type === "SYSTEM_MESSAGE" && typeof obj.content === "string") {
        for (const m of obj.content.matchAll(/Task id "([^"]+)" (?:finished|was cancell?ed) with result:\s*([\s\S]*?)(?=\nTask id "|\nLog:|$)/g)) {
          if (m[1]) {
            entry.taskDoneMap.set(m[1].trim(), (m[2] || "").trim());
          }
        }
      } else if (obj.type === "GENERIC" && obj.status === "DONE" && typeof obj.content === "string") {
        const cm = obj.content.match(/Task "([^"]+)" cancell?ed\./i);
        if (cm && cm[1] && !entry.taskDoneMap.has(cm[1].trim())) {
          entry.taskDoneMap.set(cm[1].trim(), obj.content.trim());
        }
      }
      rowPos++;
    } catch {}
  }
}

/**
 * Append-safe incremental reader for Desktop Gemini transcript.jsonl + transcript_full.jsonl.
 * Avoids re-parsing multi-megabyte logs on appends and limits transcript_full reads on windowed requests.
 */
export function readDesktopLogIncremental({
  convId,
  convDir,
  logPath,
  cacheMap,
  afterStep = -1,
  recentFullOnly = false,
  recentRowWindow = 180,
  readFullLines,
}) {
  const st = fs.statSync(logPath);
  if (!st.size) {
    return { rows: [], fullMap: new Map(), taskDoneMap: new Map(), fullLoadedAll: true };
  }

  const headLen = Math.min(512, st.size);
  const headBuf = Buffer.allocUnsafe(headLen);
  const fd = fs.openSync(logPath, "r");
  let entry = cacheMap?.get(convId) || null;
  let ephemeralRows = [];
  let ephemeralNeeded = [];
  let ephemeralTaskDone = [];

  try {
    fs.readSync(fd, headBuf, 0, headLen, 0);
    const headHex = headBuf.toString("hex");

    if (entry && st.size >= entry.consumedBytes && entry.headHex === headHex) {
      const unreadBytes = st.size - entry.consumedBytes;
      if (unreadBytes > 0) {
        const deltaBuf = Buffer.allocUnsafe(unreadBytes);
        const bytesRead = fs.readSync(fd, deltaBuf, 0, unreadBytes, entry.consumedBytes);
        const validBuf = deltaBuf.subarray(0, bytesRead);
        const lastNl = validBuf.lastIndexOf(10);
        const completeLen = lastNl >= 0 ? lastNl + 1 : 0;
        if (completeLen > 0) {
          parseJsonlChunkInto(validBuf.subarray(0, completeLen).toString("utf8"), entry, entry.rows.length);
          entry.consumedBytes += completeLen;
        }
        if (completeLen < validBuf.length) {
          const tailStr = validBuf.subarray(completeLen).toString("utf8").trim();
          if (tailStr) {
            const temp = { rows: ephemeralRows, neededFullList: ephemeralNeeded, taskDoneMap: new Map() };
            parseJsonlChunkInto(tailStr, temp, entry.rows.length);
            for (const [k, v] of temp.taskDoneMap.entries()) ephemeralTaskDone.push([k, v]);
          }
        }
      }
      if (cacheMap) lruPut(cacheMap, convId, entry, 32);
    } else {
      const fullBuf = Buffer.allocUnsafe(st.size);
      const totalRead = fs.readSync(fd, fullBuf, 0, st.size, 0);
      const validBuf = fullBuf.subarray(0, totalRead);
      const lastNl = validBuf.lastIndexOf(10);
      const completeLen = lastNl >= 0 ? lastNl + 1 : 0;
      entry = {
        headHex,
        consumedBytes: completeLen,
        rows: [],
        neededFullList: [],
        taskDoneMap: new Map(),
        fullMap: new Map(),
      };
      if (completeLen > 0) {
        parseJsonlChunkInto(validBuf.subarray(0, completeLen).toString("utf8"), entry, 0);
      }
      if (completeLen < validBuf.length) {
        const tailStr = validBuf.subarray(completeLen).toString("utf8").trim();
        if (tailStr) {
          const temp = { rows: ephemeralRows, neededFullList: ephemeralNeeded, taskDoneMap: new Map() };
          parseJsonlChunkInto(tailStr, temp, entry.rows.length);
          for (const [k, v] of temp.taskDoneMap.entries()) ephemeralTaskDone.push([k, v]);
        }
      }
      if (cacheMap) lruPut(cacheMap, convId, entry, 32);
    }
  } finally {
    fs.closeSync(fd);
  }

  const allRows = ephemeralRows.length ? entry.rows.concat(ephemeralRows) : entry.rows;
  const minRowPos = (recentFullOnly && afterStep === -1 && allRows.length > recentRowWindow)
    ? (allRows.length - recentRowWindow)
    : 0;

  const missingIndices = new Set();
  const collectMissing = (list) => {
    for (const item of list) {
      if (afterStep > -1 && item.stepIdx <= afterStep) continue;
      if (minRowPos > 0 && item.rowPos < minRowPos) continue;
      if (!entry.fullMap.has(item.stepIdx)) missingIndices.add(item.stepIdx);
    }
  };
  collectMissing(entry.neededFullList);
  collectMissing(ephemeralNeeded);

  let fullMap = entry.fullMap;
  if (missingIndices.size > 0 && typeof readFullLines === "function") {
    const resolved = readFullLines(convDir, missingIndices);
    const ephemeralSet = new Set(ephemeralNeeded.map((e) => e.stepIdx));
    const permanentSet = new Set(entry.neededFullList.map((x) => x.stepIdx));
    for (const [k, v] of resolved.entries()) {
      if (permanentSet.has(k) && !ephemeralSet.has(k)) {
        entry.fullMap.set(k, v);
      } else {
        if (fullMap === entry.fullMap) fullMap = new Map(entry.fullMap);
        fullMap.set(k, v);
      }
    }
  }

  let taskDoneMap = entry.taskDoneMap;
  if (ephemeralTaskDone.length) {
    taskDoneMap = new Map(entry.taskDoneMap);
    for (const [k, v] of ephemeralTaskDone) taskDoneMap.set(k, v);
  }

  return {
    rows: allRows,
    fullMap,
    taskDoneMap,
    fullLoadedAll: minRowPos === 0 && afterStep === -1,
  };
}

/**
 * Formats an Antigravity LanguageServerService HandleCascadeUserInteractionRequest payload
 * for an active `ask_question` waiting step.
 */
export function buildCascadeAskQuestionPayload({
  cascadeId = "",
  step = null,
  trajectoryId = "",
  stepIndex = null,
  answers = null,
  cancelled = false,
} = {}) {
  const stepMeta = step?.metadata?.sourceTrajectoryStepInfo || {};
  const resolvedTrajId = String(trajectoryId || stepMeta.trajectoryId || "").trim();
  const rawIdx = stepIndex ?? stepMeta.stepIndex;
  const resolvedStepIdx = Number.isFinite(Number(rawIdx)) ? Number(rawIdx) : 0;

  const askSpec = step?.requestedInteraction?.askQuestion || step?.askQuestion || {};
  const specQuestions = Array.isArray(askSpec.questions) ? askSpec.questions : [];
  const answerObj = answers && typeof answers === "object" && !Array.isArray(answers) ? answers : {};
  const answerEntries = Object.entries(answerObj);

  const responses = cancelled
    ? []
    : specQuestions.map((q, qIdx) => {
        const qText = String(q?.question || "");
        const opts = Array.isArray(q?.options)
          ? q.options.map((o, oIdx) => ({
              id: String(o?.id ?? oIdx + 1),
              text: String(o?.text ?? o?.label ?? ""),
            }))
          : [];
        const isMulti = Boolean(q?.isMultiSelect ?? q?.multiSelect);

        let rawVal = undefined;
        if (Object.prototype.hasOwnProperty.call(answerObj, qText)) {
          rawVal = answerObj[qText];
        } else if (Object.prototype.hasOwnProperty.call(answerObj, String(qIdx))) {
          rawVal = answerObj[String(qIdx)];
        } else if (specQuestions.length === 1 && answerEntries.length === 1) {
          rawVal = answerEntries[0][1];
        } else {
          const normQ = qText.trim().toLowerCase();
          const fuzzy = answerEntries.find(([k]) => String(k || "").trim().toLowerCase() === normQ);
          if (fuzzy) rawVal = fuzzy[1];
        }

        const valList = Array.isArray(rawVal)
          ? rawVal.map((x) => String(x ?? "").trim()).filter(Boolean)
          : (typeof rawVal === "string" && rawVal.trim() ? [rawVal.trim()] : []);

        const selectedOptionIds = [];
        const writeInParts = [];
        const stripRec = (s) => String(s || "").replace(/^\(Recommended\)\s*/i, "").trim();

        for (const item of valList) {
          const normItem = stripRec(item).toLowerCase();
          const matchedOpt = opts.find((o) =>
            o.id === item
            || o.text === item
            || stripRec(o.text).toLowerCase() === normItem
          );
          if (matchedOpt) {
            if (!selectedOptionIds.includes(matchedOpt.id)) {
              selectedOptionIds.push(matchedOpt.id);
            }
          } else {
            writeInParts.push(item);
          }
        }

        const skipped = selectedOptionIds.length === 0 && writeInParts.length === 0;
        return {
          question: qText,
          options: opts,
          isMultiSelect: isMulti,
          selectedOptionIds,
          writeInResponse: writeInParts.join(", "),
          skipped,
        };
      });

  return {
    cascadeId: String(cascadeId || ""),
    interaction: {
      trajectoryId: resolvedTrajId,
      stepIndex: resolvedStepIdx,
      askQuestion: {
        cancelled: Boolean(cancelled),
        responses,
      },
    },
  };
}


/** Match a displayed card to an actual waiting question; never answer a different or retired step. */
export function findActiveGeminiQuestion(summary, steps, requestId) {
  const match = /^(?:askq:)?(\d+)$/.exec(String(requestId ?? ""));
  if (!Array.isArray(steps)) steps = [];
  const requested = match ? Number(match[1]) : null;
  if ((requestId && requested === null) || (requested !== null && !Number.isSafeInteger(requested))) return null;
  const waitingWrappers = Array.isArray(summary?.waitingSteps) ? summary.waitingSteps : [];
  const candidates = [
    ...waitingWrappers.map((entry) => ({ step: entry?.step, index: entry?.stepIndex, fromWaitingList: true })),
    ...steps.map((step, index) => ({ step, index, fromWaitingList: false })),
  ];
  const hits = new Map();
  for (const {step, index, fromWaitingList} of candidates) {
    if (!step || (!step.requestedInteraction?.askQuestion && !step.askQuestion && step.type !== "CORTEX_STEP_TYPE_ASK_QUESTION")) continue;
    if (step.status !== "CORTEX_STEP_STATUS_WAITING" && !(fromWaitingList && !step.status)) continue;
    const info = step.metadata?.sourceTrajectoryStepInfo;
    const rawIndex = info?.stepIndex ?? step.stepIndex ?? index;
    if (rawIndex == null || rawIndex === "") continue;
    const stepIndex = Number(rawIndex);
    const trajectoryId = String(info?.trajectoryId || summary?.trajectoryId || "").trim();
    if (!trajectoryId || !Number.isSafeInteger(stepIndex) || stepIndex < 0) continue;
    if (requested !== null && requested !== stepIndex) continue;
    const key = JSON.stringify([trajectoryId, stepIndex]);
    if (!hits.has(key)) hits.set(key, { step, trajectoryId, stepIndex });
  }
  return hits.size === 1 ? hits.values().next().value : null;
}
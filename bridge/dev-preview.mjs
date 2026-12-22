import { execFile } from "node:child_process";
import http from "node:http";
import { promisify } from "node:util";

const execFileAsync = promisify(execFile);

const WELL_KNOWN_DEV_PORTS = new Map([
  [3000, "Web / Next.js"],
  [3001, "Dev Server"],
  [4173, "Vite Preview"],
  [4200, "Angular"],
  [4321, "Astro"],
  [5000, "Local API / App"],
  [5173, "Vite Dev"],
  [5174, "Vite Dev"],
  [5500, "Live Server"],
  [6006, "Storybook"],
  [8000, "Python / Django"],
  [8080, "HTTP Server"],
  [8081, "Metro / Web"],
  [8888, "Jupyter / App"],
  [9000, "Local App"],
]);

const HOP_BY_HOP = new Set([
  "connection",
  "keep-alive",
  "proxy-authenticate",
  "proxy-authorization",
  "te",
  "trailers",
  "transfer-encoding",
  "upgrade",
  "host",
]);

export function parseValidDevPort(raw, excludedPorts = new Set()) {
  const n = Number(String(raw || "").trim());
  if (!Number.isInteger(n) || n < 1024 || n > 65535) return 0;
  if (excludedPorts.has(n)) return 0;
  return n;
}

export function extractPortsFromText(text, excludedPorts = new Set()) {
  const out = new Set();
  const rx = /https?:\/\/(?:localhost|127\.0\.0\.1|0\.0\.0\.0|\[::1\]):(\d{4,5})\b/gi;
  let m;
  while ((m = rx.exec(String(text || ""))) !== null) {
    const p = parseValidDevPort(m[1], excludedPorts);
    if (p) out.add(p);
  }
  return Array.from(out);
}

/**
 * Parse local TCP listening ports from `netstat -ano -p TCP` (Windows) or `ss -tln` (Linux).
 */
export function parseNetstatListeningPorts(stdout, excludedPorts = new Set()) {
  const ports = new Set();
  for (const rawLine of String(stdout || "").split(/\r?\n/)) {
    const line = rawLine.trim();
    if (!line) continue;
    if (!/\bLISTENING\b|\bLISTEN\b/i.test(line)) continue;
    const cols = line.split(/\s+/);
    if (cols.length < 2) continue;
    const localAddr = cols[0].toUpperCase() === "TCP" ? cols[1] : (cols[3] || cols[1]);
    if (!localAddr) continue;
    // Match 127.0.0.1:PORT, 0.0.0.0:PORT, [::]:PORT, [::1]:PORT, *:PORT
    const m = /(?:^127\.0\.0\.1|^0\.0\.0\.0|^\[::1?\]|^\*):(\d{4,5})$/.exec(localAddr);
    if (!m) continue;
    const port = parseValidDevPort(m[1], excludedPorts);
    if (port && port < 49152) {
      ports.add(port);
    }
  }
  return Array.from(ports).sort((a, b) => {
    const wa = WELL_KNOWN_DEV_PORTS.has(a) ? 0 : 1;
    const wb = WELL_KNOWN_DEV_PORTS.has(b) ? 0 : 1;
    return wa !== wb ? wa - wb : a - b;
  });
}

export async function detectListeningDevPorts({ excludePorts = [] } = {}) {
  const excluded = new Set((excludePorts || []).map((p) => Number(p)).filter(Boolean));
  let ports = [];
  try {
    if (process.platform === "win32") {
      const { stdout } = await execFileAsync("netstat", ["-ano", "-p", "TCP"], {
        timeout: 4000,
        windowsHide: true,
        maxBuffer: 2 * 1024 * 1024,
      });
      ports = parseNetstatListeningPorts(stdout, excluded);
    } else {
      const { stdout } = await execFileAsync("ss", ["-tln"], { timeout: 4000 });
      ports = parseNetstatListeningPorts(stdout, excluded);
    }
  } catch {}
  return ports.slice(0, 32).map((port) => ({
    port,
    label: WELL_KNOWN_DEV_PORTS.get(port) || `Port ${port}`,
    localUrl: `http://127.0.0.1:${port}/`,
    proxyPath: `/api/preview/proxy/${port}/`,
    common: WELL_KNOWN_DEV_PORTS.has(port),
  }));
}

/**
 * SSRF-proof HTTP reverse proxy strictly targeting 127.0.0.1:<port>.
 * Rewrites relative Location redirects and injects a lightweight <base> hint only when needed.
 */
export function proxyLocalDevRequest(req, res, port, subPathAndQuery = "/", { proxyPrefix = "" } = {}) {
  const safePort = parseValidDevPort(port);
  if (!safePort) {
    res.writeHead(400, { "Content-Type": "application/json" });
    res.end(JSON.stringify({ error: "Invalid preview port" }));
    return;
  }
  const targetPath = subPathAndQuery.startsWith("/") ? subPathAndQuery : `/${subPathAndQuery}`;
  const fwdHeaders = {};
  for (const [k, v] of Object.entries(req.headers || {})) {
    const low = k.toLowerCase();
    if (HOP_BY_HOP.has(low) || low === "authorization") continue;
    fwdHeaders[k] = v;
  }
  fwdHeaders.host = `127.0.0.1:${safePort}`;
  fwdHeaders["accept-encoding"] = "identity";

  const proxyReq = http.request({
    hostname: "127.0.0.1",
    port: safePort,
    method: req.method || "GET",
    path: targetPath,
    headers: fwdHeaders,
    timeout: 15_000,
  }, (proxyRes) => {
    const outHeaders = {};
    for (const [k, v] of Object.entries(proxyRes.headers || {})) {
      const low = k.toLowerCase();
      if (HOP_BY_HOP.has(low)) continue;
      if (low === "location" && typeof v === "string" && proxyPrefix) {
        if (v.startsWith("/")) {
          outHeaders[k] = `${proxyPrefix}${v}`;
          continue;
        }
        const localRx = new RegExp(`^https?://(?:localhost|127\\.0\\.0\\.1):${safePort}(/.*)?$`, "i");
        const lm = localRx.exec(v);
        if (lm) {
          outHeaders[k] = `${proxyPrefix}${lm[1] || "/"}`;
          continue;
        }
      }
      outHeaders[k] = v;
    }
    outHeaders["cache-control"] = "no-store";
    res.writeHead(proxyRes.statusCode || 502, outHeaders);
    proxyRes.pipe(res);
  });

  proxyReq.on("timeout", () => {
    proxyReq.destroy();
    if (!res.headersSent) {
      res.writeHead(504, { "Content-Type": "application/json" });
      res.end(JSON.stringify({ error: `Port ${safePort} timed out` }));
    }
  });
  proxyReq.on("error", (err) => {
    if (!res.headersSent) {
      res.writeHead(502, { "Content-Type": "application/json" });
      res.end(JSON.stringify({ error: `Cannot connect to localhost:${safePort}: ${err?.code || err?.message || "refused"}` }));
    }
  });
  req.on("close", () => {
    if (!res.writableEnded) proxyReq.destroy();
  });

  if (req.method === "GET" || req.method === "HEAD") {
    proxyReq.end();
  } else {
    req.pipe(proxyReq);
  }
}

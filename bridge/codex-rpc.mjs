import { spawn } from "node:child_process";
import { StringDecoder } from "node:string_decoder";

/**
 * Reusable newline-delimited Buffer/String frame reader with bounded buffer checks.
 */
export function createJsonlLineAccumulator({ maxLineBytes = 32 * 1024 * 1024, onLine, onOversize } = {}) {
  let pending = "";
  let droppingOversize = false;
  let decoder = new StringDecoder("utf8");
  return {
    push(chunk) {
      const str = typeof chunk === "string" ? chunk : decoder.write(chunk);
      if (!str) return;
      let offset = 0;
      if (droppingOversize) {
        const nl = str.indexOf("\n");
        if (nl === -1) return;
        droppingOversize = false;
        offset = nl + 1;
      }
      while (offset < str.length) {
        const nl = str.indexOf("\n", offset);
        if (nl === -1) {
          const tail = str.slice(offset);
          if (Buffer.byteLength(pending, "utf8") + Buffer.byteLength(tail, "utf8") > maxLineBytes) {
            const prefix = (pending + tail).slice(0, 512);
            pending = "";
            droppingOversize = true;
            if (typeof onOversize === "function") onOversize(prefix);
            return;
          }
          pending += tail;
          return;
        }
        const seg = str.slice(offset, nl);
        offset = nl + 1;
        if (Buffer.byteLength(pending, "utf8") + Buffer.byteLength(seg, "utf8") > maxLineBytes) {
          const prefix = (pending + seg).slice(0, 512);
          pending = "";
          if (typeof onOversize === "function") onOversize(prefix);
          continue;
        }
        const line = (pending + seg).trim();
        pending = "";
        if (line && typeof onLine === "function") onLine(line);
      }
    },
    reset() {
      pending = "";
      droppingOversize = false;
      decoder = new StringDecoder("utf8");
    },
  };
}

/**
 * Runs a single bounded JSON-RPC session over stdio with strict timeout & byte limits.
 */
export function runOneShotJsonRpc({
  executable,
  args = ["app-server"],
  spawnProcess = spawn,
  timeoutMs = 2400,
  maxBytes = 262144,
  onStart,
  onLine,
  onTimeout,
  onProcessError,
  onClose,
}) {
  let child = null;
  let finished = false;
  let total = 0;
  let buffer = "";
  let decoder = new StringDecoder("utf8");
  let timer = null;

  const stop = () => {
    if (finished) return false;
    finished = true;
    if (timer) clearTimeout(timer);
    try { child?.stdin?.destroy(); } catch {}
    try { child?.kill(); } catch {}
    return true;
  };

  const send = (obj) => {
    if (finished || !child?.stdin) return false;
    try {
      child.stdin.write(`${JSON.stringify(obj)}\n`);
      return true;
    } catch (err) {
      if (typeof onProcessError === "function") onProcessError(err);
      return false;
    }
  };

  try {
    child = spawnProcess(executable, args, {
      stdio: ["pipe", "pipe", "ignore"],
      shell: false,
      windowsHide: true,
    });
  } catch (err) {
    if (typeof onProcessError === "function") onProcessError(err);
    return { stop, send };
  }

  timer = setTimeout(() => {
    if (typeof onTimeout === "function") onTimeout();
  }, Math.max(50, Math.min(30000, timeoutMs)));

  child.on("error", (err) => { if (typeof onProcessError === "function") onProcessError(err); });
  child.on("close", () => { if (typeof onClose === "function") onClose(); });
  child.stdin?.on("error", (err) => { if (typeof onProcessError === "function") onProcessError(err); });
  child.stdout?.on("data", (part) => {
    if (finished) return;
    total += Buffer.byteLength(part);
    if (total > maxBytes) {
      if (typeof onProcessError === "function") onProcessError(Object.assign(new Error("RPC response exceeds limit"), { code: "OVERSIZE" }));
      return;
    }
    buffer += typeof part === "string" ? part : decoder.write(part);
    let idx;
    while (!finished && (idx = buffer.indexOf("\n")) >= 0) {
      const line = buffer.slice(0, idx).trim();
      buffer = buffer.slice(idx + 1);
      if (line && typeof onLine === "function") onLine(line);
    }
  });

  if (typeof onStart === "function") onStart(send, stop);
  return { stop, send };
}

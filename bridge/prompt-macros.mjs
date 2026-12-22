import crypto from "node:crypto";
import fs from "node:fs";
import path from "node:path";

const DEFAULT_MACROS = [
  {
    id: "builtin_diff_review",
    trigger: "review-diff",
    title: "Review uncommitted diff",
    body: "Inspect git status and git diff in {{workspace}}. List bugs, edge cases, or regressions concisely before suggesting fixes.",
    updatedAt: 0,
  },
  {
    id: "builtin_fix_tests",
    trigger: "fix-tests",
    title: "Run tests & fix failures",
    body: "Run the test suite in {{workspace}}, diagnose any failures root-cause first, fix them, and re-run to verify.",
    updatedAt: 0,
  },
  {
    id: "builtin_ship_check",
    trigger: "ship-check",
    title: "Pre-ship audit",
    body: "Audit uncommitted changes in {{workspace}} for security leaks, missing error handling, unused code, and test coverage.",
    updatedAt: 0,
  },
];

function sanitizeTrigger(raw) {
  return String(raw || "")
    .trim()
    .replace(/^\/+/, "")
    .toLowerCase()
    .replace(/[^a-z0-9_-]+/g, "-")
    .replace(/^-+|-+$/g, "")
    .slice(0, 32);
}

/**
 * Persistent store for user-defined slash prompt macros synced across devices via bridge.
 */
export function createPromptMacrosStore(filePath) {
  let cache = null;

  function load() {
    if (cache) return cache;
    try {
      if (fs.existsSync(filePath)) {
        const parsed = JSON.parse(fs.readFileSync(filePath, "utf8"));
        if (Array.isArray(parsed?.macros)) {
          cache = parsed.macros
            .filter((m) => m && typeof m.trigger === "string" && typeof m.body === "string")
            .map((m) => ({
              id: String(m.id || `macro_${crypto.randomBytes(4).toString("hex")}`),
              trigger: sanitizeTrigger(m.trigger),
              title: String(m.title || m.trigger || "").trim().slice(0, 80),
              body: String(m.body || "").slice(0, 8000),
              updatedAt: Number(m.updatedAt || 0),
            }))
            .filter((m) => m.trigger && m.body);
          return cache;
        }
      }
    } catch {}
    cache = DEFAULT_MACROS.map((m) => ({ ...m }));
    return cache;
  }

  function save(list) {
    cache = list;
    try {
      fs.mkdirSync(path.dirname(filePath), { recursive: true });
      const tmp = `${filePath}.tmp`;
      fs.writeFileSync(tmp, JSON.stringify({ macros: list }, null, 2), "utf8");
      fs.renameSync(tmp, filePath);
    } catch {}
  }

  function list() {
    return load().map((m) => ({ ...m }));
  }

  function upsert({ id = "", trigger = "", title = "", body = "" } = {}) {
    const cleanTrigger = sanitizeTrigger(trigger || title);
    const cleanBody = String(body || "").trim().slice(0, 8000);
    if (!cleanTrigger) {
      throw Object.assign(new Error("Macro trigger name is required"), { statusCode: 400 });
    }
    if (!cleanBody) {
      throw Object.assign(new Error("Macro prompt text is required"), { statusCode: 400 });
    }
    const cleanTitle = String(title || cleanTrigger).trim().slice(0, 80);
    const cur = load().slice();
    const existingIdx = cur.findIndex((m) => (id && m.id === id) || m.trigger === cleanTrigger);
    const entry = {
      id: existingIdx >= 0 ? cur[existingIdx].id : `macro_${crypto.randomBytes(4).toString("hex")}`,
      trigger: cleanTrigger,
      title: cleanTitle,
      body: cleanBody,
      updatedAt: Date.now(),
    };
    if (existingIdx >= 0) cur[existingIdx] = entry;
    else cur.unshift(entry);
    save(cur);
    return entry;
  }

  function remove(idOrTrigger) {
    const key = String(idOrTrigger || "").trim();
    if (!key) return { ok: false, removed: false };
    const cur = load().slice();
    const next = cur.filter((m) => m.id !== key && m.trigger !== key);
    const removed = next.length !== cur.length;
    if (removed) save(next);
    return { ok: true, removed };
  }

  return { list, upsert, remove };
}

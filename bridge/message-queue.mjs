import { randomUUID } from "node:crypto";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";

const DEFAULT_QUEUE_FILE = path.join(os.homedir(), ".cybr-remote", "queues.json");

export class MessageQueueManager {
  #filePath;
  #queues = new Map(); // convId -> { paused: boolean, items: [] }
  #versions = new Map(); // convId -> number
  #loaded = false;
  #inFlightDispatch = new Set();
  #saveSeq = 0;

  constructor(arg = DEFAULT_QUEUE_FILE) {
    this.#filePath = typeof arg === "string"
      ? (arg || DEFAULT_QUEUE_FILE)
      : (arg?.filePath || DEFAULT_QUEUE_FILE);
  }

  #bump(convId) {
    this.#versions.set(convId, (this.#versions.get(convId) || 0) + 1);
  }

  getVersion(convId) {
    this.#ensureLoaded();
    return this.#versions.get(convId) || 0;
  }

  #ensureLoaded() {
    if (this.#loaded) return;
    this.#loaded = true;
    try {
      if (fs.existsSync(this.#filePath)) {
        const parsed = JSON.parse(fs.readFileSync(this.#filePath, "utf8"));
        if (parsed && typeof parsed === "object" && !Array.isArray(parsed)) {
          for (const [convId, rec] of Object.entries(parsed)) {
            if (!rec || !Array.isArray(rec.items)) continue;
            this.#queues.set(convId, {
              paused: Boolean(rec.paused),
              items: rec.items.filter((x) => x && typeof x.text === "string"),
            });
          }
        }
      }
    } catch {}
  }

  #save(convId = "") {
    if (convId) this.#bump(convId);
    const tmp = `${this.#filePath}.${process.pid}.${Date.now()}.${++this.#saveSeq}.tmp`;
    try {
      fs.mkdirSync(path.dirname(this.#filePath), { recursive: true });
      const obj = {};
      for (const [id, rec] of this.#queues.entries()) {
        if (rec.items.length || rec.paused) {
          obj[id] = rec;
        }
      }
      const body = JSON.stringify(obj, null, 2);
      fs.writeFileSync(tmp, body, "utf8");
      try {
        fs.renameSync(tmp, this.#filePath);
      } catch {
        // Windows EPERM/EBUSY fallback when AV/indexer touches file
        fs.writeFileSync(this.#filePath, body, "utf8");
        try { fs.unlinkSync(tmp); } catch {}
      }
    } catch {
      try { if (fs.existsSync(tmp)) fs.unlinkSync(tmp); } catch {}
    }
  }

  getQueue(convId) {
    this.#ensureLoaded();
    const rec = this.#queues.get(convId);
    if (!rec) return { paused: false, items: [] };
    return {
      paused: Boolean(rec.paused),
      items: rec.items.map((x) => ({ ...x })),
    };
  }

  getAllQueuedConvIds() {
    this.#ensureLoaded();
    const out = [];
    const now = Date.now();
    for (const [convId, rec] of this.#queues.entries()) {
      if (!rec.paused && rec.items.length > 0 && !this.#inFlightDispatch.has(convId)) {
        const nextAt = Number(rec.items[0]?.nextRetryAt || 0);
        if (nextAt <= now) out.push(convId);
      }
    }
    return out;
  }

  canAttempt(convId) {
    this.#ensureLoaded();
    const rec = this.#queues.get(convId);
    if (!rec || rec.paused || !rec.items.length) return false;
    return Number(rec.items[0]?.nextRetryAt || 0) <= Date.now();
  }

  recordRetryOrPause(convId, item, { error = "", maxAttempts = 3, baseDelayMs = 4000, pauseImmediately = false } = {}) {
    this.#ensureLoaded();
    if (!item) return { paused: true, attempts: 0 };
    const attempts = Number(item.attempts || 0) + 1;
    const retryable = !pauseImmediately && attempts < maxAttempts;
    const delayMs = baseDelayMs * Math.pow(3, attempts - 1);
    const updated = {
      ...item,
      attempts,
      lastError: String(error || "").slice(0, 200),
      nextRetryAt: retryable ? (Date.now() + delayMs) : 0,
    };
    let rec = this.#queues.get(convId);
    if (!rec) {
      rec = { paused: !retryable, items: [] };
      this.#queues.set(convId, rec);
    }
    rec.items.unshift(updated);
    rec.paused = Boolean(rec.paused) || !retryable;
    this.#save(convId);
    return { paused: rec.paused, attempts, nextRetryInMs: retryable ? delayMs : 0 };
  }

  enqueue(convId, { prompt = "", text = "", attachments = [], mode = "send", model = "", effort = "", approvalMode = "" } = {}) {
    this.#ensureLoaded();
    const finalText = String(text || prompt || "").trim();
    if (!finalText && (!Array.isArray(attachments) || !attachments.length)) {
      throw Object.assign(new Error("Queued prompt cannot be empty"), { statusCode: 400 });
    }
    let rec = this.#queues.get(convId);
    if (!rec) {
      rec = { paused: false, items: [] };
      this.#queues.set(convId, rec);
    }
    if (rec.items.length >= 25) {
      throw Object.assign(new Error("Queue limit reached (max 25 messages per chat)"), { statusCode: 400 });
    }
    const item = {
      id: `q_${randomUUID().slice(0, 8)}`,
      text: finalText,
      attachments: Array.isArray(attachments) ? attachments : [],
      mode: String(mode || "send"),
      model: String(model || ""),
      effort: String(effort || ""),
      approvalMode: String(approvalMode || ""),
      createdAt: new Date().toISOString(),
    };
    rec.items.push(item);
    this.#save(convId);
    return { item, queue: this.getQueue(convId) };
  }

  updateItem(convId, itemId, { text, prompt, move, direction, index, mode, paused } = {}) {
    this.#ensureLoaded();
    let rec = this.#queues.get(convId);
    if (typeof paused === "boolean") {
      if (!rec) {
        if (!paused) return { item: null, queue: this.getQueue(convId) };
        rec = { paused: true, items: [] };
        this.#queues.set(convId, rec);
      } else {
        rec.paused = paused;
        if (!paused && rec.items.length > 0) {
          rec.items[0].attempts = 0;
          rec.items[0].nextRetryAt = 0;
          rec.items[0].lastError = "";
        }
      }
    }
    let updatedItem = null;
    if (rec && itemId) {
      const idx = rec.items.findIndex((x) => x.id === itemId);
      if (idx < 0) {
        throw Object.assign(new Error("Queued message not found"), { statusCode: 404 });
      }
      const nextText = text ?? prompt;
      if (typeof nextText === "string" && nextText.trim()) {
        rec.items[idx].text = nextText.trim();
        rec.items[idx].attempts = 0;
        rec.items[idx].nextRetryAt = 0;
        rec.items[idx].lastError = "";
      }
      if (typeof mode === "string" && mode.trim()) {
        rec.items[idx].mode = mode.trim();
      }
      const dir = move || direction;
      if (dir === "up" && idx > 0) {
        const [it] = rec.items.splice(idx, 1);
        rec.items.splice(idx - 1, 0, it);
        updatedItem = it;
      } else if (dir === "down" && idx < rec.items.length - 1) {
        const [it] = rec.items.splice(idx, 1);
        rec.items.splice(idx + 1, 0, it);
        updatedItem = it;
      } else if (dir === "top" && idx > 0) {
        const [it] = rec.items.splice(idx, 1);
        rec.items.unshift(it);
        updatedItem = it;
      } else if (typeof index === "number" && Number.isInteger(index) && index >= 0 && index < rec.items.length) {
        const [it] = rec.items.splice(idx, 1);
        rec.items.splice(index, 0, it);
        updatedItem = it;
      } else {
        updatedItem = rec.items[idx];
      }
    }
    this.#save(convId);
    return { item: updatedItem ? { ...updatedItem } : null, queue: this.getQueue(convId) };
  }

  setPaused(convId, paused) {
    this.#ensureLoaded();
    let rec = this.#queues.get(convId);
    if (!rec) {
      if (!paused) return this.getQueue(convId);
      rec = { paused: true, items: [] };
      this.#queues.set(convId, rec);
    }
    rec.paused = Boolean(paused);
    if (!rec.paused && rec.items.length > 0) {
      rec.items[0].attempts = 0;
      rec.items[0].nextRetryAt = 0;
      rec.items[0].lastError = "";
    }
    this.#save(convId);
    return this.getQueue(convId);
  }

  removeItem(convId, itemId) {
    this.#ensureLoaded();
    const rec = this.#queues.get(convId);
    if (!rec) return { removed: null, queue: this.getQueue(convId) };
    const idx = rec.items.findIndex((x) => x.id === itemId);
    if (idx < 0) return { removed: null, queue: this.getQueue(convId) };
    const [removed] = rec.items.splice(idx, 1);
    if (!rec.items.length) rec.paused = false;
    this.#save(convId);
    return { removed: removed ? { ...removed } : null, queue: this.getQueue(convId) };
  }

  clearQueue(convId) {
    this.#ensureLoaded();
    this.#queues.delete(convId);
    this.#save(convId);
    return { paused: false, items: [] };
  }

  popItem(convId, itemId = "") {
    this.#ensureLoaded();
    const rec = this.#queues.get(convId);
    if (!rec || !rec.items.length) return null;
    if (rec.paused && !itemId) return null;
    const idx = itemId ? rec.items.findIndex((x) => x.id === itemId) : 0;
    if (idx < 0) return null;
    const [popped] = rec.items.splice(idx, 1);
    if (!rec.items.length) rec.paused = false;
    this.#save(convId);
    return popped;
  }

  requeueFront(convId, item) {
    this.#ensureLoaded();
    if (!item) return;
    let rec = this.#queues.get(convId);
    if (!rec) {
      rec = { paused: false, items: [] };
      this.#queues.set(convId, rec);
    }
    rec.items.unshift(item);
    rec.paused = true;
    this.#save(convId);
  }

  markDispatching(convId, busy) {
    if (busy) this.#inFlightDispatch.add(convId);
    else this.#inFlightDispatch.delete(convId);
  }

  isDispatching(convId) {
    return this.#inFlightDispatch.has(convId);
  }
}

import fs from "node:fs";
import path from "node:path";
import os from "node:os";

const DEFAULT_DIR = path.join(os.homedir(), ".cybr-remote");

export class ProviderAnnotations {
  #filePath;
  #data = null;

  constructor(filePath = path.join(DEFAULT_DIR, "annotations.json")) {
    this.#filePath = filePath;
  }

  #ensureLoaded() {
    if (this.#data) return this.#data;
    try {
      if (fs.existsSync(this.#filePath)) {
        const parsed = JSON.parse(fs.readFileSync(this.#filePath, "utf8"));
        if (parsed && typeof parsed === "object" && !Array.isArray(parsed)) {
          this.#data = parsed;
          return this.#data;
        }
      }
    } catch {}
    this.#data = {};
    return this.#data;
  }

  #saveSeq = 0;

  #save() {
    const tmp = `${this.#filePath}.${process.pid}.${Date.now()}.${++this.#saveSeq}.tmp`;
    try {
      fs.mkdirSync(path.dirname(this.#filePath), { recursive: true });
      const body = JSON.stringify(this.#data || {}, null, 2);
      fs.writeFileSync(tmp, body, "utf8");
      try {
        fs.renameSync(tmp, this.#filePath);
      } catch {
        fs.writeFileSync(this.#filePath, body, "utf8");
        try { fs.unlinkSync(tmp); } catch {}
      }
    } catch {
      try { if (fs.existsSync(tmp)) fs.unlinkSync(tmp); } catch {}
    }
  }

  get(id) {
    const store = this.#ensureLoaded();
    const row = store[id];
    return row && typeof row === "object" ? { ...row } : {};
  }

  update(id, patch = {}) {
    if (!id) return {};
    const store = this.#ensureLoaded();
    const prev = this.get(id);
    const next = { ...prev };
    if (typeof patch.title === "string") {
      const t = patch.title.trim();
      if (t) next.title = t.slice(0, 140);
      else delete next.title;
    }
    if (typeof patch.pinned === "boolean") next.pinned = patch.pinned;
    if (typeof patch.starred === "boolean") next.starred = patch.starred;
    if (typeof patch.archived === "boolean") next.archived = patch.archived;
    if (typeof patch.model === "string") {
      const m = patch.model.trim();
      if (m) next.model = m;
      else delete next.model;
    }
    if (typeof patch.effort === "string") {
      const e = patch.effort.trim();
      if (e) next.effort = e;
      else delete next.effort;
    }
    if (typeof patch.approvalMode === "string") {
      const a = patch.approvalMode.trim();
      if (a) next.approvalMode = a;
      else delete next.approvalMode;
    }
    if (typeof patch.parentConversationId === "string") {
      const p = patch.parentConversationId.trim();
      if (p && p !== id) next.parentConversationId = p.slice(0, 160);
      else delete next.parentConversationId;
    }
    if (typeof patch.spawnedBy === "string") {
      const sb = patch.spawnedBy.trim();
      if (sb) next.spawnedBy = sb.slice(0, 40);
      else delete next.spawnedBy;
    }
    next.updatedAt = new Date().toISOString();
    store[id] = next;
    this.#save();
    return { ...next };
  }

  remove(id) {
    const store = this.#ensureLoaded();
    if (Object.hasOwn(store, id)) {
      delete store[id];
      this.#save();
    }
  }
}

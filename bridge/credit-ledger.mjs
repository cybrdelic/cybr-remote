import fs from "node:fs";
import os from "node:os";
import path from "node:path";

export const DEFAULT_LEDGER_PATH = path.join(os.homedir(), ".cybr-remote", "credit-ledger.jsonl");

const MODEL_RATES_PER_M = [
  { match: /opus|fable/i, inRate: 15.0, outRate: 75.0, cacheRead: 1.5, cacheCreate: 18.75 },
  { match: /sonnet/i, inRate: 3.0, outRate: 15.0, cacheRead: 0.3, cacheCreate: 3.75 },
  { match: /haiku/i, inRate: 0.8, outRate: 4.0, cacheRead: 0.08, cacheCreate: 1.0 },
  { match: /o4-mini|gpt-5-mini|mini/i, inRate: 1.1, outRate: 4.4, cacheRead: 0.275, cacheCreate: 1.1 },
  { match: /^o[13](?:-|$)|o3-pro/i, inRate: 10.0, outRate: 40.0, cacheRead: 2.5, cacheCreate: 10.0 },
  { match: /codex|gpt-5/i, inRate: 2.5, outRate: 10.0, cacheRead: 0.25, cacheCreate: 2.5 },
  { match: /hydrogen|argon|flash/i, inRate: 0.3, outRate: 2.5, cacheRead: 0.03, cacheCreate: 0.3 },
  { match: /neon|carbon|gemini|pro/i, inRate: 1.25, outRate: 10.0, cacheRead: 0.125, cacheCreate: 1.25 },
];

const DEFAULT_RATE = { inRate: 1.5, outRate: 7.5, cacheRead: 0.15, cacheCreate: 1.5 };

export function lookupModelRates(model) {
  const m = String(model || "").trim();
  if (!m) return DEFAULT_RATE;
  for (const row of MODEL_RATES_PER_M) {
    if (row.match.test(m)) return row;
  }
  return DEFAULT_RATE;
}

export function estimateTokenCostUsd({
  model = "",
  inputTokens = 0,
  outputTokens = 0,
  cacheReadTokens = 0,
  cacheCreationTokens = 0,
} = {}) {
  const r = lookupModelRates(model);
  const inTok = Math.max(0, Number(inputTokens) || 0);
  const outTok = Math.max(0, Number(outputTokens) || 0);
  const crTok = Math.max(0, Number(cacheReadTokens) || 0);
  const ccTok = Math.max(0, Number(cacheCreationTokens) || 0);
  const estCostUsd =
    (inTok * r.inRate + outTok * r.outRate + crTok * r.cacheRead + ccTok * r.cacheCreate) / 1_000_000;
  const cacheSavingsUsd = (crTok * Math.max(0, r.inRate - r.cacheRead)) / 1_000_000;
  return {
    estCostUsd: Math.round(estCostUsd * 10000) / 10000,
    cacheSavingsUsd: Math.round(cacheSavingsUsd * 10000) / 10000,
  };
}

export function computeBucketCostStats(bucket) {
  if (!bucket || typeof bucket !== "object") {
    return { estCostUsd: 0, cacheSavingsUsd: 0, cacheHitPct: 0 };
  }
  let estCostUsd = 0;
  let cacheSavingsUsd = 0;
  const models = Array.isArray(bucket.byModel)
    ? bucket.byModel
    : Object.values(bucket.byModel || {});
  for (const m of models) {
    const c = estimateTokenCostUsd({
      model: m.model,
      inputTokens: m.inputTokens,
      outputTokens: m.outputTokens,
      cacheReadTokens: m.cacheReadTokens,
      cacheCreationTokens: m.cacheCreationTokens,
    });
    estCostUsd += c.estCostUsd;
    cacheSavingsUsd += c.cacheSavingsUsd;
  }
  const inTok = Math.max(0, Number(bucket.inputTokens) || 0);
  const crTok = Math.max(0, Number(bucket.cacheReadTokens) || 0);
  const denom = inTok + crTok + Math.max(0, Number(bucket.cacheCreationTokens) || 0);
  const cacheHitPct = denom > 0 ? Math.round((crTok / denom) * 1000) / 10 : 0;
  return {
    estCostUsd: Math.round(estCostUsd * 1000) / 1000,
    cacheSavingsUsd: Math.round(cacheSavingsUsd * 1000) / 1000,
    cacheHitPct,
  };
}

const lastSnapCache = new Map();

function appendLedgerLine(ledgerPath, obj) {
  try {
    fs.mkdirSync(path.dirname(ledgerPath), { recursive: true });
    fs.appendFileSync(ledgerPath, JSON.stringify(obj) + "\n", "utf8");
    return true;
  } catch {
    return false;
  }
}

export function recordCreditSnapshot({
  provider = "",
  balance = null,
  unit = "credits",
  promptCredits = null,
  flowCredits = null,
  extraUsed = null,
  extraLimit = null,
  now = Date.now(),
} = {}, { ledgerPath = DEFAULT_LEDGER_PATH, minIntervalMs = 30 * 60_000 } = {}) {
  const prov = String(provider || "").trim().toLowerCase();
  if (!prov) return false;
  const numBal = typeof balance === "number" && Number.isFinite(balance) ? balance : null;
  const numPrompt = typeof promptCredits === "number" && Number.isFinite(promptCredits) ? promptCredits : null;
  const numFlow = typeof flowCredits === "number" && Number.isFinite(flowCredits) ? flowCredits : null;
  const numExtraUsed = typeof extraUsed === "number" && Number.isFinite(extraUsed) ? extraUsed : null;
  if (numBal === null && numPrompt === null && numExtraUsed === null) return false;

  const key = `${ledgerPath}::${prov}`;
  const prev = lastSnapCache.get(key);
  const unchanged =
    prev &&
    prev.unit === unit &&
    prev.balance === numBal &&
    prev.promptCredits === numPrompt &&
    prev.flowCredits === numFlow &&
    prev.extraUsed === numExtraUsed;
  if (unchanged && now - prev.ts < minIntervalMs) {
    return false;
  }
  const row = {
    kind: "credit_snapshot",
    ts: now,
    provider: prov,
    balance: numBal,
    unit: String(unit || "credits"),
    ...(numPrompt !== null ? { promptCredits: numPrompt } : {}),
    ...(numFlow !== null ? { flowCredits: numFlow } : {}),
    ...(numExtraUsed !== null ? { extraUsed: numExtraUsed } : {}),
    ...(typeof extraLimit === "number" && Number.isFinite(extraLimit) ? { extraLimit } : {}),
  };
  const ok = appendLedgerLine(ledgerPath, row);
  if (ok) {
    lastSnapCache.set(key, {
      unit,
      ts: now,
      balance: numBal,
      promptCredits: numPrompt,
      flowCredits: numFlow,
      extraUsed: numExtraUsed,
    });
  }
  return ok;
}

export function recordTurnCost({
  provider = "",
  convId = "",
  title = "",
  model = "",
  inputTokens = 0,
  outputTokens = 0,
  cacheReadTokens = 0,
  cacheCreationTokens = 0,
  costUsd = null,
  exact = false,
  now = Date.now(),
} = {}, { ledgerPath = DEFAULT_LEDGER_PATH } = {}) {
  const prov = String(provider || "").trim().toLowerCase();
  if (!prov) return false;
  const computed = estimateTokenCostUsd({ model, inputTokens, outputTokens, cacheReadTokens, cacheCreationTokens });
  const reported = typeof costUsd === "number" && Number.isFinite(costUsd) && costUsd >= 0;
  const finalCost = reported
    ? Math.round(costUsd * 10000) / 10000
    : computed.estCostUsd;
  if (finalCost <= 0 && inputTokens <= 0 && outputTokens <= 0) return false;
  return appendLedgerLine(ledgerPath, {
    kind: "turn_cost",
    ts: now,
    provider: prov,
    convId: String(convId || ""),
    title: String(title || "").slice(0, 100),
    model: String(model || ""),
    inputTokens: Math.max(0, Number(inputTokens) || 0),
    outputTokens: Math.max(0, Number(outputTokens) || 0),
    cacheReadTokens: Math.max(0, Number(cacheReadTokens) || 0),
    costUsd: finalCost,
    cacheCreationTokens: Math.max(0, Number(cacheCreationTokens) || 0),
    exact: reported && Boolean(exact),
  });
}

export function readLedgerEntries({
  ledgerPath = DEFAULT_LEDGER_PATH,
  maxBytes = 524_288,
  cutoffMs = 0,
} = {}) {
  try {
    if (!fs.existsSync(ledgerPath)) return [];
    const st = fs.statSync(ledgerPath);
    if (!st.isFile() || st.size === 0) return [];
    const start = Math.max(0, st.size - maxBytes);
    const len = st.size - start;
    const fd = fs.openSync(ledgerPath, "r");
    let raw = "";
    try {
      const buf = Buffer.allocUnsafe(len);
      let off = 0;
      while (off < len) {
        const n = fs.readSync(fd, buf, off, len - off, start + off);
        if (n <= 0) break;
        off += n;
      }
      raw = buf.subarray(0, off).toString("utf8");
    } finally {
      fs.closeSync(fd);
    }
    const lines = raw.split(/\r?\n/);
    const startIdx = start > 0 ? 1 : 0;
    const entries = [];
    for (let i = startIdx; i < lines.length; i++) {
      const line = lines[i].trim();
      if (!line) continue;
      try {
        const parsed = JSON.parse(line);
        if (parsed && typeof parsed.ts === "number" && parsed.ts >= cutoffMs) {
          entries.push(parsed);
        }
      } catch {}
    }
    return entries;
  } catch {
    return [];
  }
}

export function computeCreditBurnAnalytics({
  ledgerPath = DEFAULT_LEDGER_PATH,
  now = Date.now(),
} = {}) {
  const cutoff7d = now - 7 * 24 * 3600 * 1000;
  const cutoff24h = now - 24 * 3600 * 1000;
  const cutoff5h = now - 5 * 3600 * 1000;
  const entries = readLedgerEntries({ ledgerPath, cutoffMs: cutoff7d });

  const snapsByProv = new Map();
  const exactCost = {
    total24h: 0,
    total5h: 0,
    total7d: 0,
    byProvider: {},
  };

  for (const ev of entries) {
    if (ev.ts > now) continue;
    if (ev.kind === "credit_snapshot" && ev.provider) {
      let arr = snapsByProv.get(ev.provider);
      if (!arr) {
        arr = [];
        snapsByProv.set(ev.provider, arr);
      }
      arr.push(ev);
    } else if (ev.kind === "turn_cost" && ev.exact === true && ev.provider && typeof ev.costUsd === "number") {
      const p = ev.provider;
      if (!exactCost.byProvider[p]) {
        exactCost.byProvider[p] = { usd5h: 0, usd24h: 0, usd7d: 0, exactTurns: 0 };
      }
      const dst = exactCost.byProvider[p];
      dst.usd7d += ev.costUsd;
      exactCost.total7d += ev.costUsd;
      if (ev.ts >= cutoff24h) {
        dst.usd24h += ev.costUsd;
        exactCost.total24h += ev.costUsd;
      }
      if (ev.ts >= cutoff5h) {
        dst.usd5h += ev.costUsd;
        exactCost.total5h += ev.costUsd;
      }
      dst.exactTurns += 1;
    }
  }

  const creditBurn = {};
  for (const [prov, arr] of snapsByProv.entries()) {
    arr.sort((a, b) => a.ts - b.ts);
    const latest = arr[arr.length - 1];
    let spent24h = 0;
    let spent7d = 0;
    let firstDropTs24h = 0;
    let lastDropTs24h = 0;
    for (let i = 1; i < arr.length; i++) {
      const a = arr[i - 1];
      const b = arr[i];
      if (a.unit !== latest.unit || b.unit !== latest.unit) continue;
      if (typeof a.balance === "number" && typeof b.balance === "number" && b.balance < a.balance) {
        const diff = a.balance - b.balance;
        spent7d += diff;
        if (b.ts >= cutoff24h) {
          spent24h += diff;
          if (!firstDropTs24h) firstDropTs24h = a.ts;
          lastDropTs24h = b.ts;
        }
      }
    }
    let creditsPerHour = 0;
    if (spent24h > 0 && lastDropTs24h > firstDropTs24h) {
      const spanHours = Math.max(0.25, (lastDropTs24h - firstDropTs24h) / 3_600_000);
      creditsPerHour = Math.round((spent24h / spanHours) * 10) / 10;
    } else if (spent7d > 0 && arr.length >= 2) {
      const spanHours = Math.max(1, (arr[arr.length - 1].ts - arr[0].ts) / 3_600_000);
      creditsPerHour = Math.round((spent7d / spanHours) * 10) / 10;
    }
    const latestBal = typeof latest?.balance === "number" ? latest.balance : null;
    const runwayHours =
      latestBal !== null && creditsPerHour >= 0.1
        ? Math.round((latestBal / creditsPerHour) * 10) / 10
        : null;
    creditBurn[prov] = {
      latestBalance: latestBal,
      unit: latest?.unit || "credits",
      spent24h: Math.round(spent24h * 10) / 10,
      spent7d: Math.round(spent7d * 10) / 10,
      creditsPerHour,
      runwayHours,
      sampleCount: arr.length,
    };
  }

  for (const dst of Object.values(exactCost.byProvider)) {
    dst.usd5h = Math.round(dst.usd5h * 1000) / 1000;
    dst.usd24h = Math.round(dst.usd24h * 1000) / 1000;
    dst.usd7d = Math.round(dst.usd7d * 1000) / 1000;
  }
  exactCost.total5h = Math.round(exactCost.total5h * 1000) / 1000;
  exactCost.total24h = Math.round(exactCost.total24h * 1000) / 1000;
  exactCost.total7d = Math.round(exactCost.total7d * 1000) / 1000;

  return { creditBurn, exactCost };
}

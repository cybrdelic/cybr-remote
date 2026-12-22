import test from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";
import path from "node:path";
import os from "node:os";
import { aggregateAllProvidersUsage } from "../usage-aggregator.mjs";
import { recordCreditSnapshot, recordTurnCost, computeCreditBurnAnalytics } from "../credit-ledger.mjs";
import { codexUsage, claudeUsage } from "../provider-usage.mjs";

function fixture(t) {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), "cybr-ledger-"));
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  return {dir, ledgerPath: path.join(dir, "ledger.log")};
}

test("Claude writes are priced separately from reads across minute bins and all windows", t => {
  const {dir,ledgerPath} = fixture(t);
  const now = Date.now();
  const rows = Array.from({length:100}, (_,id) => JSON.stringify({
    timestamp: new Date(now-1000).toISOString(), type:"assistant",
    message:{id:String(id),model:"claude-sonnet",usage:{input_tokens:1000,cache_read_input_tokens:2000,cache_creation_input_tokens:1000}}
  }));
  fs.writeFileSync(path.join(dir,"session.jsonl"), rows.join("\n"));
  const s = aggregateAllProvidersUsage({claudeProjectsRoot:dir,brainRoot:path.join(dir,"none"),codexSessionsRoot:path.join(dir,"missing"),now,ledgerPath});
  for (const w of [s.window5h,s.window24h,s.window7d,s.allTime]) {
    assert.equal(w.cacheReadTokens,200000);
    assert.equal(w.cacheCreationTokens,100000);
    assert.equal(w.cacheHitPct,50);
    assert.equal(w.estCostUsd,0.735);
  }
});

test("reported Claude cost excludes estimates, missing charges and future records", t => {
  const opts=fixture(t), now=Date.now();
  recordTurnCost({provider:"claude",exact:true,costUsd:0.42,now},opts);
  recordTurnCost({provider:"codex",model:"codex",inputTokens:1000000,now},opts);
  recordTurnCost({provider:"claude",exact:true,inputTokens:1000000,now},opts);
  recordTurnCost({provider:"claude",exact:true,costUsd:10,now:now+1},opts);
  assert.equal(computeCreditBurnAnalytics({...opts,now}).exactCost.total24h,0.42);
});

test("credit top ups and changes of unit do not count as spend", t => {
  const opts=fixture(t), now=Date.now();
  for (const [i,balance] of [500,10,20,16].entries())
    recordCreditSnapshot({provider:"gemini",balance,unit:i?"credits":"prompt",now:now-(3-i)*3600000},opts);
  const b=computeCreditBurnAnalytics({...opts,now}).creditBurn.gemini;
  assert.equal(b.spent24h,4);
  assert.equal(b.runwayHours,4);
});

test("provider balances preserve numeric strings and zero", () => {
  assert.equal(codexUsage({rateLimits:{credits:{balance:"12.25",hasCredits:true}}}).credits.primaryBalance,12.25);
  assert.equal(claudeUsage({extra_usage:{monthly_limit:30,used_credits:30}}).credits.primaryBalance,0);
});

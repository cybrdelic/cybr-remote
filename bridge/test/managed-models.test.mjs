import test from 'node:test';
import assert from 'node:assert/strict';
import { managedCodexModels } from '../provider-models.mjs';

test('shared Codex session pages through model/list without starting a thread', async () => {
  const seen = [];
  const result = await managedCodexModels({async sendRequest(method, params) {
    assert.equal(method, 'model/list');
    seen.push(params.cursor);
    const id = params.cursor ? 'gpt-5-mini' : 'gpt-5';
    return {data:[{id, model:id, displayName:id}], nextCursor:params.cursor ? null : 'next'};
  }});
  assert.deepEqual(seen, [undefined, 'next']);
  assert.equal(result.models.length, 2);
  assert.equal(result.status, 'ok');
});

test('a repeated model cursor cannot trigger unbounded requests', async () => {
  await assert.rejects(managedCodexModels({sendRequest:async()=>({data:[],nextCursor:'again'})}), /cursor/);
});

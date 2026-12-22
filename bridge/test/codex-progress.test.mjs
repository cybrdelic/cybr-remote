import {CodexManager} from '../codex-manager.mjs';
import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs/promises';
import os from 'node:os';
import path from 'node:path';

test('current stream fills a partial saved turn once, then yields to final history', async()=>{
  const c=new CodexManager(), thread={id:'A',status:{type:'idle'}};
  const id=c.registerThreadMeta(thread);
  const turn={id:'1',status:'inProgress',items:[{type:'agentMessage',id:'i',text:'Ha'}]};
  c.sendRequest=async method=>method==='thread/read'?{thread:structuredClone(thread)}:{data:[turn]};
  const emit=(name,p)=>c.handleNotification(name,{threadId:'A',...p});
  emit('turn/started',{turn});
  emit('item/agentMessage/delta',{itemId:'i',delta:'Half'});
  emit('turn/plan/updated',{plan:[{step:'Run',status:'completed'},{step:'Check output',status:'inProgress'}]});
  const mid=await c.getTranscriptPayload(id);
  assert.equal(mid.isWorking,true);
  assert.equal(mid.latestFocus,'Check output');
  assert.deepEqual(mid.activeSteps.map(x=>x.status),['done','in_progress']);
  assert.deepEqual(mid.items.map(x=>x.text),['Half']);
  assert.equal(mid.items[0].isLive,true);
  turn.items[0].text='Halfway';
  assert.equal((await c.getTranscriptPayload(id)).items[0].text,'Halfway');
  turn.status='completed';
  emit('turn/completed',{turn});
  const end=await c.getTranscriptPayload(id);
  assert.equal(end.isWorking,false);
  assert.deepEqual(end.activeSteps,[]);
});

test('Desktop changes notify open chat and feed, unchanged files stay quiet', async t=>{
  const dir=await fs.mkdtemp(path.join(os.tmpdir(),'cybr-progress-'));
  t.after(()=>fs.rm(dir,{recursive:true,force:true}));
  const file=path.join(dir,'desktop.jsonl');
  const events=[];
  const c=new CodexManager({onEvent:e=>events.push(e.type)});
  const thread={id:'X',path:file,status:{type:'idle'}};
  c.registerThreadMeta(thread);
  c.lastOpenedThread=thread.id;
  const append=async type=>fs.appendFile(file,JSON.stringify({timestamp:new Date().toISOString(),type:'event_msg',payload:{type}})+'\n');
  await append('task_started');
  await fs.utimes(file,1,1);
  await Promise.all([c.refreshExternalProgress(),c.refreshExternalProgress()]);
  assert.equal(c.serializeConversation(thread).telemetry.isWorking,true);
  await c.refreshExternalProgress();
  assert.deepEqual(events,['transcript_dirty','conversations_dirty']);
  await append('task_complete');
  await c.refreshExternalProgress();
  assert.equal(c.serializeConversation(thread).telemetry.isWorking,false);
  assert.equal(events.length,4);
});
import {describeAction} from '../codex-action.mjs';

test('tool summaries show the operation and omit sensitive values',()=>{
  assert.equal(describeAction({name:'exec',input:'await tools.exec_command({cmd:"npm test"})'}).summary,'Running npm test');
  assert.match(describeAction({name:'exec',input:'*** Begin Patch\n*** Update File: src/solver.py\n+test'}).summary,/Editing solver.py/);
  const hidden=describeAction({name:'exec_command',arguments:JSON.stringify({cmd:'curl -H "Authorization: Bearer notpublic"'})});
  assert.doesNotMatch(JSON.stringify(hidden),/notpublic/);
});

test('Desktop tool rows track parallel commands and exit codes until the turn closes',async t=>{
  const dir=await fs.mkdtemp(path.join(os.tmpdir(),'cybr-actions-'));
  t.after(()=>fs.rm(dir,{recursive:true,force:true}));
  const file=path.join(dir,'session.jsonl');
  const c=new CodexManager(), thread={id:'A',path:file,status:{type:'idle'}};
  const id=c.registerThreadMeta(thread);
  c.lastOpenedThread='A';
  c.sendRequest=async method=>method==='thread/read'?{thread}:{data:[]};
  const add=payload=>fs.appendFile(file,JSON.stringify({type:payload.type.startsWith('task')?'event_msg':'response_item',timestamp:new Date().toISOString(),payload})+'\n');
  await add({type:'task_started'});
  await add({type:'custom_tool_call',name:'exec',call_id:'a',input:'tools.exec_command({cmd:"node check.mjs"})'});
  await add({type:'function_call',name:'shell_command',call_id:'b',arguments:'{"command":"npm test"}'});
  await add({type:'function_call_output',call_id:'b',output:'Process exited with code 2\nprivate value'});
  await c.refreshExternalProgress();
  const mid=await c.getTranscriptPayload(id);
  assert.equal(mid.latestFocus,'Running node check.mjs');
  assert.equal(mid.items.at(-1).isLive,true);
  const steps=mid.items.at(-1).activity.steps;
  assert.deepEqual(steps.map(s=>s.status),['RUNNING','ERROR']);
  assert.equal(steps[1].output,'Exit code 2');
  await add({type:'task_complete'});
  await c.refreshExternalProgress();
  assert.equal((await c.getTranscriptPayload(id)).items.length,0);
});

test('a wait refers to its own tool even after another tool ran', async()=>{
  const {rememberJob}=await import('../codex-action.mjs');
  const jobs=new Map();
  rememberJob(jobs,describeAction({command:'npm test'}),'Script running with cell ID A:21\n');
  rememberJob(jobs,describeAction({command:'git status'}),'Script running with cell ID A:22\n');
  assert.equal(describeAction({name:'wait',arguments:'{"cell_id":"A:21"}'},jobs).summary,'Waiting · npm test');
  assert.equal(describeAction({name:'wait',arguments:'{"cell_id":"A:99"}'},jobs).summary,'Waiting for tool A:99');
});

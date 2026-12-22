import test from "node:test";
import assert from "node:assert/strict";
import crypto from "node:crypto";
import path from "node:path";
import os from "node:os";
import {createRelayServer,sendDesktopUserRelay,validateRequest} from "../desktop-user-relay.mjs";
const token="test-secret-123456789";
const pipe=()=>process.platform==="win32"?String.raw`\\.\pipe\cybrremote-test-`+crypto.randomUUID():path.join(os.tmpdir(),"cybrremote-test-"+crypto.randomUUID()+".sock");
test("disabled throws without fallback",async()=>assert.rejects(sendDesktopUserRelay({token,conversationId:crypto.randomUUID(),prompt:"x",pipe:pipe(),timeoutMs:300}),e=>e.statusCode===405&&e.noAutomaticRetry));
test("exact prompts, authenticated ack, duplicate protection",async t=>{
 const p=pipe(),id=crypto.randomUUID(),requestId=crypto.randomUUID(),prompt="quotes \" & % | \n unchanged";const calls=[];
 const r=createRelayServer({token,pipe:p,dispatchUser:async(id,text)=>{calls.push([id,text]);return{accepted:true}}});await r.listen();t.after(()=>new Promise(resolve=>r.server.close(resolve)));
 const a={token,conversationId:id,prompt,requestId,pipe:p};assert.equal((await sendDesktopUserRelay(a)).accepted,true);assert.equal((await sendDesktopUserRelay(a)).accepted,true);await assert.rejects(sendDesktopUserRelay({...a,requestId:crypto.randomUUID()}),e=>e.noAutomaticRetry);assert.deepEqual(calls,[[id,prompt]])
});
test("bad auth and failed receipt never silently pass",async t=>{
 const p=pipe();let calls=0;const r=createRelayServer({token,pipe:p,dispatchUser:async()=>{calls++;return{accepted:false,uncertain:true}}});await r.listen();t.after(()=>new Promise(resolve=>r.server.close(resolve)));const a={token,conversationId:crypto.randomUUID(),prompt:"x",pipe:p};await assert.rejects(sendDesktopUserRelay({...a,token:"wrong-test-secret-123456"}),e=>e.noAutomaticRetry);assert.equal(calls,0);await assert.rejects(sendDesktopUserRelay(a),e=>e.noAutomaticRetry);assert.equal(calls,1)
});
test("strict schema and target checks",()=>{const d={requestId:crypto.randomUUID(),conversationId:crypto.randomUUID(),prompt:"hello",issuedAt:Date.now()};assert.equal(validateRequest(d),true);assert.equal(validateRequest({...d,command:"x"}),false);assert.equal(validateRequest({...d,conversationId:"--help"}),false);assert.equal(validateRequest({...d,issuedAt:Date.now()-90000}),false)});

import {confirmDesktopUserTurn} from "../desktop-user-relay.mjs";
import fs from "node:fs/promises";
test("system notification is not native user-turn evidence",async t=>{
 const base=await fs.mkdtemp(path.join(os.tmpdir(),"cybrrelay-")),id=crypto.randomUUID(),folder=path.join(base,id,".system_generated","logs");await fs.mkdir(folder,{recursive:true});t.after(()=>fs.rm(base,{recursive:true,force:true}));const file=path.join(folder,"transcript.jsonl"),sentAtMs=Date.now(),prompt="hello";
 await fs.writeFile(file,JSON.stringify({source:"SYSTEM",type:"SYSTEM_MESSAGE",created_at:new Date().toISOString(),content:"[MOBILE_USER] hello"})+"\n");
 await assert.rejects(confirmDesktopUserTurn({brainRoot:base,conversationId:id,prompt,sentAtMs,timeoutMs:5}),e=>e.noAutomaticRetry);
 await fs.appendFile(file,JSON.stringify({source:"USER_EXPLICIT",type:"USER_INPUT",created_at:new Date().toISOString(),content:"<USER_REQUEST>hello</USER_REQUEST>"})+"\n");assert.equal(await confirmDesktopUserTurn({brainRoot:base,conversationId:id,prompt,sentAtMs,timeoutMs:100}),true)
});

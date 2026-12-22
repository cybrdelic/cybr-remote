import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import {execFile} from "node:child_process";
import {promisify} from "node:util";
import {createRelayServer} from "./desktop-user-relay.mjs";
const runtimeDir=process.env.ANTIGRAVITY_EXECUTABLE_DATA_DIR;
if(!runtimeDir||!path.isAbsolute(runtimeDir)||!process.env.ANTIGRAVITY_LS_ADDRESS||!process.env.ANTIGRAVITY_CSRF_TOKEN){console.error("This relay requires a real Antigravity-managed sidecar.");process.exit(2)}
const cfg=JSON.parse(fs.readFileSync(process.argv[2],"utf8"));
const exe=path.join(os.homedir(),".gemini","bin","agy.exe"),run=promisify(execFile);
const relay=createRelayServer({token:cfg.token,async dispatchUser(id,prompt){
 try{const r=await run(exe,["agentapi","send-message","--as-user",id,prompt],{shell:false,windowsHide:true,timeout:15000,maxBuffer:262144});let data;try{data=JSON.parse(r.stdout.trim())}catch{return{accepted:false,uncertain:true,reason:"invalid-receipt"}};return data&&!data.error&&data.ok!==false&&data.success!==false&&Object.hasOwn(data,"response")?{accepted:true}:{accepted:false,uncertain:true,reason:"no-positive-receipt"}}
 catch{return{accepted:false,uncertain:true,reason:"dispatch-failed"}}
}});
await relay.listen();console.log("CYBR Remote Gemini relay ready; no pending prompts replayed.");

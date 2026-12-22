import net from "node:net";
import crypto from "node:crypto";
export const RELAY_PIPE=String.raw`\\.\pipe\cybrremote-gemini-user-relay-v1`;
const uuid=/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
export const relayError=(message,statusCode=409)=>Object.assign(new Error(message),{statusCode,noAutomaticRetry:true});
const sign=(token,data)=>crypto.createHmac("sha256",token).update(JSON.stringify(data)).digest("hex");
function valid(token,env){if(!env?.data||typeof env.mac!=="string"||!/^[a-f0-9]{64}$/.test(env.mac))return false;return crypto.timingSafeEqual(Buffer.from(env.mac,"hex"),Buffer.from(sign(token,env.data),"hex"))}
function wrap(token,data){return JSON.stringify({data,mac:sign(token,data)})+"\n"}
export function validateRequest(d){return !!d&&Object.keys(d).sort().join(",")==="conversationId,issuedAt,prompt,requestId"&&uuid.test(d.requestId||"")&&uuid.test(d.conversationId||"")&&Number.isSafeInteger(d.issuedAt)&&Math.abs(Date.now()-d.issuedAt)<=30000&&typeof d.prompt==="string"&&d.prompt.trim().length>0&&d.prompt.length<=12000&&!d.prompt.includes("\0")}
function readLine(s,cb){let buf="",done=false;s.setEncoding("utf8");s.on("data",part=>{if(done)return;buf+=part;if(buf.length>100000){done=true;s.destroy();return}const i=buf.indexOf("\n");if(i<0)return;done=true;if(buf.slice(i+1).trim()){s.destroy();return}try{cb(JSON.parse(buf.slice(0,i)))}catch{s.destroy()}})}
export function createRelayServer({token,dispatchUser,pipe=RELAY_PIPE}){
 if(typeof token!=="string"||token.length<16)throw Error("Bridge token unavailable");
 const jobs=new Map(),recent=new Map();
 const server=net.createServer(s=>{s.on("error",()=>{});s.setTimeout(22000,()=>s.destroy());readLine(s,async env=>{
 if(!valid(token,env)||!validateRequest(env.data))return s.destroy();
 const d=env.data,reply=result=>{if(!s.destroyed)s.end(wrap(token,{requestId:d.requestId,...result}))};
 for(const [key,j] of jobs)if(j.done&&Date.now()-j.at>90000)jobs.delete(key);
 for(const [key,j] of recent)if(j.done&&Date.now()-j.at>90000)recent.delete(key);
 const fingerprint=crypto.createHash("sha256").update(d.conversationId).update("\0").update(d.prompt).digest("hex");
 let j=jobs.get(d.requestId);
 if(j&&j.fingerprint!==fingerprint)return reply({accepted:false,reason:"request-conflict"});
 if(!j&&recent.has(fingerprint)){const old=recent.get(fingerprint);return reply(old.done?{accepted:false,uncertain:true,reason:"duplicate-recent"}:await old.promise)}
 if(!j){if(jobs.size>=128)return reply({accepted:false,reason:"busy"});j={at:Date.now(),done:false,fingerprint};jobs.set(d.requestId,j);recent.set(fingerprint,j);j.promise=Promise.resolve().then(()=>dispatchUser(d.conversationId,d.prompt)).then(r=>r?.accepted===true?{accepted:true}:{accepted:false,uncertain:!!r?.uncertain,reason:r?.reason||"not-accepted"}).catch(()=>({accepted:false,uncertain:true,reason:"dispatch-error"})).finally(()=>{j.done=true;j.at=Date.now()})}
 reply(await j.promise);
 })});
 return {server,listen:()=>new Promise((resolve,reject)=>{server.once("error",reject);server.listen(pipe,()=>{server.off("error",reject);resolve()})})}
}
export function sendDesktopUserRelay({token,conversationId,prompt,requestId=crypto.randomUUID(),pipe=RELAY_PIPE,timeoutMs=20000}){
 const data={requestId,conversationId,prompt,issuedAt:Date.now()};
 if(!validateRequest(data))return Promise.reject(relayError("Desktop Gemini message is too long or has an invalid target. Nothing was sent.",400));
 if(typeof token!=="string"||token.length<16)return Promise.reject(relayError("Desktop Gemini relay not configured. Nothing was sent.",403));
 return new Promise((resolve,reject)=>{let connected=false,settled=false;const s=net.createConnection(pipe);
 const unconfirmed=()=>relayError("Antigravity user delivery could not be confirmed. Check the desktop chat before retrying; the queue will pause.");
 const unavailable=()=>relayError("Enable CYBR Remote Gemini User Relay in Antigravity Automations. Nothing was sent.",405);
 const finish=(err,result)=>{if(settled)return;settled=true;s.destroy();err?reject(err):resolve(result)};
 s.setTimeout(timeoutMs,()=>finish(connected?unconfirmed():unavailable()));
 s.on("connect",()=>{connected=true;s.write(wrap(token,data))});s.on("error",()=>finish(connected?unconfirmed():unavailable()));s.on("close",()=>{if(!settled)finish(connected?unconfirmed():unavailable())});
 readLine(s,env=>{if(!valid(token,env)||env.data.requestId!==requestId)return finish(unconfirmed());if(env.data.accepted!==true)return finish(env.data.uncertain?unconfirmed():relayError("Antigravity did not accept this user message. The queue will pause."));finish(null,{accepted:true,requestId})})
 })
}

export async function confirmDesktopUserTurn({brainRoot,conversationId,prompt,sentAtMs,timeoutMs=6500}){
 if(!uuid.test(conversationId))throw relayError("Invalid desktop conversation target.",400);
 const fs=await import("node:fs/promises"),path=await import("node:path");
 const folder=path.join(brainRoot,conversationId,".system_generated","logs");
 const wanted=String(prompt).replace(/\r\n/g,"\n").trim(),until=Date.now()+timeoutMs;
 do{
  for(const file of ["transcript_full.jsonl","transcript.jsonl"]){
   let handle;
   try{
    handle=await fs.open(path.join(folder,file),"r");const stat=await handle.stat(),size=Math.min(stat.size,262144),buffer=Buffer.alloc(size);await handle.read(buffer,0,size,stat.size-size);
    for(const line of buffer.toString("utf8").split("\n").reverse()){
     try{
      const r=JSON.parse(line);if(r.type!=="USER_INPUT"||!/^USER/.test(r.source||"")||(!Number.isFinite(Date.parse(r.created_at))||Date.parse(r.created_at)<sentAtMs-1000)||typeof r.content!=="string")continue;
      const m=r.content.match(/<USER_REQUEST>\s*([\s\S]*?)\s*<\/USER_REQUEST>/i);
      const actual=(m?.[1]||r.content).replace(/\r\n/g,"\n").trim();
      if(actual===wanted)return true;
     }catch{}
    }
   }catch{}finally{if(handle)await handle.close().catch(()=>{})}
  }
  if(Date.now()>=until)break;
  await new Promise(resolve=>setTimeout(resolve,250));
 }while(Date.now()<=until);
 throw relayError("Antigravity accepted the request but the actual user turn was not confirmed. Check the desktop before retrying; the queue will pause.");
}

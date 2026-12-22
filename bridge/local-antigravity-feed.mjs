import fs from "node:fs";
import path from "node:path";
const uuid=/^[a-f\d]{8}(?:-[a-f\d]{4}){3}-[a-f\d]{12}$/i;
const readOnly=Object.fromEntries(["Send","Stop","Fork","Rename","Archive","Delete","Approve","Upload","BrowseFiles","Git"].map(k=>["can"+k,false]));
function titleFrom(text){
 const hit=/(?:^|\s)title\s*:\s*("(?:\\.|[^"\\])*")/.exec(text);
 if(!hit)return "";
 try{return JSON.parse(hit[1]).trim().slice(0,240);}catch{return "";}
}
function boundedFile(p,max=Infinity){
 try{const s=fs.lstatSync(p);return s.isFile()&&s.size>0&&s.size<=max?s:null;}catch{return null;}
}
export function createLocalGeminiFeed({annotationsRoot,conversationsRoot,brainRoot,now=Date.now}){
 let at=-Infinity, cached=[];
 function list(){
  const t=now();if(t-at<8000)return cached;
  const out=[];
  let names;try{names=fs.readdirSync(annotationsRoot,{withFileTypes:true});}catch{return cached=[];}
  at=t;
  const candidates=[];
  for(const item of names){
   const id=item.name.slice(0,-6);
   if(!item.isFile()||!item.name.endsWith(".pbtxt")||!uuid.test(id))continue;
   const ann=path.join(annotationsRoot,item.name);
   const db=boundedFile(path.join(conversationsRoot,id+".db"));
   const log=boundedFile(path.join(brainRoot,id,".system_generated","logs","transcript.jsonl"));
   const sig=boundedFile(ann,32768);
   if(!db||!log||!sig)continue;
   candidates.push({id,ann,mtime:Math.max(db.mtimeMs,log.mtimeMs,sig.mtimeMs)});
  }
  candidates.sort((a,b)=>b.mtime-a.mtime||a.id.localeCompare(b.id));
  for(const c of candidates.slice(0,512)){
   let text;try{text=fs.readFileSync(c.ann,"utf8");}catch{continue;}
   const title=titleFrom(text);
   if(!title||/^\s*(?:is_archived|archived)\s*:\s*true\b/m.test(text))continue;
   const updated=new Date(c.mtime).toISOString();
   out.push({id:c.id,provider:"gemini",providerLabel:"Gemini (local history)",source:"desktop",
      annotations:{title,pinned:/^\s*pinned\s*:\s*true\b/m.test(text),starred:/^\s*starred\s*:\s*true\b/m.test(text)},
      state:{updateTime:updated,summary:"Local history · live sync unavailable"},
      capabilities:readOnly,historyFallback:true});
  }
  return cached=out;
 }
 function findOne(id){
  if(!uuid.test(id))return undefined;
  const t=now();
  if(t-at<8000){
   const hit=cached.find(row=>row.id===id);
   if(hit)return hit;
  }
  const ann=path.join(annotationsRoot,id+".pbtxt");
  const db=boundedFile(path.join(conversationsRoot,id+".db"));
  const log=boundedFile(path.join(brainRoot,id,".system_generated","logs","transcript.jsonl"));
  const sig=boundedFile(ann,32768);
  if(!db||!log||!sig)return undefined;
  let text;try{text=fs.readFileSync(ann,"utf8");}catch{return undefined;}
  const title=titleFrom(text);
  if(!title||/^\s*(?:is_archived|archived)\s*:\s*true\b/m.test(text))return undefined;
  const updated=new Date(Math.max(db.mtimeMs,log.mtimeMs,sig.mtimeMs)).toISOString();
  return {id,provider:"gemini",providerLabel:"Gemini (local history)",source:"desktop",
   annotations:{title,pinned:/^\s*pinned\s*:\s*true\b/m.test(text),starred:/^\s*starred\s*:\s*true\b/m.test(text)},
   state:{updateTime:updated,summary:"Local history · live sync unavailable"},
   capabilities:readOnly,historyFallback:true};
 }
 return {list,findOne,find:findOne};
}

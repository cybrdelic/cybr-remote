import {CodexManager} from '../codex-manager.mjs';
import test from 'node:test';
import assert from 'node:assert/strict';
function setup(){
 const c=new CodexManager(), id=c.registerThreadMeta({id:'fixture'});
 const live=c.ensureLiveSession('fixture'), calls=[];
 c.sendRequest=async method=>{ calls.push(method); if(method!=='thread/resume') throw Error('rejected'); };
 return {c,id,live,calls};
}
test('rejected send restores idle state without replay',async()=>{
 const {c,id,live,calls}=setup();
 await assert.rejects(c.sendMessage(id,{text:'test'}),/rejected/);
 assert.deepEqual(calls,['thread/resume','turn/start']);
 assert.equal(live.running,false);
 assert.equal(live.liveTurn,null);
 assert.equal(live.loadedOnServer,false);
});
test('failed steering never creates a second turn',async()=>{
 const {c,id,live,calls}=setup();
 live.activeTurnId='t';live.loadedOnServer=true;live.running=true;
 await assert.rejects(c.sendMessage(id,{text:'test',mode:'steer'}),/rejected/);
 assert.deepEqual(calls,['turn/steer']);
 assert.equal(live.activeTurnId,'t');
 c.cleanupProc(Error('lost'));
 assert.equal(live.loadedOnServer,false);
 assert.equal(live.running,false);
});

import assert from 'node:assert/strict';
import fs from 'node:fs/promises';
import os from 'node:os';
import path from 'node:path';
import { spawnSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import test from 'node:test';
const comparator=path.join(path.dirname(fileURLToPath(import.meta.url)),'compare.mjs');
const baseline={pages:[{width:200,height:200,nodes:[{id:'p',type:'text',x:10,y:10,width:180,height:12,lines:['office 中文']}]}]};
async function compare(expected,actual,tolerance='0.05',known,withReport=false) {
  const dir=await fs.mkdtemp(path.join(os.tmpdir(),'java-renderer-parity-'));
  try {
    await fs.mkdir(path.join(dir,'reference'));await fs.mkdir(path.join(dir,'actual'));
    if(expected!==undefined)await fs.writeFile(path.join(dir,'reference','case.json'),JSON.stringify(expected));
    if(actual!==undefined)await fs.writeFile(path.join(dir,'actual','case.json'),JSON.stringify(actual));
    const args=[comparator,path.join(dir,'reference'),path.join(dir,'actual'),tolerance];
    if(withReport&&known===undefined)known={};
    if(known!==undefined){const manifest=path.join(dir,'known.json');await fs.writeFile(manifest,JSON.stringify(known));args.push(manifest);}
    const report=path.join(dir,'report.json');if(withReport)args.push(report);
    const result=spawnSync(process.execPath,args,{encoding:'utf8'});if(withReport)result.report=JSON.parse(await fs.readFile(report,'utf8'));return result;
  } finally {await fs.rm(dir,{recursive:true,force:true});}
}
test('accepts small float serialization differences and rejects altered geometry',async()=>{
  const near=structuredClone(baseline);near.pages[0].nodes[0].width+=0.001;
  assert.equal((await compare(baseline,near)).status,0);
  near.pages[0].nodes[0].width+=1;assert.notEqual((await compare(baseline,near)).status,0);
});
test('known difference requires both exact pinned snapshots; new changes still fail',async()=>{
  const different=structuredClone(baseline);different.pages[0].nodes[0].lines=['office','中文'];
  const known={'case.json':{explanation:'Explicit line selection difference',reference:baseline,java:different}};
  assert.notEqual((await compare(baseline,different)).status,0,'Default comparison must remain strict');
  assert.equal((await compare(baseline,different,'0.05',known)).status,0);
  const regression=structuredClone(different);regression.pages[0].nodes[0].lines=['lost'];
  assert.notEqual((await compare(baseline,regression,'0.05',known)).status,0);
  const changedOriginal=structuredClone(baseline);changedOriginal.pages[0].nodes[0].x+=0.001;
  assert.notEqual((await compare(changedOriginal,different,'0.05',known)).status,0,'Known case pins even tiny original geometry changes');
});
test('rejects changed line text, lost pages/nodes, extra fields, and missing baseline',async()=>{
  for(const mutate of [x=>x.pages[0].nodes[0].lines=['office'],x=>x.pages=[],x=>x.pages[0].nodes=[],x=>x.extra=true]){
    const changed=structuredClone(baseline);mutate(changed);assert.notEqual((await compare(baseline,changed)).status,0);
  }
  assert.notEqual((await compare(undefined,baseline)).status,0);
  assert.notEqual((await compare(baseline,undefined)).status,0);
  assert.notEqual((await compare(undefined,undefined)).status,0);
  assert.notEqual((await compare(baseline,baseline,'NaN')).status,0);
});

test('machine-readable report preserves failed cases and known differences separately',async()=>{
  const different=structuredClone(baseline);different.pages[0].nodes[0].lines=['changed'];
  const failure=await compare(baseline,different,'0.05',undefined,true);
  assert.notEqual(failure.status,0);assert.equal(failure.report.failed,1);assert.equal(failure.report.success,false);assert.equal(failure.report.cases[0].status,'mismatch');
  const known={'case.json':{explanation:'Pinned line selection difference',reference:baseline,java:different}};
  const documented=await compare(baseline,different,'0.05',known,true);
  assert.equal(documented.status,0);assert.equal(documented.report.matched,0);assert.equal(documented.report.documented,1);assert.equal(documented.report.cases[0].status,'documented-difference');
});
test('invalid identical geometry and fake known differences cannot pass',async()=>{
  const invalid=structuredClone(baseline);invalid.pages[0].nodes[0].width=null;
  assert.notEqual((await compare(invalid,invalid)).status,0);
  assert.notEqual((await compare({pages:[]},{pages:[]})).status,0);
  const fake={'case.json':{explanation:'Not a real difference',reference:baseline,java:baseline}};
  assert.notEqual((await compare(baseline,baseline,'0.05',fake)).status,0);
});

import assert from 'node:assert/strict';
import fs from 'node:fs/promises';
import os from 'node:os';
import path from 'node:path';
import { spawnSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import test from 'node:test';
const directory=path.dirname(fileURLToPath(import.meta.url));
const runner=path.join(directory,'reference.mjs');
const font=path.resolve(directory,'../../fixtures/fonts/Roboto-Regular.ttf');
const fixture=()=>({name:'isolation',fonts:[{family:'Roboto',path:font}],pages:[{width:200,height:100,children:[{type:'text',id:'text',text:'Works',style:{fontFamily:'Roboto',fontSize:12}}]}]});
test('original runner removes stale failures and attempts subsequent independent fixtures',async()=>{
  const dir=await fs.mkdtemp(path.join(os.tmpdir(),'original-fixture-isolation-'));
  try {
    const input=path.join(dir,'input'),output=path.join(dir,'output');await fs.mkdir(input);await fs.mkdir(output);
    await fs.writeFile(path.join(input,'a.json'),JSON.stringify(fixture()));
    const bad=fixture();bad.pages[0].children[0].type='unsupported';await fs.writeFile(path.join(input,'b.json'),JSON.stringify(bad));
    await fs.writeFile(path.join(input,'c.json'),JSON.stringify(fixture()));
    await fs.writeFile(path.join(output,'b.json'),'stale success');await fs.writeFile(path.join(output,'b.pdf'),'stale PDF');
    const result=spawnSync(process.execPath,[runner,input,output],{encoding:'utf8',timeout:30000});
    assert.equal(result.status,1,result.stderr);
    assert.match(result.stderr,/FAIL reference b.json/);
    assert.equal(JSON.parse(await fs.readFile(path.join(output,'a.json'),'utf8')).pages.length,1);
    assert.equal(JSON.parse(await fs.readFile(path.join(output,'c.json'),'utf8')).pages.length,1);
    await assert.rejects(fs.access(path.join(output,'b.json')));await assert.rejects(fs.access(path.join(output,'b.pdf')));
  } finally {await fs.rm(dir,{recursive:true,force:true});}
});
test('original runner refuses to overwrite fixture input directory',async()=>{
  const dir=await fs.mkdtemp(path.join(os.tmpdir(),'original-fixture-guard-'));
  try {
    const source=JSON.stringify(fixture());await fs.writeFile(path.join(dir,'case.json'),source);
    const result=spawnSync(process.execPath,[runner,dir,dir],{encoding:'utf8',timeout:30000});
    assert.notEqual(result.status,0);assert.match(result.stderr,/directories must differ/);
    assert.equal(await fs.readFile(path.join(dir,'case.json'),'utf8'),source);
  } finally {await fs.rm(dir,{recursive:true,force:true});}
});

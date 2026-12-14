import {test} from 'node:test';
import assert from 'node:assert/strict';
import {mkdtemp,writeFile,rm} from 'node:fs/promises';
import {tmpdir} from 'node:os';
import path from 'node:path';
import {spawnSync} from 'node:child_process';
import {fileURLToPath} from 'node:url';
const comparator=fileURLToPath(new URL('./compare.mjs',import.meta.url));
const fixture={shaping:[{name:'a',unitsPerEm:2048,glyphs:[{glyphId:1,xAdvance:20,yAdvance:0,xOffset:0,yOffset:0}]}],bidi:[{name:'b',runs:[{start:0,end:1,level:0}]}]};
async function run(change,missing=false) {
 const directory=await mkdtemp(path.join(tmpdir(),'foundation-compare-'));
 try {
  const reference=path.join(directory,'reference.json'),output=path.join(directory,'actual.json');
  if(!missing)await writeFile(reference,JSON.stringify(fixture));
  const actual=structuredClone(fixture);change(actual);await writeFile(output,JSON.stringify(actual));
  return spawnSync(process.execPath,[comparator,reference,output],{encoding:'utf8'});
 } finally {await rm(directory,{recursive:true,force:true});}
}
test('exact match passes but changed glyph or newly wrong positioning fails',async()=>{
 assert.equal((await run(()=>{})).status,0);
 const glyph=await run(actual=>actual.shaping[0].glyphs[0].glyphId++);
 assert.equal(glyph.status,1);assert.match(glyph.stderr,/glyphId/);
 assert.equal((await run(actual=>actual.shaping[0].glyphs[0].xOffset++)).status,1);
});
test('missing baseline and missing case fail',async()=>{
 assert.notEqual((await run(()=>{},true)).status,0);
 assert.equal((await run(actual=>actual.bidi=[])).status,1);
});

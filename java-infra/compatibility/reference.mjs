import fs from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { createHash } from 'node:crypto';
import { create } from 'fontkit';
import bidiFactory from 'bidi-js';
const directory = path.dirname(fileURLToPath(import.meta.url));
const input = path.resolve(process.argv[2] || path.join(directory,'cases.json'));
const output = path.resolve(process.argv[3] || path.join(directory,'output/reference.json'));
const cases = JSON.parse(await fs.readFile(input,'utf8'));
const fonts = new Map();
for(const spec of cases.fonts) {
  const data = await fs.readFile(path.resolve(path.dirname(input),spec.path));
  if(createHash('sha256').update(data).digest('hex')!==spec.sha256) throw new Error(`Font hash mismatch: ${spec.id}`);
  fonts.set(spec.id,create(data));
}
const shaping = cases.shaping.map(spec => {
  const font = fonts.get(spec.font);
  const run = font.layout(spec.text,spec.features,spec.script.toLowerCase(),spec.fontkitLanguage,spec.direction);
  return {name:spec.name,unitsPerEm:font.unitsPerEm,glyphs:run.glyphs.map((glyph,index) => ({glyphId:glyph.id,...run.positions[index]}))};
});
const bidi=bidiFactory();
const directions=cases.bidi.map(spec => {
  const {levels}=bidi.getEmbeddingLevels(spec.text,spec.direction);
  const runs=[];
  for(let start=0;start<levels.length;) {
    let end=start+1;
    while(end<levels.length && levels[end]===levels[start]) end++;
    runs.push({start,end,level:levels[start]}); start=end;
  }
  return {name:spec.name,runs};
});
const result={shaping,bidi:directions};
await fs.mkdir(path.dirname(output),{recursive:true});
await fs.writeFile(output,JSON.stringify(result,null,2)+'\n');
console.log(`fontkit3.0.0: ${shaping.length} shaping cases; bidi-js1.0.3: ${directions.length} bidi cases`);

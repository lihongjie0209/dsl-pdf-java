import fs from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
const directory=path.dirname(fileURLToPath(import.meta.url));
const expected=JSON.parse(await fs.readFile(process.argv[2] || path.join(directory,'output/reference.json'),'utf8'));
const actual=JSON.parse(await fs.readFile(process.argv[3] || path.join(directory,'output/java.json'),'utf8'));
// Native-only provenance and UTF16 clusters have no fontkit equivalent. Do not
// infer cluster indices from glyph.codePoints: fontkit can normalize characters.
delete actual.harfBuzz; delete actual.icu;
for(const run of actual.shaping || []) for(const glyph of run.glyphs || []) delete glyph.cluster;
const failures=[];
function compare(a,b,pointer) {
  if(Array.isArray(a)) {
    if(!Array.isArray(b) || a.length!==b.length) { failures.push(`${pointer}: array length/type differs`); return; }
    a.forEach((value,index)=>compare(value,b[index],`${pointer}[${index}]`));
  } else if(a && typeof a==='object') {
    if(!b || typeof b!=='object' || Array.isArray(b)) {failures.push(`${pointer}: expected object`);return;}
    if(Object.keys(a).sort().join(',')!==Object.keys(b).sort().join(',')) failures.push(`${pointer}: keys differ`);
    for(const key of Object.keys(a)) compare(a[key],b[key],`${pointer}.${key}`);
  } else if(a!==b) failures.push(`${pointer}: reference=${JSON.stringify(a)}, actual=${JSON.stringify(b)}`);
}
if(!Array.isArray(expected.shaping)||expected.shaping.length===0||!Array.isArray(expected.bidi)||expected.bidi.length===0) throw new Error('Empty/malformed baseline cannot pass');
compare(expected,actual,'$');
if(failures.length) { console.error(failures.join('\n'));process.exitCode=1; }
else console.log(`PASS ${expected.shaping.length} shaping + ${expected.bidi.length} bidi cases; exact glyph IDs/positions and logical UTF16 runs match.`);

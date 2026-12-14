import fs from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { isDeepStrictEqual } from 'node:util';

const directory = path.dirname(fileURLToPath(import.meta.url));
const referenceDirectory = path.resolve(process.argv[2] || path.join(directory, 'output/reference'));
const actualDirectory = path.resolve(process.argv[3] || path.join(directory, 'output/java'));
const tolerance = Number(process.argv[4] || '0.05');
if (!Number.isFinite(tolerance) || tolerance < 0) throw new Error('Tolerance must be finite and nonnegative');
// Optional opt-in manifest asserts BOTH original and Java snapshots exactly.
// Without it the comparator remains strict and fails on every difference.
const known = process.argv[5] ? JSON.parse(await fs.readFile(process.argv[5], 'utf8')) : {};
const reportFile = process.argv[6] ? path.resolve(process.argv[6]) : undefined;
const failures = [];
const cases = [];
let compared = 0;
let documented = 0;
function compare(expected, actual, pointer, precision = tolerance) {
  if (typeof expected === 'number') {
    if (typeof actual !== 'number' || !Number.isFinite(actual) || Math.abs(expected - actual) > precision) {
      failures.push(`${pointer}: expected ${expected}, actual ${actual}`);
    }
  } else if (Array.isArray(expected)) {
    if (!Array.isArray(actual)) { failures.push(`${pointer}: expected array`); return; }
    if (actual.length !== expected.length) failures.push(`${pointer}: expected ${expected.length} entries, actual ${actual.length}`);
    for (let index = 0; index < Math.min(expected.length, actual.length); index++) compare(expected[index], actual[index], `${pointer}[${index}]`, precision);
  } else if (expected && typeof expected === 'object') {
    if (!actual || typeof actual !== 'object' || Array.isArray(actual)) { failures.push(`${pointer}: expected object`); return; }
    if (Object.keys(expected).sort().join(',') !== Object.keys(actual).sort().join(',')) failures.push(`${pointer}: keys differ`);
    for (const key of Object.keys(expected)) compare(expected[key], actual[key], `${pointer}.${key}`, precision);
  } else if (expected !== actual) failures.push(`${pointer}: expected ${JSON.stringify(expected)}, actual ${JSON.stringify(actual)}`);
}
const referenceNames = (await fs.readdir(referenceDirectory)).filter(name => name.endsWith('.json')).sort();
const actualNames = (await fs.readdir(actualDirectory)).filter(name => name.endsWith('.json')).sort();
if (referenceNames.join(',') !== actualNames.join(',')) failures.push('Reference and actual fixture sets differ');
for (const name of Object.keys(known)) if (!referenceNames.includes(name)) failures.push(`Known-difference fixture is missing: ${name}`);
for (const name of referenceNames) {
  const expected = JSON.parse(await fs.readFile(path.join(referenceDirectory, name), 'utf8'));
  let actual;
  try { actual = JSON.parse(await fs.readFile(path.join(actualDirectory, name), 'utf8')); }
  catch (error) { failures.push(`${name}: ${error.message}`); cases.push({fixture:name,status:'error',details:[error.message]}); continue; }
  const previous = failures.length;
  for(const [side,snapshot] of [['original',expected],['java',actual]]) {
    if(!Array.isArray(snapshot.pages)||!snapshot.pages.length)failures.push(`${name}.${side}: missing/empty pages`);
    for(const page of snapshot.pages||[]) {
      if(!['width','height'].every(k=>typeof page[k]==='number'&&Number.isFinite(page[k])&&page[k]>0))failures.push(`${name}.${side}: invalid page dimensions`);
      if(!Array.isArray(page.nodes)){failures.push(`${name}.${side}: missing nodes`);continue;}
      for(const node of page.nodes)if(!['x','y','width','height'].every(k=>typeof node[k]==='number'&&Number.isFinite(node[k]))||node.width<0||node.height<0)failures.push(`${name}.${side}: invalid node geometry for ${node.id}`);
    }
  }
  if (known[name]) {
    if(isDeepStrictEqual(known[name].reference,known[name].java))failures.push(`${name}: documented snapshots must genuinely differ`);
    compare(known[name].reference,expected,`${name}.pinned-original`,0);
    compare(known[name].java,actual,`${name}.pinned-java`,0);
    if(typeof known[name].explanation!=='string'||!known[name].explanation.trim())failures.push(`${name}: known difference requires an explanation`);
    documented++;
    console.log(`${failures.length === previous ? 'DOCUMENTED-DIFFERENCE' : 'FAIL'} ${name}: ${known[name].explanation}`);
  } else {
    compare(expected, actual, name);
    console.log(`${failures.length === previous ? 'PASS' : 'FAIL'} ${name}`);
  }
  cases.push({fixture:name,status:failures.length!==previous?'mismatch':known[name]?'documented-difference':'match',referencePages:expected.pages?.length,javaPages:actual.pages?.length,details:failures.slice(previous),...(known[name]?{explanation:known[name].explanation}:{})});
  compared++;
}
if (!compared) failures.push('No fixture pairs compared');
const report={schemaVersion:1,generatedAt:new Date().toISOString(),geometryTolerancePt:tolerance,
  compared:cases.length,matched:cases.filter(c=>c.status==='match').length,documented:cases.filter(c=>c.status==='documented-difference').length,
  failed:cases.filter(c=>c.status==='mismatch'||c.status==='error').length,success:failures.length===0,cases,failures};
if(reportFile){await fs.mkdir(path.dirname(reportFile),{recursive:true});await fs.writeFile(reportFile,JSON.stringify(report,null,2)+'\n');}
if (failures.length) {
  console.error(failures.join('\n'));
  process.exitCode = 1;
} else console.log(`Compared ${compared} fixture(s): ${compared-documented} exact matches / ${documented} documented divergence(s); geometry tolerance ${tolerance} pt.`);

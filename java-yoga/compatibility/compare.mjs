import fs from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const directory = path.dirname(fileURLToPath(import.meta.url));
const referenceDirectory = path.resolve(process.argv[2] || path.join(directory, 'output/reference'));
const actualDirectory = path.resolve(process.argv[3] || path.join(directory, 'output/java'));
const tolerance = Number(process.argv[4] || '0.0001');
if (!Number.isFinite(tolerance) || tolerance < 0) throw new Error('Tolerance must be finite and nonnegative');
const failures = [];
let compared = 0;
function compare(expected, actual, pointer) {
  if (typeof expected === 'number') {
    if (typeof actual !== 'number' || !Number.isFinite(actual) || Math.abs(expected - actual) > tolerance) {
      failures.push(`${pointer}: expected ${expected}, actual ${actual}`);
    }
  } else if (Array.isArray(expected)) {
    if (!Array.isArray(actual)) { failures.push(`${pointer}: expected array`); return; }
    if (actual.length !== expected.length) failures.push(`${pointer}: expected ${expected.length} entries, actual ${actual.length}`);
    for (let index = 0; index < Math.min(expected.length, actual.length); index++) compare(expected[index], actual[index], `${pointer}[${index}]`);
  } else if (expected && typeof expected === 'object') {
    if (!actual || typeof actual !== 'object') { failures.push(`${pointer}: expected object`); return; }
    for (const key of Object.keys(expected)) compare(expected[key], actual[key], `${pointer}.${key}`);
  } else if (expected !== actual) failures.push(`${pointer}: expected ${JSON.stringify(expected)}, actual ${JSON.stringify(actual)}`);
}
for (const name of (await fs.readdir(referenceDirectory)).filter(name => name.endsWith('.json')).sort()) {
  const expected = JSON.parse(await fs.readFile(path.join(referenceDirectory, name), 'utf8'));
  let actual;
  try { actual = JSON.parse(await fs.readFile(path.join(actualDirectory, name), 'utf8')); }
  catch (error) { failures.push(`${name}: ${error.message}`); continue; }
  const previous = failures.length;
  compare(expected, actual, name);
  console.log(`${failures.length === previous ? 'PASS' : 'FAIL'} ${name}`);
  compared++;
}
if (!compared) failures.push('No fixture pairs compared');
if (failures.length) {
  console.error(failures.join('\n'));
  process.exitCode = 1;
} else console.log(`Compared ${compared} fixture(s), tolerance ${tolerance} pt; layout snapshots match.`);

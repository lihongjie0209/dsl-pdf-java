import { test } from 'node:test';
import assert from 'node:assert/strict';
import { mkdtemp, mkdir, writeFile, rm } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import path from 'node:path';
import { spawnSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';

const comparator = fileURLToPath(new URL('./compare.mjs', import.meta.url));
const expected = { nodes: [{ id: 'root', left: 0, top: 0, width: 300, height: 200 }, { id: 'a', left: 10, top: 10, width: 80, height: 20 }] };
async function run(actual, tolerance = '0.0001', empty = false) {
  const temp = await mkdtemp(path.join(tmpdir(), 'java-yoga-parity-'));
  try {
    const reference = path.join(temp, 'reference');
    const output = path.join(temp, 'actual');
    await mkdir(reference); await mkdir(output);
    if (!empty) await writeFile(path.join(reference, 'fixture.json'), JSON.stringify(expected));
    if (actual) await writeFile(path.join(output, 'fixture.json'), JSON.stringify(actual));
    return spawnSync(process.execPath, [comparator, reference, output, tolerance], { encoding: 'utf8' });
  } finally { await rm(temp, { recursive: true, force: true }); }
}
test('accepts native float serialization difference below tolerance', async () => {
  const actual = structuredClone(expected); actual.nodes[1].left += 0.00002;
  assert.equal((await run(actual)).status, 0);
});
test('rejects swapped nodes and dimension differences', async () => {
  const actual = structuredClone(expected); actual.nodes.reverse();
  assert.equal((await run(actual)).status, 1);
  const wrongWidth = structuredClone(expected); wrongWidth.nodes[1].width += 0.01;
  const result = await run(wrongWidth);
  assert.equal(result.status, 1); assert.match(result.stderr, /width/);
});
test('rejects null numerical values, omitted nodes and missing outputs', async () => {
  const actual = structuredClone(expected); actual.nodes[1].width = null;
  assert.equal((await run(actual)).status, 1);
  assert.equal((await run({ nodes: [] })).status, 1);
  assert.equal((await run(null)).status, 1);
});
test('rejects empty fixture run and invalid tolerance', async () => {
  assert.equal((await run(null, '0.0001', true)).status, 1);
  assert.notEqual((await run(expected, 'NaN')).status, 0);
});

import fs from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { createHash } from 'node:crypto';
import React from 'react';
import { Document, Page, View, Text, Image, Font, pdf, version } from '@react-pdf/renderer';

// onRender's internal layout snapshot is intentionally pinned to renderer 4.9.2.
// Compare geometry, not PDF bytes: object ordering and metadata differ by backend.
const directory = path.dirname(fileURLToPath(import.meta.url));
const fixtureDirectory = path.resolve(process.argv[2] || path.join(directory, 'fixtures'));
const outputDirectory = path.resolve(process.argv[3] || path.join(directory, 'output/reference'));
await fs.mkdir(outputDirectory, { recursive: true });
if (await fs.realpath(fixtureDirectory) === await fs.realpath(outputDirectory)) throw new Error('Fixture input and output directories must differ');
const primitives = { view: View, text: Text, image: Image };
const standardFonts = Object.entries(Font.getRegisteredFonts()).map(([family, registration]) => ({family, fonts: registration.sources.map(({src,fontWeight,fontStyle})=>({src,fontWeight,fontStyle}))}));
const round = value => {
  if (value === undefined || value === null) return 0;
  if (!Number.isFinite(value)) throw new Error(`Non-finite original geometry: ${value}`);
  return Math.round(value * 10000) / 10000;
};
function makeNode(node) {
  const primitive = primitives[node.type];
  if (!primitive) throw new Error(`Unknown fixture node type: ${node.type}`);
  return React.createElement(primitive, {
    key: node.id, id: node.id, style: node.style,
    ...(node.break !== undefined ? { break: node.break } : {}),
    ...(node.wrap !== undefined ? { wrap: node.wrap } : {}),
    ...(node.orphans !== undefined ? { orphans: node.orphans } : {}),
    ...(node.widows !== undefined ? { widows: node.widows } : {}),
    ...(node.src !== undefined ? { src: path.resolve(fixtureDirectory, node.src) } : {}),
  }, ...(node.type === 'text' ? [node.text] : (node.children || []).map(makeNode)));
}
function snapshot(layout) {
  return { pages: layout.children.map(page => {
    const nodes = [];
    function walk(node, x, y) {
      const absoluteX = x + (node.box?.left || 0);
      const absoluteY = y + (node.box?.top || 0);
      if (node.props?.id) {
        const entry = {
          id: node.props.id, type: node.type.toLowerCase(),
          x: round(absoluteX), y: round(absoluteY),
          width: round(node.box?.width), height: round(node.box?.height),
        };
        // The Java paragraph contract excludes explicit paragraph delimiters.
        // Normalize only CR/LF terminators; preserve spaces and all source glyph text.
        if (node.type === 'TEXT') entry.lines = (node.lines || []).map(line => line.string.replace(/(?:\r\n|\r|\n)$/, ''));
        nodes.push(entry);
      }
      for (const child of node.children || []) if (child.box) walk(child, absoluteX, absoluteY);
    }
    for (const child of page.children || []) walk(child, 0, 0);
    return { width: round(page.box.width), height: round(page.box.height), nodes };
  }) };
}
const names = (await fs.readdir(fixtureDirectory)).filter(name => name.endsWith('.json')).sort();
let failures=0;
for (const name of names) {
  const stem = path.basename(name, '.json');
  await Promise.all([fs.rm(path.join(outputDirectory, `${stem}.pdf`),{force:true}),fs.rm(path.join(outputDirectory,name),{force:true})]);
  try {
  Font.clear(); // Restore only the original built-ins, then this fixture's declarations.
  for(const standard of standardFonts) Font.register(standard);
  await Promise.all(standardFonts.flatMap(({family,fonts})=>fonts.map(font=>Font.load({fontFamily:family,fontWeight:font.fontWeight,fontStyle:font.fontStyle}))));
  const fixture = JSON.parse(await fs.readFile(path.join(fixtureDirectory, name), 'utf8'));
  for (const font of fixture.fonts || []) {
    const source=path.resolve(fixtureDirectory,font.path);
    if(font.sha256 && createHash('sha256').update(await fs.readFile(source)).digest('hex')!==font.sha256)
      throw new Error(`Font hash mismatch: ${font.family}`);
    Font.register({family:font.family,src:source,fontWeight:font.weight||400,fontStyle:font.italic?'italic':'normal'});
  }
  let layout;
  const document = React.createElement(Document, {
    title: fixture.name,
    onRender: result => { layout = result._INTERNAL__LAYOUT__DATA_; },
  }, ...fixture.pages.map((page, index) => React.createElement(Page, {
    key: index, size: [page.width, page.height], style: page.style,
  }, ...(page.children || []).map(makeNode))));
  const stream = await pdf(document).toBuffer();
  const chunks = [];
  for await (const chunk of stream) chunks.push(chunk);
  await fs.writeFile(path.join(outputDirectory, `${stem}.pdf`), Buffer.concat(chunks));
  await fs.writeFile(path.join(outputDirectory, name), `${JSON.stringify(snapshot(layout), null, 2)}\n`);
  console.log(`reference ${stem}: ${layout.children.length} page(s)`);
  } catch(error) {
    failures++;
    console.error(`FAIL reference ${name}: ${error.stack || error}`);
  }
}
await fs.writeFile(path.join(outputDirectory, 'baseline.txt'), `@react-pdf/renderer ${version}\nreact 18.3.1\nFixture baseline generated by npm release, not a local repository build.\n`);
if(failures){console.error(`${failures} original fixture(s) failed; remaining cases were still attempted`);process.exitCode=1;}

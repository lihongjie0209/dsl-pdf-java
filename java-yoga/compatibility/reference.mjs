import fs from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import Yoga from 'yoga-layout';

const directory = path.dirname(fileURLToPath(import.meta.url));
const fixtures = path.resolve(process.argv[2] || path.join(directory, 'fixtures'));
const output = path.resolve(process.argv[3] || path.join(directory, 'output/reference'));
await fs.mkdir(output, { recursive: true });
const enums = {
  flexDirection: 'FLEX_DIRECTION', justifyContent: 'JUSTIFY', alignItems: 'ALIGN', alignSelf: 'ALIGN',
  alignContent: 'ALIGN', flexWrap: 'WRAP', positionType: 'POSITION_TYPE', display: 'DISPLAY', overflow: 'OVERFLOW', direction: 'DIRECTION',
};
const edges = { Left: Yoga.EDGE_LEFT, Top: Yoga.EDGE_TOP, Right: Yoga.EDGE_RIGHT, Bottom: Yoga.EDGE_BOTTOM, Start: Yoga.EDGE_START, End: Yoga.EDGE_END, Horizontal: Yoga.EDGE_HORIZONTAL, Vertical: Yoga.EDGE_VERTICAL, '': Yoga.EDGE_ALL };
const enumKey = value => value.replace(/([a-z])([A-Z])/g, '$1_$2').replaceAll('-', '_').toUpperCase();
function style(node, styles) {
  for (const [name, value] of Object.entries(styles || {})) {
    if (name in enums) {
      const enumValue = Yoga[`${enums[name]}_${enumKey(value)}`];
      if (enumValue === undefined) throw new Error(`Unknown ${name}: ${value}`);
      node[`set${name[0].toUpperCase()}${name.slice(1)}`](enumValue);
      continue;
    }
    if (['gap','rowGap','columnGap'].includes(name)) {
      node.setGap(name === 'rowGap' ? Yoga.GUTTER_ROW : name === 'columnGap' ? Yoga.GUTTER_COLUMN : Yoga.GUTTER_ALL, value);
      continue;
    }
    const edge = /^(margin|padding|border|position)(Left|Top|Right|Bottom|Start|End|Horizontal|Vertical)?$/.exec(name);
    if (edge) {
      const kind = edge[1], suffix = edge[2] || '';
      if (kind === 'border' && typeof value !== 'number') throw new Error('Border must be numeric');
      node[`set${kind[0].toUpperCase()}${kind.slice(1)}`](edges[suffix], value);
      continue;
    }
    if (!['width','height','minWidth','maxWidth','minHeight','maxHeight','flexGrow','flexShrink','flexBasis','aspectRatio','flex'].includes(name)) throw new Error(`Unsupported style ${name}`);
    node[`set${name[0].toUpperCase()}${name.slice(1)}`](value);
  }
}
function create(spec, config) {
  const node = Yoga.Node.createWithConfig(config);
  node.__id = spec.id;
  style(node, spec.style);
  if (spec.measure) {
    const intrinsic = spec.measure;
    node.setMeasureFunc((width, widthMode, height, heightMode) => {
      function measure(size, limit, mode) {
        return mode === Yoga.MEASURE_MODE_EXACTLY ? limit : mode === Yoga.MEASURE_MODE_AT_MOST ? Math.min(size, limit) : size;
      }
      return { width: measure(intrinsic.width, width, widthMode), height: measure(intrinsic.height, height, heightMode) };
    });
  }
  for (const child of spec.children || []) node.insertChild(create(child, config), node.getChildCount());
  return node;
}
const round = value => Math.round(value * 10000) / 10000;
function snapshot(node, spec, nodes = []) {
  const layout = node.getComputedLayout();
  nodes.push({ id: spec.id, left: round(layout.left), top: round(layout.top), width: round(layout.width), height: round(layout.height) });
  for (let index = 0; index < (spec.children || []).length; index++) snapshot(node.getChild(index), spec.children[index], nodes);
  return { nodes };
}
for (const name of (await fs.readdir(fixtures)).filter(name => name.endsWith('.json')).sort()) {
  const fixture = JSON.parse(await fs.readFile(path.join(fixtures, name), 'utf8'));
  const config = Yoga.Config.create();
  if (fixture.config?.pointScaleFactor !== undefined) config.setPointScaleFactor(fixture.config.pointScaleFactor);
  if (fixture.config?.useWebDefaults !== undefined) config.setUseWebDefaults(fixture.config.useWebDefaults);
  let root;
  try {
    root = create(fixture.root, config);
    root.calculateLayout(fixture.width, fixture.height, Yoga[`DIRECTION_${fixture.direction || 'LTR'}`]);
    const result = snapshot(root, fixture.root);
    await fs.writeFile(path.join(output, name), `${JSON.stringify(result, null, 2)}\n`);
    console.log(`reference ${name}: ${result.nodes.length} node(s)`);
  } finally { root?.freeRecursive(); config.free(); }
}
await fs.writeFile(path.join(output, 'baseline.txt'), 'Official yoga-layout npm package 3.2.1 (WASM), pointScaleFactor=1 unless overridden.\n');

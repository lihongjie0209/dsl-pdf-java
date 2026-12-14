# Font capability module

Independent Java 22 artifact `cn.lihongjie:font:0.1.0-SNAPSHOT`. Production uses Apache FontBox **3.0.8**; PDFBox **3.0.8** is test-only. This is a narrow static TrueType adapter, **not a drop-in fontkit implementation**. It contains no layout, line breaking, document model or PDF renderer.

```sh
JAVA_HOME=/path/to/jdk-22-or-newer PATH=/path/to/jdk-22-or-newer/bin:$PATH \
  ./gradlew :font:clean :font:test
```

Tests locate `fixtures/fonts/Roboto-Regular.ttf` by walking up from the working directory. When running outside this checkout, supply `-Dreactpdf.repository=/absolute/path/to/react-pdf`. Tests never use system fonts and do not silently skip missing fixtures. The existing font is not copied into this module or artifact; its embedded attribution is `Copyright 2011 Google Inc. All Rights Reserved.`, version `2.137; 2017`. Fixture SHA-256 is recorded and asserted. Redistributing font fixtures requires preserving their own license terms.

## Contract

`FontBoxFontFace.open(Path)` / `open(byte[])` owns its bytes and font lifetime. `FontFace` is thread-confined and must be closed. All dimensions are **raw font design units**, not PDF 1000-unit metrics and not points. Scale using `fontSize / unitsPerEm` at a later boundary. `boundingBox()` reads the `head` table: FontBox's `getFontBBox()` is already normalized to 1000 units and is deliberately not used.

`glyphId(unicodeScalar)` returns zero for a missing glyph; invalid Unicode scalars throw. `advanceWidth(glyphId)` accepts original GIDs. This is nominal mapping and horizontal advance, not shaping or pair kerning. Missing characters passed to `subset(...)` are rejected.

`FontSubset.data()` is a defensive copy. `originalToSubsetGlyphIds()` is immutable and explicitly maps **old → new** GIDs, including `.notdef` and compound dependencies. FontBox's native map is the inverse and is inverted at this boundary. Callers must remap shaped GIDs before writing the subset font.

Two subsetting paths are separate:

- `subset(Set<Integer> unicodeScalars)` retains a cmap for selected **BMP** characters. Supplementary Unicode subset requests fail explicitly; use the glyph path for shaped runs.
- `subsetGlyphs(Set<Integer> originalGlyphIds)` includes arbitrary GIDs, including glyphs without cmap entries. Its font program intentionally has no cmap. Parse as embedded TrueType (`new TTFParser(true)`), and supply CID-to-GID and ToUnicode mappings at the PDF boundary. The original GSUB/GPOS/cmap tables are not blindly copied into a renumbered glyph program.

OS/2 embedding restrictions, no-subsetting and bitmap-only flags cause subsetting to fail. This check is font metadata enforcement, not a determination of broader font licensing permissions.

## Acceptance matrix

| Capability | Result | Evidence |
|---|---|---|
| Standalone static TTF path/bytes | Accepted | Pinned existing Roboto fixture, no OS fonts |
| Family/PostScript name, UPEM, glyph count | Accepted | Exact live fontkit 3.0.0 baseline |
| Unicode cmap/missing glyph | Accepted for tested Latin/BMP and missing supplementary scalar | Exact GIDs for space/A/B/é/ﬃ; U+10FFFF → 0 |
| Horizontal advance/global bbox/hhea metrics | Accepted | Exact fontkit baseline in raw design units |
| BMP Unicode subset | Accepted | Reparse, old/new mapping, widths, composite é, reduced size |
| Arbitrary GID subset | Accepted | Unencoded GID369, ffi ligature GID446, composite é; reparse and outline bounds preserved |
| Subset embedding into PDFBox | Accepted | PDF save/reload and extraction of `ABé` |
| Resource/thread lifecycle | Accepted | Wrong-thread access and use-after-close rejected, close idempotent |
| Restricted subsetting | Accepted | Test flips OS/2 no-subsetting flag and verifies rejection |
| TTC/OTC | Explicitly unsupported | Container signature rejected; current React PDF `font-source.ts` also rejects unselected collections |
| CFF/CFF2 OTF | Explicitly unsupported | Signature/table rejection |
| WOFF/WOFF2 | Explicitly unsupported | Container signature rejection |
| Variable/color fonts | Explicitly unsupported | fvar/gvar/variation and COLR/bitmap/SVG table rejection |
| Supplementary Unicode cmap subset | Explicitly unsupported | API rejection; arbitrary-GID subset is available |
| Shaping/GSUB/GPOS/bidi/fallback | Separate capability gate | FontBox substitutions disabled; do not infer fontkit layout compatibility |
| CJK font fixture and broad multi-font corpus | Not yet accepted | No system-font substitution; needs a repository fixture with suitable redistribution terms |
| General untrusted-font validation | Not claimed | Format/table bounds checked, not a sanitizer or exhaustive OpenType validator |

## Reference against React PDF

React PDF's `packages/font/src/font-source.ts` loads fonts with fontkit; `packages/font/src/types.ts` exposes its font model. This module covers only parsing, nominal glyph mapping, metrics and subset construction required below that layer. Reference source is the current repository snapshot, not an assertion that all fontkit methods are implemented.

`src/test/resources/fontkit-reference.json` was generated by **fontkit 3.0.0** against the identical fixture. Java tests assert those numeric values independently. Regenerate with a locally installed pinned fontkit entry point:

```sh
node java-infra/font/scripts/reference-fontkit.mjs \
  /absolute/node_modules/fontkit/dist/node/index.js \
  fixtures/fonts/Roboto-Regular.ttf
```

No Node runtime or npm dependency is required to build or test this Java module. FontBox can log that subset fonts omit PostScript glyph-name data; glyph IDs, outlines and widths remain the tested contract.

# First paragraph layout layer

Java 22 module `cn.lihongjie:paragraph` combines the verified immutable font
registry, HarfBuzz shaping and ICU Unicode capabilities. Its initial supported
scope is horizontal LTR Latin/CJK, plus Greek and Cyrillic when registered fonts
cover them. RTL, unsupported script shaping, tabs, malformed UTF-16 and missing
graphemes fail explicitly rather than producing replacement glyphs.

```java
var paragraph = new ParagraphEngine(fonts).layout(
    "Java 中文排版", ParagraphStyle.of("Roboto", 12), 200);
```

## Contract

- Font size, line height, widths, ascent and descent are points. HarfBuzz's output
  remains original font units in each `GlyphRun`, scaled by fontSize/unitsPerEm.
- `ParagraphStyle.lineHeight` is absolute points, not a CSS multiplier; NaN means
  auto. `of` selects auto, whose height is the maximum actual run
  `(ascent - descent + lineGap) × fontSize / unitsPerEm`, as in textkit's
  `run/height.ts`. Mixed fallback lines can have different heights; paragraph
  height sums them, while `ParagraphLayout.lineHeight` is their maximum.
  Alignment is a resolved style value consumed by the
  document layer; runs retain their natural, unaligned coordinates.
- Line `start/end` and run `start/end` are UTF-16 offsets into the original
  paragraph. Line ranges include hard-break delimiters, while `line.text()` and
  its glyph runs exclude them. HarfBuzz glyph clusters remain relative to each
  `run.text()`.
- `line.descent()` is positive; `line.baseline()` equals ascent measured from the
  line's top, matching React PDF `renderText.ts` rather than centering the font
  inside lineHeight. Font metrics larger than line height can overlap adjacent
  lines, as explicitly requested.
- Empty input has zero lines and zero height. Explicit blank lines occupy one
  line height. A terminal hard break creates a final empty line. CRLF counts as
  one hard break, and source ranges preserve both code units.
- Spaces are preserved, measured and shaped rather than collapsed. Their
  advances contribute to the line width. Source text is never normalized.
- `ParagraphLayout.width` is the maximum measured natural line width, not the
  available container width. Every line fits the finite positive input width;
  a single grapheme too wide for it throws with its source offset.

## Breaking and compatibility boundary

ICU supplies legal line opportunities and grapheme boundaries. This version
chooses the furthest fitting opportunity greedily. A long word can break at
grapheme boundaries as an emergency fallback. Every prospective/final line is
shaped independently; shaped glyph arrays are never sliced at arbitrary source
indices. Measurements and drawing therefore consume the same actual glyphs.

This is **not** textkit's paragraph-wide optimal/Knuth-Plass line breaking. It
does not implement hyphenation, justification, whitespace collapse, RTL line
reordering, rich-text spans or font-specific script features. A compatibility
fixture must distinguish geometry that is expected to match from line choices
that differ by this declared algorithm. Newline and trailing-space semantics
are explicitly documented above rather than inferred from React PDF.

Nine required tests cover source preservation, actual glyph widths, ffi
reshaping at emergency breaks, CRLF/blank ranges, mandatory CJK fallback and
wrapping, combining graphemes, metrics/baselines, rejected unsupported text, and
independent concurrent rendering. Tests use only checked-in font fixtures.

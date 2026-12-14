# Deterministic generated pagination validation

`PaginationPropertyTest` adds **8 JUnit methods** containing **192 distinct valid
generated document inputs**, one 2,000-line stress document, and explicit invalid
depth/page-limit cases. Generated documents are not reported as 192 separate
JUnit tests and are not original React PDF comparison fixtures.

| Matrix | Distinct inputs | What varies |
|---|---:|---|
| Exact-fit and epsilon | 54 | Six page capacities, -0.02/0/+0.02pt body-height deltas, exact/one-extra/multiple-page line counts |
| Nested decorated columns | 48 | Seeded one-to-three-level nesting, line counts/heights, asymmetric padding, fractional border widths, margins and physical page heights |
| Mixed normal/atomic flow | 32 | Splittable text, two-cell atomic rows, unbreakable columns, interspersed explicit page breaks and page height |
| Automatic fallback line metrics | 16 | Alternating Latin/Chinese source, font sizes, actual per-font natural line heights and physical page heights |
| Widows/orphans | 18 | All 1..3 constraints, two physical capacities, multi-page content |
| Soft wrapping and hard breaks | 24 | Width/height, words/ffi/kerning, Chinese punctuation, multi-glyph combining clusters, CRLF and decorated wrappers |

Randomized inputs use the fixed seed `0x5EED2026` (with distinct fixed xor values
for the mixed-flow and soft-wrap matrices). Test failure messages identify the
case index and family so a failure can be reproduced without guessing the seed.
Only repository Roboto and the licensed static CJK fixture are used. No system
font, current time, network resource or random global state affects generation.

## Invariants

- Every original Text node is observed in logical document order.
- Original UTF-16 `[start,end)` line ranges cover the source exactly once,
  without skipped/overlapping ranges. Line text equals the corresponding source
  substring with only its terminal hard-break delimiter excluded.
- Logical boxes and their children stay inside the page body and their parent
  content boxes. Finite, nonnegative sizes and final shaped line widths are
  checked. These are logical line bounds, not glyph-ink bounds: explicitly small
  lineHeight can legitimately be smaller than a font's ascent plus descent.
- Split fragments retain top decorations only on the first fragment and bottom
  decorations only on the last, including fractional borders.
- A subset of inputs repeats layout and compares canonical observable geometry,
  source ranges, font identity, metrics and glyph data. Mutable object identities
  and PDF byte ordering are deliberately not used as determinism oracles.
- Ten generated inputs also run through the public PdfRenderer, reload the PDF
  with PDFBox, verify page count, embedded fonts and full source text in order.
  Whitespace is compacted only for this reader-level check because readers insert
  layout-dependent whitespace; the independent source-range checks remain exact.
- The stress case uses 2,000 unique hard lines and verifies 100 physical pages
  with no source loss. A generous non-preemptive 30-second budget catches a
  performance regression without interrupting an active native call.
- The 258-level nesting case and a deliberately insufficient page limit must
  throw the corresponding LayoutException rather than return partial documents.

## Run

```sh
export JAVA_HOME=/path/to/jdk22-or-newer
export PATH="$JAVA_HOME/bin:$PATH"
./gradlew :renderer-java:test --tests 'cn.lihongjie.pdf.acceptance.PaginationPropertyTest'
```

Local verification on Linux x86_64 / JDK25, target release22: **8 tests passed,
0 failures, 0 errors, 0 skipped**, test time approximately 4.8 seconds. No
production pagination failure was observed in this fixed matrix. Passing it is
not exhaustive property proof, does not cover unsupported scripts/styles, and
does not establish equivalence to textkit's paragraph-wide optimal line breaks.

# React PDF → Java document acceptance

This harness executes the same JSON documents through the pinned original
`@react-pdf/renderer@4.9.2` / React `18.3.1` and the public Java `PdfRenderer` API.
It compares page count, page sizes, node geometry and line text. The original
baseline is the **published npm build**, not a build of this checkout. Lockfiles
use the public npm registry and retain integrity hashes.

```sh
export JAVA_HOME=/path/to/jdk22-or-newer
bash java-renderer/scripts/verify-parity.sh
```

The script runs the original renderer, Java tests, both fixture runners, and the
comparison. Output PDFs/JSON are generated in `output/{reference,java}`.
`baseline/react-pdf-4.9.2/` contains the real original snapshots for review; the
verification command regenerates the npm reference rather than treating
handwritten expected coordinates as the original implementation.

| Fixture | Capability |
|---|---|
| 01-page-sizes | Explicit physical page dimensions and multiple pages |
| 02-column-boxes | Nested boxes, margins, padding, borders |
| 03-row-boxes | Yoga row, gap, alignment and space-between |
| 04-block-pagination | Atomic blocks move intact to the next page |
| 05-explicit-break | Explicit node-before page break |
| 06-text-lines | Latin line metrics and hard newlines |
| 07-text-wrap | Actual word wrapping with measured Roboto glyphs |
| 08-text-pagination | A text node splits across three pages |
| 09-ligatures | Shaping of office/affinity and kerning |
| 10-image | PNG image and following normal flow |
| 11-cjk-pagination | Static CJK font, six glyphs per line, two pages |
| 12-nested-split | Split text inside a padded, bordered container |

Geometry tolerance is `0.05` points; strings, node identities/order and collection
lengths must match exactly. Extra fields, missing fixture files/pages/nodes,
non-finite numbers, altered text, an empty run or invalid tolerance all fail.
The comparator has separate failure-mode tests. This is not a PDF binary match
or a complete pixel comparison.

Current result: **47 fixture pairs: 43 matches / 4 documented differences**.
The original 12 cases are retained. The additional matrix covers cases13–29
([layout](LAYOUT-CASES.md)) and30–47 ([text/images](TEXT-CASES.md)).
Known cases07,21,40,45 remain unchanged and pin BOTH original and Java snapshots
in `known-differences.json`: optimal linebreaks, an original extra blank page,
long-word hyphenation, and original zero-height continuation markers. No fields
or strings are ignored. Default comparison without that manifest still fails.

Independent Poppler word extraction/bounds cover **20 documents: 19 matches /
1 paired source-fidelity difference**. Case37 keeps Java's original combining
mark while the original PDF extraction omits it; `pdf-known-differences.json`
pins both complete reader outputs. No Unicode normalization hides the difference.
Cases are selected by `pdf-bounds-cases.json`; the script checks every selected
page and word, and uses the existing0.05pt geometry limit.

The verification emits machine-readable `output/compatibility-report.json` and
`output/pdf-bounds-report.json`. These separate matched, documented and failed
cases. Each runner invalidates the case's prior PDF/JSON before running it and
attempts later cases after a failure, returning nonzero overall. Original font
registrations are isolated per fixture, with the original built-ins restored.
The comparator/reference failure-mode suite now has7 tests.

## Representation and scope

- Fixture numeric dimensions use points. React PDF `lineHeight` is a multiplier;
  the Java adapter converts it to the typed Java API's absolute points.
- Original textkit line strings can contain hard newline delimiters. The Java
  paragraph contract excludes those delimiters while keeping them in its source
  ranges. The original snapshot removes **only one terminal CR/LF delimiter (including a lone CR)**.
  Spaces, punctuation and all other source characters are preserved.
- The Java paragraph engine uses greedy ICU opportunities with final-line
  HarfBuzz shaping. It does not claim textkit's paragraph-wide optimal breaks or
  hyphenation. These fixtures are chosen to exercise shared behavior; new cases
  that differ must be recorded and resolved rather than hidden by trimming text
  or relaxing geometry tolerance.
- Current public upper layer supports the verified LTR Latin/CJK path. RTL,
  complex-script paragraphs, rich text, SVG and advanced pagination remain outside
  the initial document contract. The strict fixture adapter rejects unsupported
  properties instead of silently ignoring them.

## End-to-end tests

`cn.lihongjie.pdf.acceptance.RendererAcceptanceTest` exercises the public Java API:

- Chinese text spans two pages; embedded subset fonts are present, extracted text
  equals the full source, and rasterization contains visible glyphs.
- Wrapping, three-page text and nested splitting lose/duplicate no letters.
- Registered fallback selects two fonts for Chinese/English and preserves text,
  including ligatures, across repeated rendering.
- PNG output contains an image XObject; caller-owned output streams remain open.
- Missing Chinese glyphs fail before any PDF bytes are written.

The CJK fixture is a small Apache-2.0 test-only subset with retained attribution,
source/output hashes and a reproducible generator; see [`fonts/NOTICE.md`](fonts/NOTICE.md).
The test never depends on a system CJK font. Fixtures use the repository's existing
Roboto and PNG assets without adding runtime network resource loading.

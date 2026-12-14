# PDF glyph output

`DrawingPdfWriter` is the multi-page backend used by the Java renderer. Its
`DrawingDocument` input contains final point coordinates, opaque boxes/borders,
PNG/JPEG images, and actual shaped glyph IDs with source-cluster strings. It
subsets each used static TrueType font once per document, applies explicit GID
remapping, and adds only the fonts used by each page to its resources.

LTR multi-glyph source clusters preserve the complete logical source on one
glyph. Their auxiliary marks are rendered from the actual subset outlines,
avoiding empty ToUnicode mappings that readers extract as NUL. The public
renderer tests this path as well as CJK pagination, mixed-font fallback,
ligatures, and concurrent independent rendering. PDFBox and Poppler both verify
the tested output; the document harness compares text bounds against React PDF.

Input coordinates use a top-left page origin. `DrawingPdfWriter` converts them to
PDF's bottom-left coordinates. All drawing data is immutable and copied at its
byte-array boundaries. Output is materialized in memory, not streamed pagewise.

Remaining gates: RTL logical extraction, complex scripts, CFF/variable/color
fonts, broad supplementary-plane coverage, and advanced PDF features. Supported
frontend scope is in [java-renderer](../../java-renderer/README.md).

## Earlier isolated probe

`GlyphPdfWriter` remains an isolated PDFBox 3.0.8 capability prototype. It accepts explicit TrueType
glyph IDs, source-cluster strings, advances and offsets. It builds a Type0 font,
CID-to-GID mapping, and ToUnicode mapping; it never re-shapes the source string
through `showText`.

Acceptance tests shape Roboto ligatures with the separate HarfBuzz capability,
verify that the actual PDF glyph IDs match, extract the original text, and
rasterize the PDF to ensure visible glyph output. A second test verifies explicit
glyph positioning. The generated artifact is `build/shaped-ligatures.pdf`.

Current acceptance scope: horizontal LTR runs with one glyph per source cluster,
including multi-character ligatures. Input can be a full font or a glyph-only
subset with remapped GIDs. A cross-module test shapes `ffi`, subsets the actual
ligature GID, applies the old-to-new mapping, then verifies extraction and visible
rendering. Font embedding permissions are checked. Empty cluster mappings are
explicitly rejected.

**Probe-only limitations:** arbitrary multi-glyph clusters, bidirectional logical text
extraction, supplementary-plane and complex-script mapping, broad shaped-font
subset coverage, CFF/variable/color fonts, multi-line output, and independent visual
comparison. These are not verified by the initial tests. Passing these tests does
not make this a production PDF rendering backend or complete fontkit replacement.

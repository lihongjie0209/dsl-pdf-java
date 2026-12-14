# Extended layout compatibility matrix

After production fixes: **16/17 layout cases match**; case21 preserves the explicit blank-page difference. Case25 is now matched by official Yoga fragment reflow, validated again by the generated-property suite.

Fixtures 13–29 exercise the existing typed Java API without enabling unsupported
properties. They preserve the original document inputs and actual snapshots
produced by the pinned published `@react-pdf/renderer@4.9.2` package. Fonts use the
same SHA-256-pinned Roboto file as the initial suite.

## First discovery run

Against Java commit `aa8897ce`, **15 of 17 cases match** at the suite's existing
0.05pt geometry tolerance; two cases expose differences below. All 17 original
renders and all 17 Java renders completed successfully. Each process was bounded
by a 30-second timeout. No comparator tolerance, field filtering, or known-
difference manifest was changed by this matrix addition.

| Fixture | Capability and complexity | Initial result |
|---|---|---|
| 13-deep-mixed-flex | Nested row/column, measured text, stretched side panel, grow, borders and gaps | Match |
| 14-row-weighted-grow | Zero-basis grow allocation weighted 1:2:3 | Match |
| 15-row-shrink-minmax | Weighted shrink with min/max constraints and cross-axis alignment | Match |
| 16-column-space-between | Fixed-height column with three distinct children, padding, border and end alignment | Match |
| 17-asymmetric-boxes | Independent edge margins/paddings, min/max sizes and a third nesting level | Match |
| 18-atomic-table-rows | Eighteen two-column text rows across four pages | Match |
| 19-exact-fit-nested-atomic | Nested atomic container plus trailing node exactly fills the usable page | Match |
| 20-double-nested-split | Twenty text lines inside two padded/bordered containers, spanning three pages | Match |
| 21-break-at-full-page | Explicit break immediately after an exactly full page | Difference: original emits an additional blank page |
| 22-custom-orphans-widows | Nine lines with custom orphan/widow values of three | Match |
| 23-widows-rebalance | Seven lines require rebalancing from five/two to four/three | Match |
| 24-decoration-only-continuation | Bottom padding spills into a content-free continuation fragment | Match |
| 25-last-child-bottom-margin | Last child's margin overflows its containing column | Difference: original shrinks child height |
| 26-mixed-input-page-sizes | Three explicit input pages with differing sizes, text and row layout | Match |
| 27-row-center-end | Centered main axis, end cross-axis, gaps and child margins | Match |
| 28-flex-basis-constrained-grow | Grow allocation with nonzero bases and min/max clamps | Match |
| 29-mixed-paginated-report | Heading, explicit multiline introduction and eight atomic detail rows across pages | Match |

## Differences retained for resolution

`21-break-at-full-page`: a 180×120pt page with 10pt padding contains an atomic
100pt block, followed by a 20pt block with `break=true`. The original emits three
pages: the full block, an empty page, then the second block. Java emits two pages
with no empty page. The baseline preserves the empty original page; this is not
reported as a shared-behavior match.

`25-last-child-bottom-margin`: a 200×100pt page with 10pt padding contains an
outer column whose only child has height60pt and marginBottom30pt. Both outputs
contain two pages, but original Yoga/pagination resolves the first child's height
to50pt while Java's initially unbounded page-flow measurement retains60pt.
Everything else in these snapshots matches. This is a geometry difference, not a
text-normalization issue.

The parent integration owns production fixes and any explicit difference
classification. These discovery observations are retained even if a subsequent
fix closes a gap; the current integrated suite result is authoritative.

## Reproduction

Run `bash java-renderer/scripts/verify-parity.sh` from the repository root with
JDK22+ selected. It regenerates original references, executes the public Java
renderer, and compares fixture outputs. Snapshot files under
`baseline/react-pdf-4.9.2/` are actual original outputs for review, not hand-written
geometry expectations. Freshly generated PDF and JSON artifacts stay in `output/`.

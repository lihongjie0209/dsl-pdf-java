# Extended text/image compatibility matrix

After integration fixes: **16/18 text/image layout cases match**. Cases40 and45 are explicitly paired differences. Independent Poppler coverage additionally records PDF37 source-fidelity differences without normalization.

Cases 30–47 are real executions of the pinned published React PDF 4.9.2 build
against the exact same fixture fonts and source documents used by Java. Font
hashes remain mandatory. No cases were dropped because they exposed a mismatch.

| Cases | Coverage |
|---|---|
| 30–31 | Natural font metrics, inherited font sizes, explicit inherited line height |
| 32 | Actual regular/bold/italic/bold-italic font faces |
| 33–34 | Center/right hard lines; kerning and ligatures in a flex row |
| 35–37 | Mixed CJK/Latin, CJK punctuation, multi-glyph and canonically composable combining sequences |
| 38–40 | Leading/trailing/repeated spaces, CRLF/empty/terminal paragraphs, emergency long identifiers |
| 41–43 | Transparent PNG, natural JPEG ratio, images and text moving between pages |
| 44–45 | Different font faces per input page, forty short paragraphs over six pages |
| 46–47 | Min/max constrained text, multi-section bilingual report with images and explicit pages |

Initial discovery run before fixes: 6 exact shared-layout matches, 11 differences,
1 Java missing-glyph error. Most height differences revealed the test adapter's
explicit-line-height conversion semantics: original style resolution uses the
local font size or default 18 before text inheritance, whereas the adapter used
the inherited 12. Other discovered boundaries are terminal empty paragraphs,
long-word line breaking and page-edge placement of a final paragraph.

The parent integration owns production/adapter fixes and records the final
comparison result. These snapshots are original outputs, not hand-authored
expected positions or Java-generated coordinates. New mismatches must not be
silenced by changing font/line text or a wider tolerance.

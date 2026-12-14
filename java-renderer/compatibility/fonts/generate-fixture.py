#!/usr/bin/env python3
"""Regenerate the test-only static CJK TTF; requires fonttools==4.55.3."""
from pathlib import Path
import hashlib
import sys
import fontTools
from fontTools import subset
from fontTools.ttLib import TTFont

if fontTools.__version__ != "4.55.3":
    raise SystemExit("Use fonttools==4.55.3 for reproducible fixture generation")
directory = Path(__file__).resolve().parent
source = Path(sys.argv[1] if len(sys.argv) > 1 else "/usr/share/fonts/truetype/wqy/wqy-microhei.ttc")
expected = "2420e8078af796b19a3f6ef13de527a1a91c1e7171eea115926c614ced1009b3"
if hashlib.sha256(source.read_bytes()).hexdigest() != expected:
    raise SystemExit("Source font SHA-256 differs from pinned WQY Micro Hei 0.2.0-beta")
font = TTFont(source, fontNumber=0, recalcTimestamp=False)
options = subset.Options()
options.name_IDs = ["*"]
options.name_languages = ["*"]
options.name_legacy = True
options.notdef_outline = True
options.recommended_glyphs = True
options.glyph_names = True
subsetter = subset.Subsetter(options=options)
subsetter.populate(text=(directory / "cjk-corpus.txt").read_text())
subsetter.subset(font)
# This is a modified test fixture, not the original family or a full CJK font.
for record in font["name"].names:
    value = {1: "React PDF Test CJK", 2: "Regular", 4: "React PDF Test CJK Regular", 6: "ReactPdfTestCJK-Regular"}.get(record.nameID)
    if value is not None:
        record.string = value.encode(record.getEncoding(), errors="strict")
font["head"].created = 2082844800  # 1970-01-01 in the sfnt epoch.
font["head"].modified = 2082844800
output = directory / "ReactPdfTestCJK-Regular.ttf"
font.save(output, reorderTables=True)
print(hashlib.sha256(output.read_bytes()).hexdigest(), output.name)

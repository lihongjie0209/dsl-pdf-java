package cn.lihongjie.pdf.infra.shaping;

/** A shaped glyph. Positions are signed font units; cluster is a UTF-16 code-unit index. */
public record Glyph(int glyphId, int cluster, int xAdvance, int yAdvance, int xOffset, int yOffset) {}

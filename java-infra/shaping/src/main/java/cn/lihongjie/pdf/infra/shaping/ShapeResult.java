package cn.lihongjie.pdf.infra.shaping;

import java.util.List;
import java.util.Objects;

/** Immutable output; glyph order is the native visual order for the selected direction. */
public record ShapeResult(String engineVersion, int unitsPerEm, List<Glyph> glyphs) {
    public ShapeResult {
        Objects.requireNonNull(engineVersion);
        if (unitsPerEm <= 0) throw new IllegalArgumentException("Invalid unitsPerEm");
        glyphs = List.copyOf(glyphs);
    }
}

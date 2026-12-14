package cn.lihongjie.pdf.infra.font;
import java.io.IOException;
import java.util.Set;
/** Low-level font capabilities only. No shaping, kerning, fallback, line breaking or PDF output. */
public interface FontFace extends AutoCloseable {
 String familyName() throws IOException;
 String postScriptName() throws IOException;
 int unitsPerEm() throws IOException;
 int glyphCount() throws IOException;
 int ascent() throws IOException;
 int descent() throws IOException;
 int lineGap() throws IOException;
 FontBounds boundingBox() throws IOException;
 /** Unicode scalar to original glyph ID, or zero when absent. */
 int glyphId(int unicodeScalar) throws IOException;
 default boolean hasGlyph(int unicodeScalar) throws IOException {return glyphId(unicodeScalar)!=0;}
 /** Horizontal advance in font design units, addressed by glyph ID rather than character. */
 int advanceWidth(int glyphId) throws IOException;
 /** BMP Unicode subset retaining a cmap for the selected scalars. Missing characters are rejected. */
 FontSubset subset(Set<Integer> unicodeScalars) throws IOException;
 /** Arbitrary glyph subset for shaping output; result may intentionally omit a Unicode cmap. */
 FontSubset subsetGlyphs(Set<Integer> originalGlyphIds) throws IOException;
 @Override void close() throws IOException;
}

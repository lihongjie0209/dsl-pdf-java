package cn.lihongjie.pdf.infra.paragraph;
import java.util.*;
import cn.lihongjie.pdf.infra.fontregistry.FontProgram;
import cn.lihongjie.pdf.infra.shaping.Glyph;
/** start/end are absolute paragraph UTF-16 offsets; glyph clusters are relative to text. */
public record GlyphRun(FontProgram font,float fontSize,String text,int start,int end,List<Glyph> glyphs){
    public GlyphRun{Objects.requireNonNull(font);Objects.requireNonNull(text);glyphs=List.copyOf(glyphs);}
    public float width(){return (float)(glyphs.stream().mapToLong(Glyph::xAdvance).sum()*(double)fontSize/font.unitsPerEm());}
}

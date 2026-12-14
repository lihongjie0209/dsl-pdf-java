package cn.lihongjie.pdf.infra.paragraph;
import java.util.*;
/** text excludes hard line terminators, while [start,end) includes them. Descent is positive. */
public record ParagraphLine(String text,int start,int end,float width,float ascent,float descent,float height,List<GlyphRun> runs){
    public ParagraphLine{Objects.requireNonNull(text);runs=List.copyOf(runs);}
    /** React PDF renderLine places the baseline at line.top + ascent. */
    public float baseline(){return ascent;}
}

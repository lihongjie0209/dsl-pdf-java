package cn.lihongjie.pdf.layout;
import java.util.List;
import cn.lihongjie.pdf.model.*;
import cn.lihongjie.pdf.infra.paragraph.ParagraphLine;
/** Absolute page-relative top-left coordinates; split fragments carry their physical edge decoration. */
public record LayoutBox(Node source,Style style,float x,float y,float width,float height,Insets padding,Insets borders,List<LayoutBox> children,List<ParagraphLine> lines,float lineHeight) {
    public LayoutBox { children=List.copyOf(children);lines=List.copyOf(lines); }
    public float contentWidth() { return Math.max(0,width-padding.horizontal()-borders.horizontal()); }
    public float contentHeight() { return Math.max(0,height-padding.vertical()-borders.vertical()); }
}

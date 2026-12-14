package cn.lihongjie.pdf.layout;
import java.util.List;
import cn.lihongjie.pdf.model.Style;
public record LayoutPage(float width,float height,Style style,List<LayoutBox> children) {
    public LayoutPage { children=List.copyOf(children); }
    public LayoutPage(float width,float height,List<LayoutBox> children) { this(width,height,Style.DEFAULT,children); }
}

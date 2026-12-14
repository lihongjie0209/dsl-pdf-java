package cn.lihongjie.pdf.model;
import java.util.List;
import java.util.Objects;
public record View(String id,Style style,List<Node> children,boolean wrap,boolean breakBefore) implements Node {
    public View { Objects.requireNonNull(style); children=List.copyOf(children); }
    public static View of(Node... children) { return new View(null,Style.DEFAULT,List.of(children),true,false); }
    public View withStyle(Style value) { return new View(id,value,children,wrap,breakBefore); }
    public View withId(String value) { return new View(value,style,children,wrap,breakBefore); }
    public View withWrap(boolean value) { return new View(id,style,children,value,breakBefore); }
    public View withBreakBefore(boolean value) { return new View(id,style,children,wrap,value); }
}

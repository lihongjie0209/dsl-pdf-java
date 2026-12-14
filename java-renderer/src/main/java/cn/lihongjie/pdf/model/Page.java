package cn.lihongjie.pdf.model;
import java.util.List;
import java.util.Objects;
public record Page(float width,float height,Style style,List<Node> children) {
    public Page {
        if(!Float.isFinite(width)||!Float.isFinite(height)||width<=0||height<=0)throw new IllegalArgumentException("Page dimensions must be finite and positive");
        Objects.requireNonNull(style); children=List.copyOf(children);
    }
    public static Page of(float width,float height,Node... children) { return new Page(width,height,Style.DEFAULT,List.of(children)); }
    public static Page a4(Node... children) { return of(595.28f,841.89f,children); }
    public Page withStyle(Style value) { return new Page(width,height,value,children); }
}

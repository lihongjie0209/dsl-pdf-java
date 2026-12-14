package cn.lihongjie.pdf.layout;
import java.util.List;
public record LayoutDocument(List<LayoutPage> pages) {
    public LayoutDocument { pages=List.copyOf(pages); }
}

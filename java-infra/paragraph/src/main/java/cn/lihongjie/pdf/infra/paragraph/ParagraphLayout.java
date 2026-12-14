package cn.lihongjie.pdf.infra.paragraph;
import java.util.List;
public record ParagraphLayout(List<ParagraphLine> lines,float width,float height,float lineHeight){
    public ParagraphLayout{lines=List.copyOf(lines);}
}

package cn.lihongjie.pdf.model;
import java.util.List;
public record Document(List<Page> pages,String title,String author) {
    public Document { pages=List.copyOf(pages); if(pages.isEmpty())throw new IllegalArgumentException("Document needs at least one page"); }
    public Document(List<Page> pages) { this(pages,null,null); }
    public static Document of(Page... pages) { return new Document(List.of(pages)); }
    public Document withTitle(String value) { return new Document(pages,value,author); }
    public Document withAuthor(String value) { return new Document(pages,title,value); }
}

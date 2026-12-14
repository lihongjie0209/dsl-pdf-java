package cn.lihongjie.pdf;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import cn.lihongjie.pdf.infra.fontregistry.FontRegistry;
import cn.lihongjie.pdf.infra.pdf.DrawingDocument;
import cn.lihongjie.pdf.infra.pdf.DrawingPdfWriter;
import cn.lihongjie.pdf.layout.*;
import cn.lihongjie.pdf.model.*;

/** Java document entry point, using official Yoga and the same shaped glyphs for measure and output. */
public final class PdfRenderer {
    private final FontRegistry fonts;

    public PdfRenderer(FontRegistry fonts) { this.fonts=Objects.requireNonNull(fonts); }

    public LayoutDocument layout(Document document) throws IOException {
        return new LayoutEngine(fonts).layout(Objects.requireNonNull(document));
    }

    public byte[] render(Document document) throws IOException {
        LayoutDocument layout=layout(document);
        var pages=new ArrayList<DrawingDocument.Page>();
        var embedded=new HashMap<String,DrawingDocument.Font>();
        for(var page:layout.pages()) {
            var operations=new ArrayList<DrawingDocument.Operation>();
            Style style=page.style();
            if(style.borderWidth()>0) operations.add(new DrawingDocument.Box(0,0,page.width(),page.height(),null,
                DrawingDocument.Edges.all(style.borderWidth()),style.borderColor()));
            for(var box:page.children()) draw(box,operations,embedded);
            pages.add(new DrawingDocument.Page(page.width(),page.height(),style.backgroundColor(),operations));
        }
        return new DrawingPdfWriter().write(new DrawingDocument(document.title(),document.author(),pages));
    }

    /** Validates and generates the PDF before opening the destination file. */
    public void render(Document document,Path destination) throws IOException {
        Objects.requireNonNull(destination);byte[] bytes=render(document);Files.write(destination,bytes);
    }

    /** Leaves the caller's stream open. This initial implementation materializes the complete PDF. */
    public void render(Document document,OutputStream output) throws IOException {
        Objects.requireNonNull(output);output.write(render(document));
    }

    /** Match textkit adjustOverflow: boundary spaces remain in source but do not indent alignment. */
    private static float alignmentOffset(cn.lihongjie.pdf.infra.paragraph.ParagraphLine line,float width,TextAlign align) {
        double leading=0,trailing=0;boolean atStart=true;
        for(var run:line.runs()) {
            var boundaries=new TreeSet<Integer>();run.glyphs().forEach(g->boundaries.add(g.cluster()));boundaries.add(run.text().length());
            double scale=(double)run.fontSize()/run.font().unitsPerEm();
            for(var glyph:run.glyphs()) {
                Integer end=boundaries.higher(glyph.cluster());
                String source=end==null?"":run.text().substring(glyph.cluster(),end);
                boolean whitespace=!source.isEmpty()&&source.codePoints().allMatch(cp->Character.isWhitespace(cp)||Character.isSpaceChar(cp)||cp==0xfeff);
                double advance=glyph.xAdvance()*scale;
                if(whitespace){if(atStart)leading+=advance;trailing+=advance;}else{atStart=false;trailing=0;}
            }
        }
        double remaining=Math.max(0,width+leading+trailing-line.width());
        double factor=switch(align){case CENTER->.5;case RIGHT->1;default->0;};
        return (float)(-leading+remaining*factor);
    }

    private static void draw(LayoutBox box,List<DrawingDocument.Operation> operations,Map<String,DrawingDocument.Font> fonts) {
        Style style=box.style();var e=box.borders();
        operations.add(new DrawingDocument.Box(box.x(),box.y(),box.width(),box.height(),style.backgroundColor(),
            new DrawingDocument.Edges(e.top(),e.right(),e.bottom(),e.left()),style.borderColor()));
        float x=box.x()+box.padding().left()+e.left();
        float top=box.y()+box.padding().top()+e.top();
        if(box.source() instanceof Text) {
            for(var line:box.lines()) {
                float offset=alignmentOffset(line,box.contentWidth(),style.textAlign());
                double cursor=x+offset;
                float baseline=top+line.ascent();
                for(var run:line.runs()) {
                    var font=fonts.computeIfAbsent(run.font().id(),ignored->new DrawingDocument.Font(run.font().id(),run.font().data()));
                    var boundaries=new TreeSet<Integer>();
                    run.glyphs().forEach(g->boundaries.add(g.cluster()));boundaries.add(run.text().length());
                    var seen=new HashSet<Integer>();var glyphs=new ArrayList<DrawingDocument.Glyph>();
                    double scale=(double)run.fontSize()/run.font().unitsPerEm();
                    for(var glyph:run.glyphs()) {
                        if(glyph.yAdvance()!=0) throw new IllegalArgumentException("Vertical shaping is not supported by this renderer");
                        Integer end=boundaries.higher(glyph.cluster());
                        if(end==null || glyph.cluster()<0) throw new IllegalArgumentException("Invalid shaping source cluster");
                        String unicode=seen.add(glyph.cluster())?run.text().substring(glyph.cluster(),end):"";
                        glyphs.add(new DrawingDocument.Glyph(glyph.glyphId(),unicode,(float)(cursor+glyph.xOffset()*scale),(float)(baseline-glyph.yOffset()*scale)));
                        cursor+=glyph.xAdvance()*scale;
                    }
                    operations.add(new DrawingDocument.Text(font,run.fontSize(),style.color(),glyphs));
                }
                top+=line.height();
            }
        } else if(box.source() instanceof Image image) {
            operations.add(new DrawingDocument.Image(x,top,box.contentWidth(),box.contentHeight(),image.data()));
        }
        for(var child:box.children()) draw(child,operations,fonts);
    }
}

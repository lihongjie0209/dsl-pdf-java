package cn.lihongjie.pdf.infra.pdf;

import static org.junit.jupiter.api.Assertions.*;
import java.awt.Color;
import java.nio.file.*;
import java.util.*;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import cn.lihongjie.pdf.infra.shaping.HarfBuzzShaper;

class DrawingPdfWriterTest {
    private static Path root() {
        for(Path p=Path.of("").toAbsolutePath();p!=null;p=p.getParent()) if(Files.isRegularFile(p.resolve("settings.gradle.kts")))return p;
        throw new IllegalStateException("Repository fixtures unavailable");
    }
    private static DrawingDocument.Text shape(String text,byte[] fontData,float x,float baseline) {
        try(var shaper=new HarfBuzzShaper(fontData)) {
            var result=shaper.shape(text);var glyphs=new ArrayList<DrawingDocument.Glyph>();var starts=new TreeSet<Integer>();
            result.glyphs().forEach(g->starts.add(g.cluster()));starts.add(text.length());var seen=new HashSet<Integer>();
            float scale=18f/result.unitsPerEm();long advance=0;
            for(var g:result.glyphs()) {
                String unicode=seen.add(g.cluster())?text.substring(g.cluster(),starts.higher(g.cluster())):"";
                glyphs.add(new DrawingDocument.Glyph(g.glyphId(),unicode,x+(advance+g.xOffset())*scale,baseline-g.yOffset()*scale));
                advance+=g.xAdvance();
            }
            return new DrawingDocument.Text(new DrawingDocument.Font("font",fontData),18,Color.BLACK,glyphs);
        }
    }
    @Test void multiPageCjkFontSubsetIsSearchableAndVisible() throws Exception {
        byte[] font=Files.readAllBytes(root().resolve("java-renderer/compatibility/fonts/ReactPdfTestCJK-Regular.ttf"));
        var first=shape("中文排版测试 Java office",font,20,40);
        var second=shape("采购合同第2页结束",font,20,40);
        var box=new DrawingDocument.Box(10,10,250,60,new Color(240,245,250),DrawingDocument.Edges.all(1),Color.BLUE);
        var doc=new DrawingDocument("中文测试","Java",List.of(
            new DrawingDocument.Page(300,200,Color.WHITE,List.of(box,first)),
            new DrawingDocument.Page(300,200,Color.WHITE,List.of(second))));
        byte[] result=new DrawingPdfWriter().write(doc);
        try(var pdf=Loader.loadPDF(result)) {
            assertEquals(2,pdf.getNumberOfPages());
            String text=new PDFTextStripper().getText(pdf);
            assertTrue(text.contains("中文排版测试 Java office"),text);assertTrue(text.contains("采购合同第2页结束"),text);
            assertEquals("中文测试",pdf.getDocumentInformation().getTitle());
            var image=new PDFRenderer(pdf).renderImageWithDPI(0,72);int ink=0;
            for(int y=20;y<50;y++)for(int x=20;x<260;x++)if((image.getRGB(x,y)&0xffffff)<0x808080)ink++;
            assertTrue(ink>100);
        }
        Files.createDirectories(Path.of("build"));Files.write(Path.of("build/positioned-cjk.pdf"),result);
    }
    @Test void multiGlyphClusterExtractsItsSourceOnlyOnce() throws Exception {
        byte[] font=Files.readAllBytes(root().resolve("fixtures/fonts/Roboto-Regular.ttf"));
        String text="x\u0301\u0323";
        var run=shape(text,font,20,40);
        assertTrue(run.glyphs().size()>1,"Must exercise multiple glyphs in a single source cluster");
        assertTrue(run.glyphs().stream().anyMatch(g->g.unicode().isEmpty()));
        var doc=new DrawingDocument(null,null,List.of(new DrawingDocument.Page(200,100,null,List.of(run))));
        byte[] result=new DrawingPdfWriter().write(doc);
        try(var pdf=Loader.loadPDF(result)) {assertEquals(text,new PDFTextStripper().getText(pdf).strip());}
        Files.createDirectories(Path.of("build"));Files.write(Path.of("build/multiple-glyph-cluster.pdf"),result);
    }
    @Test void fontIdentityConflictsFailInsteadOfDrawingWithWrongFont() throws Exception {
        byte[] roboto=Files.readAllBytes(root().resolve("fixtures/fonts/Roboto-Regular.ttf"));
        byte[] cjk=Files.readAllBytes(root().resolve("java-renderer/compatibility/fonts/ReactPdfTestCJK-Regular.ttf"));
        var doc=new DrawingDocument(null,null,List.of(new DrawingDocument.Page(200,100,null,List.of(shape("A",roboto,20,20),shape("中",cjk,20,40)))));
        assertThrows(IllegalArgumentException.class,()->new DrawingPdfWriter().write(doc));
    }
}

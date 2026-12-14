package cn.lihongjie.pdf.infra.paragraph;

import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import cn.lihongjie.pdf.infra.fontregistry.*;

class ParagraphEngineTest {
    static Path repository(){for(Path p=Path.of("").toAbsolutePath();p!=null;p=p.getParent())if(Files.isRegularFile(p.resolve("fixtures/fonts/Roboto-Regular.ttf")))return p;throw new IllegalStateException("Repository fixtures unavailable");}
    static FontRegistry fonts() throws Exception {
        Path root=repository();
        return FontRegistry.builder().register("Roboto",root.resolve("fixtures/fonts/Roboto-Regular.ttf"))
            .register("CJK",root.resolve("java-renderer/compatibility/fonts/ReactPdfTestCJK-Regular.ttf")).fallback("CJK").build();
    }
    private ParagraphEngine engine() throws Exception{return new ParagraphEngine(fonts());}
    private final ParagraphStyle style=new ParagraphStyle("Roboto",12,14.4f,400,false,"en",TextAlign.LEFT);

    @Test void wrappingUsesActualShapedWidthsAndPreservesSource() throws Exception {
        String text="office affinity office affinity office";
        var layout=engine().layout(text,style,70);
        assertTrue(layout.lines().size()>1);
        assertEquals(text,layout.lines().stream().map(ParagraphLine::text).reduce("",String::concat));
        assertEquals(text.length(),layout.lines().getLast().end());
        assertEquals(layout.lines().size()*style.lineHeight(),layout.height(),0.001);
        for(var line:layout.lines()){
            assertTrue(line.width()<=70.0001);
            assertEquals(line.width(),line.runs().stream().mapToDouble(GlyphRun::width).sum(),0.001);
        }
    }
    @Test void finalLinesReshapeLigaturesInsteadOfSlicingGlyphArrays() throws Exception {
        var engine=engine();
        var whole=engine.layout("ffi",style,100);
        assertEquals(1,whole.lines().getFirst().runs().getFirst().glyphs().size());
        var split=engine.layout("ffiffi",style,8);
        assertEquals("ffiffi",split.lines().stream().map(ParagraphLine::text).reduce("",String::concat));
        assertTrue(split.lines().size()>2);
        for(var line:split.lines())assertTrue(line.width()<=8.0001);
    }
    @Test void hardBreakRangesAndBlankLinesAreUnambiguous() throws Exception {
        var layout=engine().layout("A\r\n\nB\n",style,100);
        assertEquals(List.of("A","","B"),layout.lines().stream().map(ParagraphLine::text).toList());
        assertEquals(List.of(0,3,4),layout.lines().stream().map(ParagraphLine::start).toList());
        assertEquals(List.of(3,4,6),layout.lines().stream().map(ParagraphLine::end).toList());
        assertTrue(engine().layout("",style,100).lines().isEmpty());
    }
    @Test void fallbackCjkWrapsWithoutDroppingOrRepeatingCharacters() throws Exception {
        String text="中文排版测试采购合同订单编号中英混排用于验证复制搜索。";
        var layout=engine().layout(text,style,60);
        assertTrue(layout.lines().size()>2);
        assertEquals(text,layout.lines().stream().map(ParagraphLine::text).reduce("",String::concat));
        for(var line:layout.lines()){
            assertTrue(line.width()<=60.0001);
            assertTrue(line.runs().stream().allMatch(run->run.font().family().equals("CJK")));
        }
        var mixed=engine().layout("Java中文PDF",style,200);
        assertEquals(List.of("Roboto","CJK","Roboto"),mixed.lines().getFirst().runs().stream().map(run->run.font().family()).toList());
    }
    @Test void emergencyBreaksNeverSplitCombiningGrapheme() throws Exception {
        var layout=engine().layout("e\u0301e\u0301e\u0301e\u0301",style,10);
        for(var line:layout.lines()){
            assertEquals("e\u0301",line.text());
            assertEquals(2,line.end()-line.start());
        }
        assertThrows(IllegalArgumentException.class,()->engine().layout("中",style,0.01f));
        assertThrows(IllegalArgumentException.class,()->engine().layout("text",style,0));
    }
    @Test void explicitLineHeightControlsBaselineWithoutChangingGlyphWidths() throws Exception {
        var font=fonts().resolve("Roboto",400,false);
        var layout=engine().layout("A",new ParagraphStyle("Roboto",12,20,400,false,"en",TextAlign.CENTER),100);
        var line=layout.lines().getFirst();
        assertEquals(font.ascent()*12f/font.unitsPerEm(),line.ascent(),0.001);
        assertEquals(-font.descent()*12f/font.unitsPerEm(),line.descent(),0.001);
        assertEquals(line.ascent(),line.baseline(),0.001);
    }
    @Test void autoLineHeightUsesActualFontMetricsForEachLine() throws Exception {
        var fonts=fonts();var style=ParagraphStyle.of("Roboto",12);
        assertTrue(Float.isNaN(style.lineHeight()));
        var layout=new ParagraphEngine(fonts).layout("A\n中",style,100);
        var latin=fonts.resolve("Roboto",400,false);var cjk=fonts.resolve("CJK",400,false);
        float latinHeight=(latin.ascent()-latin.descent()+latin.lineGap())*12f/latin.unitsPerEm();
        float cjkHeight=(cjk.ascent()-cjk.descent()+cjk.lineGap())*12f/cjk.unitsPerEm();
        assertEquals(latinHeight,layout.lines().getFirst().height(),0.001);
        assertEquals(cjkHeight,layout.lines().getLast().height(),0.001);
        assertEquals(latinHeight+cjkHeight,layout.height(),0.001);
        assertEquals(Math.max(latinHeight,cjkHeight),layout.lineHeight(),0.001);
    }
    @Test void canonicallyComposableGraphemePreservesOriginalSourceAndUsesARealGlyph() throws Exception {
        String text="A\u0308";
        var line=engine().layout(text,style,100).lines().getFirst();
        assertEquals(text,line.text());assertEquals(2,line.end());
        assertTrue(line.runs().stream().flatMap(run->run.glyphs().stream()).allMatch(g->g.glyphId()!=0));
    }
    @Test void unsupportedAndMissingTextFailBeforeSilentReplacement() throws Exception {
        assertThrows(UnsupportedOperationException.class,()->engine().layout("abc אבג",style,100));
        assertThrows(UnsupportedOperationException.class,()->engine().layout("ภาษาไทย",style,100));
        assertThrows(UnsupportedOperationException.class,()->engine().layout("a\tb",style,100));
        assertThrows(MissingGlyphException.class,()->engine().layout("😀",style,100));
        assertThrows(IllegalArgumentException.class,()->engine().layout("\uD800",style,100));
    }
    @Test void immutableRegistryCanBeUsedByIndependentConcurrentLayouts() throws Exception {
        var shared=new ParagraphEngine(fonts());
        try(var executor=Executors.newFixedThreadPool(2)){
            var one=executor.submit(()->shared.layout("office中文",style,50));
            var two=executor.submit(()->shared.layout("office中文",style,50));
            assertEquals(one.get().lines().stream().map(ParagraphLine::text).toList(),two.get().lines().stream().map(ParagraphLine::text).toList());
        }
    }
}

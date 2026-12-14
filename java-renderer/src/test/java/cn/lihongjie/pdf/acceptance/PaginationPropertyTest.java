package cn.lihongjie.pdf.acceptance;

import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import cn.lihongjie.pdf.PdfRenderer;
import cn.lihongjie.pdf.infra.fontregistry.FontRegistry;
import cn.lihongjie.pdf.infra.paragraph.ParagraphLine;
import cn.lihongjie.pdf.layout.*;
import cn.lihongjie.pdf.model.*;

/** Fixed-seed generated documents, with invariants independent of pagination internals. */
class PaginationPropertyTest {
    private static final long SEED = 0x5EED_2026L;
    private static final float EPS = .011f;
    private static FontRegistry fonts;

    @BeforeAll static void registerFixtures() throws Exception {
        Path root=repository();
        fonts=FontRegistry.builder()
            .register("Roboto",root.resolve("fixtures/fonts/Roboto-Regular.ttf"))
            .register("CJK",root.resolve("java-renderer/compatibility/fonts/ReactPdfTestCJK-Regular.ttf"))
            .fallback("CJK").build();
    }

    @Test void generatedExactFitAndEpsilonBoundariesPreserveEverySourceInterval() throws Exception {
        int cases=0;
        for(int capacity:new int[]{2,3,4,7,10,20}) for(float delta:new float[]{-.02f,0,.02f})
            for(int count:new int[]{capacity,capacity+1,capacity*2+1}) {
                String id="boundary-"+cases;
                Text text=text(id,count,10).withWidows(1).withOrphans(1);
                float height=20+capacity*10+delta;
                Document input=Document.of(page(240,height,text));
                LayoutDocument layout=verify(input,id);
                int perPage=capacity-(delta<0?1:0);
                assertEquals((count+perPage-1)/perPage,layout.pages().size(),id);
                if(cases%9==0) assertEquals(fingerprint(layout),fingerprint(new LayoutEngine(fonts).layout(input)),id+" repeated layout");
                cases++;
            }
        assertEquals(54,cases);
        System.out.println("Property boundary matrix: "+cases+" documents");
    }

    @Test void generatedNestedColumnFragmentsPreserveEdgesAndLogicalSource() throws Exception {
        Random random=new Random(SEED);
        for(int i=0;i<48;i++) {
            Text leaf=text("nested-text-"+i,12+random.nextInt(21),9+random.nextInt(4))
                .withWidows(1).withOrphans(1)
                .withStyle(Style.builder().fontSize(9).lineHeight(10+random.nextInt(3)).padding(1).build());
            Node content=leaf;
            int depth=1+random.nextInt(3);
            for(int d=0;d<depth;d++) content=View.of(content).withId("nested-"+i+"-"+d)
                .withStyle(Style.builder().padding(new Insets(1+random.nextInt(4),2,1+random.nextInt(4),2))
                    .margin(Insets.symmetric(random.nextInt(3),1)).borderWidth(.5f+random.nextInt(2)*.5f).build());
            Document input=Document.of(page(240,110+random.nextInt(61),content));
            LayoutDocument layout=verify(input,"nested case "+i+" seed "+SEED);
            if(i%12==0)assertEquals(fingerprint(layout),fingerprint(new LayoutEngine(fonts).layout(input)));
        }
        System.out.println("Property nested matrix: 48 documents, seed="+SEED);
    }

    @Test void generatedMixedAtomicRowsTextAndBreaksRemainOrderedAndSearchable() throws Exception {
        Random random=new Random(SEED^0xABC123);
        for(int i=0;i<32;i++) {
            List<Node> children=new ArrayList<>();
            int count=4+random.nextInt(5);
            for(int n=0;n<count;n++) {
                String id="mixed-"+i+"-"+n;
                Node block;
                switch((n+i)%3) {
                    case 0 -> block=text(id,6+random.nextInt(7),10).withWidows(1).withOrphans(1);
                    case 1 -> block=View.of(
                        Text.of(id+"a").withId(id+"a").withStyle(Style.builder().width(90).build()),
                        Text.of(id+"b").withId(id+"b").withStyle(Style.builder().width(90).build()))
                        .withId(id).withWrap(false).withStyle(Style.builder().direction(Direction.ROW).padding(2).borderWidth(.5f).build());
                    default -> block=View.of(text(id,2,10)).withId(id+"-box").withWrap(false)
                        .withStyle(Style.builder().padding(1).borderWidth(.5f).build());
                }
                if(n>0&&random.nextInt(5)==0)block=breakBefore(block);
                children.add(block);
            }
            Document input=Document.of(page(240,140+random.nextInt(61),children.toArray(Node[]::new)));
            LayoutDocument layout=verify(input,"mixed case "+i);
            if(i%8==0) {
                assertEquals(fingerprint(layout),fingerprint(new LayoutEngine(fonts).layout(input)));
                verifyPdf(input,layout);
            }
        }
        System.out.println("Property mixed matrix: 32 documents; four PDF extraction checks");
    }

    @Test void generatedFallbackLinesUseActualNonuniformFontMetrics() throws Exception {
        for(int i=0;i<16;i++) {
            List<String> lines=new ArrayList<>();
            for(int n=0;n<12+i;n++)lines.add(n%2==0?"中文排版测试":"Fallback "+n);
            Text source=Text.of(String.join("\n",lines)).withId("fallback-"+i)
                .withWidows(1).withOrphans(1).withStyle(Style.builder().fontSize(10+i%4).build());
            Document input=Document.of(page(240,90+(i%4)*17,source)
                .withStyle(Style.builder().padding(10).fontSize(10+i%4).build()));
            LayoutDocument layout=verify(input,"fallback case "+i);
            Set<Float> heights=new HashSet<>();
            for(LayoutPage page:layout.pages())for(LayoutBox box:page.children())box.lines().forEach(line->heights.add(line.height()));
            assertTrue(heights.size()>1,"Fixture must exercise different actual font metrics");
            if(i%5==0)verifyPdf(input,layout);
        }
        System.out.println("Property fallback matrix: 16 documents with per-line font metrics");
    }

    @Test void widowAndOrphanConstraintMatrixPreservesWholeLines() throws Exception {
        int cases=0;
        for(int capacity:new int[]{4,7})for(int widows=1;widows<=3;widows++)for(int orphans=1;orphans<=3;orphans++) {
            Text source=text("widow-"+cases,capacity*2+2,10).withWidows(widows).withOrphans(orphans);
            LayoutDocument layout=verify(Document.of(page(240,20+capacity*10,source)),"widow/orphan case "+cases);
            assertTrue(layout.pages().size()>1);
            for(int i=0;i<layout.pages().size()-1;i++)assertTrue(layout.pages().get(i).children().get(0).lines().size()>=orphans);
            assertTrue(layout.pages().get(layout.pages().size()-1).children().get(0).lines().size()>=widows);
            cases++;
        }
        assertEquals(18,cases);
        System.out.println("Property widow/orphan matrix: 18 documents");
    }

    @Test void generatedSoftWrappingAndHardBreaksPreserveClustersAndSourceOrder() throws Exception {
        Random random=new Random(SEED^0xC0FFEE);
        for(int i=0;i<24;i++) {
            List<String> words=new ArrayList<>();
            for(int n=0;n<40+random.nextInt(31);n++) {
                words.add("W"+n);
                words.add(switch(n%4){case 0->"office";case 1->"AVATAR";case 2->"中文排版测试，";default->"x\u0301\u0323";});
            }
            String value=String.join(" ",words);
            if(i%3==0)value=value.replace("W20 ","\r\nW20 ");
            float size=9+i%4;
            Text source=Text.of(value).withId("soft-"+i).withWidows(1).withOrphans(1)
                .withStyle(Style.builder().fontSize(size).lineHeight(size*1.5f).build());
            Node content=i%2==0?source:View.of(source).withId("soft-wrapper-"+i)
                .withStyle(Style.builder().padding(3).borderWidth(.5f).build());
            Document input=Document.of(page(110+random.nextInt(111),130+random.nextInt(51),content));
            LayoutDocument layout=verify(input,"soft wrapping "+i+" seed "+SEED);
            assertTrue(layout.pages().size()>1,"Soft wrapping fixture should span multiple pages");
            if(i%12==0)verifyPdf(input,layout);
        }
        System.out.println("Property soft-wrap matrix: 24 mixed Latin/CJK/combining-character documents");
    }

    @Test void twoThousandUniqueLinesSpanOneHundredPagesWithoutLoss() throws Exception {
        Text source=text("stress",2000,10).withStyle(Style.builder().fontSize(8).lineHeight(10).build());
        Document input=Document.of(page(240,220,source));
        LayoutDocument layout=assertTimeout(Duration.ofSeconds(30),()->verify(input,"2000-line stress"));
        assertEquals(100,layout.pages().size());
        assertEquals(2000,allLines(layout).size());
        System.out.println("Property stress: 2000 unique lines / 100 pages");
    }

    @Test void explicitNestingAndPageLimitsFailInsteadOfProducingPartialDocuments() throws Exception {
        Node source=text("deep",1,10);
        for(int i=0;i<258;i++)source=View.of(source).withId("depth-"+i);
        Document deep=Document.of(page(240,220,source));
        LayoutException nesting=assertThrows(LayoutException.class,()->new LayoutEngine(fonts).layout(deep));
        assertTrue(nesting.getMessage().contains("nesting"));
        Document longInput=Document.of(page(240,60,text("limited",100,10).withWidows(1).withOrphans(1)));
        LayoutException pages=assertThrows(LayoutException.class,()->new LayoutEngine(fonts,2).layout(longInput));
        assertTrue(pages.getMessage().contains("maximum pages"));
    }

    private static LayoutDocument verify(Document input,String label) throws Exception {
        LayoutDocument result=new LayoutEngine(fonts,1000).layout(input);
        assertFalse(result.pages().isEmpty(),label);
        Map<String,Text> expected=new LinkedHashMap<>();
        for(Page page:input.pages())for(Node child:page.children())sourceTexts(child,expected);
        Map<String,List<ParagraphLine>> actual=new LinkedHashMap<>();
        Map<String,List<LayoutBox>> fragments=new LinkedHashMap<>();
        for(LayoutPage page:result.pages()) {
            float top=page.style().padding().top()+page.style().borderWidth();
            float bottom=page.height()-page.style().padding().bottom()-page.style().borderWidth();
            for(LayoutBox box:page.children())inspect(box,page.width(),top,bottom,actual,fragments,label);
        }
        assertEquals(new ArrayList<>(expected.keySet()),new ArrayList<>(actual.keySet()),label+" source order");
        for(var entry:expected.entrySet()) {
            String value=entry.getValue().value();int cursor=0;
            for(ParagraphLine line:actual.get(entry.getKey())) {
                assertEquals(cursor,line.start(),label+" source gap/duplicate "+entry.getKey());
                assertTrue(line.end()>=line.start()&&line.end()<=value.length(),label);
                String covered=value.substring(line.start(),line.end());
                assertEquals(covered.replaceFirst("(?:\\r\\n|[\\r\\n])$",""),line.text(),label+" changed source");
                cursor=line.end();
            }
            assertEquals(value.length(),cursor,label+" source tail lost "+entry.getKey());
        }
        for(var entries:fragments.values())for(int i=0;i<entries.size();i++) {
            LayoutBox box=entries.get(i);Style original=box.source().style();
            assertEquals(i==0?original.padding().top():0,box.padding().top(),EPS,label+" top padding fragment");
            assertEquals(i==entries.size()-1?original.padding().bottom():0,box.padding().bottom(),EPS,label+" bottom padding fragment");
            assertEquals(i==0?original.borderWidth():0,box.borders().top(),EPS,label+" top border fragment");
            assertEquals(i==entries.size()-1?original.borderWidth():0,box.borders().bottom(),EPS,label+" bottom border fragment");
        }
        return result;
    }

    private static void inspect(LayoutBox box,float width,float top,float bottom,Map<String,List<ParagraphLine>> text,
                                Map<String,List<LayoutBox>> fragments,String label) {
        assertTrue(Float.isFinite(box.x())&&Float.isFinite(box.y())&&Float.isFinite(box.width())&&Float.isFinite(box.height()),label);
        assertTrue(box.width()>=0&&box.height()>=0,label);
        assertTrue(box.x()>=-EPS&&box.x()+box.width()<=width+EPS,label+" horizontal page overflow "+box.source().id());
        assertTrue(box.y()>=top-EPS&&box.y()+box.height()<=bottom+EPS,label+" vertical body overflow "+box.source().id()+" y="+box.y()+" h="+box.height()+" bottom="+bottom);
        if(box.source().id()!=null)fragments.computeIfAbsent(box.source().id(),unused->new ArrayList<>()).add(box);
        if(box.source() instanceof Text source) {
            text.computeIfAbsent(source.id(),unused->new ArrayList<>()).addAll(box.lines());
            float used=box.padding().vertical()+box.borders().vertical();
            for(ParagraphLine line:box.lines()) {
                assertTrue(line.width()<=box.contentWidth()+EPS,label+" shaped line overflow");
                used+=line.height();
            }
            assertTrue(used<=box.height()+EPS,label+" text lines clipped");
        }
        for(LayoutBox child:box.children()) {
            assertTrue(child.x()>=box.x()+box.padding().left()+box.borders().left()-EPS,label+" child left clip");
            assertTrue(child.x()+child.width()<=box.x()+box.width()-box.padding().right()-box.borders().right()+EPS,label+" child right clip");
            assertTrue(child.y()>=box.y()+box.padding().top()+box.borders().top()-EPS,label+" child top clip");
            assertTrue(child.y()+child.height()<=box.y()+box.height()-box.padding().bottom()-box.borders().bottom()+EPS,label+" child bottom clip");
            inspect(child,width,top,bottom,text,fragments,label);
        }
    }

    private static void verifyPdf(Document input,LayoutDocument layout) throws Exception {
        Map<String,Text> sources=new LinkedHashMap<>();
        for(Page page:input.pages())for(Node child:page.children())sourceTexts(child,sources);
        String expected=sources.values().stream().map(Text::value).reduce("",String::concat).replaceAll("\\s+","");
        try(var pdf=Loader.loadPDF(new PdfRenderer(fonts).render(input))) {
            assertEquals(layout.pages().size(),pdf.getNumberOfPages());
            assertEquals(expected,new PDFTextStripper().getText(pdf).replaceAll("\\s+",""));
            int embedded=0;
            for(var page:pdf.getPages())for(var name:page.getResources().getFontNames()) {
                assertTrue(page.getResources().getFont(name).isEmbedded());embedded++;
            }
            assertTrue(embedded>0);
        }
    }
    private static void sourceTexts(Node source,Map<String,Text> result) {
        if(source instanceof Text text){assertNotNull(text.id());assertNull(result.put(text.id(),text),"Duplicate test source ID");}
        else if(source instanceof View view)for(Node child:view.children())sourceTexts(child,result);
    }
    private static List<ParagraphLine> allLines(LayoutDocument layout) {
        List<ParagraphLine> result=new ArrayList<>();for(var page:layout.pages())for(var box:page.children())collectLines(box,result);return result;
    }
    private static void collectLines(LayoutBox box,List<ParagraphLine> result){result.addAll(box.lines());box.children().forEach(child->collectLines(child,result));}
    private static String fingerprint(LayoutDocument document) {
        StringBuilder out=new StringBuilder();
        for(var page:document.pages()) {
            out.append("page ").append(page.width()).append(' ').append(page.height()).append('\n');
            for(var box:page.children())fingerprint(box,out);
        }
        return out.toString();
    }
    private static void fingerprint(LayoutBox box,StringBuilder out) {
        out.append(box.source().id()).append(':').append(box.source().getClass().getSimpleName()).append(' ')
            .append(box.x()).append(' ').append(box.y()).append(' ').append(box.width()).append(' ').append(box.height())
            .append(' ').append(box.padding()).append(' ').append(box.borders()).append('\n');
        for(var line:box.lines()) {
            out.append(line.start()).append(':').append(line.end()).append(':').append(line.text())
                .append(':').append(line.width()).append(':').append(line.height()).append(':').append(line.ascent()).append(':').append(line.descent()).append('\n');
            for(var run:line.runs())out.append(run.font().id()).append(':').append(run.fontSize()).append(':').append(run.glyphs()).append('\n');
        }
        for(var child:box.children())fingerprint(child,out);
    }
    private static Text text(String id,int count,float height) {
        List<String> lines=new ArrayList<>();for(int i=0;i<count;i++)lines.add(id+"L"+String.format(Locale.ROOT,"%04d",i));
        return Text.of(String.join("\n",lines)).withId(id).withStyle(Style.builder().fontSize(9).lineHeight(height).build());
    }
    private static Node breakBefore(Node node) {
        if(node instanceof Text text)return text.withBreakBefore(true);
        if(node instanceof View view)return view.withBreakBefore(true);
        throw new IllegalArgumentException("Unsupported generator node");
    }
    private static Page page(float width,float height,Node... nodes){return Page.of(width,height,nodes).withStyle(Style.builder().padding(10).fontSize(9).lineHeight(10).build());}
    private static Path repository(){for(Path p=Path.of("").toAbsolutePath();p!=null;p=p.getParent())if(Files.isRegularFile(p.resolve("fixtures/fonts/Roboto-Regular.ttf")))return p;throw new IllegalStateException("Repository fixtures unavailable");}
}

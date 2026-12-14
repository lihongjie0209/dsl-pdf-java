package cn.lihongjie.pdf.layout;

import static org.junit.jupiter.api.Assertions.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import cn.lihongjie.pdf.infra.fontregistry.FontRegistry;
import cn.lihongjie.pdf.model.*;

class LayoutEngineTest {
    private static Path root() {
        for(Path p=Path.of("").toAbsolutePath();p!=null;p=p.getParent())
            if(Files.isRegularFile(p.resolve("fixtures/fonts/Roboto-Regular.ttf")))return p;
        throw new IllegalStateException("Roboto fixture unavailable");
    }
    private static FontRegistry fonts() throws Exception {
        return FontRegistry.builder().register("Roboto",root().resolve("fixtures/fonts/Roboto-Regular.ttf")).build();
    }
    private static Style textStyle() { return Style.builder().fontSize(12).lineHeight(10).build(); }
    private static Page page(float width,float height,Node... children) { return Page.of(width,height,children).withStyle(Style.builder().padding(10).build()); }
    private static List<String> lines(LayoutDocument document) {
        List<String> result=new ArrayList<>();
        for(var p:document.pages())for(var box:p.children())collect(box,result);
        return result;
    }
    private static void collect(LayoutBox box,List<String> lines) {
        box.lines().forEach(l->lines.add(l.text()));box.children().forEach(child->collect(child,lines));
    }
    @Test void exactFitAndWidowAwareOneExtraLine() throws Exception {
        var engine=new LayoutEngine(fonts());
        var exact=engine.layout(Document.of(page(200,60,Text.of("one\ntwo\nthree\nfour").withStyle(textStyle()))));
        assertEquals(1,exact.pages().size());assertEquals(40,exact.pages().get(0).children().get(0).height(),0.001);
        var split=engine.layout(Document.of(page(200,60,Text.of("one\ntwo\nthree\nfour\nfive").withStyle(textStyle()))));
        assertEquals(2,split.pages().size());
        assertEquals(3,split.pages().get(0).children().get(0).lines().size());
        assertEquals(2,split.pages().get(1).children().get(0).lines().size());
        assertEquals(List.of("one","two","three","four","five"),lines(split));
        assertEquals(10,split.pages().get(1).children().get(0).y(),0.001);
    }
    @Test void atomicBlocksMoveWithoutLossOrBlankTrailingPage() throws Exception {
        Node[] nodes=new Node[5];
        for(int i=0;i<5;i++)nodes[i]=View.of().withId("b"+i).withWrap(false).withStyle(Style.builder().height(40).build());
        var result=new LayoutEngine(fonts()).layout(Document.of(page(200,120,nodes)));
        assertEquals(List.of(2,2,1),result.pages().stream().map(p->p.children().size()).toList());
        assertEquals(List.of("b0","b1","b2","b3","b4"),result.pages().stream().flatMap(p->p.children().stream()).map(b->b.source().id()).toList());
    }
    @Test void actualYogaFlexRowAndTextMeasureAreUsed() throws Exception {
        var row=View.of(View.of().withId("left").withStyle(Style.builder().width(80).build()),View.of().withId("right").withStyle(Style.builder().flexGrow(1).build()))
            .withStyle(Style.builder().direction(Direction.ROW).padding(10).gap(10).height(60).build());
        var result=new LayoutEngine(fonts()).layout(Document.of(page(300,200,row)));
        var box=result.pages().get(0).children().get(0);
        assertEquals(280,box.width(),0.001);assertEquals(20,box.children().get(0).x(),0.001);
        assertEquals(170,box.children().get(1).width(),0.001);assertEquals(40,box.children().get(1).height(),0.001);
    }
    @Test void nestedColumnSplitStripsOnlyPhysicalSplitEdges() throws Exception {
        var text=Text.of(String.join("\n",java.util.stream.IntStream.rangeClosed(1,12).mapToObj(i->"Line "+i).toList()))
            .withStyle(Style.builder().fontSize(12).lineHeight(12).build());
        var outer=View.of(text).withStyle(Style.builder().padding(5).borderWidth(1).build());
        var result=new LayoutEngine(fonts()).layout(Document.of(page(200,110,outer)));
        assertEquals(2,result.pages().size());
        var first=result.pages().get(0).children().get(0);var second=result.pages().get(1).children().get(0);
        assertEquals(90,first.height(),0.001);assertEquals(66,second.height(),0.001);
        assertEquals(7,first.children().get(0).lines().size());assertEquals(5,second.children().get(0).lines().size());
        assertEquals(0,first.padding().bottom());assertEquals(0,first.borders().bottom());
        assertEquals(0,second.padding().top());assertEquals(0,second.borders().top());
        assertEquals(16,first.children().get(0).y(),0.001);assertEquals(10,second.children().get(0).y(),0.001);
        assertEquals(12,lines(result).size());
    }
    @Test void explicitBreakInsideFittingColumnMatchesUpstreamIntactView() throws Exception {
        var outer=View.of(View.of().withId("first").withStyle(Style.builder().height(20).build()),
            View.of().withId("second").withBreakBefore(true).withStyle(Style.builder().height(20).build()));
        var result=new LayoutEngine(fonts()).layout(Document.of(page(200,150,outer)));
        assertEquals(1,result.pages().size());
        assertEquals("first",result.pages().get(0).children().get(0).children().get(0).source().id());
        assertEquals("second",result.pages().get(0).children().get(0).children().get(1).source().id());
    }
    @Test void oversizedAtomicAndImpossibleWidowConstraintsFailPromptly() throws Exception {
        var engine=new LayoutEngine(fonts());
        var oversized=View.of().withWrap(false).withStyle(Style.builder().height(200).build());
        assertThrows(LayoutException.class,()->engine.layout(Document.of(page(200,100,oversized))));
        var text=Text.of("one\ntwo\nthree").withStyle(textStyle());
        assertThrows(LayoutException.class,()->engine.layout(Document.of(page(200,40,text))));
        assertThrows(LayoutException.class,()->new LayoutEngine(fonts(),1).layout(Document.of(page(200,60,Text.of("a\nb\nc\nd\ne").withStyle(textStyle())))));
    }
    @Test void inheritedDefaultLineHeightUsesChildFontMetrics() throws Exception {
        var fonts=fonts();var font=fonts.resolve(fonts.defaultFamily(),400,false);
        var text=Text.of("small").withStyle(Style.builder().fontSize(12).build());
        var result=new LayoutEngine(fonts).layout(Document.of(page(200,100,text)));
        float expected=(font.ascent()-font.descent()+font.lineGap())*12f/font.unitsPerEm();
        assertEquals(expected,result.pages().get(0).children().get(0).height(),0.001);
        assertEquals(12,result.pages().get(0).children().get(0).style().fontSize());
        var explicit=new LayoutEngine(fonts).layout(Document.of(page(200,100,text).withStyle(Style.builder().padding(10).lineHeight(20).build())));
        assertEquals(20,explicit.pages().get(0).children().get(0).height(),0.001);
    }
    @Test void imageNaturalAspectAndAtomicPagination() throws Exception {
        var bytes=new ByteArrayOutputStream();ImageIO.write(new BufferedImage(20,10,BufferedImage.TYPE_INT_ARGB),"png",bytes);
        var image=Image.of(bytes.toByteArray()).withStyle(Style.builder().width(100).build());
        var result=new LayoutEngine(fonts()).layout(Document.of(page(200,100,View.of().withStyle(Style.builder().height(40).build()),image)));
        assertEquals(2,result.pages().size());var box=result.pages().get(1).children().get(0);
        assertEquals(100,box.width(),0.001);assertEquals(50,box.height(),0.001);
        assertThrows(LayoutException.class,()->new LayoutEngine(fonts()).layout(Document.of(page(200,100,Image.of(new byte[]{1,2,3})))));
    }
    @Test void emptyPageAndTextAreStableAndClippingIsRejected() throws Exception {
        var engine=new LayoutEngine(fonts());
        var result=engine.layout(Document.of(page(200,100,Text.of(""))));
        assertEquals(1,result.pages().size());assertEquals(0,result.pages().get(0).children().get(0).height());
        var clipped=Text.of("one\ntwo").withStyle(Style.builder().fontSize(12).lineHeight(12).height(5).build());
        assertThrows(LayoutException.class,()->engine.layout(Document.of(page(200,100,clipped))));
    }
    @Test void decorationOnlyContinuationPreservesContentAndBottomPadding() throws Exception {
        var view=View.of(View.of().withStyle(Style.builder().height(60).build()))
            .withStyle(Style.builder().padding(new Insets(0,0,30,0)).build());
        var result=new LayoutEngine(fonts()).layout(Document.of(page(200,100,view)));
        assertEquals(2,result.pages().size());
        var head=result.pages().get(0).children().get(0);var tail=result.pages().get(1).children().get(0);
        assertEquals(80,head.height(),0.001);assertEquals(60,head.children().get(0).height(),0.001);
        assertEquals(0,head.padding().bottom());assertTrue(tail.children().isEmpty());
        assertEquals(30,tail.height(),0.001);assertEquals(30,tail.padding().bottom());
    }
    @Test void trailingChildMarginIsNotSilentlyDropped() throws Exception {
        var child=View.of().withStyle(Style.builder().height(60).flexShrink(0).margin(new Insets(0,0,30,0)).build());
        var result=new LayoutEngine(fonts()).layout(Document.of(page(200,100,View.of(child))));
        assertEquals(2,result.pages().size());
        assertEquals(80,result.pages().get(0).children().get(0).height(),0.001);
        assertEquals(60,result.pages().get(0).children().get(0).children().get(0).height(),0.001);
    }
    @Test void pageLevelGrowIsRejectedRatherThanIgnored() throws Exception {
        var child=View.of().withStyle(Style.builder().flexGrow(1).build());
        assertThrows(LayoutException.class,()->new LayoutEngine(fonts()).layout(Document.of(page(200,100,child))));
    }
}

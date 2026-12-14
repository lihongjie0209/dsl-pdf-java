package cn.lihongjie.pdf.layout;

import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import cn.lihongjie.pdf.infra.fontregistry.FontRegistry;
import cn.lihongjie.pdf.model.*;

class FragmentReflowTest {
    private static FontRegistry fonts() throws Exception {
        for(Path p=Path.of("").toAbsolutePath();p!=null;p=p.getParent()) {
            Path file=p.resolve("fixtures/fonts/Roboto-Regular.ttf");
            if(Files.isRegularFile(file))return FontRegistry.builder().register("Roboto",file).build();
        }
        throw new IllegalStateException("Roboto fixture unavailable");
    }
    private static Page page(Node node) {return Page.of(200,100,node).withStyle(Style.builder().padding(10).build());}
    private static View block(String id,float height,float marginBottom) {
        return View.of().withId(id).withStyle(Style.builder().height(height).margin(new Insets(0,0,marginBottom,0)).build());
    }
    @Test void boundedFragmentReflowsChildAndRetainedMarginUsingYoga() throws Exception {
        var source=Document.of(page(View.of(block("child",60,30)).withId("outer")));
        var result=new LayoutEngine(fonts()).layout(source);
        assertEquals(2,result.pages().size());
        var head=result.pages().get(0).children().get(0);
        assertEquals(80,head.height(),.001);
        assertEquals(50,head.children().get(0).height(),.001);
        assertEquals(30,head.children().get(0).style().margin().bottom());
        assertEquals(0,result.pages().get(1).children().get(0).height(),.001);
        assertTrue(result.pages().get(1).children().get(0).children().isEmpty());
    }
    @Test void nativeWeightedShrinkIsRecomputedForEveryRetainedChild() throws Exception {
        var source=Document.of(page(View.of(block("a",20,10),block("b",40,20))));
        var head=new LayoutEngine(fonts()).layout(source).pages().get(0).children().get(0);
        assertEquals(2,head.children().size());
        assertEquals(16.666666,head.children().get(0).height(),.001);
        assertEquals(33.333333,head.children().get(1).height(),.001);
        assertEquals(36.666666,head.children().get(1).y(),.001);
    }
    @Test void fragmentMarginsAreNotAddedAgainDuringNativeReflow() throws Exception {
        var outer=View.of(block("child",60,30)).withStyle(Style.builder().margin(1).build());
        var result=new LayoutEngine(fonts()).layout(Document.of(page(outer)));
        var head=result.pages().get(0).children().get(0);
        assertEquals(11,head.x(),.001);assertEquals(11,head.y(),.001);
        assertEquals(178,head.width(),.001);assertEquals(79,head.height(),.001);
        assertEquals(49,head.children().get(0).height(),.001,"Native shrink must still run, not merely fall back to pre-reflow boxes");
        assertEquals(90,head.y()+head.height(),.001);
    }
    @Test void nativeMinimumHeightClampsWeightedShrink() throws Exception {
        var b=block("b",40,20);b=b.withStyle(b.style().toBuilder().minHeight(38).build());
        var head=new LayoutEngine(fonts()).layout(Document.of(page(View.of(block("a",20,10),b)))).pages().get(0).children().get(0);
        assertEquals(12,head.children().get(0).height(),.001);
        assertEquals(38,head.children().get(1).height(),.001);
    }
    @Test void explicitZeroShrinkPreservesResolvedBoxHeight() throws Exception {
        var child=block("child",60,30);child=child.withStyle(child.style().toBuilder().flexShrink(0).build());
        var result=new LayoutEngine(fonts()).layout(Document.of(page(View.of(child))));
        assertEquals(60,result.pages().get(0).children().get(0).children().get(0).height(),.001);
    }
    @Test void retainedTextFragmentsAreNotReshapedFromTheirOriginalSource() throws Exception {
        List<String> expected=java.util.stream.IntStream.rangeClosed(1,18).mapToObj(i->"Source line "+i).toList();
        var text=Text.of(String.join("\n",expected)).withId("text")
            .withStyle(Style.builder().fontSize(12).lineHeight(12).build());
        var source=Document.of(page(View.of(View.of(text).withStyle(Style.builder().padding(3).borderWidth(1).build()))
            .withStyle(Style.builder().padding(3).borderWidth(1).build())));
        var result=new LayoutEngine(fonts()).layout(source);
        List<String> actual=new ArrayList<>();List<Integer> starts=new ArrayList<>();
        for(var p:result.pages())for(var box:p.children())collect(box,actual,starts);
        assertEquals(expected,actual);
        for(int i=1;i<starts.size();i++)assertTrue(starts.get(i)>starts.get(i-1),"Source ranges must progress across physical pages");
    }
    private static void collect(LayoutBox box,List<String> lines,List<Integer> starts) {
        box.lines().forEach(line->{lines.add(line.text());starts.add(line.start());});
        box.children().forEach(child->collect(child,lines,starts));
    }
}

package cn.lihongjie.pdf.acceptance;

import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.*;
import java.util.*;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import cn.lihongjie.pdf.PdfRenderer;
import cn.lihongjie.pdf.infra.fontregistry.FontRegistry;
import cn.lihongjie.pdf.model.*;

/** Complex-document invariants complement, but never replace, original-renderer comparisons. */
class ComplexDocumentAcceptanceTest {
    private static Path root() {
        for(Path path=Path.of("").toAbsolutePath();path!=null;path=path.getParent())
            if(Files.isRegularFile(path.resolve("java-renderer/compatibility/fixtures/30-inherited-font-metrics.json")))return path;
        throw new IllegalStateException("Complex compatibility fixtures missing");
    }
    private static FixtureRunner.Input fixture(String name) throws Exception {
        return FixtureRunner.read(root().resolve("java-renderer/compatibility/fixtures/"+name+".json"));
    }
    private static String compact(String text){return text.replaceAll("\\s+","");}
    private static String source(Document document) {
        StringBuilder text=new StringBuilder();
        for(Page page:document.pages())for(Node child:page.children())append(child,text);
        return text.toString();
    }
    private static void append(Node node,StringBuilder text) {
        if(node instanceof Text value)text.append(value.value());
        else if(node instanceof View value)for(Node child:value.children())append(child,text);
    }

    @Test void boldAndItalicAreActualEmbeddedFontFaces() throws Exception {
        var input=fixture("32-real-bold-italic-faces");
        try(var pdf=Loader.loadPDF(new PdfRenderer(input.fonts()).render(input.document()))) {
            assertEquals(compact(source(input.document())),compact(new PDFTextStripper().getText(pdf)));
            Set<String> names=new HashSet<>();
            for(var page:pdf.getPages())for(var key:page.getResources().getFontNames()) {
                var font=page.getResources().getFont(key);assertTrue(font.isEmbedded());names.add(font.getName());
            }
            assertEquals(3,names.size());
            assertTrue(names.stream().anyMatch(x->x.endsWith("Roboto-Bold")),names.toString());
            assertTrue(names.stream().anyMatch(x->x.endsWith("Roboto-Italic")),names.toString());
            assertTrue(names.stream().anyMatch(x->x.endsWith("Roboto-BoldItalic")),names.toString());
        }
    }

    @Test void transparentPngAndJpegKeepTheirActualImageRepresentations() throws Exception {
        boolean alpha=false,jpeg=false;
        for(String name:List.of("41-transparent-image-with-text","42-jpeg-natural-aspect","47-mixed-report-explicit-pages")) {
            var input=fixture(name);
            try(var pdf=Loader.loadPDF(new PdfRenderer(input.fonts()).render(input.document()))) {
                assertEquals(compact(source(input.document())),compact(new PDFTextStripper().getText(pdf)),name);
                for(var page:pdf.getPages())for(var key:page.getResources().getXObjectNames()) {
                    var object=page.getResources().getXObject(key);
                    if(object instanceof PDImageXObject image) {
                        assertEquals(24,image.getWidth());assertEquals(12,image.getHeight());
                        alpha|=image.getSoftMask()!=null;
                        jpeg|=image.getCOSObject().getFilters().toString().contains("DCTDecode");
                    }
                }
                var raster=new PDFRenderer(pdf).renderImageWithDPI(0,72);
                assertTrue(raster.getWidth()>0&&raster.getHeight()>0);
            }
        }
        assertTrue(alpha,"PNG alpha must remain a soft mask");
        assertTrue(jpeg,"JPEG data must use DCT embedding");
    }

    @Test void fortyParagraphsStayInOrderAcrossPagesAndRepeatedRendering() throws Exception {
        var input=fixture("45-many-short-paragraphs");var renderer=new PdfRenderer(input.fonts());
        String expected=compact(source(input.document()));
        for(int repeat=0;repeat<2;repeat++)try(var pdf=Loader.loadPDF(renderer.render(input.document()))) {
            assertEquals(6,pdf.getNumberOfPages());
            String actual=new PDFTextStripper().getText(pdf);
            assertEquals(expected,compact(actual));
            var matcher=java.util.regex.Pattern.compile("Paragraph\\s+(\\d{2})").matcher(actual);
            List<Integer> sequence=new ArrayList<>();while(matcher.find())sequence.add(Integer.parseInt(matcher.group(1)));
            assertEquals(java.util.stream.IntStream.rangeClosed(1,40).boxed().toList(),sequence);
            for(var page:pdf.getPages())for(var key:page.getResources().getFontNames()) {
                var font=page.getResources().getFont(key);assertTrue(font.isEmbedded());assertTrue(font.getName().contains("+"));
            }
        }
    }

    @Test void multiPageFallbackAndRealBoldPreserveMixedUnicodeSource() throws Exception {
        var fonts=FontRegistry.builder().register("Roboto",root().resolve("fixtures/fonts/Roboto-Regular.ttf"))
            .register("Roboto",700,false,root().resolve("fixtures/fonts/Roboto-Bold.ttf"))
            .register("CJK",root().resolve("java-renderer/compatibility/fonts/ReactPdfTestCJK-Regular.ttf"))
            .fallback("CJK").build();
        String body=String.join("\n",java.util.stream.IntStream.rangeClosed(1,30).mapToObj(i->"项目 "+i+" Java office 数量 2").toList());
        var doc=Document.of(Page.of(220,140,
            Text.of("PURCHASE ORDER").withStyle(Style.builder().fontWeight(700).fontSize(14).lineHeight(20).build()),
            Text.of(body).withStyle(Style.builder().fontSize(12).lineHeight(18).build()))
            .withStyle(Style.builder().padding(12).fontFamily("Roboto").build()));
        try(var pdf=Loader.loadPDF(new PdfRenderer(fonts).render(doc))) {
            assertTrue(pdf.getNumberOfPages()>=5);
            assertEquals(compact("PURCHASE ORDER"+body),compact(new PDFTextStripper().getText(pdf)));
            Set<String> names=new HashSet<>();
            for(var page:pdf.getPages())for(var key:page.getResources().getFontNames()) {
                var font=page.getResources().getFont(key);assertTrue(font.isEmbedded());names.add(font.getName());
            }
            assertEquals(3,names.size(),names.toString());
        }
    }
}

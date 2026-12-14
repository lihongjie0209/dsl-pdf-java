package cn.lihongjie.pdf.acceptance;

import static org.junit.jupiter.api.Assertions.*;
import java.io.ByteArrayOutputStream;
import java.nio.file.*;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import cn.lihongjie.pdf.PdfRenderer;
import cn.lihongjie.pdf.infra.fontregistry.FontRegistry;
import cn.lihongjie.pdf.model.*;

/** End-to-end acceptance through the public Java API, independent of geometry snapshots. */
class RendererAcceptanceTest {
    private static Path root() {
        for (Path dir=Path.of("").toAbsolutePath();dir!=null;dir=dir.getParent())
            if (Files.isRegularFile(dir.resolve("fixtures/fonts/Roboto-Regular.ttf"))) return dir;
        throw new IllegalStateException("Repository fixture root not found");
    }
    private static Path fixture(String name) { return root().resolve("java-renderer/compatibility/fixtures/"+name+".json"); }
    private static String compact(String text) { return text.replaceAll("\\s+",""); }

    @Test void chinesePaginationUsesEmbeddedSubsetAndPreservesAllSourceText() throws Exception {
        var input=FixtureRunner.read(fixture("11-cjk-pagination"));
        var renderer=new PdfRenderer(input.fonts());
        byte[] bytes=renderer.render(input.document());
        try(var pdf=Loader.loadPDF(bytes)) {
            assertEquals(2,pdf.getNumberOfPages());
            assertEquals("中文排版测试".repeat(12),compact(new PDFTextStripper().getText(pdf)));
            for(var page:pdf.getPages()) {
                boolean fontFound=false;
                for(var name:page.getResources().getFontNames()) {
                    fontFound=true;
                    var font=page.getResources().getFont(name);
                    assertTrue(font.isEmbedded(),"CJK must not rely on reader-installed fonts");
                    assertTrue(font.getName().contains("+"),"The generated CJK font should be a subset");
                }
                assertTrue(fontFound);
            }
            var image=new PDFRenderer(pdf).renderImageWithDPI(0,72);
            int dark=0;
            for(int y=15;y<100;y++)for(int x=15;x<100;x++)if((image.getRGB(x,y)&0xffffff)<0x808080)dark++;
            assertTrue(dark>100,"Chinese glyphs must be visibly rendered");
        }
        Path output=root().resolve("java-renderer/build/acceptance-cjk.pdf");Files.createDirectories(output.getParent());Files.write(output,bytes);
    }

    @Test void paragraphWrappingAndPaginationNeverLoseOrDuplicateLetters() throws Exception {
        for(String name:new String[]{"07-text-wrap","08-text-pagination","12-nested-split"}) {
            var input=FixtureRunner.read(fixture(name));
            try(var pdf=Loader.loadPDF(new PdfRenderer(input.fonts()).render(input.document()))) {
                String expected=switch(name) {
                    case "07-text-wrap" -> "The quick brown fox jumps over the lazy dog. The quick brown fox jumps over the lazy dog.";
                    default -> String.join("",java.util.stream.IntStream.rangeClosed(1,12).mapToObj(i->"Line "+i).toList());
                };
                assertEquals(compact(expected),compact(new PDFTextStripper().getText(pdf)),name);
            }
        }
    }

    @Test void registeredFallbackFontsPreserveMixedChineseEnglishAndLigatures() throws Exception {
        var fonts=FontRegistry.builder().register("Roboto",root().resolve("fixtures/fonts/Roboto-Regular.ttf"))
            .register("CJK",root().resolve("java-renderer/compatibility/fonts/ReactPdfTestCJK-Regular.ttf"))
            .fallback("CJK").build();
        String text="Java 中文 office affinity";
        var document=Document.of(Page.of(240,180,Text.of(text).withStyle(Style.builder().fontFamily("Roboto").fontSize(12).build())).withStyle(Style.builder().padding(20).build()));
        var renderer=new PdfRenderer(fonts);
        var first=renderer.render(document);
        var second=renderer.render(document);
        for(byte[] bytes:new byte[][]{first,second})try(var pdf=Loader.loadPDF(bytes)) {
            assertEquals(compact(text),compact(new PDFTextStripper().getText(pdf)));
            int fontsUsed=0;for(var ignored:pdf.getPage(0).getResources().getFontNames())fontsUsed++;
            assertEquals(2,fontsUsed,"Fallback must actually use both registered fonts");
        }
    }

    @Test void publicOutputStreamIsLeftOpenAndImageIsEmbedded() throws Exception {
        var input=FixtureRunner.read(fixture("10-image"));
        class Output extends ByteArrayOutputStream { boolean closed; @Override public void close(){closed=true;} }
        var output=new Output();new PdfRenderer(input.fonts()).render(input.document(),output);
        assertFalse(output.closed);
        try(var pdf=Loader.loadPDF(output.toByteArray())) {
            assertEquals(1,pdf.getNumberOfPages());
            boolean image=false;
            for(var name:pdf.getPage(0).getResources().getXObjectNames())if(pdf.getPage(0).getResources().isImageXObject(name))image=true;
            assertTrue(image,"Image component must produce an image XObject");
        }
    }

    @Test void missingCjkGlyphFailsExplicitlyBeforeWritingOutput() throws Exception {
        var fonts=FontRegistry.builder().register("Roboto",root().resolve("fixtures/fonts/Roboto-Regular.ttf")).build();
        var document=Document.of(Page.a4(Text.of("中文")));
        var output=new ByteArrayOutputStream();
        assertThrows(IllegalArgumentException.class,()->new PdfRenderer(fonts).render(document,output));
        assertEquals(0,output.size(),"Missing-glyph validation should precede PDF output");
    }
}

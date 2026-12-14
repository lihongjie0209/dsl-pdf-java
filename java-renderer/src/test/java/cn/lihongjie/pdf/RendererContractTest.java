package cn.lihongjie.pdf;

import static org.junit.jupiter.api.Assertions.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.concurrent.Executors;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import cn.lihongjie.pdf.infra.fontregistry.FontRegistry;
import cn.lihongjie.pdf.model.*;

class RendererContractTest {
    @TempDir Path temporary;
    private static Path root() {
        for(Path p=Path.of("").toAbsolutePath();p!=null;p=p.getParent()) if(Files.isRegularFile(p.resolve("settings.gradle.kts")))return p;
        throw new IllegalStateException("Repository font fixture unavailable");
    }
    private static FontRegistry fonts() throws Exception {
        return FontRegistry.builder().register("Roboto",root().resolve("fixtures/fonts/Roboto-Regular.ttf")).build();
    }
    private static Document document(String text) {
        return Document.of(Page.of(220,150,Text.of(text)).withStyle(Style.builder().padding(20).fontSize(12).build()));
    }
    @Test void unsupportedTextLeavesExistingDestinationUntouched() throws Exception {
        var renderer=new PdfRenderer(fonts());Path target=temporary.resolve("existing.pdf");
        Files.writeString(target,"keep existing content");
        assertThrows(UnsupportedOperationException.class,()->renderer.render(document("\u05d0\u05d1\u05d2"),target));
        assertEquals("keep existing content",Files.readString(target));
    }
    @Test void sourceClusterWithMultipleGlyphsIsCopiedOnceThroughPublicApi() throws Exception {
        String text="x\u0301\u0323";
        try(var pdf=Loader.loadPDF(new PdfRenderer(fonts()).render(document(text)))) {
            assertEquals(text,new PDFTextStripper().getText(pdf).strip());
        }
    }
    @Test void rendererCanBeReusedAcrossConcurrentIndependentDocuments() throws Exception {
        var renderer=new PdfRenderer(fonts());
        try(var pool=Executors.newVirtualThreadPerTaskExecutor()) {
            var results=new ArrayList<java.util.concurrent.Future<byte[]>>();
            for(int i=0;i<4;i++){final String text="Independent document "+i;results.add(pool.submit(()->renderer.render(document(text))));}
            for(int i=0;i<results.size();i++)try(var pdf=Loader.loadPDF(results.get(i).get())) {
                assertEquals("Independent document "+i,new PDFTextStripper().getText(pdf).strip());
            }
        }
    }
    @Test void jpegUsesItsNaturalAspectRatioAndIsEmbedded() throws Exception {
        var bytes=new ByteArrayOutputStream();ImageIO.write(new BufferedImage(20,10,BufferedImage.TYPE_INT_RGB),"jpeg",bytes);
        var source=Document.of(Page.of(200,150,Image.of(bytes.toByteArray()).withStyle(Style.builder().width(100).build())).withStyle(Style.builder().padding(10).build()));
        var renderer=new PdfRenderer(fonts());var box=renderer.layout(source).pages().get(0).children().get(0);
        assertEquals(100,box.width(),.001);assertEquals(50,box.height(),.001);
        try(var pdf=Loader.loadPDF(renderer.render(source))) {
            boolean embedded=false;for(var name:pdf.getPage(0).getResources().getXObjectNames())embedded|=pdf.getPage(0).getResources().isImageXObject(name);
            assertTrue(embedded);
        }
    }
}

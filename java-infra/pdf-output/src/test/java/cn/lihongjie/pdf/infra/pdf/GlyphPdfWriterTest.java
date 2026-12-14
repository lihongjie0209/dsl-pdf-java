package cn.lihongjie.pdf.infra.pdf;

import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.*;
import java.util.*;
import org.apache.fontbox.ttf.TTFParser;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.RandomAccessReadBuffer;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import cn.lihongjie.pdf.infra.shaping.HarfBuzzShaper;
import cn.lihongjie.pdf.infra.font.FontBoxFontFace;

class GlyphPdfWriterTest {
    private static Path fontPath() {
        for (Path dir = Path.of("").toAbsolutePath(); dir != null; dir = dir.getParent()) {
            Path file = dir.resolve("fixtures/fonts/Roboto-Regular.ttf");
            if (Files.isRegularFile(file)) return file;
        }
        throw new IllegalStateException("Run tests in a checkout with the Roboto test fixture");
    }

    @Test void shapedLigatureHasCorrectGlyphAndSearchableOriginalText() throws Exception {
        byte[] bytes = Files.readAllBytes(fontPath());
        String text = "office affinity";
        try (var shaper = new HarfBuzzShaper(bytes)) {
            var shaped = shaper.shape(text);
            assertTrue(shaped.glyphs().size() < text.length(), "Fixture must actually exercise ligature substitution");
            var boundaries = new TreeSet<Integer>();
            shaped.glyphs().forEach(g -> boundaries.add(g.cluster())); boundaries.add(text.length());
            var used = new HashSet<Integer>();
            var glyphs = new ArrayList<GlyphPdfWriter.Glyph>();
            for (var glyph : shaped.glyphs()) {
                assertTrue(used.add(glyph.cluster()), "This prototype fixture requires one glyph per cluster");
                glyphs.add(new GlyphPdfWriter.Glyph(glyph.glyphId(), text.substring(glyph.cluster(), boundaries.higher(glyph.cluster())),
                    glyph.xAdvance(), glyph.xOffset(), glyph.yOffset()));
            }
            byte[] result = new GlyphPdfWriter().write(bytes, glyphs, 24);
            try (var pdf = Loader.loadPDF(result)) {
                assertEquals(text, new PDFTextStripper().getText(pdf).strip());
                var font = pdf.getPage(0).getResources().getFont(pdf.getPage(0).getResources().getFontNames().iterator().next());
                assertTrue(font.isEmbedded());
                for (int i = 0; i < shaped.glyphs().size(); i++)
                    assertEquals(shaped.glyphs().get(i).glyphId(), ((org.apache.pdfbox.pdmodel.font.PDType0Font)font).codeToGID(i + 1));
                var image = new PDFRenderer(pdf).renderImageWithDPI(0, 72);
                long dark = 0;
                for (int y = 40; y < 100; y++) for (int x = 35; x < 300; x++)
                    if ((image.getRGB(x,y) & 0xFFFFFF) < 0x808080) dark++;
                assertTrue(dark > 50, "Glyphs must visibly render, not merely extract");
            }
            Path output = Path.of("build/shaped-ligatures.pdf"); Files.createDirectories(output.getParent()); Files.write(output, result);
        }
    }

    @Test void explicitOffsetsAndAdvancesArePreservedInContentStream() throws Exception {
        byte[] bytes = Files.readAllBytes(fontPath());
        int gid;
        try (var font = new TTFParser().parse(new RandomAccessReadBuffer(bytes))) { gid = font.getUnicodeCmapLookup().getGlyphId('A'); }
        var glyphs = List.of(new GlyphPdfWriter.Glyph(gid,"A",1000,0,0), new GlyphPdfWriter.Glyph(gid,"A",1000,100,200));
        try (var pdf = Loader.loadPDF(new GlyphPdfWriter().write(bytes,glyphs,20))) {
            String commands = new String(pdf.getPage(0).getContents().readAllBytes(),java.nio.charset.StandardCharsets.US_ASCII);
            assertTrue(commands.contains("40.0000 760.0000 Tm"));
            assertTrue(commands.contains("50.7422 761.9531 Tm")); // Roboto has 2048 units/em.
        }
    }

    @Test void shapedLigatureSurvivesGlyphSubsettingAndGidRemapping() throws Exception {
        byte[] bytes = Files.readAllBytes(fontPath());
        try (var shaper = new HarfBuzzShaper(bytes); var face = FontBoxFontFace.open(bytes)) {
            var shaped = shaper.shape("ffi");
            assertEquals(1, shaped.glyphs().size());
            var glyph = shaped.glyphs().get(0);
            var subset = face.subsetGlyphs(Set.of(glyph.glyphId()));
            int mapped = subset.originalToSubsetGlyphIds().get(glyph.glyphId());
            assertNotEquals(glyph.glyphId(), mapped, "Test must actually exercise remapped GIDs");
            var items = List.of(new GlyphPdfWriter.Glyph(mapped,"ffi",glyph.xAdvance(),glyph.xOffset(),glyph.yOffset()));
            byte[] result = new GlyphPdfWriter().write(subset.data(),items,24);
            try (var pdf = Loader.loadPDF(result)) {
                assertEquals("ffi", new PDFTextStripper().getText(pdf).strip());
                var font = (org.apache.pdfbox.pdmodel.font.PDType0Font)pdf.getPage(0).getResources().getFont(pdf.getPage(0).getResources().getFontNames().iterator().next());
                assertEquals(mapped,font.codeToGID(1));
                var image = new PDFRenderer(pdf).renderImageWithDPI(0,72);
                int dark = 0;
                for(int y=40;y<100;y++) for(int x=35;x<100;x++) if((image.getRGB(x,y)&0xffffff)<0x808080)dark++;
                assertTrue(dark>20,"Subset glyph must visibly render");
            }
            Files.createDirectories(Path.of("build"));
            Files.write(Path.of("build/subset-ligature.pdf"),result);
        }
    }

    @Test void rejectsMissingGlyphsAndUnmappedClusters() {
        assertThrows(IllegalArgumentException.class, () -> new GlyphPdfWriter.Glyph(0,"x",1,0,0));
        assertThrows(IllegalArgumentException.class, () -> new GlyphPdfWriter.Glyph(1,"",1,0,0));
        assertThrows(IllegalArgumentException.class, () -> new GlyphPdfWriter.Glyph(1,"\uD800",1,0,0));
        assertThrows(IllegalArgumentException.class, () -> new GlyphPdfWriter.Glyph(1,"\uDC00",1,0,0));
    }

    @Test void rejectsCoordinateOverflowBeforeSerializingPdf() throws Exception {
        byte[] bytes = Files.readAllBytes(fontPath());
        var glyphs = List.of(new GlyphPdfWriter.Glyph(37,"A",1000,Integer.MAX_VALUE,0));
        assertThrows(IllegalArgumentException.class, () -> new GlyphPdfWriter().write(bytes,glyphs,Float.MAX_VALUE));
    }
}

package cn.lihongjie.pdf.infra.fontregistry;

import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.*;
import java.util.Set;
import org.junit.jupiter.api.Test;

class FontRegistryTest {
    static Path repository(){for(Path p=Path.of("").toAbsolutePath();p!=null;p=p.getParent())if(Files.isRegularFile(p.resolve("fixtures/fonts/Roboto-Regular.ttf")))return p;throw new IllegalStateException("Repository fixtures unavailable");}
    static Path font(String name){return repository().resolve("fixtures/fonts/"+name);}
    static Path cjk(){return repository().resolve("java-renderer/compatibility/fonts/ReactPdfTestCJK-Regular.ttf");}

    @Test void selectsRegisteredWeightsAndNeverSynthesizesItalic() throws Exception {
        var fonts=FontRegistry.builder().register("Roboto",font("Roboto-Regular.ttf"))
            .register("Roboto",500,false,font("Roboto-Medium.ttf")).register("Roboto",700,false,font("Roboto-Bold.ttf")).build();
        assertEquals("Roboto",fonts.defaultFamily());
        assertEquals(500,fonts.resolve("Roboto",450,false).weight());
        assertEquals(400,fonts.resolve("Roboto",300,false).weight());
        assertEquals(700,fonts.resolve("Roboto",600,false).weight());
        assertThrows(IllegalArgumentException.class,()->fonts.resolve("Roboto",400,true));
        assertThrows(IllegalArgumentException.class,()->fonts.resolve("unknown",400,false));
    }
    @Test void fallbackCoversWholeGraphemeAndMissingGlyphFailsExplicitly() throws Exception {
        var fonts=FontRegistry.builder().register("Latin",font("Roboto-Regular.ttf")).register("CJK",cjk()).fallback("CJK").build();
        assertEquals("Latin",fonts.select("Latin",400,false,"A").family());
        assertEquals("CJK",fonts.select("Latin",400,false,"中").family());
        assertThrows(MissingGlyphException.class,()->fonts.select("Latin",400,false,"😀"));
        assertThrows(MissingGlyphException.class,()->fonts.select("Latin",400,false,"中\u0301"));
    }
    @Test void registryAndProgramsOwnTheirBytesAndSubsetMapsActualGids() throws Exception {
        byte[] source=Files.readAllBytes(font("Roboto-Regular.ttf"));
        var builder=FontRegistry.builder().register("Roboto",source);
        var registry=builder.build();
        java.util.Arrays.fill(source,(byte)0);
        builder.register("Bold",font("Roboto-Bold.ttf"));
        assertEquals(1,registry.fonts().size());
        var program=registry.fonts().get(0);
        byte[] exposed=program.data();exposed[0]=42;
        assertNotEquals(42,program.data()[0]);
        assertEquals(2048,program.unitsPerEm());
        assertEquals(37,program.glyphId('A'));
        assertEquals(0,program.glyphId(0x10ffff));
        assertTrue(program.subsetGlyphs(Set.of(446)).originalToSubsetGlyphIds().containsKey(446));
        assertThrows(UnsupportedOperationException.class,()->registry.fonts().clear());
    }
    @Test void rejectsAmbiguousAndIncompleteRegistrations() throws Exception {
        assertThrows(IllegalStateException.class,()->FontRegistry.builder().build());
        assertThrows(IllegalArgumentException.class,()->FontRegistry.builder().register("x",font("Roboto-Regular.ttf")).register("x",font("Roboto-Bold.ttf")));
        assertThrows(IllegalArgumentException.class,()->FontRegistry.builder().register("x",font("Roboto-Regular.ttf")).fallback("missing").build());
        assertThrows(IllegalArgumentException.class,()->FontRegistry.builder().register("x",1001,false,font("Roboto-Regular.ttf")));
    }
}

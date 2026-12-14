package cn.lihongjie.pdf.infra.shaping;

import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class HarfBuzzShaperTest {
    private byte[] roboto() throws Exception {
        return Files.readAllBytes(Path.of(System.getProperty("shaping.test.font")));
    }
    public static final class VersionProbe {
        public static void main(String[] args) { System.out.println(HarfBuzzShaper.runtimeVersion()); }
    }
    @Test void runtimeVersionMismatchFailsBeforeShaping() throws Exception {
        java.util.ArrayList<String> command = new java.util.ArrayList<>(List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "--enable-native-access=ALL-UNNAMED", "-Dcn.lihongjie.pdf.harfbuzz.expectedVersion=0.0.0"));
        String library = System.getProperty("cn.lihongjie.pdf.harfbuzz.library");
        if (library != null) command.add("-Dcn.lihongjie.pdf.harfbuzz.library=" + library);
        command.addAll(List.of("-cp", System.getProperty("surefire.test.class.path", System.getProperty("java.class.path")),
                VersionProbe.class.getName()));
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        boolean completed = process.waitFor(10, java.util.concurrent.TimeUnit.SECONDS);
        if (!completed) process.destroyForcibly();
        assertTrue(completed, "Version probe must terminate promptly");
        String output = new String(process.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        assertNotEquals(0, process.exitValue());
        assertTrue(output.contains("HarfBuzz version mismatch: expected 0.0.0"), output);
    }
    @Test void exposesActualVersionAndFontUnitMetrics() throws Exception {
        System.out.println("Actual official HarfBuzz runtime: " + HarfBuzzShaper.runtimeVersion());
        try (HarfBuzzShaper shaper = new HarfBuzzShaper(roboto())) {
            ShapeResult result = shaper.shape("abc");
            assertEquals(HarfBuzzShaper.runtimeVersion(), result.engineVersion());
            assertEquals(2048, result.unitsPerEm());
            assertEquals(List.of(0, 1, 2), result.glyphs().stream().map(Glyph::cluster).toList());
            assertTrue(result.glyphs().stream().allMatch(g -> g.glyphId() > 0 && g.xAdvance() > 0 && g.yAdvance() == 0));
            assertThrows(UnsupportedOperationException.class, () -> result.glyphs().clear());
        }
    }
    @Test void officialFeaturesControlLigaturesAndKerning() throws Exception {
        try (HarfBuzzShaper shaper = new HarfBuzzShaper(roboto())) {
            ShapeResult ligature = shaper.shape("ffi");
            ShapeResult separate = shaper.shape("ffi", ShapeOptions.DEFAULT.withFeatures("liga=0"));
            assertEquals(1, ligature.glyphs().size());
            assertEquals(3, separate.glyphs().size());
            assertEquals(0, ligature.glyphs().get(0).cluster());
            int kerned = shaper.shape("AV").glyphs().stream().mapToInt(Glyph::xAdvance).sum();
            int unkerned = shaper.shape("AV", ShapeOptions.DEFAULT.withFeatures("kern=0"))
                    .glyphs().stream().mapToInt(Glyph::xAdvance).sum();
            assertTrue(kerned < unkerned, "Roboto AV must exercise native kerning");
        }
    }
    @Test void clustersUseUtf16AndNeverSplitSurrogatePairs() throws Exception {
        try (HarfBuzzShaper shaper = new HarfBuzzShaper(roboto())) {
            assertEquals(List.of(0, 1, 3), shaper.shape("A\uD83D\uDE00B").glyphs().stream().map(Glyph::cluster).toList());
            assertEquals(0, shaper.shape("a\u0301").glyphs().get(0).cluster());
            assertEquals(List.of(), shaper.shape("").glyphs());
            assertThrows(IllegalArgumentException.class, () -> shaper.shape("\uD83D"));
            assertThrows(IllegalArgumentException.class, () -> shaper.shape("\uDE00"));
        }
    }
    @Test void explicitScriptLanguageDirectionAndVerticalPositions() throws Exception {
        try (HarfBuzzShaper shaper = new HarfBuzzShaper(roboto())) {
            ShapeOptions rtl = new ShapeOptions(Direction.RTL, "Latn", "en", List.of());
            assertEquals(List.of(2, 1, 0), shaper.shape("abc", rtl).glyphs().stream().map(Glyph::cluster).toList());
            ShapeOptions vertical = new ShapeOptions(Direction.TTB, "Latn", "en", List.of());
            assertTrue(shaper.shape("abc", vertical).glyphs().stream().allMatch(g -> g.xAdvance() == 0 && g.yAdvance() < 0));
        }
    }
    @Test void invalidInputsFailAndBuffersRemainUsable() throws Exception {
        assertThrows(IllegalArgumentException.class, () -> new HarfBuzzShaper(new byte[]{1, 2, 3}));
        assertThrows(IllegalArgumentException.class, () -> new HarfBuzzShaper(roboto(), 10));
        assertThrows(IllegalArgumentException.class, () -> new ShapeOptions(Direction.AUTO, "bad", null, List.of()));
        try (HarfBuzzShaper shaper = new HarfBuzzShaper(roboto())) {
            assertThrows(IllegalArgumentException.class, () -> shaper.shape("abc", ShapeOptions.DEFAULT.withFeatures("not_a_feature")));
            assertEquals(3, shaper.shape("abc").glyphs().size());
        }
    }
    @Test void fontBytesAreCopiedAndLifetimeIsExplicit() throws Exception {
        byte[] bytes = roboto();
        HarfBuzzShaper shaper = new HarfBuzzShaper(bytes);
        java.util.Arrays.fill(bytes, (byte)0);
        assertEquals(3, shaper.shape("abc").glyphs().size());
        shaper.close(); shaper.close();
        assertThrows(IllegalStateException.class, () -> shaper.shape("abc"));
        assertThrows(IllegalStateException.class, shaper::unitsPerEm);
    }
    @Test void threadConfinementAndRepeatedLifetimes() throws Exception {
        try (HarfBuzzShaper shaper = new HarfBuzzShaper(roboto())) {
            AtomicReference<Throwable> error = new AtomicReference<>();
            Thread thread = new Thread(() -> { try { shaper.shape("abc"); } catch (Throwable failure) { error.set(failure); } });
            thread.start(); thread.join();
            assertInstanceOf(IllegalStateException.class, error.get());
        }
        byte[] bytes = roboto();
        for (int i = 0; i < 100; i++) try (HarfBuzzShaper shaper = new HarfBuzzShaper(bytes)) {
            assertEquals(1, shaper.shape("ffi").glyphs().size());
        }
    }
    @Test void arabicContextualShapingUsesPinnedRepositoryFont() throws Exception {
        Path font = Path.of(System.getProperty("shaping.test.font")).resolveSibling("NotoSansArabic-Regular.ttf");
        byte[] bytes = Files.readAllBytes(font);
        assertEquals("90f50de40af560ad55f2fcf460af8205f842b534b057bd8b8bcf7d3e10d3223a",
                java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes)),
                "Arabic reference fixture must remain pinned");
        ShapeOptions arabic = new ShapeOptions(Direction.RTL, "Arab", "ar", List.of());
        try (HarfBuzzShaper shaper = new HarfBuzzShaper(bytes)) {
            ShapeResult result = shaper.shape("سلام", arabic);
            assertEquals(List.of(3, 1, 0), result.glyphs().stream().map(Glyph::cluster).toList());
            assertTrue(result.glyphs().stream().allMatch(g -> g.glyphId() != 0));
            assertNotEquals(shaper.shape("س", arabic).glyphs().get(0).glyphId(),
                    result.glyphs().get(2).glyphId(), "Connected Arabic must use contextual glyph substitution");
        }
    }
}

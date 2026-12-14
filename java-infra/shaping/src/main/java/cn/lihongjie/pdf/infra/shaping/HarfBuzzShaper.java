package cn.lihongjie.pdf.infra.shaping;

import java.lang.foreign.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import static cn.lihongjie.pdf.infra.shaping.NativeHarfBuzz.*;

/**
 * Experimental, thread-confined capability wrapping official HarfBuzz. Each call
 * shapes one pre-itemized run; it does not break paragraphs, resolve bidi, choose
 * fallback fonts, or convert font units to PDF coordinates.
 */
public final class HarfBuzzShaper implements AutoCloseable {
    private final Thread owner = Thread.currentThread();
    private MemorySegment font;
    private final int unitsPerEm;

    public HarfBuzzShaper(byte[] fontData) { this(fontData, 0); }

    /** faceIndex selects a font face in a font collection. Input bytes are copied by HarfBuzz. */
    public HarfBuzzShaper(byte[] fontData, int faceIndex) {
        Objects.requireNonNull(fontData);
        if (fontData.length == 0 || faceIndex < 0) throw new IllegalArgumentException("Empty font or negative face index");
        // Resolve and validate the native runtime before entering cleanup paths.
        runtimeVersion();
        MemorySegment blob = null, face = null, createdFont = null;
        int upem;
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment data = arena.allocateFrom(ValueLayout.JAVA_BYTE, fontData);
            // HB_MEMORY_MODE_DUPLICATE=0: native lifetime is independent of the Java arena.
            blob = (MemorySegment) invoke("hb_blob_create_or_fail", FunctionDescriptor.of(ADDRESS,
                    ADDRESS, INT, INT, ADDRESS, ADDRESS), data, fontData.length, 0, MemorySegment.NULL, MemorySegment.NULL);
            requirePointer(blob, "blob");
            face = (MemorySegment) invoke("hb_face_create", FunctionDescriptor.of(ADDRESS, ADDRESS, INT), blob, faceIndex);
            requirePointer(face, "face");
            int faceCount = (int) invoke("hb_face_count", FunctionDescriptor.of(INT, ADDRESS), blob);
            int glyphCount = (int) invoke("hb_face_get_glyph_count", FunctionDescriptor.of(INT, ADDRESS), face);
            upem = (int) invoke("hb_face_get_upem", FunctionDescriptor.of(INT, ADDRESS), face);
            if (faceIndex >= faceCount || glyphCount <= 0 || upem <= 0)
                throw new IllegalArgumentException("Invalid font data or face index");
            createdFont = pointer("hb_font_create", face);
            requirePointer(createdFont, "font");
            invoke("hb_ot_font_set_funcs", FunctionDescriptor.ofVoid(ADDRESS), createdFont);
            invoke("hb_font_set_scale", FunctionDescriptor.ofVoid(ADDRESS, INT, INT), createdFont, upem, upem);
            font = createdFont;
            unitsPerEm = upem;
        } catch (RuntimeException | Error failure) {
            destroy("hb_font_destroy", createdFont);
            throw failure;
        } finally {
            destroy("hb_face_destroy", face);
            destroy("hb_blob_destroy", blob);
        }
    }

    public static String runtimeVersion() { return NativeHarfBuzz.VERSION; }
    public int unitsPerEm() { check(); return unitsPerEm; }
    public ShapeResult shape(String text) { return shape(text, ShapeOptions.DEFAULT); }

    public ShapeResult shape(String text, ShapeOptions options) {
        check(); Objects.requireNonNull(text); Objects.requireNonNull(options);
        validateUtf16(text);
        MemorySegment buffer = null;
        try (Arena arena = Arena.ofConfined()) {
            buffer = pointer("hb_buffer_create"); requirePointer(buffer, "buffer");
            MemorySegment input = arena.allocateFrom(ValueLayout.JAVA_CHAR, text.toCharArray());
            invoke("hb_buffer_add_utf16", FunctionDescriptor.ofVoid(ADDRESS, ADDRESS, INT, INT, INT),
                    buffer, input, text.length(), 0, text.length());
            if (options.direction() != Direction.AUTO)
                invoke("hb_buffer_set_direction", FunctionDescriptor.ofVoid(ADDRESS, INT), buffer, options.direction().nativeValue());
            if (options.script() != null) {
                MemorySegment script = arena.allocateFrom(options.script());
                int tag = (int) invoke("hb_script_from_string", FunctionDescriptor.of(INT, ADDRESS, INT), script, -1);
                invoke("hb_buffer_set_script", FunctionDescriptor.ofVoid(ADDRESS, INT), buffer, tag);
            }
            if (options.language() != null) {
                MemorySegment language = (MemorySegment) invoke("hb_language_from_string",
                        FunctionDescriptor.of(ADDRESS, ADDRESS, INT), arena.allocateFrom(options.language()), -1);
                invoke("hb_buffer_set_language", FunctionDescriptor.ofVoid(ADDRESS, ADDRESS), buffer, language);
            }
            invoke("hb_buffer_guess_segment_properties", FunctionDescriptor.ofVoid(ADDRESS), buffer);
            MemorySegment features = features(options.features(), arena);
            invoke("hb_shape", FunctionDescriptor.ofVoid(ADDRESS, ADDRESS, ADDRESS, INT), font, buffer,
                    features, options.features().size());
            int success = (int) invoke("hb_buffer_allocation_successful", FunctionDescriptor.of(INT, ADDRESS), buffer);
            if (success == 0) throw new IllegalStateException("HarfBuzz buffer allocation failed");
            MemorySegment count = arena.allocate(INT);
            MemorySegment infos = (MemorySegment) invoke("hb_buffer_get_glyph_infos",
                    FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS), buffer, count);
            int n = count.get(INT, 0);
            MemorySegment positions = (MemorySegment) invoke("hb_buffer_get_glyph_positions",
                    FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS), buffer, count);
            if (count.get(INT, 0) != n || n < 0) throw new IllegalStateException("Inconsistent HarfBuzz glyph arrays");
            if (n == 0) return new ShapeResult(runtimeVersion(), unitsPerEm, List.of());
            requirePointer(infos, "glyph infos"); requirePointer(positions, "glyph positions");
            infos = infos.reinterpret(Math.multiplyExact((long)n, GLYPH_INFO.byteSize()));
            positions = positions.reinterpret(Math.multiplyExact((long)n, GLYPH_POSITION.byteSize()));
            List<Glyph> glyphs = new ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                long info = i * GLYPH_INFO.byteSize(), position = i * GLYPH_POSITION.byteSize();
                glyphs.add(new Glyph(infos.get(INT, info), infos.get(INT, info + 8),
                        positions.get(INT, position), positions.get(INT, position + 4),
                        positions.get(INT, position + 8), positions.get(INT, position + 12)));
            }
            return new ShapeResult(runtimeVersion(), unitsPerEm, glyphs);
        } finally { destroy("hb_buffer_destroy", buffer); }
    }

    private static MemorySegment features(List<String> strings, Arena arena) {
        if (strings.isEmpty()) return MemorySegment.NULL;
        MemorySegment values = arena.allocate(FEATURE, strings.size());
        for (int i = 0; i < strings.size(); i++) {
            int valid = (int) invoke("hb_feature_from_string", FunctionDescriptor.of(INT, ADDRESS, INT, ADDRESS),
                    arena.allocateFrom(strings.get(i)), -1, values.asSlice(i * FEATURE.byteSize(), FEATURE.byteSize()));
            if (valid == 0) throw new IllegalArgumentException("Invalid HarfBuzz feature: " + strings.get(i));
        }
        return values;
    }
    private static void validateUtf16(String value) {
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (Character.isHighSurrogate(ch)) {
                if (++i >= value.length() || !Character.isLowSurrogate(value.charAt(i)))
                    throw new IllegalArgumentException("Unpaired UTF-16 high surrogate");
            } else if (Character.isLowSurrogate(ch)) throw new IllegalArgumentException("Unpaired UTF-16 low surrogate");
        }
    }
    private void check() {
        if (Thread.currentThread() != owner) throw new IllegalStateException("HarfBuzzShaper is thread-confined");
        if (font == null) throw new IllegalStateException("HarfBuzzShaper is closed");
    }
    @Override public void close() {
        if (Thread.currentThread() != owner) throw new IllegalStateException("HarfBuzzShaper is thread-confined");
        if (font != null) { destroy("hb_font_destroy", font); font = null; }
    }
}

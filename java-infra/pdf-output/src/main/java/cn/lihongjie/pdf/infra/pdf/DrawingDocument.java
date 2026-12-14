package cn.lihongjie.pdf.infra.pdf;

import java.awt.Color;
import java.util.List;
import java.util.Objects;

/** Backend-neutral drawing instructions. All coordinates use points and a page-top-left origin. */
public record DrawingDocument(String title, String author, List<Page> pages) {
    public DrawingDocument {
        pages = List.copyOf(pages);
        if (pages.isEmpty()) throw new IllegalArgumentException("Document needs at least one page");
    }

    public record Font(String id, byte[] data) {
        public Font { Objects.requireNonNull(id); data = data.clone(); if (data.length == 0) throw new IllegalArgumentException("Empty font"); }
        @Override public byte[] data() { return data.clone(); }
    }

    public record Page(float width, float height, Color background, List<Operation> operations) {
        public Page { positive(width); positive(height); operations = List.copyOf(operations); opaque(background); }
    }

    public sealed interface Operation permits Box, Text, Image { }

    public record Edges(float top, float right, float bottom, float left) {
        public Edges { nonnegative(top); nonnegative(right); nonnegative(bottom); nonnegative(left); }
        public static Edges all(float value) { return new Edges(value,value,value,value); }
    }

    public record Box(float x,float y,float width,float height,Color background,Edges borders,Color borderColor) implements Operation {
        public Box { finite(x); finite(y); nonnegative(width); nonnegative(height); Objects.requireNonNull(borders); opaque(background); opaque(borderColor); }
    }

    /** A shaped glyph at its final baseline origin. unicode is emitted once per cluster, empty on its other glyphs. */
    public record Glyph(int glyphId,String unicode,float x,float baseline) {
        public Glyph {
            if (glyphId <= 0 || glyphId > 65535) throw new IllegalArgumentException("Missing or invalid glyph: " + glyphId);
            validateUnicode(unicode); finite(x); finite(baseline);
        }
    }

    public record Text(Font font,float fontSize,Color color,List<Glyph> glyphs) implements Operation {
        public Text { Objects.requireNonNull(font); positive(fontSize); opaque(color); Objects.requireNonNull(color); glyphs = List.copyOf(glyphs); }
    }

    public record Image(float x,float y,float width,float height,byte[] data) implements Operation {
        public Image { finite(x); finite(y); nonnegative(width); nonnegative(height); data=data.clone(); if(data.length==0) throw new IllegalArgumentException("Empty image"); }
        @Override public byte[] data() { return data.clone(); }
    }

    static void validateUnicode(String value) {
        Objects.requireNonNull(value);
        for(int i=0;i<value.length();i++) {
            char ch=value.charAt(i);
            if(Character.isHighSurrogate(ch)) {
                if(++i>=value.length() || !Character.isLowSurrogate(value.charAt(i))) throw new IllegalArgumentException("Unpaired UTF-16 high surrogate");
            } else if(Character.isLowSurrogate(ch)) throw new IllegalArgumentException("Unpaired UTF-16 low surrogate");
        }
    }
    private static void opaque(Color c) { if(c!=null && c.getAlpha()!=255) throw new IllegalArgumentException("Only opaque colors supported"); }
    private static void finite(float n) { if(!Float.isFinite(n)) throw new IllegalArgumentException("Coordinate must be finite"); }
    private static void nonnegative(float n) { finite(n); if(n<0) throw new IllegalArgumentException("Size must be nonnegative"); }
    private static void positive(float n) { finite(n); if(n<=0) throw new IllegalArgumentException("Size must be positive"); }
}

package cn.lihongjie.pdf.infra.fontregistry;

/** The requested grapheme cannot be represented by one registered fallback face. */
public final class MissingGlyphException extends IllegalArgumentException {
    public MissingGlyphException(String message){super(message);}
}

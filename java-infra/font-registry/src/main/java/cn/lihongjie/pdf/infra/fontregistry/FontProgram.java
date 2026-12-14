package cn.lihongjie.pdf.infra.fontregistry;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import org.apache.fontbox.ttf.TTFParser;
import org.apache.pdfbox.io.RandomAccessReadBuffer;
import cn.lihongjie.pdf.infra.font.FontBoxFontFace;
import cn.lihongjie.pdf.infra.font.FontSubset;

/** Immutable original font bytes, nominal cmap and raw font-unit metrics. */
public final class FontProgram {
    private final String family, id;
    private final int weight, unitsPerEm, ascent, descent, lineGap;
    private final boolean italic;
    private final byte[] data;
    private final Map<Integer,Integer> cmap;

    FontProgram(String family,int weight,boolean italic,byte[] input) throws IOException {
        this.family=family;this.weight=weight;this.italic=italic;this.data=input.clone();
        try(var face=FontBoxFontFace.open(data)) {
            unitsPerEm=face.unitsPerEm();ascent=face.ascent();descent=face.descent();lineGap=face.lineGap();
        }
        Map<Integer,Integer> characters=new HashMap<>();
        try(var reader=new RandomAccessReadBuffer(data);var font=new TTFParser().parse(reader)) {
            var lookup=font.getUnicodeCmapLookup(false);
            if(lookup==null)throw new IOException("Font has no Unicode cmap: "+family);
            for(int gid=1;gid<font.getNumberOfGlyphs();gid++) {
                List<Integer> codes=lookup.getCharCodes(gid);
                if(codes!=null)for(int cp:codes)characters.put(cp,gid);
            }
        }
        cmap=Map.copyOf(characters);
        try {id=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));}
        catch(NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}
    }
    public String id(){return id;}
    public String family(){return family;}
    public int weight(){return weight;}
    public boolean italic(){return italic;}
    public byte[] data(){return data.clone();}
    public int unitsPerEm(){return unitsPerEm;}
    public int ascent(){return ascent;}
    /** Signed hhea descender, normally negative, in original font units. */
    public int descent(){return descent;}
    public int lineGap(){return lineGap;}
    public int glyphId(int codePoint){
        if(!Character.isValidCodePoint(codePoint)||codePoint>=0xd800&&codePoint<=0xdfff)throw new IllegalArgumentException("Not a Unicode scalar");
        return cmap.getOrDefault(codePoint,0);
    }
    public boolean covers(String text){
        if(text.codePoints().allMatch(cp->glyphId(cp)!=0))return true;
        // HarfBuzz can canonically compose a grapheme before glyph mapping.
        // Select that face without replacing the original source text: shaping
        // still checks for .notdef and ToUnicode retains the original cluster.
        String composed=java.text.Normalizer.normalize(text,java.text.Normalizer.Form.NFC);
        return composed.codePoints().allMatch(cp->glyphId(cp)!=0);
    }
    public FontSubset subsetGlyphs(Set<Integer> glyphs) throws IOException {
        try(var face=FontBoxFontFace.open(data)){return face.subsetGlyphs(glyphs);}
    }
}

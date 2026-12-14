package cn.lihongjie.pdf.infra.pdf;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import org.apache.fontbox.ttf.TTFParser;
import org.apache.pdfbox.cos.*;
import org.apache.pdfbox.io.RandomAccessReadBuffer;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.common.*;
import org.apache.pdfbox.pdmodel.font.*;

/** Capability probe: positioned TrueType glyphs with explicit text mapping, not a document renderer. */
public final class GlyphPdfWriter {
    /** Positions/advances are font units; unicode is the source cluster, possibly multiple characters. */
    public record Glyph(int glyphId, String unicode, int advance, int xOffset, int yOffset) {
        public Glyph {
            Objects.requireNonNull(unicode);
            if (glyphId <= 0 || glyphId > 65535) throw new IllegalArgumentException("Invalid or missing glyph");
            if (unicode.isEmpty()) throw new IllegalArgumentException("Empty cluster mappings are not yet supported");
            for (int i = 0; i < unicode.length(); i++) {
                char ch = unicode.charAt(i);
                if (Character.isHighSurrogate(ch)) {
                    if (++i >= unicode.length() || !Character.isLowSurrogate(unicode.charAt(i)))
                        throw new IllegalArgumentException("Unpaired UTF-16 high surrogate");
                } else if (Character.isLowSurrogate(ch)) throw new IllegalArgumentException("Unpaired UTF-16 low surrogate");
            }
        }
    }

    /** Full-font embedding prototype. The caller must supply a font whose embedding rights permit this. */
    public byte[] write(byte[] fontData, List<Glyph> input, float fontSize) throws IOException {
        Objects.requireNonNull(fontData);
        List<Glyph> glyphs = List.copyOf(input);
        if (glyphs.isEmpty() || glyphs.size() > 65534) throw new IllegalArgumentException("Require 1..65534 glyphs");
        if (!Float.isFinite(fontSize) || fontSize <= 0) throw new IllegalArgumentException("Invalid font size");
        try (var inputData = new RandomAccessReadBuffer(fontData);
             var font = new TTFParser(true).parse(inputData); var pdf = new PDDocument()) {
            int upem = font.getUnitsPerEm();
            if (upem <= 0) throw new IllegalArgumentException("Font unitsPerEm must be positive");
            if (font.getOS2Windows() != null && (font.getOS2Windows().getFsType() & 0x0202) != 0)
                throw new IllegalArgumentException("Font embedding permission is restricted");
            for (var glyph : glyphs) if (glyph.glyphId() >= font.getNumberOfGlyphs())
                throw new IllegalArgumentException("Glyph ID outside font: " + glyph.glyphId());

            var descriptorDictionary = new COSDictionary();
            descriptorDictionary.setItem(COSName.TYPE, COSName.FONT_DESC);
            var descriptor = new PDFontDescriptor(descriptorDictionary);
            String name = font.getNaming().getPostScriptName();
            descriptor.setFontName(name);
            descriptor.setFlags(4);
            descriptor.setAscent(font.getHorizontalHeader().getAscender() * 1000f / upem);
            descriptor.setDescent(font.getHorizontalHeader().getDescender() * 1000f / upem);
            descriptor.setCapHeight(descriptor.getAscent());
            descriptor.setStemV(80);
            descriptor.setItalicAngle(font.getPostScript().getItalicAngle());
            var bounds = font.getFontBBox();
            // FontBox getFontBBox already normalizes to 1000 units/em.
            descriptor.setFontBoundingBox(new PDRectangle(bounds.getLowerLeftX(),
                bounds.getLowerLeftY(), bounds.getWidth(), bounds.getHeight()));
            var fontFile = stream(pdf, fontData);
            fontFile.getCOSObject().setInt(COSName.LENGTH1, fontData.length);
            descriptor.setFontFile2(fontFile);

            var descendant = new COSDictionary();
            descendant.setItem(COSName.TYPE, COSName.FONT);
            descendant.setItem(COSName.SUBTYPE, COSName.CID_FONT_TYPE2);
            descendant.setName(COSName.BASE_FONT, name);
            var info = new COSDictionary();
            info.setString(COSName.REGISTRY, "Adobe"); info.setString(COSName.ORDERING, "Identity"); info.setInt(COSName.SUPPLEMENT, 0);
            descendant.setItem(COSName.CIDSYSTEMINFO, info);
            descendant.setItem(COSName.FONT_DESC, descriptor);
            var widths = new COSArray(); var values = new COSArray(); widths.add(COSInteger.ONE); widths.add(values);
            byte[] gidMap = new byte[(glyphs.size() + 1) * 2];
            for (int i = 0; i < glyphs.size(); i++) {
                int gid = glyphs.get(i).glyphId();
                gidMap[2 * (i + 1)] = (byte)(gid >>> 8); gidMap[2 * (i + 1) + 1] = (byte)gid;
                values.add(new COSFloat(font.getAdvanceWidth(gid) * 1000f / upem));
            }
            descendant.setItem(COSName.W, widths);
            descendant.setItem(COSName.CID_TO_GID_MAP, stream(pdf, gidMap));
            var type0 = new COSDictionary();
            type0.setItem(COSName.TYPE, COSName.FONT); type0.setItem(COSName.SUBTYPE, COSName.TYPE0);
            type0.setName(COSName.BASE_FONT, name); type0.setName(COSName.ENCODING, "Identity-H");
            var descendants = new COSArray(); descendants.add(descendant); type0.setItem(COSName.DESCENDANT_FONTS, descendants);
            type0.setItem(COSName.TO_UNICODE, stream(pdf, cmap(glyphs).getBytes(StandardCharsets.US_ASCII)));
            var pdFont = new PDType0Font(type0);
            var page = new PDPage(PDRectangle.A4); pdf.addPage(page);
            var resources = new PDResources(); page.setResources(resources);
            COSName fontKey = resources.add(pdFont);
            // Explicit glyph origins preserve shaping advances and offsets. ToUnicode preserves clusters.
            var content = new StringBuilder();
            long advance = 0;
            for (int i = 0; i < glyphs.size(); i++) {
                var glyph = glyphs.get(i);
                double scale = (double)fontSize / upem;
                float x = (float)(40 + (advance + glyph.xOffset()) * scale);
                float y = (float)(760 + glyph.yOffset() * scale);
                if (!Float.isFinite(x) || !Float.isFinite(y)) throw new IllegalArgumentException("Glyph position overflows PDF coordinates");
                content.append(String.format(Locale.ROOT, "BT /%s %.4f Tf 1 0 0 1 %.4f %.4f Tm <%04X> Tj ET\n",
                    fontKey.getName(), fontSize, x, y, i + 1));
                advance += glyph.advance();
            }
            page.setContents(stream(pdf, content.toString().getBytes(StandardCharsets.US_ASCII)));
            var result = new ByteArrayOutputStream(); pdf.save(result); return result.toByteArray();
        }
    }

    private static PDStream stream(PDDocument pdf, byte[] bytes) throws IOException {
        var stream = new PDStream(pdf);
        try (var out = stream.createOutputStream(COSName.FLATE_DECODE)) { out.write(bytes); }
        return stream;
    }

    private static String cmap(List<Glyph> glyphs) {
        var out = new StringBuilder("/CIDInit /ProcSet findresource begin\n12 dict begin\nbegincmap\n/CIDSystemInfo << /Registry (Adobe) /Ordering (UCS) /Supplement 0 >> def\n/CMapName /GlyphClusters def\n/CMapType 2 def\n1 begincodespacerange\n<0000> <FFFF>\nendcodespacerange\n");
        for (int start = 0; start < glyphs.size(); start += 100) {
            int end = Math.min(start + 100, glyphs.size());
            out.append(end - start).append(" beginbfchar\n");
            for (int i = start; i < end; i++) {
                String unicode = java.util.HexFormat.of().withUpperCase().formatHex(glyphs.get(i).unicode().getBytes(StandardCharsets.UTF_16BE));
                out.append(String.format(Locale.ROOT, "<%04X> <%s>\n", i + 1, unicode));
            }
            out.append("endbfchar\n");
        }
        return out.append("endcmap\nCMapName currentdict /CMap defineresource pop\nend\nend\n").toString();
    }
}

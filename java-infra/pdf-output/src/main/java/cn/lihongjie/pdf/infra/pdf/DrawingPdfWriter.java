package cn.lihongjie.pdf.infra.pdf;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.awt.geom.PathIterator;
import java.util.*;
import org.apache.fontbox.ttf.TTFParser;
import org.apache.pdfbox.cos.*;
import org.apache.pdfbox.io.RandomAccessReadBuffer;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.common.*;
import org.apache.pdfbox.pdmodel.font.*;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import cn.lihongjie.pdf.infra.font.FontBoxFontFace;

/** Multi-page output of positioned glyphs, boxes and images; font subsetting happens after layout. */
public final class DrawingPdfWriter {
    private record Mapping(int gid,String unicode) { }
    private static final class FontUse {
        final DrawingDocument.Font font;
        final Map<Mapping,Integer> codes = new LinkedHashMap<>();
        final Set<Integer> glyphIds = new HashSet<>();
        final Set<Integer> auxiliaryGlyphIds = new HashSet<>();
        final Map<Integer,String> auxiliaryOutlines = new HashMap<>();
        int unitsPerEm;
        PDType0Font embedded;
        FontUse(DrawingDocument.Font font) { this.font=font; }
        void add(DrawingDocument.Glyph glyph) {
            glyphIds.add(glyph.glyphId());
            if(glyph.unicode().isEmpty()) {auxiliaryGlyphIds.add(glyph.glyphId());return;}
            Mapping key=new Mapping(glyph.glyphId(),glyph.unicode());
            if(!codes.containsKey(key)) {
                if(codes.size()>=65534) throw new IllegalArgumentException("Too many unique glyph mappings in font: "+font.id());
                codes.put(key,codes.size()+1);
            }
        }
    }

    public byte[] write(DrawingDocument input) throws IOException {
        Objects.requireNonNull(input);
        Map<String,FontUse> fonts=new LinkedHashMap<>();
        for(var page:input.pages()) for(var operation:page.operations()) if(operation instanceof DrawingDocument.Text text && !text.glyphs().isEmpty()) {
            FontUse use=fonts.computeIfAbsent(text.font().id(),ignored->new FontUse(text.font()));
            if(use.font!=text.font() && !Arrays.equals(use.font.data(),text.font().data())) throw new IllegalArgumentException("Font ID maps to different font bytes: "+text.font().id());
            for(var glyph:text.glyphs()) use.add(glyph);
        }
        try(var pdf=new PDDocument()) {
            pdf.getDocumentInformation().setProducer("react-pdf-java");
            if(input.title()!=null) pdf.getDocumentInformation().setTitle(input.title());
            if(input.author()!=null) pdf.getDocumentInformation().setAuthor(input.author());
            for(var use:fonts.values()) embed(pdf,use);
            for(var page:input.pages()) {
                var target=new PDPage(new PDRectangle(page.width(),page.height())); pdf.addPage(target);
                target.setResources(new PDResources());
                Map<String,COSName> names=new HashMap<>();
                for(var operation:page.operations()) if(operation instanceof DrawingDocument.Text text && !text.glyphs().isEmpty())
                    names.computeIfAbsent(text.font().id(),id->target.getResources().add(fonts.get(id).embedded));
                var commands=new StringBuilder();
                if(page.background()!=null) rectangle(commands,0,0,page.width(),page.height(),page.background(),page.height());
                for(var op:page.operations()) {
                    if(op instanceof DrawingDocument.Box box) box(commands,box,page.height());
                    else if(op instanceof DrawingDocument.Text text && !text.glyphs().isEmpty()) {
                        FontUse use=fonts.get(text.font().id()); color(commands,text.color());
                        for(var glyph:text.glyphs()) {
                            // Only one glyph carries each logical source cluster. Its auxiliary
                            // marks are paths: empty ToUnicode mappings produce NULs in readers.
                            if(glyph.unicode().isEmpty()) {
                                double scale=(double)text.fontSize()/use.unitsPerEm;
                                commands.append(String.format(Locale.ROOT,"q %.8f 0 0 %.8f %.5f %.5f cm\n",scale,scale,glyph.x(),page.height()-glyph.baseline()));
                                commands.append(use.auxiliaryOutlines.get(glyph.glyphId())).append("f Q\n");
                                continue;
                            }
                            int code=use.codes.get(new Mapping(glyph.glyphId(),glyph.unicode()));
                            commands.append(String.format(Locale.ROOT,"BT /%s %.5f Tf 1 0 0 1 %.5f %.5f Tm <%04X> Tj ET\n",
                                names.get(text.font().id()).getName(),text.fontSize(),glyph.x(),page.height()-glyph.baseline(),code));
                        }
                    } else if(op instanceof DrawingDocument.Image image && image.width()>0 && image.height()>0) {
                        PDImageXObject picture=PDImageXObject.createFromByteArray(pdf,image.data(),"image");
                        COSName name=target.getResources().add(picture);
                        commands.append(String.format(Locale.ROOT,"q %.5f 0 0 %.5f %.5f %.5f cm /%s Do Q\n",
                            image.width(),image.height(),image.x(),page.height()-image.y()-image.height(),name.getName()));
                    }
                }
                target.setContents(stream(pdf,commands.toString().getBytes(StandardCharsets.US_ASCII)));
            }
            var output=new ByteArrayOutputStream(); pdf.save(output); return output.toByteArray();
        }
    }

    private static void embed(PDDocument pdf,FontUse use) throws IOException {
        byte[] subset; Map<Integer,Integer> gidMap;
        try(var face=FontBoxFontFace.open(use.font.data())) {
            var result=face.subsetGlyphs(use.glyphIds); subset=result.data(); gidMap=result.originalToSubsetGlyphIds();
        }
        try(var input=new RandomAccessReadBuffer(subset);var face=new TTFParser(true).parse(input)) {
            int upem=face.getUnitsPerEm(); if(upem<=0) throw new IllegalArgumentException("Invalid font unitsPerEm");
            use.unitsPerEm=upem;
            for(int oldGid:use.auxiliaryGlyphIds) {
                var path=face.getGlyph().getGlyph(gidMap.get(oldGid)).getPath();
                use.auxiliaryOutlines.put(oldGid,path(path.getPathIterator(null)));
            }
            String name=face.getNaming().getPostScriptName();
            var dictionary=new COSDictionary();dictionary.setItem(COSName.TYPE,COSName.FONT_DESC);
            var descriptor=new PDFontDescriptor(dictionary);descriptor.setFontName(name);descriptor.setFlags(4);
            descriptor.setAscent(face.getHorizontalHeader().getAscender()*1000f/upem);
            descriptor.setDescent(face.getHorizontalHeader().getDescender()*1000f/upem);
            descriptor.setCapHeight(descriptor.getAscent());descriptor.setStemV(80);
            descriptor.setItalicAngle(face.getPostScript().getItalicAngle());
            var box=face.getFontBBox();descriptor.setFontBoundingBox(new PDRectangle(box.getLowerLeftX(),box.getLowerLeftY(),box.getWidth(),box.getHeight()));
            var fontFile=stream(pdf,subset);fontFile.getCOSObject().setInt(COSName.LENGTH1,subset.length);descriptor.setFontFile2(fontFile);
            var descendant=new COSDictionary();descendant.setItem(COSName.TYPE,COSName.FONT);descendant.setItem(COSName.SUBTYPE,COSName.CID_FONT_TYPE2);descendant.setName(COSName.BASE_FONT,name);
            var info=new COSDictionary();info.setString(COSName.REGISTRY,"Adobe");info.setString(COSName.ORDERING,"Identity");info.setInt(COSName.SUPPLEMENT,0);
            descendant.setItem(COSName.CIDSYSTEMINFO,info);descendant.setItem(COSName.FONT_DESC,descriptor);
            var widths=new COSArray();var values=new COSArray();widths.add(COSInteger.ONE);widths.add(values);
            byte[] map=new byte[(use.codes.size()+1)*2];
            for(var mapping:use.codes.entrySet()) {
                int code=mapping.getValue(),gid=gidMap.get(mapping.getKey().gid());
                map[code*2]=(byte)(gid>>>8);map[code*2+1]=(byte)gid;
                values.add(new COSFloat(face.getAdvanceWidth(gid)*1000f/upem));
            }
            descendant.setItem(COSName.W,widths);descendant.setItem(COSName.CID_TO_GID_MAP,stream(pdf,map));
            var type0=new COSDictionary();type0.setItem(COSName.TYPE,COSName.FONT);type0.setItem(COSName.SUBTYPE,COSName.TYPE0);type0.setName(COSName.BASE_FONT,name);type0.setName(COSName.ENCODING,"Identity-H");
            var descendants=new COSArray();descendants.add(descendant);type0.setItem(COSName.DESCENDANT_FONTS,descendants);
            type0.setItem(COSName.TO_UNICODE,stream(pdf,cmap(use).getBytes(StandardCharsets.US_ASCII)));
            use.embedded=new PDType0Font(type0);
        }
    }

    private static String cmap(FontUse use) {
        var out=new StringBuilder("/CIDInit /ProcSet findresource begin\n12 dict begin\nbegincmap\n/CIDSystemInfo << /Registry (Adobe) /Ordering (UCS) /Supplement 0 >> def\n/CMapName /SourceClusters def\n/CMapType 2 def\n1 begincodespacerange\n<0000> <FFFF>\nendcodespacerange\n");
        var entries=new ArrayList<>(use.codes.entrySet());
        for(int start=0;start<entries.size();start+=100) {
            int end=Math.min(start+100,entries.size());out.append(end-start).append(" beginbfchar\n");
            for(int i=start;i<end;i++) {
                var entry=entries.get(i);String unicode=HexFormat.of().withUpperCase().formatHex(entry.getKey().unicode().getBytes(StandardCharsets.UTF_16BE));
                out.append(String.format(Locale.ROOT,"<%04X> <%s>\n",entry.getValue(),unicode));
            }
            out.append("endbfchar\n");
        }
        return out.append("endcmap\nCMapName currentdict /CMap defineresource pop\nend\nend\n").toString();
    }

    private static void box(StringBuilder out,DrawingDocument.Box b,float height) {
        rectangle(out,b.x(),b.y(),b.width(),b.height(),b.background(),height);
        var e=b.borders();Color color=b.borderColor()==null?Color.BLACK:b.borderColor();
        rectangle(out,b.x(),b.y(),b.width(),e.top(),color,height);
        rectangle(out,b.x(),b.y()+b.height()-e.bottom(),b.width(),e.bottom(),color,height);
        rectangle(out,b.x(),b.y(),e.left(),b.height(),color,height);
        rectangle(out,b.x()+b.width()-e.right(),b.y(),e.right(),b.height(),color,height);
    }
    private static void rectangle(StringBuilder out,float x,float y,float width,float height,Color color,float pageHeight) {
        if(color==null || width<=0 || height<=0)return;
        color(out,color);out.append(String.format(Locale.ROOT,"%.5f %.5f %.5f %.5f re f\n",x,pageHeight-y-height,width,height));
    }
    private static void color(StringBuilder out,Color c) {out.append(String.format(Locale.ROOT,"%.6f %.6f %.6f rg\n",c.getRed()/255.0,c.getGreen()/255.0,c.getBlue()/255.0));}
    private static String path(PathIterator iterator) {
        var out=new StringBuilder();double[] p=new double[6];double x=0,y=0;
        for(;!iterator.isDone();iterator.next()) {
            switch(iterator.currentSegment(p)) {
                case PathIterator.SEG_MOVETO -> {out.append(String.format(Locale.ROOT,"%.5f %.5f m\n",p[0],p[1]));x=p[0];y=p[1];}
                case PathIterator.SEG_LINETO -> {out.append(String.format(Locale.ROOT,"%.5f %.5f l\n",p[0],p[1]));x=p[0];y=p[1];}
                case PathIterator.SEG_QUADTO -> {
                    out.append(String.format(Locale.ROOT,"%.5f %.5f %.5f %.5f %.5f %.5f c\n",x+2*(p[0]-x)/3,y+2*(p[1]-y)/3,p[2]+2*(p[0]-p[2])/3,p[3]+2*(p[1]-p[3])/3,p[2],p[3]));x=p[2];y=p[3];
                }
                case PathIterator.SEG_CUBICTO -> {out.append(String.format(Locale.ROOT,"%.5f %.5f %.5f %.5f %.5f %.5f c\n",p[0],p[1],p[2],p[3],p[4],p[5]));x=p[4];y=p[5];}
                case PathIterator.SEG_CLOSE -> out.append("h\n");
                default -> throw new IllegalArgumentException("Unsupported glyph outline segment");
            }
        }
        return out.toString();
    }
    private static PDStream stream(PDDocument pdf,byte[] bytes) throws IOException {var stream=new PDStream(pdf);try(var out=stream.createOutputStream(COSName.FLATE_DECODE)){out.write(bytes);}return stream;}
}

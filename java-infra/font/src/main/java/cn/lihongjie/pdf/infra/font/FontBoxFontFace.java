package cn.lihongjie.pdf.infra.font;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.apache.fontbox.ttf.CmapLookup;
import org.apache.fontbox.ttf.TTFParser;
import org.apache.fontbox.ttf.TTFSubsetter;
import org.apache.fontbox.ttf.TrueTypeFont;
import org.apache.pdfbox.io.RandomAccessReadBuffer;

/** Thread-confined FontBox adapter for static, monochrome TrueType outlines. */
public final class FontBoxFontFace implements FontFace {
 private static final Set<String> UNSUPPORTED_TABLES=Set.of("CFF ","CFF2","fvar","gvar","avar","HVAR","VVAR","MVAR","COLR","CPAL","CBDT","CBLC","sbix","SVG ");
 private final Thread owner=Thread.currentThread();
 private final TrueTypeFont font;
 private boolean closed;
 private FontBoxFontFace(TrueTypeFont font) {this.font=font;}
 public static FontBoxFontFace open(Path path) throws IOException {return open(Files.readAllBytes(Objects.requireNonNull(path)));}
 public static FontBoxFontFace open(byte[] data) throws IOException {
  byte[] owned=Objects.requireNonNull(data).clone();validateFormat(owned);
  RandomAccessReadBuffer input=new RandomAccessReadBuffer(owned);
  TrueTypeFont parsed=null;
  try {
   parsed=new TTFParser().parse(input);
   // Metrics must describe the original font; substitutions belong to the separate shaping module.
   parsed.setEnableGsub(false);
   if(parsed.getUnitsPerEm()<=0||parsed.getNumberOfGlyphs()<=0)throw new IOException("Invalid TrueType font metrics");
   return new FontBoxFontFace(parsed);
  }catch(IOException|RuntimeException|Error failure) {
   try {if(parsed!=null)parsed.close();else input.close();}catch(IOException close){failure.addSuppressed(close);}
   throw failure;
  }
 }
 private static void validateFormat(byte[] data) throws IOException {
  if(data.length<12)throw new IOException("Truncated sfnt font header");
  ByteBuffer bytes=ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN);
  int signature=bytes.getInt(0);
  if(signature!=0x00010000&&signature!=0x74727565)throw new IOException("Unsupported font container: only standalone static TrueType sfnt is accepted (no TTC/CFF/WOFF/WOFF2)");
  int count=Short.toUnsignedInt(bytes.getShort(4));
  if(count==0||12L+16L*count>data.length)throw new IOException("Invalid sfnt table directory");
  boolean outlines=false;
  for(int index=0;index<count;index++) {
   int offset=12+16*index;
   String tag=new String(data,offset,4,StandardCharsets.ISO_8859_1);
   long start=Integer.toUnsignedLong(bytes.getInt(offset+8));long length=Integer.toUnsignedLong(bytes.getInt(offset+12));
   if(start+length>data.length)throw new IOException("Truncated sfnt table: "+tag);
   if(UNSUPPORTED_TABLES.contains(tag))throw new IOException("Unsupported font table: "+tag+" (variation, CFF and color fonts are not accepted)");
   if(tag.equals("glyf"))outlines=true;
  }
  if(!outlines)throw new IOException("TrueType glyf outlines are required");
 }
 private void check() {if(Thread.currentThread()!=owner)throw new IllegalStateException("FontFace is thread-confined");if(closed)throw new IllegalStateException("FontFace is closed");}
 private static void scalar(int value) {if(!Character.isValidCodePoint(value)||value>=0xD800&&value<=0xDFFF)throw new IllegalArgumentException("Not a Unicode scalar: "+value);}
 private void glyph(int id) throws IOException {if(id<0||id>=font.getNumberOfGlyphs())throw new IllegalArgumentException("Glyph ID out of range: "+id);}
 @Override public String familyName() throws IOException {check();return font.getNaming().getFontFamily();}
 @Override public String postScriptName() throws IOException {check();return font.getName();}
 @Override public int unitsPerEm() throws IOException {check();return font.getUnitsPerEm();}
 @Override public int glyphCount() throws IOException {check();return font.getNumberOfGlyphs();}
 @Override public int ascent() throws IOException {check();return font.getHorizontalHeader().getAscender();}
 @Override public int descent() throws IOException {check();return font.getHorizontalHeader().getDescender();}
 @Override public int lineGap() throws IOException {check();return font.getHorizontalHeader().getLineGap();}
 @Override public FontBounds boundingBox() throws IOException {check();var h=font.getHeader();return new FontBounds(h.getXMin(),h.getYMin(),h.getXMax(),h.getYMax());}
 @Override public int glyphId(int codePoint) throws IOException {
  check();scalar(codePoint);CmapLookup cmap=font.getUnicodeCmapLookup(false);
  if(cmap==null)throw new IOException("Font has no Unicode cmap (glyph-only subsets may omit it)");
  return cmap.getGlyphId(codePoint);
 }
 @Override public int advanceWidth(int glyphId) throws IOException {check();glyph(glyphId);return font.getAdvanceWidth(glyphId);}
 @Override public FontSubset subset(Set<Integer> scalars) throws IOException {
  check();Objects.requireNonNull(scalars);if(scalars.isEmpty())throw new IllegalArgumentException("Subset must select at least one scalar");
  TTFSubsetter subsetter=subsetter(true);
  for(int cp:scalars) {scalar(cp);if(cp>0xFFFF)throw new UnsupportedOperationException("Unicode cmap subsetting currently supports BMP only; use subsetGlyphs for shaped supplementary characters");if(glyphId(cp)==0)throw new IllegalArgumentException("Missing glyph U+"+Integer.toHexString(cp).toUpperCase(java.util.Locale.ROOT));subsetter.add(cp);}
  return encode(subsetter);
 }
 @Override public FontSubset subsetGlyphs(Set<Integer> glyphIds) throws IOException {
  check();Objects.requireNonNull(glyphIds);if(glyphIds.isEmpty())throw new IllegalArgumentException("Subset must select at least one glyph");
  for(int id:glyphIds)glyph(id);
  TTFSubsetter subsetter=subsetter(false);subsetter.addGlyphIds(Set.copyOf(glyphIds));return encode(subsetter);
 }
 private TTFSubsetter subsetter(boolean unicodeCmap) throws IOException {
  var os2=font.getOS2Windows();
  if(os2!=null&&(os2.getFsType()&(0x0002|0x0100|0x0200))!=0)throw new IOException("Font embedding flags prohibit outline subsetting");
  java.util.List<String> tables=new java.util.ArrayList<>(java.util.List.of("head","hhea","maxp","loca","glyf","hmtx","name","OS/2","post"));
  if(unicodeCmap)tables.add("cmap");
  // Copying original GSUB/GPOS/cmap into a renumbered glyph-only font leaves stale GIDs.
  TTFSubsetter result=new TTFSubsetter(font,tables);result.setPrefix("RPDFXX+");return result;
 }
 private static FontSubset encode(TTFSubsetter subsetter) throws IOException {
  Map<Integer,Integer> remap=new HashMap<>();
  // FontBox returns subset→original, while callers need original→subset.
  subsetter.getGIDMap().forEach((subset,original)->remap.put(original,subset));
  ByteArrayOutputStream output=new ByteArrayOutputStream();subsetter.writeToStream(output);
  return new FontSubset(output.toByteArray(),remap);
 }
 @Override public void close() throws IOException {
  if(Thread.currentThread()!=owner)throw new IllegalStateException("FontFace is thread-confined");
  if(closed)return;closed=true;font.close();
 }
}

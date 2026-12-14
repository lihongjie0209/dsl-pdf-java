package cn.lihongjie.pdf.infra.font;
import static org.junit.jupiter.api.Assertions.*;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import org.apache.fontbox.ttf.TTFParser;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.RandomAccessReadBuffer;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
class FontBoxFontFaceTest {
 static Path fixture() {
  String override=System.getProperty("reactpdf.repository");
  Path root=override==null?Path.of("").toAbsolutePath():Path.of(override).toAbsolutePath();
  while(root!=null) {Path font=root.resolve("fixtures/fonts/Roboto-Regular.ttf");if(Files.isRegularFile(font))return font;root=root.getParent();}
  throw new IllegalStateException("Run tests in the React PDF checkout or set -Dreactpdf.repository=/path/to/checkout");
 }
 @Test void exactMetadataAndMetricsMatchFontkit3Reference() throws Exception {
  assertEquals("79e851404657dac2106b3d22ad256d47824a9a5765458edb72c9102a45816d95",HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(fixture()))));
  try(FontFace face=FontBoxFontFace.open(fixture())) {
   assertEquals("Roboto",face.familyName());assertEquals("Roboto-Regular",face.postScriptName());
   assertEquals(2048,face.unitsPerEm());assertEquals(1294,face.glyphCount());
   assertEquals(1900,face.ascent());assertEquals(-500,face.descent());assertEquals(0,face.lineGap());
   assertEquals(new FontBounds(-1509,-555,2352,2163),face.boundingBox());
   int[][] cases={{32,4,507},{65,37,1336},{66,38,1275},{233,675,1085},{64259,446,1748},{0x10ffff,0,908}};
   for(int[] c:cases) {assertEquals(c[1],face.glyphId(c[0]));assertEquals(c[2],face.advanceWidth(c[1]));}
   assertFalse(face.hasGlyph(0x10ffff));assertTrue(face.hasGlyph('A'));
  }
 }
 @Test void unicodeSubsetReopensPreservesCompositeGlyphsAndAdvances() throws Exception {
  try(FontFace original=FontBoxFontFace.open(fixture())) {
   FontSubset subset=original.subset(Set.of((int)'A',(int)'B',0xe9));
   assertTrue(subset.data().length<Files.size(fixture()));assertEquals(0,subset.originalToSubsetGlyphIds().get(0));
   try(FontFace reloaded=FontBoxFontFace.open(subset.data())) {
    assertTrue(reloaded.glyphCount()<original.glyphCount());assertEquals(original.unitsPerEm(),reloaded.unitsPerEm());
    for(int cp:new int[]{'A','B',0xe9}) {int old=original.glyphId(cp),next=reloaded.glyphId(cp);assertTrue(next>0);assertEquals(next,subset.originalToSubsetGlyphIds().get(old));assertEquals(original.advanceWidth(old),reloaded.advanceWidth(next));}
    assertFalse(reloaded.hasGlyph('Z'));
   }
   byte[] copy=subset.data();copy[0]=42;assertNotEquals(42,subset.data()[0]);
   assertThrows(UnsupportedOperationException.class,()->subset.originalToSubsetGlyphIds().put(99,99));
  }
 }
 @Test void arbitraryGlyphSubsetSupportsUnencodedAndLigatureGlyphs() throws Exception {
  try(FontFace original=FontBoxFontFace.open(fixture())) {
   // Original glyph369 has no Unicode mapping; glyph446 is fontkit layout('ffi') output.
   FontSubset subset=original.subsetGlyphs(Set.of(369,446,original.glyphId(0xe9)));
   assertTrue(subset.originalToSubsetGlyphIds().containsKey(369));assertTrue(subset.originalToSubsetGlyphIds().containsKey(446));
   try(var full=new TTFParser().parse(new RandomAccessReadBuffer(Files.readAllBytes(fixture())));var font=new TTFParser(true).parse(new RandomAccessReadBuffer(subset.data()))) {
    for(int id:new int[]{369,446,original.glyphId(0xe9)}) {
     int replacement=subset.originalToSubsetGlyphIds().get(id);
     assertEquals(original.advanceWidth(id),font.getAdvanceWidth(replacement));
     assertNotNull(font.getGlyph().getGlyph(replacement));
     assertEquals(full.getGlyph().getGlyph(id).getPath().getBounds2D(),font.getGlyph().getGlyph(replacement).getPath().getBounds2D());
    }
    assertNull(font.getCmap(),"Glyph-only subset deliberately has no cmap; PDF caller supplies CID/GID and ToUnicode maps");
   }
  }
 }
 @Test void pdfboxAcceptsUnicodeSubsetAndExtractsAccentedText() throws Exception {
  byte[] font;
  try(FontFace face=FontBoxFontFace.open(fixture())) {font=face.subset(Set.of((int)'A',(int)'B',0xe9)).data();}
  ByteArrayOutputStream output=new ByteArrayOutputStream();
  try(PDDocument pdf=new PDDocument()) {
   PDPage page=new PDPage();pdf.addPage(page);var embedded=PDType0Font.load(pdf,new ByteArrayInputStream(font),false);
   try(PDPageContentStream stream=new PDPageContentStream(pdf,page)) {stream.beginText();stream.setFont(embedded,12);stream.newLineAtOffset(50,700);stream.showText("ABé");stream.endText();}
   pdf.save(output);
  }
  try(PDDocument loaded=Loader.loadPDF(output.toByteArray())) {assertTrue(new PDFTextStripper().getText(loaded).contains("ABé"));}
 }
 @Test void missingCharactersAndInvalidInputsAreExplicit() throws Exception {
  try(FontFace face=FontBoxFontFace.open(fixture())) {
   assertThrows(IllegalArgumentException.class,()->face.glyphId(-1));assertThrows(IllegalArgumentException.class,()->face.glyphId(0xd800));assertThrows(IllegalArgumentException.class,()->face.glyphId(0x110000));
   assertThrows(IllegalArgumentException.class,()->face.advanceWidth(-1));assertThrows(IllegalArgumentException.class,()->face.advanceWidth(face.glyphCount()));
   assertThrows(UnsupportedOperationException.class,()->face.subset(Set.of(0x10ffff)));assertThrows(IllegalArgumentException.class,()->face.subset(Set.of(0x4e2d)));assertThrows(IllegalArgumentException.class,()->face.subset(Set.of()));assertThrows(IllegalArgumentException.class,()->face.subsetGlyphs(Set.of(-1)));
  }
 }
 @Test void rejectsUnsupportedContainersAndFeatureTables() throws Exception {
  for(String signature:new String[]{"OTTO","ttcf","wOFF","wOF2"}) {
   byte[] data=new byte[12];System.arraycopy(signature.getBytes(StandardCharsets.US_ASCII),0,data,0,4);
   assertTrue(assertThrows(java.io.IOException.class,()->FontBoxFontFace.open(data)).getMessage().contains("Unsupported"));
  }
  for(String tag:new String[]{"fvar","COLR","CFF "}) {
   byte[] data=Files.readAllBytes(fixture());System.arraycopy(tag.getBytes(StandardCharsets.US_ASCII),0,data,12,4);
   assertTrue(assertThrows(java.io.IOException.class,()->FontBoxFontFace.open(data)).getMessage().contains(tag));
  }
  assertThrows(java.io.IOException.class,()->FontBoxFontFace.open(new byte[8]));
 }
 @Test void honorsEmbeddingAndSubsettingFlags() throws Exception {
  byte[] data=Files.readAllBytes(fixture());ByteBuffer bytes=ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN);int count=Short.toUnsignedInt(bytes.getShort(4));
  for(int index=0;index<count;index++) {int entry=12+16*index;if(new String(data,entry,4,StandardCharsets.US_ASCII).equals("OS/2")){int offset=bytes.getInt(entry+8);bytes.putShort(offset+8,(short)0x0100);}}
  try(FontFace face=FontBoxFontFace.open(data)) {assertThrows(java.io.IOException.class,()->face.subset(Set.of((int)'A')));}
 }
 @Test void lifetimeAndThreadConfinementAreExplicit() throws Exception {
  FontFace face=FontBoxFontFace.open(fixture());AtomicReference<Throwable> error=new AtomicReference<>();
  Thread worker=new Thread(()->{try {face.unitsPerEm();}catch(Throwable e){error.set(e);}});worker.start();worker.join();assertInstanceOf(IllegalStateException.class,error.get());
  face.close();face.close();assertThrows(IllegalStateException.class,face::unitsPerEm);
 }
}

package cn.lihongjie.pdf.infra.font;
import java.util.Map;
/** A TrueType font program and explicit original GID to subset GID remapping, including compound dependencies. */
public record FontSubset(byte[] data,Map<Integer,Integer> originalToSubsetGlyphIds) {
 public FontSubset {data=data.clone();originalToSubsetGlyphIds=Map.copyOf(originalToSubsetGlyphIds);}
 @Override public byte[] data() {return data.clone();}
}

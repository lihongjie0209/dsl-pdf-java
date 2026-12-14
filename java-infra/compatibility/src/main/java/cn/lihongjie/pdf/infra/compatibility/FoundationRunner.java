package cn.lihongjie.pdf.infra.compatibility;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.*;
import java.util.*;
import java.security.MessageDigest;
import cn.lihongjie.pdf.infra.shaping.*;
import cn.lihongjie.pdf.infra.unicode.UnicodeServices;

/** Executes the exact font/text/features used by the pinned fontkit/bidi-js baseline. */
public final class FoundationRunner {
 private static final ObjectMapper JSON=new ObjectMapper();
 public static void main(String[] args) throws Exception {
  if(args.length!=2)throw new IllegalArgumentException("FoundationRunner <cases.json> <output.json>");
  Path input=Path.of(args[0]).toAbsolutePath();Path output=Path.of(args[1]).toAbsolutePath();
  JsonNode cases=JSON.readTree(input.toFile());Map<String,byte[]> fonts=new HashMap<>();
  for(JsonNode spec:cases.path("fonts")) {
   byte[] data=Files.readAllBytes(input.getParent().resolve(spec.path("path").asText()).normalize());
   String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
   if(!hash.equals(spec.path("sha256").asText()))throw new IllegalArgumentException("Font hash mismatch: "+spec.path("id"));
   fonts.put(spec.path("id").asText(),data);
  }
  List<Object> shaping=new ArrayList<>();
  for(JsonNode spec:cases.path("shaping"))try(var shaper=new HarfBuzzShaper(fonts.get(spec.path("font").asText()))) {
   List<String> features=new ArrayList<>();
   spec.path("features").fields().forEachRemaining(e->features.add(e.getKey()+"="+(e.getValue().asBoolean()?1:0)));
   ShapeOptions options=new ShapeOptions(Direction.valueOf(spec.path("direction").asText().toUpperCase(Locale.ROOT)),spec.path("script").asText(),spec.path("language").asText(),features);
   var result=shaper.shape(spec.path("text").asText(),options);
   shaping.add(Map.of("name",spec.path("name").asText(),"unitsPerEm",result.unitsPerEm(),"glyphs",result.glyphs()));
  }
  List<Object> bidi=new ArrayList<>();
  for(JsonNode spec:cases.path("bidi")) {
   var result=UnicodeServices.bidi(spec.path("text").asText(),UnicodeServices.ParagraphDirection.valueOf(spec.path("direction").asText().toUpperCase(Locale.ROOT)));
   bidi.add(Map.of("name",spec.path("name").asText(),"runs",result.logicalRuns()));
  }
  Files.createDirectories(output.getParent());
  JSON.writerWithDefaultPrettyPrinter().writeValue(output.toFile(),Map.of("shaping",shaping,"bidi",bidi,"harfBuzz",HarfBuzzShaper.runtimeVersion(),"icu",UnicodeServices.versions()));
  System.out.println("HarfBuzz"+HarfBuzzShaper.runtimeVersion()+": "+shaping.size()+" shaping cases; ICU"+UnicodeServices.versions().icu()+": "+bidi.size()+" bidi cases");
 }
}

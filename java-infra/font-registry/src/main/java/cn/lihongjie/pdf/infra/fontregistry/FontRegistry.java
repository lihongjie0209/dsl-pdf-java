package cn.lihongjie.pdf.infra.fontregistry;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/** Immutable font selection. No global mutable font store and no synthetic styling. */
public final class FontRegistry {
    private final List<FontProgram> fonts;
    private final List<String> fallbacks;
    private FontRegistry(List<FontProgram> fonts,List<String> fallbacks){this.fonts=List.copyOf(fonts);this.fallbacks=List.copyOf(fallbacks);}
    public static Builder builder(){return new Builder();}
    public String defaultFamily(){return fonts.get(0).family();}
    public List<FontProgram> fonts(){return fonts;}
    public FontProgram resolve(String family,int weight,boolean italic){
        Objects.requireNonNull(family);validateWeight(weight);
        List<FontProgram> candidates=fonts.stream().filter(f->f.family().equals(family)&&f.italic()==italic).toList();
        if(candidates.isEmpty())throw new IllegalArgumentException("No registered font face for family="+family+", italic="+italic);
        return candidates.stream().min(Comparator.comparingInt(f->weightRank(f.weight(),weight))).orElseThrow();
    }
    public FontProgram select(String family,int weight,boolean italic,String grapheme){
        Objects.requireNonNull(grapheme);
        FontProgram first=resolve(family,weight,italic);
        if(first.covers(grapheme))return first;
        for(String fallback:fallbacks){
            if(fallback.equals(family))continue;
            FontProgram face=resolve(fallback,weight,italic);
            if(face.covers(grapheme))return face;
        }
        String points=grapheme.codePoints().mapToObj(cp->String.format(Locale.ROOT,"U+%04X",cp)).reduce((a,b)->a+" "+b).orElse("empty");
        throw new MissingGlyphException("No registered font covers grapheme "+points+" (family="+family+")");
    }
    private static int weightRank(int candidate,int requested){
        if(requested>=400&&requested<=500){
            if(candidate>=requested&&candidate<=500)return candidate-requested;
            if(candidate<requested)return 1000+requested-candidate;
            return 2000+candidate;
        }
        if(requested<400)return candidate<=requested?requested-candidate:1000+candidate-requested;
        return candidate>=requested?candidate-requested:1000+requested-candidate;
    }
    private static void validateWeight(int value){if(value<1||value>1000)throw new IllegalArgumentException("Font weight must be 1..1000");}
    public static final class Builder {
        private final List<FontProgram> fonts=new ArrayList<>();
        private final List<String> fallbacks=new ArrayList<>();
        public Builder register(String family,Path path) throws IOException{return register(family,400,false,path);}
        public Builder register(String family,byte[] bytes) throws IOException{return register(family,400,false,bytes);}
        public Builder register(String family,int weight,boolean italic,Path path) throws IOException{return register(family,weight,italic,Files.readAllBytes(path));}
        public Builder register(String family,int weight,boolean italic,byte[] data) throws IOException{
            if(family==null||family.isBlank())throw new IllegalArgumentException("Font family must be nonempty");validateWeight(weight);Objects.requireNonNull(data);
            if(fonts.stream().anyMatch(f->f.family().equals(family)&&f.weight()==weight&&f.italic()==italic))throw new IllegalArgumentException("Duplicate font registration: "+family+" "+weight+" "+italic);
            fonts.add(new FontProgram(family,weight,italic,data));return this;
        }
        public Builder fallback(String family){if(family==null||family.isBlank())throw new IllegalArgumentException("Fallback family must be nonempty");fallbacks.add(family);return this;}
        public FontRegistry build(){
            if(fonts.isEmpty())throw new IllegalStateException("Register at least one font");
            for(String family:fallbacks)if(fonts.stream().noneMatch(f->f.family().equals(family)))throw new IllegalArgumentException("Unregistered fallback family: "+family);
            return new FontRegistry(fonts,fallbacks);
        }
    }
}

package cn.lihongjie.pdf.infra.paragraph;

import java.io.IOException;
import java.util.*;
import cn.lihongjie.pdf.infra.fontregistry.*;
import cn.lihongjie.pdf.infra.shaping.*;
import cn.lihongjie.pdf.infra.unicode.UnicodeServices;

/**
 * First upper text layer: ICU break opportunities plus greedy line selection.
 * Each selected line is independently shaped. This deliberately does not claim
 * textkit's paragraph-wide optimal line-breaking or hyphenation behavior.
 */
public final class ParagraphEngine {
    private static final float EPSILON=0.0001f;
    private final FontRegistry registry;
    public ParagraphEngine(FontRegistry registry){this.registry=Objects.requireNonNull(registry);}

    public ParagraphLayout layout(String text,ParagraphStyle style,float width) throws IOException {
        Objects.requireNonNull(text);Objects.requireNonNull(style);
        if(!Float.isFinite(width)||width<=0)throw new IllegalArgumentException("Paragraph width must be finite and positive");
        List<UnicodeServices.Span> graphemes=UnicodeServices.graphemes(text);
        if(text.isEmpty())return new ParagraphLayout(List.of(),0,0,Float.isNaN(style.lineHeight())?
            naturalHeight(registry.resolve(style.fontFamily(),style.fontWeight(),style.italic()),style.fontSize()):style.lineHeight());
        if(UnicodeServices.bidi(text).logicalRuns().stream().anyMatch(UnicodeServices.DirectionalRun::rightToLeft))
            throw new UnsupportedOperationException("RTL paragraphs are not supported by the initial document renderer");
        try(Session session=new Session(text,style,graphemes)){
            List<ParagraphLine> lines=new ArrayList<>();
            int position=0;
            while(position<text.length()){
                int contentEnd=position;
                while(contentEnd<text.length()&&!hardBreak(text.charAt(contentEnd)))contentEnd++;
                int next=contentEnd;
                if(next<text.length()){
                    next++;
                    if(text.charAt(contentEnd)=='\r'&&next<text.length()&&text.charAt(next)=='\n')next++;
                }
                appendSegment(session,position,contentEnd,next,width,lines);
                position=next;
                if(contentEnd==text.length())break;
                // Terminal breaks stay in the preceding source range; no phantom final line.
            }
            float measured=0;
            for(var line:lines)measured=Math.max(measured,line.width());
            double height=0;float lineHeight=0;
            for(var line:lines){height+=line.height();lineHeight=Math.max(lineHeight,line.height());}
            if(height>Float.MAX_VALUE)throw new IllegalArgumentException("Paragraph height overflow");
            return new ParagraphLayout(lines,measured,(float)height,lineHeight);
        }
    }

    private static boolean hardBreak(char ch){return ch=='\n'||ch=='\r'||ch=='\u0085'||ch=='\u2028'||ch=='\u2029';}
    private static float naturalHeight(FontProgram font,float size){
        float value=(font.ascent()-(float)font.descent()+font.lineGap())*size/font.unitsPerEm();
        if(!Float.isFinite(value)||value<=0)throw new IllegalArgumentException("Font has invalid natural line height");
        return value;
    }

    private static void appendSegment(Session session,int start,int end,int sourceEnd,float width,List<ParagraphLine> result){
        if(start==end){result.add(session.line(start,end,sourceEnd));return;}
        String fragment=session.text.substring(start,end);
        List<Integer> opportunities=UnicodeServices.lineBreaks(fragment,Locale.forLanguageTag(session.style.language())).stream()
            .map(b->start+b.offset()).toList();
        int cursor=start;
        while(cursor<end){
            int best=cursor;
            // Widths are measured with shaping for this prospective line, never
            // by summing nominal character widths or slicing a shaped paragraph.
            for(int candidate:opportunities){
                if(candidate<=cursor)continue;
                if(session.measure(cursor,candidate)<=width+EPSILON)best=candidate;
                else break;
            }
            if(best==cursor){
                for(var span:session.graphemes){
                    if(span.start()<cursor||span.end()>end)continue;
                    if(session.measure(cursor,span.end())<=width+EPSILON)best=span.end();
                    else break;
                }
            }
            if(best==cursor)throw new IllegalArgumentException("A grapheme at UTF-16 offset "+cursor+" exceeds paragraph width "+width);
            boolean last=best==end;
            result.add(session.line(cursor,best,last?sourceEnd:best));
            cursor=best;
        }
    }

    private record Atom(int start,int end,FontProgram font,String script){}
    private final class Session implements AutoCloseable {
        private final String text;
        private final ParagraphStyle style;
        private final List<UnicodeServices.Span> graphemes;
        private final List<Atom> atoms=new ArrayList<>();
        private final Map<String,HarfBuzzShaper> shapers=new HashMap<>();
        private final Map<Long,List<GlyphRun>> runsCache=new HashMap<>();
        private final FontProgram primary;
        Session(String text,ParagraphStyle style,List<UnicodeServices.Span> graphemes){
            this.text=text;this.style=style;this.graphemes=graphemes;
            primary=registry.resolve(style.fontFamily(),style.fontWeight(),style.italic());
            String previousScript="Latn";
            for(var span:graphemes){
                String part=span.slice(text);
                if(part.chars().allMatch(ch->hardBreak((char)ch)))continue;
                if(part.indexOf('\t')>=0)throw new UnsupportedOperationException("Tab expansion is not supported; use explicit spaces");
                String script=script(part,previousScript);
                previousScript=script;
                FontProgram font=registry.select(style.fontFamily(),style.fontWeight(),style.italic(),part);
                atoms.add(new Atom(span.start(),span.end(),font,script));
            }
        }
        float measure(int start,int end){
            double sum=0;for(var run:runs(start,end))sum+=run.width();
            if(sum>Float.MAX_VALUE)throw new IllegalArgumentException("Paragraph width overflow");
            return (float)sum;
        }
        List<GlyphRun> runs(int start,int end){
            long key=((long)start<<32)|Integer.toUnsignedLong(end);
            return runsCache.computeIfAbsent(key,unused->{
                List<GlyphRun> output=new ArrayList<>();
                Atom current=null;int runStart=0,runEnd=0;
                for(Atom atom:atoms){
                    if(atom.start()<start||atom.end()>end)continue;
                    if(current!=null&&(!current.font().id().equals(atom.font().id())||!current.script().equals(atom.script()))){
                        output.add(shape(current,runStart,runEnd));current=null;
                    }
                    if(current==null){current=atom;runStart=atom.start();}
                    runEnd=atom.end();
                }
                if(current!=null)output.add(shape(current,runStart,runEnd));
                return List.copyOf(output);
            });
        }
        private GlyphRun shape(Atom atom,int start,int end){
            HarfBuzzShaper shaper=shapers.computeIfAbsent(atom.font().id(),unused->new HarfBuzzShaper(atom.font().data()));
            String value=text.substring(start,end);
            var shaped=shaper.shape(value,new ShapeOptions(Direction.LTR,atom.script(),style.language(),List.of()));
            for(var glyph:shaped.glyphs())if(glyph.glyphId()==0)
                throw new MissingGlyphException("Shaping produced .notdef at UTF-16 offset "+(start+glyph.cluster()));
            return new GlyphRun(atom.font(),style.fontSize(),value,start,end,shaped.glyphs());
        }
        ParagraphLine line(int start,int contentEnd,int sourceEnd){
            List<GlyphRun> runs=runs(start,contentEnd);
            float ascent=runs.isEmpty()?primary.ascent()*style.fontSize()/primary.unitsPerEm():0;
            float descent=runs.isEmpty()?-primary.descent()*style.fontSize()/primary.unitsPerEm():0;
            float height=runs.isEmpty()?naturalHeight(primary,style.fontSize()):0;
            for(var run:runs){
                ascent=Math.max(ascent,run.font().ascent()*style.fontSize()/run.font().unitsPerEm());
                descent=Math.max(descent,-run.font().descent()*style.fontSize()/run.font().unitsPerEm());
                height=Math.max(height,naturalHeight(run.font(),style.fontSize()));
            }
            return new ParagraphLine(text.substring(start,contentEnd),start,sourceEnd,measure(start,contentEnd),ascent,descent,
                Float.isNaN(style.lineHeight())?height:style.lineHeight(),runs);
        }
        @Override public void close(){shapers.values().forEach(HarfBuzzShaper::close);}
    }

    private static String script(String text,String previous){
        String result=previous;
        for(int cp:text.codePoints().toArray()){
            var script=Character.UnicodeScript.of(cp);
            result=switch(script){
                case LATIN->"Latn";case HAN->"Hani";case HIRAGANA->"Hira";case KATAKANA->"Kana";case HANGUL->"Hang";case CYRILLIC->"Cyrl";case GREEK->"Grek";
                case COMMON,INHERITED->result;
                default->throw new UnsupportedOperationException("Script "+script+" is not supported by the initial paragraph layer");
            };
        }
        return result;
    }
}

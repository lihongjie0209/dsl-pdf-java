package cn.lihongjie.pdf.infra.unicode;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static cn.lihongjie.pdf.infra.unicode.UnicodeServices.*;

class UnicodeServicesTest {
    @Test void reportsPinnedEngineAndUnicodeDataVersions() {
        assertEquals("76.1.0.0",versions().icu());
        assertEquals("16.0.0.0",versions().unicode());
    }

    @Test void graphemesPreserveCombiningSequencesAndUtf16Offsets() {
        String text = "Ae\u0301\uD83D\uDE00Z";
        assertEquals(List.of(new Span(0,1),new Span(1,3),new Span(3,5),new Span(5,6)),graphemes(text));
        assertEquals(text,graphemes(text).stream().map(s -> s.slice(text)).reduce("",String::concat));
    }

    @Test void zwjFamiliesSkinTonesAndFlagsStayWhole() {
        String family = "👩‍👩‍👧‍👦";
        String toned = "👍🏽";
        String flag = "🇨🇳";
        String text = family + toned + flag;
        var spans = graphemes(text);
        assertEquals(3,spans.size());
        assertEquals(List.of(family,toned,flag),spans.stream().map(s -> s.slice(text)).toList());
        assertEquals(text,spans.stream().map(s -> s.slice(text)).reduce("",String::concat));
    }

    @Test void cjkPunctuationDoesNotStartClosingOrEndOpeningPunctuation() {
        String text = "中文（测试），下一句。结束";
        var breaks = lineBreaks(text,Locale.SIMPLIFIED_CHINESE);
        assertFalse(breaks.isEmpty());
        assertEquals(text.length(),breaks.getLast().offset());
        for (var point : breaks) {
            if (point.offset() < text.length()) assertFalse("），。".contains(text.substring(point.offset(),point.offset()+1)), "break before closing punctuation at " + point.offset());
            if (point.offset() > 0) assertNotEquals('（',text.charAt(point.offset()-1));
        }
    }

    @Test void explicitNewlineIsHardAndOrdinarySpaceIsSoft() {
        String text = "hello world\r\nnext";
        var breaks = lineBreaks(text);
        assertTrue(breaks.contains(new LineOpportunity(6,BreakKind.SOFT)));
        assertTrue(breaks.contains(new LineOpportunity(13,BreakKind.HARD)));
        assertFalse(breaks.stream().anyMatch(p -> p.offset()==12),"CRLF must not split");
    }

    @Test void directionalRunsRoundtripOriginalLogicalTextWithoutReversingIt() {
        for (String text : List.of("abc אבג 123 def", "Latin العربية 123 עברית", "😀 אבג e\u0301")) {
            var analysis = bidi(text,ParagraphDirection.LTR);
            assertEquals(text,analysis.logicalRuns().stream().map(r -> r.slice(text)).reduce("",String::concat));
            assertTrue(analysis.logicalRuns().stream().anyMatch(DirectionalRun::rightToLeft));
            assertTrue(analysis.logicalRuns().stream().anyMatch(r -> !r.rightToLeft()));
            int total = analysis.visualRuns().stream().mapToInt(r -> r.end()-r.start()).sum();
            assertEquals(text.length(),total);
            var spans = new ArrayList<>(analysis.visualRuns());
            spans.sort(java.util.Comparator.comparingInt(DirectionalRun::start));
            assertEquals(text,spans.stream().map(r -> r.slice(text)).reduce("",String::concat));
        }
    }

    @Test void visualRunOrderIsDifferentButDoesNotRewriteCharacters() {
        String text = "אבג abc דהו";
        var analysis = bidi(text,ParagraphDirection.RTL);
        assertEquals(1,analysis.paragraphLevel());
        assertEquals(0,analysis.logicalRuns().getFirst().start());
        assertTrue(analysis.visualRuns().getFirst().start()>0);
        assertEquals("אבג ",analysis.logicalRuns().getFirst().slice(text));
    }

    @Test void emptyAndMalformedInputHaveExplicitBehavior() {
        assertEquals(List.of(),graphemes("")); assertEquals(List.of(),lineBreaks(""));
        assertEquals(List.of(),bidi("").logicalRuns()); assertEquals(List.of(),bidi("").visualRuns());
        for (String invalid : List.of("\uD83D", "\uDE00", "a\uD83Db")) {
            assertThrows(IllegalArgumentException.class,() -> graphemes(invalid));
            assertThrows(IllegalArgumentException.class,() -> lineBreaks(invalid));
            assertThrows(IllegalArgumentException.class,() -> bidi(invalid));
        }
    }

    @Test void returnedCollectionsAreImmutableAndConcurrentCallsAreIndependent() throws Exception {
        assertThrows(UnsupportedOperationException.class,() -> graphemes("a").clear());
        assertThrows(UnsupportedOperationException.class,() -> bidi("abc").logicalRuns().clear());
        try (var pool = Executors.newFixedThreadPool(4)) {
            var jobs = new ArrayList<java.util.concurrent.Callable<List<Span>>>();
            for(int index=0;index<30;index++) jobs.add(() -> graphemes("e\u0301👩‍👩‍👧‍👦中文"));
            for(var result : pool.invokeAll(jobs)) assertEquals(graphemes("e\u0301👩‍👩‍👧‍👦中文"),result.get());
        }
    }
}

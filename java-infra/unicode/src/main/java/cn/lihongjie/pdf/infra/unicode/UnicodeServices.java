package cn.lihongjie.pdf.infra.unicode;

import com.ibm.icu.lang.UCharacter;
import com.ibm.icu.text.Bidi;
import com.ibm.icu.text.BreakIterator;
import com.ibm.icu.util.ULocale;
import com.ibm.icu.util.VersionInfo;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Unicode foundation services backed by pinned ICU data. All offsets are UTF-16
 * code-unit offsets into the unchanged input String, and all ranges are [start,end).
 * Instances of mutable ICU iterators are local to each call; there is no shared state.
 */
public final class UnicodeServices {
    private UnicodeServices() { }

    public record Versions(String icu, String unicode) { }
    public record Span(int start, int end) {
        public Span { if (start < 0 || end < start) throw new IllegalArgumentException("Invalid UTF-16 range"); }
        public String slice(String text) { return text.substring(start, end); }
    }
    public enum BreakKind { SOFT, HARD }
    /** A possible break AFTER offset UTF-16 code units, not an instruction to wrap. */
    public record LineOpportunity(int offset, BreakKind kind) {
        public LineOpportunity { if (offset < 0) throw new IllegalArgumentException("Invalid offset"); Objects.requireNonNull(kind); }
    }
    public enum ParagraphDirection { LTR, RTL, AUTO_LTR, AUTO_RTL }
    /** A logical source span with resolved embedding level; odd levels are RTL. */
    public record DirectionalRun(int start, int end, int level) {
        public DirectionalRun { if (start < 0 || end < start || level < 0) throw new IllegalArgumentException("Invalid directional run"); }
        public boolean rightToLeft() { return (level & 1) != 0; }
        public String slice(String text) { return text.substring(start, end); }
    }
    /** Visual run ORDER only: text within an RTL run remains in logical source order. */
    public record BidiAnalysis(int paragraphLevel, List<DirectionalRun> logicalRuns, List<DirectionalRun> visualRuns) {
        public BidiAnalysis { logicalRuns = List.copyOf(logicalRuns); visualRuns = List.copyOf(visualRuns); }
    }

    public static Versions versions() {
        return new Versions(VersionInfo.ICU_VERSION.toString(), UCharacter.getUnicodeVersion().toString());
    }

    /** Extended grapheme clusters (UAX #29), including combining marks and emoji sequences. */
    public static List<Span> graphemes(String text) {
        validate(text);
        BreakIterator iterator = BreakIterator.getCharacterInstance(ULocale.ROOT);
        iterator.setText(text);
        List<Span> result = new ArrayList<>();
        int start = iterator.first();
        for (int end = iterator.next(); end != BreakIterator.DONE; start = end, end = iterator.next()) result.add(new Span(start, end));
        return List.copyOf(result);
    }

    public static List<LineOpportunity> lineBreaks(String text) { return lineBreaks(text, Locale.ROOT); }

    /** UAX #14 opportunities with ICU locale tailoring. Does not choose lines or hyphenate. */
    public static List<LineOpportunity> lineBreaks(String text, Locale locale) {
        validate(text); Objects.requireNonNull(locale, "locale");
        BreakIterator iterator = BreakIterator.getLineInstance(ULocale.forLocale(locale));
        iterator.setText(text);
        List<LineOpportunity> result = new ArrayList<>();
        iterator.first();
        for (int offset = iterator.next(); offset != BreakIterator.DONE; offset = iterator.next()) {
            // ICU built-in line rules tag mandatory breaks [100,200);
            // ICU4J exposes rule status but not ICU C ULineBreakTag constants.
            int status = iterator.getRuleStatus();
            BreakKind kind = status >= 100 && status < 200 ? BreakKind.HARD : BreakKind.SOFT;
            result.add(new LineOpportunity(offset, kind));
        }
        return List.copyOf(result);
    }

    public static BidiAnalysis bidi(String text) { return bidi(text, ParagraphDirection.AUTO_LTR); }

    /** Resolves UAX #9 levels/runs. Does not mirror glyphs, shape, reverse or reorder input. */
    public static BidiAnalysis bidi(String text, ParagraphDirection direction) {
        validate(text); Objects.requireNonNull(direction, "direction");
        byte base = switch(direction) { case LTR -> 0; case RTL -> 1; case AUTO_LTR -> Bidi.LEVEL_DEFAULT_LTR; case AUTO_RTL -> Bidi.LEVEL_DEFAULT_RTL; };
        Bidi bidi = new Bidi();
        bidi.setPara(text, base, null);
        List<DirectionalRun> logical = new ArrayList<>();
        for (int start = 0; start < text.length();) {
            int level = bidi.getLevelAt(start);
            int end = start + 1;
            while (end < text.length() && bidi.getLevelAt(end) == level) end++;
            logical.add(new DirectionalRun(start, end, level));
            start = end;
        }
        List<DirectionalRun> visual = new ArrayList<>();
        for (int index = 0; index < bidi.countRuns(); index++) {
            var run = bidi.getVisualRun(index);
            visual.add(new DirectionalRun(run.getStart(), run.getLimit(), run.getEmbeddingLevel()));
        }
        return new BidiAnalysis(bidi.getParaLevel(), logical, visual);
    }

    /** Reject malformed UTF-16 rather than substituting or silently altering source text. */
    private static void validate(String text) {
        Objects.requireNonNull(text, "text");
        for (int offset = 0; offset < text.length(); offset++) {
            char current = text.charAt(offset);
            if (Character.isHighSurrogate(current)) {
                if (offset + 1 >= text.length() || !Character.isLowSurrogate(text.charAt(offset + 1))) throw new IllegalArgumentException("Unpaired high surrogate at UTF-16 offset " + offset);
                offset++;
            } else if (Character.isLowSurrogate(current)) throw new IllegalArgumentException("Unpaired low surrogate at UTF-16 offset " + offset);
        }
    }
}

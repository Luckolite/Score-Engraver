package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToDoubleFunction;
import static org.scoreengraver.Score.TextStyle;

/** One aligned text block. An empty run list inherits the enclosing caption style. */
public record StyledText(String value, List<Run> runs, MusicContext musicContext, NativeScale nativeScale) {
    public enum MusicContext { DEFAULT, NATIVE_STAFF_ADVANCE, NATIVE_TEXT, NATIVE_PLAY_TECHNIQUE, NATIVE_TEMPO, NATIVE_NAVIGATION, PAGE_CREDIT, NATIVE_PAGE_CREDIT, MUSIC_XML_LYRIC, NATIVE_LYRIC }

    /** Native text sizes follow the local staff, score staff space, or physical points. */
    public record NativeScale(Scope scope, double glyphFactor) {
        public enum Scope { STAFF, SCORE, PHYSICAL }
        static final NativeScale STAFF = new NativeScale(Scope.STAFF, 1);
        public NativeScale {
            java.util.Objects.requireNonNull(scope);
            if (!(glyphFactor > 0 && Double.isFinite(glyphFactor))) throw new IllegalArgumentException("Invalid native text scale");
        }
        double ratio(double staffScale, double spaceMm) {
            return switch (scope) {
                case STAFF -> 1;
                case SCORE -> 1 / staffScale;
                case PHYSICAL -> TextMetrics.nativePhysicalScale(spaceMm, staffScale);
            };
        }
    }

    public record Run(String text, TextStyle style) {
        public Run {
            if (text.isEmpty() || !(style.size() > 0 && Double.isFinite(style.size())))
                throw new IllegalArgumentException("Empty text or invalid size");
        }

        double width() { return width(TextMetrics::ems); }

        private double width(ToDoubleFunction<String> ems) {
            var families = style.families();
            double advance = !families.isEmpty() && families.get(0).equals("monospace")
                    ? .65 * text.codePointCount(0, text.length()) : ems.applyAsDouble(text);
            return advance * style.printedSize() * (style.bold() ? 1.1 : 1);
        }
    }

    public StyledText(String value) { this(value, List.of()); }
    public StyledText(String value, List<Run> runs) { this(value, runs, MusicContext.DEFAULT); }
    public StyledText(String value, List<Run> runs, MusicContext musicContext) {
        this(value, runs, musicContext, NativeScale.STAFF);
    }

    StyledText nativeScope(NativeScale.Scope scope) {
        if (scope == nativeScale.scope()) return this;
        return new StyledText(value, runs, musicContext, new NativeScale(scope, nativeScale.glyphFactor()));
    }

    double musicScale() { return nativeScale.glyphFactor(); }

    StyledText scaledForStaff(double factor) {
        if (factor == 1) return this;
        var text = scaled(factor);
        return new StyledText(text.value(), text.runs(), musicContext,
                new NativeScale(nativeScale.scope(), nativeScale.glyphFactor() * factor));
    }

    StyledText atNativeStaff(double staffScale, double spaceMm) {
        if (nativeScale.scope() == NativeScale.Scope.STAFF) return this;
        double factor = nativeScale.ratio(staffScale, spaceMm);
        var text = scaled(factor);
        return new StyledText(text.value(), text.runs(), musicContext,
                new NativeScale(NativeScale.Scope.STAFF, nativeScale.glyphFactor() * factor));
    }

    StyledText nativeMusic(boolean playTechnique) {
        if (!value.chars().anyMatch(code -> NativeTextSymbol.inline(code, playTechnique) != null)) return this;
        return new StyledText(value, runs, playTechnique ? MusicContext.NATIVE_PLAY_TECHNIQUE : MusicContext.NATIVE_TEXT, nativeScale);
    }

    StyledText nativeStaffAdvance() {
        return NativeTextAdvance.staffEligible(this)
                ? new StyledText(value, runs, MusicContext.NATIVE_STAFF_ADVANCE, nativeScale) : this;
    }

    StyledText nativeTempoMusic() {
        if (!value.chars().anyMatch(code -> NativeTextSymbol.inline(code, false) != null)) return this;
        return new StyledText(value, runs, MusicContext.NATIVE_TEMPO, nativeScale);
    }

    StyledText nativeNavigationMusic() {
        if (!value.chars().anyMatch(code -> NativeTextSymbol.inline(code, false) != null)) return this;
        return new StyledText(value, runs, MusicContext.NATIVE_NAVIGATION, nativeScale);
    }

    StyledText nativeLyricMusic() { return new StyledText(value, runs, MusicContext.NATIVE_LYRIC, nativeScale); }

    StyledText musicXmlLyric() { return new StyledText(value, runs, MusicContext.MUSIC_XML_LYRIC, nativeScale); }

    StyledText creditMusic() { return new StyledText(value, runs, MusicContext.PAGE_CREDIT, nativeScale); }

    StyledText nativePageMusic() {
        return new StyledText(value, runs, MusicContext.NATIVE_PAGE_CREDIT, nativeScale);
    }

    boolean hasCreditMusic() { return musicContext == MusicContext.PAGE_CREDIT || musicContext == MusicContext.NATIVE_PAGE_CREDIT; }
    boolean hasNativeMusic() { return musicContext != MusicContext.DEFAULT && musicContext != MusicContext.NATIVE_STAFF_ADVANCE; }
    boolean hasScript() { return runs.stream().anyMatch(run -> run.style().script() != TextStyle.Script.NONE); }

    NativeTextSymbol.Inline inline(int code, TextStyle style) {
        NativeTextSymbol.Inline glyph = switch (musicContext) {
            case NATIVE_NAVIGATION -> NativeTextSymbol.navigationInline(code, musicScale(), style.size());
            case NATIVE_PAGE_CREDIT -> NativeTextSymbol.nativePageInline(code, style.size());
            case PAGE_CREDIT, MUSIC_XML_LYRIC -> NativeTextSymbol.creditInline(code, style.size());
            case NATIVE_LYRIC -> NativeTextSymbol.inline(code, false, style.size() / 2);
            default -> inline(code);
        };
        return glyph == null || style.script() == TextStyle.Script.NONE ? glyph
                : glyph.shifted(glyphScriptShift(style) - style.baselineShift());
    }

    /** Music glyph size is independent of an adjacent ordinary script font. */
    double glyphScriptShift(TextStyle style) {
        double size = switch (musicContext) {
            case NATIVE_TEXT -> 2 * musicScale();
            case NATIVE_PLAY_TECHNIQUE, NATIVE_TEMPO -> 4 * musicScale();
            case NATIVE_NAVIGATION -> 3.6 * musicScale();
            default -> style.size();
        };
        return size * style.script().musicOffset;
    }

    NativeTextSymbol.Inline inlineAt(int offset) {
        int code = value.charAt(offset);
        if (code < 0xe000 || code > 0xf8ff) return null;
        int end = 0;
        for (Run run : runs) {
            end += run.text().length();
            if (offset < end) return inline(code, run.style());
        }
        return inline(code);
    }

    NativeTextSymbol.Inline inline(int code) {
        if (hasCreditMusic() || musicContext == MusicContext.MUSIC_XML_LYRIC || musicContext == MusicContext.NATIVE_LYRIC) {
            double size = runs.stream().filter(run -> run.text().indexOf(code) >= 0).findFirst()
                    .map(run -> run.style().size()).orElse(2.0);
            return inline(code, new TextStyle(false, false, size));
        }
        if (musicContext == MusicContext.NATIVE_NAVIGATION) {
            if (code < 0xe000 || code > 0xf8ff) return null;
            double size = runs.stream().filter(run -> run.text().indexOf(code) >= 0).findFirst()
                    .map(run -> run.style().size()).orElse(2 * musicScale());
            return NativeTextSymbol.navigationInline(code, musicScale(), size);
        }
        return hasNativeMusic() ? NativeTextSymbol.inline(code, musicContext == MusicContext.NATIVE_PLAY_TECHNIQUE,
                musicScale() * (musicContext == MusicContext.NATIVE_TEMPO ? 2 : 1)) : null;
    }

    StyledText withRuns(List<Run> replacement) { return new StyledText(value, replacement, musicContext, nativeScale); }


    public StyledText {
        java.util.Objects.requireNonNull(nativeScale);
        runs = List.copyOf(runs);
        int offset = 0;
        for (Run run : runs) {
            if (!value.startsWith(run.text, offset)) throw new IllegalArgumentException("Text run mismatch");
            offset += run.text.length();
        }
        if (!runs.isEmpty() && offset != value.length()) throw new IllegalArgumentException("Incomplete text runs");
    }

    double height(double fallback) {
        double size = 0;
        for (Run run : runs) size = Math.max(size, run.style.size());
        return runs.isEmpty() ? fallback : size;
    }

    double width(double fallback) {
        return width(fallback, TextMetrics::ems);
    }

    double width(double fallback, ToDoubleFunction<String> ems) {
        boolean measuredAdvance = NativeTextAdvance.applies(this);
        if (hasNativeMusic() || measuredAdvance) {
            if (runs.isEmpty()) return nativeWidth(value, new TextStyle(false, false, fallback), ems, false);
            double width = 0;
            for (Run run : runs) width += nativeWidth(run.text(), run.style(), ems, measuredAdvance);
            return width;
        }
        if (runs.isEmpty()) return ems.applyAsDouble(value) * fallback;
        double width = 0;
        for (Run run : runs) width += run.width(ems);
        return width;
    }

    private double nativeWidth(String value, TextStyle style, ToDoubleFunction<String> ems, boolean measuredAdvance) {
        double width = 0;
        double size = style.printedSize() * (style.bold() ? 1.1 : 1);
        boolean mono = !style.families().isEmpty() && style.families().get(0).equals("monospace");
        for (int i = 0; i < value.length();) {
            int code = value.codePointAt(i);
            var glyph = inline(code, style);
            if (glyph != null) width += glyph.width();
            else if (measuredAdvance) width += NativeTextAdvance.ems((char) code, style) * style.printedSize();
            else width += (mono ? .65 : ems.applyAsDouble(value.substring(i, i + Character.charCount(code)))) * size;
            i += Character.charCount(code);
        }
        return width;
    }

    StyledText scaled(double factor) {
        if (runs.isEmpty() || factor == 1) return this;
        return new StyledText(value, runs.stream().map(run -> {
            var s = run.style();
            return new Run(run.text(), s.withSize(s.size() * factor));
        }).collect(JavaCompat.immutableList()), musicContext, nativeScale);
    }

    StyledText strip() {
        String trimmed = value.strip();
        if (trimmed.isEmpty()) return new StyledText("", List.of(), musicContext, nativeScale);
        int start = value.length() - value.stripLeading().length();
        return slice(start, start + trimmed.length());
    }

    StyledText slice(int start, int end) {
        if (start == 0 && end == value.length()) return this;
        if (runs.isEmpty()) return new StyledText(value.substring(start, end), List.of(), musicContext, nativeScale);
        var result = new Builder();
        int offset = 0;
        for (Run run : runs) {
            int next = offset + run.text.length();
            if (next > start)
                result.append(run.text.substring(Math.max(0, start - offset), Math.min(end, next) - offset), run.style);
            if (next >= end) break;
            offset = next;
        }
        var subset = result.buildLine();
        return new StyledText(subset.value(), subset.runs(), musicContext, nativeScale);
    }

    /** Break at whitespace, never at a change of style inside a word. */
    List<StyledText> wrap(double width, double fallback) {
        return wrap(width, fallback, TextMetrics::ems);
    }

    List<StyledText> wrap(double width, double fallback, ToDoubleFunction<String> ems) {
        var rows = new ArrayList<StyledText>();
        for (var line : lines()) {
            if (line.value.isBlank()) continue;
            if (line.value.equals(line.value.strip()) && line.width(fallback, ems) <= width) {
                rows.add(line);
                continue;
            }
            var words = WORD.matcher(line.value);
            int first = 0, last = 0;
            double used = 0;
            while (words.find()) {
                if (last == 0) first = words.start();
                double extra = line.slice(Math.max(last, first), words.end()).width(fallback, ems);
                if (last > first && used + extra > width) {
                    rows.add(line.slice(first, last));
                    first = words.start();
                    used = line.slice(first, words.end()).width(fallback, ems);
                } else used += extra;
                last = words.end();
            }
            if (last > first) rows.add(line.slice(first, last));
        }
        return rows;
    }

    /** Find the narrowest setting that keeps the same number of lines. */
    List<StyledText> balancedWrap(double width, double fallback) {
        return balancedWrap(width, fallback, TextMetrics::ems);
    }

    List<StyledText> balancedWrap(double width, double fallback, ToDoubleFunction<String> ems) {
        var best = wrap(width, fallback, ems);
        if (best.size() < 2) return best;
        double low = 0, high = width;
        for (int i = 0; i < 10 && high - low > .05; i++) {
            double mid = (low + high) / 2;
            var rows = wrap(mid, fallback, ems);
            if (rows.size() > best.size()) {
                low = mid;
            } else {
                high = mid;
                best = rows;
            }
        }
        return best;
    }

    private static final java.util.regex.Pattern WORD = java.util.regex.Pattern.compile("\\S+");

    List<StyledText> lines() {
        if (!BREAK.matcher(value).find()) return List.of(this);
        List<StyledText> lines = new ArrayList<>();
        if (runs.isEmpty()) {
            for (String line : BREAK.split(value)) lines.add(new StyledText(line, List.of(), musicContext, nativeScale));
            return lines;
        }
        var line = new Builder();
        for (Run run : runs) {
            int start = 0;
            var breaks = BREAK.matcher(run.text);
            while (breaks.find()) {
                line.append(run.text.substring(start, breaks.start()), run.style);
                var part = line.buildLine();
                lines.add(new StyledText(part.value(), part.runs(), musicContext, nativeScale));
                line = new Builder();
                start = breaks.end();
            }
            line.append(run.text.substring(start), run.style);
        }
        var part = line.buildLine();
        lines.add(new StyledText(part.value(), part.runs(), musicContext, nativeScale));
        return lines;
    }

    private static final java.util.regex.Pattern BREAK = java.util.regex.Pattern.compile("\\R");

    static final class Builder {
        private final StringBuilder text = new StringBuilder();
        private final List<Integer> starts = new ArrayList<>();
        private final List<TextStyle> styles = new ArrayList<>();

        void append(String value, TextStyle style) {
            if (value.isEmpty()) return;
            if (styles.isEmpty() || !styles.get(styles.size() - 1).equals(style)) {
                starts.add(text.length());
                styles.add(style);
            }
            text.append(value);
        }

        StyledText buildLine() {
            return finish(text.toString(), 0);
        }

        StyledText build(TextStyle base) {
            String raw = text.toString();
            String value = raw.strip();
            if (value.isEmpty() || styles.size() == 1 && styles.get(0).equals(base) && !base.hasExplicitAppearance())
                return new StyledText(value);
            return finish(value, raw.length() - raw.stripLeading().length());
        }

        private StyledText finish(String value, int start) {
            List<Run> runs = new ArrayList<>();
            for (int i = 0; i < starts.size(); i++) {
                int left = Math.max(start, starts.get(i));
                int right = Math.min(start + value.length(), i + 1 < starts.size() ? starts.get(i + 1) : text.length());
                if (left < right) runs.add(new Run(text.substring(left, right), styles.get(i)));
            }
            return new StyledText(value, runs);
        }
    }
}

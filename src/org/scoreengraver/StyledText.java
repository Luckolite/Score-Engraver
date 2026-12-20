package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToDoubleFunction;
import static org.scoreengraver.Score.TextStyle;

/** One aligned text block. An empty run list inherits the enclosing caption style. */
public record StyledText(String value, List<Run> runs) {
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
            return advance * style.size() * (style.bold() ? 1.1 : 1);
        }
    }

    public StyledText(String value) { this(value, List.of()); }

    public StyledText {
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
        if (runs.isEmpty()) return ems.applyAsDouble(value) * fallback;
        double width = 0;
        for (Run run : runs) width += run.width(ems);
        return width;
    }

    StyledText scaled(double factor) {
        if (runs.isEmpty() || factor == 1) return this;
        return new StyledText(value, runs.stream().map(run -> {
            var s = run.style();
            return new Run(run.text(), s.withSize(s.size() * factor));
        }).collect(JavaCompat.immutableList()));
    }

    StyledText strip() {
        String trimmed = value.strip();
        if (trimmed.isEmpty()) return new StyledText("");
        int start = value.length() - value.stripLeading().length();
        return slice(start, start + trimmed.length());
    }

    private StyledText slice(int start, int end) {
        if (start == 0 && end == value.length()) return this;
        if (runs.isEmpty()) return new StyledText(value.substring(start, end));
        var result = new Builder();
        int offset = 0;
        for (Run run : runs) {
            int next = offset + run.text.length();
            if (next > start)
                result.append(run.text.substring(Math.max(0, start - offset), Math.min(end, next) - offset), run.style);
            if (next >= end) break;
            offset = next;
        }
        return result.buildLine();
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
            for (String line : BREAK.split(value)) lines.add(new StyledText(line));
            return lines;
        }
        var line = new Builder();
        for (Run run : runs) {
            int start = 0;
            var breaks = BREAK.matcher(run.text);
            while (breaks.find()) {
                line.append(run.text.substring(start, breaks.start()), run.style);
                lines.add(line.buildLine());
                line = new Builder();
                start = breaks.end();
            }
            line.append(run.text.substring(start), run.style);
        }
        lines.add(line.buildLine());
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

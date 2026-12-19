package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import static org.scoreengraver.Score.TextStyle;

/** One aligned text block. An empty run list inherits the enclosing caption style. */
public record StyledText(String value, List<Run> runs) {
    public record Run(String text, TextStyle style) {
        public Run {
            if (text.isEmpty() || !(style.size() > 0 && Double.isFinite(style.size())))
                throw new IllegalArgumentException("Empty text or invalid size");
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
        if (runs.isEmpty()) return TextMetrics.ems(value) * fallback;
        double width = 0;
        for (Run run : runs)
            width += TextMetrics.ems(run.text) * run.style.size() * (run.style.bold() ? 1.1 : 1);
        return width;
    }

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
            if (value.isEmpty() || styles.size() == 1 && styles.get(0).equals(base))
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

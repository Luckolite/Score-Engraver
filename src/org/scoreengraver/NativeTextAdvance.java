package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import static org.scoreengraver.Score.TextStyle;

/** Measured ordinary text advances for supported native annotation faces. */
final class NativeTextAdvance {
    private NativeTextAdvance() {}

    record Segment(int start, int end, double advance, TextStyle style) {}

    static boolean applies(StyledText content) {
        if (content.musicContext() == StyledText.MusicContext.NATIVE_STAFF_ADVANCE) return staffEligible(content);
        if (content.musicContext() != StyledText.MusicContext.NATIVE_TEMPO || content.runs().isEmpty()) return false;
        for (var run : content.runs()) {
            var style = run.style();
            if (!style.bold() || style.italic() || style.script() != TextStyle.Script.NONE || style.families().isEmpty()
                    || !style.families().get(0).equalsIgnoreCase("Edwin")) return false;
            for (int i = 0; i < run.text().length(); i++) {
                char ch = run.text().charAt(i);
                if (content.inline(ch, style) == null && numericEms(ch) == 0) return false;
            }
        }
        return true;
    }

    static boolean staffEligible(StyledText content) {
        if (content.runs().isEmpty() || content.hasNativeMusic() || content.value().isBlank()) return false;
        for (var run : content.runs()) {
            if (!NativeEdwinAdvance.supports(run.style())) return false;
            for (int i = 0; i < run.text().length(); i++)
                if (NativeEdwinAdvance.ems(run.text().charAt(i), run.style()) == 0) return false;
        }
        return true;
    }

    private static double numericEms(char ch) {
        if (ch >= '0' && ch <= '9') return NativeEdwinAdvance.boldEms(ch);
        return switch (ch) {
            case '=', '.', ' ' -> NativeEdwinAdvance.boldEms(ch);
            default -> 0;
        };
    }

    static double ems(char ch, TextStyle style) {
        return NativeEdwinAdvance.ems(ch, style);
    }

    static double advance(String text, TextStyle style) {
        return text.chars().mapToDouble(ch -> ems((char) ch, style)).sum() * style.printedSize();
    }

    static List<Segment> segments(StyledText content) {
        if (!applies(content)) return List.of();
        var result = new ArrayList<Segment>();
        int offset = 0;
        for (var run : content.runs()) {
            String text = run.text();
            int start = 0;
            for (int i = 0; i <= text.length(); i++) {
                if (i < text.length() && content.inline(text.charAt(i), run.style()) == null) continue;
                if (start < i) result.add(new Segment(offset + start, offset + i,
                        advance(text.substring(start, i), run.style()), run.style()));
                start = i + 1;
            }
            offset += text.length();
        }
        return result;
    }
}

package org.scoreengraver;

import java.util.List;

/** Optical bounds for native regular-text frames, measured in units of the text size. */
final class NativeFrameMetrics {
    private NativeFrameMetrics() {}

    record Metrics(double width, double rise, double drop) {}
    private record Glyph(double advance, double edge, double rise, double drop) {}

    /** Optical row bounds when a native page label contains music or positioned script. */
    static TextMetrics.InkBounds richBounds(StyledText text, double size) {
        if (text.hasCreditMusic()) return TextMetrics.inkBounds(text, size);
        if (!text.hasScript()) return null;
        var measured = measure(text, size);
        return new TextMetrics.InkBounds(measured.rise(), measured.drop());
    }

    static Metrics measure(StyledText text, double fallback) {
        if (text.value().isEmpty()) return new Metrics(0, 0, 0);
        var runs = text.runs().isEmpty()
                ? List.of(new StyledText.Run(text.value(), LyricFonts.PLAIN.withSize(fallback))) : text.runs();
        if (text.hasCreditMusic() || runs.stream().anyMatch(run -> !defaultFace(run.style()))) {
            var bounds = TextMetrics.inkBounds(text, fallback);
            return new Metrics(text.width(fallback, TextMetrics::lyricEms), bounds.rise(), bounds.drop());
        }
        double width = 0, rise = 0, drop = 0;
        for (var run : runs) {
            double size = run.style().printedSize(), shift = run.style().baselineShift();
            String value = run.text();
            for (int i = 0; i < value.length();) {
                int code = value.codePointAt(i);
                var glyph = glyph(code);
                width += glyph.advance * size;
                if (!Character.isWhitespace(code)) {
                    rise = Math.max(rise, glyph.rise * size - shift);
                    drop = Math.max(drop, glyph.drop * size + shift);
                }
                i += Character.charCount(code);
            }
        }
        var first = runs.get(0);
        var last = runs.get(runs.size() - 1);
        width += (glyph(first.text().codePointAt(0)).edge * first.style().printedSize()
                + glyph(last.text().codePointBefore(last.text().length())).edge * last.style().printedSize()) / 2;
        return new Metrics(Math.max(0, width), rise, drop);
    }

    /** Native default italic letter advances for narrow text collision contours. */
    static Double italicWidth(StyledText text) {
        if (text.runs().isEmpty() || text.hasNativeMusic() || text.hasScript()) return null;
        double width = 0;
        for (var run : text.runs()) {
            var style = run.style();
            if (style.bold() || !style.italic() || !style.families().isEmpty()
                    && !style.families().get(0).equalsIgnoreCase("Edwin")) return null;
            for (int i = 0; i < run.text().length(); i++) {
                double advance = italicAdvance(run.text().charAt(i));
                if (advance == 0) return null;
                width += advance * style.printedSize();
            }
        }
        // Most glyphs have positive side bearings. Preserve the occasional italic overhang.
        var first = text.runs().get(0);
        var last = text.runs().get(text.runs().size() - 1);
        width += italicOverhang(first.text().charAt(0)) * first.style().printedSize() / 2
                + italicOverhang(last.text().charAt(last.text().length() - 1)) * last.style().printedSize() / 2;
        return width;
    }

    private static boolean defaultFamily(Score.TextStyle style) {
        return style.families().isEmpty() || style.families().get(0).equalsIgnoreCase("Edwin")
                || style.families().get(0).equalsIgnoreCase("serif");
    }

    static double regularAdvance(char c) {
        String measured = " abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789.,:;!?\'()-[]";
        return measured.indexOf(c) < 0 ? 0 : glyph(c).advance;
    }

    static double italicAdvance(char c) {
        return switch (c) {
            case 'a', 'p' -> .581;
            case 'b', 'q', '0', '1', '2', '3', '4', '5', '6', '7', '8', '9' -> .562;
            case 'c', 's' -> .435;
            case 'd', 'h', 'n', 'u', 'J' -> .617;
            case 'e', 'r', '?' -> .448;
            case 'f' -> .305;
            case 'g' -> .538;
            case 'i', 'l', '!', '-', '(', ')', '[', ']' -> .339;
            case 'j' -> .321;
            case 'k' -> .544;
            case 'm' -> .895;
            case 'o', 'x', 'y' -> .508;
            case 't' -> .357;
            case 'v' -> .526;
            case 'w', 'D', 'G', 'O', 'Q' -> .786;
            case 'z' -> .466;
            case 'A' -> .774;
            case 'B', 'E' -> .732;
            case 'C' -> .726;
            case 'F', 'L' -> .671;
            case 'H' -> .841;
            case 'I' -> .411;
            case 'K' -> .750;
            case 'M' -> .956;
            case 'N', 'U' -> .822;
            case 'P' -> .629;
            case 'R' -> .756;
            case 'S', 'Z' -> .665;
            case 'T', 'V', 'X' -> .714;
            case 'W' -> .974;
            case 'Y' -> .689;
            case ' ', '.', ',', ':', ';', '\'' -> .278;
            case '"' -> .405;
            case '/' -> .484;
            case '&' -> .859;
            default -> 0;
        };
    }

    private static double italicOverhang(char c) {
        return switch (c) {
            case 'f' -> .25;
            case 'j' -> .167;
            case 'X' -> .138;
            case 'K' -> .113;
            case '[', ']' -> .109;
            case 'N' -> .094;
            case 'H', 'P' -> .074;
            case 'g', 'F' -> .07;
            case 'I', 'M', 'J' -> .057;
            case 'Y' -> .044;
            case 'p', 'y', 'V', 'Z' -> .034;
            case '(', ')', 'E', 'L', 'x' -> .024;
            default -> 0;
        };
    }

    static boolean supports(StyledText text, Score.TextStyle base) {
        return !text.hasNativeMusic() && (text.runs().isEmpty() ? defaultFace(base)
                : text.runs().stream().allMatch(run -> defaultFace(run.style())));
    }

    private static boolean defaultFace(Score.TextStyle style) {
        return !style.bold() && !style.italic() && defaultFamily(style);
    }

    // Each entry contains the measured advance, combined edge adjustment,
    // rise and drop for independently rendered repeated-character controls.
    private static Glyph glyph(int code) {
        return switch (code) {
            case 'a' -> new Glyph(0.56, -0.06, 0.49, 0.02);
            case 'b' -> new Glyph(0.56, -0.04, 0.75, 0.02);
            case 'c' -> new Glyph(0.45, -0.04, 0.49, 0.02);
            case 'd', '\u00df' -> new Glyph(0.58, -0.06, 0.75, 0.02);
            case 'e', 'o' -> new Glyph(0.51, -0.07, 0.49, 0.02);
            case 'f' -> new Glyph(0.32, 0.11, 0.75, 0.00);
            case 'g' -> new Glyph(0.54, -0.01, 0.50, 0.20);
            case 'h' -> new Glyph(0.62, -0.02, 0.75, 0.00);
            case 'i' -> new Glyph(0.32, -0.04, 0.72, 0.00);
            case 'j' -> new Glyph(0.29, 0.07, 0.73, 0.20);
            case 'k' -> new Glyph(0.62, -0.03, 0.75, 0.00);
            case 'l' -> new Glyph(0.32, -0.05, 0.75, 0.00);
            case 'm' -> new Glyph(0.90, -0.04, 0.49, 0.00);
            case 'n' -> new Glyph(0.62, -0.04, 0.49, 0.00);
            case 'p' -> new Glyph(0.58, -0.06, 0.49, 0.20);
            case 'q' -> new Glyph(0.56, -0.04, 0.49, 0.20);
            case 'r' -> new Glyph(0.47, -0.04, 0.49, 0.00);
            case 's' -> new Glyph(0.46, -0.08, 0.49, 0.02);
            case 't' -> new Glyph(0.39, -0.03, 0.67, 0.02);
            case 'u' -> new Glyph(0.62, -0.03, 0.47, 0.02);
            case 'v' -> new Glyph(0.54, -0.01, 0.47, 0.02);
            case 'w' -> new Glyph(0.79, -0.02, 0.47, 0.02);
            case 'x' -> new Glyph(0.54, -0.01, 0.47, 0.00);
            case 'y' -> new Glyph(0.54, -0.01, 0.47, 0.21);
            case 'z' -> new Glyph(0.48, -0.08, 0.47, 0.00);
            case 'A' -> new Glyph(0.79, -0.03, 0.74, 0.00);
            case 'B', 'E' -> new Glyph(0.73, -0.09, 0.73, 0.00);
            case 'C' -> new Glyph(0.73, -0.09, 0.75, 0.02);
            case 'D' -> new Glyph(0.79, -0.07, 0.73, 0.00);
            case 'F', 'L' -> new Glyph(0.67, -0.05, 0.73, 0.00);
            case 'G' -> new Glyph(0.79, -0.05, 0.75, 0.02);
            case 'H' -> new Glyph(0.84, -0.05, 0.73, 0.00);
            case 'I' -> new Glyph(0.41, -0.07, 0.73, 0.00);
            case 'J' -> new Glyph(0.56, -0.02, 0.73, 0.02);
            case 'K' -> new Glyph(0.79, -0.00, 0.73, 0.00);
            case 'M' -> new Glyph(0.95, -0.05, 0.73, 0.00);
            case 'N' -> new Glyph(0.82, -0.04, 0.73, 0.02);
            case 'O' -> new Glyph(0.79, -0.09, 0.75, 0.02);
            case 'P' -> new Glyph(0.67, -0.03, 0.73, 0.00);
            case 'Q' -> new Glyph(0.79, -0.07, 0.75, 0.19);
            case 'R' -> new Glyph(0.75, -0.05, 0.73, 0.02);
            case 'S' -> new Glyph(0.65, -0.10, 0.75, 0.02);
            case 'T' -> new Glyph(0.69, -0.06, 0.73, 0.00);
            case 'U' -> new Glyph(0.82, -0.02, 0.73, 0.02);
            case 'V' -> new Glyph(0.73, 0.02, 0.73, 0.02);
            case 'W' -> new Glyph(1.03, -0.06, 0.73, 0.02);
            case 'X' -> new Glyph(0.71, 0.02, 0.73, 0.00);
            case 'Y' -> new Glyph(0.71, 0.03, 0.73, 0.00);
            case 'Z' -> new Glyph(0.62, -0.06, 0.73, 0.00);
            case '0' -> new Glyph(0.56, -0.09, 0.71, 0.02);
            case '1' -> new Glyph(0.56, -0.16, 0.71, 0.00);
            case '2' -> new Glyph(0.56, -0.08, 0.71, 0.00);
            case '3', '5', '7' -> new Glyph(0.56, -0.10, 0.71, 0.02);
            case '4' -> new Glyph(0.56, -0.05, 0.71, 0.00);
            case '6', '8', '9' -> new Glyph(0.56, -0.08, 0.71, 0.02);
            case ' ' -> new Glyph(0.28, 0.00, 0.00, 0.00);
            case '.' -> new Glyph(0.28, -0.14, 0.12, 0.02);
            case ',' -> new Glyph(0.28, -0.12, 0.12, 0.19);
            case ':' -> new Glyph(0.28, -0.14, 0.48, 0.02);
            case ';' -> new Glyph(0.28, -0.12, 0.48, 0.19);
            case '!' -> new Glyph(0.29, -0.10, 0.74, 0.02);
            case '?' -> new Glyph(0.45, -0.06, 0.74, 0.02);
            case '\'' -> new Glyph(0.15, 0.30, 0.74, 0.00);
            case '\u2019' -> new Glyph(0.16, 0.27, 0.75, 0.00);
            case '(', ')' -> new Glyph(0.34, -0.09, 0.74, 0.13);
            case '[', ']', '{', '}' -> new Glyph(0.34, -0.10, 0.73, 0.12);
            case '-' -> new Glyph(0.34, -0.09, 0.28, 0.00);
            case '\u2013' -> new Glyph(0.56, -0.00, 0.27, 0.00);
            case '\u2014' -> new Glyph(1.01, -0.00, 0.27, 0.00);
            case '\u2026' -> new Glyph(1.01, -0.21, 0.12, 0.02);
            case '\u00e9', '\u00e8', '\u00f3' -> new Glyph(0.51, -0.07, 0.71, 0.02);
            case '\u00eb', '\u00f6' -> new Glyph(0.51, -0.07, 0.65, 0.02);
            case '\u00ef' -> new Glyph(0.32, -0.01, 0.65, 0.00);
            case '\u00fc' -> new Glyph(0.62, -0.03, 0.65, 0.02);
            case '\u00e4' -> new Glyph(0.56, -0.06, 0.65, 0.02);
            case '\u00ed' -> new Glyph(0.32, -0.02, 0.71, 0.00);
            case '\u00fa' -> new Glyph(0.62, -0.03, 0.71, 0.02);
            case '\u00f1' -> new Glyph(0.62, -0.04, 0.67, 0.00);
            case '\u00e7' -> new Glyph(0.45, -0.04, 0.49, 0.22);
            case '\u201c', '\u201d' -> new Glyph(0.39, -0.05, 0.74, 0.00);
            default -> fallback(code);
        };
    }

    private static Glyph fallback(int code) {
        if (Character.isWhitespace(code)) return new Glyph(.28, 0, 0, 0);
        if (Character.getType(code) == Character.NON_SPACING_MARK) return new Glyph(0, 0, .75, 0);
        String value = new String(Character.toChars(code));
        return new Glyph(TextMetrics.lyricEms(value), -.05, TextMetrics.inkAscent(value), TextMetrics.inkDescent(value));
    }
}

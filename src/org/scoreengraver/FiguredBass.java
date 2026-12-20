package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;
import org.w3c.dom.Element;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Xml.*;

/** Figures attach to the next regular note. Consecutive groups can divide its duration. */
final class FiguredBass {
    private record Change(Time delay, String value, boolean below) {}
    private final List<Change> changes = new ArrayList<>();
    private Time delay = Time.ZERO;

    void add(Element item, Divisions divisions) {
        if (!"no".equals(item.getAttribute("print-object"))) {
            var rows = new StringJoiner("\n");
            for (var figure : children(item, "figure")) {
                rows.add(sign(text(figure, "prefix")) + text(figure, "figure-number") + sign(text(figure, "suffix")));
            }
            String value = rows.toString();
            if (!value.isBlank()) {
                if ("yes".equals(item.getAttribute("parentheses"))) value = "(" + value + ")";
                changes.add(new Change(delay, value, !"above".equals(item.getAttribute("placement"))));
            }
        }
        delay = delay.plus(divisions.duration(item, 1));
    }

    void place(Time onset, List<Direction> directions) {
        for (var change : changes)
            directions.add(new Direction(onset.plus(change.delay), Mark.FIGURED_BASS, change.value, change.below));
    }

    private static String sign(String name) {
        return switch (name) {
            case "sharp" -> "♯";
            case "flat" -> "♭";
            case "natural" -> "♮";
            case "plus" -> "+";
            case "flat-flat" -> "𝄫";
            case "double-sharp" -> "𝄪";
            case "sharp-sharp" -> "♯♯";
            case "slash" -> "/";
            case "back-slash" -> "\\";
            case "vertical" -> "|";
            default -> name;
        };
    }

    // SMuFL figured-bass glyphs. Center numbers on the beat even when an accidental precedes them.
    static final double ASCENT = 1.48;
    private static final double LEADING = 1.82;
    private static final Drawing.Type MUSIC = new Drawing.Type(Drawing.Face.MUSIC, 4.32, false, false);
    private static final Drawing.Type WORDS = new Drawing.Type(1.66, false, false);
    private static final int[] DIGITS = {0xea50, 0xea51, 0xea52, 0xea54, 0xea55, 0xea57, 0xea5b, 0xea5d, 0xea60, 0xea61};

    private static int code(int c) {
        if (c >= '0' && c <= '9') return DIGITS[c - '0'];
        return switch (c) {
            case 0x1d12b -> 0xea63;
            case '♭' -> 0xea64;
            case '♮' -> 0xea65;
            case '♯' -> 0xea66;
            case 0x1d12a -> 0xea67;
            case '+' -> 0xea6c;
            default -> 0;
        };
    }

    private static double width(int c) {
        return switch (c) {
            case '1', '♮', '+' -> .74;
            case '♭', '♯' -> .86;
            case 0x1d12b -> 1.21;
            default -> code(c) != 0 ? 1.04 : WORDS.size() * TextMetrics.ems(Character.toString(c));
        };
    }

    static double height(String value) {
        return LEADING * (1 + value.chars().filter(c -> c == '\n').count());
    }

    static double halfWidth(String value) { return draw(null, value, 0, 0); }

    static double draw(Drawing pen, String value, double center, double y) {
        boolean round = value.startsWith("(") && value.endsWith(")");
        String[] rows = (round ? value.substring(1, value.length() - 1) : value).split("\n", -1);
        double half = 0;
        for (String row : rows) {
            int length = row.length();
            boolean overstrike = length > 1 && "/\\|".indexOf(row.charAt(length - 1)) >= 0
                    && Character.isDigit(row.charAt(length - 2));
            if (overstrike) length--;
            double prefix = 0, digits = 0, full = 0;
            for (int i = 0; i < length;) {
                int c = row.codePointAt(i);
                double advance = width(c);
                if (Character.isDigit(c)) digits += advance;
                else if (digits == 0) prefix += advance;
                full += advance;
                i += Character.charCount(c);
            }
            double left = digits == 0 ? full / 2 : prefix + digits / 2;
            half = Math.max(half, Math.max(left, full - left));
            if (pen == null) continue;
            double x = center - left;
            for (int i = 0; i < length;) {
                int c = row.codePointAt(i);
                int glyph = code(c);
                pen.text(Character.toString(glyph == 0 ? c : glyph), x, y, Scene.Align.LEFT,
                        glyph == 0 ? WORDS : MUSIC, false);
                i += Character.charCount(c);
                x += width(c);
            }
            if (overstrike) {
                double run = switch (row.charAt(length)) { case '/' -> .58; case '\\' -> -.58; default -> 0; };
                pen.segment(center - run, y + .12, center + run, y - 1.18, .095);
            }
            y += LEADING;
        }
        if (round) {
            double top = y - rows.length * LEADING - ASCENT + .08;
            double bottom = y - ASCENT - .08;
            half += .56;
            if (pen != null) for (int side = -1; side <= 1; side += 2) {
                double x = center + half * side;
                pen.begin("FigureParenthesis", .1, false, false);
                pen.move(x - .38 * side, top);
                pen.cubic(x + .1 * side, top + .35, x + .1 * side, bottom - .35, x - .38 * side, bottom);
                pen.end();
            }
        }
        return half;
    }
}

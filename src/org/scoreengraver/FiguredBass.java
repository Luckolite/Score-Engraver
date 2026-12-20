package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;
import org.w3c.dom.Element;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Xml.*;

/** Figures attach to the next regular note. Consecutive groups can divide its duration. */
final class FiguredBass {
    private record Change(Time delay, Time span, String value, boolean below, List<Extension> lines, TextStyle style, FigureStyle figureStyle, LabelPlacement placement) {}
    private final List<Change> changes = new ArrayList<>();
    private Time delay = Time.ZERO;

    void add(Element item, Divisions divisions) {
        Time span = divisions.duration(item, 1);
        if (!"no".equals(item.getAttribute("print-object"))) {
            var style = TextMetrics.musicXmlStyle(item, TextStyle.standard(Mark.FIGURED_BASS).size());
            var rows = new StringJoiner("\n");
            var lines = new ArrayList<Extension>();
            int row = 0;
            for (var figure : children(item, "figure")) {
                row++;
                rows.add(sign(text(figure, "prefix")) + text(figure, "figure-number") + sign(text(figure, "suffix")));
                for (var extend : children(figure, "extend")) {
                    var action = switch (extend.getAttribute("type")) {
                        case "stop" -> Extension.Action.END;
                        case "continue" -> Extension.Action.RESUME;
                        default -> Extension.Action.START;
                    };
                    lines.add(new Extension(Extension.Kind.FIGURE, action, Integer.toString(row), Extension.PedalSign.DEFAULT,
                            DirectionLine.standard(Extension.Kind.FIGURE).withColor(NoteColors.color(extend, style.argb()))));
                }
            }
            String value = rows.toString();
            if (!value.isBlank() && "yes".equals(item.getAttribute("parentheses"))) value = "(" + value + ")";
            changes.add(new Change(delay, span, value, !"above".equals(item.getAttribute("placement")), lines, style,
                    FigureStyle.musicXml(style), LabelPlacement.musicXml(item)));
        }
        delay = delay.plus(span);
    }

    void place(Time onset, Time duration, List<Direction> directions) {
        for (var change : changes) {
            Time start = onset.plus(change.delay);
            if (!change.value.isBlank())
                directions.add(new Direction(start, Mark.FIGURED_BASS, change.value, change.below, change.style)
                        .withFigureStyle(change.figureStyle).positioned(change.placement));
            for (var line : change.lines) {
                Time time = start;
                if (line.action().closes())
                    time = change.span.equals(Time.ZERO) ? onset.plus(duration) : start.plus(change.span);
                directions.add(new Direction(time, Mark.EXTENSION, new StyledText(""), change.below,
                        change.style, -1, null, line).withFigureStyle(change.figureStyle).positioned(change.placement));
            }
        }
    }

    private static String sign(String name) {
        return switch (name) {
            case "sharp" -> "♯";
            case "flat" -> "♭";
            case "natural" -> "♮";
            case "plus", "cross" -> "+";
            case "flat-flat" -> "𝄫";
            case "double-sharp" -> "𝄪";
            case "sharp-sharp" -> "♯♯";
            case "slash" -> "/";
            case "back-slash", "backslash" -> "\\";
            case "vertical" -> "|";
            default -> name;
        };
    }

    // SMuFL figured-bass glyphs. Center numbers on the beat even when an accidental precedes them.
    static final double ASCENT = 1.48;
    static final double LEADING = 1.82;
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
            case '[' -> 0xea68;
            case ']' -> 0xea69;
            case '(' -> 0xea6a;
            case ')' -> 0xea6b;
            case '+' -> 0xea6c;
            default -> 0;
        };
    }

    private static double width(int c) {
        return switch (c) {
            case '(', ')', '[', ']' -> .48;
            case '1', '♮', '+' -> .74;
            case '♭', '♯' -> .86;
            case 0x1d12b -> 1.21;
            default -> code(c) != 0 ? 1.04 : WORDS.size() * TextMetrics.ems(Character.toString(c));
        };
    }

    // Bravura advance widths and native text-size correction measured from printed digits.
    private static final double[] DIGIT_ADVANCES = {1.102, .678, 1.045, .972, 1.020, .972, 1.020, 1.024, 1.002, 1.020};
    private static final double[] NATIVE_WIDTH = {1.018, 1.632, 1.084, 1.073, 1.061, 1.295, 1.035, 1.089, 1.155, 1.035};
    private static final double[] NATIVE_HEIGHT = {1.183, 1.181, 1.165, 1.183, 1.183, 1.159, 1.193, 1.225, 1.188, 1.193};

    private record Alteration(int suffix, int glyph, char mark) {
        boolean stroke() { return glyph == 0 && mark != '+'; }
    }

    private record Token(int character, int glyph, double advance, double digitWidth, double widthScale, double heightScale) {}

    private static int suffixIndex(String value) {
        int index = value.length() - 1;
        while (index >= 0 && ")]".indexOf(value.charAt(index)) >= 0) index--;
        return index > 0 && "+/\\|".indexOf(value.charAt(index)) >= 0 && Character.isDigit(value.charAt(index - 1)) ? index : -1;
    }

    static boolean hasAlteredDigit(String row) { return suffixIndex(row) >= 0; }
    private static Alteration alteration(String row, FigureStyle appearance) {
        int suffix = suffixIndex(row);
        if (suffix < 0) return null;
        char mark = row.charAt(suffix);
        char digit = row.charAt(suffix - 1);
        // Combined glyphs represent an individual digit. Keep a multi-digit interval intact.
        if (suffix > 1 && Character.isDigit(row.charAt(suffix - 2)))
            return mark == '+' ? null : new Alteration(suffix, 0, mark);
        int glyph = 0;
        if (appearance.nativeAnchor() != null && (mark == '+' || mark == '\\')) {
            if (digit == '2') mark = '+';
            else if (digit == '4') glyph = 0xea56;
            else if ("5679".indexOf(digit) >= 0) {
                mark = '\\';
                if (appearance.alternateGlyphs()) glyph = switch (digit) {
                    case '5' -> 0xea59;
                    case '6' -> 0xea6f;
                    case '7' -> 0xea5e;
                    default -> 0xea62;
                };
            }
        } else if (mark == '/') {
            glyph = switch (digit) { case '5' -> 0xea5a; case '7' -> 0xecc0; default -> 0; };
        } else if (mark == '\\') {
            glyph = switch (digit) {
                case '5' -> 0xea59;
                case '6' -> 0xea5c;
                case '7' -> 0xea5f;
                case '9' -> 0xea62;
                default -> 0;
            };
        }
        return glyph == 0 && mark == '+' && row.charAt(suffix) == '+' ? null : new Alteration(suffix, glyph, mark);
    }

    private static double combinedWidth(int glyph) {
        return switch (glyph) {
            case 0xea56 -> 1.382;
            case 0xea5c, 0xea5f, 0xea62, 0xecc0 -> 1.16;
            default -> 1.04;
        };
    }

    private static List<Token> tokens(String row, Alteration alteration, FigureStyle appearance) {
        var result = new ArrayList<Token>();
        boolean nativeMetrics = appearance.nativeAnchor() != null;
        for (int i = 0; i < row.length();) {
            int c = row.codePointAt(i), index = i;
            i += Character.charCount(c);
            if (alteration != null && index == alteration.suffix) {
                if (alteration.glyph != 0 || alteration.stroke()) continue;
                c = alteration.mark;
            }
            int glyph = alteration != null && index == alteration.suffix - 1 && alteration.glyph != 0 ? alteration.glyph : code(c);
            int digit = c >= '0' && c <= '9' ? c - '0' : -1;
            double sx = nativeMetrics && digit >= 0 ? NATIVE_WIDTH[digit] : 1;
            double sy = nativeMetrics ? digit >= 0 ? NATIVE_HEIGHT[digit] : 1.18 : 1;
            double base = (nativeMetrics && digit >= 0 ? DIGIT_ADVANCES[digit] : width(c)) * sx;
            double advance = alteration != null && glyph != 0 && glyph == alteration.glyph ? Math.max(base, combinedWidth(glyph) * sx) : base;
            result.add(new Token(c, glyph, advance * appearance.scale(), Character.isDigit(c) ? base * appearance.scale() : 0, sx, sy));
        }
        return result;
    }

    static double halfWidth(String value) { return halfWidth(value, FigureStyle.STANDARD); }
    static double halfWidth(String value, FigureStyle appearance) { return draw(null, value, 0, 0, appearance); }

    static double draw(Drawing pen, String value, double center, double y, FigureStyle appearance) {
        double scale = appearance.scale();
        var words = scale == 1 || pen == null ? WORDS : new Drawing.Type(WORDS.face(), WORDS.size() * scale, false, false);
        boolean round = value.startsWith("(") && value.indexOf(')') == value.length() - 1;
        String[] rows = (round ? value.substring(1, value.length() - 1) : value).split("\\n", -1);
        double half = 0;
        for (String row : rows) {
            Alteration alteration = alteration(row, appearance);
            var tokens = tokens(row, alteration, appearance);
            double prefix = 0, digits = 0, full = 0;
            for (Token token : tokens) {
                if (token.digitWidth > 0) digits += token.digitWidth;
                else if (digits == 0) prefix += token.advance;
                full += token.advance;
            }
            double left = digits == 0 ? full / 2 : prefix + digits / 2;
            half = Math.max(half, Math.max(left, full - left));
            if (alteration != null && alteration.stroke()) half = Math.max(half, .63 * scale);
            if (pen == null) continue;
            double x = center - left;
            for (Token token : tokens) {
                Drawing.Type type = token.glyph == 0 ? words
                        : scale == 1 && token.widthScale == 1 && token.heightScale == 1 ? MUSIC
                        : new Drawing.Type(MUSIC.face(), MUSIC.size() * scale * token.widthScale, false, false,
                        MUSIC.height() * scale * token.heightScale);
                pen.text(Character.toString(token.glyph == 0 ? token.character : token.glyph), x, y, Scene.Align.LEFT, type, false);
                x += token.advance;
            }
            if (alteration != null && alteration.stroke()) {
                double run = switch (alteration.mark) { case '/' -> .58; case '\\' -> -.58; default -> 0; };
                double reach = appearance.nativeAnchor() == null ? 1.18 : 1.42;
                pen.segment(center - run * scale, y + .12 * scale, center + run * scale, y - reach * scale, .095 * scale);
            }
            y += appearance.leading();
        }
        if (round) {
            double top = y - rows.length * appearance.leading() - appearance.ascent(value) + .08 * scale;
            double bottom = y - appearance.leading() + (LEADING - ASCENT - .08) * scale;
            half += .56 * scale;
            if (pen != null) for (int side = -1; side <= 1; side += 2) {
                double x = center + half * side;
                pen.begin("FigureParenthesis", .1 * scale, false, false);
                pen.move(x - .38 * side * scale, top);
                pen.cubic(x + .1 * side * scale, top + .35 * scale, x + .1 * side * scale, bottom - .35 * scale, x - .38 * side * scale, bottom);
                pen.end();
            }
        }
        return half;
    }
}

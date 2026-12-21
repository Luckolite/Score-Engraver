package org.scoreengraver;

import java.util.List;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Scene.*;

/** Meter columns share the same bearings at openings, changes and warnings. */
final class MeterLayout {
    private MeterLayout() {}

    static double width(Meter meter) {
        double width = bodyWidth(meter);
        var alt = meter.alternate();
        if (alt != null) width += before(alt.relation()) + bodyWidth(alt.meter()) + after(alt.relation());
        return 1.4 + width * meter.style().width();
    }

    static double draw(List<Ink> ink, Meter meter, double x, double middle) {
        x += .6;
        int first = ink.size();
        notation(ink, meter, x, middle);
        if (meter.style() != MeterStyle.DEFAULT) meter.style().apply(ink, first, x, middle);
        return x;
    }

    private static void notation(List<Ink> ink, Meter meter, double x, double middle) {
        body(ink, meter, x, middle);
        var alt = meter.alternate();
        if (alt == null) return;
        var relation = alt.relation();
        double start = x + bodyWidth(meter);
        double next = start + before(relation);
        double end = next + bodyWidth(alt.meter());
        switch (relation) {
            case PARENTHESES -> {
                ink.add(new Glyph(0xe094, start + .6, middle, 1));
                ink.add(new Glyph(0xe095, end + .35, middle, 1));
            }
            case BRACKET -> {
                bracket(ink, start + .6, middle, .45);
                bracket(ink, end + .9, middle, -.45);
            }
            case EQUALS -> ink.add(new Glyph(0xe08f, start + .55, middle, 1));
            case HYPHEN -> ink.add(new Glyph(0xe090, start + .55, middle, 1));
            case SLASH -> ink.add(new Glyph(0xe08e, start + .55, middle, 1));
            case SPACE -> { }
        }
        body(ink, alt.meter(), next, middle);
    }

    private static void bracket(List<Ink> ink, double x, double y, double hook) {
        ink.add(new Line(x, y - 2, x, y + 2, .15));
        for (double edge : new double[]{y - 2, y + 2})
            ink.add(new Line(x, edge, x + hook, edge, .15));
    }

    private static double before(AlternateMeter.Relation relation) {
        return switch (relation) {
            case PARENTHESES -> 1.7;
            case BRACKET -> 1.5;
            case SLASH -> 3.1;
            case EQUALS, HYPHEN -> 2.9;
            case SPACE -> 1;
        };
    }

    private static double after(AlternateMeter.Relation relation) {
        return switch (relation) {
            case PARENTHESES -> 1.1;
            case BRACKET -> .9;
            default -> 0;
        };
    }

    private static double bodyWidth(Meter value) {
        MeterLabel label = value.label();
        if (label != null && label.freeTime()) {
            return switch (label.freeTimeGlyph()) {
                case 0xe09c -> 1.65;
                case 0xe09d -> 3.4;
                default -> TextStyle.standard(Mark.WORDS).size() * TextMetrics.ems(label.upper());
            };
        }
        if (value.symbol() == MeterSymbol.COMMON || value.symbol() == MeterSymbol.CUT) return advance("4");
        if (value.symbol() == MeterSymbol.CUT_TWO) return advance('2');
        if (value.symbol() == MeterSymbol.CUT_THREE) return advance('3');
        String upper = numerator(value);
        if (value.symbol() == MeterSymbol.SINGLE_NUMBER) return advance(upper);
        if (value.symbol() == MeterSymbol.NOTE || value.symbol() == MeterSymbol.DOTTED_NOTE)
            return Math.max(advance(noteNumerator(value)), 1.8);
        if (value.parts().isEmpty())
            return fractionWidth(upper, denominator(value), value.separator());
        double width = (value.parts().size() - 1) * (advance('+') + .6);
        for (MeterPart part : value.parts())
            width += fractionWidth(numerator(0, part.groups()), Integer.toString(part.unit()), value.separator());
        return width;
    }

    private static String numerator(Meter value) {
        return value.label() == null ? numerator(value.beats(), value.groups()) : value.label().upper();
    }

    private static String denominator(Meter value) {
        return value.label() == null ? Integer.toString(value.unit()) : value.label().lower();
    }

    private static String numerator(int beats, List<Integer> groups) {
        if (groups.isEmpty()) return Integer.toString(beats);
        var label = new java.util.StringJoiner("+");
        for (int group : groups) label.add(Integer.toString(group));
        return label.toString();
    }

    private static void body(List<Ink> ink, Meter value, double x, double middle) {
        MeterLabel label = value.label();
        if (label != null && label.freeTime()) {
            int code = label.freeTimeGlyph();
            if (code == 0) ink.add(new Label(Mark.WORDS, label.upper(), x, middle + .7));
            else ink.add(new Glyph(code, x, middle, 1));
            return;
        }
        if (value.symbol() == MeterSymbol.COMMON || value.symbol() == MeterSymbol.CUT) {
            ink.add(new Glyph(value.symbol() == MeterSymbol.COMMON ? 0xe08a : 0xe08b, x, middle, 1));
            return;
        }
        if (value.symbol() == MeterSymbol.CUT_TWO || value.symbol() == MeterSymbol.CUT_THREE) {
            boolean two = value.symbol() == MeterSymbol.CUT_TWO;
            double center = x + (two ? .89 : .82);
            ink.add(new Glyph(two ? 0xe082 : 0xe083, x, middle, 1));
            ink.add(new Line(center, middle - 1.45, center, middle + 1.45, .14));
            return;
        }
        if (value.symbol() == MeterSymbol.SINGLE_NUMBER) {
            String upper = numerator(value);
            number(ink, upper, x + advance(upper) / 2, middle);
            return;
        }
        if (value.symbol() == MeterSymbol.NOTE || value.symbol() == MeterSymbol.DOTTED_NOTE) {
            drawNoteMeter(ink, x, middle, value);
            return;
        }
        if (value.parts().isEmpty()) {
            fraction(ink, numerator(value), denominator(value), value.separator(), x, middle);
            return;
        }
        for (int i = 0; i < value.parts().size(); i++) {
            if (i > 0) {
                ink.add(new Glyph(0xe08d, x + .3, middle, 1));
                x += advance('+') + .6;
            }
            MeterPart part = value.parts().get(i);
            String upper = numerator(0, part.groups());
            String lower = Integer.toString(part.unit());
            fraction(ink, upper, lower, value.separator(), x, middle);
            x += fractionWidth(upper, lower, value.separator());
        }
    }

    private static String noteNumerator(Meter value) {
        if (value.symbol() != MeterSymbol.DOTTED_NOTE) return numerator(value.beats(), value.groups());
        return numerator(value.beats() / 3, value.groups().stream().map(n -> n / 3).collect(JavaCompat.immutableList()));
    }

    private static void drawNoteMeter(List<Ink> ink, double x, double middle, Meter value) {
        boolean dotted = value.symbol() == MeterSymbol.DOTTED_NOTE;
        int unit = dotted ? value.unit() / 2 : value.unit();
        int glyph = unit == 1 ? 0xeca2 : 0xeca4 + 2 * (Integer.numberOfTrailingZeros(unit) - 1);
        // Downstem metronome glyphs grow with each added flag. Fit the
        // stem into the lower half without putting the dot on a rule.
        double descent = switch (unit) {
            case 32 -> 3.52;
            case 64 -> 4.26;
            case 128 -> 4.99;
            case 256 -> 5.61;
            case 512 -> 6.28;
            case 1024 -> 6.98;
            default -> 2.82;
        };
        double size = Math.min(.52, 1.5 / descent);
        double width = (unit == 1 ? 1.84 : 1.36) * size;
        double dot = dotted ? .6 : 0;
        String upper = noteNumerator(value);
        double center = x + Math.max(advance(upper), 1.8) / 2;
        number(ink, upper, center, middle - 1);
        double left = center - (width + dot) / 2;
        double y = middle + (unit == 1 ? 1.5 : .5);
        ink.add(new Glyph(glyph, left, y, size));
        if (dotted) ink.add(new Glyph(0xecb7, left + width + .18, y, .85));
    }

    private static double fractionWidth(String upper, String lower, MeterSeparator separator) {
        double a = advance(upper), b = advance(lower);
        return switch (separator) {
            case NONE, HORIZONTAL -> Math.max(a, b);
            case ADJACENT -> a + b + .3;
            case DIAGONAL, VERTICAL -> a + b + 1.15;
        };
    }

    private static void fraction(List<Ink> ink, String upper, String lower, MeterSeparator separator,
                                 double x, double middle) {
        double width = fractionWidth(upper, lower, separator);
        if (separator == MeterSeparator.NONE || separator == MeterSeparator.HORIZONTAL) {
            double shift = separator == MeterSeparator.HORIZONTAL ? 1.15 : 1;
            number(ink, upper, x + width / 2, middle - shift);
            number(ink, lower, x + width / 2, middle + shift);
            if (separator == MeterSeparator.HORIZONTAL)
                ink.add(new Line(x, middle, x + width, middle, .15));
            return;
        }
        double a = advance(upper), b = advance(lower);
        boolean diagonal = separator == MeterSeparator.DIAGONAL;
        double shift = diagonal ? .75 : 0;
        number(ink, upper, x + a / 2, middle - shift);
        number(ink, lower, x + width - b / 2, middle + shift);
        double line = x + a + .575;
        if (diagonal) ink.add(new Line(line - .45, middle + 1.55, line + .45, middle - 1.55, .15));
        else if (separator == MeterSeparator.VERTICAL)
            ink.add(new Line(line, middle - 1.45, line, middle + 1.45, .15));
    }

    // Rounded Bravura advances in staff spaces keep adjacent digits clear.
    static double advance(char c) {
        return switch (c) {
            case '0', '4' -> 1.88;
            case '1' -> 1.34;
            case '2' -> 1.78;
            case '3' -> 1.68;
            case '5' -> 1.61;
            case '6', '8', '9' -> 1.74;
            case '7' -> 1.76;
            case '+' -> 1.25;
            case '(', ')' -> .55;
            case '×' -> 1.75;
            case '¼', '½', '¾', '⅓', '⅔' -> 1.8;
            default -> 1.65;
        };
    }

    private static double advance(String label) {
        if (label.length() == 1) return 1.65;
        double width = 0;
        for (int i = 0; i < label.length(); i++) width += advance(label.charAt(i));
        return width;
    }

    private static void number(List<Ink> ink, String label, double center, double y) {
        double x = center - advance(label) / 2;
        for (int i = 0; i < label.length(); i++) {
            char c = label.charAt(i);
            ink.add(new Glyph(MeterLabel.glyph(c), x, y, 1));
            x += advance(c);
        }
    }
}

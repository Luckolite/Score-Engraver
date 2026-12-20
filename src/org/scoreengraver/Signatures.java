package org.scoreengraver;

import java.util.List;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Scene.*;

/** A staff header or a compact change before the corresponding note column. */
record Signatures(Signature previous, Signature current, boolean system, double height, boolean tab) {
    static final double GAP = .5;
    // Keep a common planning width for aligned meters and courtesy changes.
    private static final double KEY_SLOT = 1.1;
    private static final int[] SHARPS = {8, 5, 9, 6, 3, 7, 4};
    private static final int[] FLATS = {4, 7, 3, 6, 2, 5, 1};

    static Signatures opening(List<Bar> bars, int index, boolean system) {
        Bar b = bars.get(index);
        Signature prior = index == 0 ? null : bars.get(index - 1).closing();
        if (system && prior != null && b.courtesy().key() && prior.fifths() != b.opening().fifths()) {
            // Cancellation naturals already appeared at the previous line end.
            prior = new Signature(prior.clef(), b.opening().fifths(), prior.meter());
        }
        return new Signatures(prior, b.opening(), system, b.height(), b.tab());
    }

    static Signatures entry(List<Bar> bars, int index) {
        Bar bar = bars.get(index);
        return new Signatures(null, bar.opening(), true, bar.height(), bar.tab());
    }

    static Signatures start(Score score, int staff, int index) {
        var bars = score.staves().get(staff);
        return StaffSections.reentry(score, staff, index) ? entry(bars, index) : opening(bars, index, true);
    }

    private static Signatures preview(List<Bar> bars, int end) {
        Bar next = bars.get(end);
        Signature old = bars.get(end - 1).closing(), now = next.opening();
        Courtesy show = next.courtesy();
        Signature visible = new Signature(show.clef() ? now.clef() : old.clef(),
                show.key() ? now.fifths() : old.fifths(), show.meter() ? now.meter() : old.meter());
        return new Signatures(old, visible, false, next.height(), next.tab());
    }

    /** Shared columns on either side of a barline, including end-of-system warnings. */
    record Boundary(double before, double keys, double time, boolean doubleRule, double entry) {
        static final Boundary EMPTY = new Boundary(0, 0, 0, false, 0);

        static Boundary at(Score score, int end, boolean warning) {
            if (end == 0 || end == score.staves().get(0).size()) return EMPTY;
            double before = 0, keys = 0, time = 0, entryWidth = 0;
            for (int staff = 0; staff < score.staves().size(); staff++) {
                var bars = score.staves().get(staff);
                double factor = score.systemLayout().staffSize(staff, warning ? end - 1 : end);
                if (!warning && StaffSections.reentry(score, staff, end)) {
                    entryWidth = Math.max(entryWidth, Signatures.entry(bars, end).width() * factor);
                    continue;
                }
                Signatures s = warning ? preview(bars, end) : opening(bars, end, false);
                before = Math.max(before, s.clefWidth() * factor);
                keys = Math.max(keys, s.keyWidth() * factor);
                time = Math.max(time, s.meterWidth() * factor);
            }
            if (before + keys + time + entryWidth == 0) return EMPTY;
            boolean extra = warning && keys > 0 && !score.form().rules().containsKey(end);
            return new Boundary(before + (extra ? Barlines.DOUBLE_SPACE : 0), keys, time, extra, entryWidth);
        }

        // Only the clef is staff-local. A double rule still occupies every staff.
        double clefSpace() { return before - (doubleRule ? Barlines.DOUBLE_SPACE : 0); }

        boolean warnsClef(List<Bar> bars, int end) {
            return clefSpace() > 0 && preview(bars, end).clef();
        }

        // The meter already includes both side bearings. A terminal warning
        // needs no extra space for a following attack.
        private double warningInset() { return keys > 0 ? .8 : 0; }

        double after() {
            if (time > 0) return warningInset() + keys + time;
            return keys > 0 ? warningInset() + keys + GAP : 0;
        }

        double width() { return this == EMPTY ? 0 : before + keys + time + GAP + entry; }

        void reentry(List<Ink> ink, List<Bar> bars, int bar, double left, double top, double factor) {
            Signatures.entry(bars, bar).draw(ink, (left + before + keys + time + GAP) / factor, top);
        }

        void warning(List<Ink> ink, List<Bar> bars, int end, double right, double top, double factor) {
            if (this != EMPTY) draw(ink, preview(bars, end), right, right + before + warningInset(), top, factor);
        }

        void interior(List<Ink> ink, List<Bar> bars, int bar, double left, double closing, double top, double factor) {
            draw(ink, opening(bars, bar, false), left - closing, left + before + GAP, top, factor);
        }

        private void draw(List<Ink> ink, Signatures s, double clef, double key, double top, double factor) {
            s.drawClef(ink, clef / factor, top);
            s.drawKey(ink, key / factor, top);
            s.drawMeter(ink, (key + keys) / factor, top);
        }
    }

    private boolean clef() { return system || previous == null || !current.clef().equals(previous.clef()); }
    private boolean meter() { return previous == null || !current.meter().equals(previous.meter()); }
    private boolean key() { return !tab && !current.clef().percussion() && (system || previous == null || current.fifths() != previous.fifths()); }

    private int cancellations() {
        if (previous == null || !key()) return 0;
        int old = previous.fifths(), next = current.fifths();
        return old * next <= 0 ? Math.abs(old) : Math.max(0, Math.abs(old) - Math.abs(next));
    }

    private double clefWidth() { return clef() ? system ? 4.5 : 3.1 : 0; }

    double width() {
        if (!clef() && !meter() && !key()) return 0;
        return clefWidth() + keyWidth() + meterWidth() + GAP;
    }

    private static final double CLEF_TO_METER_INSET = .55;

    // A full opening meter already includes a right bearing. A later
    // change of meter keeps the wider gap to distinguish the new pulse.
    double openingSpace() {
        if (!system) return 0;
        if (meter()) {
            if (previous != null) return 0;
            if (meterWidth() > 4) return -.8;
            return -.25 - meterInset();
        }
        if (keyWidth() == 0) return 0;
        double overhang = current.fifths() > 0 ? Accidental.advance(0xe262) - Accidental.advance(0xe260) : 0;
        return GAP + overhang;
    }

    // An unaccompanied clef has more blank space on its right than a
    // key or meter. Protect the printed signs on every staff.
    double openingInset() {
        return meter() || keyWidth() > 0 ? .8 : 1.1;
    }

    private double keyWidth() { return key() ? KEY_SLOT * (cancellations() + Math.abs(current.fifths())) : 0; }
    private double meterWidth() {
        if (!meter()) return 0;
        Meter value = current.meter();
        if (value.symbol() == MeterSymbol.COMMON || value.symbol() == MeterSymbol.CUT) return 1.4 + advance("4");
        String upper = numerator(value);
        if (value.symbol() == MeterSymbol.SINGLE_NUMBER) return 1.4 + advance(upper);
        if (value.symbol() == MeterSymbol.NOTE || value.symbol() == MeterSymbol.DOTTED_NOTE)
            return 1.4 + Math.max(advance(noteNumerator(value)), 1.8);
        if (value.parts().isEmpty())
            return 1.4 + fractionWidth(upper, denominator(value), value.separator());
        double width = 1.4 + (value.parts().size() - 1) * (advance('+') + .6);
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

    void draw(List<Ink> ink, double left, double top) {
        drawClef(ink, left, top);
        double x = left + clefWidth();
        drawKey(ink, x, top);
        drawMeter(ink, x + keyWidth(), top);
    }

    private void drawClef(List<Ink> ink, double left, double top) {
        Clef c = current.clef();
        if (clef()) {
            double y = tab ? top + height / 2 : top + 5 - c.line();
            ink.add(new Glyph(c.glyph(), left + (system ? .8 : .35), y, system ? 1 : .75));
        }
    }

    private void drawKey(List<Ink> ink, double x, double top) {
        Clef c = current.clef();
        if (key()) {
            // Use the spare bearing after a full clef, leaving inline changes
            // and warnings aligned with their barline columns.
            if (system) x -= .16;
            int cancel = cancellations();
            if (cancel > 0) {
                int old = previous.fifths();
                for (int i = Math.abs(old) - cancel; i < Math.abs(old); i++) {
                    ink.add(new Glyph(0xe261, x, top + keyHeight(c, old, i), 1));
                    x += KEY_SLOT;
                }
            }
            boolean sharp = current.fifths() > 0;
            int code = sharp ? 0xe262 : 0xe260;
            double step = Accidental.advance(code) + (sharp ? .1 : .2);
            for (int i = 0; i < Math.abs(current.fifths()); i++) {
                ink.add(new Glyph(code, x, top + keyHeight(c, current.fifths(), i), 1));
                x += step;
            }
        }
    }

    private double meterInset() {
        return system && previous == null && keyWidth() == 0 ? CLEF_TO_METER_INSET : 0;
    }

    private void drawMeter(List<Ink> ink, double x, double top) {
        if (!meter()) return;
        x -= meterInset();
        double middle = top + height / 2;
        Meter value = current.meter();
        if (value.symbol() == MeterSymbol.COMMON || value.symbol() == MeterSymbol.CUT) {
            ink.add(new Glyph(value.symbol() == MeterSymbol.COMMON ? 0xe08a : 0xe08b, x + .6, middle, 1));
            return;
        }
        x += .6;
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
        return numerator(value.beats() / 3, value.groups().stream().map(n -> n / 3).toList());
    }

    private static void drawNoteMeter(List<Ink> ink, double x, double middle, Meter value) {
        boolean dotted = value.symbol() == MeterSymbol.DOTTED_NOTE;
        int unit = dotted ? value.unit() / 2 : value.unit();
        int glyph = unit == 1 ? 0xeca2 : 0xeca4 + 2 * (Integer.numberOfTrailingZeros(unit) - 1);
        double size = .52;
        double width = (unit == 1 ? 1.84 : 1.36) * size;
        double dot = dotted ? .6 : 0;
        String upper = noteNumerator(value);
        double center = x + Math.max(advance(upper), 1.8) / 2;
        number(ink, upper, center, middle - 1);
        double left = center - (width + dot) / 2;
        double y = middle + (unit == 1 ? 1 : .75);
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

    private static double keyHeight(Clef clef, int fifths, int i) {
        int nominal = (fifths > 0 ? SHARPS : FLATS)[i];
        int shift = Math.floorMod(30 - clef.bottomStep() + 3, 7) - 3;
        int step = nominal + shift;
        if (step > 9) step -= 7;
        if (step < 0) step += 7;
        return 4 - step * .5;
    }

    // Rounded Bravura advances in staff spaces keep adjacent digits clear.
    private static double advance(char c) {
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

package org.scoreengraver;

import java.util.List;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Scene.*;

/** A staff header or a compact change before the corresponding note column. */
record Signatures(Signature previous, Signature current, boolean system, double height, boolean tab) {
    static final double GAP = .5;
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

    private static Signatures preview(List<Bar> bars, int end) {
        Bar next = bars.get(end);
        Signature old = bars.get(end - 1).closing(), now = next.opening();
        Courtesy show = next.courtesy();
        Signature visible = new Signature(show.clef() ? now.clef() : old.clef(),
                show.key() ? now.fifths() : old.fifths(), show.meter() ? now.meter() : old.meter());
        return new Signatures(old, visible, false, next.height(), next.tab());
    }

    /** Shared columns on either side of a barline, including end-of-system warnings. */
    record Boundary(double before, double keys, double time, boolean doubleRule) {
        static final Boundary EMPTY = new Boundary(0, 0, 0, false);

        static Boundary at(Score score, int end, boolean warning) {
            if (end == 0 || end == score.staves().get(0).size()) return EMPTY;
            double before = 0, keys = 0, time = 0;
            for (var bars : score.staves()) {
                Signatures s = warning ? preview(bars, end) : opening(bars, end, false);
                before = Math.max(before, s.clefWidth());
                keys = Math.max(keys, s.keyWidth());
                time = Math.max(time, s.meterWidth());
            }
            if (before + keys + time == 0) return EMPTY;
            boolean extra = warning && keys > 0 && !score.form().rules().containsKey(end);
            return new Boundary(before + (extra ? Barlines.DOUBLE_SPACE : 0), keys, time, extra);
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

        double width() { return this == EMPTY ? 0 : before + keys + time + GAP; }

        void warning(List<Ink> ink, List<Bar> bars, int end, double right, double top) {
            if (this != EMPTY) draw(ink, preview(bars, end), right, right + before + warningInset(), top);
        }

        void interior(List<Ink> ink, List<Bar> bars, int bar, double left, double closing, double top) {
            draw(ink, opening(bars, bar, false), left - closing, left + before + GAP, top);
        }

        private void draw(List<Ink> ink, Signatures s, double clef, double key, double top) {
            s.drawClef(ink, clef, top);
            s.drawKey(ink, key, top);
            s.drawMeter(ink, key + keys, top);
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

    private double keyWidth() { return key() ? 1.1 * (cancellations() + Math.abs(current.fifths())) : 0; }
    private double meterWidth() {
        if (!meter()) return 0;
        if (current.meter().symbol() != MeterSymbol.NUMERIC) return 1.4 + advance('4');
        Meter value = current.meter();
        if (value.parts().isEmpty())
            return 1.4 + fractionWidth(numerator(value.beats(), value.groups()), value.unit());
        double width = 1.4 + (value.parts().size() - 1) * (advance('+') + .6);
        for (MeterPart part : value.parts()) width += fractionWidth(numerator(0, part.groups()), part.unit());
        return width;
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
            int cancel = cancellations();
            if (cancel > 0) {
                int old = previous.fifths();
                for (int i = Math.abs(old) - cancel; i < Math.abs(old); i++) {
                    ink.add(new Glyph(0xe261, x, top + keyHeight(c, old, i), 1));
                    x += 1.1;
                }
            }
            for (int i = 0; i < Math.abs(current.fifths()); i++) {
                ink.add(new Glyph(current.fifths() > 0 ? 0xe262 : 0xe260, x,
                        top + keyHeight(c, current.fifths(), i), 1));
                x += 1.1;
            }
        }
    }

    private void drawMeter(List<Ink> ink, double x, double top) {
        if (!meter()) return;
        double middle = top + height / 2;
        Meter value = current.meter();
        if (value.symbol() != MeterSymbol.NUMERIC) {
            ink.add(new Glyph(value.symbol() == MeterSymbol.COMMON ? 0xe08a : 0xe08b, x + .6, middle, 1));
            return;
        }
        x += .6;
        if (value.parts().isEmpty()) {
            fraction(ink, numerator(value.beats(), value.groups()), value.unit(), x, middle);
            return;
        }
        for (int i = 0; i < value.parts().size(); i++) {
            if (i > 0) {
                ink.add(new Glyph(0xe08d, x + .3, middle, 1));
                x += advance('+') + .6;
            }
            MeterPart part = value.parts().get(i);
            String upper = numerator(0, part.groups());
            fraction(ink, upper, part.unit(), x, middle);
            x += fractionWidth(upper, part.unit());
        }
    }

    private static double fractionWidth(String upper, int unit) {
        return Math.max(advance(upper), advance(Integer.toString(unit)));
    }

    private static void fraction(List<Ink> ink, String upper, int unit, double x, double middle) {
        String lower = Integer.toString(unit);
        double center = x + fractionWidth(upper, unit) / 2;
        number(ink, upper, center, middle - 1);
        number(ink, lower, center, middle + 1);
    }

    private static double keyHeight(Clef clef, int fifths, int i) {
        int nominal = (fifths > 0 ? SHARPS : FLATS)[i];
        int shift = Math.floorMod(30 - clef.bottomStep() + 3, 7) - 3;
        int step = nominal + shift;
        if (step > 9) step -= 7;
        if (step < 0) step += 7;
        return 4 - step * .5;
    }

    private static double advance(char c) { return c == '+' ? 1.25 : 1.65; }

    private static double advance(String label) {
        double width = 0;
        for (int i = 0; i < label.length(); i++) width += advance(label.charAt(i));
        return width;
    }

    private static void number(List<Ink> ink, String label, double center, double y) {
        double x = center - advance(label) / 2;
        for (int i = 0; i < label.length(); i++) {
            char c = label.charAt(i);
            ink.add(new Glyph(c == '+' ? 0xe08d : 0xe080 + c - '0', x, y, 1));
            x += advance(c);
        }
    }
}

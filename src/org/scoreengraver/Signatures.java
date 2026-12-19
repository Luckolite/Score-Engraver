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

    /** Align the warning clef before the barline and the key and meter after it across staves. */
    record Trailer(double before, double keys, double time, boolean doubleRule) {
        private static final Trailer EMPTY = new Trailer(0, 0, 0, false);

        static Trailer at(Score score, int end) {
            if (end == score.staves().get(0).size()) return EMPTY;
            double before = 0, keys = 0, time = 0;
            for (var bars : score.staves()) {
                Signatures s = preview(bars, end);
                before = Math.max(before, s.clefWidth());
                keys = Math.max(keys, s.keyWidth());
                time = Math.max(time, s.meterWidth());
            }
            boolean extra = keys > 0 && !score.form().rules().containsKey(end);
            return new Trailer(before + (extra ? Barlines.DOUBLE_SPACE : 0), keys, time, extra);
        }

        double after() { return keys + time == 0 ? 0 : .8 + keys + time + GAP; }

        void draw(List<Ink> ink, List<Bar> bars, int end, double right, double top) {
            if (before + keys + time == 0) return;
            Signatures s = preview(bars, end);
            s.drawClef(ink, right, top);
            double x = right + before + .8;
            s.drawKey(ink, x, top);
            s.drawMeter(ink, x + keys, top);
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
    private double meterWidth() { return meter() ? 1.4 + 1.65 * digits() : 0; }

    private int digits() {
        return Integer.toString(Math.max(current.meter().unit(), current.meter().beats())).length();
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
        if (meter()) {
            double center = x + .6 + .825 * (digits() - 1);
            number(ink, current.meter().beats(), center, top + height / 2 - 1);
            number(ink, current.meter().unit(), center, top + height / 2 + 1);
        }
    }

    private static double keyHeight(Clef clef, int fifths, int i) {
        int nominal = (fifths > 0 ? SHARPS : FLATS)[i];
        int shift = Math.floorMod(30 - clef.bottomStep() + 3, 7) - 3;
        int step = nominal + shift;
        if (step > 9) step -= 7;
        if (step < 0) step += 7;
        return 4 - step * .5;
    }

    private static void number(List<Ink> ink, int number, double x, double y) {
        String digits = Integer.toString(number);
        for (int i = 0; i < digits.length(); i++)
            ink.add(new Glyph(0xe080 + digits.charAt(i) - '0', x + 1.65 * (i - (digits.length() - 1) * .5), y, 1));
    }
}

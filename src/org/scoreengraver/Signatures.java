package org.scoreengraver;

import java.util.List;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Scene.*;

/** A staff header or a compact change before the corresponding note column. */
record Signatures(Signature previous, Signature current, boolean system, double height, boolean tab) {
    private static final int[] SHARPS = {8, 5, 9, 6, 3, 7, 4};
    private static final int[] FLATS = {4, 7, 3, 6, 2, 5, 1};

    static Signatures opening(List<Bar> bars, int index, boolean system) {
        Bar b = bars.get(index);
        return new Signatures(index == 0 ? null : bars.get(index - 1).closing(),
                b.opening(), system, b.height(), b.tab());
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
        double symbols = key() ? 1.1 * (cancellations() + Math.abs(current.fifths())) : 0;
        return clefWidth() + symbols + (meter() ? 1.4 + 1.65 * digits() : 0) + .5;
    }

    private int digits() {
        return Integer.toString(Math.max(current.meter().unit(), current.meter().beats())).length();
    }

    void draw(List<Ink> ink, double left, double top) {
        Clef c = current.clef();
        if (clef()) {
            double y = tab ? top + height / 2 : top + 5 - c.line();
            ink.add(new Glyph(c.glyph(), left + (system ? .8 : .35), y, system ? 1 : .75));
        }
        double x = left + clefWidth();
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

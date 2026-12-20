package org.scoreengraver;

import java.util.List;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.TabStyle.Minim;

/** Dots and half-note strokes on tablature. Shorter notes continue to the beam planner. */
final class TabRhythm {
    private TabRhythm() {}

    static boolean draw(List<Ink> ink, TabStyle tab, Score.Event note, int sign, double x,
                        double top, double bottom, double base, double high) {
        boolean half = note.value() == 2;
        if (half && !tab.stemsThrough() && tab.minim() == Minim.SHORT) base -= sign * 1.5;
        if (note.printedDots() > 0) {
            if (tab.minim() == Minim.STANDARD) {
                dots(ink, note, x + .65, base - sign * 1.4, Chord.DOT_ADVANCE);
            } else if (tab.stemsThrough()) {
                int length = note.style().head() == Notehead.CROSS ? 1 : tab.label(note.style().fret().number()).length();
                dots(ink, note, x + 1.03 + .7 * (length - 1),
                        high - (tab.onLines() ? tab.distance() / 2 : 0), .75);
            } else if (!half || tab.minim() == Minim.SHORT) {
                dots(ink, note, x + .75, base - sign * .6, .65);
            }
        }
        if (!half) return false;
        if (tab.minim() == Minim.NONE) return true;
        double length;
        if (tab.minim() == Minim.STANDARD) length = 1.75;
        else if (tab.minim() == Minim.SHORT && !tab.stemsThrough()) length = 1.5;
        else length = tab.reach(base, sign, sign > 0 ? top : bottom);
        double end = base - sign * length;
        ink.add(Line.stem(x, base, end, Chord.STEM_WIDTH, note));
        if (tab.minim() == Minim.SLASHED) {
            double center = end + sign * 1.5;
            if (tab.stemsThrough()) {
                double step = tab.distance() / 2;
                center = top + Math.rint((center - top) / step) * step;
            }
            for (int i = 0; i < 2; i++) {
                double y = center - .2 + i * .8;
                ink.add(new Beam(x - .6, y, x + .6, y - .8, .4, Stroke.TAB_HALF));
            }
        }
        return true;
    }

    private static void dots(List<Ink> ink, Score.Event note, double x, double y, double step) {
        for (int i = 0; i < note.printedDots(); i++)
            ink.add(new Glyph(0xe1e7, x + i * step, y, 1, note.style().colors().dot(i)));
    }
}

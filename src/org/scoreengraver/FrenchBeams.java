package org.scoreengraver;

import java.util.List;
import static org.scoreengraver.Scene.*;
import org.scoreengraver.Notation.Stem;

/** Interior French-style stems stop at the deepest uninterrupted strip on their side. */
final class FrenchBeams {
    private FrenchBeams() {}

    static double tip(List<Ink> ink, int first, int end, Stem stem, double original) {
        double x = stem.axis(), half = stem.width() / 2 + 1e-7;
        int side = stem.direction();
        double tip = original;
        for (int i = first; i < end; i++) {
            if (!(ink.get(i) instanceof Beam strip)
                    || Math.min(strip.x(), strip.endX()) >= x - half
                    || Math.max(strip.x(), strip.endX()) <= x + half) continue;
            double middle = strip.yAt(x) + strip.thickness() / 2;
            tip = side > 0 ? Math.max(tip, middle) : Math.min(tip, middle);
        }
        return tip;
    }
}

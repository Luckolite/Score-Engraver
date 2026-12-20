package org.scoreengraver;

import java.util.List;
import org.scoreengraver.Notation.Stem;

/** Fit the authored MusicXML stem ends to one shaft or beam in its staff coordinate system. */
final class StemTips {
    private StemTips() {}
    record Fit(double baseline, double slope) {}

    static Fit authored(List<Stem> group, double staffTop, double start, double automaticSlope, double inset, int direction) {
        Fit fit = preferred(group, staffTop, start, automaticSlope, inset);
        if (fit == null) return null;
        double baseline = fit.baseline(), slope = fit.slope();
        // A saved endpoint can become unreachable after the notes are moved.
        // Keep every shaft attached and on its written side of the chord.
        for (Stem stem : group) {
            if (stem.rest()) continue;
            double limit = stem.edge(direction) - direction * .5 * stem.size();
            double y = baseline + slope * (stem.axis() - start) + inset;
            if (direction * (limit - y) < 0) baseline += limit - y;
        }
        return new Fit(baseline, slope);
    }

    static Fit preferred(List<Stem> group, double staffTop, double start,
                         double automaticSlope, double inset) {
        double sumX = 0, sumY = 0, sumXX = 0, sumXY = 0;
        int count = 0;
        for (Stem stem : group) {
            if (stem.rest()) continue;
            Double tip = stem.authoredTip();
            if (tip == null) continue;
            double x = stem.axis() - start, y = staffTop + tip;
            sumX += x;
            sumY += y;
            sumXX += x * x;
            sumXY += x * y;
            count++;
        }
        if (count == 0) return null;
        double variance = count * sumXX - sumX * sumX;
        double slope = count > 1 && variance > 1e-6
                ? (count * sumXY - sumX * sumY) / variance : automaticSlope;
        return new Fit((sumY - slope * sumX) / count - inset, slope);
    }
}

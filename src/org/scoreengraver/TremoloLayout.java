package org.scoreengraver;

import java.util.List;
import static org.scoreengraver.Notation.Stem;
import static org.scoreengraver.Scene.*;

/** Reuse filled beam polygons so strokes participate in skyline, curve and tuplet clearance. */
final class TremoloLayout {
    private TremoloLayout() {}

    static boolean alternating(List<Stem> group) {
        var mark = group.get(0).note().style().tremolo();
        return group.size() == 2 && mark != null && mark.paired();
    }

    // Alternating strokes stay nearly level even across large leaps.
    static double slope(Stem first, Stem last, double slope) {
        if (last.x() == first.x()) return 0;
        double limit = .25 / Math.abs(last.x() - first.x());
        return Math.max(-limit, Math.min(limit, slope));
    }

    static double halfDepth(Stem first) {
        return (.25 + .4 * (first.note().style().tremolo().strokes() - 1)) * first.size();
    }

    static void betweenStaves(List<Ink> ink, List<Stem> group, double center, double slope) {
        Stem first = group.get(0);
        double half = halfDepth(first);
        pair(ink, first, group.get(1), center - first.direction() * half, slope);
        for (Stem stem : group) {
            if (!stem.note().stemmedValue()) continue;
            double x = stem.axis();
            double tip = center + slope * (x - first.axis()) - stem.direction() * half;
            ink.add(Line.stem(x, stem.base(), tip, stem.width(), stem.note()));
        }
    }

    private static double inset(Stem stem, boolean beamed) {
        int levels = Notation.levels(stem);
        if (levels <= 0) return .12;
        return beamed ? .78 * levels : 2.55 + .78 * (levels - 1);
    }

    static double minimum(Stem stem, boolean beamed, boolean pair) {
        var mark = stem.note().style().tremolo();
        if (mark == null || mark.kind() == Tremolo.Kind.STOP) return 0;
        double depth = (mark.strokes() - 1) * .8;
        return depth + (pair ? 1.85 : 2.15 + inset(stem, beamed));
    }

    static void single(List<Ink> ink, Stem stem, double tip, boolean beamed) {
        var mark = stem.note().style().tremolo();
        if (mark == null || mark.paired() || mark.kind() == Tremolo.Kind.STOP) return;
        int sign = stem.direction();
        double size = stem.size();
        double x = !stem.note().stemmedValue() ? stem.x() : stem.axis();
        double head = stem.edge(sign);
        double free = sign * (head - tip) - inset(stem, beamed) * size;
        double middle = head - sign * (free + .95 * size) / 2;
        singleAt(ink, mark, x, middle, size);
    }

    private static boolean singleMark(Tremolo mark) {
        return mark != null && !mark.paired() && mark.kind() != Tremolo.Kind.STOP;
    }

    private static double tabHalfHeight(Tremolo mark) {
        return mark.kind() == Tremolo.Kind.BUZZ ? .56 : .5 + .4 * (mark.strokes() - 1);
    }

    private static double tabFlagClearance(Score.Event note, boolean beamed) {
        int levels = Math.max(0, Integer.numberOfTrailingZeros(note.value()) - 2);
        return levels == 0 ? 0 : beamed ? .75 * levels : 1 + .5 * (levels - 1);
    }

    static double tabMinimum(Score.Event note, boolean beamed) {
        Tremolo mark = note.style().tremolo();
        return singleMark(mark) ? 2 * tabHalfHeight(mark) + .5 + tabFlagClearance(note, beamed) : 0;
    }

    // TAB tremolos have strokes at the stem tip, or below the fret when the
    // duration is represented without a stem. Retain the original rhythm.
    static void tabSingle(List<Ink> ink, Score.Event note, double x, double fretY,
                          double tip, int sign, boolean stemmed, boolean beamed, double size) {
        Tremolo mark = note.style().tremolo();
        if (!singleMark(mark)) return;
        double half = tabHalfHeight(mark), gap = mark.kind() == Tremolo.Kind.BUZZ ? .44 : .25;
        double middle = stemmed ? tip + sign * (half + gap + tabFlagClearance(note, beamed)) * size
                : fretY - sign * (mark.kind() == Tremolo.Kind.BUZZ ? 1.37 : 1 + half) * size;
        singleAt(ink, mark, x, middle, size);
    }

    private static void singleAt(List<Ink> ink, Tremolo mark, double x, double middle, double size) {
        if (mark.kind() == Tremolo.Kind.BUZZ) {
            ink.add(new Glyph(0xe22a, x, middle, size));
            return;
        }
        for (int i = 0; i < mark.strokes(); i++) {
            double y = middle + (i - (mark.strokes() - 1) * .5) * .8 * size;
            ink.add(new Beam(x - .60 * size, y, x + .60 * size, y - .5 * size, .5 * size, Stroke.TREMOLO));
        }
    }

    static void tabPair(List<Ink> ink, Tremolo mark, double start, double y, double end, double endY, int sign) {
        if (end <= start) return;
        pairAt(ink, mark, start, end, start, y, (endY - y) / (end - start), sign, 1, .75);
    }

    static void pair(List<Ink> ink, Stem first, Stem last, double baseline, double slope) {
        int sign = first.direction();
        double size = first.size();
        boolean whole = !first.note().stemmedValue();
        double a = whole ? first.x() : first.axis();
        double b = whole ? last.x() : last.axis();
        pairAt(ink, first.note().style().tremolo(), a, b, first.axis(), baseline, slope, sign, size, .8);
    }

    private static void pairAt(List<Ink> ink, Tremolo mark, double start, double end, double origin,
                               double baseline, double slope, int sign, double size, double spacing) {
        if (end <= start) return;
        double inset = Math.min((end - start) * .2, .6 * size);
        double left = start + inset, right = end - inset;
        for (int i = 0; i < mark.strokes(); i++) {
            double y = baseline + sign * i * spacing * size;
            ink.add(new Beam(left, y + slope * (left - origin), right,
                    y + slope * (right - origin), sign * .5 * size, Stroke.ALTERNATING));
        }
    }
}

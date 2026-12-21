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
        double span = Math.abs(last.x() - first.x());
        var mark = first.note().style().tremolo();
        if (mark.appearance().nativeGeometry() && first.note().stemmedValue() && last.note().stemmedValue())
            span = Math.abs(last.axis() - first.axis()) + (first.width() + last.width()) / 2;
        if (span == 0) return 0;
        double limit = .25 / span;
        return Math.max(-limit, Math.min(limit, slope));
    }

    private record PairInk(double thickness, double gap, boolean connected) {
        double depth(int strokes) { return thickness + gap * (strokes - 1); }
    }

    private static PairInk pairInk(Score.Event note, boolean connectable, boolean tab) {
        var mark = note.style().tremolo();
        var shape = note.style().beamShape();
        var appearance = mark.appearance();
        if (!appearance.nativeGeometry()) return new PairInk(shape.dimensions().width(), tab ? .75 : .8, false);
        boolean connected = connectable && !tab && appearance.pairMode() != TremoloAppearance.PairMode.DETACHED;
        double gap = shape.dimensions().gap();
        if (connected && appearance.pairMode() == TremoloAppearance.PairMode.CONNECTED_COMPACT) gap -= .07;
        return new PairInk(shape.dimensions().width(), Math.max(.05, gap), connected);
    }

    static double halfDepth(Stem first) {
        var note = first.note();
        var mark = note.style().tremolo();
        return pairInk(note, note.stemmedValue(), false).depth(mark.strokes()) * first.size() * mark.scale() / 2;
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
            StemAttachment.draw(ink, stem, tip, true);
        }
    }

    private static double inset(Stem stem, boolean beamed) {
        int levels = Notation.levels(stem);
        if (levels <= 0) return .12;
        var shape = stem.note().style().beamShape();
        return beamed ? shape.depth(levels, 1) + .28 : 2.55 + .78 * (levels - 1);
    }

    static double minimum(Stem stem, boolean beamed, boolean pair) {
        var mark = stem.note().style().tremolo();
        if (mark == null || mark.kind() == Tremolo.Kind.STOP) return 0;
        var appearance = mark.appearance();
        double depth;
        if (mark.kind() == Tremolo.Kind.BUZZ)
            depth = mark.symbol().height() * mark.scale() - Tremolo.Unmeasured.BUZZ.height();
        else if (pair) depth = pairInk(stem.note(), stem.note().stemmedValue(), false).depth(mark.strokes()) * mark.scale() - .5;
        else if (appearance.nativeGeometry())
            depth = ((mark.strokes() - 1) * appearance.distance() + 2 * appearance.thickness()) * mark.scale() - 1;
        else depth = ((mark.strokes() - 1) * .8 + .5) * mark.scale() - .5;
        return Math.max(0, depth) + (pair ? 1.85 : 2.15 + inset(stem, beamed))
                + Math.abs(mark.offset().y()) / stem.size();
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
        return (mark.kind() == Tremolo.Kind.BUZZ ? mark.symbol().height() / 2 + .096
                : mark.appearance().thickness() + mark.appearance().distance() * (mark.strokes() - 1) / 2) * mark.scale();
    }

    private static double tabFlagClearance(Score.Event note, boolean beamed) {
        int levels = Math.max(0, Integer.numberOfTrailingZeros(note.value()) - 2);
        return levels == 0 ? 0 : beamed ? note.style().beamShape().depth(levels, 1) + .25
                : 1 + .5 * (levels - 1);
    }

    static double tabMinimum(Score.Event note, boolean beamed) {
        Tremolo mark = note.style().tremolo();
        return singleMark(mark) ? 2 * tabHalfHeight(mark) + .5 + tabFlagClearance(note, beamed)
                + Math.abs(mark.offset().y()) : 0;
    }

    // TAB tremolos have strokes at the stem tip, or below the fret when the
    // duration is represented without a stem. Retain the original rhythm.
    static void tabSingle(List<Ink> ink, Score.Event note, double x, double fretY,
                          double tip, int sign, boolean stemmed, boolean beamed, double size) {
        Tremolo mark = note.style().tremolo();
        if (!singleMark(mark)) return;
        double half = tabHalfHeight(mark), gap = mark.kind() == Tremolo.Kind.BUZZ ? .44 : .25;
        double middle = stemmed ? tip + sign * (half + gap + tabFlagClearance(note, beamed)) * size
                : fretY - sign * (mark.kind() == Tremolo.Kind.BUZZ ? 1.37 + Math.max(0, half - .56) : 1 + half) * size;
        singleAt(ink, mark, x, middle, size);
    }

    private static void singleAt(List<Ink> ink, Tremolo mark, double x, double middle, double size) {
        x += mark.offset().x();
        middle += mark.offset().y();
        size *= mark.scale();
        if (mark.kind() == Tremolo.Kind.BUZZ) {
            var symbol = mark.symbol();
            if (symbol != Tremolo.Unmeasured.BUZZ) {
                x -= (symbol.left + symbol.right) * size / 2;
                middle += (symbol.ascent - symbol.descent) * size / 2;
            }
            ink.add(new Glyph(symbol.code, x, middle, size, false, size, mark.argb()));
            return;
        }
        var appearance = mark.appearance();
        double half = appearance.width() * size / 2;
        double thickness = appearance.thickness() * size;
        for (int i = 0; i < mark.strokes(); i++) {
            double y = middle + (i - (mark.strokes() - 1) * .5) * appearance.distance() * size;
            ink.add(new Beam(x - half, y, x + half, y - thickness, thickness, Stroke.TREMOLO, mark.argb()));
        }
    }

    static void tabPair(List<Ink> ink, Score.Event first, Score.Event last, TabStyle tab,
                        double start, double y, double end, double endY, int sign) {
        tabPair(ink, first, last, tab, start, y, end, endY, sign, 1, 1);
    }

    static void tabPair(List<Ink> ink, Score.Event first, Score.Event last, TabStyle tab,
                        double start, double y, double end, double endY, int sign, double firstSize, double lastSize) {
        if (end <= start) return;
        var mark = first.style().tremolo();
        PairInk metrics = pairInk(first, false, true);
        double slope = (endY - y) / (end - start);
        double size = Math.max(firstSize, lastSize);
        if (!mark.appearance().nativeGeometry()) {
            double leftPad = Math.min((end - start) * .2, .6 * firstSize);
            double rightPad = Math.min((end - start) * .2, .6 * lastSize);
            pairAt(ink, mark, start + leftPad, end - rightPad, start, y, slope, sign, size, metrics);
            return;
        }
        boolean aStem = tabStemmed(tab, first), bStem = tabStemmed(tab, last);
        double a = aStem ? start : start + sign * fretRadius(tab, first) * firstSize;
        double b = bStem ? end : end + sign * fretRadius(tab, last) * lastSize;
        double leftPad = (aStem ? 1 - Chord.stemWidth(first) / 2 : 1) * firstSize;
        double rightPad = (bStem ? 1 - Chord.stemWidth(last) / 2 : 1) * lastSize;
        nativePair(ink, mark, a, b, start, y, slope, sign, size, metrics, leftPad, rightPad);
    }

    private static boolean tabStemmed(TabStyle tab, Score.Event note) {
        return !tab.stemless() && !note.style().placement().stemless() && note.value() > 1
                && (note.value() != 2 || tab.minim() != TabStyle.Minim.NONE);
    }

    private static double fretRadius(TabStyle tab, Score.Event note) {
        if (note.style().fret() == null) return 0;
        var fret = new TabNumber(0, 0, note.style().fret().number(), false, tab,
                note.style().head() == Notehead.CROSS, note.headScale());
        return fret.halfWidth() - tab.font().padding();
    }

    static void pair(List<Ink> ink, Stem first, Stem last, double baseline, double slope) {
        int sign = first.direction();
        double size = first.size();
        boolean aStem = first.note().stemmedValue(), bStem = last.note().stemmedValue();
        var mark = first.note().style().tremolo();
        PairInk metrics = pairInk(first.note(), aStem && bStem, false);
        if (!mark.appearance().nativeGeometry()) {
            double a = aStem ? first.axis() : first.x();
            double b = aStem ? last.axis() : last.x();
            double pad = Math.min((b - a) * .2, .6 * size);
            pairAt(ink, mark, a + pad, b - pad, first.axis(), baseline, slope, sign, size, metrics);
            return;
        }
        double a = aStem ? first.axis() : first.x() + first.direction() * first.baseNote().printedHeadRadius() * first.baseSize();
        double b = bStem ? last.axis() : last.x() + last.direction() * last.baseNote().printedHeadRadius() * last.baseSize();
        double leftPad = metrics.connected() ? -first.width() / 2 : size - (aStem ? first.width() / 2 : 0);
        double rightPad = metrics.connected() ? -last.width() / 2 : size - (bStem ? last.width() / 2 : 0);
        nativePair(ink, mark, a, b, first.axis(), baseline, slope, sign, size, metrics, leftPad, rightPad);
    }

    private static void nativePair(List<Ink> ink, Tremolo mark, double start, double end, double origin,
                                   double baseline, double slope, int sign, double size, PairInk metrics,
                                   double leftPad, double rightPad) {
        if (end <= start) return;
        double padding = leftPad + rightPad;
        if (padding > 0 && end - start - padding < .5 * size) {
            double fit = Math.max(0, (end - start - .5 * size) / padding);
            leftPad *= fit;
            rightPad *= fit;
        }
        pairAt(ink, mark, start + leftPad, end - rightPad, origin, baseline, slope, sign, size, metrics);
    }

    private static void pairAt(List<Ink> ink, Tremolo mark, double left, double right, double origin,
                               double baseline, double slope, int sign, double size, PairInk metrics) {
        if (right <= left) return;
        double scale = size * mark.scale();
        double thickness = metrics.thickness * scale;
        if (mark.appearance().nativeGeometry()) thickness *= Math.sqrt(1 + slope * slope);
        for (int i = 0; i < mark.strokes(); i++) {
            double y = baseline + sign * i * metrics.gap * scale + mark.offset().y();
            ink.add(new Beam(left + mark.offset().x(), y + slope * (left - origin), right + mark.offset().x(),
                    y + slope * (right - origin), sign * thickness, Stroke.ALTERNATING, mark.argb()));
        }
    }
}

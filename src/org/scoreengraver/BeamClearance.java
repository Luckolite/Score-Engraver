package org.scoreengraver;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import static org.scoreengraver.Scene.*;

/** Move a stack of beam strips together when its inner edge crowds a sign. */
record BeamClearance(double x, double endX, double top, double bottom, boolean twoSided, double slope) {
    private BeamClearance(double x, double endX, double top, double bottom, boolean twoSided) {
        this(x, endX, top, bottom, twoSided, 0);
    }

    static BeamClearance beam(Beam beam) {
        double left = Math.min(beam.x(), beam.endX()), right = Math.max(beam.x(), beam.endX());
        double y = beam.yAt(left);
        return new BeamClearance(left, right, y + Math.min(0, beam.thickness()) - .12,
                y + Math.max(0, beam.thickness()) + .12, true,
                right == left ? 0 : (beam.yAt(right) - y) / (right - left));
    }

    double topAt(double at) { return top + slope * (at - x); }
    double bottomAt(double at) { return bottom + slope * (at - x); }

    static List<BeamClearance> collect(List<Ink> ink, int first) {
        return collect(ink, first, false);
    }

    static List<BeamClearance> collect(List<Ink> ink, int first, boolean polyphonic) {
        // Inline signatures are emitted immediately before this measure's heads.
        while (first > 0 && ink.get(first - 1) instanceof Glyph) first--;
        List<BeamClearance> signs = List.of();
        for (int i = first; i < ink.size(); i++) {
            if (!(ink.get(i) instanceof Glyph g)) continue;
            BeamClearance box = bounds(g, polyphonic);
            if (box == null) continue;
            if (signs.isEmpty()) signs = new ArrayList<>();
            signs.add(box);
        }
        return signs;
    }

    static BeamClearance bounds(Glyph g, boolean polyphonic) {
        double width = g.noteAccidental() ? Accidental.advance(g.code()) * g.scale() : g.clefWidth();
        double gap = .14 * g.scale();
        if (width > 0) return new BeamClearance(g.x(), g.x() + width,
                g.y() - g.reach(-1) - gap, g.y() + g.reach(1) + gap, polyphonic);
        if (!polyphonic) return null;
        double above, below;
        if (Notehead.radius(g.code()) > 0) {
            width = 2 * Notehead.protrusionRadius(g.code()) * g.scale();
            above = Notehead.verticalReach(g.code(), -1) * g.verticalScale();
            below = Notehead.verticalReach(g.code(), 1) * g.verticalScale();
        } else if (g.rest()) {
            width = DotStyle.restWidth(g.code()) * g.scale();
            above = g.code() == 0xe4e3 ? .036 * g.scale() : g.code() == 0xe4e4 ? .568 * g.scale() : g.reach(-1);
            below = g.code() == 0xe4e3 ? .54 * g.scale() : g.code() == 0xe4e4 ? .008 * g.scale() : g.reach(1);
        } else if (g.flag()) {
            width = VoiceClearance.flagRight(g) - g.x();
            above = g.reach(-1);
            below = g.reach(1);
        } else if (Articulations.symbol(g.code()) != null) {
            var mark = Articulations.symbol(g.code());
            width = mark.width() * g.scale();
            double bearing = .08 * g.scale();
            return new BeamClearance(g.x() - bearing, g.x() + width + bearing,
                    g.y() - mark.ascent() * g.verticalScale() - gap,
                    g.y() + mark.descent() * g.verticalScale() + gap, true);
        } else if (g.code() == 0xe1e7) {
            width = .4 * g.scale();
            above = below = .2 * g.scale();
        } else return null;
        return new BeamClearance(g.x(), g.x() + width, g.y() - above - gap, g.y() + below + gap, true);
    }

    private record Interval(double first, double last) {}

    static double fitWithin(List<Ink> ink, List<BeamClearance> obstacles, int strips, double minimum, double maximum) {
        var forbidden = intervals(ink, obstacles, strips, 1, true);
        double dy = choose(0, minimum, maximum, forbidden);
        if (dy != 0) move(ink, strips, dy);
        return dy;
    }

    BeamClearance moved(double dy) {
        return new BeamClearance(x, endX, top + dy, bottom + dy, twoSided, slope);
    }

    static boolean clear(List<Ink> ink, List<BeamClearance> obstacles) {
        var intervals = intervals(ink, obstacles, 0, 1, true);
        return intervals == null || intervals.stream().noneMatch(i -> i.first < -.00001 && i.last > .00001);
    }

    private static List<Interval> intervals(List<Ink> ink, List<BeamClearance> signs, int strips, int sign, boolean all) {
        List<Interval> forbidden = null;
        for (var box : signs) {
            if (!all && !box.twoSided()) continue;
            for (int j = strips; j < ink.size(); j++) {
                Beam beam = (Beam) ink.get(j);
                double left = Math.max(box.x, Math.min(beam.x(), beam.endX()));
                double right = Math.min(box.endX, Math.max(beam.x(), beam.endX()));
                if (left >= right) continue;
                double firstY = sign * beam.yAt(left), lastY = sign * beam.yAt(right);
                double near = Math.min(0, sign * beam.thickness()), far = Math.max(0, sign * beam.thickness());
                double firstTop = sign > 0 ? box.topAt(left) : -box.bottomAt(left);
                double lastTop = sign > 0 ? box.topAt(right) : -box.bottomAt(right);
                double firstBottom = sign > 0 ? box.bottomAt(left) : -box.topAt(left);
                double lastBottom = sign > 0 ? box.bottomAt(right) : -box.topAt(right);
                double low = Math.min(firstTop - firstY - far, lastTop - lastY - far);
                double high = Math.max(firstBottom - firstY - near, lastBottom - lastY - near);
                if (forbidden == null) forbidden = new ArrayList<>();
                forbidden.add(new Interval(low, high));
            }
        }
        return forbidden;
    }

    private static double choose(double target, double minimum, double maximum, List<Interval> forbidden) {
        if (forbidden != null) {
            forbidden.sort(Comparator.comparingDouble(Interval::first));
            for (int i = 0; i < forbidden.size(); i++) {
                Interval interval = forbidden.get(i);
                double start = interval.first, end = interval.last;
                while (i + 1 < forbidden.size() && forbidden.get(i + 1).first <= end)
                    end = Math.max(end, forbidden.get(++i).last);
                if (target <= start || target >= end) continue;
                boolean canMoveUp = start >= minimum;
                boolean canMoveDown = end <= maximum;
                if (canMoveUp && (!canMoveDown || target - start <= end - target)) target = start;
                else if (canMoveDown) target = end;
                break;
            }
        }
        return target;
    }

    static double fit(List<Ink> ink, List<BeamClearance> signs, int strips, int sign) {
        return fit(ink, signs, strips, sign, 0);
    }

    static double fit(List<Ink> ink, List<BeamClearance> signs, int strips, int sign, double inward) {
        double lift = 0;
        for (var box : signs) {
            if (box.twoSided()) continue;
            for (int j = strips; j < ink.size(); j++) {
                Beam b = (Beam) ink.get(j);
                double left = Math.max(box.x, Math.min(b.x(), b.endX()));
                double right = Math.min(box.endX, Math.max(b.x(), b.endX()));
                if (left >= right) continue;
                double inner = Math.max(sign * b.yAt(left), sign * b.yAt(right)) + sign * b.thickness();
                // Ignore signs belonging to a voice beyond the far side of the beam.
                if (inner <= sign * (box.top + box.bottom) / 2)
                    lift = Math.max(lift, inner - (sign > 0 ? box.top : -box.bottom));
            }
        }
        double target = -lift;
        if (lift > 0) inward = target;
        var forbidden = intervals(ink, signs, strips, sign, false);
        target = choose(target, Double.NEGATIVE_INFINITY, inward, forbidden);
        if (target == 0) return 0;
        double dy = sign * target;
        move(ink, strips, dy);
        return dy;
    }

    private static void move(List<Ink> ink, int strips, double dy) {
        for (int j = strips; j < ink.size(); j++) {
            Beam b = (Beam) ink.get(j);
            ink.set(j, new Beam(b.x(), b.y() + dy, b.endX(), b.endY() + dy, b.thickness(), b.stroke(), b.argb()));
        }
    }
}

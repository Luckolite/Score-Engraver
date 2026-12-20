package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import org.scoreengraver.BeamShape.Fan;
import org.scoreengraver.Notation.Stem;

/** Secondary beam separation changes at a continuation stem without an abrupt jump in the strip. */
record FeatheredBeam(List<Knot> knots) {
    record Knot(double x, double gap) {}

    static FeatheredBeam between(List<Stem> stems, double left, double right) {
        BeamShape first = stems.get(0).note().style().beamShape();
        Fan current = first.fan();
        double endGap = first.right();
        List<Knot> knots = null;
        for (int i = 1; i < stems.size(); i++) {
            Stem stem = stems.get(i);
            Fan next = stem.note().style().beamShape().fan();
            if (next == null || next == current) continue;
            double at = stem.axis();
            if (at <= left || at >= right) continue;
            if (knots == null) {
                knots = new ArrayList<>();
                knots.add(new Knot(left, first.left()));
            }
            if (at <= knots.get(knots.size() - 1).x()) continue;
            knots.add(new Knot(at, endGap));
            current = next;
            endGap = switch (next) {
                case ACCEL, NONE -> 1;
                case RIT -> 0;
            };
        }
        if (knots == null) return null;
        knots.add(new Knot(right, endGap));
        return new FeatheredBeam(List.copyOf(knots));
    }

    double growthAt(double x) {
        Knot previous = knots.get(0);
        if (x <= previous.x()) return previous.gap();
        for (int i = 1; i < knots.size(); i++) {
            Knot next = knots.get(i);
            if (x <= next.x())
                return previous.gap() + (next.gap() - previous.gap()) * (x - previous.x()) / (next.x() - previous.x());
            previous = next;
        }
        return previous.gap();
    }
}

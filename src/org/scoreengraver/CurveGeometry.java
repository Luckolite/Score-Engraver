package org.scoreengraver;

import java.util.List;
import static org.scoreengraver.Scene.*;

/** Shared centreline and tapered-outline geometry for slurs and ties. */
final class CurveGeometry {
    private CurveGeometry() {}

    record Spread(double x, double y) {}
    record Range(double top, double bottom) {}

    static Spread spread(Curve curve) {
        double x = 0, y = curve.thickness() / 2;
        if (curve.kind() == Score.CurveKind.SLUR) {
            double span = curve.endX() - curve.x(), rise = curve.endY() - curve.y();
            double factor = y / StrictMath.hypot(span, rise);
            x = Math.copySign(Math.min(Math.min(curve.arm(), curve.rightArm()) * .75, Math.abs(rise * factor)), rise);
            y = span * factor;
        }
        return new Spread(x, y);
    }

    static boolean overlaps(List<Ink> obstacles, Curve curve) {
        if (!curve.stroke().solid()) return false;
        var spread = spread(curve);
        for (Ink item : obstacles) {
            if (!(item instanceof Curve prior) || !prior.stroke().solid()) continue;
            double first = Math.max(curve.x(), prior.x());
            double last = Math.min(curve.endX(), prior.endX());
            if (last <= first) continue;
            if (Math.abs(curve.x() - prior.x()) < .01 && Math.abs(curve.y() - prior.y()) < .15) first += .35;
            if (Math.abs(curve.endX() - prior.endX()) < .01 && Math.abs(curve.endY() - prior.endY()) < .15) last -= .35;
            if (last <= first) continue;
            var priorSpread = spread(prior);
            int steps = Math.max(2, (int) Math.ceil((last - first) / .1));
            for (int i = 0; i <= steps; i++) {
                double x = first + (last - first) * i / steps;
                Range a = range(curve, spread, x), b = range(prior, priorSpread, x);
                if (a.top < b.bottom && b.top < a.bottom) return true;
            }
        }
        return false;
    }

    static Range verticalRange(Curve curve, double left, double right) {
        double radius = curve.strokeWidth() / 2;
        if (right < curve.x() - radius || left > curve.endX() + radius) return null;
        left = Math.max(curve.x(), Math.min(curve.endX(), left));
        right = Math.max(curve.x(), Math.min(curve.endX(), right));
        if (left > right) return null;
        var spread = spread(curve);
        double top = Double.POSITIVE_INFINITY, bottom = Double.NEGATIVE_INFINITY;
        int steps = Math.max(1, (int) Math.ceil((right - left) / .1));
        for (int i = 0; i <= steps; i++) {
            var range = range(curve, spread, left + (right - left) * i / steps);
            top = Math.min(top, range.top);
            bottom = Math.max(bottom, range.bottom);
        }
        return new Range(top, bottom);
    }

    private static Range range(Curve curve, Spread spread, double x) {
        double upper = edge(curve, spread, x, 1), lower = edge(curve, spread, x, -1);
        // The vertical extension of a circular stroke is always available,
        // even for a strongly sloped boundary.
        double radius = curve.strokeWidth() / 2;
        return new Range(Math.min(upper, lower) - radius, Math.max(upper, lower) + radius);
    }

    private static double edge(Curve curve, Spread spread, double x, int side) {
        double left = curve.x() + curve.arm() + side * spread.x;
        double right = curve.endX() - curve.rightArm() + side * spread.x;
        double low = 0, high = 1;
        for (int i = 0; i < 18; i++) {
            double t = (low + high) / 2;
            if (Curve.cubic(curve.x(), left, right, curve.endX(), t) < x) low = t;
            else high = t;
        }
        return Curve.cubic(curve.y(), curve.leftY() - side * spread.y,
                curve.rightY() - side * spread.y, curve.endY(), (low + high) / 2);
    }

}

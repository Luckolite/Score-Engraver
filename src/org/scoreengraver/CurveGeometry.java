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
        return overlaps(obstacles, curve, 0);
    }

    static boolean overlaps(List<Ink> obstacles, Curve curve, double clearance) {
        if (curve == null || !curve.stroke().solid()) return false;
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
            int steps = Math.max(2, (int) Math.ceil((last - first) / (clearance > 0 ? .05 : .1)));
            for (int i = 0; i <= steps; i++) {
                double x = first + (last - first) * i / steps;
                Range a = range(curve, spread, x), b = range(prior, priorSpread, x);
                if (a.top - clearance < b.bottom && b.top - clearance < a.bottom) return true;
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

    static boolean intersectsRhythm(Curve curve, Ink item) {
        if (item instanceof Glyph glyph && Notehead.radius(glyph.code()) > 0) {
            double radius = Notehead.radius(glyph.code()) * glyph.scale();
            for (int i = -4; i <= 4; i++) {
                double u = i * .2, x = glyph.x() + radius * (1 + u);
                if (x < curve.x() || x > curve.endX()) continue;
                double dy = (curve.yAtX(x) - glyph.y()) / (.48 * glyph.scale());
                if (u * u + dy * dy < 1) return true;
            }
            return false;
        }
        if (item instanceof Line stem && stem.stem()) {
            if (stem.x() <= curve.x() || stem.x() >= curve.endX()) return false;
            double y = curve.yAtX(stem.x());
            return y > Math.min(stem.y(), stem.endY()) && y < Math.max(stem.y(), stem.endY());
        }
        if (item instanceof Beam beam) {
            double left = Math.max(curve.x(), Math.min(beam.x(), beam.endX()));
            double right = Math.min(curve.endX(), Math.max(beam.x(), beam.endX()));
            if (left >= right) return false;
            for (double x = left; x <= right; x += .1) {
                double y = curve.yAtX(x), edge = beam.yAt(x);
                if (y >= Math.min(edge, edge + beam.thickness()) && y <= Math.max(edge, edge + beam.thickness())) return true;
            }
        }
        return false;
    }

    static boolean rhythmicContact(Curve curve, Ink item) {
        return intersectsRhythm(curve, item) || intersectsRhythmOutline(curve, item);
    }

    /** Test the tapered slur outline against the written shaft, strip, or measured head. */
    static boolean intersectsRhythmOutline(Curve curve, Ink item) {
        double margin = curve.thickness() + curve.strokeWidth();
        double top = Math.min(Math.min(curve.y(), curve.endY()), Math.min(curve.leftY(), curve.rightY())) - margin;
        double bottom = Math.max(Math.max(curve.y(), curve.endY()), Math.max(curve.leftY(), curve.rightY())) + margin;
        if (item instanceof Line stem && stem.stem()) {
            double low = Math.min(stem.y(), stem.endY()), high = Math.max(stem.y(), stem.endY());
            if (high < top || low > bottom) return false;
            double half = stem.thickness() / 2;
            return intersects(verticalRange(curve, stem.x() - half, stem.x() + half), low, high);
        }
        if (item instanceof Beam beam) {
            if (beam.bottom() < top || beam.top() > bottom) return false;
            double left = Math.max(curve.x(), Math.min(beam.x(), beam.endX()));
            double right = Math.min(curve.endX(), Math.max(beam.x(), beam.endX()));
            if (left >= right) return false;
            int steps = Math.max(1, (int) Math.ceil((right - left) / .075));
            var spread = spread(curve);
            var previous = range(curve, spread, left);
            double previousY = beam.yAt(left);
            for (int i = 1; i <= steps; i++) {
                double x = left + (right - left) * i / steps;
                double y = beam.yAt(x);
                var current = range(curve, spread, x);
                double slope = Math.max(Math.abs(current.top - previous.top), Math.abs(current.bottom - previous.bottom))
                        * steps / (right - left);
                // The normal stroke radius projects to a larger vertical
                // section along a steep edge than along a horizontal edge.
                double pad = .015 + curve.strokeWidth() / 2 * (Math.hypot(1, slope) - 1);
                double beamTop = Math.min(y, previousY) + Math.min(0, beam.thickness()) - pad;
                double beamBottom = Math.max(y, previousY) + Math.max(0, beam.thickness()) + pad;
                if (Math.min(previous.top, current.top) < beamBottom
                        && Math.max(previous.bottom, current.bottom) > beamTop) return true;
                previous = current;
                previousY = y;
            }
        }
        if (item instanceof Glyph head && Notehead.radius(head.code()) > 0) {
            double low = head.y() - Notehead.verticalReach(head.code(), -1) * head.verticalScale();
            double high = head.y() + Notehead.verticalReach(head.code(), 1) * head.verticalScale();
            if (high < top || low > bottom) return false;
            double radius = Notehead.protrusionRadius(head.code()) * head.scale();
            double center = head.x() + Notehead.radius(head.code()) * head.scale();
            if (center + radius < curve.x() || center - radius > curve.endX()) return false;
            var profile = HeadContour.measured(head.code());
            double step = 2 * radius / HeadContour.BANDS;
            for (int i = 0; i < HeadContour.BANDS; i++) {
                double from = center - radius + i * step, to = from + step;
                double bandTop, bandBottom;
                if (profile != null) {
                    bandTop = head.y() - profile.ink(-1, i) * head.verticalScale();
                    bandBottom = head.y() + profile.ink(1, i) * head.verticalScale();
                } else {
                    double u = Math.max(0, Math.max((from - center) / radius, (center - to) / radius));
                    double fraction = Math.sqrt(Math.max(0, 1 - u * u));
                    bandTop = head.y() - (head.y() - low) * fraction;
                    bandBottom = head.y() + (high - head.y()) * fraction;
                }
                if (intersects(verticalRange(curve, from, to), bandTop, bandBottom)) return true;
            }
        }
        return false;
    }

    private static boolean intersects(Range range, double top, double bottom) {
        return range != null && range.top() < bottom && range.bottom() > top;
    }
}

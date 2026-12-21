package org.scoreengraver;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import static org.scoreengraver.Scene.*;

/** Refit automatic local phrases that meet a beam placed after their staff row. */
final class CrossLocalSlurs {
    private record Request(int staff, double factor, Curves.SystemLine line, Anchor from, Anchor to,
                           int direction, Curve original) {}
    static final class Recorder {
        private final CrossLocalSlurs owner;
        private final int staff;
        private final double factor;
        private Curves.SystemLine snapshot;

        Recorder(CrossLocalSlurs owner, int staff, double factor) {
            this.owner = owner;
            this.staff = staff;
            this.factor = factor;
        }

        void add(Curves.SystemLine line, Anchor from, Anchor to, int direction, Curve curve) {
            if (snapshot == null) snapshot = new Curves.SystemLine(line.left(), line.right(), line.top(), line.height(),
                    line.spacing(), new ArrayList<>(line.notes()), new ArrayList<>(line.obstacles()), line.tieLeft());
            owner.requests.add(new Request(staff, factor, snapshot, from, to, direction, curve));
        }
    }
    private final Map<Integer, Integer> rows = new HashMap<>();
    private final List<Request> requests = new ArrayList<>();

    void startRow(int staff, int index) { rows.put(staff, index); }
    Recorder recorder(int staff, double factor) { return new Recorder(this, staff, factor); }

    void reset() {
        requests.clear();
        rows.clear();
    }

    CrossMarks.Extent place(List<Ink> ink, int crossStart, double[] tops) {
        double top = Double.POSITIVE_INFINITY, bottom = Double.NEGATIVE_INFINITY;
        if (requests.isEmpty()) {
            reset();
            return CrossMarks.Extent.EMPTY;
        }
        var cross = ScaledObstacles.collect(ink.subList(crossStart, ink.size()));
        int systemStart = rows.values().stream().mapToInt(Integer::intValue).min().orElse(crossStart);
        var system = ScaledObstacles.collect(ink.subList(systemStart, crossStart));
        for (Request request : requests) {
            var original = request.original;
            double f = request.factor, dy = tops[request.staff] - request.line.top() * f;
            var inverse = new Scaled(0, -dy / f, 1 / f, List.of());
            boolean intersectsCross = false;
            for (Ink item : cross) {
                if (!(item instanceof Line l && l.stem()) && !(item instanceof Beam)) continue;
                Ink local = ScaledObstacles.place(item, inverse);
                if (overlap(original, local)) {
                    intersectsCross = true;
                    break;
                }
            }
            if (!intersectsCross) continue;
            // Keep every local obstacle and the actual shafts in this phrase's corridor.
            var obstacles = new ArrayList<>(request.line.obstacles());
            obstacles.removeIf(Curve.class::isInstance);
            for (Ink item : cross) {
                if (!(item instanceof Line l && l.stem()) && !(item instanceof Beam)) continue;
                Ink local = ScaledObstacles.place(item, inverse);
                if (within(local, request.line, original)) obstacles.add(local);
            }
            var originalLine = request.line;
            List<Ink> surrounding = new ArrayList<>();
            for (Ink item : system) {
                if (!(item instanceof Glyph glyph) || Notehead.radius(glyph.code()) <= 0) continue;
                Glyph local = (Glyph) ScaledObstacles.place(glyph, inverse);
                if (local.x() < original.endX() && local.x() + 2 * Notehead.radius(local.code()) * local.scale() > original.x())
                    surrounding.add(local);
            }
            // A preceding phrase may already have been refitted. Use the
            // current curves rather than the saved staff-row snapshot.
            List<Ink> currentCurves = new ArrayList<>();
            for (Ink item : ScaledObstacles.collect(ink.subList(systemStart, crossStart))) {
                if (!(item instanceof Curve actual)) continue;
                Curve local = (Curve) ScaledObstacles.place(actual, inverse);
                if (same(local, original) || local.x() >= original.endX() || local.endX() <= original.x()) continue;
                currentCurves.add(local);
                double near = Math.min(originalLine.top(), Math.min(original.y(), original.endY())) - 5;
                double far = Math.max(originalLine.top() + originalLine.height(), Math.max(original.y(), original.endY())) + 5;
                if (Math.max(local.y(), local.endY()) >= near && Math.min(local.y(), local.endY()) <= far)
                    obstacles.add(local);
            }
            var line = new Curves.SystemLine(originalLine.left(), originalLine.right(), originalLine.top(),
                    originalLine.height(), originalLine.spacing(), originalLine.notes(), obstacles, originalLine.tieLeft());
            Curve best = null;
            double cost = Double.POSITIVE_INFINITY;
            for (int direction : new int[]{request.direction, -request.direction}) {
                Curve candidate = SlurFit.fit(line, request.from, request.to, direction, false, false, false);
                if (candidate != null) {
                    var offenders = new ArrayList<Ink>();
                    for (Ink item : surrounding) if (overlap(candidate, item)) offenders.add(item);
                    if (!offenders.isEmpty()) {
                        var adjusted = new ArrayList<>(obstacles);
                        adjusted.addAll(offenders);
                        var retry = new Curves.SystemLine(line.left(), line.right(), line.top(), line.height(), line.spacing(),
                                line.notes(), adjusted, line.tieLeft());
                        candidate = SlurFit.fit(retry, request.from, request.to, direction, false, false, false);
                    }
                }
                if (candidate == null) continue;
                final Curve proposed = candidate;
                if (obstacles.stream().anyMatch(item -> overlap(proposed, item))
                        || surrounding.stream().anyMatch(item -> overlap(proposed, item))
                        || CurveGeometry.overlaps(currentCurves, candidate)) continue;
                double score = Math.abs(candidate.y() - request.from.y()) + Math.abs(candidate.endY() - request.to.y())
                        + .5 * (Math.abs(candidate.leftLift()) + Math.abs(candidate.rightLift()));
                if (score < cost) {
                    best = candidate;
                    cost = score;
                }
            }
            if (best == null) continue;
            best = new Curve(best.kind(), best.x(), best.y(), best.endX(), best.endY(), best.leftLift(), best.rightLift(),
                    original.thickness(), original.stroke(), best.explicitArm(), best.explicitRightArm(), original.strokeWidth(), original.argb());
            int begin = rows.getOrDefault(request.staff, crossStart), end = rows.getOrDefault(request.staff + 1, crossStart);
            var transform = new Scaled(0, dy, f, List.of());
            var expected = (Curve) ScaledObstacles.place(original, transform);
            var placed = (Curve) ScaledObstacles.place(best, transform);
            if (!replace(ink, begin, end, expected, best, dy, f)) continue;
            var range = CurveGeometry.verticalRange(placed, placed.x(), placed.endX());
            top = Math.min(top, range.top());
            bottom = Math.max(bottom, range.bottom());
        }
        reset();
        return new CrossMarks.Extent(top, bottom);
    }

    private static boolean replace(List<Ink> ink, int begin, int end, Curve expected, Curve replacement, double dy, double f) {
        for (int i = begin; i < end; i++) {
            Ink op = ink.get(i);
            if (op instanceof Curve c && same(c, expected)) {
                ink.set(i, StaffShift.shift(replacement, 0, dy));
                return true;
            }
            if (op instanceof Scaled row) {
                for (int j = 0; j < row.parts().size(); j++) {
                    if (!(row.parts().get(j) instanceof Curve c) || !same((Curve) ScaledObstacles.place(c, row), expected)) continue;
                    var parts = new ArrayList<>(row.parts());
                    parts.set(j, StaffShift.shift(replacement, -row.x() / f, (dy - row.y()) / f));
                    ink.set(i, new Scaled(row.x(), row.y(), row.factor(), parts));
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean same(Curve a, Curve b) {
        return Math.abs(a.x() - b.x()) < 1e-6 && Math.abs(a.y() - b.y()) < 1e-6
                && Math.abs(a.endX() - b.endX()) < 1e-6 && Math.abs(a.endY() - b.endY()) < 1e-6
                && Math.abs(a.leftLift() - b.leftLift()) < 1e-6 && Math.abs(a.rightLift() - b.rightLift()) < 1e-6;
    }

    private static boolean within(Ink item, Curves.SystemLine line, Curve curve) {
        double top = Math.min(line.top(), Math.min(curve.y(), curve.endY())) - 5;
        double bottom = Math.max(line.top() + line.height(), Math.max(curve.y(), curve.endY())) + 5;
        if (item instanceof Line stem)
            return stem.x() > curve.x() && stem.x() < curve.endX() && Math.max(stem.y(), stem.endY()) > top
                    && Math.min(stem.y(), stem.endY()) < bottom;
        if (item instanceof Beam beam)
            return Math.min(beam.x(), beam.endX()) < curve.endX() && Math.max(beam.x(), beam.endX()) > curve.x()
                    && beam.bottom() > top && beam.top() < bottom;
        return false;
    }

    static boolean overlap(Curve curve, Ink item) {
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
}

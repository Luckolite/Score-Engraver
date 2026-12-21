package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import static org.scoreengraver.Scene.*;

/** Route a cross-staff phrase through the actual staff corridor while retaining both attachments. */
final class CrossSlurFit {
    private CrossSlurFit() {}

    private static final double[] TIP_GAPS = {.75, 1.25, 2, 3.25};
    private static final double[] INSETS = {.12, .4, .7};
    private static final double[] LIFTS = {.55, 1, 1.5, 2, 2.75, 3.75, 5};
    private static final double[] TIP_MOVES = {0, -.2, .2, -.5, .5, -1, 1, -1.75, 1.75};
    private static final double[] ARCH_MOVES = {0, .2, .45, .9, -.2, -.45};
    private static final double[] BEAM_OUTSETS = {.2, .55, .95};
    private static final double[] BEAM_GAPS = {.75, 1.5, 2.5};
    private static final double[][] BEAM_ARMS = {{.26, .08}, {.08, .26}, {.25, .12}, {.12, .25}};
    private static final double[][] BEAM_SHOULDERS = {{1.5, 5}, {2, 7}, {3, 7}, {3, 8.5}, {4, 8.5},
            {5, 1.5}, {7, 2}, {7, 3}, {8.5, 3}, {8.5, 4}, {4, 4}};

    private record Rhythm(Ink ink, double left, double right, double top, double bottom) {
        boolean meets(double x, double endX, double y, double endY) {
            return left <= endX && right >= x && top <= endY && bottom >= y;
        }
    }

    private static final class Corridor {
        final List<Rhythm> rhythm = new ArrayList<>();
        final List<Ink> curves = new ArrayList<>();
        final List<BeamClearance> marks = new ArrayList<>();

        Corridor(Curves.SystemLine line, double first, double last) {
            for (Ink item : line.obstacles()) {
                if (item instanceof Curve curve) {
                    if (curve.x() < last && curve.endX() > first) curves.add(curve);
                } else if (item instanceof Glyph glyph && Notehead.radius(glyph.code()) > 0) {
                    if (glyph.x() < last && glyph.x() + 2 * Notehead.radius(glyph.code()) * glyph.scale() > first) {
                        var box = BeamClearance.bounds(glyph, true);
                        rhythm.add(new Rhythm(glyph, box.x(), box.endX(), box.top(), box.bottom()));
                    }
                } else if (item instanceof Line stem && stem.stem() && stem.x() > first && stem.x() < last) {
                    double half = stem.thickness() / 2;
                    rhythm.add(new Rhythm(stem, stem.x() - half, stem.x() + half,
                            Math.min(stem.y(), stem.endY()), Math.max(stem.y(), stem.endY())));
                } else if (item instanceof Beam beam && Math.min(beam.x(), beam.endX()) < last
                        && Math.max(beam.x(), beam.endX()) > first) {
                    rhythm.add(new Rhythm(beam, Math.min(beam.x(), beam.endX()), Math.max(beam.x(), beam.endX()),
                            beam.top(), beam.bottom()));
                } else if (item instanceof Glyph glyph && (glyph.accidental() || glyph.flag()
                        || Articulations.symbol(glyph.code()) != null)) {
                    var box = BeamClearance.bounds(glyph, true);
                    if (box != null && box.x() < last && box.endX() > first) marks.add(box);
                }
            }
        }

        boolean clear(Curve curve) {
            // Both sides of the tapered outline lie inside the expanded
            // control-polygon hull. Most rhythmic symbols need no sampling.
            double pad = 2 * curve.thickness() + 2 * curve.strokeWidth() + .1;
            double x = curve.x() - pad, endX = curve.endX() + pad;
            double top = Math.min(Math.min(curve.y(), curve.endY()), Math.min(curve.leftY(), curve.rightY())) - pad;
            double bottom = Math.max(Math.max(curve.y(), curve.endY()), Math.max(curve.leftY(), curve.rightY())) + pad;
            for (Rhythm item : rhythm)
                if (item.meets(x, endX, top, bottom) && CurveGeometry.intersectsRhythm(curve, item.ink)) return false;
            for (var box : marks) {
                if (box.endX() < x || box.x() > endX || box.top() > bottom || box.bottom() < top) continue;
                var range = CurveGeometry.verticalRange(curve, box.x(), box.endX());
                if (range != null && range.top() < box.bottom() && range.bottom() > box.top()) return false;
            }
            for (Rhythm item : rhythm)
                if (item.meets(x, endX, top, bottom) && CurveGeometry.intersectsRhythmOutline(curve, item.ink)) return false;
            return !CurveGeometry.overlaps(curves, curve);
        }
    }

    private static final class Search {
        final Corridor corridor;
        Curve best;
        double cost;

        Search(Corridor corridor, Curve best, double cost) {
            this.corridor = corridor;
            this.best = best;
            this.cost = cost;
        }

        void consider(Curve candidate, double baseCost) {
            if (baseCost >= cost) return;
            double score = baseCost + anglePenalty(candidate);
            if (score >= cost || !corridor.clear(candidate)) return;
            best = candidate;
            cost = score;
        }
    }

    static Curve fit(Curves.SystemLine line, Anchor from, Anchor to, Curve original) {
        if (from == null || to == null || original == null) return original;
        double originalDistance = Math.abs(original.y() - from.y()) + Math.abs(original.endY() - to.y());
        int preferred = original.leftLift() < 0 ? -1 : 1;
        double first = from.headX(), last = to.headX();
        if (last <= first + 1) return original;
        var corridor = new Corridor(line, Math.min(first - 2 * from.staffScale(), original.x()),
                Math.max(last + 2 * to.staffScale(), original.endX()));
        boolean oldClear = corridor.clear(original);
        if (oldClear && originalDistance < 3.5) return original;
        double originalCost = oldClear ? originalDistance + .5 * (Math.abs(original.leftLift()) + Math.abs(original.rightLift()))
                + anglePenalty(original) : Double.POSITIVE_INFINITY;
        var search = new Search(corridor, oldClear ? original : null, originalCost);
        route(line, from, to, original, preferred, search);
        if (from.staff() != to.staff() && (search.best == null
                || Math.abs(search.best.y() - from.y()) + Math.abs(search.best.endY() - to.y()) > 6))
            aroundBeam(line, from, to, original, preferred, search);
        if (search.best == null) adjustExisting(from, to, original, preferred, search);
        return search.best == null ? original : search.best;
    }

    /** A beam spanning the two notes divides the corridor; the phrase can wrap past one beam end. */
    private static void aroundBeam(Curves.SystemLine line, Anchor from, Anchor to, Curve original, int preferred, Search search) {
        double first = from.headX(), last = to.headX(), leftEdge = first, rightEdge = last;
        double upper = Math.min(from.y(), to.y()), lower = Math.max(from.y(), to.y());
        boolean barrier = false;
        for (Rhythm item : search.corridor.rhythm) {
            if (!(item.ink instanceof Beam beam)) continue;
            double left = Math.min(beam.x(), beam.endX()), right = Math.max(beam.x(), beam.endX());
            if (left > first + .35 || right < last - .35) continue;
            double y = beam.yAt((first + last) / 2);
            if (y <= upper || y >= lower) continue;
            barrier = true;
            leftEdge = Math.min(leftEdge, left);
            rightEdge = Math.max(rightEdge, right);
        }
        if (!barrier) return;
        int[] sides = {preferred, -preferred};
        for (int wrap : new int[]{-1, 1}) for (double outset : BEAM_OUTSETS) {
            double x = wrap < 0 ? leftEdge - outset * from.staffScale() : first + .12 * from.staffScale();
            double endX = wrap > 0 ? rightEdge + outset * to.staffScale() : last - .12 * to.staffScale();
            if (first - x > 2 * from.staffScale() || endX - last > 2 * to.staffScale()) continue;
            for (int startSide : sides) for (int endSide : sides) {
                double startBase = attachment(line, from, startSide), endBase = attachment(line, to, endSide);
                for (double startGap : BEAM_GAPS) for (double endGap : BEAM_GAPS) {
                    double y = startBase + startSide * startGap * from.staffScale();
                    double endY = endBase + endSide * endGap * to.staffScale();
                    double cost = Math.abs(y - from.y()) + Math.abs(endY - to.y())
                            + .35 * (Math.abs(x - first) + Math.abs(endX - last));
                    if (cost + .5 >= search.cost) continue;
                    beamArches(search, original, x, y, endX, endY, sides, preferred, cost);
                }
            }
        }
    }

    private static void beamArches(Search search, Curve original, double x, double y, double endX, double endY,
                                    int[] sides, int preferred, double tipCost) {
        double span = endX - x, natural = Math.min(3, .34 + .37 * Math.sqrt(span));
        for (double[] ratio : BEAM_ARMS) {
            double arm = ratio[0] * span, rightArm = ratio[1] * span;
            for (double[] pair : BEAM_SHOULDERS) {
                double left = pair[0], right = pair[1];
                if (left > .65 * span || right > .65 * span || left * (span - rightArm) < arm * right
                        || right * (span - arm) < rightArm * left) continue;
                for (int side : sides) {
                    double cost = tipCost + .35 * (left + right) + .2 * Math.abs(left + right - 2 * natural)
                            + (side == preferred ? 0 : .3);
                    if (cost >= search.cost) continue;
                    search.consider(new Curve(original.kind(), x, y, endX, endY, left * side, right * side,
                            original.thickness(), original.stroke(), arm, rightArm, original.strokeWidth()), cost);
                }
            }
        }
    }

    private static void route(Curves.SystemLine line, Anchor from, Anchor to, Curve original, int preferred, Search search) {
        int[] sides = {preferred, -preferred};
        for (int startSide : sides) for (int endSide : sides) {
            double startBase = attachment(line, from, startSide), endBase = attachment(line, to, endSide);
            for (double startGap : TIP_GAPS) for (double endGap : TIP_GAPS) {
                double y = startBase + startSide * startGap * from.staffScale();
                double z = endBase + endSide * endGap * to.staffScale();
                double tipCost = Math.abs(y - from.y()) + Math.abs(z - to.y());
                if (tipCost + .5 >= search.cost) continue;
                for (double horizontal : INSETS) {
                    double x = from.headX() + horizontal * from.staffScale(), endX = to.headX() - horizontal * to.staffScale();
                    if (endX <= x + .5) continue;
                    searchArches(search, original, x, y, endX, z, preferred, sides, tipCost, horizontal);
                }
            }
        }
    }

    private static void searchArches(Search search, Curve original, double x, double y, double endX, double endY,
                                     int preferred, int[] sides, double tipCost, double horizontal) {
        double span = endX - x, natural = Math.min(3, .34 + .37 * Math.sqrt(span));
        double arm = Curve.slurArmRatio(span);
        double ratio = arm / (1 - arm);
        for (int side : sides) for (double left : LIFTS) for (double right : LIFTS) {
            if (left > span * .65 || right > span * .65 || left < right * ratio || right < left * ratio) continue;
            double cost = tipCost + .35 * (left + right) + .2 * Math.abs(left + right - 2 * natural)
                    + (side == preferred ? 0 : .3) + .35 * horizontal;
            if (cost >= search.cost) continue;
            search.consider(new Curve(original.kind(), x, y, endX, endY, left * side, right * side,
                    original.thickness()), cost);
        }
    }

    // A dense corridor can require a more remote route. Reconsider the
    // settled arch and its two tips if no direct attachment is reachable.
    private static void adjustExisting(Anchor from, Anchor to, Curve original, int preferred, Search search) {
        for (double left : TIP_MOVES) for (double right : TIP_MOVES) for (double rise : ARCH_MOVES) {
            if (Math.abs(original.leftLift()) + rise <= 0 || Math.abs(original.rightLift()) + rise <= 0) continue;
            double y = original.y() + left, z = original.endY() + right;
            double cost = Math.abs(y - from.y()) + Math.abs(z - to.y())
                    + .35 * (Math.abs(original.leftLift()) + Math.abs(original.rightLift()) + 2 * rise);
            search.consider(new Curve(original.kind(), original.x(), y, original.endX(), z,
                    original.leftLift() + preferred * rise, original.rightLift() + preferred * rise,
                    original.thickness()), cost);
        }
    }

    private static double anglePenalty(Curve curve) {
        double span = curve.endX() - curve.x();
        if (span < 4) return 0;
        double slope = Math.atan2(curve.endY() - curve.y(), span);
        double first = Math.atan2(curve.leftY() - curve.y(), curve.arm());
        double last = Math.atan2(curve.endY() - curve.rightY(), curve.rightArm());
        double mean = Math.toDegrees(Math.abs(first - slope) + Math.abs(last - slope)) / 2;
        return .12 * Math.max(0, mean - 43);
    }

    private static double attachment(Curves.SystemLine line, Anchor tip, int side) {
        double edge = tip.y();
        for (Anchor other : line.notes())
            if (other.staff() == tip.staff() && Math.abs(other.x() - tip.x()) < .001)
                edge = side < 0 ? Math.min(edge, other.y()) : Math.max(edge, other.y());
        return edge;
    }

}

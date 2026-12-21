package org.scoreengraver;

import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Score.CurveKind;
import org.scoreengraver.Curves.SystemLine;

/** Fit the two shoulders independently. In local coordinates, positive height is outwards. */
final class SlurFit {
    private final int sign;
    private final double x, endX, natural, limit, armRatio;
    private boolean fixedTips;
    private final boolean nearNested;
    private double start, end, left, right;

    static Curve fit(SystemLine line, Anchor from, Anchor to, int direction, boolean automatic, boolean grace) {
        return fit(line, from, to, direction, automatic, grace, automatic);
    }

    static Curve fit(SystemLine line, Anchor from, Anchor to, int direction, boolean automatic, boolean grace,
                     boolean automaticPlacement) {
        boolean mixed = automatic && !grace && from != null && to != null && from.stem() * to.stem() < 0;
        // A phrase with opposing endpoint stems prefers an upper arc, unless that side is obstructed.
        if (mixed) direction = 1;
        SlurFit fit = new SlurFit(line, from, to, direction, grace);
        if (fit.x >= fit.endX) return null;
        Curve curve = fit.settle(line, from, to, grace);
        if (automaticPlacement && !grace && CurveGeometry.overlaps(line.obstacles(), curve)) {
            // Voice direction is a preference for unplaced slurs. If an
            // independent phrase occupies that side, try the opposite side.
            var nested = new SlurFit(line, from, to, -fit.sign, false, true);
            Curve candidate = nested.settle(line, from, to, false);
            if (!CurveGeometry.overlaps(line.obstacles(), candidate)) return candidate;
            var alternate = new SlurFit(line, from, to, fit.sign, false);
            if (alternate.x < alternate.endX) {
                candidate = alternate.settle(line, from, to, false);
                if (!CurveGeometry.overlaps(line.obstacles(), candidate)) return candidate;
            }
            // If phrases occupy both sides, separate the preferred arc by
            // moving its free tips while keeping its control geometry.
            Curve separated = SlurTieClearance.fit(curve, line.obstacles(), from.staffScale());
            if (separated != null) return separated;
        }
        return curve;
    }

    private Curve settle(SystemLine line, Anchor from, Anchor to, boolean grace) {
        if (!grace || endX - x >= 4) relaxShoulders(line, from, to);
        if (!grace) balancePhraseHeight(line);
        clearMarkCollisions(line);
        return fittedCurve();
    }

    private Curve fittedCurve() {
        return new Curve(CurveKind.SLUR, x, sign * start, endX, sign * end,
                sign * left, sign * right, thickness());
    }

    private void clearMarkCollisions(SystemLine line) {
        // Shoulder relaxation may leave a tapered tip close to an ornament.
        // Recheck the finished outline and move outward on its existing side.
        for (int pass = 0; pass < 3; pass++) {
            boolean moved = false;
            for (Ink item : line.obstacles()) {
                if (!(item instanceof Glyph g) || Articulations.symbol(g.code()) == null) continue;
                var box = BeamClearance.bounds(g, true);
                if (box.endX() < x || box.x() > endX) continue;
                var range = CurveGeometry.verticalRange(fittedCurve(), box.x(), box.endX());
                if (range == null || range.top() >= box.bottom() || range.bottom() <= box.top()) continue;
                mark(g);
                moved = true;
            }
            if (!moved) break;
        }
    }

    private SlurFit(SystemLine line, Anchor from, Anchor to, int direction, boolean grace) {
        this(line, from, to, direction, grace, false);
    }

    private SlurFit(SystemLine line, Anchor from, Anchor to, int direction, boolean grace, boolean nearNested) {
        this.nearNested = nearNested;
        sign = -direction;
        // Clear the grace flag and slash sideways, leaving room for an arc
        // to reach the principal head rather than climbing over the flag.
        boolean besideFlag = grace && from != null && direction > 0 && from.stem() == direction
                && to != null && to.headX() - from.headX() >= 1.95 && to.stem() != direction;
        x = besideFlag ? from.headX() + 1.19 * from.staffScale() : from == null ? line.left() : tipX(from, direction, 1);
        endX = besideFlag ? to.headX() : to == null ? line.right() : tipX(to, direction, -1);
        double length = endX - x;
        armRatio = Curve.slurArmRatio(length);
        // Leave grace pairs light and let ordinary phrases open gradually.
        double rise = .34 + .37 * Math.sqrt(Math.max(0, length)) - .025 * Math.max(0, 7 - length);
        double graceRise = grace && direction < 0 ? Math.max(0, Math.min(1, (2 - length) * 2)) : 0;
        natural = Math.min((.38 + .2 * graceRise) * length, Math.min(3, rise + .2 * graceRise));
        limit = Math.min(.64 * length, 2.5 * natural);
        if (length <= 0) return;
        double halfHeight = line.height() / 2;
        double outside = sign * (line.top() + halfHeight) + (halfHeight + .8);
        start = from == null ? outside : attachment(line, from, grace ? .63 : .83);
        double endGap = grace && direction < 0 && to != null && to.stem() < 0 ? 1.15 : .83;
        end = to == null ? outside : attachment(line, to, endGap);
        shape(line);
        if (grace && direction > 0) {
            double shift = Math.min(.45, Math.max(0, Math.abs(start - end) - .72 * length));
            if (start > end) end += shift;
            else start += shift;
        }
        clearStaffRule(line, false);
    }

    // Fit obstacles and the slur side first. A broad phrase can then gain
    // height without steepening an already raised shoulder or moving its tips.
    private void balancePhraseHeight(SystemLine line) {
        double span = endX - x;
        double extra = .012 * Math.min(Math.max(0, span - 7), Math.max(0, 40 - span));
        double target = natural + extra;
        double weight = Math.max(0, Math.min(1, (span - 25) / 15));
        target += weight * Math.max(0, Math.min(5.1, 1.65 + .035 * span) - target);
        double rise = Math.min(limit - Math.max(left, right), target - (left + right) / 2);
        if (rise <= 0) return;
        left += rise;
        right += rise;
        clearStaffRule(line, true);
    }

    private double thickness() {
        // A cubic reaches 3/4 of the control-point separation at its centre.
        // With a .05 outline this gives .20 at one space and .29 at four.
        double span = Math.hypot(endX - x, end - start);
        return SlurStyle.DEFAULT.spread(span);
    }

    private void relaxShoulders(SystemLine line, Anchor from, Anchor to) {
        // Keep small arches intact. On longer slurs reconsider shoulders
        // rising more than about 49 degrees above a horizontal baseline.
        double span = endX - x;
        double averageLift = (left + right) / 2;
        // A long phrase can have shallow tangents and still needlessly arch
        // across stems. Move stem-side tips before raising both shoulders.
        boolean tallLongPhrase = span >= 20 && averageLift > natural + .6;
        if (span < 4 || averageLift <= 1.15 * armRatio * span && !tallLongPhrase) return;
        double a = stemTip(line, from, start, tallLongPhrase);
        double b = stemTip(line, to, end, tallLongPhrase);
        // A later obstacle can move the tips far enough to make an earlier
        // lift redundant. Refit once at the settled tips without letting them drift.
        boolean fixed = a == start && b == end;
        double priorLeft = left, priorRight = right;
        start = a;
        end = b;
        shape(line);
        if (fixed && (start != a || end != b)) {
            start = a;
            end = b;
            left = priorLeft;
            right = priorRight;
        } else {
            clearStaffRule(line, true);
        }
        // A small outward tip shift can replace excessive handle rise.
        // Retry the obstacle fit at fixed candidate tips and retain a
        // candidate only if both tips stay clear and the shoulder rise falls.
        double originalStart = start, originalEnd = end;
        double bestStart = start, bestEnd = end, bestLeft = left, bestRight = right;
        double best = left + right;
        if (best / 2 > 1.15 * armRatio * span) {
            fixedTips = true;
            for (double leftShift = 0; leftShift <= .75; leftShift += .25) {
                for (double rightShift = 0; rightShift <= .75; rightShift += .25) {
                    if (leftShift == 0 && rightShift == 0) continue;
                    double aTip = avoidRule(line, originalStart + leftShift);
                    double bTip = avoidRule(line, originalEnd + rightShift);
                    start = aTip;
                    end = bTip;
                    shape(line);
                    if (start != aTip || end != bTip) continue;
                    clearStaffRule(line, true);
                    double score = left + right + .65 * (start + end - originalStart - originalEnd);
                    if (score < best) {
                        best = score;
                        bestStart = start;
                        bestEnd = end;
                        bestLeft = left;
                        bestRight = right;
                    }
                }
            }
            fixedTips = false;
            start = bestStart;
            end = bestEnd;
            left = bestLeft;
            right = bestRight;
        }
    }

    // A slur on the stem side may arch over several stems. Leave the tip
    // beside its own stem instead of taking the entire rise in the handle.
    private double stemTip(SystemLine line, Anchor tip, double current, boolean tallLongPhrase) {
        if (tip == null || tip.stem() != -sign) return current;
        double axis = tip.stemX();
        for (Ink op : line.obstacles()) {
            if (op instanceof Line stem && stem.x() == stem.endX()
                    && (stem.stem() || Math.abs(stem.thickness() - tip.stemWidth()) < .001)
                    && Math.abs(stem.x() - axis) < .01 && sign * (stem.endY() - stem.y()) > 2
                    && Math.abs(stem.y() - tip.y()) < .01) {
                double edge = sign * stem.endY();
                if (tallLongPhrase && edge - current > .3) return avoidRule(line, edge + .6);
                if (edge - current > 1.5) return avoidRule(line, edge - .35);
            }
        }
        return current;
    }

    private void shape(SystemLine line) {
        left = right = natural;
        for (Ink op : line.obstacles()) {
            if (op instanceof Line l && l.x() == l.endX() && (l.stem() || l.thickness() <= .12)) {
                double edge = Math.max(sign * l.y(), sign * l.endY()) + .38;
                clear(l.x(), edge);
                if (l.stem() && l.thickness() > Chord.STEM_WIDTH) {
                    clear(l.x() - l.thickness() / 2, edge);
                    clear(l.x() + l.thickness() / 2, edge);
                }
            } else if (op instanceof Beam b) {
                double a = Math.max(x, Math.min(b.x(), b.endX()));
                double z = Math.min(endX, Math.max(b.x(), b.endX()));
                if (z < a || b.x() == b.endX()) continue;
                clearBeam(b, a);
                clearBeam(b, z);
            } else if (op instanceof Curve inner && inner.x() >= x - (nearNested ? .5 : 0)
                    && inner.endX() <= endX + (nearNested ? .5 : 0)
                    && sign * inner.leftLift() > 0) {
                for (int i = 0; i <= 8; i++) {
                    double t = i / 8.0;
                    clear(inner.xAt(t), sign * inner.yAt(t) + .55);
                }
            } else if (op instanceof TabNumber tab) {
                clear(tab.x(), sign * tab.centerY() + tab.halfHeight() + .08 * tab.scale());
            } else if (op instanceof BendStroke bend) {
                clear(bend.x(), sign * bend.y() + .35);
                if (bend.angled()) clear((bend.x() + bend.endX()) / 2, sign * bend.corner() + .35);
                double outsideBend = sign < 0 ? -bend.top() : bend.bottom();
                clear(bend.endX(), outsideBend + .35);
            } else if (op instanceof Glyph g) {
                glyph(g);
            } else if (op instanceof TupletMark t) {
                double center = (t.left() + t.right()) / 2;
                double half = t.halfLabel();
                if (half > 0) {
                    clear(center - half, sign * t.y() + 1);
                    clear(center + half, sign * t.y() + 1);
                }
                if (t.bracket()) {
                    double tip = Math.max(0, sign * t.hook());
                    clear(t.left(), sign * t.yAt(t.left()) + .35 + (t.leftHook() ? tip : 0));
                    clear(t.right(), sign * t.yAt(t.right()) + .35 + (t.rightHook() ? tip : 0));
                    for (double at = Math.max(x, t.left()) + .5; at < Math.min(endX, t.right()); at += 1)
                        clear(at, sign * t.yAt(at) + .35);
                }
            }
        }
        // Keep both control-polygon turns convex at the chosen arm length.
        double ratio = armRatio / (1 - armRatio);
        left = Math.max(left, right * ratio);
        right = Math.max(right, left * ratio);
    }

    // A near-horizontal crest disappears against a staff line.
    private void clearStaffRule(SystemLine line, boolean refitting) {
        Curve arch = new Curve(CurveKind.SLUR, x, start, endX, end, left, right, thickness());
        double peak = Math.max(start, end), t = 0;
        for (int i = 1; i < 24; i++) {
            double at = i / 24.0, y = arch.yAt(at);
            if (y > peak) {
                peak = y;
                t = at;
            }
        }
        if (t < .2 || t > .8) return;
        double rule = line.nearestRule(sign * peak - line.top());
        double distance = peak - sign * (line.top() + rule);
        if (rule < 0 || rule > line.height() || Math.abs(distance) >= .2) return;
        double gap = .26 - distance;
        if (refitting) {
            // Share a small part of the correction with both tips if they
            // can move together without landing on a rule.
            for (double shift = Math.min(.35, gap); shift > .04; shift -= .05) {
                if (nearRule(line, start + shift) || nearRule(line, end + shift)) continue;
                start += shift;
                end += shift;
                gap -= shift;
                break;
            }
        }
        double lift = Math.min(limit - Math.max(left, right), gap / (3 * t * (1 - t)));
        left += lift;
        right += lift;
    }

    private static double tipX(Anchor anchor, int direction, int inward) {
        boolean insideStem = anchor.stem() == direction && direction == inward;
        return insideStem ? anchor.stemX() + inward * (.28 * anchor.staffScale() + anchor.stemWidth() / 2)
                : anchor.headX() + inward * .12 * anchor.staffScale();
    }

    private double attachment(SystemLine line, Anchor tip, double gap) {
        double height = sign * tip.y();
        for (Anchor other : line.notes())
            if (other.staff() == tip.staff() && other.x() == tip.x()) height = Math.max(height, sign * other.y());
        return avoidRule(line, height + gap * tip.staffScale());
    }

    private double avoidRule(SystemLine line, double height) {
        // Avoid losing a tapered end on a staff rule.
        return nearRule(line, height) ? height + .17 : height;
    }

    private boolean nearRule(SystemLine line, double height) {
        double relative = sign * height - line.top();
        return relative > -.12 && relative < line.height() + .12 && Math.abs(relative - line.nearestRule(relative)) < .14;
    }

    private void clearBeam(Beam b, double at) {
        double y = b.yAt(at);
        clear(at, sign * y + Math.max(0, sign * b.thickness()) + .38);
    }

    private void glyph(Glyph g) {
        int code = g.code();
        var profile = HeadContour.glyph(code);
        double y = sign * g.y();
        if (profile != null) {
            double radius = Notehead.protrusionRadius(code) * g.scale();
            double center = g.x() + Notehead.radius(code) * g.scale();
            double step = 2 * radius / HeadContour.BANDS;
            double gap = .3 * g.scale();
            for (int band = 0; band < HeadContour.BANDS; band++) {
                double a = Math.max(x, center - radius + band * step);
                double b = Math.min(endX, center - radius + (band + 1) * step);
                if (a > b) continue;
                double required = y + gap + profile.reach(sign, band) * g.verticalScale();
                clear(a, required);
                clear((a + b) / 2, required);
                clear(b, required);
            }
            return;
        }
        var attachment = StemAttachment.glyph(code);
        if (attachment != null) {
            double left = g.x() + attachment.left() * g.scale(), right = g.x() + attachment.right() * g.scale();
            for (int i = 0; i <= 4; i++) clear(left + (right - left) * i / 4, y + g.reach(sign) + .2);
            return;
        }
        var tremolo = Tremolo.Unmeasured.glyph(code);
        if (tremolo != null) {
            double left = g.x() + tremolo.left * g.scale(), right = g.x() + tremolo.right * g.scale();
            for (int i = 0; i <= 4; i++) clear(left + (right - left) * i / 4, y + g.reach(sign) + .2);
            return;
        }
        if (Articulations.symbol(code) != null) {
            mark(g);
            return;
        }
        double horizontalReach = g.headLabel() == null ? 4 : Math.max(4, 2 * Notehead.radius(code) * g.scale());
        if (g.x() > endX || g.x() + horizontalReach < x) return;
        if (Notehead.radius(code) > 0) {
            double radius = Notehead.radius(code) * g.scale();
            // Keep the clearance proportional to the written note size.
            // Only the ink itself grows with the optical enlargement.
            double headSize = g.headLabel() == null ? g.scale() : g.verticalScale();
            double gap = .3 * headSize / Notehead.opticalScaleForGlyph(code);
            double depth = Notehead.verticalReach(code, sign);
            for (int i = -1; i <= 1; i++) {
                double contour = depth == .5 ? (i == 0 ? .5 : .34) * headSize
                        : depth * (i == 0 ? 1 : .68) * g.verticalScale();
                clear(g.x() + radius * (1 + .7 * i), y + gap + contour);
            }
        } else if (code == HeadParentheses.OPEN || code == HeadParentheses.CLOSE) {
            clear(g.x() + .15 * g.scale(), y + g.reach(sign) + .2);
        } else if (g.flag()) {
            for (int i = 0; i < 3; i++)
                clear(g.x() + (.1 + .5 * i) * g.scale(), y + g.reach(sign) + .25);
        } else if (g.accidental()) {
            double edge = y + Math.max(1.65 * g.scale(), g.reach(sign));
            clear(g.x() + .45 * g.scale(), edge);
            double width = Accidental.advance(code);
            if (width > 1) clear(g.x() + (width - .3) * g.scale(), edge);
        }
    }

    private void mark(Glyph g) {
        double padding = .08 * g.scale() + .03;
        double width = Articulations.symbol(g.code()).width() * g.scale();
        double left = Math.max(x, g.x() - padding), right = Math.min(endX, g.x() + width + padding);
        if (left > right) return;
        int samples = Math.max(1, (int) Math.ceil((right - left) / .2));
        double required = sign * g.y() + g.reach(sign) + .25;
        for (int i = 0; i <= samples; i++) clear(left + (right - left) * i / samples, required);
    }

    private void clear(double at, double required) {
        if (at < x || at > endX) return;
        double fraction = (at - x) / (endX - x);
        double baseline = start + (end - start) * fraction;
        if (required <= baseline) return;

        double t = Curve.parameter(fraction, armRatio);
        double u = 1 - t;
        double a = 3 * t * u * u, b = 3 * t * t * u;
        double shortfall = required - baseline - a * left - b * right;
        if (shortfall <= 0) return;

        // Minimise handle motion. Near an endpoint a small tip adjustment avoids a steep arch.
        // Fixed-tip trials spend all available motion on the two handles.
        // At the endpoints neither handle has leverage. Let residual motion
        // invalidate an infeasible trial, including one at the lift limit.
        double weight = fixedTips && t > 0 && t < 1 ? 0 : .055;
        double l = 1 - fraction, r = fraction;
        double factor = shortfall / (a * a + b * b + weight * (l * l + r * r));
        double dl = Math.min(factor * a, limit - left);
        double dr = Math.min(factor * b, limit - right);
        left += dl;
        right += dr;
        // Distribute any remaining clearance to the tips. Both movements
        // are outward, preserving previously established clearances.
        double residual = shortfall - a * dl - b * dr;
        if (residual <= 1e-9) return;
        double shift = residual / (l * l + r * r);
        start += shift * l;
        end += shift * r;
    }
}

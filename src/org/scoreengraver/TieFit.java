package org.scoreengraver;

import static org.scoreengraver.Scene.*;
import org.scoreengraver.Score.CurveKind;
import org.scoreengraver.Curves.SystemLine;

/** Keep ties close to their pitch. Only a blocked tie needs alternate attachments. */
record TieFit(double top, double spacing, int lines) {

    static Curve fit(SystemLine line, Score.Bar staff, Anchor from, Anchor to, double height,
                     int direction, boolean automatic) {
        var rules = new TieFit(line.top() + staff.ruleInset(), staff.tab() ? 1.5 : 1, staff.lines());
        double x = from == null ? line.left() : from.headX() + .68;
        double right = to == null ? line.right() : to.headX() - .68;
        if (right <= x) return null;
        double start = line.top() + height, end = to == null ? start : to.y();
        // A written dot belongs inside the left attachment. Stop before
        // courtesy accidentals at the destination, including after a break.
        for (Ink op : line.obstacles()) {
            if (!(op instanceof Glyph g) || g.x() > right || g.x() + 1.5 < x) continue;
            if (from != null && g.code() == 0xe1e7 && g.x() < x + 1.5
                    && Math.abs(g.y() - start + direction * .32) < .65) {
                double after = g.x() + .4 * g.scale() + .22;
                if (right - after >= .65) x = Math.max(x, after);
            } else if (to != null && g.accidental()
                    && g.x() > right - (g.noteAccidental() ? 4.6 : 3) && Math.abs(g.y() - end) < 1.7 * g.scale()) {
                double before = g.x() - .23;
                if (before - x >= .65) right = Math.min(right, before);
            }
        }
        Curve natural = rules.arch(x, right, start, end, direction);
        if (!blocked(line, natural)) return natural;
        if (automatic && from != null && to != null) {
            Curve opposite = rules.arch(x, right, start, end, -direction);
            if (!blocked(line, opposite)) return opposite;
        }

        // A second voice can put a complete beamed group in the tie's path.
        // Try the nearest clear tip first, preserving the far attachment.
        double limit = Math.min(5, (right - x) * .32);
        for (double move = .25; move <= limit; move += .25) {
            double delta = -direction * move;
            // A tip below a beam belongs by the stem foot, not a head-width away.
            double a = move >= 2 && from != null && from.stem() == direction ? Notation.Stem.axis(from.headX(), direction, 1) + .18 : x;
            double b = move >= 2 && to != null && to.stem() == direction ? Notation.Stem.axis(to.headX(), direction, 1) - .18 : right;
            Curve left = rules.arch(a, right, start + delta, end, direction);
            if (!blocked(line, left)) return left;
            Curve last = rules.arch(x, b, start, end + delta, direction);
            if (!blocked(line, last)) return last;
            Curve both = rules.arch(a, b, start + delta, end + delta, direction);
            if (!blocked(line, both)) return both;
        }
        return natural;
    }

    private Curve arch(double x, double right, double start, double end, int direction) {
        double width = right - x;
        double y = start - direction * .32, endY = end - direction * .32;
        double limit = .32 * width;
        double lift = Math.min(limit, Math.min(1.2, .36 + Math.sqrt(width) * .36));
        // A level tie peaks at t=.5, three quarters of its handle lift.
        if (Math.abs(start - end) < .1) {
            double peak = (y + endY) / 2 - direction * .75 * lift - top;
            double rule = Math.rint(peak / spacing) * spacing;
            if (rule >= 0 && rule <= (lines - 1) * spacing && Math.abs(peak - rule) < .2) {
                double distance = direction * (rule - peak);
                double outward = lift + (.23 - distance) / .75;
                double inward = lift - (.23 + distance) / .75;
                if (inward >= .28 && (distance < 0 || outward > limit)) lift = inward;
                else if (outward <= limit) lift = outward;
                else {
                    // A short continuation has no room for a higher arch.
                    // Move both tapered ends into the space beside its pitch.
                    double shift = Math.min(.24, .22 + distance);
                    y += direction * shift;
                    endY += direction * shift;
                    lift = Math.max(.5 * lift, Math.min(lift, inward + shift / .75));
                }
            }
        }
        double thickness = Math.min(.155, .08 + width * .035);
        return new Curve(CurveKind.TIE, x, y, right, endY, -direction * lift, -direction * lift, thickness);
    }

    private static boolean blocked(SystemLine line, Curve tie) {
        for (Ink op : line.obstacles()) {
            if (op instanceof Line stem && stem.x() == stem.endX() && stem.thickness() <= .12) {
                if (stem.x() <= tie.x() || stem.x() >= tie.endX()) continue;
                double y = tie.yAtX(stem.x());
                if (y > Math.min(stem.y(), stem.endY()) - .12 && y < Math.max(stem.y(), stem.endY()) + .12)
                    return true;
            } else if (op instanceof Beam beam) {
                double first = Math.max(tie.x(), Math.min(beam.x(), beam.endX()));
                double last = Math.min(tie.endX(), Math.max(beam.x(), beam.endX()));
                if (last < first) continue;
                int steps = Math.max(1, Math.min(96, (int) Math.ceil((last - first) * 3)));
                for (int i = 0; i <= steps; i++) {
                    double x = first + (last - first) * i / steps;
                    double dy = tie.yAtX(x) - beam.yAt(x);
                    if (dy > Math.min(0, beam.thickness()) - .24 && dy < Math.max(0, beam.thickness()) + .24)
                        return true;
                }
            } else if (op instanceof Glyph g && g.x() < tie.endX() && g.x() + 2 > tie.x()) {
                boolean dot = g.code() == 0xe1e7;
                double radius = (dot ? .2 : Notehead.radius(g.code())) * g.scale();
                if (radius == 0 || g.x() + 2 * radius < tie.x()) continue;
                double center = g.x() + radius;
                double x = Math.max(tie.x(), Math.min(tie.endX(), center));
                double u = (x - center) / radius;
                double depth = (dot ? .2 : .5) * g.scale() * Math.sqrt(Math.max(0, 1 - u * u));
                if (Math.abs(tie.yAtX(x) - g.y()) < depth + .12) return true;
            }
        }
        return false;
    }
}

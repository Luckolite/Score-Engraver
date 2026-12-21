package org.scoreengraver;

import static org.scoreengraver.Scene.*;
import org.scoreengraver.Score.CurveKind;
import org.scoreengraver.Curves.SystemLine;

/** Keep ties close to their pitch. Only a blocked tie needs alternate attachments. */
record TieFit(double top, double spacing, int lines) {

    static final double RING_LENGTH = 2;

    // A laissez vibrer tie leaves a single head and tapers into empty space.
    static Curve ring(SystemLine line, Score.Bar staff, Anchor from, int direction, boolean automatic) {
        var rules = new TieFit(line.top() + staff.ruleInset(), staff.ruleSpacing(), staff.lines());
        double high = from.y(), low = from.y(), last = from.headX();
        var note = staff.events().get(from.index());
        for (Anchor a : line.notes()) {
            if (a.bar() != from.bar() || a.x() != from.x()) continue;
            var other = staff.events().get(a.index());
            if (!other.visible() || other.step() == null || !other.voice().equals(note.voice())) continue;
            high = Math.min(high, a.y());
            low = Math.max(low, a.y());
            last = Math.max(last, a.headX());
        }
        // Fan the outer ties away from a chord. Inner ties start beyond
        // the displaced heads and dot column, with a common release point.
        if (automatic && high < low) {
            if (from.y() == high) direction = 1;
            if (from.y() == low) direction = -1;
        }
        boolean outer = from.y() == (direction > 0 ? high : low);
        TabNumber tab = staff.tab() ? tabNumber(line, from) : null;
        if (tab != null && outer) {
            double start = tab.x() + .1;
            double end = Math.min(line.right() - .2, start + RING_LENGTH);
            double pitch = tab.centerY() - direction * (tab.halfHeight() - .2);
            if (end > start) {
                Curve mark = rules.arch(start, end, pitch, pitch, direction);
                if (!blocked(line, mark)) return ringMark(mark);
            }
        }
        double x = outer && direction != from.stem() ? from.headX() + .18 : last + .8;
        double y = from.y() - (outer ? direction * .4 : 0);
        if (tab != null) x = Math.max(x, tab.x() + tab.halfWidth() + .08);
        double release = high == low ? x : last + .8;
        if (note.printedDots() > 0) {
            for (Ink item : line.obstacles()) {
                if (item instanceof Glyph dot && dot.code() == 0xe1e7 && dot.x() > last
                        && dot.x() < last + 1.5 + DotStyle.of(note).advance() * note.printedDots()
                                + Math.max(0, DotStyle.of(note).gap() - .36) && dot.y() >= high - 1 && dot.y() <= low + 1) {
                    double after = dot.x() + .6 * dot.scale();
                    release = Math.max(release, after);
                    if (!outer || Math.abs(dot.y() - y) < .9) x = Math.max(x, after);
                }
            }
        }
        double right = Math.min(line.right() - .2, release + RING_LENGTH);
        if (right <= x) return null;
        Curve arc = rules.arch(x, right, y, y, direction);
        if (blocked(line, arc) && right - x > 1.2)
            arc = rules.arch(x + .6, right, from.y(), from.y(), direction);
        return ringMark(arc);
    }

    private static Curve ringMark(Curve arc) {
        return new Curve(CurveKind.LET_RING, arc.x(), arc.y(), arc.endX(), arc.endY(),
                arc.leftLift(), arc.rightLift(), arc.thickness());
    }

    // Fan simultaneous ties around their own median pitch, including a
    // partially tied chord. A single tie still uses the chord's other heads.
    static int chordSide(Score.Event note, java.util.List<Score.Event> events) {
        if (note.step() == null) return 0;
        int balance = 0, tiedBalance = 0, tiedOthers = 0;
        for (var other : events) {
            if (!sameChord(note, other)) continue;
            int side = Integer.compare(note.step(), other.step());
            balance += side;
            if (other.style().endpoints().stream().anyMatch(endpoint -> endpoint.kind() == Score.CurveKind.TIE
                    && endpoint.start() && endpoint.appearance().visible())) {
                tiedBalance += side;
                tiedOthers++;
            }
        }
        return Integer.signum(tiedOthers > 0 ? tiedBalance : balance);
    }

    static boolean partOfChord(Score.Event note, java.util.List<Score.Event> events) {
        return events.stream().anyMatch(other -> sameChord(note, other));
    }

    private static boolean sameChord(Score.Event note, Score.Event other) {
        return other != note && other.visible() && other.step() != null && other.onset().equals(note.onset())
                && other.graceIndex() == note.graceIndex() && other.voice().equals(note.voice());
    }

    // Use the unprinted part of the header gap for the incoming fragment.
    // An unfamiliar sign or a meter retains its full column.
    static double entry(java.util.List<Ink> ink, int first, int end, double left) {
        if (first == end) return left;
        double limit = left - .55;
        for (int i = first; i < end; i++) {
            if (!(ink.get(i) instanceof Glyph g)) return left;
            double width = g.accidental() ? Accidental.advance(g.code()) * g.scale() : g.clefWidth();
            if (width <= 0) return left;
            limit = Math.max(limit, g.x() + width + .2);
        }
        return Math.min(left, limit);
    }

    static Curve fit(SystemLine line, Score.Bar staff, Anchor from, Anchor to, double height,
                     int direction, boolean automatic) {
        var rules = new TieFit(line.top() + staff.ruleInset(), staff.ruleSpacing(), staff.lines());
        double x = from == null ? line.tieLeft() : from.headX() + .68;
        double right = to == null ? line.right() : to.headX() - .68;
        if (right <= x) return null;
        double start = line.top() + height, end = to == null ? start : to.y();
        if (staff.tab()) {
            Curve above = tabTie(line, rules, from, to, start, end, direction, automatic);
            if (above != null) return above;
            TabNumber a = tabNumber(line, from), b = tabNumber(line, to);
            if (a != null) x = Math.max(x, Math.min(a.x() + a.halfWidth() + .08, right - .65));
            if (b != null) right = Math.min(right, Math.max(x + .65, b.x() - b.halfWidth() - .08));
        }
        boolean wideArrival = false;
        // A written dot belongs inside the left attachment. Stop before
        // courtesy accidentals at the destination, including after a break.
        for (Ink op : line.obstacles()) {
            if (!(op instanceof Glyph g)) continue;
            // Wide heads can cover a standard tip. Moving the tip horizontally
            // keeps each tie at its own pitch instead of pushing the whole
            // stack past the outermost head.
            double radius = Notehead.radius(g.code()) * g.scale();
            double bearing = Notehead.tieRadius(g.code()) * g.scale();
            if (g.x() - (bearing - radius) > right) continue;
            if (bearing > .68) {
                double center = g.x() + radius;
                if (from != null && Math.abs(center - from.headX()) < .001 && Math.abs(g.y() - start) < .001)
                    x = Math.max(x, Math.min(center + bearing + .08, right - .65));
                if (to != null && Math.abs(center - to.headX()) < .001 && Math.abs(g.y() - end) < .001) {
                    wideArrival = from == null;
                    right = Math.min(right, Math.max(x + .65, center - bearing - .08));
                }
            }
            if (g.x() + 1.5 < x) continue;
            if (from != null && g.code() == 0xe1e7 && g.x() < x + 1.5
                    && Math.abs(g.y() - start + direction * .32) < .65) {
                double after = g.x() + .4 * g.scale() + .22;
                if (right - after >= .65) x = Math.max(x, after);
            } else if (to != null && g.accidental()
                    && g.x() > right - (g.noteAccidental() ? 4.6 : 3) && Math.abs(g.y() - end) < 1.7 * g.scale()) {
                double before = g.x() - .23;
                if (before - x >= .65) {
                    wideArrival = false;
                    right = Math.min(right, before);
                }
            }
        }
        // On exposed heads the tips can sit above or below the note itself.
        // Keep side attachments for displaced chords, dots and accidentals.
        if (!staff.tab() && Math.abs(start - end) < 1e-6
                && (from == null || x == from.headX() + .68 && exposed(line, from, direction))
                && (to == null || (wideArrival || right == to.headX() - .68) && exposed(line, to, direction))) {
            // A stem on the inside of the arc only constrains its own end.
            boolean stemAtStart = from != null && from.stem() == 1 && direction == 1;
            boolean stemAtEnd = to != null && to.stem() == -1 && direction == -1 && !wideArrival;
            double a = from == null || stemAtStart ? x : from.headX() + .15;
            double b = to == null || stemAtEnd ? right : to.headX() - .05;
            for (int attempt = 0; attempt < 2; attempt++) {
                double pitch = start - direction * (.36 + attempt * .16);
                Curve outside = rules.arch(a, b, pitch, pitch, direction);
                if (!blocked(line, outside)) return outside;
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
            double a = move >= 2 && from != null && from.stem() == direction ? from.stemX() + .12 * from.staffScale() + from.stemWidth() / 2 : x;
            double b = move >= 2 && to != null && to.stem() == direction ? to.stemX() - .12 * to.staffScale() - to.stemWidth() / 2 : right;
            Curve left = rules.arch(a, right, start + delta, end, direction);
            if (!blocked(line, left)) return left;
            Curve last = rules.arch(x, b, start, end + delta, direction);
            if (!blocked(line, last)) return last;
            Curve both = rules.arch(a, b, start + delta, end + delta, direction);
            if (!blocked(line, both)) return both;
        }
        return natural;
    }

    private static TabNumber tabNumber(SystemLine line, Anchor anchor) {
        if (anchor == null) return null;
        for (Ink ink : line.obstacles()) {
            if (ink instanceof TabNumber tab && Math.abs(tab.x() - anchor.headX()) < .001
                    && Math.abs(tab.y() - anchor.y()) < .001) return tab;
        }
        return null;
    }

    // Numerals and letters are taller than pitched heads. Place the tips beyond
    // their vertical extent, so a double-digit fret can retain an unbroken tie.
    private static Curve tabTie(SystemLine line, TieFit rules, Anchor from, Anchor to, double start,
                                double end, int direction, boolean automatic) {
        TabNumber a = tabNumber(line, from), b = tabNumber(line, to);
        if (a == null && b == null || a == null && from != null || b == null && to != null) return null;
        double x = a == null ? line.tieLeft() : a.x() + .1;
        double right = b == null ? line.right() : b.x() - .2;
        if (right - x < .65) return null;
        for (int side = direction, attempt = 0; attempt < (automatic ? 2 : 1); attempt++, side = -side) {
            var source = a == null ? b : a;
            var target = b == null ? a : b;
            double y = start + source.centerY() - source.y() - side * (source.halfHeight() - .2);
            double stop = end + target.centerY() - target.y() - side * (target.halfHeight() - .2);
            Curve tie = rules.arch(x, right, y, stop, side);
            if (!blocked(line, tie)) return tie;
        }
        return null;
    }

    private static boolean exposed(SystemLine line, Anchor tip, int direction) {
        for (Anchor note : line.notes()) {
            if (tip == note || tip.staff() != note.staff() || tip.x() != note.x()) continue;
            if (direction * (tip.y() - note.y()) > 0) return false;
        }
        return true;
    }

    private Curve arch(double x, double right, double start, double end, int direction) {
        double width = right - x;
        double y = start - direction * .32, endY = end - direction * .32;
        double limit = .32 * width;
        // Keep short ties shallow and give long ties a gradual rise instead
        // of flattening every arch beyond a single beat.
        double lift = Math.min(limit, Math.min(2.2, .2 + Math.sqrt(width) * .32));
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
        double thickness = SlurStyle.DEFAULT.spread(Math.hypot(width, endY - y));
        return new Curve(CurveKind.TIE, x, y, right, endY, -direction * lift, -direction * lift, thickness);
    }

    private static boolean blocked(SystemLine line, Curve tie) {
        for (Ink op : line.obstacles()) {
            if (op instanceof Line stem && stem.x() == stem.endX() && (stem.stem() || stem.thickness() <= .12)) {
                double half = stem.stem() && stem.thickness() > Chord.STEM_WIDTH ? stem.thickness() / 2 : 0;
                double left = Math.max(tie.x(), stem.x() - half), right = Math.min(tie.endX(), stem.x() + half);
                if (left > right || right <= tie.x() || left >= tie.endX()) continue;
                for (int i = 0; i <= (half == 0 ? 0 : 2); i++) {
                    double x = half == 0 ? stem.x() : left + (right - left) * i / 2;
                    double y = tie.yAtX(x);
                    if (y > Math.min(stem.y(), stem.endY()) - .12 && y < Math.max(stem.y(), stem.endY()) + .12) return true;
                }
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
            } else if (op instanceof TabNumber tab) {
                double first = Math.max(tie.x(), tab.x() - tab.halfWidth());
                double last = Math.min(tie.endX(), tab.x() + tab.halfWidth());
                if (first > last) continue;
                for (int i = 0; i <= 8; i++) {
                    double x = first + (last - first) * i / 8;
                    if (Math.abs(tie.yAtX(x) - tab.centerY()) < tab.halfHeight() + .08) return true;
                }
            } else if (op instanceof Glyph g && Articulations.symbol(g.code()) != null) {
                var box = BeamClearance.bounds(g, true);
                var range = CurveGeometry.verticalRange(tie, box.x(), box.endX());
                if (range != null && range.top() < box.bottom() && range.bottom() > box.top()) return true;
            } else if (op instanceof Glyph g && g.x() < tie.endX() && (g.x() + 2 > tie.x() || g.headLabel() != null)) {
                boolean dot = g.code() == 0xe1e7;
                double radius = (dot ? .2 : Notehead.radius(g.code())) * g.scale();
                if (radius == 0 || g.x() + 2 * radius < tie.x()) continue;
                double center = g.x() + radius;
                double x = Math.max(tie.x(), Math.min(tie.endX(), center));
                double u = (x - center) / radius;
                double delta = tie.yAtX(x) - g.y();
                double reach = Notehead.verticalReach(g.code(), delta < 0 ? -1 : 1);
                double headSize = g.headLabel() == null ? g.scale() : g.verticalScale();
                double extent = dot ? .2 * g.scale() : reach == .5 ? .5 * headSize : reach * g.verticalScale();
                double depth = extent * Math.sqrt(Math.max(0, 1 - u * u));
                if (Math.abs(delta) < depth + .12) return true;
            }
        }
        return false;
    }
}

package org.scoreengraver;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import static org.scoreengraver.Scene.*;

/** Sample slur or tie centrelines against notehead interiors, stem shafts and beam polygons. */
public final class SlurAudit {
    private static final class Counts {
        final boolean ties;
        Counts(boolean ties) { this.ties = ties; }
        int dots, signs, rules, duplicates;
        int total, heads, stems, beams, any, reversals, tall, wide, steep;
    }

    public static void main(String[] args) throws Exception {
        var reflow = List.of(args).contains("--reflow") ? Reflow.ALL : Reflow.SOURCE;
        Counts counts = new Counts(List.of(args).contains("--ties"));
        for (String path : Files.readAllLines(Path.of(args[0]))) {
            if (path.isBlank()) continue;
            var score = reflow.apply(ScoreFiles.read(Path.of(path)), false);
            if (List.of(args).contains("--pages")) {
                var layout = Layout.prepare(score, score.paper());
                int before = counts.total;
                for (var page : layout.pages()) check(page.scene(), counts);
                if (!counts.ties) {
                    int rendered = counts.total - before, expected = expectedSegments(score, layout);
                    if (!segmentCountMatches(score, rendered, expected))
                        throw new AssertionError("Rendered slur count differs from imported endpoints");
                }
            } else check(Layout.engrave(score, Layout.DEFAULT_WIDTH), counts);
        }
        System.out.printf("%d %s, %d intersecting (%d heads, %d stems, %d beams)%n",
                counts.total, counts.ties ? "ties" : "slurs", counts.any, counts.heads, counts.stems, counts.beams);
        System.out.printf("%d curvature reversals, %d arches taller than half their span%n",
                counts.reversals, counts.tall);
        if (!counts.ties) System.out.printf("%d/%d slurs at least four spaces wide exceed a mean tip angle of 50 degrees%n",
                counts.steep, counts.wide);
        if (counts.ties) System.out.printf("%d dot, %d accidental and %d staff-line warnings%n",
                counts.dots, counts.signs, counts.rules);
        System.out.printf("%d duplicate curves%n", counts.duplicates);
        if (counts.duplicates + counts.reversals + counts.tall + counts.any + counts.dots + counts.signs + counts.rules > 0
                || counts.total == 0) throw new AssertionError("Curve audit failed");
    }

    // A timed cutaway can suppress an entire imported segment before it reaches the scene.
    // Keep source endpoint balance checks and detect excess fragments even on those scores.
    static boolean segmentCountMatches(Score score, int rendered, int expected) {
        if (rendered == expected) return true;
        return rendered < expected && StaffSections.hasTimedGap(score, 0, score.staves().get(0).size());
    }

    // Count starts plus each active slur at a system boundary independently of curve fitting.
    private static int expectedSegments(Score score, Layout.Prepared layout) {
        int expected = 0;
        var bridges = new CrossSlurs(score);
        for (var system : layout.boxes()) expected += bridges.fragments(system.first(), system.end());
        for (var staff : score.staves()) {
            int open = 0;
            var starts = new java.util.HashMap<Integer, java.util.ArrayDeque<Integer>>();
            for (var system : layout.boxes()) {
                expected += open;
                for (int i = system.first(); i < system.end(); i++)
                    for (var event : staff.get(i).events())
                        for (var endpoint : event.style().endpoints()) {
                            if (endpoint.kind() != Score.CurveKind.SLUR || bridges.contains(endpoint)) continue;
                            if (endpoint.start()) {
                                open++;
                                expected++;
                                starts.computeIfAbsent(endpoint.number(), k -> new java.util.ArrayDeque<>()).push(i);
                            } else {
                                var pending = starts.get(endpoint.number());
                                if (pending == null || pending.isEmpty()) throw new AssertionError("Unmatched slur stop");
                                int startBar = pending.pop();
                                if (startBar < system.first() && i == system.first() && event.onset().equals(Score.Time.ZERO)
                                        && endpoint.slurPlacement().musicXml().waypoint()) expected--;
                                open--;
                            }
                        }
                if (open < 0) throw new AssertionError("Slur ends before start");
            }
            if (open != 0) throw new AssertionError("Unbalanced slur endpoints");
        }
        return expected;
    }

    static boolean clear(Scene scene) {
        Counts counts = new Counts(false);
        check(scene, counts);
        return counts.total > 0 && counts.any + counts.reversals + counts.tall == 0;
    }

    private static void check(Scene scene, Counts counts) {
        List<Ink> obstacles = new ArrayList<>();
        // Test every phrase in page space, including local curves inside a
        // reduced staff that may meet a beam or shaft from another row.
        List<Ink> flattened = ScaledObstacles.collect(scene.ink());
        for (Ink op : flattened) {
            Ink semantic = Scene.unclipped(op);
            if (semantic instanceof Glyph g && (Notehead.radius(g.code()) > 0
                    || counts.ties && (g.code() == 0xe1e7 || g.accidental()))
                    || semantic instanceof Line l && (l.x() == l.endX() && (l.stem() || l.thickness() <= .12)
                    || counts.ties && l.role() == Scene.LineRole.STAFF)
                    || semantic instanceof Beam) obstacles.add(op);
        }
        var seen = new java.util.HashSet<Curve>();
        for (Ink op : flattened) {
            if (!(Scene.unclipped(op) instanceof Curve c)) continue;
            if (counts.ties ? c.kind() != Score.CurveKind.TIE && c.kind() != Score.CurveKind.LET_RING
                    : c.kind() != Score.CurveKind.SLUR) continue;
            if (!seen.add(c)) counts.duplicates++;
            counts.total++;
            // Opposite turns at the two control points imply an inflection.
            double span = c.endX() - c.x(), middle = span - c.arm() - c.rightArm();
            // Profile the tangents relative to the chord. A steep arch can be
            // necessary to avoid obstacles, so this is a diagnostic only.
            if (!counts.ties && span >= 4) {
                counts.wide++;
                double slope = Math.atan2(c.endY() - c.y(), span);
                double left = Math.atan2(c.leftY() - c.y(), c.arm());
                double right = Math.atan2(c.endY() - c.rightY(), c.rightArm());
                if (Math.toDegrees(Math.abs(left - slope) + Math.abs(right - slope)) / 2 > 50)
                    counts.steep++;
            }
            double shoulderDelta = c.rightY() - c.leftY();
            double turnIn = c.arm() * shoulderDelta - middle * (c.leftY() - c.y());
            double turnOut = middle * (c.endY() - c.rightY()) - c.rightArm() * shoulderDelta;
            if (turnIn * turnOut < -1e-8) counts.reversals++;
            double height = Math.abs(c.yAt(.5) - (c.y() + c.endY()) / 2);
            if (height > .5 * span) counts.tall++;
            boolean dot = false, sign = false, rule = false;
            boolean head = false, stem = false, beam = false;
            for (Ink obstacle : obstacles) {
                Ink semantic = Scene.unclipped(obstacle);
                if (semantic instanceof Line l) {
                    if (l.x() != l.endX()) {
                        double middleX = c.xAt(.5);
                        if (l.x() < c.x() && l.endX() > c.endX() && visibleAt(op, obstacle, middleX)
                                && Math.abs(c.y() - c.endY()) < .1 && Math.abs(c.yAt(.5) - l.y()) < .15) rule = true;
                        continue;
                    }
                    if (l.x() <= c.x() || l.x() >= c.endX() || !visibleAt(op, obstacle, l.x())) continue;
                    double y = c.yAt(parameter(c, l.x()));
                    if (y >= Math.min(l.y(), l.endY()) && y <= Math.max(l.y(), l.endY())) stem = true;
                } else if (semantic instanceof Glyph g) {
                    double radius = Notehead.radius(g.code()) * g.scale();
                    if (radius == 0) {
                        boolean isDot = g.code() == 0xe1e7;
                        double x = g.x() + (isDot ? .2 : Accidental.advance(g.code()) / 2) * g.scale();
                        if (x < c.x() || x > c.endX() || !visibleAt(op, obstacle, x)) continue;
                        double dy = Math.abs(g.y() - c.yAt(parameter(c, x)));
                        if (isDot && dy < .25 * g.scale()) dot = true;
                        if (!isDot && dy < 1.3 * g.scale()) sign = true;
                        continue;
                    }
                    if (g.x() > c.endX() || g.x() + 2 * radius < c.x()) continue;
                    for (int i = -4; i <= 4; i++) {
                        double u = i * .2;
                        double x = g.x() + radius * (1 + u);
                        if (x < c.x() || x > c.endX() || !visibleAt(op, obstacle, x)) continue;
                        double dy = (c.yAt(parameter(c, x)) - g.y()) / (.48 * g.scale());
                        if (u * u + dy * dy < 1) head = true;
                    }
                } else if (semantic instanceof Beam b) {
                    double first = Math.max(c.x(), Math.min(b.x(), b.endX()));
                    double last = Math.min(c.endX(), Math.max(b.x(), b.endX()));
                    if (last < first || b.endX() == b.x()) continue;
                    for (double x = first; x <= last; x += .1) {
                        if (!visibleAt(op, obstacle, x)) continue;
                        double edge = b.y() + (x - b.x()) * (b.endY() - b.y()) / (b.endX() - b.x());
                        double distance = (c.yAt(parameter(c, x)) - edge) / b.thickness();
                        if (distance >= 0 && distance <= 1) beam = true;
                    }
                }
            }
            if (dot) counts.dots++;
            if (sign) counts.signs++;
            if (rule) counts.rules++;
            if (head) counts.heads++;
            if (stem) counts.stems++;
            if (beam) counts.beams++;
            if (head || stem || beam) counts.any++;
        }
    }

    private static boolean visibleAt(Ink curve, Ink obstacle, double x) {
        return Scene.visibleAt(curve, x) && Scene.visibleAt(obstacle, x);
    }

    private static double parameter(Curve c, double x) {
        double low = 0, high = 1;
        for (int i = 0; i < 14; i++) {
            double mid = (low + high) / 2;
            if (c.xAt(mid) < x) low = mid;
            else high = mid;
        }
        return (low + high) / 2;
    }
}

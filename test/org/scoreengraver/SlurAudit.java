package org.scoreengraver;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import static org.scoreengraver.Scene.*;

/** Sample the slur centreline against notehead interiors, stem shafts and beam polygons. */
public final class SlurAudit {
    private static final class Counts {
        int total, heads, stems, beams, any, reversals, tall;
    }

    public static void main(String[] args) throws Exception {
        Counts counts = new Counts();
        for (String path : Files.readAllLines(Path.of(args[0]))) {
            if (path.isBlank()) continue;
            var score = ScoreFiles.read(Path.of(path));
            if (args.length == 2 && args[1].equals("--pages")) {
                var layout = Layout.prepare(score, score.paper());
                int before = counts.total;
                for (var page : layout.pages()) check(page.scene(), counts);
                if (counts.total - before != expectedSegments(score, layout))
                    throw new AssertionError("Rendered slur count differs from imported endpoints");
            } else check(Layout.engrave(score, Layout.DEFAULT_WIDTH), counts);
        }
        System.out.printf("%d slurs, %d intersecting (%d heads, %d stems, %d beams)%n",
                counts.total, counts.any, counts.heads, counts.stems, counts.beams);
        System.out.printf("%d curvature reversals, %d arches taller than half their span%n",
                counts.reversals, counts.tall);
        if (counts.reversals + counts.tall + counts.any > 0 || counts.total == 0) throw new AssertionError("Slur audit failed");
    }

    // Count starts plus each active slur at a system boundary independently of curve fitting.
    private static int expectedSegments(Score score, Layout.Prepared layout) {
        int expected = 0;
        for (var staff : score.staves()) {
            int open = 0;
            for (var system : layout.boxes()) {
                expected += open;
                for (var bar : staff.subList(system.first(), system.end()))
                    for (var event : bar.events())
                        for (var endpoint : event.style().endpoints()) {
                            if (endpoint.kind() != Score.CurveKind.SLUR) continue;
                            if (endpoint.start()) {
                                open++;
                                expected++;
                            } else open--;
                        }
                if (open < 0) throw new AssertionError("Slur ends before start");
            }
            if (open != 0) throw new AssertionError("Unbalanced slur endpoints");
        }
        return expected;
    }

    static boolean clear(Scene scene) {
        Counts counts = new Counts();
        check(scene, counts);
        return counts.total > 0 && counts.any + counts.reversals + counts.tall == 0;
    }

    private static void check(Scene scene, Counts counts) {
        List<Ink> obstacles = new ArrayList<>();
        for (Ink op : scene.ink()) {
            if (op instanceof Glyph g && Notehead.radius(g.code()) > 0
                    || op instanceof Line l && l.x() == l.endX() && l.thickness() <= .12
                    || op instanceof Beam) obstacles.add(op);
        }
        for (Ink op : scene.ink()) {
            if (!(op instanceof Curve c) || c.kind() != Score.CurveKind.SLUR) continue;
            counts.total++;
            // Opposite turns at the two control points imply an inflection.
            double span = c.endX() - c.x(), middle = span - 2 * c.arm();
            double shoulderDelta = c.rightY() - c.leftY();
            double turnIn = c.arm() * shoulderDelta - middle * (c.leftY() - c.y());
            double turnOut = middle * (c.endY() - c.rightY()) - c.arm() * shoulderDelta;
            if (turnIn * turnOut < -1e-8) counts.reversals++;
            double height = Math.abs(c.yAt(.5) - (c.y() + c.endY()) / 2);
            if (height > .5 * span) counts.tall++;
            boolean head = false, stem = false, beam = false;
            for (Ink obstacle : obstacles) {
                if (obstacle instanceof Line l) {
                    if (l.x() <= c.x() || l.x() >= c.endX()) continue;
                    double y = c.yAt(parameter(c, l.x()));
                    if (y >= Math.min(l.y(), l.endY()) && y <= Math.max(l.y(), l.endY())) stem = true;
                } else if (obstacle instanceof Glyph g) {
                    double radius = Notehead.radius(g.code()) * g.scale();
                    if (g.x() > c.endX() || g.x() + 2 * radius < c.x()) continue;
                    for (int i = -4; i <= 4; i++) {
                        double u = i * .2;
                        double x = g.x() + radius * (1 + u);
                        if (x < c.x() || x > c.endX()) continue;
                        double dy = (c.yAt(parameter(c, x)) - g.y()) / (.48 * g.scale());
                        if (u * u + dy * dy < 1) head = true;
                    }
                } else if (obstacle instanceof Beam b) {
                    double first = Math.max(c.x(), Math.min(b.x(), b.endX()));
                    double last = Math.min(c.endX(), Math.max(b.x(), b.endX()));
                    if (last < first || b.endX() == b.x()) continue;
                    for (double x = first; x <= last; x += .1) {
                        double edge = b.y() + (x - b.x()) * (b.endY() - b.y()) / (b.endX() - b.x());
                        double distance = (c.yAt(parameter(c, x)) - edge) / b.thickness();
                        if (distance >= 0 && distance <= 1) beam = true;
                    }
                }
            }
            if (head) counts.heads++;
            if (stem) counts.stems++;
            if (beam) counts.beams++;
            if (head || stem || beam) counts.any++;
        }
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

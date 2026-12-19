package org.scoreengraver;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.scoreengraver.Notation.Stem;
import static org.scoreengraver.Scene.*;

/** Solve the beam corridor between opposing stems as staff positions become final. */
final class CrossBeams {
    private record Key(int bar, Score.BeamLink link) {}
    private record Placed(int staff, double top, Stem stem) {
        double limit(double shift) {
            int side = stem.direction();
            return stem.edge(side) + shift - side * (2.35 + .78 * (Notation.levels(stem) - 1)) * stem.size();
        }
    }
    private final Map<Key, List<Placed>> groups = new LinkedHashMap<>();

    void add(int bar, int staff, double top, Stem stem) {
        var key = new Key(bar, stem.note().style().bridge());
        groups.computeIfAbsent(key, k -> new ArrayList<>()).add(new Placed(staff, top, stem));
    }

    double clearance(int staff, double[] tops) {
        double extra = 0;
        for (var group : groups.values()) {
            double above = Double.NEGATIVE_INFINITY;
            for (Placed p : group) {
                if (p.staff < staff && p.stem.direction() < 0)
                    above = Math.max(above, p.limit(tops[p.staff] - p.top));
                if (p.staff == staff && p.stem.direction() > 0)
                    extra = Math.max(extra, above - p.limit(0));
            }
        }
        return extra;
    }

    void draw(List<Ink> ink, double[] tops) {
        for (var group : groups.values()) {
            double above = Double.NEGATIVE_INFINITY, below = Double.POSITIVE_INFINITY;
            List<Stem> stems = new ArrayList<>();
            for (Placed p : group) {
                Stem s = p.stem;
                double dy = tops[p.staff] - p.top;
                if (s.direction() < 0) above = Math.max(above, p.limit(dy));
                else below = Math.min(below, p.limit(dy));
                stems.add(new Stem(s.x(), s.high() + dy, s.low() + dy, s.direction(), s.size(), s.note(), s.division()));
            }
            stems.sort(Comparator.comparingDouble(Stem::x));
            double center = (above + below) / 2;
            // A TAB staff can render its own rhythm or suppress stems entirely.
            if (!Double.isFinite(center)) {
                Notation.flush(ink, stems, tops[group.get(0).staff]);
                continue;
            }
            for (Stem s : stems)
                ink.add(new Line(s.axis(), s.edge(-s.direction()), s.axis(), center, .12 * s.size()));
            Notation.drawBeams(ink, stems, 1, stems.get(0).axis(), 0, center - .25 * stems.get(0).size());
        }
        groups.clear();
    }
}

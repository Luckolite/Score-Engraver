package org.scoreengraver;

import java.util.TreeSet;
import static org.scoreengraver.Score.Time;
import static org.scoreengraver.SystemLayout.StaffDisplay;

/** Physical rule-to-rule clearance for adjacent staves whose sizes or profiles change within a system. */
final class StaffGapGeometry {
    private record Extent(double top, double bottom) {}

    private StaffGapGeometry() {}

    static boolean varies(Score score, int staff, int first, int end) {
        var layout = score.systemLayout();
        var bars = score.staves().get(staff);
        for (int measure = first; measure < end; measure++) {
            var bar = bars.get(measure);
            if (bar.hasLineChanges()) return true;
            if (measure == first) continue;
            var previous = bars.get(measure - 1);
            if (bar.lines() != previous.lines() || bar.ruleSpacing() != previous.ruleSpacing()
                    || bar.ruleInset() != previous.ruleInset()
                    || !bar.lineRulesAt(Time.ZERO, layout.rulesAt(staff, measure)).equals(
                    previous.lineRulesAt(Time.ZERO, layout.rulesAt(staff, measure - 1)))) return true;
        }
        return false;
    }

    /** Minimum lower staff origin relative to the upper origin before adding the requested gap. */
    static double offset(Score score, StaffSections sections, int above, int below, int first, int end) {
        double shared = Double.NEGATIVE_INFINITY;
        double upperBottom = Double.NEGATIVE_INFINITY, lowerTop = Double.POSITIVE_INFINITY;
        for (int measure = first; measure < end; measure++) {
            Time duration = score.measureDuration(measure);
            var boundaries = new TreeSet<Time>();
            boundaries.add(Time.ZERO);
            addBoundaries(score, sections, above, measure, duration, boundaries);
            addBoundaries(score, sections, below, measure, duration, boundaries);
            for (Time time : boundaries) {
                Extent upper = extent(score, above, measure, time);
                Extent lower = extent(score, below, measure, time);
                boolean upperReserved = reserves(score, sections, above, measure, time);
                boolean lowerReserved = reserves(score, sections, below, measure, time);
                if (upperReserved) upperBottom = Math.max(upperBottom, upper.bottom);
                if (lowerReserved) lowerTop = Math.min(lowerTop, lower.top);
                if (upperReserved && lowerReserved) shared = Math.max(shared, upper.bottom - lower.top);
            }
        }
        if (Double.isFinite(shared)) return shared;
        // A pair with disjoint visible intervals still has two stable row origins.
        if (!Double.isFinite(upperBottom)) upperBottom = extent(score, above, first, Time.ZERO).bottom;
        if (!Double.isFinite(lowerTop)) lowerTop = extent(score, below, first, Time.ZERO).top;
        return upperBottom - lowerTop;
    }

    private static void addBoundaries(Score score, StaffSections sections, int staff, int measure, Time duration,
                                      TreeSet<Time> boundaries) {
        var bar = score.staves().get(staff).get(measure);
        boundaries.addAll(bar.lineProfiles().headMap(duration, false).keySet());
        boundaries.addAll(bar.signatures().headMap(duration, false).keySet());
        boundaries.addAll(score.systemLayout().staffSizeChanges(staff, measure).headMap(duration, false).keySet());
        if (sections.timed(staff)) for (var run : sections.runs(staff, measure)) {
            if (run.from().compareTo(duration) < 0) boundaries.add(run.from());
        }
    }

    private static boolean reserves(Score score, StaffSections sections, int staff, int measure, Time time) {
        return sections.prints(staff, measure, time) || StaffSections.authored(score)
                && score.systemLayout().displayAt(staff, measure, time) == StaffDisplay.CUTAWAY;
    }

    private static Extent extent(Score score, int staff, int measure, Time time) {
        var bar = score.staves().get(staff).get(measure);
        var edge = StaffBoundaryProfile.at(score, staff, measure, time);
        var rules = bar.lineRulesAt(time, score.systemLayout().rulesAt(staff, measure));
        int count = bar.linesAt(time);
        int first = 0, last = count - 1;
        if (!rules.invisible() && !rules.widths().isEmpty()) {
            while (first < count && rules.width(count - first, 1) == 0) first++;
            while (last >= 0 && rules.width(count - last, 1) == 0) last--;
            // Retain the virtual rule grid when every row is explicitly blank.
            if (first > last) { first = 0; last = count - 1; }
        }
        double spacing = bar.ruleSpacing() * edge.unit();
        return new Extent(edge.top() + first * spacing, edge.top() + last * spacing);
    }
}

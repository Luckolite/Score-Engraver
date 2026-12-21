package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Score.*;

/** Intersection of written staff visibility and line-profile boundaries. */
final class StaffLineRuns {
    record Run(Time from, Time to) {}

    private StaffLineRuns() {}

    static List<Run> printed(Bar bar, List<TimedStaffDisplay.Run> visibility) {
        var result = new ArrayList<Run>();
        for (var display : visibility) {
            if (display.display() != SystemLayout.StaffDisplay.SHOW) continue;
            Time from = display.from();
            for (Time change : bar.lineProfiles().subMap(from, false, display.to(), false).keySet()) {
                result.add(new Run(from, change));
                from = change;
            }
            result.add(new Run(from, display.to()));
        }
        return result;
    }

    private record RuleKey(double y, double width, StrokePattern stroke, int color) {}

    /** Identical rules continue through adjacent profile runs without duplicate end strokes. */
    static void joinAdjacent(List<Ink> rules) {
        var result = new ArrayList<Ink>();
        var latest = new HashMap<RuleKey, Integer>();
        for (Ink item : rules) {
            Line line = (Line) item;
            var key = new RuleKey(line.y(), line.thickness(), line.stroke(), line.argb());
            Integer index = latest.get(key);
            if (index != null) {
                Line previous = (Line) result.get(index);
                if (Math.abs(previous.endX() - line.x()) <= 1e-8) {
                    result.set(index, new Line(previous.x(), previous.y(), line.endX(), line.endY(), line.thickness(),
                            line.role(), line.stroke(), line.argb()));
                    continue;
                }
            }
            latest.put(key, result.size());
            result.add(line);
        }
        rules.clear();
        rules.addAll(result);
    }
}
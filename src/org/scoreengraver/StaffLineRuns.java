package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Score.*;

/** Intersection of written staff visibility and line-profile boundaries. */
final class StaffLineRuns {
    record Run(Time from, Time to) {}
    record ScaledRun(Time from, Time to, double size) {}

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

    /** Printed rule intervals intersect the line profile, visibility and actual magnification. */
    static List<ScaledRun> printed(Bar bar, List<TimedStaffDisplay.Run> visibility,
                                   List<TimedStaffSize.Run> sizes) {
        var result = new ArrayList<ScaledRun>();
        int sizeIndex = 0;
        for (Run printed : printed(bar, visibility)) {
            while (sizeIndex < sizes.size() && sizes.get(sizeIndex).to().compareTo(printed.from()) <= 0)
                sizeIndex++;
            for (int i = sizeIndex; i < sizes.size(); i++) {
                var scale = sizes.get(i);
                if (scale.from().compareTo(printed.to()) >= 0) break;
                Time from = printed.from().compareTo(scale.from()) >= 0 ? printed.from() : scale.from();
                Time to = printed.to().compareTo(scale.to()) <= 0 ? printed.to() : scale.to();
                result.add(new ScaledRun(from, to, scale.size()));
            }
        }
        return result;
    }

    /** Maximum physical staff height, including changes to the line count within each size run. */
    static double maxHeight(Bar bar, List<TimedStaffSize.Run> sizes) {
        double height = 0;
        for (var size : sizes) {
            double raw = bottom(bar, size.from());
            for (Time change : bar.lineProfiles().subMap(size.from(), false, size.to(), false).keySet())
                raw = Math.max(raw, bottom(bar, change));
            for (Time change : bar.signatures().subMap(size.from(), false, size.to(), false).keySet())
                raw = Math.max(raw, bottom(bar, change));
            height = Math.max(height, raw * size.size());
        }
        return height;
    }

    private static double bottom(Bar bar, Time time) {
        double rules = bar.ruleInsetAt(time) + (bar.linesAt(time) - 1) * bar.ruleSpacing();
        return Math.max(bar.heightAt(time), rules);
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
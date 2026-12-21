package org.scoreengraver;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import static org.scoreengraver.Score.Time;

/** Source-authored submeasure staff magnification, independently of staff line count and visibility. */
public record TimedStaffSize(Map<Integer, NavigableMap<Integer, NavigableMap<Time, Double>>> changes) {
    static final TimedStaffSize EMPTY = new TimedStaffSize(Map.of());

    public TimedStaffSize {
        var staffs = new HashMap<Integer, NavigableMap<Integer, NavigableMap<Time, Double>>>();
        changes.forEach((staff, bars) -> {
            if (staff < 0) throw new IllegalArgumentException("Invalid staff index");
            var track = new TreeMap<Integer, NavigableMap<Time, Double>>();
            bars.forEach((bar, times) -> {
                if (bar < 0) throw new IllegalArgumentException("Invalid measure index");
                var copy = new TreeMap<Time, Double>();
                times.forEach((time, size) -> {
                    if (time.compareTo(Time.ZERO) <= 0 || !(size > 0) || !Double.isFinite(size))
                        throw new IllegalArgumentException("Invalid timed staff size");
                    copy.put(time, size);
                });
                if (!copy.isEmpty()) track.put(bar, Collections.unmodifiableNavigableMap(copy));
            });
            if (!track.isEmpty()) staffs.put(staff, Collections.unmodifiableNavigableMap(track));
        });
        changes = Map.copyOf(staffs);
    }

    /** Half-open local interval in which the written staff size is constant. */
    record Run(Time from, Time to, double size) {}

    boolean isEmpty() { return changes.isEmpty(); }
    boolean hasStaff(int staff) { return changes.containsKey(staff); }
    boolean hasChange(int measure) {
        for (var track : changes.values()) if (track.containsKey(measure)) return true;
        return false;
    }

    NavigableMap<Time, Double> atMeasure(int staff, int bar) {
        var track = changes.get(staff);
        var times = track == null ? null : track.get(bar);
        return times == null ? Collections.emptyNavigableMap() : times;
    }

    double at(int staff, int bar, Time time, NavigableMap<Integer, Double> opening) {
        return lookup(staff, bar, time, opening, false);
    }

    double beforeEnd(int staff, int bar, Time end, NavigableMap<Integer, Double> opening) {
        return lookup(staff, bar, end, opening, true);
    }

    private double lookup(int staff, int bar, Time time, NavigableMap<Integer, Double> opening,
                          boolean strict) {
        var initial = opening == null ? null : opening.floorEntry(bar);
        var track = changes.get(staff);
        var measure = track == null ? null : track.floorEntry(bar);
        if (measure != null && measure.getKey() == bar) {
            var local = strict ? measure.getValue().lowerEntry(time) : measure.getValue().floorEntry(time);
            if (local != null) return local.getValue();
            measure = track.lowerEntry(bar);
        }
        if (measure != null && (initial == null || measure.getKey() >= initial.getKey()))
            return measure.getValue().lastEntry().getValue();
        return initial == null ? 1 : initial.getValue();
    }

    List<Run> runs(int staff, int bar, Time duration, NavigableMap<Integer, Double> opening) {
        if (duration.compareTo(Time.ZERO) <= 0) return List.of();
        var result = new ArrayList<Run>();
        double current = at(staff, bar, Time.ZERO, opening);
        Time start = Time.ZERO;
        for (var change : atMeasure(staff, bar).headMap(duration, false).entrySet()) {
            if (change.getValue() == current) continue;
            result.add(new Run(start, change.getKey(), current));
            start = change.getKey();
            current = change.getValue();
        }
        result.add(new Run(start, duration, current));
        return List.copyOf(result);
    }
}

package org.scoreengraver;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.function.IntFunction;
import static org.scoreengraver.Score.Time;
import static org.scoreengraver.SystemLayout.StaffDisplay;

/** Authored submeasure display changes, independent from score timing and playback. */
public record TimedStaffDisplay(Map<Integer, NavigableMap<Position, StaffDisplay>> changes) {
    public record Position(int measure, Time time) implements Comparable<Position> {
        public Position {
            if (measure < 0 || time.compareTo(Time.ZERO) < 0)
                throw new IllegalArgumentException("Invalid staff display position");
        }

        @Override public int compareTo(Position other) {
            int comparison = Integer.compare(measure, other.measure);
            return comparison == 0 ? time.compareTo(other.time) : comparison;
        }
    }

    /** Half-open interval; a change at the right edge belongs to the following run. */
    public record Run(Time from, Time to, StaffDisplay display) {
        public Run {
            if (from.compareTo(to) >= 0) throw new IllegalArgumentException("Empty staff display interval");
            java.util.Objects.requireNonNull(display);
        }
    }

    static final TimedStaffDisplay EMPTY = new TimedStaffDisplay(Map.of());
    public TimedStaffDisplay {
        var copy = new HashMap<Integer, NavigableMap<Position, StaffDisplay>>();
        changes.forEach((staff, track) -> {
            if (staff < 0) throw new IllegalArgumentException("Invalid staff index");
            for (var position : track.keySet()) {
                if (position.time().equals(Time.ZERO))
                    throw new IllegalArgumentException("Measure-opening display belongs to the measure track");
            }
            if (!track.isEmpty()) copy.put(staff, Collections.unmodifiableNavigableMap(new TreeMap<>(track)));
        });
        changes = Map.copyOf(copy);
    }

    /** Same event-time basis used by the horizontal measure grid. */
    static Time measureDuration(Score score, int measure) {
        Time end = Time.ZERO;
        for (var staff : score.staves()) {
            var bar = staff.get(measure);
            if (bar.repeat() != null && bar.opening().meter().duration().compareTo(end) > 0)
                end = bar.opening().meter().duration();
            for (var event : bar.events()) {
                Time finish = event.onset().plus(event.duration());
                if (finish.compareTo(end) > 0) end = finish;
            }
        }
        if (end.equals(Time.ZERO)) end = score.staves().get(0).get(measure).opening().meter().duration();
        return end;
    }

    boolean isEmpty() { return changes.isEmpty(); }
    boolean hasStaff(int staff) { return changes.containsKey(staff); }

    boolean hasChange(int measure) {
        for (var track : changes.values()) {
            var next = track.ceilingKey(new Position(measure, Time.ZERO));
            if (next != null && next.measure() == measure) return true;
        }
        return false;
    }

    StaffDisplay at(int staff, int measure, Time time, NavigableMap<Integer, StaffDisplay> opening) {
        var track = changes.get(staff);
        var previous = track == null ? null : track.floorEntry(new Position(measure, time));
        return latest(opening, measure, previous);
    }

    /** Last state strictly before a measure's end, even with an authored end-time change. */
    StaffDisplay beforeEnd(int staff, int measure, Time duration, NavigableMap<Integer, StaffDisplay> opening) {
        var track = changes.get(staff);
        var previous = track == null ? null : track.lowerEntry(new Position(measure, duration));
        return latest(opening, measure, previous);
    }

    private static StaffDisplay latest(NavigableMap<Integer, StaffDisplay> opening, int measure,
                                       Map.Entry<Position, StaffDisplay> previous) {
        var initial = opening == null ? null : opening.floorEntry(measure);
        if (previous != null && (initial == null || previous.getKey().measure() >= initial.getKey()))
            return previous.getValue();
        return initial == null ? StaffDisplay.SHOW : initial.getValue();
    }

    List<Run> runs(int staff, int measure, Time duration, NavigableMap<Integer, StaffDisplay> opening) {
        if (duration.compareTo(Time.ZERO) <= 0) return List.of();
        var track = changes.get(staff);
        var display = at(staff, measure, Time.ZERO, opening);
        if (track == null) return List.of(new Run(Time.ZERO, duration, display));
        var within = track.subMap(new Position(measure, Time.ZERO), false, new Position(measure, duration), false);
        if (within.isEmpty()) return List.of(new Run(Time.ZERO, duration, display));
        var result = new ArrayList<Run>();
        Time start = Time.ZERO;
        for (var entry : within.entrySet()) {
            if (entry.getValue() == display) continue;
            Time end = entry.getKey().time();
            result.add(new Run(start, end, display));
            start = end;
            display = entry.getValue();
        }
        result.add(new Run(start, duration, display));
        return List.copyOf(result);
    }

    /** Any visible time needs the staff; otherwise reserve space only for cutaways. */
    StaffDisplay coverage(int staff, int first, int end, NavigableMap<Integer, StaffDisplay> opening,
                          IntFunction<Time> duration) {
        StaffDisplay result = StaffDisplay.HIDE;
        for (int measure = first; measure < end; measure++) {
            for (Run run : runs(staff, measure, duration.apply(measure), opening)) {
                if (run.display() == StaffDisplay.SHOW) return StaffDisplay.SHOW;
                if (run.display() == StaffDisplay.CUTAWAY) result = StaffDisplay.CUTAWAY;
            }
        }
        return result;
    }
}

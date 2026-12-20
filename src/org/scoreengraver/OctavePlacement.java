package org.scoreengraver;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import static org.scoreengraver.Score.*;

/** Route a complete octave bracket with its written voice, after pitches are resolved. */
final class OctavePlacement {
    private record Track(int bar, String voice) {}
    private final Map<Track, Integer> origins = new HashMap<>();

    void moved(int bar, String voice, int staff) {
        origins.put(new Track(bar, voice), staff);
    }

    private record Endpoint(int bar, Direction direction) {
        boolean after(int index, Time time) {
            return bar > index || bar == index && direction.time().compareTo(time) > 0;
        }
    }

    void apply(List<List<Bar>> staves) {
        if (origins.isEmpty()) return;
        for (int staff = 0; staff < staves.size(); staff++) {
            var bars = staves.get(staff);
            var ends = new ArrayList<Endpoint>();
            for (int bar = 0; bar < bars.size(); bar++) {
                for (Direction d : bars.get(bar).directions())
                    if (d.mark() == Mark.OCTAVE || d.mark() == Mark.OCTAVE_END)
                        ends.add(new Endpoint(bar, d));
            }
            ends.sort(Comparator.comparingInt(Endpoint::bar).thenComparing(e -> e.direction.time()));
            for (int i = 1; i < ends.size(); i++) {
                Endpoint start = ends.get(i - 1), stop = ends.get(i);
                if (start.direction.mark() != Mark.OCTAVE || stop.direction.mark() != Mark.OCTAVE_END) continue;
                int target = destination(staves, staff, start, stop);
                if (target < 0) continue;
                transfer(bars, staves.get(target), start);
                transfer(bars, staves.get(target), stop);
            }
        }
    }

    private int destination(List<List<Bar>> staves, int source, Endpoint start, Endpoint stop) {
        int destination = -1;
        for (int staff = 0; staff < staves.size(); staff++) {
            var bars = staves.get(staff);
            boolean local = false, moved = false;
            for (int i = start.bar; i <= stop.bar && i < bars.size(); i++) {
                for (Event e : bars.get(i).events()) {
                    if (!e.visible() || e.step() == null || e.style().unpitched()
                            || start.after(i, e.onset()) || !stop.after(i, e.onset())) continue;
                    if (staff == source) return -1;
                    if (origins.getOrDefault(new Track(i, e.voice()), -1) == source) moved = true;
                    else local = true;
                }
            }
            if (!moved) continue;
            // Mixed hands or another bracket make the intended staff ambiguous.
            if (local || destination >= 0 || stop.bar >= bars.size()) return -1;
            int active = 0;
            for (int i = 0; i <= stop.bar; i++) {
                for (Direction d : bars.get(i).directions()) {
                    if (d.mark() != Mark.OCTAVE && d.mark() != Mark.OCTAVE_END) continue;
                    if (start.after(i, d.time())) active += d.mark() == Mark.OCTAVE ? 1 : -1;
                    else if (stop.after(i, d.time()) || i == stop.bar && d.time().equals(stop.direction.time())) return -1;
                }
            }
            if (active != 0) return -1;
            destination = staff;
        }
        return destination;
    }

    private static void transfer(List<Bar> from, List<Bar> to, Endpoint end) {
        var source = new ArrayList<>(from.get(end.bar).directions());
        var target = new ArrayList<>(to.get(end.bar).directions());
        source.remove(end.direction);
        target.add(end.direction);
        from.set(end.bar, from.get(end.bar).withDirections(source));
        to.set(end.bar, to.get(end.bar).withDirections(target));
    }
}

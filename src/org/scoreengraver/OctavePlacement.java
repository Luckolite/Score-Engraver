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

    private record Open(Endpoint start, List<Endpoint> continuations) {}

    void apply(List<List<Bar>> staves) {
        if (origins.isEmpty()) return;
        for (int staff = 0; staff < staves.size(); staff++) {
            var bars = staves.get(staff);
            var ends = new ArrayList<Endpoint>();
            for (int bar = 0; bar < bars.size(); bar++) {
                for (Direction d : bars.get(bar).directions())
                    if (d.octaveSpan() != null)
                        ends.add(new Endpoint(bar, d));
            }
            ends.sort(Comparator.comparingInt(Endpoint::bar).thenComparing(e -> e.direction.time()));
            var open = new HashMap<OctaveSpan.Key, Open>();
            for (Endpoint end : ends) {
                var key = end.direction.octaveSpan().key();
                if (end.direction.mark() == Mark.OCTAVE) {
                    open.put(key, new Open(end, new ArrayList<>()));
                    continue;
                }
                var matched = OctaveSpan.matching(open, key);
                if (matched == null) continue;
                if (end.direction.mark() == Mark.OCTAVE_CONTINUE) {
                    open.get(matched).continuations.add(end);
                    continue;
                }
                Open span = open.remove(matched);
                int target = destination(staves, staff, span.start, end);
                if (target < 0) continue;
                transfer(bars, staves.get(target), span.start);
                for (var continuation : span.continuations) transfer(bars, staves.get(target), continuation);
                transfer(bars, staves.get(target), end);
            }
        }
    }

    private int destination(List<List<Bar>> staves, int source, Endpoint start, Endpoint stop) {
        if (start.direction.systemRelation() != SystemRelation.NONE) return -1;
        var placement = start.direction.placement();
        if (placement.staffY() != null && !placement.automatic()
                || start.direction.octave().nativeSegments().stream().anyMatch(OctaveStyle.NativeSegment::authoredStaff)) return -1;
        int destination = -1;
        for (int staff = 0; staff < staves.size(); staff++) {
            var bars = staves.get(staff);
            boolean local = false, moved = false;
            for (int i = start.bar; i <= stop.bar && i < bars.size(); i++) {
                for (Event e : bars.get(i).events()) {
                    if (!e.visible() || e.step() == null || e.style().unpitched()
                            || !start.direction.octaveSpan().appliesTo(e.voice()) || start.after(i, e.onset()) || !stop.after(i, e.onset())) continue;
                    if (staff == source) return -1;
                    if (origins.getOrDefault(new Track(i, e.voice()), -1) == source) moved = true;
                    else local = true;
                }
            }
            if (!moved) continue;
            // Mixed hands or another bracket make the intended staff ambiguous.
            if (local || destination >= 0 || stop.bar >= bars.size()) return -1;
            var active = new HashMap<OctaveSpan.Key, OctaveSpan>();
            for (int i = 0; i <= stop.bar; i++) {
                var directions = bars.get(i).directions().stream().filter(d -> d.octaveSpan() != null)
                        .sorted(Comparator.comparing(Direction::time)).collect(JavaCompat.immutableList());
                for (Direction d : directions) {
                    OctaveSpan span = d.octaveSpan();
                    if (d.mark() == Mark.OCTAVE_CONTINUE) continue;
                    if (!start.after(i, d.time())) {
                        if (stop.after(i, d.time()) || i == stop.bar && d.time().equals(stop.direction.time())) {
                            if (d.mark() == Mark.OCTAVE && overlaps(start.direction.octaveSpan(), span)) return -1;
                        }
                        continue;
                    }
                    if (d.mark() == Mark.OCTAVE) active.put(span.key(), span);
                    else {
                        var matched = OctaveSpan.matching(active, span.key());
                        if (matched != null) active.remove(matched);
                    }
                }
            }
            if (active.values().stream().anyMatch(span -> overlaps(start.direction.octaveSpan(), span))) return -1;
            destination = staff;
        }
        return destination;
    }

    private static boolean overlaps(OctaveSpan a, OctaveSpan b) {
        return a.voice().isEmpty() || b.voice().isEmpty() || a.voice().equals(b.voice());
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

package org.scoreengraver;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.NavigableMap;
import java.util.TreeMap;
import static org.scoreengraver.Score.*;

/** Persistent octave scopes, evaluated in musical time even when voices are serialized separately. */
final class OctaveTrack {
    private final LinkedHashMap<OctaveSpan.Key, OctaveSpan> active = new LinkedHashMap<>();
    private final NavigableMap<Time, List<OctaveSpan>> timeline = new TreeMap<>();

    boolean prepare(List<Direction> directions) {
        timeline.clear();
        var endpoints = new ArrayList<Direction>();
        for (Direction d : directions) if (d.octaveSpan() != null && d.mark() != Mark.OCTAVE_CONTINUE) endpoints.add(d);
        endpoints.sort(Comparator.comparing(Direction::time));
        boolean shifted = !active.isEmpty() || !endpoints.isEmpty();
        timeline.put(Time.ZERO, List.copyOf(active.values()));
        for (Direction d : endpoints) {
            var shift = d.octaveSpan();
            var key = shift.key();
            if (d.mark() == Mark.OCTAVE) {
                active.put(key, shift);
            } else {
                var matching = OctaveSpan.matching(active, key);
                if (matching != null) active.remove(matching);
            }
            // Negative offsets can precede the measure opening; they still affect its first note.
            Time at = d.time().compareTo(Time.ZERO) < 0 ? Time.ZERO : d.time();
            timeline.put(at, List.copyOf(active.values()));
        }
        return shifted;
    }

    Integer shift(Time time, String voice) {
        int offset = 0;
        boolean applies = false;
        var entry = timeline.floorEntry(time);
        if (entry == null) return null;
        for (OctaveSpan span : entry.getValue()) {
            if (!span.appliesTo(voice)) continue;
            offset += span.octaves();
            applies = true;
        }
        // A net-zero local displacement is still an explicit scope. It must
        // not accidentally pick up a shift from a voice's other staff.
        return applies ? offset : null;
    }
}

package org.scoreengraver;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import static org.scoreengraver.Score.*;

/** Keep an unusually long authored beamlet clear of the neighboring rhythmic column. */
final class BeamHookReserve {
    private BeamHookReserve() {}

    private record Attack(Chord chord, Event note, boolean division) implements BeamPath.Attack {}
    record Bearing(double before, double after) {}

    static Map<Chord, Bearing> bearings(Bar bar, List<Chord> chords) {
        if (chords.isEmpty() || !chords.get(0).event().style().beamShape().longHooks()
                || bar.tab() && bar.tabStyle().stemless()) return Map.of();
        Map<Integer, List<Attack>> groups = new LinkedHashMap<>();
        Map<Chord, Bearing> result = new IdentityHashMap<>();
        for (Chord chord : chords) {
            Event note = chord.event();
            if (note.style().placement().stemless() || !note.visible() || note.value() < 8
                    || note.style().mode() == BeamMode.SINGLE
                    || note.style().tremolo() != null && (note.style().tremolo().paired() || note.style().tremolo().kind() == Tremolo.Kind.STOP)
                    || note.step() == null && (bar.tab() || !BeamPlan.markedRest(note))) continue;
            if (note.style().bridge() != null) {
                // Cross-staff continuity is resolved across the complete ensemble after spacing.
                if (note.value() >= 16 && note.step() != null)
                    result.put(chord, bearing(bar, chord, true, true));
                continue;
            }
            groups.computeIfAbsent(chord.group(), key -> new ArrayList<>())
                    .add(new Attack(chord, note, Tuplets.division(bar, note)));
        }
        for (List<Attack> group : groups.values()) {
            if (group.size() < 2) continue;
            for (int i = group.size() - 2; i > 0; i--)
                if (group.get(i).note().step() == null) group.remove(i);
            for (int i = 0; i < group.size(); i++) {
                Attack attack = group.get(i);
                if (attack.note.step() == null || !attack.note.style().beamShape().longHooks()) continue;
                boolean before = false, after = false;
                for (int level = 1; level < BeamPath.levels(attack); level++) {
                    String segment = BeamPath.segment(group, i, level);
                    before |= segment.equals("backward hook");
                    after |= segment.equals("forward hook");
                }
                if (before || after) result.put(attack.chord, bearing(bar, attack.chord, before, after));
            }
        }
        return result;
    }

    private static Bearing bearing(Bar bar, Chord chord, boolean before, boolean after) {
        Event note = chord.stemNote(bar);
        double scale = bar.tab() ? 1 : chord.size();
        double axis = chord.origin(0) + (bar.tab() ? 0 : chord.event().style().placement().stem().x()
                + chord.direction() * Chord.stemOffset(note) * scale);
        double reach = chord.event().style().beamShape().hookLength(scale) - Chord.stemWidth(note) * scale / 2;
        return new Bearing(before ? Math.max(0, reach - axis) : 0, after ? Math.max(0, reach + axis) : 0);
    }
}

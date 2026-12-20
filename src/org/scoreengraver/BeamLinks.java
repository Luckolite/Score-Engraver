package org.scoreengraver;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import static org.scoreengraver.Score.*;

/** Preserve a beam's identity before laying out its attacks on separate staves. */
final class BeamLinks {
    private record Attack(int staff, List<Event> events, int index) {}
    private final Map<String, List<Attack>> pending = new HashMap<>();

    private Map<String, Attack> tremolos;
    private int primary;
    private int primaryStaff = -1;

    void accept(int staff, List<Event> events, boolean chord) {
        int index = events.size() - 1;
        Event e = events.get(index);
        if (!chord || primaryStaff != staff) {
            primary = index;
            primaryStaff = staff;
        }
        var mark = e.style().tremolo();
        if (mark != null && (mark.paired() || mark.kind() == Tremolo.Kind.STOP)) {
            // An inner note can carry the mark. Link its chord's shared stem.
            tremolo(new Attack(staff, events, primary), mark);
            pending.remove(e.voice());
            return;
        }
        if (chord) return;
        String beam = e.beams().isEmpty() ? "" : e.beams().get(0);
        if (beam.equals("begin")) pending.put(e.voice(), new ArrayList<>());
        List<Attack> group = pending.get(e.voice());
        if (group == null) return;
        if (BeamPlan.markedRest(e) && beam.equals("continue")) return;
        if (beam.isEmpty() || e.style().placement().stemless() || !e.visible() || e.step() == null || e.value() < 8) {
            pending.remove(e.voice());
            return;
        }
        group.add(new Attack(staff, events, index));
        if (beam.equals("end")) connect(group.get(0).staff, pending.remove(e.voice()));
    }

    private void tremolo(Attack attack, Tremolo mark) {
        Event note = attack.events.get(attack.index);
        if (note.grace() || !note.visible() || note.step() == null || note.style().placement().stemless()) return;
        if (mark.paired()) {
            if (tremolos == null) tremolos = new HashMap<>();
            tremolos.put(note.voice(), attack);
        } else if (tremolos != null) {
            Attack first = tremolos.remove(note.voice());
            if (first == null || first.staff == attack.staff) return;
            Event start = first.events.get(first.index);
            if (start.onset().plus(start.duration()).equals(note.onset()))
                connect(first.staff, List.of(first, attack));
        }
    }

    static List<Event> nativeEvents(Bar bar, int staff, int[] targets) {
        if (bar.tab() || java.util.Arrays.stream(targets).allMatch(t -> t == staff)) return bar.events();
        List<Event> events = new ArrayList<>(bar.events());
        Map<Integer, List<Attack>> groups = new HashMap<>();
        for (Chord c : Chord.plan(bar)) {
            // Chord.plan also groups native two-chord tremolos, including half and whole notes.
            if (!c.event().visible() || c.event().step() == null) continue;
            var group = groups.computeIfAbsent(c.group(), k -> new ArrayList<>());
            for (var h : c.heads()) group.add(new Attack(targets[h.index()], events, h.index()));
        }
        for (var group : groups.values()) connect(staff, group);
        return events;
    }

    private static void connect(int origin, List<Attack> group) {
        Attack first = group.get(0);
        if (group.stream().allMatch(a -> a.staff == first.staff)) return;
        int top = group.stream().mapToInt(Attack::staff).min().orElseThrow();
        BeamLink link = new BeamLink(origin, first.index);
        for (Attack a : group) {
            Event note = a.events.get(a.index);
            a.events.set(a.index, note.linked(link, a.staff == top ? -1 : 1));
        }
    }
}

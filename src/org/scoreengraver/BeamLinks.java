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

    void accept(int staff, List<Event> events) {
        int index = events.size() - 1;
        Event e = events.get(index);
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

    static List<Event> nativeEvents(Bar bar, int staff, int[] targets) {
        if (bar.tab() || java.util.Arrays.stream(targets).allMatch(t -> t == staff)) return bar.events();
        List<Event> events = new ArrayList<>(bar.events());
        Map<Integer, List<Attack>> groups = new HashMap<>();
        for (Chord c : Chord.plan(bar)) {
            if (!c.event().visible() || c.event().step() == null || c.event().value() < 8) continue;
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

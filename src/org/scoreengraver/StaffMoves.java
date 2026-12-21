package org.scoreengraver;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.xml.sax.SAXException;
import static org.scoreengraver.Score.*;

/** Move complete native attacks on the printed page without changing either voice's cursor. */
final class StaffMoves {
    private record Move(int source, int destination, int first, int end) {}
    private final Map<Integer, List<Move>> changes = new HashMap<>();

    void add(int bar, int staff, int offset, int first, int end) {
        changes.computeIfAbsent(bar, k -> new ArrayList<>()).add(new Move(staff, staff + offset, first, end));
    }

    private record TupletKey(int staff, int group) {}

    void apply(List<List<Bar>> staves) throws SAXException {
        var octaves = new OctavePlacement();
        Map<TupletKey, Map<Integer, String>> tupletRoutes = new HashMap<>();
        for (var entry : changes.entrySet()) {
            int bar = entry.getKey();
            Map<Integer, int[]> targets = new HashMap<>();
            for (Move move : entry.getValue()) {
                if (move.destination < 0 || move.destination >= staves.size()
                        || bar >= staves.get(move.destination).size()) throw new SAXException("Invalid staff move");
                for (int staff : new int[]{move.source, move.destination}) {
                    targets.computeIfAbsent(staff, s -> {
                        int[] indices = new int[staves.get(s).get(bar).events().size()];
                        java.util.Arrays.fill(indices, s);
                        return indices;
                    });
                }
                java.util.Arrays.fill(targets.get(move.source), move.first, move.end, move.destination);
            }
            Map<Integer, List<Event>> events = new HashMap<>();
            Map<Integer, List<Direction>> marks = new HashMap<>();
            var ordered = targets.keySet().stream().sorted().collect(JavaCompat.immutableList());
            for (int staff : ordered) {
                events.put(staff, new ArrayList<>());
                marks.put(staff, new ArrayList<>());
            }
            // All indices refer to the original bar, including simultaneous swaps.
            for (int staff : ordered) {
                Bar source = staves.get(staff).get(bar);
                int[] target = targets.get(staff);
                for (Tuplet tuplet : source.tuplets()) {
                    for (int i = 0; i < target.length; i++) {
                        if (target[i] == staff || !tuplet.contains(source.events().get(i))) continue;
                        var route = tupletRoutes.computeIfAbsent(new TupletKey(staff, tuplet.group()), ignored -> new HashMap<>());
                        route.put(staff, tuplet.voice());
                        route.put(target[i], staff + "/" + tuplet.voice());
                    }
                }
                var linked = BeamLinks.nativeEvents(source, staff, target);
                int[] indices = new int[target.length];
                for (int i = 0; i < target.length; i++) {
                    Event event = linked.get(i);
                    List<Event> notes = events.get(target[i]);
                    indices[i] = notes.size();
                    if (target[i] != staff) {
                        event = moved(event, staff, target[i]);
                        octaves.moved(bar, event.voice(), staff);
                    }
                    notes.add(event);
                }
                for (Direction d : source.directions()) {
                    int i = d.eventIndex();
                    if (i < 0) marks.get(staff).add(d);
                    else marks.get(target[i]).add(d.attached(indices[i]));
                }
            }
            for (int staff : ordered) {
                var bars = staves.get(staff);
                Bar old = bars.get(bar);
                bars.set(bar, new Bar(old.signatures(), old.before(), old.tabLines(),
                        events.get(staff), marks.get(staff), old.tuplets(), old.lines(), old.stretch(), old.courtesy(), old.repeat(), old.tabStyle(), old.pitchedSpacing(), old.lineProfiles()));
            }
        }
        if (!tupletRoutes.isEmpty()) {
            for (int staff = 0; staff < staves.size(); staff++) {
                List<Bar> bars = staves.get(staff);
                for (int index = 0; index < bars.size(); index++) {
                    Bar bar = bars.get(index);
                    var routed = new ArrayList<Tuplet>();
                    boolean changed = false;
                    for (Tuplet tuplet : bar.tuplets()) {
                        var voices = tupletRoutes.get(new TupletKey(staff, tuplet.group()));
                        changed |= voices != null;
                        routed.add(voices == null ? tuplet : tuplet.routed(new TupletRoute(staff, voices)));
                    }
                    if (changed) bars.set(index, new Bar(bar.signatures(), bar.before(), bar.tabLines(), bar.events(),
                            bar.directions(), routed, bar.lines(), bar.stretch(), bar.courtesy(), bar.repeat(), bar.tabStyle(), bar.pitchedSpacing(), bar.lineProfiles()));
                }
            }
        }
        octaves.apply(staves);
    }

    private static Event moved(Event note, int from, int to) {
        int stem = note.stem() == 0 ? Integer.compare(to, from) : note.stem();
        return new Event(note.onset(), note.duration(), from + "/" + note.voice(), note.step(),
                note.writtenAlteration(), note.sign(), note.value(), note.dots(), stem, note.grace(),
                note.graceIndex(), note.visible(), note.beams(), note.marks(), note.style());
    }
}

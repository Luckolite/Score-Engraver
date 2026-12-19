package org.scoreengraver;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import static org.scoreengraver.Score.*;

/** Assign stem sides and rest positions before beaming. Displace heads after beam sides are fixed. */
final class VoicePlan {
    private final Map<String, Integer> sides = new HashMap<>();

    VoicePlan(Bar bar) {
        if (bar.tab()) return;
        for (Event note : bar.events()) {
            if (note.visible() && !note.grace())
                sides.computeIfAbsent(note.voice(), voice -> voiceSide(voice, sides.size()));
        }
        if (sides.size() < 2) sides.clear();
    }

    boolean active() { return !sides.isEmpty(); }

    private static int voiceSide(String voice, int index) {
        try {
            int number = Integer.parseInt(voice);
            if (number > 0) index = number - 1;
        } catch (NumberFormatException ignored) {
            // Named MusicXML voices retain encounter order.
        }
        return index % 2 == 0 ? 1 : -1;
    }

    int direction(Event event, int fallback) {
        if (event.stem() != 0) return event.stem();
        return event.grace() ? fallback : sides.getOrDefault(event.voice(), fallback);
    }

    void resolve(Bar bar, List<Chord> chords) {
        if (sides.isEmpty()) return;
        Map<Time, List<Integer>> simultaneous = new HashMap<>();
        for (int i = 0; i < chords.size(); i++) {
            Chord chord = chords.get(i);
            Event event = chord.event();
            if (!event.visible() || event.grace()) continue;
            if (event.step() == null) chords.set(i, rest(chord, chords));
            else simultaneous.computeIfAbsent(event.onset(), t -> new ArrayList<>()).add(i);
        }
        for (var column : simultaneous.values()) {
            if (column.size() < 2) continue;
            column.sort(Comparator.comparingInt(i -> chords.get(i).direction()));
            for (int j = 1; j < column.size(); j++) {
                int index = column.get(j);
                Chord chord = chords.get(index);
                double dx = 0;
                List<Integer> shared = new ArrayList<>();
                for (int k = 0; k < j; k++) {
                    Chord prior = chords.get(column.get(k));
                    for (var a : chord.heads()) for (var b : prior.heads()) {
                        Event note = bar.events().get(a.index()), other = bar.events().get(b.index());
                        if (!note.visible() || !other.visible() || Math.abs(a.y() - b.y()) > .5) continue;
                        if (a.y() == b.y() && a.offset() == b.offset() + prior.shift()
                                && note.style().head() == other.style().head()
                                && note.alter() == other.alter() && note.value() == other.value()
                                && note.dots() == other.dots() && note.duration().equals(other.duration())
                                && chord.direction() != prior.direction()) {
                            shared.add(a.index());
                            continue;
                        }
                        double width = note.value() == 1 || other.value() == 1 ? 1.85 : 1.32;
                        dx = Math.max(dx, prior.shift() + b.offset() + width - a.offset());
                    }
                }
                if (dx != 0 || !shared.isEmpty()) chords.set(index, chord.displace(dx, shared));
            }
        }
    }

    private static Chord rest(Chord rest, List<Chord> chords) {
        Event event = rest.event();
        int side = rest.direction();
        double y = switch (event.value()) {
            case 1 -> side > 0 ? 0 : 4;
            case 4 -> 2 - 2 * side;
            default -> 2 - side;
        };
        for (Chord other : chords) {
            if (other.event().step() == null || !other.event().visible() || other.event().grace()) continue;
            if (!event.onset().equals(other.event().onset()) && event.value() != 1) continue;
            double clearance = event.value() == 4 ? 2.25 : 1.5;
            if (side > 0) y = Math.min(y, Math.floor(other.high() - clearance));
            else y = Math.max(y, Math.ceil(other.low() + clearance));
        }
        return rest.moveRest(y);
    }
}

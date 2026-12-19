package org.scoreengraver;

import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import static org.scoreengraver.Score.Event;

/** Key signature defaults apply to every octave. Local changes apply only to a written step. */
final class Accidentals {
    private Accidentals() {}

    static List<Event> resolve(List<Event> events, int fifths) {
        if (fifths < -7 || fifths > 7) throw new IllegalArgumentException("Key signature outside seven fifths");
        int[] defaults = new int[7];
        for (int i = 0; i < Math.abs(fifths); i++)
            defaults[Math.floorMod(fifths > 0 ? 3 + 4 * i : 6 - 4 * i, 7)] = Integer.signum(fifths);
        Event[] ordered = events.toArray(Event[]::new);
        Integer[] indices = new Integer[ordered.length];
        for (int i = 0; i < indices.length; i++) indices[i] = i;
        Arrays.sort(indices, Comparator.comparing((Integer i) -> ordered[i].onset())
                .thenComparingInt(i -> ordered[i].grace() ? ordered[i].graceIndex() : Integer.MAX_VALUE));
        Map<Integer, Integer> changes = new HashMap<>();
        for (int index : indices) {
            Event e = ordered[index];
            if (e.step() == null || !e.visible()) continue;
            int previous = changes.getOrDefault(e.step(), defaults[Math.floorMod(e.step(), 7)]);
            changes.put(e.step(), e.alter());
            if (previous == e.alter() || !e.accidental().isEmpty()) continue;
            String sign = switch (e.alter()) {
                case -2 -> "flat-flat";
                case -1 -> "flat";
                case 0 -> "natural";
                case 1 -> "sharp";
                case 2 -> "double-sharp";
                default -> throw new IllegalArgumentException("Unsupported alteration " + e.alter());
            };
            ordered[index] = new Event(e.onset(), e.duration(), e.voice(), e.step(), e.alter(), sign,
                    e.value(), e.dots(), e.stem(), e.grace(), e.graceIndex(), e.visible(), e.beams(), e.marks(), e.style());
        }
        return List.of(ordered);
    }
}

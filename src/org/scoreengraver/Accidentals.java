package org.scoreengraver;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import static org.scoreengraver.Score.*;

/** Key signature defaults apply to every octave. Local changes apply only to a written step. */
final class Accidentals {
    private Accidentals() {}

    /** Feed signs in vertical order so only the last pitch in each lane can conflict. */
    static final class Columns {
        private final List<Double> last = new ArrayList<>();

        double place(double y) {
            int lane = 0;
            while (lane < last.size() && Math.abs(y - last.get(lane)) < 3) lane++;
            if (lane == last.size()) last.add(y);
            else last.set(lane, y);
            return -1.88 - 1.18 * lane;
        }

        double width() { return last.isEmpty() ? 0 : 1.4 + 1.18 * (last.size() - 1); }
    }

    static List<Event> resolve(List<Event> events, NavigableMap<Time, Signature> signatures) {
        int fifths = Integer.MIN_VALUE;
        int[] defaults = new int[7];
        var timeline = signatures.entrySet().iterator();
        var next = timeline.next();
        Event[] ordered = events.toArray(Event[]::new);
        Integer[] indices = new Integer[ordered.length];
        for (int i = 0; i < indices.length; i++) indices[i] = i;
        Arrays.sort(indices, Comparator.comparing((Integer i) -> ordered[i].onset())
                .thenComparingInt(i -> ordered[i].grace() ? ordered[i].graceIndex() : Integer.MAX_VALUE));
        Map<Integer, Integer> changes = new HashMap<>();
        for (int index : indices) {
            Event e = ordered[index];
            if (e.step() == null || e.style().unpitched() || !e.visible()) continue;
            while (next != null && next.getKey().compareTo(e.onset()) <= 0) {
                int key = next.getValue().fifths();
                if (key != fifths) {
                    fifths = key;
                    changes.clear();
                    Arrays.fill(defaults, 0);
                    for (int i = 0; i < Math.abs(key); i++)
                        defaults[Math.floorMod(key > 0 ? 3 + 4 * i : 6 - 4 * i, 7)] = Integer.signum(key);
                }
                next = timeline.hasNext() ? timeline.next() : null;
            }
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
            ordered[index] = e.spelled(e.step(), sign);
        }
        return List.of(ordered);
    }
}

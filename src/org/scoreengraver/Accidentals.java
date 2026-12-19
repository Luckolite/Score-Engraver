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

    /** Signs arrive in vertical order. Reuse horizontal space once earlier signs clear. */
    static final class Columns {
        private record Slot(double y, double near, double far) {}
        private final List<Slot> active = new ArrayList<>();
        private double width;

        double place(double y, Accidental sign, double clearance) {
            // Keep the occupied intervals sorted outward from the head. A newly
            // available gap may fit a natural but not a parenthesized double flat.
            active.removeIf(slot -> Math.abs(y - slot.y) >= 3);
            double near = clearance, size = 1.18 + sign.extra();
            int i = 0;
            while (i < active.size() && near + size > active.get(i).near + 1e-9)
                near = Math.max(near, active.get(i++).far);
            double far = near + size;
            active.add(i, new Slot(y, near, far));
            width = Math.max(width, far + .22);
            return -.7 - far;
        }

        double width() { return width; }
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
            // Track pitch in integer quarter tones, including hidden signs and tied stops.
            int key = 2 * defaults[Math.floorMod(e.step(), 7)];
            int pitch = (int) (2 * e.writtenAlteration());
            if (pitch != 2 * e.writtenAlteration())
                throw new IllegalArgumentException("Unsupported alteration " + e.writtenAlteration());
            int previous = changes.getOrDefault(e.step(), key);
            boolean continuation = e.onset().equals(Time.ZERO) && !e.grace() && e.style().endpoints().stream()
                    .anyMatch(end -> end.kind() == CurveKind.TIE && !end.start());
            // An altered pitch carried over the barline does not decide the
            // spelling of the next attack. Show its sign even if it returns to the key.
            changes.put(e.step(), continuation && pitch != key ? Integer.MIN_VALUE : pitch);
            if (e.sign().display() != Accidental.Display.AUTO) continue;
            if (previous == pitch || continuation) {
                if (!e.accidental().isEmpty()) ordered[index] = e.spelled(e.step(), "");
                continue;
            }
            String sign = switch (pitch) {
                case -6 -> "triple-flat";
                case -4 -> "flat-flat";
                case -3 -> "three-quarters-flat";
                case -2 -> "flat";
                case -1 -> "quarter-flat";
                case 0 -> "natural";
                case 1 -> "quarter-sharp";
                case 2 -> "sharp";
                case 3 -> "three-quarters-sharp";
                case 4 -> "double-sharp";
                case 6 -> "triple-sharp";
                default -> throw new IllegalArgumentException("Unsupported alteration " + e.writtenAlteration());
            };
            ordered[index] = e.spelled(e.step(), sign);
        }
        return List.of(ordered);
    }
}

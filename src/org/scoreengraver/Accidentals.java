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
    private static final int AMBIGUOUS = Integer.MIN_VALUE;

    private Accidentals() {}

    private static int phase(Event note) {
        return note.grace() ? note.graceIndex() : Integer.MAX_VALUE;
    }

    private static int quarterSteps(Event note) {
        double pitch = 2 * note.writtenAlteration();
        if (pitch != (int) pitch)
            throw new IllegalArgumentException("Unsupported alteration " + note.writtenAlteration());
        return (int) pitch;
    }

    private static boolean carried(Event note) {
        return note.onset().equals(Time.ZERO) && !note.grace() && note.style().endpoints().stream()
                .anyMatch(end -> end.kind() == CurveKind.TIE && !end.start());
    }

    /** Signs arrive in vertical order. Reuse horizontal space once earlier signs clear. */
    static final class Columns {
        private record Slot(double y, double near, double far) {}
        private final List<Slot> active = new ArrayList<>();
        private double width;

        double place(double y, Accidental sign, double clearance) {
            // Keep the occupied intervals sorted outward from the head. A newly
            // available gap may fit a natural but not a parenthesized double flat.
            active.removeIf(slot -> Math.abs(y - slot.y) >= 3);
            double near = clearance, size = .18 + sign.width();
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
        KeySignature active = null;
        int[] defaults = new int[7];
        var timeline = signatures.entrySet().iterator();
        var next = timeline.next();
        Event[] ordered = events.toArray(Event[]::new);
        Integer[] indices = new Integer[ordered.length];
        int count = 0;
        for (int i = 0; i < ordered.length; i++) {
            Event note = ordered[i];
            if (note.step() != null && note.visible() && !note.style().unpitched()
                    && note.style().placement().fixedLine() == null) indices[count++] = i;
        }
        var order = Comparator.comparing((Integer i) -> ordered[i].onset())
                .thenComparingInt(i -> phase(ordered[i])).thenComparingInt(i -> ordered[i].step());
        Arrays.sort(indices, 0, count, order);
        Map<Integer, Integer> changes = new HashMap<>();
        for (int start = 0; start < count;) {
            Event e = ordered[indices[start]];
            while (next != null && next.getKey().compareTo(e.onset()) <= 0) {
                KeySignature incoming = next.getValue().key();
                if (!incoming.sameKey(active)) {
                    active = incoming;
                    int key = active.fifths();
                    changes.clear();
                    Arrays.fill(defaults, 0);
                    for (int i = 0; i < Math.abs(key); i++)
                        defaults[Math.floorMod(key > 0 ? 3 + 4 * i : 6 - 4 * i, 7)] = 2 * Integer.signum(key);
                    for (KeyStep mark : active.steps()) defaults[mark.degree()] = mark.quarterSteps();
                }
                next = timeline.hasNext() ? timeline.next() : null;
            }
            // All voices at this written pitch see the same incoming state.
            // A split unison leaves neither spelling in force for the next attack.
            int end = start + 1;
            boolean split = false;
            while (end < count && order.compare(indices[start], indices[end]) == 0) {
                Event other = ordered[indices[end++]];
                split |= other.alteration() != e.alteration() || other.writtenAlteration() != e.writtenAlteration();
            }
            int key = defaults[Math.floorMod(e.step(), 7)];
            int previous = changes.getOrDefault(e.step(), key);
            boolean attacked = false;
            boolean assigned = false;
            int pitch = quarterSteps(e);
            for (int i = start; i < end; i++) {
                int index = indices[i];
                Event note = ordered[index];
                int current = i == start ? pitch : quarterSteps(note);
                boolean continuation = carried(note);
                attacked |= !continuation;
                if (note.sign().display() != Accidental.Display.AUTO) continue;
                String name = !continuation && (split || !assigned && previous != current) ? sign(current) : "";
                assigned |= !name.isEmpty();
                if (!name.equals(note.accidental())) ordered[index] = note.spelled(note.step(), name);
            }
            // A tie alone across the barline cannot establish an altered pitch.
            changes.put(e.step(), split || !attacked && pitch != key ? AMBIGUOUS : pitch);
            start = end;
        }
        return List.of(ordered);
    }

    static String sign(int pitch) {
        return switch (pitch) {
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
            default -> throw new IllegalArgumentException("Unsupported alteration " + pitch / 2.0);
        };
    }
}

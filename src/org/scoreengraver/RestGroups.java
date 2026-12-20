package org.scoreengraver;

import java.util.List;
import java.util.TreeMap;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Score.*;

/** A printed rest can span many bars. Never discard their playback identities. */
final class RestGroups {
    private final int[] counts;

    RestGroups(Score score) {
        int size = score.staves().get(0).size();
        counts = new int[size + 1];
        for (var entry : new TreeMap<>(score.form().multipleRests()).entrySet()) {
            int first = entry.getKey(), length = entry.getValue();
            if (first < 0 || first >= size || counts[first] != 0 || length < 1 || length > size - first) continue;
            int end = first + length;
            if (!safe(score, first, end)) continue;
            counts[first] = length;
            java.util.Arrays.fill(counts, first + 1, end, -1);
        }
    }

    /** Derive display runs only when every staff has a complete measure of silence. */
    static Form infer(List<List<Bar>> staves, Form form, int minimum, java.util.Set<Integer> breaks) {
        int size = staves.get(0).size();
        if (staves.stream().anyMatch(staff -> staff.size() != size)) return form;
        var groups = new TreeMap<Integer, Integer>();
        int first = 0;
        for (int i = 0; i <= size; i++) {
            boolean silent = i < size && eligible(staves, i, true);
            if (silent && (i == first || !breaks.contains(i) && joins(staves, form, i))) continue;
            if (i - first >= minimum) groups.put(first, i - first);
            first = silent ? i : i + 1;
        }
        return new Form(form.rules(), form.forwards(), form.endings(), groups,
                form.doubleKeyWarnings(), form.doubleMeterWarnings(), form.hiddenBarlines(), form.strokes());
    }

    private static boolean safe(Score score, int first, int end) {
        for (int i = first; i < end; i++) {
            if (!eligible(score.staves(), i, false)) return false;
            if (i > first && (!joins(score.staves(), score.form(), i) || score.systemLayout().sizeChange(i))) return false;
            if (i > first && StaffSections.authored(score)) {
                for (var changes : score.systemLayout().staffDisplay().values())
                    if (changes.containsKey(i)) return false;
            }
        }
        return true;
    }

    private static boolean joins(List<List<Bar>> staves, Form form, int i) {
        if (form.at(i) != Form.Rule.SINGLE || form.forwards().contains(i)) return false;
        for (Form.Ending ending : form.endings())
            if (ending.first() == i || ending.end() == i) return false;
        for (var staff : staves) {
            Bar bar = staff.get(i);
            if (bar.before().forced() || !bar.directions().isEmpty()
                    || !bar.opening().equals(staff.get(i - 1).opening())) return false;
        }
        return true;
    }

    private static boolean eligible(List<List<Bar>> staves, int i, boolean automatic) {
        for (var staff : staves) {
            Bar bar = staff.get(i);
            if (bar.repeat() != null || bar.tab() || !bar.tuplets().isEmpty() || bar.signatures().size() != 1) return false;
            for (Direction d : bar.directions())
                if (!d.time().equals(Time.ZERO) || d.eventIndex() >= 0 || Fermata.isHold(d.mark())
                        || d.mark() == Mark.JUMP) return false;
            if (automatic && bar.events().isEmpty()) return false;
            for (Event e : bar.events()) {
                if (e.step() != null || !e.style().lyrics().isEmpty() || !e.style().endpoints().isEmpty()
                        || !e.marks().isEmpty()) return false;
                if (automatic && (!e.onset().equals(Time.ZERO) || !e.duration().equals(bar.opening().meter().duration())))
                    return false;
            }
        }
        return true;
    }

    boolean interior(int bar) { return counts[bar] < 0; }
    int count(int bar) { return counts[bar]; }

    void draw(List<Ink> ink, List<Anchor> anchors, List<Bar> bars, int staff, int first,
              double x, double top, double width) {
        int count = counts[first];
        double left = x + 1.4, right = x + width - 1.4;
        ink.add(new MultiRest(count, left, right, top + 2));
        for (int offset = 0; offset < count; offset++) {
            int bar = first + offset;
            List<Event> events = bars.get(bar).events();
            for (int j = 0; j < events.size(); j++) {
                Event e = events.get(j);
                double beat = e.onset().quarters() / bars.get(bar).opening().meter().duration().quarters();
                double position = left + (offset + .5 + beat * .5) * (right - left) / count;
                anchors.add(new Anchor(staff, bar, j, position, top + 2, top, position, 0));
            }
        }
    }
}

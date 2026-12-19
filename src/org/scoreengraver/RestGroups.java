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

    private static boolean safe(Score score, int first, int end) {
        Form form = score.form();
        for (int i = first + 1; i < end; i++) {
            if (form.at(i) != Form.Rule.SINGLE || form.forwards().contains(i)) return false;
            for (Form.Ending ending : form.endings())
                if (ending.first() == i || ending.end() == i) return false;
        }
        for (var staff : score.staves()) {
            for (int i = first; i < end; i++) {
                Bar bar = staff.get(i);
                if (bar.tab() || !bar.tuplets().isEmpty() || bar.signatures().size() != 1) return false;
                if (i > first && (bar.before() != Break.AUTO || !bar.directions().isEmpty()
                        || !bar.opening().equals(staff.get(first).opening()))) return false;
                for (Direction d : bar.directions())
                    if (!d.time().equals(Time.ZERO) || d.eventIndex() >= 0) return false;
                for (Event e : bar.events())
                    if (e.step() != null || !e.style().lyrics().isEmpty() || !e.style().endpoints().isEmpty())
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

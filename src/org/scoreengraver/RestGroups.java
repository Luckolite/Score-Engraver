package org.scoreengraver;

import java.util.List;
import java.util.TreeMap;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Score.*;

/** A printed rest can span many bars. Never discard their playback identities. */
final class RestGroups {
    private final int[] counts;
    private final MultiRestStyle style;
    private final double margin;

    RestGroups(Score score) {
        int size = score.staves().get(0).size();
        counts = new int[size + 1];
        style = score.form().restStyle();
        margin = style.margin() + score.form().strokes().light() / 2;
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
            boolean silent = i < size && !form.inlineRules().containsKey(i) && eligible(staves, i, true);
            if (silent && (i == first || !breaks.contains(i) && joins(staves, form, i))) continue;
            if (i - first >= minimum) groups.put(first, i - first);
            first = silent ? i : i + 1;
        }
        return new Form(form.rules(), form.forwards(), form.endings(), groups,
                form.doubleKeyWarnings(), form.doubleMeterWarnings(), form.hiddenBarlines(), form.strokes(), form.staffRules(), form.restStyle(), form.inlineRules());
    }

    private static boolean safe(Score score, int first, int end) {
        for (int i = first; i < end; i++) {
            if (score.form().inlineRules().containsKey(i) || !eligible(score.staves(), i, false)) return false;
            if (i > first && (!joins(score.staves(), score.form(), i) || score.systemLayout().sizeChange(i)
                    || score.systemLayout().horizontalFrames().containsKey(i))) return false;
            if (score.systemLayout().timedStaffSize().hasChange(i)
                    || StaffSections.authored(score) && score.systemLayout().timedStaffDisplay().hasChange(i))
                return false;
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
            Bar previous = staff.get(i - 1);
            if (bar.before().forced() || !bar.directions().isEmpty() || !bar.opening().equals(previous.opening())
                    || bar.lines() != previous.lines() || bar.ruleSpacing() != previous.ruleSpacing()
                    || !bar.lineRulesAt(Time.ZERO, StaffRules.DEFAULT).equals(previous.lineRulesAt(Time.ZERO, StaffRules.DEFAULT))) return false;
        }
        return true;
    }

    private static boolean eligible(List<List<Bar>> staves, int i, boolean automatic) {
        for (var staff : staves) {
            Bar bar = staff.get(i);
            if (bar.repeat() != null || bar.tab() || bar.hasLineChanges() || !bar.tuplets().isEmpty() || bar.signatures().size() != 1) return false;
            for (Direction d : bar.directions())
                if (!d.time().equals(Time.ZERO) || d.eventIndex() >= 0 || Fermata.isHold(d.mark())
                        || Navigation.closing(d.mark())) return false;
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
    double margin() { return margin; }

    double minWidth(int bar) {
        int count = counts[bar];
        double content = style.symbols(bar, count) ? style.symbolWidth(count) : 1 + style.cap();
        return Math.max(6, 2 * margin + content);
    }

    void draw(List<Ink> ink, List<Anchor> anchors, List<Bar> bars, int staff, int first,
              double x, double top, double width) {
        int count = counts[first];
        double left = x + margin, right = x + width - margin;
        var measure = bars.get(first);
        double center = top + measure.height() / 2;
        double number = top + measure.ruleInset() + style.numberPosition() - 1;
        if (measure.lines() == 1) number -= .5;
        double whole = center - Math.min(1, (measure.lines() - 1) * .5);
        ink.add(new MultiRest(count, left, right, center, number, whole, style, style.symbols(first, count)));
        for (int offset = 0; offset < count; offset++) {
            int bar = first + offset;
            List<Event> events = bars.get(bar).events();
            for (int j = 0; j < events.size(); j++) {
                Event e = events.get(j);
                double beat = e.onset().quarters() / bars.get(bar).opening().meter().duration().quarters();
                double position = left + (offset + .5 + beat * .5) * (right - left) / count;
                anchors.add(new Anchor(staff, bar, j, position, center, top, position, 0));
            }
        }
    }
}

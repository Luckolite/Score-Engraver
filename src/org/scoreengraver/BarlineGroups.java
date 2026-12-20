package org.scoreengraver;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.scoreengraver.HorizontalLayout.Grid;
import org.scoreengraver.Notation.Stem;
import static org.scoreengraver.Score.*;

/** Join written beam groups within one uninterrupted, visible staff segment. */
final class BarlineGroups {
    private static final class Run {
        final int direction;
        final List<Stem> stems = new ArrayList<>();
        final List<BeamClearance> signs = new ArrayList<>();
        int last;

        Run(int direction) { this.direction = direction; }
    }

    private final Map<Integer, Map<Integer, Run>> groups = new HashMap<>();

    static BarlineGroups plan(List<Grid> grids, List<Bar> bars, int staff, int first, int end) {
        BarlineGroups result = null;
        for (int i = first + 1; i < end; i++) {
            if (bars.get(i).tab() || bars.get(i - 1).tab()) continue;
            Grid prior = grids.get(i - 1);
            if (prior.chords().isEmpty() || grids.get(i).chords().isEmpty()) continue;
            var after = grids.get(i).chords().get(staff);
            if (after.isEmpty()) continue;
            var attacks = after.stream().filter(c -> c.event().onset().equals(Time.ZERO)
                    && eligible(c.event())).toList();
            if (attacks.isEmpty()) continue;
            for (Chord from : prior.chords().get(staff)) {
                Event a = from.event();
                var mark = a.style().tremolo();
                boolean pair = mark != null && mark.paired();
                if (!pair && a.value() < 8) continue;
                if (!eligible(a)) continue;
                for (Chord to : attacks) {
                    Event b = to.event();
                    if (!b.voice().equals(a.voice())) continue;
                    if (pair) {
                        if (!BeamPlan.endsPair(a, b) || !single(after, to)) continue;
                    } else if (!continues(a, b)) continue;
                    if (!a.onset().plus(a.duration()).equals(prior.duration())) continue;
                    if (result == null) result = new BarlineGroups();
                    result.join(i, from, to);
                    break;
                }
            }
        }
        return result;
    }

    private static boolean eligible(Event e) {
        return !e.grace() && e.visible() && e.step() != null && e.style().bridge() == null
                && !e.style().placement().stemless();
    }

    private static boolean single(List<Chord> chords, Chord target) {
        for (Chord c : chords) if (c != target && c.group() == target.group()) return false;
        return true;
    }

    private static boolean continues(Event a, Event b) {
        if (b.value() < 8 || b.style().tremolo() != null || a.style().mode() == BeamMode.SINGLE) return false;
        if (!a.beams().isEmpty() && !b.beams().isEmpty()) {
            String left = a.beams().get(0), right = b.beams().get(0);
            return (left.equals("begin") || left.equals("continue"))
                    && (right.equals("continue") || right.equals("end"));
        }
        return switch (b.style().mode()) {
            case JOIN, BREAK_SECONDARY, BREAK_TERTIARY -> true;
            default -> false;
        };
    }

    private void join(int bar, Chord from, Chord to) {
        Run run = groups.computeIfAbsent(bar - 1, k -> new HashMap<>())
                .computeIfAbsent(from.group(), k -> new Run(from.direction()));
        run.last = bar;
        groups.computeIfAbsent(bar, k -> new HashMap<>()).put(to.group(), run);
    }

    boolean includes(int bar, int id) {
        var row = groups.get(bar);
        return row != null && row.containsKey(id);
    }

    List<Chord> align(int bar, Bar measure, List<Chord> chords) {
        var row = groups.get(bar);
        if (row == null) return chords;
        Map<Integer, Integer> sides = null;
        for (Chord chord : chords) {
            Run run = row.get(chord.group());
            if (run == null || chord.direction() == run.direction) continue;
            if (sides == null) sides = new HashMap<>();
            sides.put(chord.group(), run.direction);
        }
        return sides == null ? chords : Chord.plan(measure, null, sides);
    }

    boolean collect(int bar, int id, List<Stem> stems, List<BeamClearance> signs,
                    List<Scene.Ink> ink, double top, Bar measure) {
        var row = groups.get(bar);
        Run run = row == null ? null : row.get(id);
        if (run == null) return false;
        run.stems.addAll(stems);
        run.signs.addAll(signs);
        if (run.last == bar) Notation.flush(ink, run.stems, top, run.signs, measure);
        return true;
    }
}

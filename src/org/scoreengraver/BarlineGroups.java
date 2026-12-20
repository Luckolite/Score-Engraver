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

    private record Link(int staff, Chord from, Chord to) {}

    /** Resolve endpoints once so wrapping and drawing agree on which joins exist. */
    static final class Index {
        private final Map<Integer, List<Link>> links = new HashMap<>();

        Index(List<Grid> grids, Score score) {
            for (int staff = 0; staff < score.staves().size(); staff++)
                scan(grids, score.staves().get(staff), staff);
        }

        boolean crosses(int bar) { return links.containsKey(bar); }

        BarlineGroups section(int staff, int first, int end) {
            if (links.isEmpty()) return null;
            BarlineGroups result = null;
            for (int i = first + 1; i < end; i++) {
                var row = links.get(i);
                if (row == null) continue;
                for (var link : row) {
                    if (link.staff != staff) continue;
                    if (result == null) result = new BarlineGroups();
                    result.join(i, link.from, link.to);
                }
            }
            return result;
        }

        private void scan(List<Grid> grids, List<Bar> bars, int staff) {
            for (int i = 1; i < grids.size(); i++) {
                if (bars.get(i).tab() || bars.get(i - 1).tab()) continue;
                Grid prior = grids.get(i - 1);
                if (prior.chords().isEmpty() || grids.get(i).chords().isEmpty()) continue;
                var after = grids.get(i).chords().get(staff);
                var before = prior.chords().get(staff);
                if (after.isEmpty() || before.isEmpty()) continue;
                // The common case has no incoming beam or tremolo. Avoid building
                // a filtered attack list or adding rational durations for it.
                boolean incoming = false;
                for (Chord chord : after) {
                    Event event = chord.event();
                    if (event.onset().equals(Time.ZERO) && eligible(event)
                            && (explicitJoin(event) || !event.beams().isEmpty())) {
                        incoming = true;
                        break;
                    }
                }
                for (Chord from : before) {
                    Event a = from.event();
                    var mark = a.style().tremolo();
                    boolean pair = mark != null && mark.paired();
                    if (!pair && (!incoming || a.value() < 8)) continue;
                    if (!eligible(a)) continue;
                    for (Chord to : after) {
                        Event b = to.event();
                        if (!b.onset().equals(Time.ZERO) || !b.voice().equals(a.voice()) || !eligible(b)) continue;
                        if (pair) {
                            if (!BeamPlan.endsPair(a, b) || !single(after, to)) continue;
                        } else if (!continues(a, b)) continue;
                        if (!a.onset().plus(a.duration()).equals(prior.duration())) continue;
                        links.computeIfAbsent(i, k -> new ArrayList<>()).add(new Link(staff, from, to));
                        break;
                    }
                }
            }
        }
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
        return explicitJoin(b);
    }

    private static boolean explicitJoin(Event b) {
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

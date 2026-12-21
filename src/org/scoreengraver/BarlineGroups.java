package org.scoreengraver;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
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

    record Group(int beam, int segment) {}

    private final Map<Integer, Map<Group, Run>> groups = new HashMap<>();
    private final Score score;
    private final int staff;

    private BarlineGroups(Score score, int staff) {
        this.score = score;
        this.staff = staff;
    }

    private record Link(int staff, Chord from, Chord to) {}

    /** Resolve endpoints once so wrapping and drawing agree on which joins exist. */
    static final class Index {
        private final Map<Integer, List<Link>> links = new HashMap<>();
        private final Score score;

        Index(List<Grid> grids, Score score) {
            this.score = score;
            for (int staff = 0; staff < score.staves().size(); staff++)
                scan(grids, score.staves().get(staff), staff);
        }

        boolean crosses(int bar) { return links.containsKey(bar); }

        BarlineGroups section(int staff, int first, int end, StaffSections sections) {
            if (links.isEmpty()) return null;
            BarlineGroups result = null;
            for (int i = first + 1; i < end; i++) {
                var row = links.get(i);
                if (row == null) continue;
                for (var link : row) {
                    if (link.staff != staff) continue;
                    int previous = 0, next = 0;
                    if (sections.timed(staff)) {
                        var priorRuns = sections.runs(staff, i - 1);
                        var nextRuns = sections.runs(staff, i);
                        previous = StaffSections.printedRun(priorRuns, link.from.event().onset());
                        next = StaffSections.printedRun(nextRuns, link.to.event().onset());
                        if (previous < 0 || previous != priorRuns.size() - 1 || next != 0) continue;
                    }
                    if (result == null) result = new BarlineGroups(score, staff);
                    result.join(i, link.from, link.to, previous, next);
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

    private void join(int bar, Chord from, Chord to, int previous, int next) {
        Run run = groups.computeIfAbsent(bar - 1, k -> new HashMap<>())
                .computeIfAbsent(new Group(from.group(), previous), k -> new Run(from.direction()));
        run.last = bar;
        groups.computeIfAbsent(bar, k -> new HashMap<>()).put(new Group(to.group(), next), run);
    }

    boolean includes(int bar, Group id) {
        var row = groups.get(bar);
        return row != null && row.containsKey(id);
    }

    List<Chord> align(int bar, Bar measure, List<Chord> chords, List<TimedStaffDisplay.Run> runs) {
        var row = groups.get(bar);
        if (row == null) return chords;
        Map<Integer, Map<Integer, Integer>> segments = null;
        for (Chord chord : chords) {
            int segment = StaffSections.printedRun(runs, chord.event().onset());
            Run run = row.get(new Group(chord.group(), segment));
            if (run == null || chord.direction() == run.direction) continue;
            if (segments == null) segments = new HashMap<>();
            segments.computeIfAbsent(segment, key -> new HashMap<>()).put(chord.group(), run.direction);
        }
        if (segments == null) return chords;
        var bridgeFlags = !StaffSections.authored(score) || score.systemLayout().timedStaffDisplay().isEmpty()
                ? Set.<CrossBeamVisibility.Attack>of()
                : CrossBeamVisibility.isolatedFlags(score, bar, TimedStaffDisplay.measureDuration(score, bar))
                        .getOrDefault(staff, Set.of());
        if (runs.size() <= 1) return Chord.plan(measure, null, segments.get(0), runs, bridgeFlags);
        var adjusted = new ArrayList<>(chords);
        for (var segment : segments.entrySet()) {
            var planned = Chord.plan(measure, null, segment.getValue(), runs, bridgeFlags);
            for (int i = 0; i < chords.size(); i++)
                if (StaffSections.printedRun(runs, chords.get(i).event().onset()) == segment.getKey())
                    adjusted.set(i, planned.get(i));
        }
        return adjusted;
    }

    boolean collect(int bar, Group id, List<Stem> stems, List<BeamClearance> signs,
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

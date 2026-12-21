package org.scoreengraver;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.function.IntPredicate;
import java.util.function.ToIntFunction;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.SystemLayout.StaffDisplay;

/** Printed cross-staff beam fragments, shared by spacing preflight and final beam fitting. */
final class CrossBeamVisibility {
    record Attack(BeamLink link, String voice, Time onset, int grace) {
        static Attack of(Event event) {
            return new Attack(event.style().bridge(), event.voice(), event.onset(), event.graceIndex());
        }
    }

    private record StaffAttack(int staff, Attack attack) {}
    private record Interval(Time from, Time to) {}

    static Map<Integer, Set<Attack>> isolatedFlags(Score score, int bar, Time duration) {
        if (!StaffSections.authored(score) || score.systemLayout().timedStaffDisplay().isEmpty()) return Map.of();
        var groups = new HashMap<BeamLink, Set<StaffAttack>>();
        for (int staff = 0; staff < score.staves().size(); staff++) {
            Bar measure = score.staves().get(staff).get(bar);
            if (measure.tab()) continue;
            for (Event event : measure.events()) {
                var link = event.style().bridge();
                if (link == null || !event.visible() || event.step() == null || event.style().placement().stemless()) continue;
                groups.computeIfAbsent(link, key -> new LinkedHashSet<>()).add(new StaffAttack(staff, Attack.of(event)));
            }
        }
        var result = new HashMap<Integer, Set<Attack>>();
        for (var group : groups.values()) {
            if (group.stream().noneMatch(attack -> StaffSections.timed(score, attack.staff))) continue;
            var visible = group.stream().filter(attack -> StaffSections.sourceAttack(score, attack.staff, bar, attack.attack.onset))
                    .collect(JavaCompat.immutableList());
            var fragments = fragments(visible, StaffAttack::staff, attack -> attack.attack.onset,
                    staff -> StaffSections.timed(score, staff),
                    staff -> score.systemLayout().displayRuns(staff, bar, duration));
            for (var fragment : fragments) {
                if (fragment.size() != 1) continue;
                StaffAttack attack = fragment.get(0);
                result.computeIfAbsent(attack.staff, key -> new LinkedHashSet<>()).add(attack.attack);
            }
        }
        result.replaceAll((staff, attacks) -> Set.copyOf(attacks));
        return Map.copyOf(result);
    }

    static <T> List<List<T>> fragments(List<T> visible, ToIntFunction<T> staffOf, Function<T, Time> onsetOf,
                                        IntPredicate timed, IntFunction<List<TimedStaffDisplay.Run>> runsForStaff) {
        if (visible.isEmpty()) return List.of();
        if (visible.stream().anyMatch(attack -> !timed.test(staffOf.applyAsInt(attack)))) return List.of(visible);
        // A cross-staff beam may traverse a cutaway on one staff while another
        // participating staff prints. Split only fully hidden common intervals.
        var staffs = new BitSet();
        for (T attack : visible) staffs.set(staffOf.applyAsInt(attack));
        var runs = new ArrayList<Interval>();
        for (int staff = staffs.nextSetBit(0); staff >= 0; staff = staffs.nextSetBit(staff + 1))
            for (var run : runsForStaff.apply(staff))
                if (run.display() == StaffDisplay.SHOW) runs.add(new Interval(run.from(), run.to()));
        runs.sort(Comparator.comparing(Interval::from));
        var merged = new ArrayList<Interval>();
        for (var run : runs) {
            int last = merged.size() - 1;
            if (last < 0 || merged.get(last).to.compareTo(run.from) < 0) merged.add(run);
            else if (merged.get(last).to.compareTo(run.to) < 0)
                merged.set(last, new Interval(merged.get(last).from, run.to));
        }
        if (merged.size() <= 1) return List.of(visible);
        var groups = new TreeMap<Integer, List<T>>();
        for (T attack : visible) {
            Time time = onsetOf.apply(attack);
            for (int i = 0; i < merged.size(); i++) {
                var run = merged.get(i);
                if (time.compareTo(run.from) < 0 || time.compareTo(run.to) > 0) continue;
                groups.computeIfAbsent(i, key -> new ArrayList<>()).add(attack);
                break;
            }
        }
        return List.copyOf(groups.values());
    }
}

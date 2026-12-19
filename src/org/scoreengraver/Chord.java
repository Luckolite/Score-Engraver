package org.scoreengraver;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import static org.scoreengraver.Score.*;

/** One written attack. Coordinates are relative to the rhythmic column and staff top. */
record Chord(Event event, List<Head> heads, int group, int direction, double size, double high, double low,
             double left, double right, double before, double after) {
    private record Attack(String voice, Time onset, int grace) {}
    record Head(int index, double offset, double y, double accidental, double dotY) {}

    static List<Chord> plan(Bar bar) {
        Map<Attack, List<Integer>> groups = new LinkedHashMap<>();
        for (int i = 0; i < bar.events().size(); i++) {
            Event e = bar.events().get(i);
            var attack = new Attack(e.voice(), e.onset(), e.graceIndex());
            groups.computeIfAbsent(attack, k -> new ArrayList<>()).add(i);
        }
        List<Chord> result = new ArrayList<>();
        var plan = new BeamPlan();
        for (var indices : groups.values()) result.add(place(bar, indices, plan));
        return result;
    }

    private static double height(Bar bar, Event note) {
        if (bar.tab()) {
            if (note.step() == null) return bar.height() / 2;
            Fret fret = note.style().fret();
            if (fret == null || fret.string() > bar.tabLines())
                throw new IllegalArgumentException("Missing or out-of-range TAB string");
            return (fret.string() - 1) * 1.5;
        }
        if (note.step() == null) return note.value() == 1 ? 1 : 2;
        return 4 - .5 * (note.step() - bar.at(note.onset()).clef().bottomStep());
    }

    private static Chord place(Bar bar, List<Integer> indices, BeamPlan plan) {
        List<Event> notes = bar.events();
        Event first = notes.get(indices.get(0));
        double high = Double.POSITIVE_INFINITY, low = Double.NEGATIVE_INFINITY;
        for (int i : indices) {
            Event e = notes.get(i);
            if (!e.visible()) continue;
            if (!Double.isFinite(high)) first = e;
            double y = height(bar, e);
            high = Math.min(y, high);
            low = Math.max(y, low);
        }
        int preferred = first.stem() != 0 ? first.stem() : first.grace() || high + low >= 4 ? 1 : -1;
        BeamPlan.Member member = plan.add(first, preferred, bar);
        int direction = member.direction();
        double size = first.grace() ? .68 : 1;
        // Start at the stem base and alternate sides for each run of seconds.
        if (indices.size() > 1)
            indices.sort(Comparator.comparingDouble(i -> -direction * height(bar, notes.get(i))));
        List<Head> heads = new ArrayList<>(indices.size());
        List<Double> lanes = new ArrayList<>();
        var dots = new HashSet<Double>();
        double previous = Double.NaN, left = 0, right = 0, after = 0;
        boolean shifted = false;
        for (int i : indices) {
            Event note = notes.get(i);
            double y = height(bar, note);
            if (!note.visible()) {
                heads.add(new Head(i, 0, y, 0, y));
                continue;
            }
            shifted = !shifted && Math.abs(y - previous) == .5;
            previous = y;
            double offset = shifted ? direction * 1.06 * size : 0;
            left = Math.min(left, offset);
            right = Math.max(right, offset);
            int lane = 0;
            if (!bar.tab() && !note.accidental().isEmpty()) {
                while (lane < lanes.size() && Math.abs(y - lanes.get(lane)) < 3) lane++;
                if (lane == lanes.size()) lanes.add(y);
                else lanes.set(lane, y);
            }
            double dotY = y % 1 == 0 ? y - .5 : y;
            if (note.dots() > 0) {
                while (!dots.add(dotY)) dotY -= direction;
                after = Math.max(after, size * .55 * note.dots());
            }
            heads.add(new Head(i, offset, y, -(1.88 + 1.18 * lane) * size, dotY));
        }
        double before = -left + (lanes.isEmpty() ? 0 : (1.4 + 1.18 * (lanes.size() - 1)) * size);
        return new Chord(first, heads, member.group(), direction, size, high, low, left, right, before, right + after);
    }
}

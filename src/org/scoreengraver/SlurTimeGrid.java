package org.scoreengraver;

import java.util.List;
import java.util.TreeMap;
import java.util.function.IntFunction;
import static org.scoreengraver.Scene.Anchor;
import static org.scoreengraver.Score.*;

/** Interpolate deprecated division-based Bézier offsets on the printed rhythmic grid. */
final class SlurTimeGrid {
    private SlurTimeGrid() {}

    static Double delta(Anchor tip, Event event, Double quarters, List<Anchor> notes,
                        List<List<Bar>> staves, IntFunction<List<Bar>> staff, int first, int end,
                        double left, double right) {
        if (quarters == null) return null;
        if (quarters == 0) return 0.;
        double[] times = new double[end - first + 1];
        for (int bar = first; bar < end; bar++) {
            double duration = 0;
            for (var bars : staves) {
                for (Event e : bars.get(bar).events())
                    if (!e.grace()) duration = Math.max(duration, e.onset().plus(e.duration()).quarters());
            }
            if (duration == 0) duration = staves.get(0).get(bar).opening().meter().duration().quarters();
            times[bar - first + 1] = times[bar - first] + duration;
        }
        var positions = new TreeMap<Double, Double>();
        for (Anchor a : notes) {
            if (a.bar() < first || a.bar() >= end) continue;
            Event e = staff.apply(a.staff()).get(a.bar()).events().get(a.index());
            if (e.grace()) continue;
            positions.putIfAbsent(times[a.bar() - first] + e.onset().quarters(), a.x());
        }
        positions.putIfAbsent(0., left);
        positions.putIfAbsent(times[end - first], right);
        double time = times[tip.bar() - first] + event.onset().quarters() + quarters;
        var a = positions.floorEntry(time);
        var b = positions.ceilingEntry(time);
        double x;
        if (a == null) x = positions.firstEntry().getValue();
        else if (b == null) x = positions.lastEntry().getValue();
        else if (a.getKey().equals(b.getKey())) x = a.getValue();
        else x = a.getValue() + (b.getValue() - a.getValue()) * (time - a.getKey()) / (b.getKey() - a.getKey());
        return x - tip.x();
    }
}

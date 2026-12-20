package org.scoreengraver;

import java.util.List;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.Set;
import java.util.HashSet;
import java.util.HashMap;

/** Resolve local MusicXML page geometry at authored turns and generated overflow turns. */
final class PageAreas {
    private final Paper base;
    private final NavigableMap<Integer, Paper> areas;
    private final NavigableMap<Integer, Paper> printable;
    private final Paper baseSystem;
    private final Set<Integer> generatedTurns;
    private final int measures;

    private PageAreas(Paper base, NavigableMap<Integer, Paper> areas, Set<Integer> turns, int measures) {
        this.base = base;
        this.areas = areas;
        this.baseSystem = base.systemArea();
        this.printable = new TreeMap<>();
        if (!base.localPages().isEmpty()) areas.forEach((measure, area) -> printable.put(measure, area.systemArea()));
        this.generatedTurns = turns;
        this.measures = measures;
    }

    static PageAreas resolve(Score score, Paper base) {
        int count = score.staves().get(0).size();
        var areas = new TreeMap<Integer, Paper>();
        areas.put(0, base);
        if (!base.localPages().isEmpty()) {
            for (var staff : score.staves())
                for (int bar = 1; bar < count; bar++)
                    if (staff.get(bar).before() == Score.Break.PAGE) areas.put(bar, base);
            areas.putAll(base.localPages());
        }
        return new PageAreas(base, areas, Set.of(), count);
    }

    Paper at(int measure) { return local() ? areas.floorEntry(measure).getValue() : base; }
    Paper systemArea(int measure) { return local() ? printable.floorEntry(measure).getValue() : baseSystem; }
    boolean generatedTurn(int measure) { return generatedTurns.contains(measure); }
    boolean local() { return !base.localPages().isEmpty(); }
    double maxWidth() { return areas.values().stream().mapToDouble(Paper::width).max().orElse(base.width()); }

    PageAreas finish(List<Pagination.Page> pages) {
        if (!local()) return this;
        var next = new TreeMap<>(areas);
        var turns = new HashSet<>(generatedTurns);
        var ends = new HashMap<Integer, Integer>();
        for (var page : pages)
            if (page.end() > page.first()) ends.putIfAbsent(page.first(), page.end());
        for (int opening : base.localPages().keySet()) {
            Integer limit = areas.higherKey(opening);
            int sourceEnd = limit == null ? measures : limit;
            int end = ends.getOrDefault(opening, sourceEnd);
            if (end < sourceEnd) {
                // Reflow can reveal an earlier turn; replace the provisional boundary.
                if (turns.remove(sourceEnd)) next.remove(sourceEnd);
                next.put(end, base);
                turns.add(end);
            }
        }
        return turns.equals(generatedTurns) ? this : new PageAreas(base, next, Set.copyOf(turns), measures);
    }
}

package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Scene.*;

/** All staves in a measure share one rhythmic grid. */
public final class Layout {
    /** Approximate A4 width at a 7.4 mm staff height. */
    public static final double DEFAULT_WIDTH = 114;
    private static final double MARGIN = 4;
    private static final double STAFF_DISTANCE = 16;
    private final List<Ink> ink = new ArrayList<>();
    private final List<Anchor> anchors = new ArrayList<>();
    private final Score score;

    private Layout(Score score) { this.score = score; }

    public static Scene engrave(Score score, double width) {
        if (!Double.isFinite(width) || width < 30) throw new IllegalArgumentException("Page too narrow");
        return new Layout(score).systems(width);
    }

    private record Column(Time onset, int grace) implements Comparable<Column> {
        Column(Event e) { this(e.onset(), e.graceIndex()); }
        @Override public int compareTo(Column other) {
            int order = onset.compareTo(other.onset);
            if (order != 0) return order;
            return Integer.compare(grace == 0 ? Integer.MAX_VALUE : grace,
                    other.grace == 0 ? Integer.MAX_VALUE : other.grace);
        }
    }

    /** Only rhythmic gaps stretch during justification. Glyph bearings stay at print size. */
    private record Space(double fixed, double rhythmic) {
        double at(double scale) { return fixed + rhythmic * scale; }
    }

    private record Grid(NavigableMap<Column, Space> offsets, List<List<Chord>> chords,
                        Map<Time, Space> changes, double prefix, Space width, Time duration, boolean lineBreak) {
        double position(Time time, double scale) {
            var column = new Column(time, 0);
            var before = offsets.floorEntry(column);
            var after = offsets.ceilingEntry(column);
            if (before == null) return after == null ? 1.6 : after.getValue().at(scale);
            double x = before.getValue().at(scale);
            if (before.getKey().onset.equals(time)) return x;
            double start = before.getKey().onset.quarters();
            double end = after == null ? duration.quarters() : after.getKey().onset.quarters();
            double target = after == null ? width.at(scale) : after.getValue().at(scale);
            if (end <= start) return target;
            double ratio = Math.min(1, (time.quarters() - start) / (end - start));
            return x + ratio * (target - x);
        }
    }

    private Grid grid(int bar) {
        var columns = new TreeMap<Column, Double>();
        var trailing = new TreeMap<Column, Double>();
        List<List<Chord>> plans = new ArrayList<>();
        var widths = new TreeMap<Time, Double>();
        double prefix = 0;
        boolean lineBreak = false;
        Time duration = Time.ZERO;
        for (var staff : score.staves()) {
            Bar measure = staff.get(bar);
            lineBreak |= measure.newSystem();
            prefix = Math.max(prefix, Signatures.opening(staff, bar, false).width());
            for (var change : measure.signatures().tailMap(Time.ZERO, false).entrySet()) {
                Time time = change.getKey();
                widths.merge(time, inline(measure, time).width(), Math::max);
                columns.putIfAbsent(new Column(time, 0), 0.0);
            }
            var chords = Chord.plan(measure);
            plans.add(chords);
            for (Chord chord : chords) {
                Column column = new Column(chord.event());
                Time end = chord.event().onset().plus(chord.event().duration());
                if (end.compareTo(duration) > 0) duration = end;
                columns.merge(column, chord.before(), Math::max);
                trailing.merge(column, chord.after(), Math::max);
            }
        }
        NavigableMap<Column, Space> offsets = new TreeMap<>();
        Map<Time, Space> changes = new TreeMap<>();
        double fixed = 1.6, rhythmic = 0;
        Column last = null;
        for (var entry : columns.entrySet()) {
            Column current = entry.getKey();
            if (last != null) {
                double span = current.onset.quarters() - last.onset.quarters();
                if (last.grace > 0) fixed += 2.05;
                else rhythmic += rhythm(span);
            }
            Double change = widths.remove(current.onset);
            if (change != null) {
                changes.put(current.onset, new Space(fixed - .65, rhythmic));
                fixed += change;
            }
            fixed += entry.getValue();
            offsets.put(current, new Space(fixed, rhythmic));
            fixed += trailing.getOrDefault(current, 0.0);
            last = current;
        }
        double tail = last == null ? 1.25 : Math.max(1.2, rhythm(duration.quarters() - last.onset.quarters()) - 1);
        return new Grid(offsets, plans, changes, prefix, new Space(fixed + 1, rhythmic + tail), duration, lineBreak);
    }

    private static double rhythm(double quarters) {
        // A duration doubling gives roughly 50% more space. Keep short notes legible.
        return Math.max(1.7, 2.15 * Math.pow(quarters * 4, .58));
    }

    private static Signatures inline(Bar bar, Time time) {
        return new Signatures(bar.signatures().lowerEntry(time).getValue(), bar.at(time),
                false, bar.height(), bar.tab());
    }

    private Scene systems(double width) {
        List<Grid> grids = new ArrayList<>();
        for (int i = 0; i < score.staves().get(0).size(); i++) grids.add(grid(i));
        var curves = score.staves().stream().map(Curves::new).toList();
        double y = 10, previousBottom = 0;
        int count = score.staves().size();
        List<Expressions> expressions = new ArrayList<>();
        for (int i = 0; i < count; i++) expressions.add(new Expressions());
        for (int first = 0; first < grids.size();) {
            int end = first;
            double header = 0;
            for (var staff : score.staves()) {
                header = Math.max(header, Signatures.opening(staff, first, true).width());
            }
            double available = width - 2 * MARGIN - header;
            double fixed = 0, rhythmic = 0;
            while (end < grids.size()) {
                Grid next = grids.get(end);
                double required = next.width.fixed + (end == first ? 0 : next.prefix);
                if (end > first && (next.lineBreak || fixed + required
                        + (rhythmic + next.width.rhythmic) / 1.20 > available)) break;
                fixed += required;
                rhythmic += next.width.rhythmic;
                end++;
            }
            if (fixed >= available) throw new IllegalArgumentException("Measure too wide for page");
            boolean shortFinal = end == grids.size() && fixed + rhythmic < available * .3;
            double scale = Math.min((available - fixed) / rhythmic, shortFinal ? 1.6 : Double.POSITIVE_INFINITY);

            double right = MARGIN + header + fixed + rhythmic * scale;
            double[] tops = new double[count], bottoms = new double[count];
            double systemTop = y;
            double bottomLine = y;
            for (int staff = 0; staff < count; staff++) {
                double top = y;
                int rowStart = ink.size();
                var bars = score.staves().get(staff);
                Bar start = bars.get(first);
                int lines = start.tab() ? start.tabLines() : 5;
                for (int i = 0; i < lines; i++) {
                    double line = top + i * start.height() / (lines - 1);
                    ink.add(new Line(MARGIN, line, right, line, .11));
                }
                Signatures.opening(bars, first, true).draw(ink, MARGIN, top);
                int inkStart = ink.size();
                Expressions marks = expressions.get(staff);
                int anchorStart = anchors.size();
                double x = MARGIN + header;
                for (int i = first; i < end; i++) {
                    Grid grid = grids.get(i);
                    if (i != first && grid.prefix > 0) {
                        Signatures.opening(bars, i, false).draw(ink, x, top);
                        x += grid.prefix;
                    }
                    for (Time time : bars.get(i).signatures().tailMap(Time.ZERO, false).keySet())
                        inline(bars.get(i), time).draw(ink, x + grid.changes.get(time).at(scale), top);
                    double origin = x;
                    new Notation(ink, anchors, staff, i, top).draw(bars.get(i), grid.chords.get(staff),
                            event -> origin + grid.offsets.get(new Column(event)).at(scale));
                    for (Direction d : bars.get(i).directions())
                        marks.add(d, origin + grid.position(d.time(), scale));
                    x += grid.width.at(scale);
                    ink.add(new Line(x, top, x, top + start.height(), .16));
                }
                var line = new Curves.SystemLine(MARGIN + header, right, top,
                        anchors.subList(anchorStart, anchors.size()), new ArrayList<>(ink.subList(inkStart, ink.size())));
                curves.get(staff).draw(line, first, end, ink);
                var extent = marks.finish(ink, inkStart, MARGIN + header, right, top, start.height());
                double gap = staff == 0 ? 4 : 2;
                // Round to half spaces to preserve the staff grid after moving the row.
                double shift = Math.max(0, Math.ceil(2 * (previousBottom + gap - extent.top())) / 2);
                if (shift > 0) {
                    StaffShift.move(ink.subList(rowStart, ink.size()), anchors.subList(anchorStart, anchors.size()), shift);
                    top += shift;
                }
                if (staff == 0) systemTop = top;
                bottomLine = top + start.height();
                tops[staff] = top;
                bottoms[staff] = bottomLine;
                previousBottom = extent.bottom() + shift;
                y = top + STAFF_DISTANCE;
            }
            StaffGroups.draw(score.groups(), ink, MARGIN, tops, bottoms);
            ink.add(new Line(MARGIN, systemTop, MARGIN, bottomLine, .16));
            y = bottomLine + STAFF_DISTANCE;
            first = end;
        }
        return new Scene(width, Math.max(y - 6, previousBottom + MARGIN), ink, anchors);
    }

}

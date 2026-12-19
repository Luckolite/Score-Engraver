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

    private record Grid(NavigableMap<Column, Space> offsets, List<List<Chord>> chords, Space width, Time duration, boolean lineBreak) {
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
        boolean lineBreak = false;
        Time duration = Time.ZERO;
        for (var staff : score.staves()) {
            Bar measure = staff.get(bar);
            lineBreak |= measure.newSystem();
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
        double fixed = 1.6, rhythmic = 0;
        Column last = null;
        for (var entry : columns.entrySet()) {
            Column current = entry.getKey();
            if (last != null) {
                double span = current.onset.quarters() - last.onset.quarters();
                if (last.grace > 0) fixed += 2.05;
                else rhythmic += 1.35 + 1.65 * Math.sqrt(span);
            }
            fixed += entry.getValue();
            offsets.put(current, new Space(fixed, rhythmic));
            fixed += trailing.get(current);
            last = current;
        }
        return new Grid(offsets, plans, new Space(fixed + 1, rhythmic + 1.25), duration, lineBreak);
    }

    private Scene systems(double width) {
        List<Grid> grids = new ArrayList<>();
        for (int i = 0; i < score.staves().get(0).size(); i++) grids.add(grid(i));
        Curves curves = new Curves(ink);
        double y = 10, previousBottom = 0;
        int count = score.staves().size();
        List<Expressions> expressions = new ArrayList<>();
        for (int i = 0; i < count; i++) expressions.add(new Expressions());
        for (int first = 0; first < grids.size();) {
            int end = first;
            double header = 0;
            for (var staff : score.staves()) {
                Bar b = staff.get(first);
                header = Math.max(header, 5 + Math.abs(b.fifths()) * 1.1 + (first == 0 ? 3 : 0));
            }
            double available = width - 2 * MARGIN - header;
            double fixed = 0, rhythmic = 0;
            while (end < grids.size()) {
                Grid next = grids.get(end);
                if (end > first && (next.lineBreak || fixed + next.width.fixed + (rhythmic + next.width.rhythmic) / 1.20 > available)) break;
                fixed += next.width.fixed;
                rhythmic += next.width.rhythmic;
                end++;
            }
            if (fixed >= available) throw new IllegalArgumentException("Measure too wide for page");
            double scale = Math.min((available - fixed) / rhythmic,
                    end == grids.size() ? 1.6 : Double.POSITIVE_INFINITY);

            double right = MARGIN + header + fixed + rhythmic * scale;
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
                signature(start, top, first == 0);
                int inkStart = ink.size();
                Expressions marks = expressions.get(staff);
                int anchorStart = anchors.size();
                double x = MARGIN + header;
                for (int i = first; i < end; i++) {
                    Grid grid = grids.get(i);
                    double origin = x;
                    new Notation(ink, anchors, staff, i, top).draw(bars.get(i), grid.chords.get(staff),
                            event -> origin + grid.offsets.get(new Column(event)).at(scale));
                    for (Direction d : bars.get(i).directions())
                        marks.add(d, origin + grid.position(d.time(), scale));
                    x += grid.width.at(scale);
                    ink.add(new Line(x, top, x, top + start.height(), .16));
                }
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
                previousBottom = extent.bottom() + shift;
                y = top + STAFF_DISTANCE;
                curves.add(staff, MARGIN + header, right, top, anchors.subList(anchorStart, anchors.size()));
            }
            ink.add(new Line(MARGIN, systemTop, MARGIN, bottomLine, .16));
            y = bottomLine + STAFF_DISTANCE;
            first = end;
        }
        curves.draw(score);
        return new Scene(width, Math.max(y - 6, previousBottom + MARGIN), ink, anchors);
    }

    private void signature(Bar bar, double y, boolean meter) {
        if (bar.tab()) {
            double middle = y + bar.height() / 2;
            ink.add(new Glyph(bar.clefGlyph(), MARGIN + .8, middle, 1));
            if (meter) {
                meter(bar.beats(), MARGIN + 5, middle - 1);
                meter(bar.unit(), MARGIN + 5, middle + 1);
            }
            return;
        }
        ink.add(new Glyph(bar.clefGlyph(), MARGIN + .8, y + 5 - bar.clefLine(), 1));
        double x = MARGIN + 4.5;
        boolean sharp = bar.fifths() > 0;
        int[] steps = sharp ? new int[]{8,5,9,6,3,7,4} : new int[]{4,7,3,6,2,5,1};
        int shift = switch (bar.clefGlyph()) { case 0xe062 -> -2; case 0xe05c -> 2 * bar.clefLine() - 7; default -> 0; };
        for (int i = 0; i < Math.abs(bar.fifths()); i++) {
            ink.add(new Glyph(sharp ? 0xe262 : 0xe260, x, y + 4 - (steps[i] + shift) * .5, 1));
            x += 1.1;
        }
        if (meter) {
            meter(bar.beats(), x + .6, y + 1);
            meter(bar.unit(), x + .6, y + 3);
        }
    }

    private void meter(int number, double x, double y) {
        String digits = Integer.toString(number);
        for (int i = 0; i < digits.length(); i++)
            ink.add(new Glyph(0xe080 + digits.charAt(i) - '0', x + 1.65 * (i - (digits.length() - 1) * .5), y, 1));
    }
}

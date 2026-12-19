package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Scene.*;

/** All staves in a measure share one rhythmic grid. */
public final class Layout {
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

    private record Grid(Map<Column, Double> offsets, double width, boolean lineBreak) {}

    private Grid grid(int bar) {
        var columns = new TreeMap<Column, Double>();
        boolean lineBreak = false;
        for (var staff : score.staves()) {
            Bar measure = staff.get(bar);
            lineBreak |= measure.newSystem();
            for (Event event : measure.events())
                columns.merge(new Column(event), event.accidental().isEmpty() ? 0.0 : 1.4, Math::max);
        }
        double x = 1.6;
        Column last = null;
        for (var entry : columns.entrySet()) {
            Column current = entry.getKey();
            if (last != null) {
                double span = current.onset.quarters() - last.onset.quarters();
                x += last.grace > 0 ? 2.15 : 2.0 + 2.4 * Math.sqrt(span);
            }
            x += entry.getValue();
            entry.setValue(x);
            last = current;
        }
        return new Grid(columns, x + 3, lineBreak);
    }

    private Scene systems(double width) {
        List<Grid> grids = new ArrayList<>();
        for (int i = 0; i < score.staves().get(0).size(); i++) grids.add(grid(i));
        Curves curves = new Curves(ink);
        double y = 10;
        int count = score.staves().size();
        for (int first = 0; first < grids.size();) {
            int end = first;
            double header = 0;
            for (var staff : score.staves()) {
                Bar b = staff.get(first);
                header = Math.max(header, 5 + Math.abs(b.fifths()) * 1.1 + (first == 0 ? 3 : 0));
            }
            double available = width - 2 * MARGIN - header;
            double natural = 0;
            while (end < grids.size()) {
                Grid next = grids.get(end);
                if (end > first && (next.lineBreak || natural + next.width > available * 1.20)) break;
                natural += next.width;
                end++;
            }
            double scale = Math.min(available / natural, end == grids.size() ? 1.6 : Double.POSITIVE_INFINITY);

            double right = MARGIN + header + natural * scale;
            ink.add(new Line(MARGIN, y, MARGIN, y + (count - 1) * STAFF_DISTANCE + 4, .16));
            for (int staff = 0; staff < count; staff++) {
                double top = y + staff * STAFF_DISTANCE;
                for (int i = 0; i < 5; i++)
                    ink.add(new Line(MARGIN, top + i, right, top + i, .11));
                var bars = score.staves().get(staff);
                signature(bars.get(first), top, first == 0);
                int anchorStart = anchors.size();
                double x = MARGIN + header;
                for (int i = first; i < end; i++) {
                    Grid grid = grids.get(i);
                    double origin = x;
                    new Notation(ink, anchors, staff, i, top).draw(bars.get(i),
                            event -> origin + grid.offsets.get(new Column(event)) * scale);
                    x += grid.width * scale;
                    ink.add(new Line(x, top, x, top + 4, .16));
                }
                curves.add(staff, MARGIN + header, right, top, anchors.subList(anchorStart, anchors.size()));
            }
            y += STAFF_DISTANCE * count + 4;
            first = end;
        }
        curves.draw(score);
        return new Scene(width, y - 6, ink, anchors);
    }

    private void signature(Bar bar, double y, boolean meter) {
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
